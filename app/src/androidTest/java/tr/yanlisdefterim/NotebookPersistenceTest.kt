package tr.yanlisdefterim

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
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
        }
        photos = QuestionPhotos(storage)
        openDatabase()
    }

    @After
    fun tearDown() {
        database.close()
        context.deleteDatabase(name)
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
            """.trimIndent(), arrayOf(photo, rules.today() + 7))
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

    private fun openDatabase() {
        database = Room.databaseBuilder(context, NotebookDatabase::class.java, name)
            .addMigrations(notebookMigration1To2, notebookMigration2To3)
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
