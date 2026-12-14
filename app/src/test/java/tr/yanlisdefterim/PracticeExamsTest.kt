package tr.yanlisdefterim

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PracticeExamsTest {
    @Test
    fun builtInCountsAndNetRulesIncludeNegativeResults() {
        val lgs = builtInExamTemplates.first { it.id == "lgs" }
        val tyt = builtInExamTemplates.first { it.id == "tyt" }
        assertEquals(listOf(90, 120, 80, 80, 80, 80), builtInExamTemplates.map(ExamTemplate::questionCount))
        assertEquals(8.0, ExamAnswers(10, 6).net(lgs.penaltyDivisor), 0.00001)
        assertEquals(8.5, ExamAnswers(10, 6).net(tyt.penaltyDivisor), 0.00001)
        assertEquals(-1.5, ExamAnswers(0, 6).net(tyt.penaltyDivisor), 0.00001)
        assertEquals(10.0, ExamAnswers(10, 6).net(0), 0.00001)
        assertFalse(ExamAnswers(18, 3).fits(ExamSection("Fen", 20)))
    }

    @Test
    fun optionalScoresAcceptTurkishDecimalsAndRejectValuesOutsideTheChartScale() {
        assertEquals(425.75123, parseExamScore("425,75123")!!, 0.000001)
        assertEquals(425.75, parseExamScore("425.75")!!, 0.000001)
        assertEquals(0.0, parseExamScore("0")!!, 0.0)
        assertEquals(500.0, parseExamScore("500")!!, 0.0)
        listOf("", "-1", "500,01", "1e2", "1,4.2", "NaN").forEach { assertNull(parseExamScore(it)) }
        val template = builtInExamTemplates.last()
        val result = ExamResult("score", template, "Test", 0, listOf(ExamAnswers(30, 10)))
        assertNull(result.score)
        assertThrows(IllegalArgumentException::class.java) { result.copy(score = Double.NaN) }
        assertThrows(IllegalArgumentException::class.java) { result.copy(score = 501.0) }
    }

    @Test
    fun summaryComparesOnlyMatchingTemplatesAndUsesWrongRate() {
        val template = ExamTemplate("one", "Özel", 4, listOf(ExamSection("Fen", 40), ExamSection("Tarih", 10)))
        val before = ExamResult("old", template, "İlk", 2, listOf(ExamAnswers(20, 15), ExamAnswers(3, 5)))
        val after = ExamResult("new", template, "Son", 3, listOf(ExamAnswers(30, 8), ExamAnswers(4, 3)))
        val different = before.copy(id = "other", template = template.copy(id = "two"), day = 5)
        val series = examSeries(listOf(after, different, before), template)
        assertEquals(listOf(before, after), series)
        assertEquals(5, after.blank)
        assertEquals("Netin önceki denemeye göre 13,25 arttı.", summarizeExams(series)?.headline)
        assertTrue(requireNotNull(summarizeExams(series)).nextStep.contains("Tarih"))
        assertThrows(IllegalArgumentException::class.java) {
            after.copy(answers = listOf(ExamAnswers(40, 1), ExamAnswers(0, 0)))
        }
    }
}
