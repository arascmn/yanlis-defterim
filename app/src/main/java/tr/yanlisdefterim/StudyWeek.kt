package tr.yanlisdefterim

internal data class StudyWeek(
    val dailyCounts: List<Int>,
    val solved: Int,
    val retry: List<Question>,
    val nextDay: Long?,
    val nextCount: Int,
) {
    val total get() = dailyCounts.sum()
    val activeDays get() = dailyCounts.count { it > 0 }
}

// The DAO returns the newest rating first, including for multiple ratings on one day.
internal fun studyWeek(entries: List<Question>, newestFirst: List<ReviewEvent>, today: Long): StudyWeek {
    val counts = IntArray(7)
    val latest = linkedMapOf<Long, String>()
    var solved = 0
    for (event in newestFirst) {
        if (event.day !in (today - 6)..today) continue
        counts[(event.day - today + 6).toInt()]++
        if (event.result == ReviewResult.SOLVED.name) solved++
        latest.getOrPut(event.questionId) { event.result }
    }
    var nextDay: Long? = null
    var nextCount = 0
    val retry = mutableMapOf<Long, Question>()
    for (card in entries) {
        if (!card.hasAnswer) continue
        if (latest[card.id] == ReviewResult.AGAIN.name) retry[card.id] = card
        val day = card.dueDay ?: continue
        if (day <= today) continue
        if (nextDay == null || day < nextDay) {
            nextDay = day
            nextCount = 1
        } else if (day == nextDay) nextCount++
    }
    return StudyWeek(counts.toList(), solved, latest.keys.mapNotNull(retry::get), nextDay, nextCount)
}
