package tr.yanlisdefterim

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExamComparisonTest {
    private val template = ExamTemplate("custom", "Karma", 3, listOf(ExamSection("Fen", 10), ExamSection("Tarih", 8)))
    private val first = ExamResult("a", template, "İlk", 100, listOf(ExamAnswers(3, 1), ExamAnswers(1, 0)))
    private val second = ExamResult("b", template, "Son", 100, listOf(ExamAnswers(4, 0), ExamAnswers(0, 3)))

    @Test fun onlyTheLastTwoAttemptsDetermineTheChangeIncludingSameDay() {
        val changes = sectionChanges(listOf(second.copy(id = "older", day = 99), first, second))
        assertEquals(listOf("Fen", "Tarih"), changes.map { it.section.name })
        assertEquals(listOf("+1,33 net", "-2 net"), changes.map { it.changeLabel })
        assertEquals(listOf(6, 5), changes.map { it.blank })
        assertEquals(-1.0, changes.last().latestNet, 0.00001)
    }

    @Test fun noComparisonWithMissingOrDifferentTemplate() {
        assertTrue(sectionChanges(emptyList()).isEmpty())
        assertTrue(sectionChanges(listOf(first)).isEmpty())
        assertTrue(sectionChanges(listOf(first, second.copy(template = template.copy(penaltyDivisor = 4)))).isEmpty())
    }

    @Test fun unpenalizedWrongAnswersCanLeaveNetUnchanged() {
        val free = template.copy(penaltyDivisor = 0)
        val changes = sectionChanges(listOf(first.copy(template = free),
            second.copy(template = free, answers = listOf(ExamAnswers(3, 5), ExamAnswers(1, 2)))))
        assertTrue(changes.all { it.changeLabel == "Değişmedi" })
        assertEquals(2, changes.first().blank)
    }
}
