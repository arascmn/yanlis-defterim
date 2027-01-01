package tr.yanlisdefterim

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class WorksheetFlowTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val context: Context by lazy { ApplicationProvider.getApplicationContext() }

    @Test
    fun keepsSelectionsAcrossSubjectAndSearchChanges() {
        val selected = mutableStateOf<LongArray?>(null)
        var opened: List<Long> = emptyList()
        val entries = listOf(question(1), question(2, Subject.FEN), question(3))
        compose.setContent {
            NotebookTheme {
                NotebookScreen(
                    entries, QuestionPhotos(context), today = 0,
                    pdfSelection = selected.value,
                    onPdfSelection = { selected.value = it },
                    onPdfPreview = { opened = it },
                    onOpen = { _, _, _ -> error("Selection should not open the editor") },
                )
            }
        }

        compose.onNodeWithText("PDF için seç").performClick()
        compose.onNodeWithText("PDF önizle").assertIsNotEnabled()
        compose.onNodeWithText("Tüm dersler").performClick()
        compose.onNode(hasText("Fen Bilimleri") and hasClickAction()).performClick()
        searchFor("Madde")
        compose.onNodeWithText("Madde 01").assertDoesNotExist()
        selectQuestion("Madde 02")
        compose.onNode(hasText("Fen Bilimleri") and hasClickAction()).performClick()
        compose.onNode(hasText("Matematik") and hasClickAction()).performClick()
        searchFor("Madde 03")
        selectQuestion("Madde 03")

        compose.onNodeWithText("2 / 10 soru seçildi").assertIsDisplayed()
        compose.onNodeWithText("PDF önizle").performClick()
        assertEquals(listOf(2L, 3L), opened)
    }

    @Test
    fun oneSelectionFeedsThePdfAndKeepsUnansweredQuestionsOutOfTheTest() {
        val contextPhotos = QuestionPhotos(context)
        val entries = listOf(question(1), question(2, Subject.FEN).copy(correctAnswer = ""), question(3))
        var worksheetIds = emptyList<Long>()
        var testIds = emptyList<Long>()
        var savedSetIds = emptyList<Long>()
        compose.setContent {
            NotebookTheme {
                NotebookScreen(
                    entries, contextPhotos, today = 0,
                    pdfSelection = longArrayOf(3, 2, 1),
                    onPdfPreview = { worksheetIds = it },
                    onSolveSelection = { testIds = it },
                    onSaveStudySet = { savedSetIds = it },
                    onOpen = { _, _, _ -> },
                )
            }
        }
        compose.onNodeWithText("Kendini Sına için 2 cevaplı soru hazır.").assertIsDisplayed()
        compose.onNodeWithText("Seçtiklerini çöz").performClick()
        compose.onNodeWithText("PDF önizle").performClick()
        compose.onNodeWithText("Liste olarak kaydet").performClick()
        compose.runOnIdle {
            assertEquals(listOf(3L, 1L), testIds)
            assertEquals(listOf(3L, 2L, 1L), worksheetIds)
            assertEquals(worksheetIds, savedSetIds)
        }
    }

    @Test
    fun tenthSelectionDisablesOtherRowsUntilAQuestionIsRemoved() {
        val selected = mutableStateOf(LongArray(9) { it + 1L })
        val entries = (1L..11L).map { question(it) }
        compose.setContent {
            NotebookTheme {
                NotebookScreen(
                    entries, QuestionPhotos(context), today = 0,
                    pdfSelection = selected.value,
                    onPdfSelection = { selected.value = requireNotNull(it) },
                    onOpen = { _, _, _ -> },
                )
            }
        }
        searchFor("Madde 10")
        selectQuestion("Madde 10")
        compose.onNodeWithText("10 / 10 soru seçildi").assertIsDisplayed()
        searchFor("Madde 11")
        compose.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState) and
                hasAnyDescendant(hasText("Madde 11")),
            useUnmergedTree = true,
        ).assertIsNotEnabled()
        searchFor("Madde 10")
        selectQuestion("Madde 10")
        searchFor("Madde 11")
        selectQuestion("Madde 11")
        compose.runOnIdle { assertEquals((1L..9L).toList() + 11L, selected.value.toList()) }
    }

    @Test
    fun previewsAnswerKeyOnlyWhenEnabledAndKeepsPreviewAfterCancellingSave() {
        var fileIntent: Intent? = null
        val registry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(
                requestCode: Int,
                contract: ActivityResultContract<I, O>,
                input: I,
                options: ActivityOptionsCompat?,
            ) {
                fileIntent = contract.createIntent(context, input)
                dispatchResult(requestCode, Activity.RESULT_CANCELED, null)
            }
        }
        val owner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = registry
        }
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                NotebookTheme { WorksheetScreen(listOf(question(1)), QuestionPhotos(context)) }
            }
        }

        compose.onNodeWithText("Cevap anahtarı").assertIsOff()
        awaitPreview("Sayfa 1 / 1")
        compose.onNodeWithText("Metin önizlemesi").performClick()
        compose.onNodeWithText("Madde 01").assertIsDisplayed()
        compose.onNodeWithText("1. Çözüm").assertDoesNotExist()
        compose.onNodeWithText("Sayfa görünümüne dön").performClick()
        compose.onNodeWithText("Cevap anahtarı").performClick().assertIsOn()
        awaitPreview("Sayfa 1 / 2")
        compose.onNodeWithText("PDF’yi kaydet").performClick()
        compose.runOnIdle {
            assertEquals(Intent.ACTION_CREATE_DOCUMENT, fileIntent?.action)
            assertEquals("application/pdf", fileIntent?.type)
        }
        compose.onNodeWithText("Sayfa 1 / 2").assertIsDisplayed()
        compose.onNodeWithText("Cevap anahtarı").assertIsOn()
        compose.onNodeWithText("PDF’yi kaydet").assertIsEnabled()
        compose.onNodeWithText("PDF kaydedildi.").assertDoesNotExist()
    }

    private fun searchFor(query: String) {
        compose.onNode(hasSetTextAction()).performTextReplacement(query)
    }

    private fun selectQuestion(text: String) {
        compose.onNode(hasText(text) and !hasSetTextAction()).performTouchInput { click() }
    }

    private fun awaitPreview(text: String) {
        compose.waitUntil(10_000) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun question(id: Long, subject: Subject = Subject.MATEMATIK) = Question(
        id = id,
        subject = subject.name,
        topic = "",
        prompt = "Madde ${id.toString().padStart(2, '0')}",
        correctAnswer = "Çözüm",
        originalAnswer = "",
        source = "",
        reason = "",
        photoName = null,
        dueDay = null,
    )
}
