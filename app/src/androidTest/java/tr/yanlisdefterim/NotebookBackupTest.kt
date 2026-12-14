package tr.yanlisdefterim

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
        source.notebook.save(null, draft(photo = cameraFile.name).copy(prompt = ""))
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
        assertEquals(1L, destination.notebook.saveCount.first())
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

    private fun notebook(folder: String): Fixture {
        val data = File(root, folder).apply { mkdirs() }
        val storage = object : ContextWrapper(context) {
            override fun getFilesDir() = File(data, "files").apply { mkdirs() }
            override fun getCacheDir() = File(data, "cache").apply { mkdirs() }
        }
        val database = Room.inMemoryDatabaseBuilder(context, NotebookDatabase::class.java).build()
            .also(databases::add)
        val photos = QuestionPhotos(storage)
        return Fixture(Notebook(database, photos), NotebookBackup(database, photos, storage.cacheDir))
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

    private data class Fixture(val notebook: Notebook, val backup: NotebookBackup)
}
