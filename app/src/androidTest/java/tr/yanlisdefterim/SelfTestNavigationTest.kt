package tr.yanlisdefterim

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class SelfTestNavigationTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val context: Context by lazy { ApplicationProvider.getApplicationContext() }
    private val preferences by lazy { context.getSharedPreferences("self-test", Context.MODE_PRIVATE) }
    private val visible = mutableStateOf(true)
    private val questions = listOf(
        question(1, "Kesirler"),
        question(2, "Denklemler"),
        question(3, "Geometri"),
    )
    private var previousRun: String? = null

    @Before
    fun rememberPreviousRun() {
        previousRun = preferences.getString("run", null)
    }

    @After
    fun restorePreviousRun() {
        preferences.edit { putString("run", previousRun) }
    }

    @Test
    fun pickerReportsAnswerAndMarkStatusesAndJumpsToTheChosenQuestion() {
        launchRun(1L to "Benim cevabım", 2L to "", 3L to "")
        val mark = compose.onNodeWithText("Sonra dön")

        mark.assertIsNotSelected()
        clickInQuestion("Sorular")
        compose.onNodeWithText("1. soru · Cevaplı").assertIsDisplayed()
        compose.onNodeWithText("3. soru · Boş").assertIsDisplayed()
        compose.onNodeWithText("2. soru · Boş").performClick()
        assertQuestion(2, "Denklemler")
        mark.assertIsNotSelected()
        clickInQuestion("Sonra dön")
        mark.assertIsSelected()

        clickInQuestion("Sorular")
        compose.onNodeWithText("2. soru · Boş · İşaretli").assertIsDisplayed()
        compose.onNodeWithText("1. soru · Cevaplı").performClick()
        assertQuestion(1, "Kesirler")
        mark.assertIsNotSelected()
        clickInQuestion("Sorular")
        compose.onNodeWithText("2. soru · Boş · İşaretli").performClick()
        mark.assertIsSelected()
        clickInQuestion("Sonra dön")
        mark.assertIsNotSelected()
        clickInQuestion("Sorular")
        compose.onNodeWithText("2. soru · Boş · İşaretli").assertDoesNotExist()
        compose.onNodeWithText("2. soru · Boş").assertIsDisplayed()
    }

    @Test
    fun reopeningRestoresTheCurrentQuestionOrderMarkAndTypedAnswer() {
        launchRun(3L to "", 1L to "", 2L to "")
        assertQuestion(1, "Geometri")
        clickInQuestion("Sonraki soru")
        assertQuestion(2, "Kesirler")
        clickInQuestion("Sonra dön")
        compose.onNode(hasSetTextAction()).performScrollTo().performTextInput("Üç bölü dört")
        clickInQuestion("Sonraki soru")
        assertQuestion(3, "Denklemler")

        compose.runOnIdle { visible.value = false }
        compose.onNodeWithText("Soru 3 / 3").assertDoesNotExist()
        compose.runOnIdle { visible.value = true }

        assertQuestion(3, "Denklemler")
        clickInQuestion("Sorular")
        compose.onNodeWithText("2. soru · Cevaplı · İşaretli").performClick()
        assertQuestion(2, "Kesirler")
        compose.onNodeWithText("Sonra dön").assertIsSelected()
        compose.onNode(hasSetTextAction()).assert(hasText("Üç bölü dört"))
        clickInQuestion("Önceki soru")
        assertQuestion(1, "Geometri")
        compose.onNodeWithText("Sonra dön").assertIsNotSelected()
        assertAnswersHidden()
    }

    @Test
    fun aMarkedAnswerAloneGatesResultsAndReturningOpensTheQuestionPicker() {
        launchRun(1L to "Birinci tahmin", 2L to "İkinci tahmin")
        clickInQuestion("Sonra dön")
        clickInQuestion("Sonraki soru")
        assertAnswersHidden()
        clickInQuestion("Cevapları karşılaştır")
        compose.onNodeWithText("Sonuçlar açılsın mı?").assertIsDisplayed()
        compose.onNodeWithText("1 işaretli soru").assertIsDisplayed()
        assertAnswersHidden()

        compose.onNodeWithText("Sorulara dön").performClick()
        compose.onNodeWithText("Sonuçlar açılsın mı?").assertDoesNotExist()
        compose.onNodeWithText("1. soru · Cevaplı · İşaretli").performClick()
        assertQuestion(1, "Kesirler", total = 2)
        compose.onNode(hasSetTextAction()).assert(hasText("Birinci tahmin"))
        assertAnswersHidden()

        clickInQuestion("Sonraki soru")
        clickInQuestion("Cevapları karşılaştır")
        confirmResults()
    }

    @Test
    fun aBlankUnmarkedQuestionAloneGatesResultsUntilConfirmed() {
        launchRun(1L to "Birinci tahmin", 2L to "", position = 1)
        compose.onNodeWithText("Sonra dön").assertIsNotSelected()
        clickInQuestion("Cevapları karşılaştır")
        compose.onNodeWithText("1 boş soru").assertIsDisplayed()
        confirmResults()
    }

    @Test
    fun theFinishWarningShowsBothCountsWhenQuestionsAreBlankAndMarked() {
        launchRun(1L to "", 2L to "İkinci tahmin", position = 1)
        clickInQuestion("Sonra dön")
        clickInQuestion("Cevapları karşılaştır")
        compose.onNodeWithText("1 boş soru · 1 işaretli soru").assertIsDisplayed()
        assertAnswersHidden()
    }

    @Test
    fun anAnsweredUnmarkedRunOpensResultsDirectly() {
        launchRun(1L to "Birinci tahmin", 2L to "İkinci tahmin", position = 1)
        assertAnswersHidden()
        clickInQuestion("Cevapları karşılaştır")

        compose.onNodeWithText("Sonuçlar açılsın mı?").assertDoesNotExist()
        assertResultsVisible()
    }

    @Test
    fun selectedQuestionsStartInNotebookOrderWithAnswersHidden() {
        preferences.edit { remove("run") }
        showSelfTest(listOf(3L, 1L))

        assertQuestion(1, "Geometri", total = 2)
        clickInQuestion("Sonraki soru")
        assertQuestion(2, "Kesirler", total = 2)
        compose.onNodeWithText("Denklemler").assertDoesNotExist()
        assertAnswersHidden()
    }

    @Test
    fun openingSelectedQuestionsPreservesAnUnfinishedRunUnlessReplaced() {
        launchRun(2L to "Kayıtlı cevabım", selectedIds = listOf(3L, 1L))

        compose.onNodeWithText("Yarım turun var").assertIsDisplayed()
        compose.onNodeWithText("Oturuma devam et").performClick()
        assertQuestion(1, "Denklemler", total = 1)
        compose.onNode(hasSetTextAction()).assert(hasText("Kayıtlı cevabım"))

        compose.runOnIdle { visible.value = false }
        compose.onNodeWithText("Denklemler").assertDoesNotExist()
        compose.runOnIdle { visible.value = true }
        compose.onNodeWithText("Yeni tur başlat").performClick()
        assertQuestion(1, "Geometri", total = 2)
        assertAnswersHidden()
    }

    // Seed the pre-mark JSON format in a fixed order to exercise migration and navigation.
    private fun launchRun(vararg items: Pair<Long, String>, position: Int = 0, selectedIds: List<Long>? = null) {
        val savedItems = JSONArray()
        for ((id, answer) in items) {
            savedItems.put(JSONObject().put("id", id).put("answer", answer).put("correct", JSONObject.NULL))
        }
        val payload = JSONObject().put("items", savedItems).put("position", position).toString()
        preferences.edit { putString("run", payload) }
        showSelfTest(selectedIds)
    }

    private fun showSelfTest(selectedIds: List<Long>?) {
        val photos = QuestionPhotos(context)
        compose.setContent {
            NotebookTheme {
                if (visible.value) SelfTestScreen(questions, photos, onAdd = {}, selectedIds = selectedIds)
            }
        }
    }

    private fun clickInQuestion(label: String) {
        compose.onNodeWithText(label).performScrollTo().performClick()
    }

    private fun assertQuestion(number: Int, topic: String, total: Int = 3) {
        compose.onNodeWithText("Soru $number / $total").assertIsDisplayed()
        compose.onNodeWithText(topic).assertIsDisplayed()
    }

    private fun assertAnswersHidden() {
        compose.onNodeWithText("Cevaplarını karşılaştır").assertDoesNotExist()
        compose.onNodeWithText("Gizli cevap", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Gizli çözüm", substring = true).assertDoesNotExist()
    }

    private fun confirmResults() {
        compose.onNodeWithText("Sonuçlar açılsın mı?").assertIsDisplayed()
        assertAnswersHidden()
        compose.onNodeWithText("Sonuçları aç").performClick()
        assertResultsVisible()
    }

    private fun assertResultsVisible() {
        compose.onNodeWithText("Cevaplarını karşılaştır").assertIsDisplayed()
        compose.onNodeWithText("Doğru cevap: Gizli cevap 1").assertExists()
        compose.onNodeWithText("Çözüm notu: Gizli çözüm 1").assertExists()
    }

    private fun question(id: Long, topic: String) = Question(
        id = id,
        subject = Subject.MATEMATIK.name,
        topic = topic,
        prompt = "$topic sorusu",
        correctAnswer = "Gizli cevap $id",
        explanation = "Gizli çözüm $id",
        originalAnswer = "",
        source = "",
        reason = "",
        photoName = null,
        dueDay = null,
    )
}
