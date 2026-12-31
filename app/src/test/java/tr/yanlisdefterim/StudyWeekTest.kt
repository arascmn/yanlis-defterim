package tr.yanlisdefterim

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StudyWeekTest {
    private fun card(id: Long, day: Long?, answer: String = "A") =
        Question(id, "FEN", "Basınç", "Soru", answer, "", "", "", null, day)
    private fun event(id: Long, day: Long, result: ReviewResult = ReviewResult.AGAIN) =
        ReviewEvent("$id-$day-$result", id, day, result.name)

    @Test fun includesTodayAndSixEarlierDatesOnly() {
        val events = listOf(event(1, 101), event(2, 100), event(3, 100, ReviewResult.SOLVED), event(4, 94), event(5, 93))
        val week = studyWeek(emptyList(), events, 100)
        assertEquals(listOf(1, 0, 0, 0, 0, 0, 2), week.dailyCounts)
        assertEquals(3, week.total)
        assertEquals(2, week.activeDays)
        assertEquals(1, week.solved)
    }

    @Test fun practiceUsesNewestRatingAndExcludesRemovedOrUnansweredCards() {
        val cards = listOf(card(1, 102), card(2, 103), card(3, null, ""), card(4, 105))
        val events = listOf(event(4, 100), event(1, 100, ReviewResult.SOLVED), event(1, 100),
            event(2, 99), event(2, 98), event(3, 98), event(5, 97))
        val week = studyWeek(cards, events, 100)
        assertEquals(listOf(4L, 2L), week.retry.map { it.id })
        assertEquals(listOf(105L, 103L), week.retry.map { it.dueDay })
    }

    @Test fun nextDateOnlyCountsAnsweredFutureCards() {
        val cards = listOf(card(1, 103), card(2, 102), card(3, 102), card(4, null), card(5, 100), card(6, 101, ""))
        val week = studyWeek(cards, emptyList(), 100)
        assertEquals(102L, week.nextDay)
        assertEquals(2, week.nextCount)
        assertNull(studyWeek(cards, emptyList(), 103).nextDay)
    }
}
