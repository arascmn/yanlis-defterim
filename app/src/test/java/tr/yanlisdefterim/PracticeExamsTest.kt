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
    fun lgsUsesWeightedNetsAndRespectsTheScoreRange() {
        val lgs = builtInExamTemplates.first { it.id == "lgs" }
        val answers = listOf(
            ExamAnswers(18, 2), ExamAnswers(10, 0), ExamAnswers(10, 0),
            ExamAnswers(10, 0), ExamAnswers(20, 0), ExamAnswers(14, 5),
        )
        val reference = listOf(
            ExamAnswers(12, 6), ExamAnswers(7, 2), ExamAnswers(9, 0),
            ExamAnswers(7, 0), ExamAnswers(10, 6), ExamAnswers(12, 5),
        )
        val score = requireNotNull(lgs.calculateScore(answers))
        assertEquals(ExamScoreKind.LGS_ESTIMATE, score.kind)
        assertEquals(459.4486, score.value, 0.001)
        assertEquals("459,45", formatNet(score.value))
        assertEquals(348.3989, lgs.calculateScore(reference)!!.value, 0.001)
        assertEquals(187.8131, lgs.calculateScore(lgs.sections.map { ExamAnswers(0, 0) })!!.value, 0.001)
        assertEquals(100.0, lgs.calculateScore(lgs.sections.map { ExamAnswers(0, it.questions) })!!.value, 0.0)
        assertEquals(500.0, lgs.calculateScore(lgs.sections.map { ExamAnswers(it.questions, 0) })!!.value, 0.0)
        assertNull(lgs.calculateScore(answers.dropLast(1)))
        assertNull(lgs.calculateScore(answers.dropLast(1) + ExamAnswers(20, 1)))
    }

    @Test
    fun averagesUseAllMatchingAttemptsAndRetainNegativeNets() {
        val template = ExamTemplate("custom", "Özel", 4,
            listOf(ExamSection("Fen", 20), ExamSection("Tarih", 10)))
        val first = ExamResult("a", template, "İlk", 0, listOf(ExamAnswers(12, 4), ExamAnswers(0, 8)))
        val last = ExamResult("b", template, "Son", 1, listOf(ExamAnswers(20, 0), ExamAnswers(0, 0)))
        val other = first.copy(id = "other", template = template.copy(id = "different"))
        val series = examSeries(listOf(other, first, last), template)
        assertEquals(listOf(ExamSectionAverage("Fen", 15.5, 77.5), ExamSectionAverage("Tarih", -1.0, 0.0)),
            examSectionAverages(template, series))
        assertTrue(examSectionAverages(template, emptyList()).isEmpty())
    }

    @Test
    fun netAxisIncludesZeroAndNegativeNet() {
        assertEquals(listOf(-10.0, 0.0, 10.0, 20.0, 30.0), examNetTicks(listOf(-5.5, 24.0)))
        assertTrue(examNetTicks(emptyList()).last() >= 1.0)
        assertTrue(examNetTicks(listOf(0.0)).zipWithNext().all { (a, b) -> a < b })
    }

    @Test
    fun tytUsesTestWeightsAndRequiresHalfANetInEitherCoreTest() {
        val tyt = builtInExamTemplates.first { it.id == "tyt" }
        val answers = listOf(ExamAnswers(1, 2), ExamAnswers(10, 0), ExamAnswers(20, 0), ExamAnswers(5, 0))
        val score = requireNotNull(tyt.calculateScore(answers))
        assertEquals(ExamScoreKind.TYT_ESTIMATE, score.kind)
        assertEquals(218.65, score.value, 0.00001)
        val below = listOf(ExamAnswers(1, 3), ExamAnswers(20, 0), ExamAnswers(1, 3), ExamAnswers(20, 0))
        assertNull(tyt.calculateScore(below))
        val atMinimum = listOf(ExamAnswers(1, 2), ExamAnswers(20, 0), ExamAnswers(0, 0), ExamAnswers(20, 0))
        assertEquals(237.65, tyt.calculateScore(atMinimum)!!.value, 0.00001)
    }

    @Test
    fun olderResultsDeriveScoresWhileReportedScoresTakePrecedence() {
        val custom = ExamTemplate("custom", "Özel", 4, listOf(ExamSection("Fen", 20)))
        val result = ExamResult("old", custom, "Deneme", 0, listOf(ExamAnswers(12, 4)))
        assertEquals(ExamScore(275.0, ExamScoreKind.CUSTOM), result.displayScore)
        assertEquals(ExamScore(0.0, ExamScoreKind.REPORTED), result.copy(score = 0.0).displayScore)
        assertEquals(ExamScore(0.0, ExamScoreKind.CUSTOM), result.copy(answers = listOf(ExamAnswers(0, 20))).displayScore)
        builtInExamTemplates.drop(2).forEach { template ->
            assertEquals(ExamScore(250.0, ExamScoreKind.SESSION),
                template.calculateScore(template.sections.map { ExamAnswers(it.questions / 2, 0) }))
        }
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
