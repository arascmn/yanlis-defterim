package tr.yanlisdefterim

internal enum class StudyBudget(val minutes: Int, val maxCards: Int) {
    QUICK(5, 2),
    STANDARD(10, 4),
    EXTENDED(20, 8);

    companion object {
        fun fromMinutes(minutes: Int) = entries.firstOrNull { it.minutes == minutes } ?: STANDARD
    }
}

internal data class DailyStudyPlan(
    val cards: List<Question>,
    val repeatedCards: Int = 0,
    val practice: Boolean = false,
    val unanswered: Question? = null,
    val dueCount: Int = 0,
    val nextDueDay: Long? = null,
) {
    val minutes get() = if (cards.isEmpty()) 0 else 1 + 2 * cards.size
    val remainingDue get() = (dueCount - cards.size).coerceAtLeast(0)

    fun forBudget(budget: StudyBudget): DailyStudyPlan =
        copy(cards = cards.take(budget.maxCards), repeatedCards = minOf(repeatedCards, budget.maxCards))
}

internal fun dailyStudyPlan(
    cards: List<Question>,
    unresolvedMisses: Map<Long, Int>,
    today: Long,
): DailyStudyPlan {
    val candidates = cards.asSequence().filter(Question::hasAnswer)
    val due = cards.filter { it.isDue(today) }
    if (due.isNotEmpty()) {
        val recommended = due.sortedWith(
            compareByDescending<Question> { unresolvedMisses.getOrDefault(it.id, 0) >= 2 }
                .thenBy(Question::dueDay).thenBy(Question::id),
        ).take(StudyBudget.EXTENDED.maxCards)
        return DailyStudyPlan(
            recommended,
            repeatedCards = recommended.count { unresolvedMisses.getOrDefault(it.id, 0) >= 2 },
            dueCount = due.size,
        )
    }

    val missed = candidates.filter { it.id in unresolvedMisses }
    val practiceOrder = compareByDescending<Question> { unresolvedMisses.getValue(it.id) }.thenBy(Question::id)
    val focusTopic = missed.minWithOrNull(practiceOrder)?.topicKey()
    if (focusTopic != null) {
        val practice = missed.filter { it.topicKey() == focusTopic }.sortedWith(practiceOrder)
            .take(StudyBudget.EXTENDED.maxCards).toList()
        return DailyStudyPlan(practice, practice = true)
    }

    return DailyStudyPlan(
        emptyList(),
        unanswered = cards.asSequence().filterNot(Question::hasAnswer).maxByOrNull(Question::id),
        nextDueDay = candidates.mapNotNull(Question::dueDay).minOrNull(),
    )
}
