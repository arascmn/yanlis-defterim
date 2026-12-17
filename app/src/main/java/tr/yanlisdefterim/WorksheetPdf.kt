package tr.yanlisdefterim

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.text.StaticLayout
import android.text.TextPaint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.OutputStream
import java.util.Locale
import kotlin.coroutines.CoroutineContext
import kotlin.math.ceil

internal const val MAX_WORKSHEET_QUESTIONS = 10
internal class WorksheetPhotoException(val questionNumber: Int) :
    IOException("$questionNumber. sorunun fotoğrafı açılamadı.")

private const val A4_WIDTH = 595
private const val A4_HEIGHT = 842
private const val MARGIN = 42
private const val CONTENT_WIDTH = A4_WIDTH - MARGIN * 2
private const val CONTENT_TOP = 78
private const val CONTENT_BOTTOM = 792
private const val CONTENT_HEIGHT = CONTENT_BOTTOM - CONTENT_TOP
private const val ENTRY_HEADING_HEIGHT = 24
private const val ENTRY_GAP = 18
private const val SOLUTION_HEIGHT = 95
private const val PHOTO_GAP = 8
private const val MAX_PHOTO_HEIGHT = 470
private const val MAX_PHOTO_EDGE = 1600
private const val MAX_PHOTO_SOURCE_PIXELS = 64_000_000L

/** Writes a local worksheet on the IO dispatcher. The caller owns [output]. */
internal suspend fun writeWorksheetPdf(
    questions: List<Question>,
    photos: QuestionPhotos,
    includeAnswers: Boolean,
    output: OutputStream,
) {
    require(questions.size in 1..MAX_WORKSHEET_QUESTIONS) {
        "PDF için 1 ile $MAX_WORKSHEET_QUESTIONS arasında soru seçin."
    }

    withContext(Dispatchers.IO) {
        val document = PdfDocument()
        val worksheet = WorksheetPages(document, coroutineContext)
        try {
            questions.forEachIndexed { index, question ->
                ensureActive()
                val number = index + 1
                val photo = question.photoName?.let { name ->
                    decodePhoto(
                        photos.saved(name),
                        maxEdge = MAX_PHOTO_EDGE,
                        software = true,
                        maxSourcePixels = MAX_PHOTO_SOURCE_PIXELS,
                    )
                }
                if (photo == null && (question.photoName != null || question.prompt.isBlank())) {
                    throw WorksheetPhotoException(number)
                }
                try {
                    worksheet.drawEntry(number, question.prompt, photo)
                } finally {
                    photo?.recycle()
                }
            }
            if (includeAnswers) {
                worksheet.startAnswerKey()
                questions.forEachIndexed { index, question ->
                    worksheet.drawEntry(index + 1, question.correctAnswer)
                }
            }
            worksheet.finishPage()
            ensureActive()
            document.writeTo(output)
        } finally {
            worksheet.finishPage()
            document.close()
        }
    }
}

