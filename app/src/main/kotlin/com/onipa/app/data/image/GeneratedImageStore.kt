package com.onipa.app.data.image

import android.content.ContentValues
import android.content.Context
import android.graphics.BitmapFactory
import android.os.Environment
import android.provider.MediaStore
import com.onipa.app.data.agent.ProviderEvent
import com.onipa.app.data.database.entity.GeneratedImage
import com.onipa.app.data.database.entity.GeneratedImageStatus
import java.io.File
import java.io.IOException
import java.util.Base64
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** Keeps the original bytes of generated images in app-private files, so messages only hold a file name. */
class GeneratedImageStore(private val context: Context) {
    fun file(fileName: String): File = File(directory(), File(fileName).name)

    suspend fun toTimelineImage(event: ProviderEvent): GeneratedImage = when (event) {
        is ProviderEvent.ImageGenerating -> GeneratedImage(event.id, GeneratedImageStatus.GENERATING)
        is ProviderEvent.ImageGenerated -> save(event.id, event.base64)
        is ProviderEvent.ImageFailed -> GeneratedImage(event.id, GeneratedImageStatus.FAILED)
        else -> throw IllegalArgumentException("Not an image event.")
    }

    suspend fun save(id: String, base64: String): GeneratedImage = withContext(Dispatchers.IO) {
        val unreadable = GeneratedImage(id, GeneratedImageStatus.UNREADABLE)
        val bytes = decodeBase64(base64) ?: return@withContext unreadable
        // The bytes decide the type: a gateway can name a format it did not use.
        val format = GeneratedImageFormat.of(bytes) ?: return@withContext unreadable
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext unreadable

        val target = file("${UUID.randomUUID()}.${format.extension}")
        val partial = File(target.path + ".tmp")
        try {
            directory().mkdirs()
            partial.writeBytes(bytes)
            if (!partial.renameTo(target)) return@withContext unreadable
            GeneratedImage(id, GeneratedImageStatus.READY, target.name, bounds.outWidth, bounds.outHeight)
        } catch (_: IOException) {
            unreadable
        } finally {
            partial.delete()
        }
    }

    /** Copies the untouched original to the device gallery. */
    suspend fun saveToGallery(fileName: String): Boolean = withContext(Dispatchers.IO + NonCancellable) {
        val source = file(fileName)
        val format = GeneratedImageFormat.entries.firstOrNull { it.extension == source.extension }
        if (format == null || !source.isFile) return@withContext false
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "onipa-${source.name}")
            put(MediaStore.Images.Media.MIME_TYPE, format.mimeType)
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/$GALLERY_FOLDER")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        runCatching {
            val uri = checkNotNull(
                resolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
            )
            try {
                checkNotNull(resolver.openOutputStream(uri)).use { output ->
                    source.inputStream().use { it.copyTo(output) }
                }
                resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            } catch (error: Exception) {
                resolver.delete(uri, null, null)
                throw error
            }
        }.isSuccess
    }

    /**
     * Deletes files no message refers to any more. Chats can share a file after being duplicated,
     * so the database is asked instead of deleting along with one message.
     */
    suspend fun deleteUnused(isUsed: suspend (String) -> Boolean) = withContext(Dispatchers.IO) {
        // A running reply writes its file shortly before the message that names it.
        val newestToCheck = System.currentTimeMillis() - UNSAVED_GRACE_MILLIS
        directory().listFiles().orEmpty()
            .filter { it.lastModified() < newestToCheck && !isUsed(it.name) }
            .forEach(File::delete)
    }

    private fun directory() = File(context.filesDir, DIRECTORY)

    private fun decodeBase64(value: String): ByteArray? = try {
        val start = if (value.startsWith("data:")) value.indexOf(',') + 1 else 0
        Base64.getMimeDecoder().decode(if (start == 0) value else value.substring(start))
    } catch (_: IllegalArgumentException) {
        null
    }

    companion object {
        const val GALLERY_FOLDER = "Onipa"
        private const val DIRECTORY = "generated_images"
        private const val UNSAVED_GRACE_MILLIS = 60_000L
    }
}

internal enum class GeneratedImageFormat(val extension: String, val mimeType: String) {
    PNG("png", "image/png"),
    JPEG("jpg", "image/jpeg"),
    WEBP("webp", "image/webp");

    companion object {
        fun of(bytes: ByteArray): GeneratedImageFormat? {
            fun hasAt(offset: Int, text: String) = bytes.size >= offset + text.length &&
                text.indices.all { bytes[offset + it] == text[it].code.toByte() }
            return when {
                hasAt(1, "PNG\r\n") && bytes[0] == 0x89.toByte() -> PNG
                bytes.size > 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte() -> JPEG
                hasAt(0, "RIFF") && hasAt(8, "WEBP") -> WEBP
                else -> null
            }
        }
    }
}
