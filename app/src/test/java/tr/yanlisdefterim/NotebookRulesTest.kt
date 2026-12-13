package tr.yanlisdefterim

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class NotebookRulesTest {
    private val localDay = LocalDate.of(2026, 12, 14).toEpochDay()
    private val rules = ReviewRules(
        Clock.fixed(Instant.parse("2026-12-13T21:30:00Z"), ZoneId.of("Europe/Istanbul")),
    )

    @Test
    fun reviewUsesTheLocalCalendarAndResetsMissedQuestions() {
        assertEquals(localDay, rules.today())
        assertEquals(ReviewSchedule(0, localDay + 1), rules.after(2, ReviewResult.AGAIN))
    }

    @Test
    fun threeSuccessesProgressThroughTheApprovedIntervals() {
        assertEquals(ReviewSchedule(1, localDay + 3), rules.after(0, ReviewResult.SOLVED))
        assertEquals(ReviewSchedule(2, localDay + 7), rules.after(1, ReviewResult.SOLVED))
        assertEquals(ReviewSchedule(3, null), rules.after(2, ReviewResult.SOLVED))
    }

    @Test
    fun queueExcludesFutureAndLearnedQuestionsAndShowsOldestFirst() {
        val entries = listOf(
            question(5, localDay),
            question(8, null),
            question(3, localDay - 2),
            question(9, localDay + 1),
            question(1, localDay - 2),
        )
        assertEquals(listOf(1L, 3L, 5L), dueQuestions(entries, localDay).map(Question::id))
    }

    @Test
    fun searchMatchesTurkishDottedAndDotlessIInTopicTextAndSource() {
        val question = question(1, localDay)
        assertTrue(matchesSearch(question, "ışık İSTANBUL SINAV"))
        assertTrue(matchesSearch(question, "IŞIK"))
        assertFalse(matchesSearch(question, "cevap-gizli"))
    }

    private fun question(id: Long, dueDay: Long?) = Question(
        id = id,
        subject = "FEN",
        topic = "Işık ve renk",
        prompt = "İstanbul hangi bölgededir?",
        correctAnswer = "cevap-gizli",
        originalAnswer = "",
        source = "Sınav 2",
        reason = "",
        photoName = null,
        dueDay = dueDay,
    )
}
