package tr.yanlisdefterim

import android.content.ClipData
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 29)
class SharedImageTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<NotebookApplication>()
    private val photos get() = app.notebook.photos
    private val sources = mutableSetOf<Uri>()
    private val savedPrompt = "Paylaşılan soru ${UUID.randomUUID()}"
    private var startedWithNoDraft = false

    @Before
    fun requireEmptyDraftSlot() {
        assertNull("Use a test installation with no existing photo draft", photos.recoverDraft())
        startedWithNoDraft = true
    }

    @After
    fun removeFixtures() {
        if (startedWithNoDraft) {
            photos.recoverDraft()?.stagedPhoto?.let(photos::discard)
            photos.clearDraft()
        }
        sources.forEach { app.contentResolver.delete(it, null, null) }
        runBlocking {
            val notebook = app.notebook
            notebook.questions.first().filter { it.prompt == savedPrompt }.forEach { notebook.delete(it) }
        }
    }

    @Test
    fun coldShareOpensAnEditablePhotoDraftThatSurvivesSourceDeletion() {
        val source = imageSource()
        withMainActivity(shareIntent(source)) { activity ->
            assertPhotoEditor()
            compose.onNodeWithText("Ders seç").assertIsDisplayed()
            deleteSource(source)

            recreate(activity)

            assertPhotoEditor()
            assertNoConflict()
            compose.onNodeWithText("Paylaşılan görsel açılamadı.").assertDoesNotExist()
        }
    }

    @Test
    fun warmShareReusesMainActivityAndResendingConflictsWithoutReplacingTheDraft() {
        val source = imageSource()
        withMainActivity { activity ->
            deliverWarmShare(activity, source)
            assertPhotoEditor()
            assertSame(activity, resumedActivity())
            val prompt = "Yinelenen paylaşım taslağı"
            enterPrompt(prompt)
            val draftPhoto = requireNotNull(photos.recoverDraft()?.stagedPhoto)

            deliverWarmShare(activity, source)

            awaitText("Taslağa dön")
            assertSame(activity, resumedActivity())
            compose.onNodeWithText("Taslağa dön").performClick()
            assertPhotoEditor()
            assertNoConflict()
            assertPrompt(prompt)
            assertEquals(draftPhoto, photos.recoverDraft()?.stagedPhoto)
            recreate(activity)
            assertPhotoEditor()
            assertNoConflict()
            assertPrompt(prompt)
            assertEquals(draftPhoto, photos.recoverDraft()?.stagedPhoto)
        }
    }

    @Test
    fun cancelLeavesAnOpenTextDraftIntact() {
        val source = imageSource()
        withMainActivity { activity ->
            compose.onNode(hasText("Defterim") and hasClickAction()).performClick()
            compose.onNodeWithContentDescription("Soru ekle").performClick()
            val prompt = "Açık soru taslağı"
            enterPrompt(prompt)

            deliverWarmShare(activity, source)

            awaitText("Taslağa dön")
            assertSame(activity, resumedActivity())
            compose.onNodeWithText("İptal").performClick()
            assertNoConflict()
            assertPrompt(prompt)
            compose.onNodeWithText("Fotoğraf çek").assertExists()
            compose.onNodeWithContentDescription("Soru fotoğrafı").assertDoesNotExist()
            compose.waitUntil(5_000) { photos.recoverDraft()?.prompt == prompt }
        }
        withMainActivity {
            compose.onNodeWithText("Taslağa dön").performClick()
            assertPrompt("Açık soru taslağı")
        }
    }

    @Test
    fun returnToDraftRecoversTheOriginalPhotoAndTextAfterColdShare() {
        val original = imageSource()
        val incoming = imageSource(Color.BLUE)
        val prompt = "Kurtarılabilir soru taslağı"
        val originalPhoto = withMainActivity(shareIntent(original)) {
            assertPhotoEditor()
            enterPrompt(prompt)
            compose.waitUntil(5_000) { photos.recoverDraft()?.prompt == prompt }
            requireNotNull(photos.recoverDraft()?.stagedPhoto)
        }

        withMainActivity(shareIntent(incoming)) {
            awaitText("İptal")
            compose.onNode(hasText("Taslağa dön") and hasAnyAncestor(isDialog())).performClick()
            assertPhotoEditor()
            assertNoConflict()
            assertPrompt(prompt)
            assertEquals(originalPhoto, photos.recoverDraft()?.stagedPhoto)
        }
    }

    @Test
    fun corruptImageShowsFeedbackWithoutOpeningOrPersistingADraft() {
        val source = imageSource(color = null)
        withMainActivity(shareIntent(source)) {
            awaitText("Paylaşılan görsel açılamadı.")
            compose.onNodeWithText("Tamam").performClick()
            compose.onNodeWithText("Kaydet").assertDoesNotExist()
            assertNull(photos.recoverDraft())
            compose.onNode(hasText("Defterim") and hasClickAction()).assertIsDisplayed()
        }
    }

    @Test
    fun savedPhotoReopensFromNotebookAfterSourceDeletion() {
        val source = imageSource()
        withMainActivity(shareIntent(source)) { activity ->
            assertPhotoEditor()
            compose.onNodeWithText("Ders seç").performClick()
            compose.onNodeWithText("Matematik").performClick()
            enterPrompt(savedPrompt)
            compose.onNodeWithText("Kaydet").performClick()
            compose.waitUntil(10_000) {
                compose.onAllNodes(hasText("Defterim") and hasClickAction()).fetchSemanticsNodes().isNotEmpty()
            }
            deleteSource(source)

            recreate(activity)
            compose.onNode(hasText("Defterim") and hasClickAction()).assertIsDisplayed()
            assertNoConflict()
            compose.onNodeWithText("Paylaşılan görsel açılamadı.").assertDoesNotExist()
            compose.onNodeWithText("Kaydet").assertDoesNotExist()
        }

        withMainActivity {
            compose.onNode(hasText("Defterim") and hasClickAction()).performClick()
            awaitText(savedPrompt)
            compose.onNodeWithText(savedPrompt).performScrollTo().performTouchInput { click() }
            awaitText("Soruyu düzenle")
            assertVisiblePhoto()
            compose.onNodeWithText("Doğru cevap").assertExists()
        }
    }

    private fun shareIntent(source: Uri) = Intent(Intent.ACTION_SEND).apply {
        setPackage(app.packageName)
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, source)
        clipData = ClipData.newUri(app.contentResolver, "Paylaşılan görsel", source)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    private fun <T> withMainActivity(
        intent: Intent = Intent(app, MainActivity::class.java),
        block: (MainActivity) -> T,
    ): T {
        // ActivityScenario tracks the launch intent, which MainActivity replaces after consuming a share.
        try {
            app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            var activity: MainActivity? = null
            compose.waitUntil(5_000) {
                activity = resumedActivity()
                activity != null
            }
            return block(requireNotNull(activity))
        } finally {
            finishMainActivities()
        }
    }

    private fun deliverWarmShare(activity: MainActivity, source: Uri) {
        compose.runOnIdle { activity.startActivity(shareIntent(source)) }
    }

    private fun recreate(activity: MainActivity) {
        compose.runOnIdle { activity.recreate() }
        compose.waitUntil(5_000) { resumedActivity()?.let { it !== activity } == true }
    }

    private fun resumedActivity(): MainActivity? {
        var activity: MainActivity? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance<MainActivity>().singleOrNull()
        }
        return activity
    }

    private fun finishMainActivities() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val monitor = ActivityLifecycleMonitorRegistry.getInstance()
        val livingStages = Stage.values().filter { it != Stage.DESTROYED }
        instrumentation.runOnMainSync {
            livingStages.flatMap(monitor::getActivitiesInStage).filterIsInstance<MainActivity>()
                .forEach { it.finish() }
        }
        compose.waitUntil(5_000) {
            var finished = false
            instrumentation.runOnMainSync {
                finished = livingStages.none { stage -> monitor.getActivitiesInStage(stage).any { it is MainActivity } }
            }
            finished
        }
    }

    private fun imageSource(color: Int? = Color.RED): Uri {
        val resolver = app.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "share-test-${UUID.randomUUID()}.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/YanlisDefterimTests")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = requireNotNull(resolver.insert(collection, values))
        sources += uri
        requireNotNull(resolver.openOutputStream(uri)).use { output ->
            if (color == null) {
                output.write("Geçerli bir PNG değil".toByteArray())
            } else {
                val bitmap = Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888)
                try {
                    bitmap.eraseColor(color)
                    assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
                } finally {
                    bitmap.recycle()
                }
            }
        }
        val published = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
        assertEquals(1, resolver.update(uri, published, null, null))
        return uri
    }

    private fun deleteSource(source: Uri) {
        assertEquals(1, app.contentResolver.delete(source, null, null))
        sources -= source
    }

    private fun assertPhotoEditor() {
        awaitText("Soru ekle")
        compose.onNodeWithText("Kaydet").assertIsDisplayed()
        assertVisiblePhoto()
    }

    private fun assertVisiblePhoto() {
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasContentDescription("Soru fotoğrafı")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Soru fotoğrafı").performScrollTo().assertIsDisplayed()
    }

    private fun awaitText(text: String, substring: Boolean = false) {
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun enterPrompt(text: String) {
        compose.onNode(hasSetTextAction() and hasText("Soru metni"))
            .performScrollTo().performTextReplacement(text)
    }

    private fun assertPrompt(text: String) {
        compose.onNode(hasSetTextAction() and hasText(text)).assertExists()
    }

    private fun assertNoConflict() {
        compose.onNodeWithText("Taslağa dön").assertDoesNotExist()
    }
}
