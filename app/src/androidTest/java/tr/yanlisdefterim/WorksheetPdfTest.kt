package tr.yanlisdefterim

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class WorksheetPdfTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val photos = QuestionPhotos(context)
    private val photoNames = mutableListOf<String>()

    @After
    fun removeTestPhotos() {
        photoNames.forEach { photos.saved(it).delete() }
    }

    @Test
    fun answerKeyIsOptionalAndBeginsOnItsOwnPage() = runBlocking {
        val questions = listOf(question(prompt = "Çığ, yağış ve rüzgâr.", answer = "Fotosentez"))
        val withoutKey = temporaryPdf(questions)
        val withKey = temporaryPdf(questions, includeAnswers = true)
        try {
            withoutKey.withRenderer { plain ->
                withKey.withRenderer { keyed ->
                    assertEquals(1, plain.pageCount)
                    assertEquals(2, keyed.pageCount)
                    plain.render(0) { questionPage ->
                        keyed.render(0) { assertTrue(questionPage.sameAs(it)) }
                    }
                }
            }
        } finally {
            withoutKey.delete()
            withKey.delete()
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = 35)
    fun longTurkishPromptAndAnswerContinueAcrossA4PagesInOrder() = runBlocking {
        val prompt = longTurkishText("SORUSATIR", 130)
        val answer = longTurkishText("YANITSATIR", 140)
        val questions = listOf(question(prompt = prompt, answer = answer))
        val file = cacheFixture("worksheet-test-long-a4.pdf", questions, includeAnswers = true)
        file.withRenderer { renderer ->
            val pageTexts = (0 until renderer.pageCount).map { index ->
                renderer.render(index, ::assertClearMargins)
                renderer.openPage(index).use { page -> page.textContents.joinToString(" ") { it.text } }
            }
            val answerStart = pageTexts.indexOfFirst { "YANITSATIR" in it }
            assertTrue("The prompt should span several pages", answerStart >= 3)
            assertTrue("The answer should span several pages", pageTexts.size - answerStart >= 3)
            assertTrue("Cevap anahtarı" in pageTexts[answerStart])

            val questionPages = pageTexts.take(answerStart).joinToString(" ")
            val answerPages = pageTexts.drop(answerStart).joinToString(" ")
            assertTrue("Öğrenci çığ, yağış ve rüzgârı ölçtü." in questionPages)
            assertTrue("Öğrenci çığ, yağış ve rüzgârı ölçtü." in answerPages)
            assertEquals(expectedMarkers("SORUSATIR", 130), actualMarkers("SORUSATIR", questionPages))
            assertEquals(expectedMarkers("YANITSATIR", 140), actualMarkers("YANITSATIR", answerPages))
            assertFalse("SORUSATIR" in answerPages)
            assertEquals(1, Regex("Çözüm alanı").findAll(questionPages).count())
            assertFalse("Çözüm alanı" in answerPages)
        }
    }

    @Test
    fun portraitAndLandscapePhotosKeepTheirAspectRatioAndExifOrientation() = runBlocking {
        val portrait = savePhoto(480, 240, Color.RED, rotate = true)
        val landscape = savePhoto(480, 240, Color.BLUE)
        val file = cacheFixture(
            "worksheet-test-photos-a4.pdf",
            listOf(question(photoName = portrait), question(photoName = landscape)),
        )
        file.withRenderer { renderer ->
            assertEquals(2, renderer.pageCount)
            renderer.render(0) { bitmap ->
                assertClearMargins(bitmap)
                val bounds = colorBounds(bitmap) { red, blue -> red > 180 && blue < 55 }
                assertTrue("Portrait bounds were $bounds", bounds.height() > 350)
                assertEquals(0.5, bounds.width().toDouble() / bounds.height(), 0.02)
            }
            renderer.render(1) { bitmap ->
                assertClearMargins(bitmap)
                val bounds = colorBounds(bitmap) { red, blue -> blue > 180 && red < 55 }
                assertTrue("Landscape bounds were $bounds", bounds.width() > 420)
                assertEquals(2.0, bounds.width().toDouble() / bounds.height(), 0.03)
            }
        }
    }

    @Test
    fun missingOrCorruptPhotoFailsClearlyWhenItIsTheOnlyPrompt() = runBlocking {
        val missing = UUID.randomUUID().toString()
        val corrupt = "bozuk görsel".byteInputStream().use(photos::publish).also { photoNames += it }
        for (name in listOf(missing, corrupt)) {
            val output = ByteArrayOutputStream()
            val failure = runCatching {
                writeWorksheetPdf(listOf(question(prompt = "Önceki soru."), question(photoName = name)), photos, false, output)
            }.exceptionOrNull()
            assertTrue(failure is IOException)
            assertTrue(failure?.message.orEmpty().startsWith("2. soru"))
            assertEquals(0, output.size())
        }
    }

    @Test
    fun aWrittenPromptDoesNotHideAMissingOrCorruptQuestionPhoto() = runBlocking {
        val missing = UUID.randomUUID().toString()
        val corrupt = "bozuk görsel".byteInputStream().use(photos::publish).also { photoNames += it }
        for (name in listOf(missing, corrupt)) {
            val output = ByteArrayOutputStream()
            val failure = runCatching {
                writeWorksheetPdf(
                    listOf(question(prompt = "Şekildeki uzunluğu bul.", photoName = name)),
                    photos, false, output,
                )
            }.exceptionOrNull()
            assertTrue(failure is WorksheetPhotoException && failure.questionNumber == 1)
            assertEquals(0, output.size())
        }
    }

    @Test
    fun enforcesSelectionLimitAndLeavesTheOutputStreamOpen() = runBlocking {
        assertEquals(10, MAX_WORKSHEET_QUESTIONS)
        val output = object : ByteArrayOutputStream() {
            var wasClosed = false
            override fun close() {
                wasClosed = true
                super.close()
            }
        }
        val question = question(prompt = "Örnek soru")
        for (count in listOf(0, MAX_WORKSHEET_QUESTIONS + 1)) {
            val failure = runCatching {
                writeWorksheetPdf(List(count) { question }, photos, false, output)
            }.exceptionOrNull()
            assertTrue(failure is IllegalArgumentException)
            assertEquals(0, output.size())
            assertFalse(output.wasClosed)
        }
        writeWorksheetPdf(List(MAX_WORKSHEET_QUESTIONS) { question }, photos, false, output)
        assertTrue(output.size() > 0)
        assertFalse(output.wasClosed)
    }

    private fun question(
        prompt: String = "",
        answer: String = "",
        photoName: String? = null,
    ) = Question(
        subject = Subject.TURKCE.name,
        topic = "",
        prompt = prompt,
        correctAnswer = answer,
        originalAnswer = "",
        source = "",
        reason = "",
        photoName = photoName,
        dueDay = null,
    )

    private fun savePhoto(width: Int, height: Int, color: Int, rotate: Boolean = false): String {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val bytes = ByteArrayOutputStream()
        try {
            bitmap.eraseColor(color)
            assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, 95, bytes))
        } finally {
            bitmap.recycle()
        }
        val name = bytes.toByteArray().inputStream().use(photos::publish)
        photoNames += name
        if (rotate) {
            val exif = ExifInterface(photos.saved(name).path)
            exif.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            exif.saveAttributes()
        }
        return name
    }

    private suspend fun temporaryPdf(questions: List<Question>, includeAnswers: Boolean = false): File {
        val file = File.createTempFile("worksheet-test-", ".pdf", context.cacheDir)
        return writePdf(file, questions, includeAnswers)
    }

    // Named fixtures are kept in the target app's cache for visual inspection with adb run-as.
    private suspend fun cacheFixture(
        name: String,
        questions: List<Question>,
        includeAnswers: Boolean = false,
    ): File = writePdf(File(context.cacheDir, name), questions, includeAnswers)

    private suspend fun writePdf(file: File, questions: List<Question>, includeAnswers: Boolean): File {
        file.outputStream().use { writeWorksheetPdf(questions, photos, includeAnswers, it) }
        return file
    }

    private fun File.withRenderer(block: (PdfRenderer) -> Unit) {
        PdfRenderer(ParcelFileDescriptor.open(this, ParcelFileDescriptor.MODE_READ_ONLY)).use(block)
    }

    private fun PdfRenderer.render(index: Int, block: (Bitmap) -> Unit) {
        openPage(index).use { page ->
            assertEquals(595, page.width)
            assertEquals(842, page.height)
            val bitmap = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
            try {
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                block(bitmap)
            } finally {
                bitmap.recycle()
            }
        }
    }

    private fun assertClearMargins(bitmap: Bitmap) {
        var hasInk = false
        val row = IntArray(bitmap.width)
        for (y in 0 until bitmap.height) {
            bitmap.getPixels(row, 0, row.size, 0, y, row.size, 1)
            for (x in row.indices) {
                if (row[x] == Color.WHITE) continue
                if (x < 40 || x >= bitmap.width - 40 || y < 30 || y >= bitmap.height - 22) {
                    throw AssertionError("Ink outside the print margins at ($x, $y)")
                }
                hasInk = true
            }
        }
        assertTrue("Page has no visible content", hasInk)
    }

    private fun colorBounds(bitmap: Bitmap, matches: (Int, Int) -> Boolean): Rect {
        var bounds: Rect? = null
        val row = IntArray(bitmap.width)
        for (y in 0 until bitmap.height) {
            bitmap.getPixels(row, 0, row.size, 0, y, row.size, 1)
            for (x in row.indices) {
                val pixel = row[x]
                if (Color.green(pixel) >= 55 || !matches(Color.red(pixel), Color.blue(pixel))) continue
                val current = bounds
                if (current == null) bounds = Rect(x, y, x + 1, y + 1)
                else current.union(x, y, x + 1, y + 1)
            }
        }
        assertNotNull("Photo color was absent from the rendered page", bounds)
        return checkNotNull(bounds)
    }

    private fun longTurkishText(prefix: String, count: Int): String =
        expectedMarkers(prefix, count).joinToString("\n") { marker ->
            "$marker Öğrenci çığ, yağış ve rüzgârı ölçtü. " +
                "Ölçüm sonuçlarına göre karşılaştırma yapıp düşüncesini açıkladı."
        }

    private fun expectedMarkers(prefix: String, count: Int) =
        (1..count).map { "$prefix${String.format(Locale.ROOT, "%03d", it)}" }

    private fun actualMarkers(prefix: String, contents: String) =
        Regex("${prefix}[0-9]{3}").findAll(contents).map { it.value }.toList()
}
