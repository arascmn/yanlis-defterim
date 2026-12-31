package tr.yanlisdefterim

import org.junit.Assert.assertEquals
import org.junit.Test

class NotebookFiltersTest {
    private fun card(id: Long, topic: String, due: Long?, answer: String = "a") = Question(
        id = id, topic = topic, subject = Subject.FEN.name, dueDay = due,
        prompt = "Örnek", correctAnswer = answer, source = "İstanbul", reason = "", originalAnswer = "", photoName = null,
    )

    private val entries = listOf(
        card(3, "Işık", 9),
        card(1, "Basınç", null),
        card(2, " IŞIK ", 7),
        card(5, "", null, ""),
        card(4, "İletkenler", 12),
        card(6, "Işık", 7).copy(subject = Subject.TURKCE.name),
    )

    private fun matches(
        topic: String? = null,
        status: NotebookStatus = NotebookStatus.ALL,
        order: NotebookOrder = NotebookOrder.NEWEST,
        query: String = "",
    ) = filterNotebook(entries, 9, Subject.FEN.name, topic, status, query, order).map(Question::id)

    @Test
    fun topicsRespectSubjectAndTurkishCaseAndKeepUnnamedEntriesSelectable() {
        assertEquals(listOf("Konu girilmemiş", "Basınç", "Işık", "İletkenler"), notebookTopics(entries, Subject.FEN.name).values.toList())
        assertEquals(listOf("Işık"), notebookTopics(entries, Subject.TURKCE.name).values.toList())
        assertEquals(listOf(5L), matches(topic = ""))
    }

    @Test
    fun dueAndMissingAnswersDoNotMixWithFutureOrLearnedCards() {
        assertEquals(listOf(3L, 2L), matches(searchKey("ışık"), NotebookStatus.DUE, query = "istanbul"))
        assertEquals(emptyList<Long>(), matches(searchKey("ışık"), query = "deneme"))
        assertEquals(listOf(1L), matches(status = NotebookStatus.LEARNED))
        assertEquals(listOf(5L), matches(status = NotebookStatus.INCOMPLETE))
        assertEquals(listOf(4L, 3L, 2L), matches(status = NotebookStatus.WAITING))
    }

    @Test
    fun eachOrderKeepsAllEntriesAndPlacesUnscheduledCardsAfterDatedCards() {
        assertEquals(listOf(5L, 4L, 3L, 2L, 1L), matches())
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), matches(order = NotebookOrder.OLDEST))
        assertEquals(listOf(2L, 3L, 4L, 1L, 5L), matches(order = NotebookOrder.REVIEW))
    }
}
