package tr.yanlisdefterim

import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs

internal data class ExamSection(val name: String, val questions: Int)

internal data class ExamTemplate(
    val id: String,
    val name: String,
    val penaltyDivisor: Int,
    val sections: List<ExamSection>,
) {
    val questionCount get() = sections.sumOf(ExamSection::questions)

    init {
        require(id.isNotBlank() && name.isNotBlank() && name.length <= 80)
        require(penaltyDivisor in 0..20 && sections.size in 1..16)
        require(sections.all { it.name.isNotBlank() && it.name.length <= 80 && it.questions in 1..500 })
        require(sections.distinctBy { searchKey(it.name) }.size == sections.size)
    }
}

private val aytLiterature = ExamSection("Edebiyat ve Sosyal Bilimler-1", 40)
private val aytSocial = ExamSection("Sosyal Bilimler-2", 40)
private val aytMath = ExamSection("Matematik", 40)
private val aytScience = ExamSection("Fen Bilimleri", 40)

internal val builtInExamTemplates = listOf(
    ExamTemplate("lgs", "LGS", 3, listOf(
        ExamSection("Türkçe", 20), ExamSection("İnkılap Tarihi", 10), ExamSection("Din Kültürü", 10),
        ExamSection("Yabancı Dil", 10), ExamSection("Matematik", 20), ExamSection("Fen Bilimleri", 20),
    )),
    ExamTemplate("tyt", "YKS · TYT", 4, listOf(
        ExamSection("Türkçe", 40), ExamSection("Sosyal Bilimler", 20),
        ExamSection("Temel Matematik", 40), ExamSection("Fen Bilimleri", 20),
    )),
    ExamTemplate("ayt-say", "YKS · AYT Sayısal", 4, listOf(aytMath, aytScience)),
    ExamTemplate("ayt-ea", "YKS · AYT Eşit Ağırlık", 4, listOf(aytLiterature, aytMath)),
    ExamTemplate("ayt-soz", "YKS · AYT Sözel", 4, listOf(aytLiterature, aytSocial)),
    ExamTemplate("ydt", "YKS · YDT", 4, listOf(ExamSection("Yabancı Dil", 80))),
)

internal val allBuiltInExamTemplates = builtInExamTemplates + combinedYksExamTemplates

internal data class ExamAnswers(val correct: Int, val wrong: Int) {
    fun fits(section: ExamSection) = correct in 0..section.questions && wrong in 0..(section.questions - correct)
    fun net(divisor: Int) = correct - if (divisor == 0) 0.0 else wrong.toDouble() / divisor
}

internal data class ExamResult(
    val id: String,
    val template: ExamTemplate,
    val name: String,
    val day: Long,
    val answers: List<ExamAnswers>,
    val score: Double? = null,
) {
    init {
        require(id.isNotBlank() && name.isNotBlank() && name.length <= 80)
        require(answers.size == template.sections.size)
        require(answers.zip(template.sections).all { (counts, section) -> counts.fits(section) })
        require(score == null || score in 0.0..500.0)
        LocalDate.ofEpochDay(day)
    }

    val correct get() = answers.sumOf(ExamAnswers::correct)
    val wrong get() = answers.sumOf(ExamAnswers::wrong)
    val blank get() = template.questionCount - correct - wrong
    val net get() = answers.sumOf { it.net(template.penaltyDivisor) }
    val displayScore get() = score?.let { ExamScore(it, ExamScoreKind.REPORTED) }
        ?: template.calculateScore(answers)
}

internal data class ExamNotebook(
    val templates: List<ExamTemplate> = emptyList(),
    val results: List<ExamResult> = emptyList(),
) {
    fun merge(incoming: ExamNotebook) = ExamNotebook(
        (templates + incoming.templates).distinctBy(ExamTemplate::id),
        (results + incoming.results).distinctBy(ExamResult::id),
    )
}

internal fun examSeries(results: List<ExamResult>, template: ExamTemplate): List<ExamResult> =
    results.filter { it.template == template }.sortedBy(ExamResult::day)

internal data class ExamSectionAverage(val name: String, val net: Double, val grade: Double)

internal fun examSectionAverages(template: ExamTemplate, series: List<ExamResult>): List<ExamSectionAverage> {
    if (series.isEmpty()) return emptyList()
    return template.sections.mapIndexed { index, section ->
        val net = series.sumOf { it.answers[index].net(template.penaltyDivisor) } / series.size
        ExamSectionAverage(section.name, net, (100 * net / section.questions).coerceIn(0.0, 100.0))
    }
}

private val enteredScore = Regex("[0-9]{1,3}(?:[,.][0-9]{1,5})?")

internal fun parseExamScore(input: String): Double? {
    val value = input.trim()
    return value.takeIf(enteredScore::matches)?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it in 0.0..500.0 }
}

internal fun formatNet(value: Double): String {
    val formatted = String.format(Locale.forLanguageTag("tr-TR"), "%.2f", value)
    return formatted.trimEnd('0').trimEnd(',')
}

internal data class ExamInsight(val headline: String, val detail: String, val nextStep: String)

internal fun summarizeExams(series: List<ExamResult>): ExamInsight? {
    val latest = series.lastOrNull() ?: return null
    val prior = series.getOrNull(series.lastIndex - 1)
    val delta = prior?.let { latest.net - it.net }
    val headline = when {
        delta == null -> "İlk denemende ${formatNet(latest.net)} net yaptın."
        abs(delta) < 0.005 -> "Netin önceki denemeyle aynı."
        delta > 0 -> "Netin önceki denemeye göre ${formatNet(delta)} arttı."
        else -> "Netin önceki denemeye göre ${formatNet(-delta)} düştü."
    }
    val hardest = latest.template.sections.zip(latest.answers)
        .filter { (_, answers) -> answers.wrong > 0 }
        .maxWithOrNull(compareBy<Pair<ExamSection, ExamAnswers>> { (section, answers) ->
            answers.wrong.toDouble() / section.questions
        }.thenBy { it.second.wrong })
    val nextStep = when {
        hardest != null -> {
            val (section, counts) = hardest
            "Önce ${section.name} yanlışlarına dön. Bu bölümde ${section.questions} sorunun ${counts.wrong} tanesi yanlış."
        }
        latest.blank > 0 -> "Yanlışın yok. Süre ayırıp boş bıraktığın sorulardan başlayabilirsin."
        else -> "Tüm soruları doğru cevapladın. Sonraki denemede farklı soru tiplerini dene."
    }
    return ExamInsight(headline, "${latest.correct} doğru · ${latest.wrong} yanlış · ${latest.blank} boş", nextStep)
}
