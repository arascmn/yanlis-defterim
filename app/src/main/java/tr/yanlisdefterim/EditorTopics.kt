package tr.yanlisdefterim

// The notebook already supplies newest-first entries. Keep the most recent spelling.
internal fun suggestedTopics(entries: List<Question>, subject: String, input: String, limit: Int): List<String> {
    if (subject.isBlank()) return emptyList()
    val query = searchKey(input)
    return entries.asSequence()
        .filter { it.subject == subject && it.topic.isNotBlank() }
        .map { it.topic to searchKey(it.topic) }
        .filter { (_, key) -> key != query && query in key }
        .distinctBy { it.second }
        .take(limit)
        .map { it.first }
        .toList()
}
