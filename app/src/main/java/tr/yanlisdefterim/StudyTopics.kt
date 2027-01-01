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
    if (limit <= 0) return emptyList()
    val groups = topics.map { it.cards.filter(Question::hasAnswer) }.filter { it.isNotEmpty() }
    if (groups.size < 2) return emptyList()
    val positions = IntArray(groups.size)
    var previous = -1
    return buildList {
        repeat(limit) {
            var next = -1
            var largest = 0
            for (index in groups.indices) {
                val remaining = groups[index].size - positions[index]
                if (index != previous && remaining > largest) {
                    next = index
                    largest = remaining
                }
            }
            if (next == -1) {
                if (previous < 0 || positions[previous] == groups[previous].size) return@buildList
                next = previous
            }
            add(groups[next][positions[next]++])
            previous = next
        }
    }
}

internal fun laterSuccessesThisWeek(reviews: List<ReviewEvent>, today: Long): Int {
    val window = (today - 6)..today
    val solvedDays = mutableMapOf<Long, Long>()
    for (review in reviews) {
        if (review.day in window && review.result == ReviewResult.SOLVED.name) {
            solvedDays[review.questionId] = maxOf(solvedDays[review.questionId] ?: Long.MIN_VALUE, review.day)
        }
    }
    // Imported attempts can arrive out of order. Count each card once, on a different day.
    var count = 0
    for (review in reviews) {
        if (solvedDays.isEmpty()) break
        val solvedDay = solvedDays[review.questionId] ?: continue
        if (review.day < solvedDay) {
            solvedDays.remove(review.questionId)
            count++
        }
    }
    return count
}
