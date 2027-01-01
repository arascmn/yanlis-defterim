package tr.yanlisdefterim

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.atomic.AtomicReference

class YksCalculatorTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun calculatesAndSavesDilFromStoredSessionsWithLargeText() {
        val tyt = builtInExamTemplates.single { it.id == "tyt" }
        val ydt = builtInExamTemplates.single { it.id == "ydt" }
        val tytResult = ExamResult("tyt", tyt, tyt.name, 0, tyt.sections.map { ExamAnswers(it.questions, 0) })
        val ydtResult = ExamResult("ydt", ydt, ydt.name, 0, listOf(ExamAnswers(80, 0)))
        val saved = AtomicReference<ExamResult>()
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.4f)) {
                NotebookTheme {
                    YksCalculator(tytResult, ydtResult, YksTrack.DIL, 1, false, null, {}, saved::set)
                }
            }
        }
        val scroll = compose.onNode(hasScrollAction())
        scroll.performScrollToNode(hasText("Son TYT’yi kullan", substring = true))
        compose.onNodeWithText("Son TYT’yi kullan", substring = true).performClick()
        scroll.performScrollToNode(hasText("Son YDT’yi kullan", substring = true))
        compose.onNodeWithText("Son YDT’yi kullan", substring = true).performClick()
        scroll.performScrollToNode(hasText("500"))
        compose.onNodeWithText("500").assertIsDisplayed()
        scroll.performScrollToNode(hasText("Deneme olarak kaydet"))
        compose.onNodeWithText("Deneme olarak kaydet").performClick()
        assertEquals("yks-dil", saved.get().template.id)
        assertEquals(ExamScore(500.0, ExamScoreKind.DIL_ESTIMATE), saved.get().displayScore)
    }

    @Test
    fun invalidCountsHideTheSaveActionAndIdentifyTheField() {
        compose.setContent {
            NotebookTheme { YksCalculator(null, null, YksTrack.TYT, 1, false, null, {}, {}) }
        }
        val scroll = compose.onNode(hasScrollAction())
        val turkishCorrect = hasContentDescription("Türkçe doğru")
        scroll.performScrollToNode(turkishCorrect)
        compose.onNode(turkishCorrect).performTextInput("41")
        compose.onNodeWithText("Doğru ve yanlış toplamı 40 soruyu aşamaz.").assertExists()
        compose.onNodeWithText("Deneme olarak kaydet").assertDoesNotExist()
    }
}
