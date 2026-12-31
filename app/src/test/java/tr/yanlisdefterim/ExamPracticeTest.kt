package tr.yanlisdefterim

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExamPracticeTest {
    private fun card(id: Long, answer: String = "A", source: String = "", due: Long? = null) =
        Question(id, Subject.MATEMATIK.name, "Denklemler", "Soru", answer, "", source, "", null, due)
    private val math = ExamFocus(ExamSection("Temel Matematik", 40), 4, 3)

    @Test fun focusesOnWrongRatioBeforeBlanksAndExcludesPerfectSections() {
        val template = builtInExamTemplates.first()
        val result = ExamResult("1", template, "Deneme", 5, listOf(
            ExamAnswers(15, 3), ExamAnswers(8, 2), ExamAnswers(10, 0),
            ExamAnswers(6, 0), ExamAnswers(15, 1), ExamAnswers(20, 0),
        ))
        assertEquals(listOf(Subject.INKILAP, Subject.TURKCE, Subject.MATEMATIK, Subject.INGILIZCE),
            result.focusSections().map { it.subject })
        val perfect = result.copy(answers = template.sections.map { ExamAnswers(it.questions, 0) })
        assertTrue(perfect.focusSections().isEmpty())
        val blanks = perfect.copy(answers = perfect.answers.mapIndexed { i, a -> if (i == 4) ExamAnswers(14, 0) else a })
        assertTrue(summarizeExams(listOf(blanks))!!.nextStep.contains("Matematik"))
    }

    @Test fun prioritizesSourceThenUnresolvedMissesAndKeepsPendingSeparate() {
        val cards = listOf(card(1, source = "IŞIK & Su"), card(2, due = 8), card(3),
            card(4, ""), card(5, "", "Işık & Su"), card(6).copy(subject = "FEN"), card(7, due = 11))
        val plan = examPractice(math, "ışık & su", cards, mapOf(3L to 2), 10)
        assertEquals(listOf(1L, 3L, 2L, 7L), plan.cards.map { it.id })
        assertEquals(5L, plan.pending?.id)
        assertEquals(5, examPractice(math, "x", (1L..9L).map { card(it) }, emptyMap(), 5).cards.size)
    }

    @Test fun unknownSectionRequiresExactTopicInsteadOfGuessingSubject() {
        val focus = ExamFocus(ExamSection("Fizik", 14), 1, 0)
        assertNull(focus.subject)
        val cards = listOf(card(1).copy(topic = "Fiziksel değişim"), card(2).copy(topic = "FİZİK"))
        assertEquals(listOf(2L), examPractice(focus, "x", cards, emptyMap(), 1).cards.map { it.id })
    }
}
