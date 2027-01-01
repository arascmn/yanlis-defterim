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
        assertTrue(NotebookSearch("ışık İSTANBUL SINAV").matches(question))
        assertTrue(NotebookSearch("IŞIK").matches(question))
        assertTrue(NotebookSearch("  SINAV\tışık   İSTANBUL\n").matches(question))
        assertFalse(NotebookSearch("cevap-gizli").matches(question))
    }

    @Test
    fun pendingBatchKeepsSubjectAndTurkishSearchFilters() {
        val current = question(1, null).copy(correctAnswer = "")
        val unrelated = current.copy(id = 2, topic = "Basınç")
        val otherSubject = current.copy(id = 3, subject = Subject.MATEMATIK.name)
        val answered = current.copy(id = 4, correctAnswer = "A")
        val next = current.copy(id = 5)
        val entries = listOf(current, unrelated, otherSubject, answered, next)

        assertEquals(5L, nextPendingQuestionId(entries, current.id, Subject.FEN.name, "IŞIK"))
        assertEquals(null, nextPendingQuestionId(entries.dropLast(1), current.id, Subject.FEN.name, "IŞIK"))
        assertEquals(3L, nextPendingQuestionId(entries.dropLast(1), current.id, "", "IŞIK"))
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
        val topics = topicProgress(cards, summarizeStudyReviews(reviews, localDay).recentMisses, localDay)
        assertEquals(listOf(1L), topics.first().difficult.map(Question::id))
        assertEquals(1, topics.single { it.label == "Geometri" }.unanswered)
        assertEquals(listOf(1L, 3L, 2L), mixedPractice(topics).map(Question::id))
        assertTrue(mixedPractice(topics.take(1)).isEmpty())
        assertEquals(listOf(1L, 3L), mixedPractice(topics, 2).map(Question::id))
        assertTrue(mixedPractice(topics, 0).isEmpty())
        assertEquals(1, laterSuccessesThisWeek(reviews, localDay))
    }

    @Test
    fun weeklySuccessRequiresAnEarlierDayAndCountsEachCardOnceInAnyOrder() {
        val events = listOf(
            ReviewEvent("a", 1, localDay - 6, ReviewResult.SOLVED.name),
            ReviewEvent("b", 1, localDay - 40, ReviewResult.AGAIN.name),
            ReviewEvent("c", 1, localDay - 7, ReviewResult.AGAIN.name),
            ReviewEvent("d", 2, localDay, ReviewResult.AGAIN.name),
            ReviewEvent("e", 2, localDay, ReviewResult.SOLVED.name),
            ReviewEvent("f", 2, localDay + 1, ReviewResult.SOLVED.name),
            ReviewEvent("g", 3, localDay - 7, ReviewResult.SOLVED.name),
            ReviewEvent("h", 3, localDay - 8, ReviewResult.AGAIN.name),
            ReviewEvent("i", 4, localDay, ReviewResult.SOLVED.name),
            ReviewEvent("j", 4, localDay - 1, ReviewResult.SOLVED.name),
        )
        assertEquals(2, laterSuccessesThisWeek(events, localDay))
        assertEquals(2, laterSuccessesThisWeek(events.reversed(), localDay))
    }

    @Test
    fun coachRanksRepeatedMissesAboveOlderDueCardsAndClearsMissesBeforeSuccess() {
        val regular = (1L..8L).map { question(it, localDay - 4).copy(topic = "Kesirler") }
        val geometry = question(9, localDay).copy(topic = "Geometri")
        val recovered = question(10, localDay - 1)
        val reviews = listOf(
            miss(geometry.id, 1), miss(geometry.id, 2), miss(geometry.id, 2).copy(key = "duplicate"),
            miss(recovered.id, 3), miss(recovered.id, 5),
            ReviewEvent("solved", recovered.id, localDay - 2, ReviewResult.SOLVED.name),
        )
        val summary = summarizeStudyReviews(reviews.shuffled(kotlin.random.Random(1)), localDay)
        val recommendation = dailyStudyPlan(regular + geometry + recovered, summary.unresolvedMisses, localDay)

        assertEquals(2, summary.recentMisses[recovered.id])
        assertFalse(recovered.id in summary.unresolvedMisses)
        assertEquals(listOf(9L, 1L, 2L, 3L, 4L, 5L, 6L, 7L), recommendation.cards.map(Question::id))
        assertEquals(1, recommendation.repeatedCards)
        assertFalse(recommendation.practice)
        assertEquals(listOf(2, 4, 8), StudyBudget.entries.map { recommendation.forBudget(it).cards.size })
        assertEquals(listOf(8, 6, 2), StudyBudget.entries.map { recommendation.forBudget(it).remainingDue })
        assertEquals(listOf(5, 9, 17), StudyBudget.entries.map { recommendation.forBudget(it).minutes })
        assertEquals(StudyBudget.STANDARD, StudyBudget.fromMinutes(99))
    }

    @Test
    fun coachCountsMissesOnTheSuccessDateAndRespectsLocalWindow() {
        val reviews = listOf(
            miss(1, 29), miss(1, 30), miss(1, -1), miss(2, 1), miss(2, 2),
            ReviewEvent("same-day-success", 2, localDay - 1, ReviewResult.SOLVED.name),
        )
        val summary = summarizeStudyReviews(reviews, localDay)
        assertEquals(mapOf(1L to 1, 2L to 2), summary.recentMisses)
        assertEquals(mapOf(1L to 1, 2L to 1), summary.unresolvedMisses)
    }

    @Test
    fun coachOffersPracticeByTopicThenAnUnansweredCardAndAnEmptyState() {
        val first = question(1, localDay + 3).copy(topic = "IŞIK")
        val second = question(2, null).copy(topic = "ışık")
        val other = question(3, null).copy(topic = "Kesirler")
        val incomplete = question(4, null).copy(correctAnswer = "")
        val cards = listOf(other, second, first, incomplete)
        val practice = dailyStudyPlan(cards, mapOf(1L to 2, 2L to 1, 3L to 1, 4L to 3), localDay)
        assertTrue(practice.practice)
        assertEquals(listOf(first, second), practice.cards)
        assertEquals(incomplete, dailyStudyPlan(cards, emptyMap(), localDay).unanswered)
        assertEquals(localDay + 3, dailyStudyPlan(listOf(first, second), emptyMap(), localDay).nextDueDay)
        assertEquals(DailyStudyPlan(emptyList()), dailyStudyPlan(emptyList(), emptyMap(), localDay))
    }

    private fun miss(id: Long, daysAgo: Long) =
        ReviewEvent("miss-$id-$daysAgo", id, localDay - daysAgo, ReviewResult.AGAIN.name)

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
