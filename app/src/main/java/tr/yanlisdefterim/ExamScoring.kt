package tr.yanlisdefterim

internal enum class ExamScoreKind(val label: String) {
    REPORTED("Belge puanı"),
    LGS_ESTIMATE("Tahmini LGS puanı"),
    TYT_ESTIMATE("Tahmini TYT puanı"),
    SAY_ESTIMATE("Tahmini SAY puanı"),
    EA_ESTIMATE("Tahmini EA puanı"),
    SOZ_ESTIMATE("Tahmini SÖZ puanı"),
    DIL_ESTIMATE("Tahmini DİL puanı"),
    SESSION("Oturum puanı"),
    CUSTOM("Şablon puanı"),
}

internal data class ExamScore(val value: Double, val kind: ExamScoreKind) {
    val text get() = buildString {
        append("${kind.label} ${formatNet(value)}")
        if (kind == ExamScoreKind.LGS_ESTIMATE) append(" · 2026 modeli")
    }
}

// MEB documents the official scoring method, which needs cohort statistics.
// This offline model uses fixed point losses calibrated against Hesaplama.net's 2026 calculator.
// Values follow the order of the built-in LGS template.
private val lgsPointsPerNet = listOf(4.18192, 1.68156, 1.92584, 1.61568, 4.98120, 3.83470)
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
        "ayt-say", "ayt-ea", "ayt-soz", "ydt" -> ExamScore(500 * total.coerceIn(0.0, 1.0), ExamScoreKind.SESSION)
        else -> {
            val track = yksTrack()
            if (track == null) {
                ExamScore(500 * total.coerceIn(0.0, 1.0), ExamScoreKind.CUSTOM)
            } else {
                track.estimate(track.answersBySubject(answers))?.let { ExamScore(it.exam, track.scoreKind) }
            }
        }
    }
}

internal val ExamTemplate.scoreExplanation: String
    get() = when (id) {
        "lgs" -> "Tahmin, 2026 LGS modeliyle hesaplanır. Resmî puan sınav geneli istatistiklerine bağlıdır."
        "tyt", "yks-say", "yks-ea", "yks-soz", "yks-dil" ->
            "Tahmin, ÖSYM test ağırlıklarına göre hesaplanır. Resmî puan sınav geneli istatistiklerine bağlıdır."
        "ayt-say", "ayt-ea", "ayt-soz", "ydt" ->
            "Bu gösterge oturum netini 500 üzerinden ölçekler. TYT ile birlikte tahmin için YKS puan hesaplayıcısını aç."
        else -> "Şablonun yanlış cezası uygulandıktan sonra net 500 üzerinden gösterilir."
    }

private val YksTrack.scoreKind get() = when (this) {
    YksTrack.TYT -> ExamScoreKind.TYT_ESTIMATE
    YksTrack.SAY -> ExamScoreKind.SAY_ESTIMATE
    YksTrack.EA -> ExamScoreKind.EA_ESTIMATE
    YksTrack.SOZ -> ExamScoreKind.SOZ_ESTIMATE
    YksTrack.DIL -> ExamScoreKind.DIL_ESTIMATE
}
