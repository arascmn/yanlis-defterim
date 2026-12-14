package tr.yanlisdefterim

import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.LocalDate
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

private const val FORMAT = "yanlis-defterim"
private const val MANIFEST = "notebook.json"
private const val MANIFEST_LIMIT = 8L * 1024 * 1024
private const val PHOTO_LIMIT = 32L * 1024 * 1024
private val questionKey = Regex("[0-9a-f]{32}")

class BackupException(val reason: Reason) : IOException(reason.name) {
    enum class Reason { INVALID_ARCHIVE, NEWER_FORMAT, MISSING_PHOTO, FILE_TOO_LARGE }
}

data class ImportResult(val added: Int, val kept: Int, val photosRecovered: Int)

class NotebookBackup(
    private val database: NotebookDatabase,
    private val photos: QuestionPhotos,
    private val cacheDir: File,
) {
    private val dao = database.questions()

    suspend fun exportTo(openDestination: () -> OutputStream): Int = withContext(Dispatchers.IO) {
        val job = coroutineContext
        val temporary = File.createTempFile("notebook-export-", ".zip", cacheDir)
        try {
            val rows = database.withTransaction {
                val questions = dao.allForBackup()
                val manifest = JSONObject()
                    .put("format", FORMAT)
                    .put("version", 1)
                    .put("lifetimeSaves", dao.saveCount())
                    .put("questions", JSONArray(questions.map(Question::toJson)))
                    .toString().toByteArray(Charsets.UTF_8)
                if (manifest.size > MANIFEST_LIMIT) throw BackupException(BackupException.Reason.FILE_TOO_LARGE)
                ZipOutputStream(temporary.outputStream().buffered()).use { zip ->
                    zip.putNextEntry(ZipEntry(MANIFEST))
                    zip.write(manifest)
                    zip.closeEntry()
                    for (question in questions) {
                        job.ensureActive()
                        val image = question.photoName?.let(photos::saved) ?: continue
                        if (!image.isFile || image.length() == 0L) {
                            throw BackupException(BackupException.Reason.MISSING_PHOTO)
                        }
                        if (image.length() > PHOTO_LIMIT) throw BackupException(BackupException.Reason.FILE_TOO_LARGE)
                        zip.putNextEntry(ZipEntry(photoEntry(question.backupKey)))
                        image.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                    }
                }
                questions.size
            }
            job.ensureActive()
            openDestination().use { output -> temporary.inputStream().use { it.copyTo(output) } }
            rows
        } finally {
            temporary.delete()
        }
    }

    suspend fun importFrom(openSource: () -> InputStream): ImportResult = withContext(Dispatchers.IO) {
        val job = coroutineContext
        val temporary = File.createTempFile("notebook-import-", ".zip", cacheDir)
        try {
            openSource().use { input ->
                temporary.outputStream().buffered().use { output ->
                    input.copyWithLimit(output, cacheDir.usableSpace) { job.ensureActive() }
                }
            }
            val parsed = readArchive(temporary)
            withContext(NonCancellable) { restore(parsed) }
        } finally {
            temporary.delete()
        }
    }

    private fun readArchive(file: File): Archive {
        try {
            ZipFile(file).use { zip ->
                val names = zip.entries().asSequence().map(ZipEntry::getName).toList()
                check(names.toSet().size == names.size)
                val manifest = requireNotNull(zip.getEntry(MANIFEST))
                check(manifest.size in 1..MANIFEST_LIMIT)
                val json = zip.getInputStream(manifest).use { input ->
                    val buffer = java.io.ByteArrayOutputStream()
                    val crc = input.copyWithLimit(buffer, MANIFEST_LIMIT)
                    check(crc == manifest.crc && buffer.size().toLong() == manifest.size)
                    JSONObject(buffer.toString("UTF-8"))
                }
                check(json.getString("format") == FORMAT)
                val version = json.exactLong("version")
                if (version > 1) throw BackupException(BackupException.Reason.NEWER_FORMAT)
                check(version == 1L)
                val saves = json.exactLong("lifetimeSaves")
                val questions = json.getJSONArray("questions").let { rows ->
                    List(rows.length()) { QuestionFromArchive.read(rows.getJSONObject(it)) }
                }
                check(saves in questions.size.toLong()..Int.MAX_VALUE.toLong())
                check(questions.map { it.question.backupKey }.toSet().size == questions.size)
                val expected = questions.filter { it.hasPhoto }.map { photoEntry(it.question.backupKey) }.toSet()
                check(names.toSet() == expected + MANIFEST)
                check(expected.all { name -> zip.getEntry(name).size in 1..PHOTO_LIMIT })
                return Archive(file, questions, saves)
            }
        } catch (error: BackupException) {
            throw error
        } catch (_: Exception) {
            throw BackupException(BackupException.Reason.INVALID_ARCHIVE)
        }
    }

    private suspend fun restore(archive: Archive): ImportResult {
        val copied = mutableListOf<String>()
        val zip = ZipFile(archive.file)
        try {
            return database.withTransaction {
                var added = 0
                var kept = 0
                var repaired = 0
                for (record in archive.questions) {
                    val question = record.question
                    val existing = dao.findByBackupKey(question.backupKey)
                    if (existing == null) {
                        val photo = if (record.hasPhoto) copyPhoto(zip, question.backupKey, copied) else null
                        dao.insert(question.copy(photoName = photo))
                        added++
                    } else {
                        val missingPhoto = existing.photoName?.let { !photos.saved(it).isFile } == true
                        if (record.hasPhoto && (missingPhoto || (existing.photoName == null && existing.prompt.isBlank()))) {
                            val restored = copyPhoto(zip, question.backupKey, copied)
                            dao.restorePhoto(existing.id, restored)
                            repaired++
                        }
                        kept++
                    }
                }
                dao.initializeSaveCount()
                dao.preserveSaveCount(maxOf(archive.saves, dao.questionCount()))
                ImportResult(added, kept, repaired)
            }
        } catch (error: Exception) {
            copied.forEach { photos.saved(it).delete() }
            throw error
        } finally {
            runCatching { zip.close() }
        }
    }

    private fun copyPhoto(zip: ZipFile, key: String, copied: MutableList<String>): String {
        val entry = zip.getEntry(photoEntry(key))
        val temporary = File.createTempFile("notebook-photo-", ".tmp", cacheDir)
        try {
            val crc = zip.getInputStream(entry).use { input ->
                temporary.outputStream().use { output -> input.copyWithLimit(output, PHOTO_LIMIT) }
            }
            if (crc != entry.crc || temporary.length() != entry.size || decodePhoto(temporary, 128) == null) {
                throw BackupException(BackupException.Reason.INVALID_ARCHIVE)
            }
            return temporary.inputStream().use(photos::publish).also(copied::add)
        } finally {
            temporary.delete()
        }
    }
}

