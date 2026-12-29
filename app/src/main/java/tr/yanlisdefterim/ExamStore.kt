package tr.yanlisdefterim

import androidx.room.withTransaction
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private const val TEMPLATE_PREFIX = "exam:template:"
private const val RESULT_PREFIX = "exam:result:"

internal class ExamStore(private val database: NotebookDatabase) {
    private val dao = database.questions()
    val notebook = dao.observeExamState().map(List<LocalState>::toExamNotebook)

    suspend fun snapshot() = dao.readExamState().toExamNotebook()

    suspend fun addTemplate(template: ExamTemplate) {
        dao.insertLocalState(template.toLocalState())
    }

    suspend fun save(result: ExamResult) {
        dao.writeLocalState(result.toLocalState())
    }

    suspend fun delete(id: String) {
        dao.clearLocalState(RESULT_PREFIX + id)
    }

    suspend fun import(other: ExamNotebook) = database.withTransaction {
        other.templates.forEach { dao.insertLocalState(it.toLocalState()) }
        other.results.forEach { dao.insertLocalState(it.toLocalState()) }
    }
}

private fun ExamTemplate.toLocalState() = LocalState(TEMPLATE_PREFIX + id, toJson().toString())

private fun ExamResult.toLocalState() = LocalState(RESULT_PREFIX + id, toJson().toString())

private fun List<LocalState>.toExamNotebook() = ExamNotebook(
    templates = filter { it.name.startsWith(TEMPLATE_PREFIX) }.map { JSONObject(it.payload).toExamTemplate() },
    results = filter { it.name.startsWith(RESULT_PREFIX) }.map { JSONObject(it.payload).toExamResult() },
)

internal fun ExamNotebook.toJson() = JSONObject()
    .put("templates", JSONArray(templates.map(ExamTemplate::toJson)))
    .put("results", JSONArray(results.map(ExamResult::toJson)))

internal fun JSONObject.toExamNotebook(): ExamNotebook {
    val templates = getJSONArray("templates").objects().map(JSONObject::toExamTemplate)
    check(templates.all { it.id !in allBuiltInExamTemplates.map(ExamTemplate::id) })
    val results = getJSONArray("results").objects().map(JSONObject::toExamResult)
    check(templates.distinctBy(ExamTemplate::id).size == templates.size)
    check(results.distinctBy(ExamResult::id).size == results.size)
    val knownTemplates = (allBuiltInExamTemplates + templates).associateBy(ExamTemplate::id)
    check(results.all { knownTemplates[it.template.id] == it.template })
    return ExamNotebook(templates, results)
}

private fun JSONObject.toExamResult(): ExamResult {
    val template = getJSONObject("template").toExamTemplate()
    val answers = getJSONArray("answers").objects().map {
        ExamAnswers(it.examInt("correct"), it.examInt("wrong"))
    }
    val score = if (isNull("score")) {
        null
    } else {
        (get("score") as? Number)?.toDouble() ?: error("Expected numeric score")
    }
    return ExamResult(getString("id"), template, getString("name"), examLong("day"), answers, score)
}

private fun JSONObject.examLong(key: String): Long = when (val value = get(key)) {
    is Int -> value.toLong()
    is Long -> value
    else -> error("Expected integer")
}

private fun JSONObject.examInt(key: String): Int = examLong(key).also {
    require(it in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong())
}.toInt()

private fun JSONArray.objects() = List(length()) { getJSONObject(it) }

private fun ExamTemplate.toJson() = JSONObject()
    .put("id", id).put("name", name).put("penalty", penaltyDivisor)
    .put("sections", JSONArray(sections.map { JSONObject().put("name", it.name).put("count", it.questions) }))

private fun JSONObject.toExamTemplate() = ExamTemplate(
    getString("id"), getString("name"), examInt("penalty"),
    getJSONArray("sections").objects().map { ExamSection(it.getString("name"), it.examInt("count")) },
)

private fun ExamResult.toJson() = JSONObject()
    .put("id", id).put("template", template.toJson()).put("name", name).put("day", day)
    .apply { score?.let { put("score", it) } }
    .put("answers", JSONArray(answers.map { JSONObject().put("correct", it.correct).put("wrong", it.wrong) }))
