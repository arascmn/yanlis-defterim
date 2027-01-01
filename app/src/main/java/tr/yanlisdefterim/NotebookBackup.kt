package tr.yanlisdefterim

import android.os.StatFs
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
private const val BACKUP_VERSION = 4
private const val MANIFEST = "notebook.json"
private const val MANIFEST_LIMIT = 8L * 1024 * 1024
private const val PHOTO_LIMIT = 32L * 1024 * 1024

class BackupException(val reason: Reason) : IOException(reason.name) {
    enum class Reason { INVALID_ARCHIVE, NEWER_FORMAT, MISSING_PHOTO, FILE_TOO_LARGE }
}

data class ImportResult(
    val added: Int,
    val kept: Int,
    val photosRecovered: Int,
    val examResultsAdded: Int = 0,
    val examTemplatesAdded: Int = 0,
    val studySetsAdded: Int = 0,
)

class PreparedImport internal constructor(internal val file: File, val preview: ImportResult) {
    fun close() { file.delete() }
}

class NotebookBackup(
    private val database: NotebookDatabase,
    private val photos: QuestionPhotos,
    private val cacheDir: File,
) {
    private val dao = database.questions()
    private val exams = ExamStore(database)
    private val studySets = StudySetStore(database)

    suspend fun exportTo(openDestination: () -> OutputStream): Int = withContext(Dispatchers.IO) {
        val job = coroutineContext
        val temporary = File.createTempFile("notebook-export-", ".zip", cacheDir)
        try {
            val rows = database.withTransaction {
                val questions = dao.allForBackup()
                val reviews = dao.reviewsForBackup().groupBy(ReviewEvent::questionId)
                val examNotebook = exams.snapshot()
                val availableKeys = questions.mapTo(mutableSetOf(), Question::backupKey)
                // Export in insertion order so a restore keeps the newest list first.
                val savedSets = studySets.snapshot().asReversed().map { set ->
                    set.copy(questionKeys = set.questionKeys.filter(availableKeys::contains))
                }
                val hasExams = examNotebook.templates.isNotEmpty() || examNotebook.results.isNotEmpty()
                val version = when {
                    examNotebook.results.any { it.score != null } -> BACKUP_VERSION
                    hasExams -> 3
                    else -> 2
                }
                val manifest = JSONObject()
                    .put("format", FORMAT)
                    .put("version", version)
                    .put("lifetimeSaves", dao.saveCount())
                    .put("reviewCredits", dao.reviewCredits())
                    .put("questions", JSONArray(questions.map { it.toJson(reviews[it.id].orEmpty()) }))
                    .apply { if (hasExams) put("examNotebook", examNotebook.toJson()) }
                    .apply { if (savedSets.isNotEmpty()) put("studySets", JSONArray(savedSets.map(StudySet::toJson))) }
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

    suspend fun importFrom(openSource: () -> InputStream): ImportResult {
        val prepared = prepareImport(openSource)
        return try {
            applyImport(prepared)
        } finally {
            prepared.close()
        }
    }

    suspend fun prepareImport(openSource: () -> InputStream): PreparedImport = withContext(Dispatchers.IO) {
        val job = coroutineContext
        val temporary = File.createTempFile("notebook-import-", ".zip", cacheDir)
        try {
            openSource().use { input ->
                temporary.outputStream().buffered().use { output ->
                    val available = StatFs(cacheDir.path).availableBytes
                    input.copyWithLimit(output, available) { job.ensureActive() }
                }
            }
            val archive = readArchive(temporary)
            ZipFile(temporary).use { zip ->
                archive.questions.filter(QuestionFromArchive::hasPhoto).forEach { record ->
                    job.ensureActive()
                    withValidatedPhoto(zip, record.question.backupKey) {}
                }
            }
            val preview = database.withTransaction {
                val existing = dao.allForBackup().associateBy(Question::backupKey)
                val kept = archive.questions.count { it.question.backupKey in existing }
                val repaired = archive.questions.count { record ->
                    existing[record.question.backupKey]?.let { shouldRestorePhoto(record, it) } == true
                }
                val currentExams = exams.snapshot()
                val mergedExams = currentExams.merge(archive.examNotebook)
                ImportResult(
                    archive.questions.size - kept, kept, repaired,
                    mergedExams.results.size - currentExams.results.size,
                    mergedExams.templates.size - currentExams.templates.size,
                    countNewStudySets(archive.studySets),
                )
            }
            PreparedImport(temporary, preview)
        } catch (error: Exception) {
            temporary.delete()
            throw error
        }
    }

    suspend fun applyImport(prepared: PreparedImport): ImportResult =
        withContext(Dispatchers.IO + NonCancellable) { restore(readArchive(prepared.file)) }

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
                if (version > BACKUP_VERSION) throw BackupException(BackupException.Reason.NEWER_FORMAT)
                check(version in 1L..BACKUP_VERSION.toLong())
                val saves = json.exactLong("lifetimeSaves")
                val credits = if (version >= 2) json.exactLong("reviewCredits") else 0L
                check(credits in 0L..Int.MAX_VALUE.toLong())
                val questions = json.getJSONArray("questions").let { rows ->
                    List(rows.length()) { QuestionFromArchive.read(rows.getJSONObject(it), version) }
                }
                check(saves in questions.size.toLong()..Int.MAX_VALUE.toLong())
                check(questions.map { it.question.backupKey }.toSet().size == questions.size)
                val eventKeys = questions.flatMap { it.reviews.map(ReviewEvent::key) }
                check(eventKeys.toSet().size == eventKeys.size)
                val expected = questions.filter { it.hasPhoto }.map { photoEntry(it.question.backupKey) }.toSet()
                check(names.toSet() == expected + MANIFEST)
                check(expected.all { name -> zip.getEntry(name).size in 1..PHOTO_LIMIT })
                val examNotebook = if (version >= 3) json.getJSONObject("examNotebook").toExamNotebook() else ExamNotebook()
                val sets = if (json.has("studySets")) {
                    val rows = json.getJSONArray("studySets")
                    List(rows.length()) { rows.getJSONObject(it).toStudySet() }.also { parsed ->
                        val available = questions.mapTo(mutableSetOf()) { it.question.backupKey }
                        check(parsed.distinctBy(StudySet::key).size == parsed.size)
                        check(parsed.all { it.questionKeys.all(available::contains) })
                    }
                } else emptyList()
                return Archive(file, questions, saves, credits, examNotebook, sets)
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
                        val id = dao.insert(question.copy(photoName = photo))
                        record.reviews.forEach { dao.insertReview(it.copy(questionId = id)) }
                        added++
                    } else {
                        if (shouldRestorePhoto(record, existing)) {
                            val restored = copyPhoto(zip, question.backupKey, copied)
                            dao.restorePhoto(existing.id, restored)
                            repaired++
                        }
                        kept++
                    }
                }
                dao.initializeSaveCount()
                dao.preserveSaveCount(maxOf(archive.saves, dao.questionCount()))
                dao.preserveReviewCredits(maxOf(archive.credits, dao.solvedReviewCount()))
                val currentExams = exams.snapshot()
                val mergedExams = currentExams.merge(archive.examNotebook)
                exams.import(archive.examNotebook)
                val addedSets = countNewStudySets(archive.studySets)
                studySets.import(archive.studySets)
                ImportResult(
                    added, kept, repaired,
                    mergedExams.results.size - currentExams.results.size,
                    mergedExams.templates.size - currentExams.templates.size,
                    addedSets,
                )
            }
        } catch (error: Exception) {
            copied.forEach { photos.saved(it).delete() }
            throw error
        } finally {
            runCatching { zip.close() }
        }
    }

    private suspend fun countNewStudySets(incoming: List<StudySet>): Int {
        if (incoming.isEmpty()) return 0
        val keys = studySets.snapshot().mapTo(mutableSetOf(), StudySet::key)
        return incoming.count { it.key !in keys }
    }

    private fun shouldRestorePhoto(record: QuestionFromArchive, existing: Question): Boolean {
        val missingPhoto = existing.photoName?.let { !photos.saved(it).isFile } ?: existing.prompt.isBlank()
        return record.hasPhoto && missingPhoto
    }

    private fun copyPhoto(zip: ZipFile, key: String, copied: MutableList<String>): String =
        withValidatedPhoto(zip, key) { temporary ->
            temporary.inputStream().use(photos::publish).also(copied::add)
        }

    private fun <T> withValidatedPhoto(zip: ZipFile, key: String, use: (File) -> T): T {
        val entry = zip.getEntry(photoEntry(key))
        val temporary = File.createTempFile("notebook-photo-", ".tmp", cacheDir)
        try {
            val crc = zip.getInputStream(entry).use { input ->
                temporary.outputStream().use { output -> input.copyWithLimit(output, PHOTO_LIMIT) }
            }
            if (crc != entry.crc || temporary.length() != entry.size) {
                throw BackupException(BackupException.Reason.INVALID_ARCHIVE)
            }
            val bitmap = decodePhoto(temporary, 128) ?: throw BackupException(BackupException.Reason.INVALID_ARCHIVE)
            bitmap.recycle()
            return use(temporary)
        } finally {
            temporary.delete()
        }
    }
}

