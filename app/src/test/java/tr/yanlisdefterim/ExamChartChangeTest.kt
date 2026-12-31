package tr.yanlisdefterim

import org.junit.Assert.assertTrue
import org.junit.Test

class ExamChartChangeTest {
    private val template = builtInExamTemplates.first()
    private fun point(value: Double, score: Double? = null): ExamChartPoint {
        val exam = ExamResult("id", template, "Deneme", 0L,
            template.sections.map { ExamAnswers(0, 0) }, score)
        return ExamChartPoint(exam, value, formatNet(value))
    }

    @Test fun netChangesUseTurkishDecimalsAndRoundAwayFloatingPointNoise() {
        assertTrue(chartChange(point(-1.25), point(2.5), false).contains("3,75 net arttı"))
        assertTrue(chartChange(point(4.25), point(4.249999), false).contains("değişmedi"))
    }

    @Test fun reportedScoresCompareOnlyWithReportedScores() {
        val current = point(410.0, 410.0)
        assertTrue(chartChange(point(420.5, 420.5), current, true).contains("10,5 puan azaldı"))
        assertTrue(chartChange(point(445.0), current, true).contains("karşılaştırılmadı"))
    }
}
