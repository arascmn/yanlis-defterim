package tr.yanlisdefterim

internal enum class ExamScoreKind(val label: String) {
    REPORTED("Belge puanı"),
    LGS_ESTIMATE("Tahmini LGS puanı"),
    TYT_ESTIMATE("Tahmini TYT puanı"),
    SESSION("Oturum puanı"),
    CUSTOM("Şablon puanı"),
}

internal data class ExamScore(val value: Double, val kind: ExamScoreKind) {
    val text get() = buildString {
        append("${kind.label} ${formatNet(value)}")
        if (kind == ExamScoreKind.LGS_ESTIMATE) append(" · 2026 modeli")
    }
}

// Points lost per net below full marks, calibrated against Hesaplama.net's 2026 model.
// The order matches the built-in LGS template.
private val lgsPointsPerNet = listOf(4.18192, 1.68156, 1.92584, 1.61568, 4.98120, 3.83470)
private val tytTestWeights = listOf(33, 17, 33, 17)
internal const val tytScoreMinimum = "Tahmini TYT puanı için Türkçe veya Temel Matematikten en az 0,5 net gerekir."

internal fun ExamTemplate.calculateScore(answers: List<ExamAnswers>): ExamScore? {
    if (answers.size != sections.size || sections.indices.any { !answers[it].fits(sections[it]) }) return null

    val nets = answers.map { it.net(penaltyDivisor) }
    val total = nets.sum() / questionCount
    return when (id) {
        "lgs" -> {
            val pointsLost = sections.indices.sumOf { index ->
                (sections[index].questions - nets[index]) * lgsPointsPerNet[index]
            }
            ExamScore((500 - pointsLost).coerceIn(100.0, 500.0), ExamScoreKind.LGS_ESTIMATE)
        }
        "tyt" -> {
            if (nets[0] < 0.5 && nets[2] < 0.5) return null
            val weightedFraction = sections.indices.sumOf { index ->
                nets[index] / sections[index].questions * tytTestWeights[index]
            } / 100
            ExamScore(100 + 400 * weightedFraction.coerceIn(0.0, 1.0), ExamScoreKind.TYT_ESTIMATE)
        }
        "ayt-say", "ayt-ea", "ayt-soz", "ydt" -> ExamScore(500 * total.coerceIn(0.0, 1.0), ExamScoreKind.SESSION)
        else -> ExamScore(500 * total.coerceIn(0.0, 1.0), ExamScoreKind.CUSTOM)
    }
}

internal val ExamTemplate.scoreExplanation: String
    get() = when (id) {
        "lgs" -> "Tahmin, 2026 LGS modeliyle hesaplanır. Resmî puan sınav geneli istatistiklerine bağlıdır."
        "tyt" -> "Tahmin, ağırlıklı netlerden hesaplanır. Resmî puan sınav geneli istatistiklerine bağlıdır."
        "ayt-say", "ayt-ea", "ayt-soz", "ydt" ->
            "Bu oturumun neti 500 üzerinden gösterilir. YKS puanı için TYT ve ilgili oturum birlikte değerlendirilir."
        else -> "Şablonun yanlış cezası uygulandıktan sonra net 500 üzerinden gösterilir."
    }