private data class Archive(val file: File, val questions: List<QuestionFromArchive>, val saves: Long)

private data class QuestionFromArchive(val question: Question, val hasPhoto: Boolean) {
    companion object {
        fun read(json: JSONObject): QuestionFromArchive {
            val key = json.getString("key")
            val subject = json.getString("subject")
            val prompt = json.getString("prompt")
            val answer = json.getString("answer")
            val photo = json.get("photo") as Boolean
            val day = if (json.isNull("dueDay")) null else json.exactLong("dueDay").also(LocalDate::ofEpochDay)
            val streak = json.exactLong("streak")
            check(key.matches(questionKey) && Subject.entries.any { it.name == subject })
            check(photo || prompt.isNotBlank())
            check(streak in 0L..3L)
            check(if (answer.isBlank()) day == null && streak == 0L else (day == null) == (streak == 3L))
            return QuestionFromArchive(
                Question(
                    subject = subject,
                    topic = json.getString("topic"),
                    prompt = prompt,
                    correctAnswer = answer,
                    originalAnswer = json.getString("originalAnswer"),
                    source = json.getString("source"),
                    reason = json.getString("reason"),
                    photoName = null,
                    dueDay = day,
                    streak = streak.toInt(),
                    backupKey = key,
                ),
                hasPhoto = photo,
            )
        }
    }
}

private fun JSONObject.exactLong(key: String): Long = when (val value = get(key)) {
    is Int -> value.toLong()
    is Long -> value
    else -> error("Expected integer")
}

private fun Question.toJson() = JSONObject()
    .put("key", backupKey)
    .put("subject", subject)
    .put("topic", topic)
    .put("prompt", prompt)
    .put("answer", correctAnswer)
    .put("originalAnswer", originalAnswer)
    .put("source", source)
    .put("reason", reason)
    .put("photo", photoName != null)
    .put("dueDay", dueDay ?: JSONObject.NULL)
    .put("streak", streak)

private fun photoEntry(key: String) = "photos/$key"

private fun InputStream.copyWithLimit(output: OutputStream, limit: Long, checkActive: () -> Unit = {}): Long {
    val checksum = CRC32()
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var bytes = 0L
    while (true) {
        checkActive()
        val count = read(buffer)
        if (count < 0) return checksum.value
        bytes += count
        if (bytes > limit) throw BackupException(BackupException.Reason.FILE_TOO_LARGE)
        checksum.update(buffer, 0, count)
        output.write(buffer, 0, count)
    }
}
