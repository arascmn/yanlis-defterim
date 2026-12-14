package tr.yanlisdefterim

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.withTransaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.time.Clock
import java.time.LocalDate
import java.util.Locale
import java.util.UUID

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
) {
    val hasAnswer: Boolean get() = correctAnswer.isNotBlank()
    val title: String get() = topic.ifBlank {
        prompt.lineSequence().firstOrNull { it.isNotBlank() }?.take(72) ?: "Fotoğraflı soru"
    }
}

@Entity(tableName = "reward_progress")
data class RewardProgress(@PrimaryKey val id: Int, val saves: Long)

internal fun newBackupKey(): String = UUID.randomUUID().toString().replace("-", "")

@Dao
interface QuestionDao {
    @Query("SELECT * FROM questions ORDER BY id DESC")
    fun observeAll(): Flow<List<Question>>

    @Query("SELECT * FROM questions ORDER BY id")
    suspend fun allForBackup(): List<Question>

    @Query("SELECT * FROM questions WHERE backupKey = :key")
    suspend fun findByBackupKey(key: String): Question?

    @Query("UPDATE questions SET photoName = :photo WHERE id = :id")
    suspend fun restorePhoto(id: Long, photo: String)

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
        WHERE id = :id AND streak = :previousStreak AND dueDay = :previousDay AND trim(correctAnswer) <> ''
    """)
    suspend fun updateReview(
        id: Long,
        previousStreak: Int,
        previousDay: Long,
        nextStreak: Int,
        nextDay: Long?,
    ): Int
}

@Database(entities = [Question::class, RewardProgress::class], version = 3, exportSchema = true)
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

class NotebookApplication : Application() {
    private val database by lazy {
        Room.databaseBuilder(this, NotebookDatabase::class.java, "notebook.db")
            .addMigrations(notebookMigration1To2, notebookMigration2To3)
            .build()
    }
    private val photos by lazy { QuestionPhotos(this) }
    val notebook by lazy { Notebook(database, photos) }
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
) {
    val validSubject get() = Subject.entries.any { it.name == subject }
}

enum class ReviewResult { AGAIN, SOLVED }

data class ReviewSchedule(val streak: Int, val dueDay: Long?)

class ReviewRules(private val fixedClock: Clock? = null) {
    fun today(): Long = (fixedClock?.let(LocalDate::now) ?: LocalDate.now()).toEpochDay()

    fun after(streak: Int, result: ReviewResult): ReviewSchedule {
        val today = today()
        if (result == ReviewResult.AGAIN) return ReviewSchedule(0, today + 1)
        return when (streak) {
            0 -> ReviewSchedule(1, today + 3)
            1 -> ReviewSchedule(2, today + 7)
            else -> ReviewSchedule(3, null)
        }
    }
}

fun dueQuestions(questions: List<Question>, today: Long): List<Question> =
    questions.filter { it.hasAnswer && it.dueDay != null && it.dueDay <= today }
        .sortedWith(compareBy(Question::dueDay, Question::id))

private val turkish = Locale.forLanguageTag("tr-TR")

fun searchKey(value: String): String = value.trim().lowercase(turkish).replace('ı', 'i')

fun matchesSearch(question: Question, query: String): Boolean {
    val fields = listOf(question.prompt, question.topic, question.source, Subject.labelFor(question.subject)).map(::searchKey)
    return searchKey(query).split(Regex("\\s+")).all { term -> fields.any { term in it } }
}

data class SaveReceipt(val saves: Long)

private data class SaveChange(val previousPhoto: String?, val receipt: SaveReceipt?)

class Notebook(
    private val database: NotebookDatabase,
    val photos: QuestionPhotos,
    private val rules: ReviewRules = ReviewRules(),
) {
    private val dao = database.questions()
    val questions = dao.observeAll()
    val saveCount = dao.observeSaveCount()

    suspend fun find(id: Long): Question? = dao.find(id)

    suspend fun countDue(): Int = dao.countDue(rules.today())

    suspend fun save(id: Long?, draft: Draft): SaveReceipt? = withContext(Dispatchers.IO + NonCancellable) {
        require(draft.validSubject)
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
                        existingAnswer -> existing?.dueDay
                        else -> rules.today()
                    },
                    streak = if (answer.isNotEmpty() && existingAnswer) existing?.streak ?: 0 else 0,
                    backupKey = existing?.backupKey ?: newBackupKey(),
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

    suspend fun review(question: Question, result: ReviewResult): Boolean {
        val previousDay = question.dueDay ?: return false
        if (!question.hasAnswer || previousDay > rules.today()) return false
        val next = rules.after(question.streak, result)
        return dao.updateReview(question.id, question.streak, previousDay, next.streak, next.dueDay) == 1
    }
}

class QuestionPhotos(context: Context) {
    private val savedDir = File(context.filesDir, "questions")
    private val stagedDir = File(context.cacheDir, "question-drafts")

    fun saved(name: String) = File(savedDir, name)
    fun staged(name: String) = File(stagedDir, name)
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
