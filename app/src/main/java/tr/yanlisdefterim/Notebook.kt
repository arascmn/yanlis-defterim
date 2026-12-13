package tr.yanlisdefterim

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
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

@Entity(tableName = "questions")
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
)

@Dao
interface QuestionDao {
    @Query("SELECT * FROM questions ORDER BY id DESC")
    fun observeAll(): Flow<List<Question>>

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
        WHERE id = :id AND streak = :previousStreak AND dueDay = :previousDay
    """)
    suspend fun updateReview(
        id: Long,
        previousStreak: Int,
        previousDay: Long,
        nextStreak: Int,
        nextDay: Long?,
    ): Int
}

@Database(entities = [Question::class], version = 1, exportSchema = true)
abstract class NotebookDatabase : RoomDatabase() {
    abstract fun questions(): QuestionDao
}

class NotebookApplication : Application() {
    val notebook by lazy {
        val database = Room.databaseBuilder(this, NotebookDatabase::class.java, "notebook.db").build()
        Notebook(database.questions(), QuestionPhotos(this))
    }
}

class NotebookModel(application: Application) : AndroidViewModel(application) {
    val notebook = (application as NotebookApplication).notebook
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
    questions.filter { it.dueDay != null && it.dueDay <= today }
        .sortedWith(compareBy(Question::dueDay, Question::id))

private val turkish = Locale.forLanguageTag("tr-TR")

fun searchKey(value: String): String = value.trim().lowercase(turkish).replace('ı', 'i')

fun matchesSearch(question: Question, query: String): Boolean {
    val fields = listOf(question.prompt, question.topic, question.source).map(::searchKey)
    return searchKey(query).split(Regex("\\s+")).all { term -> fields.any { term in it } }
}

class Notebook(
    private val dao: QuestionDao,
    val photos: QuestionPhotos,
    private val rules: ReviewRules = ReviewRules(),
) {
    val questions = dao.observeAll()

    suspend fun find(id: Long): Question? = dao.find(id)

    suspend fun save(id: Long?, draft: Draft) = withContext(Dispatchers.IO + NonCancellable) {
        val existing = id?.let { dao.find(it) ?: throw IOException("Question missing") }
        val retainedPhoto = existing?.photoName?.takeIf { draft.keepPhoto && photos.saved(it).isFile }
        require(draft.validSubject && draft.topic.isNotBlank() && draft.correctAnswer.isNotBlank())
        require(draft.prompt.isNotBlank() || draft.stagedPhoto != null || retainedPhoto != null)
        val copiedPhoto = draft.stagedPhoto?.let(photos::publish)
        val photo = copiedPhoto ?: retainedPhoto
        try {
            val record = Question(
                id = existing?.id ?: 0,
                subject = draft.subject,
                topic = draft.topic.trim(),
                prompt = draft.prompt.trim(),
                correctAnswer = draft.correctAnswer.trim(),
                originalAnswer = draft.originalAnswer.trim(),
                source = draft.source.trim(),
                reason = draft.reason.trim(),
                photoName = photo,
                dueDay = if (existing == null) rules.today() else existing.dueDay,
                streak = existing?.streak ?: 0,
            )
            if (existing == null) dao.insert(record)
            else if (dao.update(record) == 0) throw IOException("Question missing")
        } catch (error: Exception) {
            copiedPhoto?.let { photos.saved(it).delete() }
            throw error
        }
        existing?.photoName?.takeIf { it != photo }?.let { photos.saved(it).delete() }
        draft.stagedPhoto?.let(photos::discard)
    }

    suspend fun delete(question: Question) = withContext(Dispatchers.IO + NonCancellable) {
        if (dao.delete(question.id) != 0) question.photoName?.let { photos.saved(it).delete() }
    }

    suspend fun review(question: Question, result: ReviewResult): Boolean {
        val previousDay = question.dueDay ?: return false
        if (previousDay > rules.today()) return false
        val next = rules.after(question.streak, result)
        return dao.updateReview(question.id, question.streak, previousDay, next.streak, next.dueDay) == 1
    }
}

class QuestionPhotos(private val context: Context) {
    private val savedDir = File(context.filesDir, "questions")
    private val stagedDir = File(context.cacheDir, "question-drafts")

    fun saved(name: String) = File(savedDir, name)
    fun staged(name: String) = File(stagedDir, name)
    fun discard(name: String) { staged(name).delete() }

    suspend fun import(uri: Uri): String = withContext(Dispatchers.IO) {
        stagedDir.mkdirs()
        val name = UUID.randomUUID().toString()
        val target = staged(name)
        try {
            val stream = context.contentResolver.openInputStream(uri) ?: throw IOException("Photo missing")
            stream.use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var total = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > 30L * 1024 * 1024) throw IOException("Photo too large")
                        output.write(buffer, 0, count)
                    }
                }
            }
            if (decodePhoto(target, 160) == null) throw IOException("Unreadable photo")
            name
        } catch (error: Exception) {
            target.delete()
            throw error
        }
    }

    fun publish(stagedName: String): String {
        savedDir.mkdirs()
        val name = UUID.randomUUID().toString()
        val target = saved(name)
        try {
            staged(stagedName).copyTo(target)
            return name
        } catch (error: IOException) {
            target.delete()
            throw error
        }
    }
}
