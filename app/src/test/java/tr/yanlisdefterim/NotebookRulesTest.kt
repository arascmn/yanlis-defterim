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

    @Test
    fun completedReviewsIncludeLearnedAndPreviouslyRatedCardsWhenTheyAreDueAgain() {
        val learned = question(1, null).copy(streak = 3)
        val dueAgain = question(2, localDay)
        val scheduledLater = question(3, localDay + 1)
        val untouched = question(4, localDay)
        val missingAnswer = question(5, null).copy(correctAnswer = "")
        val events = listOf(
            ReviewEvent("past-miss", 2, localDay - 1, ReviewResult.AGAIN.name),
            ReviewEvent("past-answer", 5, localDay, ReviewResult.SOLVED.name),
        )
        assertEquals(
            listOf(2L, 3L, 1L),
            completedReviews(listOf(untouched, scheduledLater, learned, dueAgain, missingAnswer), events, localDay)
                .map(Question::id),
        )
        assertEquals(listOf(2L, 4L), dueQuestions(listOf(learned, dueAgain, untouched), localDay).map(Question::id))
    }

    @Test
    fun topicInsightsUseDifferentDaysAndKeepPracticeMixed() {
        val math = Subject.MATEMATIK.name
        val cards = listOf(
            question(1, localDay).copy(subject = math, topic = "Kesirler"),
            question(2, localDay).copy(subject = math, topic = "Kesirler"),
            question(3, localDay).copy(subject = math, topic = "Geometri"),
            question(4, null).copy(subject = math, topic = "Geometri", correctAnswer = ""),
        )
        val reviews = listOf(
            ReviewEvent("a", 1, localDay - 2, ReviewResult.AGAIN.name),
            ReviewEvent("b", 1, localDay - 2, ReviewResult.AGAIN.name),
            ReviewEvent("c", 1, localDay - 1, ReviewResult.AGAIN.name),
            ReviewEvent("d", 2, localDay - 30, ReviewResult.AGAIN.name),
            ReviewEvent("e", 2, localDay, ReviewResult.AGAIN.name),
            ReviewEvent("f", 1, localDay, ReviewResult.SOLVED.name),
        )
        val topics = topicProgress(cards, recentMistakes(reviews, localDay), localDay)
        assertEquals(listOf(1L), topics.first().difficult.map(Question::id))
        assertEquals(1, topics.single { it.label == "Geometri" }.unanswered)
        assertEquals(listOf(1L, 3L, 2L), mixedPractice(topics).map(Question::id))
        assertTrue(mixedPractice(topics.take(1)).isEmpty())
        assertEquals(1, laterSuccessesThisWeek(reviews, localDay))
    }

    @Test
    fun dailyPlanPrioritizesRecentMistakesAndLimitsTopicsAndCards() {
        val fractions = (1L..4L).map { question(it, localDay).copy(topic = "Kesirler") }
        val geometry = question(5, localDay).copy(topic = "Geometri", mistakeType = MistakeType.READING.name)
        val pending = question(6, null).copy(topic = "Denklemler", correctAnswer = "")
        val extra = question(7, null).copy(topic = "Yüzdeler", correctAnswer = "")
        val reviews = (localDay - 2..localDay).map { day ->
            ReviewEvent("recent-$day", geometry.id, day, ReviewResult.AGAIN.name)
        } + ReviewEvent("old", extra.id, localDay - 30, ReviewResult.AGAIN.name)
        val cards = fractions + listOf(geometry, pending, extra)

        val plan = dailyStudyPlan(cards, reviews, localDay)
        assertEquals(listOf("Geometri", "Kesirler", "Denklemler"), plan.map { it.topic.label })
        assertEquals(listOf(1, 3, 0), plan.map { it.cards.size })
        assertEquals(3, plan.first().recentMisses)
        assertEquals(MistakeType.READING, plan.first().focus)
        assertEquals(plan, dailyStudyPlan(cards, reviews, localDay))
        assertTrue(dailyStudyPlan(emptyList(), reviews, localDay).isEmpty())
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
