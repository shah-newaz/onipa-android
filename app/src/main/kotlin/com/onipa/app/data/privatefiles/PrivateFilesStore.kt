package com.onipa.app.data.privatefiles

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class PrivateFileEntry(
    val id: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val createdAt: Long,
    val folder: String = "",
    val sourceUrl: String? = null
) {
    val isImage: Boolean
        get() = mimeType.startsWith("image/", ignoreCase = true) ||
            IMAGE_EXTENSIONS.any { fileName.lowercase().endsWith(it) }

    val isVideo: Boolean
        get() = mimeType.startsWith("video/", ignoreCase = true) ||
            VIDEO_EXTENSIONS.any { fileName.lowercase().endsWith(it) }

    val displayPath: String
        get() = if (folder.isBlank()) fileName else "$folder/$fileName"

    companion object {
        const val DOWNLOADED_FOLDER = "downloaded"
        const val OUTPUT_FOLDER = "output"
        private val IMAGE_EXTENSIONS = listOf(".png", ".jpg", ".jpeg", ".webp", ".gif", ".bmp", ".heic")
        private val VIDEO_EXTENSIONS = listOf(".mp4", ".webm", ".mkv", ".mov", ".avi", ".m4v")
    }
}

@Singleton
class PrivateFilesStore @Inject constructor(
    @param:ApplicationContext private val context: Context
) {
    private val keyAlias = "onipa_private_files_aes_key"
    private val keyStoreType = "AndroidKeyStore"
    private val transformation = "AES/GCM/NoPadding"
    private val ivSizeBytes = 12
    private val tagLengthBits = 128

    private val storageDir: File
        get() = File(context.filesDir, "private_downloads").apply { mkdirs() }

    private val indexFile: File
        get() = File(storageDir, "index.enc")

    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()

    private val _files = MutableStateFlow<List<PrivateFileEntry>>(emptyList())
    val files: StateFlow<List<PrivateFileEntry>> = _files.asStateFlow()

    suspend fun refresh() = withContext(Dispatchers.IO) {
        mutex.withLock {
            _files.value = loadIndexLocked()
        }
    }

    suspend fun downloadAndSave(
        url: String,
        userAgent: String?,
        contentDisposition: String?,
        mimeType: String?,
        cookieHeader: String?
    ): Result<PrivateFileEntry> = withContext(Dispatchers.IO) {
        runCatching {
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 20_000
                readTimeout = 60_000
                if (!userAgent.isNullOrBlank()) setRequestProperty("User-Agent", userAgent)
                if (!cookieHeader.isNullOrBlank()) setRequestProperty("Cookie", cookieHeader)
            }
            try {
                connection.connect()
                val code = connection.responseCode
                if (code !in 200..299) {
                    error("Download failed (HTTP $code)")
                }
                val serverMime = connection.contentType?.substringBefore(';')?.trim()?.takeIf { it.isNotBlank() }
                val hintMime = mimeType?.substringBefore(';')?.trim()?.takeIf { it.isNotBlank() && !it.contains('*') }
                val resolvedMime = serverMime?.takeIf { !it.equals("application/octet-stream", ignoreCase = true) }
                    ?: hintMime
                    ?: serverMime
                    ?: "application/octet-stream"
                val disposition = contentDisposition?.takeIf { it.isNotBlank() }
                    ?: connection.getHeaderField("Content-Disposition")
                val rawName = resolveFileName(url, disposition, resolvedMime)
                val bytes = ByteArrayOutputStream().use { out ->
                    connection.inputStream.use { input ->
                        input.copyTo(out)
                    }
                    out.toByteArray()
                }
                saveEncryptedInternal(
                    fileName = rawName,
                    mimeType = resolvedMime,
                    bytes = bytes,
                    folder = PrivateFileEntry.DOWNLOADED_FOLDER
                )
            } finally {
                connection.disconnect()
            }
        }
    }

    suspend fun findBySourceUrl(url: String): PrivateFileEntry? = withContext(Dispatchers.IO) {
        mutex.withLock {
            loadIndexLocked().firstOrNull { it.sourceUrl == url }
        }
    }

    suspend fun saveOutputFromUrl(
        url: String,
        mimeTypeHint: String? = null
    ): Result<PrivateFileEntry> = withContext(Dispatchers.IO) {
        runCatching {
            mutex.withLock {
                loadIndexLocked().firstOrNull { it.sourceUrl == url }
            }?.let { return@runCatching it }

            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 20_000
                readTimeout = 60_000
            }
            try {
                connection.connect()
                val code = connection.responseCode
                if (code !in 200..299) {
                    error("Download failed (HTTP $code)")
                }
                val serverMime = connection.contentType?.substringBefore(';')?.trim()?.takeIf { it.isNotBlank() }
                val hintMime = mimeTypeHint?.substringBefore(';')?.trim()?.takeIf { it.isNotBlank() && !it.contains('*') }
                val resolvedMime = serverMime?.takeIf { !it.equals("application/octet-stream", ignoreCase = true) }
                    ?: hintMime
                    ?: serverMime
                    ?: "application/octet-stream"
                val disposition = connection.getHeaderField("Content-Disposition")
                val rawName = resolveFileName(url, disposition, resolvedMime)
                val bytes = ByteArrayOutputStream().use { out ->
                    connection.inputStream.use { input ->
                        input.copyTo(out)
                    }
                    out.toByteArray()
                }
                saveEncryptedInternal(
                    fileName = rawName,
                    mimeType = resolvedMime,
                    bytes = bytes,
                    folder = PrivateFileEntry.OUTPUT_FOLDER,
                    sourceUrl = url
                )
            } finally {
                connection.disconnect()
            }
        }
    }

    suspend fun saveOutputBytes(
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
        sourceUrl: String? = null
    ): PrivateFileEntry = withContext(Dispatchers.IO) {
        saveEncryptedInternal(
            fileName = fileName,
            mimeType = mimeType,
            bytes = bytes,
            folder = PrivateFileEntry.OUTPUT_FOLDER,
            sourceUrl = sourceUrl
        )
    }

    suspend fun saveEncrypted(
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
        folder: String = "",
        sourceUrl: String? = null
    ): PrivateFileEntry = withContext(Dispatchers.IO) {
        saveEncryptedInternal(fileName, mimeType, bytes, folder, sourceUrl)
    }

    private suspend fun saveEncryptedInternal(
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
        folder: String = "",
        sourceUrl: String? = null
    ): PrivateFileEntry {
        val id = UUID.randomUUID().toString()
        val encrypted = encrypt(bytes)
        File(storageDir, "$id.enc").writeBytes(encrypted)
        val entry = mutex.withLock {
            val existing = loadIndexLocked()
            val uniqueName = makeUniqueFileName(fileName, existing.filter { it.folder == folder }.map { it.fileName })
            val newEntry = PrivateFileEntry(
                id = id,
                fileName = uniqueName,
                mimeType = mimeType,
                sizeBytes = bytes.size.toLong(),
                createdAt = System.currentTimeMillis(),
                folder = folder,
                sourceUrl = sourceUrl
            )
            val updated = listOf(newEntry) + existing
            saveIndexLocked(updated)
            _files.value = updated
            newEntry
        }
        return entry
    }

    private fun resolveFileName(url: String, contentDisposition: String?, mimeType: String): String {
        val fromDisposition = contentDisposition?.let { disp ->
            val utf8Match = Regex("filename\\*=UTF-8''([^;\\r\\n]+)", RegexOption.IGNORE_CASE).find(disp)
            val plainMatch = Regex("filename=\"?([^\";\\r\\n]+)\"?", RegexOption.IGNORE_CASE).find(disp)
            when {
                utf8Match != null -> runCatching {
                    URLDecoder.decode(utf8Match.groupValues[1].trim(), "UTF-8")
                }.getOrNull()
                plainMatch != null -> plainMatch.groupValues[1].trim()
                else -> null
            }
        }?.takeIf { it.isNotBlank() }

        val fromUrl = runCatching {
            val path = URL(url).path
            val last = path.substringAfterLast('/')
            if (last.isNotBlank() && last != "/" && !last.equals("download", ignoreCase = true)) {
                URLDecoder.decode(last, "UTF-8")
            } else {
                null
            }
        }.getOrNull()?.takeIf { it.isNotBlank() }

        val baseCandidate = fromDisposition
            ?: fromUrl
            ?: URLUtil.guessFileName(url, contentDisposition, mimeType)
            .ifBlank { "download-${System.currentTimeMillis()}" }

        val cleaned = baseCandidate.replace(Regex("[/\\\\:*?\"<>|]"), "_").trim()
        val extFromMime = MimeTypeMap.getSingleton()
            .getExtensionFromMimeType(mimeType.lowercase())
            ?.takeIf { it.isNotBlank() }

        return when {
            extFromMime != null && cleaned.endsWith(".bin", ignoreCase = true) -> {
                cleaned.dropLast(4) + ".$extFromMime"
            }
            extFromMime != null && !cleaned.contains('.') -> "$cleaned.$extFromMime"
            else -> cleaned
        }
    }

    private fun makeUniqueFileName(desired: String, existingNames: List<String>): String {
        val lowerExisting = existingNames.map { it.lowercase() }.toSet()
        if (desired.lowercase() !in lowerExisting) return desired
        val dot = desired.lastIndexOf('.')
        val (stem, ext) = if (dot > 0) {
            desired.substring(0, dot) to desired.substring(dot)
        } else {
            desired to ""
        }
        var counter = 1
        while (true) {
            val candidate = "$stem($counter)$ext"
            if (candidate.lowercase() !in lowerExisting) return candidate
            counter++
        }
    }

    suspend fun decryptToBytes(id: String): ByteArray? = withContext(Dispatchers.IO) {
        val target = File(storageDir, "$id.enc")
        if (!target.isFile) return@withContext null
        runCatching { decrypt(target.readBytes()) }.getOrNull()
    }

    suspend fun decryptToTempFile(entry: PrivateFileEntry): File? = withContext(Dispatchers.IO) {
        val bytes = decryptToBytes(entry.id) ?: return@withContext null
        val tempDir = File(context.cacheDir, "onipa_private_attach").apply { mkdirs() }
        val safeName = entry.fileName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val outFile = File(tempDir, "${entry.id}_$safeName")
        outFile.writeBytes(bytes)
        outFile
    }

    suspend fun deletePermanently(id: String) = withContext(Dispatchers.IO) {
        val target = File(storageDir, "$id.enc")
        if (target.exists()) target.delete()
        mutex.withLock {
            val updated = loadIndexLocked().filterNot { it.id == id }
            saveIndexLocked(updated)
            _files.value = updated
        }
    }

    suspend fun deleteAll() = withContext(Dispatchers.IO) {
        mutex.withLock {
            storageDir.listFiles()?.forEach { file ->
                if (file.isFile) file.delete()
            }
            _files.value = emptyList()
        }
    }

    private fun loadIndexLocked(): List<PrivateFileEntry> {
        if (!indexFile.isFile) return emptyList()
        return runCatching {
            val plaintext = decrypt(indexFile.readBytes())
            json.decodeFromString<List<PrivateFileEntry>>(plaintext.decodeToString())
                .filter { File(storageDir, "${it.id}.enc").isFile }
                .map { entry ->
                    if (entry.folder.isBlank()) entry.copy(folder = PrivateFileEntry.DOWNLOADED_FOLDER) else entry
                }
        }.getOrDefault(emptyList())
    }

    private fun saveIndexLocked(entries: List<PrivateFileEntry>) {
        val raw = json.encodeToString(entries).encodeToByteArray()
        indexFile.writeBytes(encrypt(raw))
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(keyStoreType).apply { load(null) }
        (keyStore.getKey(keyAlias, null) as? SecretKey)?.let { return it }
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, keyStoreType)
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun encrypt(plaintext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(transformation)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext)
        return ByteArray(iv.size + ciphertext.size).apply {
            System.arraycopy(iv, 0, this, 0, iv.size)
            System.arraycopy(ciphertext, 0, this, iv.size, ciphertext.size)
        }
    }

    private fun decrypt(payload: ByteArray): ByteArray {
        require(payload.size > ivSizeBytes) { "Corrupt encrypted file" }
        val iv = payload.copyOfRange(0, ivSizeBytes)
        val ciphertext = payload.copyOfRange(ivSizeBytes, payload.size)
        val cipher = Cipher.getInstance(transformation)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(tagLengthBits, iv))
        return cipher.doFinal(ciphertext)
    }
}

fun formatFileSize(bytes: Long): String = when {
    bytes >= 1024L * 1024L * 1024L -> "%.1f GB".format(bytes / (1024.0 * 1024.0 * 1024.0))
    bytes >= 1024L * 1024L -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> "%.1f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}
