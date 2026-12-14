package tr.yanlisdefterim

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.tryPerformAccessibilityChecks
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.filters.SdkSuppress
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicBoolean

@SdkSuppress(minSdkVersion = 34)
class UsabilityTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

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
    fun reviewKeepsTheAnswerOutOfTheAccessibilityTreeUntilTheCardIsTurned() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val database = Room.inMemoryDatabaseBuilder(context, NotebookDatabase::class.java).build()
        try {
            val notebook = Notebook(database, QuestionPhotos(context))
            val entry = question(2, "Yalnızca arka yüzde")
            compose.setContent {
                NotebookTheme {
                    ReviewScreen(
                        entries = listOf(entry),
                        notebook = notebook,
                        today = entry.dueDay!!,
                        run = ReviewRun(listOf(entry.id)),
                        busy = false,
                        error = null,
                        canUndo = false,
                        onStart = { _, _ -> },
                        onRate = { _, _, _ -> },
                        onUndo = {},
                        onExit = {},
                        onReset = {},
                        onRetry = {},
                        onEnd = {},
                        onAdd = {},
                        onEdit = {},
                        cardDesign = Reward.GRID_PAPER,
                    )
                }
            }

            compose.enableAccessibilityChecks()
            compose.onNodeWithText("Yalnızca arka yüzde").assertDoesNotExist()
            compose.onNodeWithText("Kartı çevir").assertHasClickAction().performClick()
            compose.onNodeWithText("Yalnızca arka yüzde").assertExists()
            compose.onNodeWithText("Bir örnek soru").assertExists()
            compose.onNodeWithText("Cevabı gizle").assertHasClickAction().performClick()
            compose.onNodeWithText("Yalnızca arka yüzde").assertDoesNotExist()
        } finally {
            database.close()
        }
    }

    @Test
    fun overviewStartsPracticeForTheRecommendedTopic() {
        val today = LocalDate.of(2026, 12, 14).toEpochDay()
        val planned = AtomicBoolean()
        val geometry = question(1, "90°").copy(topic = "Geometri")
        val other = question(2, "4")
        val miss = ReviewEvent("miss", geometry.id, today - 1, ReviewResult.AGAIN.name)
        compose.setContent {
            NotebookTheme {
                StudyScreen(
                    entries = listOf(other, geometry),
                    reviews = listOf(miss),
                    today = today,
                    onOpen = {},
                    onPractice = { planned.set(it == listOf(geometry)) },
                    resumeReview = null,
                )
            }
        }

        compose.enableAccessibilityChecks()
        compose.onNodeWithText("Bugünün çalışma planı").assertExists()
        compose.onNodeWithText("Geometri konusunu çalış").assertHasClickAction().performClick()
        assertTrue(planned.get())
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
