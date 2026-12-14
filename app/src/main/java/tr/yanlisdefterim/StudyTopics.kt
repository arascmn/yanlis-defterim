package tr.yanlisdefterim

data class TopicProgress(
    val key: String,
    val subject: String,
    val label: String,
    val cards: List<Question>,
    val difficult: List<Question>,
    val unanswered: Int,
    val due: Int,
)

private fun Question.topicKey() = subject + "/" + searchKey(topic)

internal fun recentMistakes(reviews: List<ReviewEvent>, today: Long): Map<Long, Int> =
    reviews.asSequence()
        .filter { it.result == ReviewResult.AGAIN.name && it.day in (today - 29)..today }
        .distinctBy { it.questionId to it.day }
        .groupingBy(ReviewEvent::questionId).eachCount()

internal fun topicProgress(cards: List<Question>, misses: Map<Long, Int>, today: Long): List<TopicProgress> =
    cards.groupBy(Question::topicKey).map { (key, group) ->
        val first = group.first()
        TopicProgress(
            key, first.subject, first.topic.ifBlank { "Konu eklenmemiş" }, group,
            group.filter { it.hasAnswer && misses.getOrDefault(it.id, 0) >= 2 },
            group.count { !it.hasAnswer }, dueQuestions(group, today).size,
        )
    }.sortedWith(compareByDescending<TopicProgress> { it.difficult.size }.thenByDescending { it.due }
        .thenBy { searchKey(it.label) })

internal fun mixedPractice(topics: List<TopicProgress>, limit: Int = 10): List<Question> {
    val groups = topics.map { it.cards.filter(Question::hasAnswer).toMutableList() }
        .filter { it.isNotEmpty() }
    if (groups.size < 2) return emptyList()
    var previous = -1
    return buildList {
        repeat(limit) {
            val available = groups.indices.filter { groups[it].isNotEmpty() }
            val next = available.filter { it != previous }.maxByOrNull { groups[it].size }
                ?: available.firstOrNull() ?: return@buildList
            add(groups[next].removeAt(0))
            previous = next
        }
    }
}

internal fun laterSuccessesThisWeek(reviews: List<ReviewEvent>, today: Long): Int =
    reviews.groupBy(ReviewEvent::questionId).count { (_, attempts) ->
        val firstDay = attempts.minOf(ReviewEvent::day)
        attempts.any {
            it.result == ReviewResult.SOLVED.name && it.day > firstDay && it.day in (today - 6)..today
        }
    }
