package tr.yanlisdefterim

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.time.Clock
import java.time.LocalDate
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONObject

enum class Subject(val label: String) {
    TURKCE("Türkçe"),
    MATEMATIK("Matematik"),
    FEN("Fen Bilimleri"),
    INKILAP("T.C. İnkılap Tarihi ve Atatürkçülük"),
    DIN("Din Kültürü ve Ahlak Bilgisi"),
    INGILIZCE("İngilizce");

    companion object {
        fun labelFor(id: String) = entries.firstOrNull { it.name == id }?.label ?: id
    }
}

@Entity(tableName = "questions", indices = [Index(value = ["backupKey"], unique = true)])
data class Question(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val subject: String,
    val topic: String,
    val prompt: String,
    val correctAnswer: String,
    val originalAnswer: String,
    val source: String,
    val reason: String,
    val photoName: String?,
    val dueDay: Long?,
    val streak: Int = 0,
    @ColumnInfo(defaultValue = "''") val backupKey: String = newBackupKey(),
    @ColumnInfo(defaultValue = "''") val hint: String = "",
    @ColumnInfo(defaultValue = "''") val explanation: String = "",
    @ColumnInfo(defaultValue = "''") val nextStep: String = "",
    @ColumnInfo(defaultValue = "''") val mistakeType: String = "",
) {
    val hasAnswer: Boolean get() = correctAnswer.isNotBlank()
    val title: String get() = topic.ifBlank {
        prompt.lineSequence().firstOrNull { it.isNotBlank() }?.take(72) ?: "Fotoğraflı soru"
    }
}

@Entity(tableName = "reward_progress")
data class RewardProgress(
    @PrimaryKey val id: Int,
    val saves: Long,
    @ColumnInfo(defaultValue = "0") val reviewCredits: Long = 0,
)

@Entity(
    tableName = "review_events",
    indices = [Index("questionId")],
    foreignKeys = [ForeignKey(
        entity = Question::class,
        parentColumns = ["id"],
        childColumns = ["questionId"],
        onDelete = ForeignKey.CASCADE,
    )],
)
data class ReviewEvent(
    @PrimaryKey val key: String,
    val questionId: Long,
    val day: Long,
    val result: String,
)

internal fun newBackupKey(): String = UUID.randomUUID().toString().replace("-", "")

@Entity(tableName = "local_state")
data class LocalState(@PrimaryKey val name: String, val payload: String)

@Dao
interface QuestionDao {
    @Query("SELECT payload FROM local_state WHERE name = :name")
    fun observeLocalState(name: String): Flow<String?>

    @Query("SELECT * FROM local_state WHERE name LIKE 'exam:%' ORDER BY rowid")
    fun observeExamState(): Flow<List<LocalState>>

    @Query("SELECT * FROM local_state WHERE name LIKE 'exam:%' ORDER BY rowid")
    suspend fun readExamState(): List<LocalState>

    @Query("SELECT * FROM local_state WHERE name LIKE 'study-set:%' ORDER BY rowid DESC")
    fun observeStudySets(): Flow<List<LocalState>>

    @Query("SELECT * FROM local_state WHERE name LIKE 'study-set:%' ORDER BY rowid DESC")
    suspend fun readStudySets(): List<LocalState>

    @Insert(onConflict = androidx.room.OnConflictStrategy.IGNORE)
    suspend fun insertLocalState(state: LocalState)

    @Upsert
    suspend fun writeLocalState(state: LocalState)

    @Update
    suspend fun updateLocalState(state: LocalState): Int

    @Query("DELETE FROM local_state WHERE name = :name")
    suspend fun clearLocalState(name: String)

    @Query("SELECT * FROM review_events ORDER BY day DESC, rowid DESC")
    fun observeReviews(): Flow<List<ReviewEvent>>

    @Query("SELECT * FROM review_events ORDER BY rowid")
    suspend fun reviewsForBackup(): List<ReviewEvent>

    @Query("SELECT COUNT(*) FROM review_events WHERE result = 'SOLVED'")
    suspend fun solvedReviewCount(): Long

    @Query("SELECT key FROM review_events WHERE questionId = :id ORDER BY rowid DESC LIMIT 1")
    suspend fun latestReviewKey(id: Long): String?

    @Query("UPDATE questions SET mistakeType = COALESCE(:type, mistakeType), nextStep = COALESCE(:note, nextStep) WHERE id = :id")
    suspend fun addCorrection(id: Long, type: String?, note: String?)

    @Insert
    suspend fun insertReview(event: ReviewEvent)

