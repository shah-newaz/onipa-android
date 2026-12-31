package com.onipa.app.presentation.ui.chat

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.onipa.app.data.database.entity.AssistantTimelineItem
import com.onipa.app.data.database.entity.AssistantTimelineItemType
import com.onipa.app.data.database.entity.GeneratedImage
import com.onipa.app.data.database.entity.GeneratedImageStatus
import com.onipa.app.data.database.entity.rebuildAssistantTimelineForEdit
import com.onipa.app.data.image.GeneratedImageBitmaps
import com.onipa.app.data.image.GeneratedImageStore
import com.onipa.app.presentation.theme.OnipaTheme
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w411dp-h891dp-xhdpi")
class GeneratedImagesTest {
    @get:Rule
    val compose = createComposeRule()

    private val store = GeneratedImageStore(ApplicationProvider.getApplicationContext())

    /** Robolectric aborts when its graphics library is first used on a background thread. */
    @Before
    fun loadGraphicsLibrary() {
        val file = File.createTempFile("warmup", ".png").apply { deleteOnExit() }
        file.outputStream().use { Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
        checkNotNull(BitmapFactory.decodeFile(file.path))
    }

    @Test
    fun textAndSeveralImages_areAllShown_andTheFirstOpensInFullScreen() {
        val timeline = listOf(ready("a", 1200, 800), ready("b", 800, 1200), text("Generated 2 image(s)."))
        showReply("Generated 2 image(s).", timeline)
        waitForImages(2)
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Generated 2 image(s).").fetchSemanticsNodes().size == 1 }
        compose.onNodeWithContentDescription("Copy Text").assertExists()

        compose.onAllNodesWithContentDescription("Generated image")[0].performClick()
        waitForImages(3)
        compose.onNodeWithContentDescription("Close").assertExists()
        compose.onAllNodesWithContentDescription("Download image").assertCountEquals(3)
        compose.onAllNodesWithContentDescription("Generated image")[2].performTouchInput { doubleClick() }
        compose.onNodeWithContentDescription("Close").performClick()
        compose.waitForIdle()
        compose.onAllNodesWithContentDescription("Generated image").assertCountEquals(2)
    }

    @Test
    fun imageOnlyReply_hidesTextActions() {
        showReply("", listOf(ready("a", 600, 600)))
        waitForImages(1)
        compose.onNodeWithContentDescription("Copy Text").assertDoesNotExist()
    }

    @Test
    fun placeholders_followTheReply() {
        val generating = item(GeneratedImage("a", GeneratedImageStatus.GENERATING))
        var isLoading by mutableStateOf(true)
        compose.mainClock.autoAdvance = false
        compose.setContent { Reply("", listOf(generating), isLoading) }
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithText("Generating image…").assertExists()
        isLoading = false
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText("The image wasn't finished.").assertExists()
    }

    @Test
    fun brokenImages_sayWhatWentWrong() {
        val deleted = ready("gone", 600, 600).also { store.file(it.image!!.fileName).delete() }
        showReply(
            "",
            listOf(
                item(GeneratedImage("a", GeneratedImageStatus.FAILED)),
                deleted
            )
        )
        compose.onNodeWithText("Image generation failed.").assertExists()
        compose.waitUntil(5_000) {
            runCatching { compose.onNodeWithText("This image can't be displayed.").assertExists() }.isSuccess
        }
    }

    @Test
    fun fullScreenUsesEveryPixel_whileTheChatUsesASmallerCopy() = runBlocking {
        val file = store.file(ready("big", 3000, 3000).image!!.fileName)
        assertEquals(3000, GeneratedImageBitmaps.loadFullSize(file)?.width)
        assertEquals(1500, GeneratedImageBitmaps.loadForChat(file, 822)?.width)
    }

    @Test
    fun zoom_reachesRealPixels_andStopsAtTheEdges() {
        val screen = Size(1000f, 2000f)
        assertTrue(maxZoom(screen, Size(8000f, 8000f)) == 16f)
        assertEquals(4f, maxZoom(screen, Size(500f, 500f)))
        assertEquals(Offset(500f, 0f), clampOffset(Offset(9_000f, 300f), 2f, screen, Size(1000f, 1000f)))
        assertEquals(Offset.Zero, clampOffset(Offset(50f, 50f), 1f, screen, Size(1000f, 1000f)))
    }

    @Test
    fun editingTheText_keepsTheImagesInPlace() {
        val before = item(GeneratedImage("a", GeneratedImageStatus.FAILED))
        val after = item(GeneratedImage("b", GeneratedImageStatus.FAILED))
        assertEquals(
            listOf(before, text("new"), after),
            rebuildAssistantTimelineForEdit(listOf(before, text("old"), after), "new", "")
        )
    }

    private fun showReply(text: String, timeline: List<AssistantTimelineItem>) = compose.setContent { Reply(text, timeline, false) }

    @androidx.compose.runtime.Composable
    private fun Reply(text: String, timeline: List<AssistantTimelineItem>, isLoading: Boolean) = OnipaTheme {
        Surface {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OpponentChatBubble(canRetry = true, isLoading = isLoading, text = text, timeline = timeline)
            }
        }
    }

    private fun waitForImages(count: Int) = compose.waitUntil(10_000) {
        compose.onAllNodes(hasContentDescription("Generated image")).fetchSemanticsNodes().size == count
    }

    private fun text(value: String) = AssistantTimelineItem(AssistantTimelineItemType.TEXT, value)

    private fun item(image: GeneratedImage) = AssistantTimelineItem(AssistantTimelineItemType.IMAGE, image = image)

    private fun ready(id: String, width: Int, height: Int): AssistantTimelineItem {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val paint = Paint().apply {
            shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(), 0xFFFF7043.toInt(), 0xFF1E88E5.toInt(), Shader.TileMode.CLAMP)
        }
        Canvas(bitmap).apply {
            drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
            drawCircle(width * 0.5f, height * 0.45f, minOf(width, height) * 0.2f, Paint().apply { color = 0xFFFFF59D.toInt() })
        }
        val bytes = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        return item(runBlocking { store.save(id, Base64.getEncoder().encodeToString(bytes)) })
    }
}
