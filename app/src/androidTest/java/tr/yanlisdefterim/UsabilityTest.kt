package tr.yanlisdefterim

import android.content.Context
import android.graphics.Bitmap
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.tryPerformAccessibilityChecks
import androidx.compose.ui.unit.Density
import androidx.core.content.edit
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicBoolean

@SdkSuppress(minSdkVersion = 34)
class UsabilityTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val coachSettings by lazy {
        ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("study-coach", Context.MODE_PRIVATE)
    }
    private var initialSubject: String? = null
    private var initialBudget: Int? = null

    @Before
    fun resetCoachSettings() {
        initialSubject = coachSettings.getString("subject", null)
        initialBudget = coachSettings.takeIf { it.contains("minutes") }?.getInt("minutes", 10)
        coachSettings.edit { remove("subject"); remove("minutes") }
    }

    @After
    fun restoreCoachSettings() {
        coachSettings.edit {
            putString("subject", initialSubject)
            val minutes = initialBudget
            if (minutes == null) remove("minutes") else putInt("minutes", minutes)
        }
    }

    @Test
    fun homeExposesNamedCameraAndUnansweredActions() {
        val requestedCamera = AtomicBoolean()
        val openedPending = AtomicBoolean()
        val today = LocalDate.of(2026, 12, 14)
        compose.setContent {
            NotebookTheme {
                TodayScreen(
                    entries = listOf(question(1, "")),
                    today = today,
                    onAdd = {},
                    onCamera = { requestedCamera.set(true) },
                    onReview = {},
                    onPending = { openedPending.set(true) },
                    saves = 1,
                    onAppearance = {},
                )
            }
        }

        compose.enableAccessibilityChecks()
        compose.onRoot().tryPerformAccessibilityChecks()
        compose.onNodeWithText("Fotoğrafla ekle").assertHasClickAction().performClick()
        compose.onNodeWithText("Cevap bekleyenler").assertHasClickAction().performClick()
        assertTrue(requestedCamera.get())
        assertTrue(openedPending.get())
    }

    @Test
    fun selfTestResumesWithAnswersHiddenAndLetsStudentsGradeAtTheEnd() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val preferences = context.getSharedPreferences("self-test", Context.MODE_PRIVATE)
        val previous = preferences.getString("run", null)
        preferences.edit { remove("run") }
        try {
            val visible = mutableStateOf(true)
            val questions = listOf(
                question(1, "Gizli cevap A").copy(topic = "Kesirler"),
                question(2, "Gizli cevap B").copy(topic = "Denklemler"),
                question(3, "Fen cevabı").copy(subject = Subject.FEN.name),
            )
            val photos = QuestionPhotos(context)
            compose.setContent {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.5f)) {
                    NotebookTheme {
                        if (visible.value) SelfTestScreen(questions, photos, onAdd = {})
                    }
                }
            }

            compose.enableAccessibilityChecks()
            compose.onNodeWithText("Tüm dersler").performClick()
            compose.onNodeWithText("Matematik").performClick()
            compose.onNodeWithText("2 soru").performClick()
            compose.onNodeWithText("Soru 1 / 2").assertIsDisplayed()
            compose.onNodeWithText("Gizli cevap", substring = true).assertDoesNotExist()
            compose.onNode(hasSetTextAction()).performTextInput("Deneme cevabım")
            compose.onNodeWithText("Sonraki soru").performScrollTo().performClick()
            compose.onNodeWithText("Gizli cevap", substring = true).assertDoesNotExist()
            compose.runOnIdle { visible.value = false }
            compose.waitForIdle()
            compose.runOnIdle { visible.value = true }
            compose.onNodeWithText("Soru 2 / 2").assertIsDisplayed()
            compose.onNodeWithText("Önceki soru").performScrollTo().performClick()
            compose.onNode(hasSetTextAction()).assert(hasText("Deneme cevabım"))
            compose.onNodeWithText("Sonraki soru").performScrollTo().performClick()
            compose.onNodeWithText("Cevapları karşılaştır").performScrollTo().performClick()
            compose.onNodeWithText("1 boş soru").assertIsDisplayed()
            compose.onNodeWithText("Gizli cevap", substring = true).assertDoesNotExist()
            compose.onNodeWithText("Sonuçları aç").performClick()
            compose.onNodeWithText("Cevabın: Deneme cevabım").assertIsDisplayed()
            compose.onNodeWithText("Doğru").performClick()
            compose.onNodeWithText("1 doğru · 0 yanlış · 1 boş · 0 değerlendirilecek").assertExists()
            compose.onNodeWithText("Fen cevabı", substring = true).assertDoesNotExist()
        } finally {
            preferences.edit { putString("run", previous) }
        }
    }

    @Test
    fun reviewKeepsTheAnswerOutOfTheAccessibilityTreeUntilTheCardIsTurned() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val database = Room.inMemoryDatabaseBuilder(context, NotebookDatabase::class.java).build()
        try {
            val notebook = Notebook(database, QuestionPhotos(context))
            val entry = question(2, "Yalnızca arka yüzde").copy(hint = "Önce grupla", explanation = "Çözümü kontrol et")
            val rated = mutableListOf<Pair<ReviewResult, ReviewCorrection?>>()
            val run = mutableStateOf(ReviewRun(listOf(entry.id)))
            var retry = emptyList<Question>()
            compose.setContent {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.5f)) {
                    NotebookTheme {
                        ReviewScreen(
                            entries = listOf(entry, question(3, "Başka cevap")),
                            notebook = notebook,
                            today = entry.dueDay!!,
                            run = run.value,
                            busy = false,
                            error = null,
                            canUndo = false,
                            onStart = { _, _ -> },
                            onRate = { _, result, note -> rated += result to note },
                            onUndo = {},
                            onExit = {},
                            onReset = {},
                            onRetry = { retry = it },
                            onEnd = {},
                            onAdd = {},
                            onEdit = {},
                            cardDesign = Reward.GRID_PAPER,
                        )
                    }
                }
            }

            compose.enableAccessibilityChecks()
            compose.onNodeWithText("Yalnızca arka yüzde").assertDoesNotExist()
            compose.onNodeWithText("Çözümü kontrol et").assertDoesNotExist()
            compose.onNodeWithText("Önce grupla").assertDoesNotExist()
            compose.onNodeWithText("İpucu göster").assertHasClickAction().performClick()
            compose.onNodeWithText("Önce grupla").assertIsDisplayed()
            compose.onNodeWithText("Yalnızca arka yüzde").assertDoesNotExist()
            compose.onNodeWithText("Kartı çevir").assertHasClickAction().performClick()
            compose.onNodeWithText("Yalnızca arka yüzde").assertExists()
            compose.onNodeWithText("Çözümü kontrol et").assertExists()
            compose.onNodeWithText("Önce grupla").assertDoesNotExist()
            compose.onNodeWithText("Bir örnek soru").assertExists()
            compose.onNodeWithText("Cevabı gizle").assertHasClickAction().performClick()
            compose.onNodeWithText("Yalnızca arka yüzde").assertDoesNotExist()
            compose.onNodeWithText("Önce grupla").assertDoesNotExist()
            compose.onNodeWithText("Kartı çevir").performClick()
            compose.onNodeWithText("Notla tekrar planla").performClick()
            compose.onNodeWithText("Vazgeç").performClick()
            compose.runOnIdle { assertTrue(rated.isEmpty()) }
            compose.onNodeWithText("Tekrar gerekli").performClick()
            compose.onNodeWithText("Kaydet ve tekrara al").assertDoesNotExist()
            compose.runOnIdle { assertEquals(listOf(ReviewResult.AGAIN to null), rated) }
            compose.onNodeWithText("Notla tekrar planla").performClick()
            compose.onNode(hasSetTextAction()).performTextInput("Grupları işaretle")
            compose.onNodeWithText("Kaydet ve tekrara al").performClick()
            compose.runOnIdle {
                assertEquals(ReviewResult.AGAIN to ReviewCorrection(null, "Grupları işaretle"), rated.last())
                run.value = run.value.advance(entry.id, ReviewResult.AGAIN).copy(reviewed = 2)
            }
            compose.onNodeWithText("Matematik · Toplama").assertIsDisplayed()
            compose.onNodeWithText("1 zor kartla prova yap").performClick()
            compose.runOnIdle { assertEquals(listOf(entry), retry) }
        } finally {
            database.close()
        }
    }

    @Test
    fun completedReviewCanClearFiltersAndStartAShortPracticeAtLargeTextSize() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val database = Room.inMemoryDatabaseBuilder(context, NotebookDatabase::class.java).build()
        val today = LocalDate.of(2026, 12, 14).toEpochDay()
        val cards = (1L..11L).map { id ->
            question(id, "Cevap $id").copy(
                topic = "Işık $id",
                subject = if (id <= 4) Subject.FEN.name else Subject.MATEMATIK.name,
            )
        }
        var practice = emptyList<Question>()
        try {
            val notebook = Notebook(database, QuestionPhotos(context))
            compose.setContent {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.5f)) {
                    NotebookTheme {
                        ReviewScreen(
                            entries = cards, notebook = notebook, today = today, run = null,
                            busy = false, error = null, canUndo = false, onStart = { _, _ -> },
                            onRate = { _, _, _ -> }, onUndo = {}, onExit = {}, onReset = {},
                            onRetry = { practice = it }, onEnd = {}, onAdd = {}, onEdit = {},
                            reviews = cards.map { ReviewEvent("completed-${it.id}", it.id, today, ReviewResult.SOLVED.name) },
                        )
                    }
                }
            }
            compose.onNodeWithText("Tamamlanmış tekrarlar").performClick()
            compose.onNodeWithText("11 kart bulundu").assertIsDisplayed()
            compose.onNodeWithText("10 kart").assertHasClickAction()
            compose.onNodeWithText("Tüm dersler").performClick()
            compose.onNodeWithText("İngilizce").performClick()
            compose.onNodeWithText("Eşleşen kart yok").assertIsDisplayed()
            compose.onNodeWithText("Filtreleri temizle").performClick()
            compose.onNodeWithText("11 kart bulundu").assertIsDisplayed()
            compose.onNodeWithText("Tüm dersler").performClick()
            compose.onNodeWithText("Fen Bilimleri").performClick()
            compose.onNode(hasSetTextAction()).performTextInput("IŞIK")
            compose.onNodeWithText("4 kart bulundu").assertIsDisplayed()
            compose.onNodeWithText("4 kart").assertHasClickAction()
            compose.onNodeWithText("10 kart").assertDoesNotExist()
            compose.onNodeWithText("3 kart").performClick()
            compose.runOnIdle { assertEquals(listOf(cards[3], cards[2], cards[1]), practice) }
        } finally {
            database.close()
        }
    }

    @Test
    fun coachExplainsAndStartsTheRecommendedDueSessionAtLargeTextSize() {
        val today = LocalDate.of(2026, 12, 14).toEpochDay()
        val planned = AtomicBoolean()
        val resumed = AtomicBoolean()
        val active = mutableStateOf(false)
        val geometry = question(1, "90°").copy(topic = "Geometri")
        val other = question(2, "4")
        val extra = question(3, "7").copy(topic = "Bölme")
        val science = question(4, "2").copy(subject = Subject.FEN.name, topic = "Madde")
        val miss = ReviewEvent("miss", geometry.id, today - 1, ReviewResult.AGAIN.name)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.5f)) {
                NotebookTheme {
                    StudyScreen(
                        entries = listOf(other, geometry, extra, science),
                        reviews = listOf(
                            miss, miss.copy(key = "older", day = today - 2),
                            miss.copy(key = "science", questionId = science.id),
                            miss.copy(key = "science-older", questionId = science.id, day = today - 2),
                        ),
                        today = today,
                        onOpen = {},
                        onPractice = {},
                        onCoachStart = { cards, practice -> planned.set(cards == listOf(geometry, other) && !practice) },
                        onAdd = {},
                        resumeReview = if (active.value) ({ resumed.set(true) }) else null,
                    )
                }
            }
        }

        compose.enableAccessibilityChecks()
        compose.onNodeWithText("Bugünün çalışma planı").assertExists()
        compose.onNodeWithText("Tüm dersler").performClick()
        compose.onNodeWithText("İngilizce").performClick()
        compose.onNodeWithText("Bu ders için bugün hazır kart yok.").assertIsDisplayed()
        compose.onNodeWithText("Tüm derslere bak").performClick()
        compose.onNodeWithText("Tüm dersler").performClick()
        compose.onNodeWithText("Matematik").performClick()
        compose.onNodeWithText("Matematik").assertIsSelected()
        compose.onNodeWithText("5 dk").performClick()
        compose.onNodeWithText("2 kart · yaklaşık 5 dk").assertIsDisplayed()
        compose.onNodeWithText("Önce Matematik / Geometri.", substring = true).assertExists()
        compose.onNodeWithText("Bu oturumdan sonra 1 kart sırada kalacak.").assertExists()
        compose.onNodeWithText("Çalışmaya başla").assertHasClickAction().performClick()
        assertTrue(planned.get())
        compose.runOnIdle { active.value = true }
        compose.onNodeWithText("Çalışmaya başla").assertDoesNotExist()
        compose.onNodeWithText("Oturuma devam et").assertHasClickAction().performClick()
        assertTrue(resumed.get())
    }

    @Test
    fun scorePlotExposesValuesAndSelectsAttemptsAtLargeTextSize() {
        val template = builtInExamTemplates.first()
        val points = List(8) { index ->
            val result = ExamResult("attempt-$index", template, "Deneme ${index + 1}", index.toLong(),
                template.sections.map { ExamAnswers(0, 0) })
            val score = if (index == 7) ExamScore(425.75, ExamScoreKind.REPORTED)
                else ExamScore(459.45, ExamScoreKind.LGS_ESTIMATE)
            ExamChartPoint(result, score.value, score.text)
        }
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.5f)) {
                NotebookTheme { ExamChart("Puan grafiği", points, bars = true) }
            }
        }

        compose.onNodeWithText("Puan grafiği").assertIsDisplayed()
        compose.onNodeWithContentDescription(points.last().description).assertIsDisplayed()
        compose.onNodeWithContentDescription(points[6].description).assertHasClickAction().performClick()
        compose.onNodeWithText(points[6].description).assertIsDisplayed()
    }

    @Test
    fun expandedQuestionPhotoRestoresZoomAndCanCloseAtLargeTextSize() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val photo = File.createTempFile("readable-question-", ".jpg", context.cacheDir)
        try {
            val image = Bitmap.createBitmap(1600, 1200, Bitmap.Config.RGB_565)
            try {
                photo.outputStream().use { assertTrue(image.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
            } finally {
                image.recycle()
            }
            val restoration = StateRestorationTester(compose)
            restoration.setContent {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.5f)) {
                    NotebookTheme { QuestionPhoto(photo) }
                }
            }

            compose.waitUntil(5_000) {
                compose.onAllNodes(hasContentDescription("Soru fotoğrafı")).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithContentDescription("Soru fotoğrafı").assertHasClickAction().performClick()
            compose.waitUntil(5_000) {
                compose.onAllNodes(hasContentDescription("Büyütülmüş soru fotoğrafı")).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithContentDescription("Uzaklaştır").assertIsNotEnabled()
            compose.onNodeWithContentDescription("Yakınlaştır").assertIsDisplayed().performClick()
            compose.onNodeWithContentDescription("Uzaklaştır").assertIsEnabled()
            restoration.emulateSavedInstanceStateRestore()
            compose.waitUntil(5_000) {
                compose.onAllNodes(hasContentDescription("Büyütülmüş soru fotoğrafı")).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithContentDescription("Uzaklaştır").assertIsEnabled()
            compose.onNodeWithText("Sıfırla").assertIsDisplayed().performClick()
            compose.onNodeWithContentDescription("Uzaklaştır").assertIsNotEnabled()
            compose.onNodeWithContentDescription("Kapat").assertIsDisplayed().performClick()
            compose.onNodeWithContentDescription("Büyütülmüş soru fotoğrafı").assertDoesNotExist()
            compose.onNodeWithContentDescription("Soru fotoğrafı").assertIsDisplayed()
            compose.onNodeWithContentDescription("Soru fotoğrafı").performClick()
            compose.waitUntil(5_000) {
                compose.onAllNodes(hasContentDescription("Büyütülmüş soru fotoğrafı")).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithContentDescription("Uzaklaştır").assertIsNotEnabled()
        } finally {
            photo.delete()
        }
    }

    @Test
    fun teacherPreviewKeepsTheReviewedTextAndBackPreservesNoteSelection() {
        val today = LocalDate.of(2026, 12, 15).toEpochDay()
        val first = question(1, "").copy(topic = "Oran", prompt = "Özel soru metni", nextStep = "Seçilen not")
        val second = question(2, "").copy(topic = "Geometri", source = "Özel kaynak", nextStep = "Seçilmeyen not")
        val entries = mutableStateOf(listOf(first, second))
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.5f)) {
                NotebookTheme {
                    StudyScreen(
                        entries = entries.value,
                        reviews = emptyList(),
                        today = today,
                        onOpen = {},
                        onPractice = {},
                        onCoachStart = { _, _ -> },
                        onAdd = {},
                        resumeReview = null,
                    )
                }
            }
        }

        val teacherList = "Öğretmene sorulacaklar (2)"
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(teacherList))
        compose.onNodeWithText(teacherList).performClick()
        compose.onNodeWithText("Önizle").performClick()
        compose.onNodeWithText("Matematik · Oran", substring = true).assertExists()
        compose.onNodeWithText("Matematik · Geometri", substring = true).assertExists()
        compose.onNodeWithText("Seçilen not", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Seçilmeyen not", substring = true).assertDoesNotExist()

        compose.onNodeWithText("Geri").performClick()
        compose.onNodeWithText("Seçilen not").performClick()
        compose.onNodeWithText("Önizle").performClick()
        compose.onNodeWithText("Seçilen not", substring = true).assertExists()
        compose.onNodeWithText("Seçilmeyen not", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Özel soru metni", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Özel kaynak", substring = true).assertDoesNotExist()
        compose.runOnIdle { entries.value = listOf(first.copy(nextStep = "Sonradan değişen not"), second) }
        compose.onNodeWithText("Seçilen not", substring = true).assertExists()
        compose.onNodeWithText("Sonradan değişen not", substring = true).assertDoesNotExist()
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasText("Önizle")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Önizle").assertIsDisplayed().performClick()
        compose.onNodeWithText("Sonradan değişen not", substring = true).assertExists()
        compose.onNodeWithText("Seçilmeyen not", substring = true).assertDoesNotExist()
    }

    private fun question(id: Long, answer: String) = Question(
        id = id,
        subject = Subject.MATEMATIK.name,
        topic = "Toplama",
        prompt = "Bir örnek soru",
        correctAnswer = answer,
        originalAnswer = "",
        source = "",
        reason = "",
        photoName = null,
        dueDay = if (answer.isBlank()) null else LocalDate.of(2026, 12, 14).toEpochDay(),
    )
}
