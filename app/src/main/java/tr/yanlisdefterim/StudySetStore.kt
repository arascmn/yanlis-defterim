package tr.yanlisdefterim

import androidx.room.withTransaction
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private const val STUDY_SET_PREFIX = "study-set:"
internal const val MAX_STUDY_SET_NAME = 60
internal val notebookKeyPattern = Regex("[0-9a-f]{32}")

internal data class StudySet(val key: String, val name: String, val questionKeys: List<String>) {
    init {
        require(key.matches(notebookKeyPattern))
        require(name.isNotBlank() && name == name.trim() && name.length <= MAX_STUDY_SET_NAME)
        require(questionKeys.size <= MAX_WORKSHEET_QUESTIONS && questionKeys.distinct().size == questionKeys.size)
        require(questionKeys.all(notebookKeyPattern::matches))
    }

    fun toJson() = JSONObject()
        .put("key", key)
        .put("name", name)
        .put("questions", JSONArray(questionKeys))
}

internal fun JSONObject.toStudySet(): StudySet {
    val questions = getJSONArray("questions")
    require(questions.length() <= MAX_WORKSHEET_QUESTIONS)
    return StudySet(get("key") as String, get("name") as String, List(questions.length()) { questions.get(it) as String })
}

internal class StudySetStore(private val database: NotebookDatabase) {
    private val dao = database.questions()
    val sets = dao.observeStudySets().map { rows -> rows.map { JSONObject(it.payload).toStudySet() } }

    suspend fun save(name: String, ids: List<Long>) = database.withTransaction {
        require(ids.size in 1..MAX_WORKSHEET_QUESTIONS && ids.distinct().size == ids.size)
        val keys = ids.map { requireNotNull(dao.find(it)).backupKey }
        import(listOf(StudySet(newBackupKey(), name.trim(), keys)))
    }

    suspend fun snapshot() = dao.readStudySets().map { JSONObject(it.payload).toStudySet() }

    suspend fun rename(set: StudySet, name: String) {
        val renamed = set.copy(name = name.trim())
        check(dao.updateLocalState(LocalState(STUDY_SET_PREFIX + set.key, renamed.toJson().toString())) == 1)
    }

    suspend fun import(sets: List<StudySet>) {
        sets.forEach { dao.insertLocalState(LocalState(STUDY_SET_PREFIX + it.key, it.toJson().toString())) }
    }

    suspend fun delete(set: StudySet) = dao.clearLocalState(STUDY_SET_PREFIX + set.key)
}
