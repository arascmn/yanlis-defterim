package tr.yanlisdefterim

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
class NotebookBackupTest {
    private lateinit var context: Context
    private lateinit var root: File
    private val databases = mutableListOf<NotebookDatabase>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        root = File(context.cacheDir, "notebook-backup-test-${UUID.randomUUID()}")
        check(root.mkdirs())
    }

    @After
    fun tearDown() {
        databases.forEach(NotebookDatabase::close)
        root.deleteRecursively()
    }

    @Test
    fun exportFromOneNotebookAndRestoreIntoAnotherPreservesDataAndKeepsLaterEdits() = runBlocking {
        val source = notebook("source")
        val destination = notebook("destination")
        val cameraFile = source.notebook.photos.createCapture()
        val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        try {
            cameraFile.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
        } finally {
            bitmap.recycle()
        }
        source.notebook.save(null, draft(photo = cameraFile.name).copy(
            prompt = "", hint = "Gölgeyi düşün", explanation = "Işık doğrusal yayılır",
            nextStep = "Bir ışın çiz", mistakeType = MistakeType.CONCEPT.name,
        ))
        val original = source.notebook.questions.first().single()
        assertTrue(source.notebook.review(original, ReviewResult.SOLVED))
        val reviewed = requireNotNull(source.notebook.find(original.id))
        val archivedPhoto = source.notebook.photos.saved(requireNotNull(reviewed.photoName)).readBytes()
        val bytes = ByteArrayOutputStream()
        assertEquals(1, source.backup.exportTo { bytes })

        assertEquals(ImportResult(1, 0, 0), destination.backup.importFrom { bytes.toByteArray().inputStream() })
        val restored = destination.notebook.questions.first().single()
        assertEquals(reviewed.backupKey, restored.backupKey)
        assertEquals(reviewed.correctAnswer, restored.correctAnswer)
        assertEquals(reviewed.dueDay, restored.dueDay)
        assertEquals(reviewed.streak, restored.streak)
        assertEquals(reviewed.hint, restored.hint)
        assertEquals(reviewed.explanation, restored.explanation)
        assertEquals(reviewed.nextStep, restored.nextStep)
        assertEquals(reviewed.mistakeType, restored.mistakeType)
        assertEquals(1L, destination.notebook.saveCount.first())
        assertEquals(1L, destination.notebook.reviewCredits.first())
        assertEquals(source.notebook.reviews.first().single().key, destination.notebook.reviews.first().single().key)
        val restoredFile = destination.notebook.photos.saved(requireNotNull(restored.photoName))
        assertArrayEquals(archivedPhoto, restoredFile.readBytes())

        destination.notebook.save(restored.id, draft().copy(correctAnswer = "Yeni cevap", prompt = ""))
        assertTrue(restoredFile.delete())
        assertEquals(ImportResult(0, 1, 1), destination.backup.importFrom { bytes.toByteArray().inputStream() })
        val kept = destination.notebook.questions.first().single()
        assertEquals("Yeni cevap", kept.correctAnswer)
        assertEquals(restored.dueDay, kept.dueDay)
        assertEquals(restored.streak, kept.streak)
        assertEquals(restored.backupKey, kept.backupKey)
        assertNotEquals(restored.photoName, kept.photoName)
        assertArrayEquals(archivedPhoto, destination.notebook.photos.saved(requireNotNull(kept.photoName)).readBytes())
    }

    @Test
    fun damagedPhotoRollsBackEveryRecoveredQuestion() = runBlocking {
        val source = notebook("source")
        val destination = notebook("destination")
        source.notebook.save(null, draft())
        val captured = source.notebook.photos.createCapture().apply { writeText("not a photo") }
        source.notebook.save(null, draft(photo = captured.name))
        val bytes = ByteArrayOutputStream()
        source.backup.exportTo { bytes }

        val outcome = runCatching { destination.backup.importFrom { bytes.toByteArray().inputStream() } }

        assertEquals(BackupException.Reason.INVALID_ARCHIVE, (outcome.exceptionOrNull() as BackupException).reason)
        assertTrue(destination.notebook.questions.first().isEmpty())
        assertEquals(0L, destination.notebook.saveCount.first())
    }

    @Test
    fun unrecognizedZipEntryIsRejectedWithoutChangingExistingQuestions() = runBlocking {
        val target = notebook("target")
        target.notebook.save(null, draft())
        val before = target.notebook.questions.first()
        val genuine = ByteArrayOutputStream()
        target.backup.exportTo { genuine }
        val tampered = ByteArrayOutputStream()
        ZipInputStream(genuine.toByteArray().inputStream()).use { input ->
            ZipOutputStream(tampered).use { output ->
                val manifest = requireNotNull(input.nextEntry)
                output.putNextEntry(ZipEntry(manifest.name))
                input.copyTo(output)
                output.closeEntry()
                output.putNextEntry(ZipEntry("../notebook.db"))
                output.write(byteArrayOf(1))
                output.closeEntry()
            }
        }

        val result = runCatching { target.backup.importFrom { tampered.toByteArray().inputStream() } }

        assertFalse(result.isSuccess)
        assertEquals(before, target.notebook.questions.first())
    }

    @Test
    fun importsVersionOneArchiveWithEmptyStudyNotesAndHistory() = runBlocking {
        val target = notebook("legacy")
        val manifest = JSONObject("""
            {
                "format":"yanlis-defterim","version":1,"lifetimeSaves":1,
                "questions":[{
                    "key":"abcdef0123456789abcdef0123456789","subject":"MATEMATIK","topic":"Toplama",
                    "prompt":"2 + 2","answer":"4","originalAnswer":"","source":"","reason":"İşlem hatası",
                    "photo":false,"dueDay":20799,"streak":2
                }]
            }
        """.trimIndent())
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            zip.putNextEntry(ZipEntry("notebook.json"))
            zip.write(manifest.toString().toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        assertEquals(ImportResult(1, 0, 0), target.backup.importFrom { bytes.toByteArray().inputStream() })
        val restored = target.notebook.questions.first().single()
        assertEquals(20799L, restored.dueDay)
        assertEquals(2, restored.streak)
        assertEquals("İşlem hatası", restored.reason)
        assertEquals("", restored.hint)
        assertEquals(0L, target.notebook.reviewCredits.first())
        assertTrue(target.notebook.reviews.first().isEmpty())
    }

    @Test
    fun previewAndCleanRestorePreserveOneHundredQuestionsAndTheirPhotosAndHistory() = runBlocking {
        val source = notebook("hundred-source")
        val destination = notebook("hundred-clean")
        val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        try {
            repeat(100) { index ->
                val photo = source.notebook.photos.createCapture()
                bitmap.eraseColor(0xff000000.toInt() or index)
                photo.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                source.notebook.save(null, draft(photo.name).copy(topic = "Konu $index", prompt = "Soru $index"))
            }
        } finally {
            bitmap.recycle()
        }
        val originals = source.notebook.questions.first()
        originals.forEach { assertTrue(source.notebook.review(it, ReviewResult.SOLVED)) }
        val reviewed = source.notebook.questions.first().associateBy(Question::backupKey)
        val archive = ByteArrayOutputStream()
        assertEquals(100, source.backup.exportTo { archive })
        val prepared = destination.backup.prepareImport { archive.toByteArray().inputStream() }
        try {
            assertEquals(ImportResult(100, 0, 0), prepared.preview)
            assertTrue(destination.notebook.questions.first().isEmpty())
            assertEquals(prepared.preview, destination.backup.applyImport(prepared))
        } finally {
            prepared.close()
        }
        val imported = destination.notebook.questions.first()
        assertEquals(100, imported.size)
        assertEquals(100, destination.notebook.reviews.first().size)
        assertEquals(source.notebook.reviews.first().map(ReviewEvent::key).toSet(),
            destination.notebook.reviews.first().map(ReviewEvent::key).toSet())
        imported.forEach { card ->
            val original = reviewed.getValue(card.backupKey)
            assertEquals(original.dueDay, card.dueDay)
            assertEquals(original.streak, card.streak)
            assertArrayEquals(source.notebook.photos.saved(requireNotNull(original.photoName)).readBytes(),
                destination.notebook.photos.saved(requireNotNull(card.photoName)).readBytes())
        }
    }

    @Test
    fun examTemplatesAndResultsSurviveBackupAndDeduplicateOnRepeatImport() = runBlocking {
        val source = notebook("exam-source")
        val destination = notebook("exam-target")
        val template = ExamTemplate("custom", "Okul denemesi", 3, listOf(ExamSection("Fen", 20)))
        val result = ExamResult("attempt", template, "Ocak denemesi", 20820, listOf(ExamAnswers(11, 6)), 386.25)
        val unscored = result.copy(id = "older", name = "Eski deneme", score = null)
        val yks = combinedYksExamTemplates.single { it.id == "yks-say" }
        val combined = ExamResult("yks-result", yks, "YKS denemesi", 20820,
            yks.sections.map { ExamAnswers(it.questions, 0) })
        source.exams.addTemplate(template)
        source.exams.save(result)
        source.exams.save(unscored)
        source.exams.save(combined)
        val output = ByteArrayOutputStream()
        source.backup.exportTo { output }
        val bytes = output.toByteArray()

        val prepared = destination.backup.prepareImport { bytes.inputStream() }
        try {
            assertEquals(ImportResult(0, 0, 0, 3, 1), prepared.preview)
            assertTrue(destination.exams.snapshot().results.isEmpty())
            assertEquals(prepared.preview, destination.backup.applyImport(prepared))
        } finally {
            prepared.close()
        }
        assertEquals(listOf(template), destination.exams.snapshot().templates)
        assertEquals(listOf(result, unscored, combined), destination.exams.snapshot().results)
        assertEquals(
            listOf(
                ExamScore(386.25, ExamScoreKind.REPORTED), ExamScore(225.0, ExamScoreKind.CUSTOM),
                ExamScore(500.0, ExamScoreKind.SAY_ESTIMATE),
            ),
            destination.exams.snapshot().results.map(ExamResult::displayScore),
        )

        destination.exams.save(result.copy(name = "Düzenlenen deneme"))
        assertEquals(ImportResult(0, 0, 0), destination.backup.importFrom { bytes.inputStream() })
        assertEquals("Düzenlenen deneme", destination.exams.snapshot().results.first { it.id == result.id }.name)
        destination.exams.delete(result.id)
        assertEquals(listOf(unscored, combined), destination.exams.snapshot().results)
    }

    @Test
    fun studySetsSurviveRestoreWithDifferentQuestionIdsAndExcludeDeletedQuestions() = runBlocking {
        val source = notebook("study-sets-source")
        val destination = notebook("study-sets-destination")
        repeat(3) { source.notebook.save(null, draft().copy(prompt = "Soru ${it + 1}")) }
        val questions = source.notebook.questions.first().sortedBy(Question::id)
        source.notebook.studySets.save("Konu tekrarı", listOf(questions[2].id, questions[0].id, questions[1].id))
        source.notebook.delete(questions[1])
        destination.notebook.save(null, draft().copy(prompt = "Daha önce eklenen soru"))
        val archive = ByteArrayOutputStream()
        assertEquals(2, source.backup.exportTo { archive })

        val prepared = destination.backup.prepareImport { archive.toByteArray().inputStream() }
        try {
            assertEquals(1, prepared.preview.studySetsAdded)
            assertEquals(1, destination.backup.applyImport(prepared).studySetsAdded)
        } finally {
            prepared.close()
        }
        val restored = destination.notebook.studySets.snapshot().single()
        assertEquals("Konu tekrarı", restored.name)
        assertEquals(listOf(questions[2].backupKey, questions[0].backupKey), restored.questionKeys)
        val byKey = destination.notebook.questions.first().associateBy(Question::backupKey)
        assertEquals(listOf("Soru 3", "Soru 1"), restored.questionKeys.map { byKey.getValue(it).prompt })
        assertNotEquals(questions[0].id, byKey.getValue(questions[0].backupKey).id)
        assertEquals(0, destination.backup.importFrom { archive.toByteArray().inputStream() }.studySetsAdded)
        assertEquals(listOf(restored), destination.notebook.studySets.snapshot())

        destination.notebook.studySets.delete(restored)
        assertTrue(destination.notebook.studySets.snapshot().isEmpty())
        assertEquals(3, destination.notebook.questions.first().size)
    }

    @Test
    fun renamedStudyListSurvivesBackupAfterItsLastQuestionIsDeleted() = runBlocking {
        val source = notebook("empty-study-set-source")
        val destination = notebook("empty-study-set-destination")
        source.notebook.save(null, draft())
        val question = source.notebook.questions.first().single()
        val store = source.notebook.studySets
        store.save("Fen", listOf(question.id))
        val original = store.snapshot().single()
        store.rename(original, "  Işık tekrarı  ")
        val renamed = store.snapshot().single()
        assertEquals(original.copy(name = "Işık tekrarı"), renamed)
        source.notebook.delete(question)

        val archive = ByteArrayOutputStream()
        assertEquals(0, source.backup.exportTo { archive })
        assertEquals(1, destination.backup.importFrom { archive.toByteArray().inputStream() }.studySetsAdded)
        assertEquals(renamed.copy(questionKeys = emptyList()), destination.notebook.studySets.snapshot().single())

        store.delete(renamed)
        val failedRename = runCatching { store.rename(renamed, "Eski liste") }
        assertTrue(failedRename.isFailure)
        assertTrue(store.snapshot().isEmpty())
    }

    private fun notebook(folder: String): Fixture {
        val data = File(root, folder).apply { mkdirs() }
        val storage = object : ContextWrapper(context) {
            override fun getFilesDir() = File(data, "files").apply { mkdirs() }
            override fun getCacheDir() = File(data, "cache").apply { mkdirs() }
        }
        val database = Room.inMemoryDatabaseBuilder(context, NotebookDatabase::class.java).build()
            .also(databases::add)
        val photos = QuestionPhotos(storage)
        return Fixture(Notebook(database, photos), NotebookBackup(database, photos, storage.cacheDir), ExamStore(database))
    }

    private fun draft(photo: String? = null) = Draft(
        subject = Subject.FEN.name,
        topic = "Işık",
        prompt = "Işığın yönü?",
        correctAnswer = "Doğrusal",
        originalAnswer = "",
        source = "Deneme",
        reason = "",
        keepPhoto = true,
        stagedPhoto = photo,
    )

    private data class Fixture(val notebook: Notebook, val backup: NotebookBackup, val exams: ExamStore)
}
