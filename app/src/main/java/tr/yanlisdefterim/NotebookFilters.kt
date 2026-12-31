package tr.yanlisdefterim

import java.text.Collator
import java.util.Locale

internal enum class NotebookStatus(val label: String) {
    ALL("Tüm durumlar"),
    INCOMPLETE("Cevap eksik"),
    DUE("Bugün tekrarlanacak"),
    WAITING("Bekliyor"),
    LEARNED("Öğrenildi");

    fun matches(question: Question, today: Long): Boolean = when (this) {
        ALL -> true
        INCOMPLETE -> !question.hasAnswer
        DUE -> question.isDue(today)
        WAITING -> question.hasAnswer && question.dueDay != null
        LEARNED -> question.hasAnswer && question.dueDay == null
    }
}

internal enum class NotebookOrder(val label: String) {
    NEWEST("En yeni"),
    OLDEST("En eski"),
    REVIEW("Tekrar tarihi");

    fun sort(questions: List<Question>): List<Question> = when (this) {
        NEWEST -> questions.sortedByDescending(Question::id)
        OLDEST -> questions.sortedBy(Question::id)
        REVIEW -> questions.sortedWith(
            compareBy<Question> { it.dueDay ?: Long.MAX_VALUE }.thenBy(Question::id),
        )
    }
}

// Null means all topics. An empty key deliberately selects entries without a topic.
internal fun notebookTopics(entries: List<Question>, subject: String): Map<String, String> {
    val collator = Collator.getInstance(Locale.forLanguageTag("tr-TR"))
    return entries.asSequence()
        .filter { subject.isEmpty() || subject == it.subject }
        .map { it.topic.trim() }
        .distinctBy(::searchKey)
        .sortedWith(collator)
        .associate { searchKey(it) to it.ifEmpty { "Konu girilmemiş" } }
}

internal fun filterNotebook(
    entries: List<Question>,
    today: Long,
    subject: String,
    topicKey: String?,
    status: NotebookStatus,
    query: String,
    order: NotebookOrder,
): List<Question> = order.sort(entries.filter { question ->
    (subject.isEmpty() || question.subject == subject) &&
        (topicKey == null || searchKey(question.topic) == topicKey) &&
        status.matches(question, today) &&
        (query.isBlank() || matchesSearch(question, query))
})
