package com.onipa.app.data.image

import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** Decodes generated images off the main thread. Only chat-sized copies are cached; a full-size one lives as long as its viewer. */
object GeneratedImageBitmaps {
    // Android refuses to draw a bitmap over 100 MB, and GPUs commonly stop at 8192 px a side.
    private const val MAX_DRAWABLE_BYTES = 96L * 1024 * 1024
    private const val MAX_DRAWABLE_SIDE = 8192
    private const val BYTES_PER_PIXEL = 4L

    private val decodeSlots = Semaphore(2)
    private val chatSized = object : LruCache<String, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 8).coerceAtMost(64L * 1024 * 1024).toInt()
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }

    fun cached(file: File, targetWidth: Int): Bitmap? = chatSized.get(key(file, targetWidth))

    suspend fun loadForChat(file: File, targetWidth: Int): Bitmap? = cached(file, targetWidth) ?: decodeSlots.withPermit {
        withContext(Dispatchers.IO) {
            decode(file) { width, height -> chatSampleSize(width, height, targetWidth) }
        }?.also { chatSized.put(key(file, targetWidth), it) }
    }

    suspend fun loadFullSize(file: File): Bitmap? = withContext(Dispatchers.IO) { decode(file, ::fullSizeSampleSize) }

    fun trim(level: Int) {
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) chatSized.evictAll()
    }

    internal fun chatSampleSize(width: Int, height: Int, targetWidth: Int): Int {
        var sample = 1
        while (width / (sample * 2) >= targetWidth) sample *= 2
        return maxOf(sample, fullSizeSampleSize(width, height))
    }

    internal fun fullSizeSampleSize(width: Int, height: Int): Int {
        var sample = 1
        while (
            maxOf(width, height) / sample > MAX_DRAWABLE_SIDE ||
            (width.toLong() / sample) * (height / sample) * BYTES_PER_PIXEL > MAX_DRAWABLE_BYTES
        ) {
            sample *= 2
        }
        return sample
    }

    private fun decode(file: File, sampleSize: (width: Int, height: Int) -> Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val first = sampleSize(bounds.outWidth, bounds.outHeight)
        // On a device short of memory a smaller picture is better than none.
        for (sample in listOf(first, first * 2, first * 4)) {
            try {
                return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
            } catch (_: OutOfMemoryError) {
                chatSized.evictAll()
            }
        }
        return null
    }

    private fun key(file: File, targetWidth: Int) = "${file.name}:$targetWidth"
}