    @Query("DELETE FROM review_events WHERE `key` = :key")
    suspend fun deleteReview(key: String)

    @Query("SELECT * FROM questions ORDER BY id DESC")
    fun observeAll(): Flow<List<Question>>

    @Query("SELECT * FROM questions ORDER BY id")
    suspend fun allForBackup(): List<Question>

    @Query("SELECT * FROM questions WHERE backupKey = :key")
    suspend fun findByBackupKey(key: String): Question?

    @Query("UPDATE questions SET photoName = :photo WHERE id = :id")
    suspend fun restorePhoto(id: Long, photo: String)

    @Query("SELECT COALESCE((SELECT reviewCredits FROM reward_progress WHERE id = 1), 0)")
    fun observeReviewCredits(): Flow<Long>

    @Query("SELECT COALESCE((SELECT reviewCredits FROM reward_progress WHERE id = 1), 0)")
    suspend fun reviewCredits(): Long

    @Query("UPDATE reward_progress SET reviewCredits = MAX(0, reviewCredits + :change) WHERE id = 1")
    suspend fun changeReviewCredits(change: Int)

    @Query("UPDATE reward_progress SET reviewCredits = MAX(reviewCredits, :minimum) WHERE id = 1")
    suspend fun preserveReviewCredits(minimum: Long)

    @Query("UPDATE reward_progress SET saves = MAX(saves, :minimum) WHERE id = 1")
    suspend fun preserveSaveCount(minimum: Long)

    @Query("SELECT COUNT(*) FROM questions")
    suspend fun questionCount(): Long

    @Query("SELECT COUNT(*) FROM questions WHERE dueDay <= :today AND trim(correctAnswer) <> ''")
    suspend fun countDue(today: Long): Int

    @Query("SELECT COALESCE((SELECT saves FROM reward_progress WHERE id = 1), 0)")
    fun observeSaveCount(): Flow<Long>

    @Query("SELECT COALESCE((SELECT saves FROM reward_progress WHERE id = 1), 0)")
    suspend fun saveCount(): Long

    @Query("INSERT OR IGNORE INTO reward_progress (id, saves) VALUES (1, 0)")
    suspend fun initializeSaveCount()

    @Query("UPDATE reward_progress SET saves = saves + 1 WHERE id = 1")
    suspend fun increaseSaveCount()

    @Query("SELECT * FROM questions WHERE id = :id")
    suspend fun find(id: Long): Question?

    @Insert
    suspend fun insert(question: Question): Long

    @Update
    suspend fun update(question: Question): Int

    @Query("DELETE FROM questions WHERE id = :id")
    suspend fun delete(id: Long): Int

    @Query("""
        UPDATE questions SET streak = :nextStreak, dueDay = :nextDay
        WHERE id = :id AND streak = :previousStreak AND dueDay IS :previousDay
            AND correctAnswer = :answer
    """)
    suspend fun updateReview(
        id: Long,
        answer: String,
        previousStreak: Int,
        previousDay: Long?,
        nextStreak: Int,
        nextDay: Long?,
    ): Int
}

@Database(entities = [Question::class, RewardProgress::class, ReviewEvent::class, LocalState::class], version = 5, exportSchema = true)
abstract class NotebookDatabase : RoomDatabase() {
    abstract fun questions(): QuestionDao
}

internal val notebookMigration1To2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS reward_progress (id INTEGER NOT NULL PRIMARY KEY, saves INTEGER NOT NULL)")
        db.execSQL("INSERT INTO reward_progress (id, saves) SELECT 1, COUNT(*) FROM questions")
    }
}

internal val notebookMigration2To3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE questions ADD COLUMN backupKey TEXT NOT NULL DEFAULT ''")
        db.execSQL("UPDATE questions SET backupKey = lower(hex(randomblob(16)))")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_questions_backupKey ON questions (backupKey)")
    }
}

internal val notebookMigration3To4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE reward_progress ADD COLUMN reviewCredits INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE questions ADD COLUMN hint TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE questions ADD COLUMN explanation TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE questions ADD COLUMN nextStep TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE questions ADD COLUMN mistakeType TEXT NOT NULL DEFAULT ''")
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS review_events (
                `key` TEXT NOT NULL PRIMARY KEY, questionId INTEGER NOT NULL, day INTEGER NOT NULL, result TEXT NOT NULL,
                FOREIGN KEY(questionId) REFERENCES questions(id) ON UPDATE NO ACTION ON DELETE CASCADE
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX IF NOT EXISTS index_review_events_questionId ON review_events (questionId)")
    }
}

