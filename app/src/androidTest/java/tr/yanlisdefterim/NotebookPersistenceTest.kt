package tr.yanlisdefterim

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Color
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class NotebookPersistenceTest {
    private val clock = Clock.fixed(
        Instant.parse("2026-12-14T12:00:00Z"),
        ZoneId.of("Europe/Istanbul"),
    )
    private val rules = ReviewRules(clock)
    private lateinit var context: Context
    private lateinit var root: File
    private lateinit var name: String
    private lateinit var database: NotebookDatabase
    private lateinit var photos: QuestionPhotos
    private lateinit var notebook: Notebook

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        root = File(context.cacheDir, "notebook-test-${UUID.randomUUID()}")
        check(root.mkdirs())
        name = "test-${UUID.randomUUID()}.db"
        val storage = object : ContextWrapper(context) {
            override fun getFilesDir(): File = File(root, "files").apply { mkdirs() }
            override fun getCacheDir(): File = File(root, "cache").apply { mkdirs() }
            override fun getSharedPreferences(key: String, mode: Int): SharedPreferences =
                context.getSharedPreferences("${name}_$key", mode)
        }
        photos = QuestionPhotos(storage)
        openDatabase()
    }

    @After
    fun tearDown() {
        database.close()
        context.deleteDatabase(name)
        context.getSharedPreferences("${name}_capture-draft", Context.MODE_PRIVATE).edit().clear().commit()
        root.deleteRecursively()
    }

    @Test
    fun savedCameraPhotoAndReviewSurviveReopening() = runBlocking {
        val captured = testPicture()
        notebook.save(null, draft(captured.name))
        val question = notebook.questions.first().single()
        val originalPhoto = requireNotNull(question.photoName)
        assertEquals(1, notebook.countDue())
        assertFalse(captured.exists())
        assertNotNull(decodePhoto(photos.saved(originalPhoto), 64))
        assertTrue(notebook.review(question, ReviewResult.SOLVED))

        database.close()
        openDatabase()
        val saved = notebook.questions.first().single()
        assertEquals(originalPhoto, saved.photoName)
        assertEquals(1, saved.streak)
        assertEquals(rules.today() + 3, saved.dueDay)
        assertNotNull(decodePhoto(photos.saved(originalPhoto), 64))
        assertEquals(0, notebook.countDue())
    }

    @Test
    fun clearingAndRestoringAnAnswerResetsOnlyTheSchedule() = runBlocking {
        val initial = draft().copy(prompt = "7 + 2", correctAnswer = "9")
        notebook.save(null, initial)
        val question = notebook.questions.first().single()
        assertTrue(notebook.review(question, ReviewResult.SOLVED))

        notebook.save(question.id, initial.copy(topic = "Toplama"))
        val edited = requireNotNull(notebook.find(question.id))
        assertEquals(1, edited.streak)
        assertEquals(rules.today() + 3, edited.dueDay)

        notebook.save(question.id, initial.copy(correctAnswer = "  "))
        val unanswered = requireNotNull(notebook.find(question.id))
        assertFalse(unanswered.hasAnswer)
        assertEquals(null, unanswered.dueDay)
        assertEquals(0, unanswered.streak)
        assertEquals(0, notebook.countDue())

        notebook.save(question.id, initial)
        assertEquals(1, notebook.countDue())
        assertEquals(rules.today(), notebook.find(question.id)?.dueDay)
        assertEquals(1, notebook.reviews.first().size)
    }

    @Test
    fun concurrentEditAndReviewBothPersist() = runBlocking {
        notebook.save(null, draft().copy(prompt = "7 + 2"))
        val question = notebook.questions.first().single()

        coroutineScope {
            val edit = async {
                notebook.save(question.id, draft().copy(topic = "Yeni konu", prompt = "7 + 2"))
            }
            val review = async { notebook.review(question, ReviewResult.SOLVED) }
            edit.await()
            assertTrue(review.await())
        }

        val saved = requireNotNull(notebook.find(question.id))
        assertEquals("Yeni konu", saved.topic)
        assertEquals(1, saved.streak)
        assertEquals(rules.today() + 3, saved.dueDay)
    }

    @Test
    fun deletingAnEntryRemovesItsCurrentPhotoAfterRetake() = runBlocking {
        notebook.save(null, draft(testPicture().name))
        val original = notebook.questions.first().single()
        val oldPhoto = requireNotNull(original.photoName)
        notebook.save(original.id, draft(testPicture().name))
        val retake = requireNotNull(notebook.find(original.id)?.photoName)
        assertFalse(photos.saved(oldPhoto).exists())
        assertTrue(photos.saved(retake).exists())

        notebook.delete(original)

        assertTrue(notebook.questions.first().isEmpty())
        assertFalse(photos.saved(retake).exists())
    }

    @Test
    fun unansweredPhotoEarnsOneUnlockCreditAndEntersReviewOnlyAfterAnswering() = runBlocking {
        val capture = testPicture()
        val quickDraft = draft(capture.name).copy(topic = "", correctAnswer = " ")

        assertEquals(1L, notebook.save(null, quickDraft)?.saves)
        val pending = notebook.questions.first().single()
        assertFalse(pending.hasAnswer)
        assertNull(pending.dueDay)
        assertEquals(0, notebook.countDue())
        assertNotNull(pending.photoName)

        assertNull(notebook.save(pending.id, quickDraft.copy(stagedPhoto = null, correctAnswer = "9")))
        val answered = requireNotNull(notebook.find(pending.id))
        assertEquals(rules.today(), answered.dueDay)
        assertEquals(1, notebook.countDue())
        assertEquals(1L, notebook.saveCount.first())

        notebook.delete(answered)
        database.close()
        openDatabase()
        assertEquals(1L, notebook.saveCount.first())
        assertTrue(notebook.questions.first().isEmpty())
    }

    @Test
    fun migrationCreditsExistingSavesWithoutChangingQuestionOrReviewData() = runBlocking {
        database.close()
        context.deleteDatabase(name)
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { old ->
            old.execSQL("""
                CREATE TABLE questions (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    subject TEXT NOT NULL, topic TEXT NOT NULL, prompt TEXT NOT NULL,
                    correctAnswer TEXT NOT NULL, originalAnswer TEXT NOT NULL, source TEXT NOT NULL,
                    reason TEXT NOT NULL, photoName TEXT, dueDay INTEGER, streak INTEGER NOT NULL
                )
            """.trimIndent())
            val photo = photos.publish(testPicture().name)
            old.execSQL("""
                INSERT INTO questions (subject, topic, prompt, correctAnswer, originalAnswer, source, reason, photoName, dueDay, streak)
                VALUES ('MATEMATIK', 'Eski soru', '2 + 2', '4', '', '', '', ?, ?, 2)
            """.trimIndent(), arrayOf<Any>(photo, rules.today() + 7))
            old.version = 1
        }

        openDatabase()
        assertEquals(1L, notebook.saveCount.first())
        val migrated = notebook.questions.first().single()
        assertEquals("Eski soru", migrated.topic)
        assertEquals("4", migrated.correctAnswer)
        assertEquals(2, migrated.streak)
        assertEquals(rules.today() + 7, migrated.dueDay)
        assertNotNull(decodePhoto(photos.saved(requireNotNull(migrated.photoName)), 64))
    }

    @Test
    fun undoOfThirdSuccessRestoresScheduleAndRemovesStudyCreditAndHistory() = runBlocking {
        notebook.save(null, draft().copy(prompt = "7 + 2"))
        val question = notebook.questions.first().single()
        database.questions().update(question.copy(streak = 2))
        val due = requireNotNull(notebook.find(question.id))
        val receipt = requireNotNull(notebook.rate(due, ReviewResult.SOLVED))
        val learned = requireNotNull(notebook.find(question.id))
        assertNull(learned.dueDay)
        assertEquals(1L, notebook.reviewCredits.first())
        assertEquals(ReviewResult.SOLVED.name, notebook.reviews.first().single().result)

        assertTrue(notebook.undoReview(receipt))
        assertFalse(notebook.undoReview(receipt))
        assertEquals(due, notebook.find(question.id))
        assertEquals(0L, notebook.reviewCredits.first())
        assertTrue(notebook.reviews.first().isEmpty())

        assertTrue(notebook.review(due, ReviewResult.SOLVED))
        assertFalse(notebook.undoReview(receipt))
        assertTrue(notebook.returnToReview(requireNotNull(notebook.find(question.id))))
        val returned = requireNotNull(notebook.find(question.id))
        assertEquals(0, returned.streak)
        assertEquals(rules.today(), returned.dueDay)
    }

    @Test
    fun undoDoesNotOverwriteAnEditedAnswer() = runBlocking {
        val draft = draft().copy(prompt = "7 + 2")
        notebook.save(null, draft)
        val question = notebook.questions.first().single()
        val receipt = requireNotNull(notebook.rate(question, ReviewResult.AGAIN))
        notebook.save(question.id, draft.copy(correctAnswer = "9, çünkü 7 + 2 = 9"))
        assertFalse(notebook.undoReview(receipt))
        assertEquals(rules.today() + 1, notebook.find(question.id)?.dueDay)
        assertEquals(1, notebook.reviews.first().size)
    }

    @Test
    fun cropsAndMasksACopyWithoutModifyingTheSavedPhoto() = runBlocking {
        val capture = photos.createCapture()
        val image = Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888)
        image.eraseColor(Color.WHITE)
        try {
            capture.outputStream().use { assertTrue(image.compress(Bitmap.CompressFormat.JPEG, 95, it)) }
        } finally {
            image.recycle()
        }
        notebook.save(null, draft(capture.name))
        val card = notebook.questions.first().single()
        val source = photos.saved(requireNotNull(card.photoName))
        val original = source.readBytes()

        val cropped = photos.stageEdit(source, PhotoEdit(PhotoEditMode.CROP, 0.25f..0.75f, 0f..1f))
        val crop = requireNotNull(decodePhoto(photos.staged(cropped), 100, software = true))
        assertEquals(20, crop.width)
        assertEquals(30, crop.height)
        crop.recycle()

        val covered = photos.stageEdit(source, PhotoEdit(PhotoEditMode.COVER, 0.1f..0.9f, 0.1f..0.9f))
        val mask = requireNotNull(decodePhoto(photos.staged(covered), 100, software = true))
        assertTrue(Color.red(mask.getPixel(20, 15)) < 16)
        assertTrue(Color.red(mask.getPixel(0, 0)) > 230)
        mask.recycle()
        assertTrue(original.contentEquals(source.readBytes()))

        notebook.save(card.id, draft(covered))
        val updatedName = requireNotNull(notebook.find(card.id)?.photoName)
        assertTrue(photos.saved(updatedName).exists())
        assertFalse(source.exists())
    }

    @Test
    fun fivePhotoSavesRecoverOneDraftAndDoNotDuplicateACaptureAfterRetry() = runBlocking {
        val captured = testPicture()
        val interrupted = draft(captured.name).copy(correctAnswer = "", nextStep = "Bir şema çiz", keepPhoto = false)
        val original = captured.readBytes()
        photos.rememberDraft(interrupted)
        database.close()
        openDatabase()
        assertEquals(interrupted, photos.recoverDraft())
        notebook.save(null, requireNotNull(photos.recoverDraft()))
        assertNull(photos.recoverDraft())
        captured.writeBytes(original)
        notebook.save(null, interrupted)

        repeat(4) {
            notebook.save(null, draft(testPicture().name).copy(correctAnswer = ""))
        }
        val entries = notebook.questions.first()
        assertEquals(5, entries.size)
        assertEquals(setOf(Subject.MATEMATIK.name), entries.map(Question::subject).toSet())
        assertTrue(entries.all { it.photoName != null && !it.hasAnswer })
        assertEquals(5L, notebook.saveCount.first())
    }

    @Test
    fun coachReviewProgressAndUndoSurviveClosingTheDatabaseWithoutDuplicateRatings() = runBlocking {
        repeat(5) { notebook.save(null, draft().copy(prompt = "Soru $it")) }
        val summary = summarizeStudyReviews(notebook.reviews.first(), rules.today())
        val cards = dailyStudyPlan(notebook.questions.first(), summary.unresolvedMisses, rules.today())
            .forBudget(StudyBudget.EXTENDED).cards
        val initial = ReviewRun(cards.map(Question::id), fromCoach = true)
        val first = cards.first()
        val advanced = initial.advance(first.id, ReviewResult.AGAIN)
        notebook.saveReview(ReviewCheckpoint(initial))
        assertNotNull(notebook.rate(first, ReviewResult.AGAIN, advanced,
            ReviewCorrection(MistakeType.READING, "Verilenleri işaretle")))

        database.close()
        openDatabase()
        val restored = requireNotNull(notebook.activeReview.first())
        assertEquals(advanced, restored.run)
        assertNull(notebook.rate(first, ReviewResult.AGAIN, advanced))
        assertEquals(1, notebook.reviews.first().size)
        assertEquals("Verilenleri işaretle", notebook.find(first.id)?.nextStep)
        val receipt = requireNotNull(restored.lastRating)
        assertTrue(notebook.undoReview(receipt, restored.run.undo(first.id)))
        assertFalse(notebook.undoReview(receipt, initial))
        var run = requireNotNull(notebook.activeReview.first()).run
        for (question in cards) {
            run = run.advance(question.id, ReviewResult.SOLVED)
            assertNotNull(notebook.rate(question, ReviewResult.SOLVED, run))
        }
        assertEquals(5, requireNotNull(notebook.activeReview.first()).run.reviewed)
        assertTrue(requireNotNull(notebook.activeReview.first()).run.remaining.isEmpty())
        assertEquals(5, notebook.reviews.first().size)
    }

    @Test
    fun reviewCheckpointsFromBeforeCoachSessionsStillOpen() {
        val previous = """{"remaining":[5,9],"reviewed":1,"practice":false,"ended":false,"missed":[],"lastId":2,"receipt":null}"""
        val restored = requireNotNull(ReviewCheckpoint.decode(previous))
        assertEquals(ReviewRun(listOf(5L, 9L), reviewed = 1, lastRatedId = 2), restored.run)
    }

    @Test
    fun optionalCoachPracticeKeepsTheExistingReviewDateAndHistory() = runBlocking {
        notebook.save(null, draft().copy(prompt = "Prova sorusu"))
        val card = notebook.questions.first().single()
        assertNotNull(notebook.rate(card, ReviewResult.AGAIN))
        val scheduled = requireNotNull(notebook.find(card.id))
        val history = notebook.reviews.first()
        val summary = summarizeStudyReviews(history, rules.today())
        val plan = dailyStudyPlan(listOf(scheduled), summary.unresolvedMisses, rules.today())

        assertTrue(plan.practice)
        assertEquals(listOf(scheduled), plan.cards)
        val run = ReviewRun(plan.cards.map(Question::id), practice = plan.practice)
        notebook.saveReview(ReviewCheckpoint(run.advance(card.id, ReviewResult.SOLVED)))
        database.close()
        openDatabase()
        assertEquals(scheduled, notebook.find(card.id))
        assertEquals(history, notebook.reviews.first())
        assertEquals(1, requireNotNull(notebook.activeReview.first()).run.reviewed)
    }

    private fun openDatabase() {
        database = Room.databaseBuilder(context, NotebookDatabase::class.java, name)
            .addMigrations(notebookMigration1To2, notebookMigration2To3, notebookMigration3To4, notebookMigration4To5)
            .build()
        notebook = Notebook(database, photos, rules)
    }

    private fun testPicture(): File {
        val file = photos.createCapture()
        val bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        try {
            file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
        } finally {
            bitmap.recycle()
        }
        return file
    }

    private fun draft(photo: String? = null) = Draft(
        subject = Subject.MATEMATIK.name,
        topic = "Toplama",
        prompt = "",
        correctAnswer = "9",
        originalAnswer = "",
        source = "",
        reason = "",
        keepPhoto = true,
        stagedPhoto = photo,
    )
}
