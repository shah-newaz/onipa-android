package com.onipa.app.data.image

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.onipa.app.data.agent.AgentRunEvent
import com.onipa.app.data.agent.AgentRunner
import com.onipa.app.data.agent.ProviderEvent
import com.onipa.app.data.agent.provider.OpenAIResponsesAdapter
import com.onipa.app.data.agent.provider.ProviderAttachmentEncoder
import com.onipa.app.data.context.ConversationTurn
import com.onipa.app.data.database.ChatDatabaseV2
import com.onipa.app.data.database.entity.AssistantTimelineItem
import com.onipa.app.data.database.entity.AssistantTimelineItemType
import com.onipa.app.data.database.entity.ChatRoomV2
import com.onipa.app.data.database.entity.GeneratedImage
import com.onipa.app.data.database.entity.GeneratedImageStatus
import com.onipa.app.data.database.entity.MessageV2
import com.onipa.app.data.database.entity.PlatformV2
import com.onipa.app.data.dto.ApiState
import com.onipa.app.data.model.ClientType
import com.onipa.app.data.network.NetworkClient
import com.onipa.app.data.network.OpenAIAPIImpl
import com.onipa.app.util.collectApiStateUpdates
import com.sun.net.httpserver.HttpServer
import io.ktor.client.engine.cio.CIO
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetSocketAddress
import java.util.Base64
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** From the gateway's HTTP answer to the saved message. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class GeneratedImageFlowTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val store = GeneratedImageStore(context)
    private val png = picture(Bitmap.CompressFormat.PNG)
    private val jpeg = picture(Bitmap.CompressFormat.JPEG)
    private val webp = picture(Bitmap.CompressFormat.WEBP_LOSSY)

    /** Robolectric aborts when its graphics library is first used on a background thread. */
    @Before
    fun loadGraphicsLibrary() {
        val file = File.createTempFile("warmup", ".png").apply { deleteOnExit() }
        file.outputStream().use { Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
        checkNotNull(BitmapFactory.decodeFile(file.path))
    }

    @Test
    fun plainJsonAnswer_showsImageAndText() {
        val reply = send("""{"id":"resp_qwen_image_123","object":"response","status":"completed","output":[${image("ig_1", png)},${message("Generated 1 image(s).")}]}""")

        assertEquals("Generated 1 image(s).", reply.content)
        assertEquals(listOf(AssistantTimelineItemType.IMAGE, AssistantTimelineItemType.TEXT), reply.timeline.map { it.type })
        assertStored(png, reply.images.single())
    }

    @Test
    fun prettyPrintedJsonAnswer_isRead() {
        val reply = send("{\n  \"id\": \"r\",\n  \"object\": \"response\",\n  \"output\": [\n${image("ig_1", png)}\n  ]\n}")

        assertStored(png, reply.images.single())
    }

    @Test
    fun imageOnlyAnswer_withEveryFormat_keepsEachOriginal() {
        val reply = send("""{"id":"r","output":[${image("a", png)},${image("b", jpeg, "jpeg")},${image("c", webp, "webp")}]}""")

        assertEquals("", reply.content)
        listOf(png, jpeg, webp).zip(reply.images).forEach { (bytes, image) -> assertStored(bytes, image) }
        assertEquals(listOf("png", "jpg", "webp"), reply.images.map { it.fileName.substringAfterLast('.') })
    }

    @Test
    fun streamedAnswer_showsProgressThenEachImageOnce() {
        val reply = send(
            sse(
                """{"type":"response.created","response":{"id":"r","status":"in_progress"}}""",
                """{"type":"response.output_item.added","output_index":0,"item":{"id":"a","type":"image_generation_call","status":"in_progress"}}""",
                """{"type":"response.image_generation_call.generating","output_index":0,"item_id":"a"}""",
                """{"type":"response.image_generation_call.partial_image","output_index":0,"item_id":"a","partial_image_b64":"AAAA"}""",
                """{"type":"response.output_item.done","output_index":0,"item":${image("a", png)}}""",
                """{"type":"response.output_item.done","output_index":1,"item":${image("b", jpeg)}}""",
                """{"type":"response.output_text.delta","item_id":"m","output_index":2,"content_index":0,"delta":"Done."}""",
                """{"type":"response.completed","response":{"id":"r","output":[${image("a", png)},${image("b", jpeg)},${message("Done.")}]}}"""
            )
        )

        assertEquals("Done.", reply.content)
        assertEquals(GeneratedImageStatus.GENERATING, reply.firstImageState)
        assertEquals(2, reply.images.size)
        assertStored(png, reply.images[0])
        assertStored(jpeg, reply.images[1])
    }

    @Test
    fun imagesThatOnlyTheFinalEventCarries_areShown_evenWithRepeatedIds() {
        val reply = send(sse("""{"type":"response.completed","response":{"id":"r","output":[${image("same", png)},${image("same", jpeg)}]}}"""))

        assertEquals(2, reply.images.size)
        assertStored(jpeg, reply.images[1])
    }

    @Test
    fun corruptOrFailedImages_becomeErrors_andKeepTheText() {
        val reply = send(
            """{"id":"r","output":[
            {"id":"a","type":"image_generation_call","status":"completed","result":"bm90IGFuIGltYWdl","output_format":"png"},
            {"id":"b","type":"image_generation_call","status":"completed","result":"%%%A"},
            {"id":"c","type":"image_generation_call","status":"failed","result":null},
            {"type":"something_new","result":[1],"content":"odd"},
            ${message("Sorry.")}]}"""
        )

        assertEquals(
            listOf(GeneratedImageStatus.UNREADABLE, GeneratedImageStatus.UNREADABLE, GeneratedImageStatus.FAILED),
            reply.images.map { it.status }
        )
        assertEquals("Sorry.", reply.content)
    }

    @Test
    fun aLargeImage_survivesTheStreamUnchanged() {
        val large = png + Random(1).nextBytes(12 * 1024 * 1024)
        val reply = send(sse("""{"type":"response.output_item.done","output_index":0,"item":${image("a", large)}}"""))

        assertStored(large, reply.images.single())
    }

    @Test
    fun savedChat_keepsTheImageWithoutItsData_andUnusedFilesAreRemoved() = runBlocking {
        val reply = send("""{"id":"r","output":[${image("a", png)}]}""")
        val image = reply.images.single()
        val database = Room.inMemoryDatabaseBuilder(context, ChatDatabaseV2::class.java).allowMainThreadQueries().build()
        val dao = database.messageDao()
        val room = ChatRoomV2(id = 1, title = "Cats", enabledPlatform = listOf("p"))
        database.chatRoomDao().addChatRoom(room)
        dao.addMessages(MessageV2(chatId = 1, content = reply.content, platformType = "p", timeline = reply.timeline))

        assertEquals(reply.timeline, dao.loadMessages(1).single().timeline)
        database.query("SELECT timeline FROM messages_v2", null).use {
            it.moveToFirst()
            assertFalse(it.getString(0).contains(Base64.getEncoder().encodeToString(png).take(40)))
        }

        val orphan = store.save("x", Base64.getEncoder().encodeToString(jpeg))
        listOf(image, orphan).forEach { store.file(it.fileName).setLastModified(1_000) }
        store.deleteUnused(dao::isGeneratedImageUsed)
        assertTrue(store.file(image.fileName).exists())
        assertFalse(store.file(orphan.fileName).exists())

        database.chatRoomDao().deleteChatRooms(room)
        store.deleteUnused(dao::isGeneratedImageUsed)
        assertFalse(store.file(image.fileName).exists())
        database.close()
    }

    @Test
    fun download_writesTheOriginalBytes() = runBlocking {
        val image = store.save("x", Base64.getEncoder().encodeToString(webp))
        val output = ByteArrayOutputStream()
        shadowOf(context.contentResolver).registerOutputStreamSupplier(
            android.net.Uri.parse("content://media/external_primary/images/media/1")
        ) { output }

        assertTrue(store.saveToGallery(image.fileName))
        assertArrayEquals(webp, output.toByteArray())
        val values = shadowOf(context.contentResolver).insertStatements.single().contentValues
        assertEquals("image/webp", values.getAsString("mime_type"))
        assertEquals("Pictures/Onipa", values.getAsString("relative_path"))
        assertFalse(store.saveToGallery("missing.png"))
    }

    @Test
    fun decoding_staysWithinWhatAndroidCanDraw() = runBlocking {
        assertEquals(1, GeneratedImageBitmaps.fullSizeSampleSize(4096, 4096))
        assertEquals(2, GeneratedImageBitmaps.fullSizeSampleSize(12_000, 1_000))
        assertEquals(2, GeneratedImageBitmaps.fullSizeSampleSize(8_000, 8_000))
        assertEquals(2, GeneratedImageBitmaps.chatSampleSize(4096, 4096, 1440))
        assertEquals(1, GeneratedImageBitmaps.chatSampleSize(1328, 1328, 1080))
        val file = store.file(store.save("x", Base64.getEncoder().encodeToString(png)).fileName)
        assertNotNull(GeneratedImageBitmaps.loadFullSize(file))
        file.writeBytes(byteArrayOf(1, 2, 3))
        assertEquals(null, GeneratedImageBitmaps.loadFullSize(file))
    }

    @Test
    fun loggingAnImageEvent_neverPrintsItsData() {
        assertFalse(ProviderEvent.ImageGenerated("a", "SECRETDATA").toString().contains("SECRET"))
    }

    private class Reply(val content: String, val timeline: List<AssistantTimelineItem>, val firstImageState: GeneratedImageStatus?) {
        val images = timeline.mapNotNull { it.image }
    }

    private fun send(body: String): Reply {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/responses") { exchange ->
            exchange.requestBody.use { it.readBytes() }
            val bytes = body.toByteArray()
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        val network = NetworkClient(CIO)
        try {
            return runBlocking(Dispatchers.IO) {
                val platform = PlatformV2(
                    uid = "p",
                    name = "Qwen",
                    compatibleType = ClientType.OPENAI,
                    apiUrl = "http://127.0.0.1:${server.address.port}/v1/",
                    model = "qwen-image"
                )
                val turn = ConversationTurn(MessageV2(content = "Draw", platformType = null), null, true)
                val session = OpenAIResponsesAdapter(OpenAIAPIImpl(network), ProviderAttachmentEncoder(context)).openSession(listOf(turn), platform)
                val states = flow {
                    AgentRunner().run(session, emptyList()).collect { runEvent ->
                        when (val event = (runEvent as AgentRunEvent.Provider).event) {
                            is ProviderEvent.TextDelta -> emit(ApiState.Success(event.text))
                            is ProviderEvent.Failed -> throw AssertionError(event.message)
                            ProviderEvent.Completed -> emit(ApiState.Done)
                            else -> emit(ApiState.Image(store.toTimelineImage(event)))
                        }
                    }
                }
                var reply = Reply("", emptyList(), null)
                var firstImageState: GeneratedImageStatus? = null
                states.collectApiStateUpdates(onUpdate = { content, _, timeline ->
                    firstImageState = firstImageState ?: timeline.firstNotNullOfOrNull { it.image }?.status
                    reply = Reply(content, timeline, firstImageState)
                })
                reply
            }
        } finally {
            network().close()
            server.stop(0)
        }
    }

    private fun assertStored(bytes: ByteArray, image: GeneratedImage) {
        assertEquals(GeneratedImageStatus.READY, image.status)
        assertEquals(64 to 48, image.width to image.height)
        val file: File = store.file(image.fileName)
        assertArrayEquals(bytes, file.readBytes())
    }

    private fun sse(vararg events: String) = events.joinToString("") { "data: $it\n\n" } + "data: [DONE]\n\n"

    private fun image(id: String, bytes: ByteArray, format: String = "png") =
        """{"id":"$id","type":"image_generation_call","status":"completed","action":"generate","result":"${Base64.getEncoder().encodeToString(bytes)}","output_format":"$format"}"""

    private fun message(text: String) =
        """{"id":"m","type":"message","status":"completed","role":"assistant","content":[{"type":"output_text","text":"$text","annotations":[]}]}"""

    private fun picture(format: Bitmap.CompressFormat): ByteArray = ByteArrayOutputStream().also {
        Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }.compress(format, 90, it)
    }.toByteArray()
}
