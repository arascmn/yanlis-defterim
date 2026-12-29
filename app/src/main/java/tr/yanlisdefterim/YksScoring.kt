package tr.yanlisdefterim

internal enum class YksSubject(val section: ExamSection) {
    TURKISH(ExamSection("Türkçe", 40)),
    SOCIAL(ExamSection("Sosyal Bilimler", 20)),
    BASIC_MATH(ExamSection("Temel Matematik", 40)),
    SCIENCE(ExamSection("Fen Bilimleri", 20)),
    MATH(ExamSection("Matematik", 40)),
    PHYSICS(ExamSection("Fizik", 14)),
    CHEMISTRY(ExamSection("Kimya", 13)),
    BIOLOGY(ExamSection("Biyoloji", 13)),
    LITERATURE(ExamSection("Türk Dili ve Edebiyatı", 24)),
    HISTORY_1(ExamSection("Tarih-1", 10)),
    GEOGRAPHY_1(ExamSection("Coğrafya-1", 6)),
    HISTORY_2(ExamSection("Tarih-2", 11)),
    GEOGRAPHY_2(ExamSection("Coğrafya-2", 11)),
    PHILOSOPHY(ExamSection("Felsefe Grubu", 12)),
    RELIGION_OR_PHILOSOPHY(ExamSection("Din Kültürü / İlave Felsefe", 6)),
    LANGUAGE(ExamSection("Yabancı Dil", 80)),
}

internal data class YksTest(val subject: YksSubject, val weight: Int)

// ÖSYM 2026 YKS guide, tables 1C–1E. Net fractions approximate standardized scores offline.
internal val yksTytTests = listOf(
    YksTest(YksSubject.TURKISH, 33),
    YksTest(YksSubject.SOCIAL, 17),
    YksTest(YksSubject.BASIC_MATH, 33),
    YksTest(YksSubject.SCIENCE, 17),
)

private val yksLiterature =
    listOf(YksTest(YksSubject.LITERATURE, 18), YksTest(YksSubject.HISTORY_1, 7), YksTest(YksSubject.GEOGRAPHY_1, 5))

internal enum class YksTrack(val label: String, val tests: List<YksTest>) {
    TYT("TYT", emptyList()),
    SAY(
        "SAY", listOf(
            YksTest(YksSubject.MATH, 30),
            YksTest(YksSubject.PHYSICS, 10),
            YksTest(YksSubject.CHEMISTRY, 10),
            YksTest(YksSubject.BIOLOGY, 10),
        ),
    ),
    EA("EA", listOf(YksTest(YksSubject.MATH, 30)) + yksLiterature),
    SOZ(
        "SÖZ", yksLiterature + listOf(
            YksTest(YksSubject.HISTORY_2, 8),
            YksTest(YksSubject.GEOGRAPHY_2, 8),
            YksTest(YksSubject.PHILOSOPHY, 9),
            YksTest(YksSubject.RELIGION_OR_PHILOSOPHY, 5),
        ),
    ),
    DIL("DİL", listOf(YksTest(YksSubject.LANGUAGE, 60)));

    val resultTemplateId get() = if (this == TYT) "tyt" else "yks-${name.lowercase()}"
    val allTests get() = yksTytTests + tests

    fun answersBySubject(answers: List<ExamAnswers>) = allTests.map(YksTest::subject).zip(answers).toMap()

    val unavailableScoreMessage get() = if (this == TYT) tytScoreMinimum else "$tytScoreMinimum $minimumMessage"

    val minimumMessage get() = when (this) {
        TYT -> tytScoreMinimum
        SAY -> "AYT Matematik veya Fen Bilimleri testinde en az 0,5 net gerekir."
        EA -> "AYT Matematik veya Edebiyat ve Sosyal Bilimler-1 testinde en az 0,5 net gerekir."
        SOZ -> "AYT Sosyal Bilimler-1 veya Sosyal Bilimler-2 testinde en az 0,5 net gerekir."
        DIL -> "YDT Yabancı Dil testinde en az 0,5 net gerekir."
    }

    fun hasMinimum(nets: Map<YksSubject, Double>): Boolean {
        fun total(vararg subjects: YksSubject) = subjects.sumOf(nets::getValue)
        return when (this) {
            TYT -> maxOf(total(YksSubject.TURKISH), total(YksSubject.BASIC_MATH))
            SAY -> maxOf(total(YksSubject.MATH), total(YksSubject.PHYSICS, YksSubject.CHEMISTRY, YksSubject.BIOLOGY))
            EA -> maxOf(total(YksSubject.MATH), total(YksSubject.LITERATURE, YksSubject.HISTORY_1, YksSubject.GEOGRAPHY_1))
            SOZ -> maxOf(total(YksSubject.LITERATURE, YksSubject.HISTORY_1, YksSubject.GEOGRAPHY_1), total(YksSubject.HISTORY_2, YksSubject.GEOGRAPHY_2, YksSubject.PHILOSOPHY, YksSubject.RELIGION_OR_PHILOSOPHY))
            DIL -> total(YksSubject.LANGUAGE)
        } >= 0.5
    }
}

internal data class YksEstimate(val exam: Double, val placement: Double?)

internal fun YksTrack.estimate(
    answers: Map<YksSubject, ExamAnswers>,
    diplomaGrade: Double? = null,
    reducedObp: Boolean = false,
): YksEstimate? {
    if (diplomaGrade != null && diplomaGrade !in 0.0..100.0) return null
    val subjects = allTests.map(YksTest::subject)
    if (subjects.any { answers[it]?.fits(it.section) != true }) return null
    val nets = subjects.associateWith { answers.getValue(it).net(4) }
    if (!YksTrack.TYT.hasMinimum(nets) || !hasMinimum(nets)) return null

    fun weightedPercent(tests: List<YksTest>) = tests.sumOf { (subject, weight) ->
        nets.getValue(subject) / subject.section.questions * weight
    }
    val tyt = weightedPercent(yksTytTests)
    val percentage = if (this == YksTrack.TYT) tyt else 0.4 * tyt + weightedPercent(tests)
    val exam = 100 + 4 * percentage.coerceIn(0.0, 100.0)
    val obpMultiplier = if (reducedObp) 0.06 else 0.12
    val placement = diplomaGrade?.let { exam + it.coerceAtLeast(50.0) * 5 * obpMultiplier }
    return YksEstimate(exam, placement)
}

internal fun parseDiplomaGrade(text: String): Double? = parseExamScore(text)?.takeIf { it <= 100.0 }

internal val combinedYksExamTemplates: List<ExamTemplate> by lazy {
    YksTrack.entries.filter { it != YksTrack.TYT }.map { track ->
        ExamTemplate(track.resultTemplateId, "YKS · ${track.label} puanı", 4, track.allTests.map { test ->
            val session = when {
                test in yksTytTests -> "TYT"
                track == YksTrack.DIL -> "YDT"
                else -> "AYT"
            }
            test.subject.section.let { it.copy(name = "$session · ${it.name}") }
        })
    }

}

internal fun ExamTemplate.yksTrack() = YksTrack.entries.firstOrNull { it.resultTemplateId == id }