private data class Archive(
    val file: File,
    val questions: List<QuestionFromArchive>,
    val saves: Long,
    val credits: Long,
    val examNotebook: ExamNotebook,
    val studySets: List<StudySet>,
)

private data class QuestionFromArchive(
    val question: Question,
    val hasPhoto: Boolean,
    val reviews: List<ReviewEvent>,
) {
    companion object {
        fun read(json: JSONObject, version: Long): QuestionFromArchive {
            val key = json.getString("key")
            val subject = json.getString("subject")
            val prompt = json.getString("prompt")
            val answer = json.getString("answer")
            val photo = json.get("photo") as Boolean
            val day = if (json.isNull("dueDay")) null else json.exactLong("dueDay").also(LocalDate::ofEpochDay)
            val streak = json.exactLong("streak")
            check(key.matches(notebookKeyPattern) && Subject.entries.any { it.name == subject })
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
                    hint = if (version >= 2) json.getString("hint") else "",
                    explanation = if (version >= 2) json.getString("explanation") else "",
                    nextStep = if (version >= 2) json.getString("nextStep") else "",
                    mistakeType = if (version >= 2) json.getString("mistakeType") else "",
                ),
                hasPhoto = photo,
                reviews = if (version < 2) emptyList() else json.getJSONArray("reviews").let { events ->
                    List(events.length()) { index ->
                        val event = events.getJSONObject(index)
                        val eventKey = event.getString("key")
                        val eventDay = event.exactLong("day").also(LocalDate::ofEpochDay)
                        val result = event.getString("result")
                        check(eventKey.matches(notebookKeyPattern) && ReviewResult.entries.any { it.name == result })
                        ReviewEvent(eventKey, 0, eventDay, result)
                    }
                },
            )
        }
    }
}

private fun JSONObject.exactLong(key: String): Long = when (val value = get(key)) {
    is Int -> value.toLong()
    is Long -> value
    else -> error("Expected integer")
}

private fun Question.toJson(reviews: List<ReviewEvent>) = JSONObject()
    .put("key", backupKey)
    .put("subject", subject)
    .put("topic", topic)
    .put("prompt", prompt)
    .put("answer", correctAnswer)
    .put("originalAnswer", originalAnswer)
    .put("source", source)
    .put("reason", reason)
    .put("hint", hint)
    .put("explanation", explanation)
    .put("nextStep", nextStep)
    .put("mistakeType", mistakeType)
    .put("photo", photoName != null)
    .put("dueDay", dueDay ?: JSONObject.NULL)
    .put("streak", streak)
    .put("reviews", JSONArray(reviews.map { event ->
        JSONObject().put("key", event.key).put("day", event.day).put("result", event.result)
    }))

private fun photoEntry(key: String) = "photos/$key"

internal fun InputStream.copyWithLimit(output: OutputStream, limit: Long, checkActive: () -> Unit = {}): Long {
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
