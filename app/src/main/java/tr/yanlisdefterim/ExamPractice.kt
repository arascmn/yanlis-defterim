package tr.yanlisdefterim

internal data class ExamFocus(val section: ExamSection, val wrong: Int, val blank: Int) {
    val subject: Subject? get() = when (searchKey(section.name)) {
        "türkçe" -> Subject.TURKCE
        "matematik", "temel matematik" -> Subject.MATEMATIK
        "fen", "fen bilimleri" -> Subject.FEN
        "inkilap tarihi", "t.c. inkilap tarihi ve atatürkçülük" -> Subject.INKILAP
        "din kültürü", "din kültürü ve ahlak bilgisi" -> Subject.DIN
        "yabanci dil", "ingilizce" -> Subject.INGILIZCE
        else -> null
    }
}

internal fun ExamResult.focusSections(): List<ExamFocus> =
    template.sections.zip(answers) { section, answer ->
        ExamFocus(section, answer.wrong, section.questions - answer.correct - answer.wrong)
    }.filter { it.wrong + it.blank > 0 }.sortedWith(
        compareByDescending<ExamFocus> { it.wrong.toDouble() / it.section.questions }
            .thenByDescending { it.wrong }
            .thenByDescending { it.blank.toDouble() / it.section.questions },
    )

internal data class ExamPractice(val cards: List<Question>, val pending: Question?)

internal fun examPractice(
    focus: ExamFocus,
    source: String,
    entries: List<Question>,
    misses: Map<Long, Int>,
    today: Long,
): ExamPractice {
    val subject = focus.subject
    val topic = searchKey(focus.section.name)
    val exam = searchKey(source)
    // For sections without a matching notebook subject, require an exact topic match.
    val matching = entries.filter {
        if (subject != null) it.subject == subject.name else searchKey(it.topic) == topic
    }
    val priority = compareByDescending<Question> { searchKey(it.source) == exam }
        .thenByDescending { misses[it.id] ?: 0 }
        .thenByDescending { it.isDue(today) }
        .thenBy { it.dueDay ?: Long.MAX_VALUE }
        .thenByDescending { it.id }
    return ExamPractice(
        matching.filter(Question::hasAnswer).sortedWith(priority).take(5),
        matching.filterNot(Question::hasAnswer).minWithOrNull(priority),
    )
}
