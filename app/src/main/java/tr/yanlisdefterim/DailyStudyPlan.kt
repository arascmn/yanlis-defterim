package tr.yanlisdefterim

internal data class DailyStudyBlock(
    val topic: TopicProgress,
    val cards: List<Question>,
    val recentMisses: Int,
    val focus: MistakeType?,
) {
    val minutes: Int get() = if (cards.isEmpty()) 4 else cards.size * 3 + 2
}

internal fun dailyStudyPlan(
    cards: List<Question>,
    reviews: List<ReviewEvent>,
    today: Long,
): List<DailyStudyBlock> {
    val misses = recentMistakes(reviews, today)
    return topicProgress(cards, misses, today)
        .map { topic ->
            val practice = topic.cards.asSequence().filter(Question::hasAnswer).sortedWith(
                compareByDescending<Question> { misses.getOrDefault(it.id, 0) }
                    .thenByDescending { it.dueDay?.let { day -> day <= today } == true }
                    .thenByDescending(Question::id),
            ).take(3).toList()
            val mistakeCounts = topic.cards.asSequence().map(Question::mistakeType).groupingBy { it }.eachCount()
            val focus = MistakeType.entries.maxByOrNull { mistakeCounts.getOrDefault(it.name, 0) }
                ?.takeIf { it.name in mistakeCounts }
            DailyStudyBlock(topic, practice, topic.cards.sumOf { misses.getOrDefault(it.id, 0) }, focus)
        }
        .sortedWith(
            compareByDescending<DailyStudyBlock> { 2L * it.recentMisses + it.topic.cards.size }
                .thenByDescending { it.topic.due }
                .thenBy { it.topic.key },
        )
        .take(3)
}