internal val notebookMigration4To5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS local_state (name TEXT NOT NULL PRIMARY KEY, payload TEXT NOT NULL)")
    }
}

class NotebookApplication : Application() {
    private val database by lazy {
        Room.databaseBuilder(this, NotebookDatabase::class.java, "notebook.db")
            .addMigrations(notebookMigration1To2, notebookMigration2To3, notebookMigration3To4, notebookMigration4To5)
            .build()
    }
    private val photos by lazy { QuestionPhotos(this) }
    val notebook by lazy { Notebook(database, photos) }
    internal val exams by lazy { ExamStore(database) }
    val backup by lazy { NotebookBackup(database, photos, cacheDir) }
    val appearance by lazy { AppearanceSettings(this) }
}

class NotebookModel(application: Application) : AndroidViewModel(application) {
    private val app = application as NotebookApplication
    val notebook = app.notebook
    val appearance = app.appearance
}

data class Draft(
    val subject: String,
    val topic: String,
    val prompt: String,
    val correctAnswer: String,
    val originalAnswer: String,
    val source: String,
    val reason: String,
    val keepPhoto: Boolean,
    val stagedPhoto: String?,
    val hint: String = "",
    val explanation: String = "",
    val nextStep: String = "",
    val mistakeType: String = "",
) {
    val validSubject get() = Subject.entries.any { it.name == subject }
    internal val hasDraftContent get() = stagedPhoto != null || listOf(
        subject, topic, prompt, correctAnswer, originalAnswer, source, reason, hint, explanation, nextStep, mistakeType,
    ).any(String::isNotBlank)
}

enum class MistakeType(val label: String) {
    CONCEPT("Konu eksiği"),
    READING("Soruyu yanlış okudum"),
    CALCULATION("İşlem hatası"),
    TIME("Süre yetmedi"),
    GUESS("Tahmin ettim");

    companion object {
        fun labelFor(id: String) = entries.firstOrNull { it.name == id }?.label
    }
}

enum class ReviewResult { AGAIN, SOLVED }

data class ReviewCorrection(val type: MistakeType?, val note: String)

data class ReviewSchedule(val streak: Int, val dueDay: Long?) : java.io.Serializable

data class ReviewReceipt(
    val id: Long,
    val answer: String,
    val eventKey: String,
    val result: ReviewResult,
    val unlockedReward: Boolean,
    val previous: ReviewSchedule,
    val next: ReviewSchedule,
) : java.io.Serializable

class ReviewRules(private val fixedClock: Clock? = null) {
    fun today(): Long = (fixedClock?.let(LocalDate::now) ?: LocalDate.now()).toEpochDay()

    fun after(streak: Int, result: ReviewResult, today: Long = today()): ReviewSchedule {
        if (result == ReviewResult.AGAIN) return ReviewSchedule(0, today + 1)
        return when (streak) {
            0 -> ReviewSchedule(1, today + 3)
            1 -> ReviewSchedule(2, today + 7)
            else -> ReviewSchedule(3, null)
        }
    }
}

internal fun Question.isDue(today: Long): Boolean = hasAnswer && dueDay != null && dueDay <= today

fun dueQuestions(questions: List<Question>, today: Long): List<Question> =
    questions.filter { it.isDue(today) }
        .sortedWith(compareBy(Question::dueDay, Question::id))

private val turkish = Locale.forLanguageTag("tr-TR")

fun searchKey(value: String): String = value.trim().lowercase(turkish).replace('ı', 'i')

private val wordBreak = Regex("""\s+""")

internal class NotebookSearch(query: String) {
    private val terms = if (query.isBlank()) emptyList() else searchKey(query).split(wordBreak)

    fun matches(question: Question): Boolean {
        if (terms.isEmpty()) return true
        val prompt = searchKey(question.prompt)
        val topic = searchKey(question.topic)
        val source = searchKey(question.source)
        val subject = searchKey(Subject.labelFor(question.subject))
        return terms.all { it in prompt || it in topic || it in source || it in subject }
    }
}

internal fun nextPendingQuestionId(entries: List<Question>, currentId: Long?, subject: String, query: String): Long? {
    val currentSubject = entries.firstOrNull { it.id == currentId }?.subject
    val search = NotebookSearch(query)
    var first: Long? = null
    for (card in entries) {
        if (card.id == currentId || card.hasAnswer || (subject.isNotEmpty() && card.subject != subject)) continue
        if (!search.matches(card)) continue
        if (currentSubject == null || card.subject == currentSubject) return card.id
        if (first == null) first = card.id
    }
    return first
}

