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

internal fun Question.topicKey() = subject + "/" + searchKey(topic)

internal data class StudyReviewSummary(val recentMisses: Map<Long, Int>, val unresolvedMisses: Map<Long, Int>)

internal fun summarizeStudyReviews(reviews: List<ReviewEvent>, today: Long): StudyReviewSummary {
    val window = (today - 29)..today
    val solvedDays = mutableMapOf<Long, Long>()
    val missDays = mutableMapOf<Long, MutableSet<Long>>()
    for (review in reviews) {
        if (review.day !in window) continue
        when (review.result) {
            ReviewResult.SOLVED.name -> {
                solvedDays[review.questionId] = maxOf(solvedDays[review.questionId] ?: Long.MIN_VALUE, review.day)
            }
            ReviewResult.AGAIN.name -> missDays.getOrPut(review.questionId) { mutableSetOf() }.add(review.day)
        }
    }
    val recent = mutableMapOf<Long, Int>()
    val unresolved = mutableMapOf<Long, Int>()
    for ((id, days) in missDays) {
        recent[id] = days.size
        val solvedDay = solvedDays[id] ?: Long.MIN_VALUE
        val count = days.count { it >= solvedDay }
        if (count > 0) unresolved[id] = count
    }
    return StudyReviewSummary(recent, unresolved)
}

internal fun topicProgress(cards: List<Question>, misses: Map<Long, Int>, today: Long): List<TopicProgress> =
    cards.groupBy(Question::topicKey).map { (key, group) ->
        val first = group.first()
        TopicProgress(
            key, first.subject, first.topic.ifBlank { "Konu eklenmemiş" }, group,
            group.filter { it.hasAnswer && misses.getOrDefault(it.id, 0) >= 2 },
            group.count { !it.hasAnswer }, group.count { it.isDue(today) },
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