private class WorksheetPages(
    private val document: PdfDocument,
    private val coroutineContext: CoroutineContext,
) {
    private val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        textSize = 12f
        textLocale = Locale.forLanguageTag("tr-TR")
    }
    private val labelPaint = Paint(bodyPaint).apply { typeface = Typeface.DEFAULT_BOLD }
    private val footerPaint = Paint(bodyPaint).apply {
        textSize = 10f
        textAlign = Paint.Align.RIGHT
    }
    private val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.GRAY
        strokeWidth = 0.5f
    }
    private val imagePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private var answerKey = false
    private var page: PdfDocument.Page? = null
    private var pageNumber = 0
    private var y = CONTENT_TOP
    private val canvas: Canvas get() = checkNotNull(page).canvas

    fun startAnswerKey() {
        finishPage()
        answerKey = true
    }

    fun finishPage() {
        page?.let(document::finishPage)
        page = null
    }

    fun drawEntry(number: Int, text: String, photo: Bitmap? = null) {
        coroutineContext.ensureActive()
        val layout = text.takeIf(String::isNotBlank)?.let(::layoutText)
        val imageScale = photo?.let {
            minOf(CONTENT_WIDTH.toFloat() / it.width, MAX_PHOTO_HEIGHT.toFloat() / it.height)
        } ?: 0f
        val photoHeight = photo?.let { ceil(it.height * imageScale).toInt() } ?: 0
        val solutionHeight = if (answerKey) 0 else SOLUTION_HEIGHT
        val afterText = solutionHeight + if (photo != null) PHOTO_GAP + photoHeight else 0
        val entryHeight = ENTRY_HEADING_HEIGHT + (layout?.height ?: 0) + afterText
        val firstTextHeight = layout?.getLineBottom(0) ?: 0

        // Keep a short entry together. Long entries start with at least one line.
        val startingHeight = if (entryHeight <= CONTENT_HEIGHT) entryHeight
            else ENTRY_HEADING_HEIGHT + firstTextHeight
        if (page == null || y + startingHeight > CONTENT_BOTTOM) startPage()
        drawEntryHeading(number)
        if (layout != null) {
            drawTextAcrossPages(number, layout, if (photo == null) solutionHeight else 0)
        }
        if (photo != null) {
            if (y + afterText > CONTENT_BOTTOM) startContinuation(number)
            y += PHOTO_GAP
            val photoWidth = photo.width * imageScale
            val x = (A4_WIDTH - photoWidth) / 2
            val bounds = RectF(x, y.toFloat(), x + photoWidth, y + photo.height * imageScale)
            canvas.drawBitmap(photo, null, bounds, imagePaint)
            y += photoHeight
        }
        if (!answerKey) drawSolutionSpace()
        y += ENTRY_GAP
    }

    private fun layoutText(text: String): StaticLayout {
        val builder = StaticLayout.Builder.obtain(text, 0, text.length, bodyPaint, CONTENT_WIDTH)
            .setLineSpacing(3f, 1f)
        if (Build.VERSION.SDK_INT >= 28) builder.setUseLineSpacingFromFallbacks(true)
        return builder.build()
    }

    private fun drawTextAcrossPages(number: Int, layout: StaticLayout, finalSpace: Int) {
        var firstLine = 0
        while (firstLine < layout.lineCount) {
            val top = layout.getLineTop(firstLine)
            val available = CONTENT_BOTTOM - y
            var endLine = firstLine
            while (endLine < layout.lineCount) {
                val height = layout.getLineBottom(endLine) - top
                val reserve = if (endLine == layout.lineCount - 1) finalSpace else 0
                if (height + reserve > available) break
                endLine++
            }
            if (endLine > firstLine) {
                val height = layout.getLineTop(endLine) - top
                val checkpoint = canvas.save()
                try {
                    // Layout treats the clip bottom as inclusive when choosing which lines to draw.
                    // Use one point of interline spacing to keep the next line out of this page.
                    val clipBottom = y + height - if (endLine < layout.lineCount) 1 else 0
                    canvas.clipRect(MARGIN, y, A4_WIDTH - MARGIN, clipBottom)
                    canvas.translate(MARGIN.toFloat(), (y - top).toFloat())
                    layout.draw(canvas)
                } finally {
                    canvas.restoreToCount(checkpoint)
                }
                y += height
                firstLine = endLine
            }
            if (firstLine < layout.lineCount) startContinuation(number)
        }
    }

    private fun startContinuation(number: Int) {
        startPage()
        drawEntryHeading(number, continued = true)
    }

    private fun startPage() {
        coroutineContext.ensureActive()
        finishPage()
        pageNumber++
        page = document.startPage(PdfDocument.PageInfo.Builder(A4_WIDTH, A4_HEIGHT, pageNumber).create())
        val title = if (answerKey) "Cevap anahtarı" else "Yanlış Defterim • Çalışma kâğıdı"
        drawLabel(title, 55, 19f)
        drawRule(65)
        canvas.drawText(pageNumber.toString(), (A4_WIDTH - MARGIN).toFloat(), 816f, footerPaint)
        y = CONTENT_TOP
    }

    private fun drawEntryHeading(number: Int, continued: Boolean = false) {
        val suffix = if (continued) " (devam)" else ""
        drawLabel("$number. Soru$suffix", y + 14, 13f)
        y += ENTRY_HEADING_HEIGHT
    }

    private fun drawSolutionSpace() {
        drawLabel("Çözüm alanı", y + 19, 10f)
        repeat(3) { line -> drawRule(y + 40 + line * 24) }
        y += SOLUTION_HEIGHT
    }

    private fun drawLabel(text: String, baseline: Int, size: Float) {
        labelPaint.textSize = size
        canvas.drawText(text, MARGIN.toFloat(), baseline.toFloat(), labelPaint)
    }

    private fun drawRule(at: Int) {
        canvas.drawLine(MARGIN.toFloat(), at.toFloat(), (A4_WIDTH - MARGIN).toFloat(), at.toFloat(), rulePaint)
    }
}