data class SaveReceipt(val saves: Long)

private data class SaveChange(val previousPhoto: String?, val receipt: SaveReceipt?)

class Notebook(
    private val database: NotebookDatabase,
    val photos: QuestionPhotos,
    private val rules: ReviewRules = ReviewRules(),
) {
    private val dao = database.questions()
    internal val studySets = StudySetStore(database)
    val questions = dao.observeAll()
    val reviews = dao.observeReviews()
    val saveCount = dao.observeSaveCount()
    val reviewCredits = dao.observeReviewCredits()

    suspend fun find(id: Long): Question? = dao.find(id)

    suspend fun countDue(): Int = dao.countDue(rules.today())

    suspend fun save(id: Long?, draft: Draft): SaveReceipt? = withContext(Dispatchers.IO + NonCancellable) {
        require(draft.validSubject)
        val captureKey = draft.stagedPhoto?.takeIf { id == null }?.let {
            UUID.nameUUIDFromBytes(it.toByteArray(Charsets.UTF_8)).toString().replace("-", "")
        }
        if (captureKey != null && dao.findByBackupKey(captureKey) != null) {
            photos.discard(draft.stagedPhoto)
            photos.clearDraft()
            return@withContext null
        }
        val copiedPhoto = draft.stagedPhoto?.let(photos::publish)
        val change = try {
            database.withTransaction {
                val existing = id?.let { dao.find(it) ?: throw IOException("Question missing") }
                val retainedPhoto = existing?.photoName?.takeIf { draft.keepPhoto && photos.saved(it).isFile }
                val photo = copiedPhoto ?: retainedPhoto
                require(draft.prompt.isNotBlank() || photo != null)
                val answer = draft.correctAnswer.trim()
                val existingAnswer = existing?.hasAnswer == true
                val record = Question(
                    id = existing?.id ?: 0,
                    subject = draft.subject,
                    topic = draft.topic.trim(),
                    prompt = draft.prompt.trim(),
                    correctAnswer = answer,
                    originalAnswer = draft.originalAnswer.trim(),
                    source = draft.source.trim(),
                    reason = draft.reason.trim(),
                    photoName = photo,
                    dueDay = when {
                        answer.isEmpty() -> null
                        existingAnswer -> existing.dueDay
                        else -> rules.today()
                    },
                    streak = if (answer.isNotEmpty() && existingAnswer) existing.streak else 0,
                    backupKey = existing?.backupKey ?: captureKey ?: newBackupKey(),
                    hint = draft.hint.trim(),
                    explanation = draft.explanation.trim(),
                    nextStep = draft.nextStep.trim(),
                    mistakeType = draft.mistakeType,
                )
                val receipt = if (existing == null) {
                    dao.insert(record)
                    dao.initializeSaveCount()
                    dao.increaseSaveCount()
                    SaveReceipt(dao.saveCount())
                } else {
                    if (dao.update(record) == 0) throw IOException("Question missing")
                    null
                }
                SaveChange(existing?.photoName?.takeIf { it != photo }, receipt)
            }
        } catch (error: Exception) {
            copiedPhoto?.let { photos.saved(it).delete() }
            throw error
        }
        change.previousPhoto?.let { photos.saved(it).delete() }
        if (id == null) photos.clearDraft()
        draft.stagedPhoto?.let(photos::discard)
        change.receipt
    }

    suspend fun delete(question: Question) = withContext(Dispatchers.IO + NonCancellable) {
        val photo = database.withTransaction {
            val current = dao.find(question.id) ?: return@withTransaction null
            dao.delete(current.id)
            current.photoName
        }
        photo?.let { photos.saved(it).delete() }
    }

    val activeReview = dao.observeLocalState("review").map { it?.let(ReviewCheckpoint::decode) }

    suspend fun saveReview(checkpoint: ReviewCheckpoint?) {
        if (checkpoint == null) dao.clearLocalState("review")
        else dao.writeLocalState(LocalState("review", checkpoint.encode()))
    }

    suspend fun review(question: Question, result: ReviewResult): Boolean =
        rate(question, result) != null

    suspend fun rate(
        question: Question,
        result: ReviewResult,
        nextRun: ReviewRun? = null,
        correction: ReviewCorrection? = null,
    ): ReviewReceipt? {
        val previousDay = question.dueDay ?: return null
        val today = rules.today()
        if (!question.hasAnswer || previousDay > today) return null
        val previous = ReviewSchedule(question.streak, previousDay)
        val next = rules.after(question.streak, result, today)
        return database.withTransaction {
            val updated = dao.updateReview(
                question.id, question.correctAnswer, previous.streak, previous.dueDay, next.streak, next.dueDay,
            )
            if (updated != 1) return@withTransaction null
            val event = ReviewEvent(newBackupKey(), question.id, today, result.name)
            dao.insertReview(event)
            if (result == ReviewResult.AGAIN && correction != null) {
                dao.addCorrection(question.id, correction.type?.name, correction.note.trim().takeIf(String::isNotBlank))
            }
            if (result == ReviewResult.SOLVED) {
                dao.initializeSaveCount()
                dao.changeReviewCredits(1)
            }
            val unlocked = result == ReviewResult.SOLVED && dao.reviewCredits() == Reward.CORNELL_PAPER.threshold
            val receipt = ReviewReceipt(question.id, question.correctAnswer, event.key, result, unlocked, previous, next)
            if (nextRun != null) saveReview(ReviewCheckpoint(nextRun, receipt))
            receipt
        }
    }

    suspend fun undoReview(receipt: ReviewReceipt, nextRun: ReviewRun? = null): Boolean = database.withTransaction {
        if (dao.latestReviewKey(receipt.id) != receipt.eventKey) return@withTransaction false
        val restored = dao.updateReview(
            receipt.id, receipt.answer, receipt.next.streak, receipt.next.dueDay,
            receipt.previous.streak, receipt.previous.dueDay,
        )
        if (restored == 1) {
            dao.deleteReview(receipt.eventKey)
            if (receipt.result == ReviewResult.SOLVED) dao.changeReviewCredits(-1)
            if (nextRun != null) saveReview(ReviewCheckpoint(nextRun))
        }
        restored == 1
    }

    suspend fun returnToReview(question: Question): Boolean {
        if (!question.hasAnswer || question.dueDay != null || question.streak != 3) return false
        return dao.updateReview(question.id, question.correctAnswer, 3, null, 0, rules.today()) == 1
    }
}

