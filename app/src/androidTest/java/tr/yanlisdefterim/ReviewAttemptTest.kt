package tr.yanlisdefterim

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ReviewAttemptTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun optionalAttemptIsRestoredOnlyOnItsOwnCardAndNextBatchSkipsLastRating() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, NotebookDatabase::class.java).build()
        try {
            val notebook = Notebook(database, QuestionPhotos(context))
            val cards = (1L..3L).map { id ->
                Question(
                    id = id, subject = Subject.MATEMATIK.name, topic = "Toplama",
                    prompt = "$id + 2", correctAnswer = (id + 2).toString(),
                    originalAnswer = "", source = "", reason = "", photoName = null, dueDay = 1L,
                )
            }
            val run = mutableStateOf(ReviewRun(listOf(1L, 2L)))
            val entries = mutableStateOf(cards)
            var started = emptyList<Long>()
            val restore = StateRestorationTester(compose)
            restore.setContent {
                NotebookTheme {
                    ReviewScreen(
                        entries = entries.value, notebook = notebook, today = 1L, run = run.value,
                        busy = false, error = null, canUndo = false,
                        onStart = { queue, count -> started = queue.take(count).map(Question::id) },
                        onRate = { card, result, _ -> run.value = run.value.advance(card.id, result) },
                        onUndo = {}, onExit = {}, onReset = {}, onRetry = {}, onEnd = {}, onAdd = {}, onEdit = {},
                    )
                }
            }
            compose.onNode(hasSetTextAction()).performScrollTo().performTextInput("Üç")
            restore.emulateSavedInstanceStateRestore()
            compose.onNodeWithText("Üç").assertExists()
            compose.onNodeWithText("3").assertDoesNotExist()
            compose.onNodeWithText("Kartı çevir").performClick()
            compose.onNodeWithText("3").assertExists()
            compose.onNodeWithText("Senin cevabın: Üç").assertExists()
            compose.onNodeWithText("Çözdüm").performClick()
            compose.onNodeWithText("Üç", substring = true).assertDoesNotExist()
            compose.onNodeWithText("4").assertDoesNotExist()
            compose.runOnIdle { entries.value = cards.drop(1) }
            compose.onNodeWithText("Kartı çevir").performClick()
            compose.onNodeWithText("Senin cevabın", substring = true).assertDoesNotExist()
            compose.onNodeWithText("Çözdüm").performClick()
            compose.onNodeWithText("Sıradaki 1 kartla devam et").performScrollTo().performClick()
            compose.runOnIdle { assertEquals(listOf(3L), started) }
        } finally {
            database.close()
        }
    }
}