class QuestionPhotos(context: Context) {
    private val savedDir = File(context.filesDir, "questions")
    private val stagedDir = File(context.filesDir, "question-drafts")
    private val legacyStagedDir = File(context.cacheDir, "question-drafts")
    private val draftPreferences = context.getSharedPreferences("capture-draft", Context.MODE_PRIVATE)

    fun recoverDraft(): Draft? = runCatching {
        val json = JSONObject(draftPreferences.getString("draft", null) ?: return null)
        val name = json.optString("photo").takeIf {
            it.matches(Regex("capture-[A-Za-z0-9-]+[.]jpg")) && staged(it).isFile
        }
        Draft(
            json.optString("subject"), json.optString("topic"), json.optString("prompt"),
            json.optString("answer"), json.optString("original"), json.optString("source"),
            json.optString("reason"), false, name, json.optString("hint"), json.optString("explanation"),
            json.optString("nextStep"), json.optString("mistakeType"),
        ).takeIf { it.hasDraftContent }
    }.getOrNull()

    fun rememberDraft(draft: Draft) {
        if (!draft.hasDraftContent) {
            clearDraft()
            return
        }
        val value = JSONObject()
            .put("photo", draft.stagedPhoto).put("subject", draft.subject).put("topic", draft.topic)
            .put("prompt", draft.prompt).put("answer", draft.correctAnswer).put("original", draft.originalAnswer)
            .put("source", draft.source).put("reason", draft.reason).put("hint", draft.hint)
            .put("explanation", draft.explanation).put("nextStep", draft.nextStep).put("mistakeType", draft.mistakeType)
        draftPreferences.edit { putString("draft", value.toString()) }
    }

    fun clearDraft() = draftPreferences.edit { remove("draft") }

    fun saved(name: String) = File(savedDir, name)
    fun staged(name: String): File {
        val current = File(stagedDir, name)
        return if (current.exists()) current else File(legacyStagedDir, name)
    }
    fun discard(name: String) { staged(name).delete() }

    fun createCapture(): File {
        if (!stagedDir.isDirectory && !stagedDir.mkdirs()) throw IOException("Capture folder unavailable")
        return File.createTempFile("capture-", ".jpg", stagedDir)
    }

    fun publish(stagedName: String): String = staged(stagedName).inputStream().use(::publish)

    fun publish(input: InputStream): String {
        savedDir.mkdirs()
        val name = UUID.randomUUID().toString()
        val target = saved(name)
        try {
            target.outputStream().use { input.copyTo(it) }
            return name
        } catch (error: IOException) {
            target.delete()
            throw error
        }
    }
}
