package com.onipa.app.presentation.ui.chat

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.onipa.app.data.privatefiles.PrivateFileEntry
import com.onipa.app.data.privatefiles.PrivateFilesStore
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@EntryPoint
@InstallIn(SingletonComponent::class)
interface PrivateFilesStoreEntryPoint {
    fun privateFilesStore(): PrivateFilesStore
}

internal sealed interface ChatMarkdownSegment {
    data class MarkdownText(val text: String) : ChatMarkdownSegment
    data class Media(val url: String, val alt: String) : ChatMarkdownSegment
}

private val MARKDOWN_MEDIA_REGEX = Regex("""!\[([^\]]*)\]\((https?://[^\s)]+)\)""")
private val GENERATED_MEDIA_LINK_REGEX = Regex("""\[[^\]]*\]\((https?://[^\s)]+/(?:v1/)?images/[^\s)]+)\)""")
private val BARE_GENERATED_MEDIA_URL_REGEX = Regex("""https?://[^\s)>\]"']+/(?:v1/)?images/[^\s)>\]"']+""")

internal fun stripGeneratedMediaUrls(text: String, extractedUrls: Set<String>): String {
    var cleaned = GENERATED_MEDIA_LINK_REGEX.replace(text, "")
    cleaned = BARE_GENERATED_MEDIA_URL_REGEX.replace(cleaned, "")
    for (url in extractedUrls) {
        val escaped = Regex.escape(url)
        cleaned = Regex("""\[[^\]]*\]\($escaped\)""").replace(cleaned, "")
        cleaned = cleaned.replace(url, "")
    }
    return cleaned
        .lines()
        .map { it.trimEnd() }
        .joinToString("\n")
        .replace(Regex("\n{3,}"), "\n\n")
        .trim()
}

internal fun splitMarkdownMediaSegments(content: String): List<ChatMarkdownSegment> {
    val matches = MARKDOWN_MEDIA_REGEX.findAll(content).toList()
    if (matches.isEmpty()) {
        val bareUrls = BARE_GENERATED_MEDIA_URL_REGEX.findAll(content).map { it.value.trim() }.toList()
        if (bareUrls.isEmpty()) {
            return listOf(ChatMarkdownSegment.MarkdownText(content))
        }
        val cleaned = stripGeneratedMediaUrls(content, bareUrls.toSet())
        val segments = mutableListOf<ChatMarkdownSegment>()
        if (cleaned.isNotBlank()) {
            segments.add(ChatMarkdownSegment.MarkdownText(cleaned))
        }
        bareUrls.distinct().forEach { url ->
            segments.add(ChatMarkdownSegment.Media(url = url, alt = ""))
        }
        return segments
    }
    val extractedUrls = matches.map { it.groupValues[2].trim() }.toSet()
    val segments = mutableListOf<ChatMarkdownSegment>()
    var cursor = 0
    for (match in matches) {
        if (match.range.first > cursor) {
            val before = stripGeneratedMediaUrls(content.substring(cursor, match.range.first), extractedUrls)
            if (before.isNotBlank()) {
                segments.add(ChatMarkdownSegment.MarkdownText(before))
            }
        }
        segments.add(
            ChatMarkdownSegment.Media(
                url = match.groupValues[2].trim(),
                alt = match.groupValues[1].trim()
            )
        )
        cursor = match.range.last + 1
    }
    if (cursor < content.length) {
        val after = stripGeneratedMediaUrls(content.substring(cursor), extractedUrls)
        if (after.isNotBlank()) {
            segments.add(ChatMarkdownSegment.MarkdownText(after))
        }
    }
    return segments
}

private sealed interface MediaPreviewState {
    data object Loading : MediaPreviewState
    data class ImageReady(val entry: PrivateFileEntry, val bitmap: Bitmap) : MediaPreviewState
    data class VideoReady(val entry: PrivateFileEntry, val thumbnail: Bitmap?) : MediaPreviewState
    data class FileReady(val entry: PrivateFileEntry) : MediaPreviewState
    data class Failed(val message: String) : MediaPreviewState
}

@Composable
internal fun PrivateMediaPreview(
    url: String,
    alt: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val store = remember(context) {
        EntryPointAccessors.fromApplication(
            context.applicationContext,
            PrivateFilesStoreEntryPoint::class.java
        ).privateFilesStore()
    }
    var state by remember(url) { mutableStateOf<MediaPreviewState>(MediaPreviewState.Loading) }
    var isViewerOpen by remember(url) { mutableStateOf(false) }

    LaunchedEffect(url) {
        state = withContext(Dispatchers.IO) {
            val entry = store.findBySourceUrl(url)
                ?: store.saveOutputFromUrl(url).getOrElse { error ->
                    return@withContext MediaPreviewState.Failed(
                        error.message ?: "Could not load media"
                    )
                }
            if (entry.isVideo) {
                val temp = store.decryptToTempFile(entry)
                val thumb = temp?.let { file ->
                    val retriever = MediaMetadataRetriever()
                    runCatching {
                        retriever.setDataSource(file.absolutePath)
                        retriever.getFrameAtTime(0)
                    }.getOrNull().also {
                        runCatching { retriever.release() }
                    }
                }
                MediaPreviewState.VideoReady(entry, thumb)
            } else if (entry.isImage) {
                val bytes = store.decryptToBytes(entry.id)
                    ?: return@withContext MediaPreviewState.Failed("Stored image unavailable")
                val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    ?: return@withContext MediaPreviewState.Failed("Could not decode image")
                MediaPreviewState.ImageReady(entry, bitmap)
            } else {
                MediaPreviewState.FileReady(entry)
            }
        }
    }

    when (val current = state) {
        is MediaPreviewState.Loading -> {
            Surface(
                modifier = modifier
                    .padding(vertical = 6.dp)
                    .widthIn(max = 360.dp)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text(
                        text = alt.ifBlank { "Saving media to private output folder…" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        is MediaPreviewState.ImageReady -> {
            Column(modifier = modifier.padding(vertical = 6.dp)) {
                Image(
                    bitmap = current.bitmap.asImageBitmap(),
                    contentDescription = alt.ifBlank { current.entry.fileName },
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .widthIn(max = 420.dp)
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .clickable(role = Role.Image) { isViewerOpen = true }
                )
                Text(
                    text = "Saved to private files: ${current.entry.displayPath}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            if (isViewerOpen) {
                FullScreenBitmapViewer(
                    bitmap = current.bitmap,
                    contentDescription = alt.ifBlank { current.entry.fileName },
                    onDismiss = { isViewerOpen = false }
                )
            }
        }

        is MediaPreviewState.VideoReady -> {
            Column(modifier = modifier.padding(vertical = 6.dp)) {
                Box(
                    modifier = Modifier
                        .widthIn(max = 420.dp)
                        .fillMaxWidth()
                        .heightIn(min = 160.dp, max = 320.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.Black),
                    contentAlignment = Alignment.Center
                ) {
                    current.thumbnail?.let { thumb ->
                        Image(
                            bitmap = thumb.asImageBitmap(),
                            contentDescription = alt.ifBlank { current.entry.fileName },
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Icon(
                        imageVector = Icons.Outlined.PlayCircle,
                        contentDescription = "Video",
                        tint = Color.White,
                        modifier = Modifier.size(48.dp)
                    )
                }
                Text(
                    text = "Saved video to private files: ${current.entry.displayPath}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }

        is MediaPreviewState.FileReady -> {
            Surface(
                modifier = modifier
                    .padding(vertical = 6.dp)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Text(
                    text = "Saved to private files: ${current.entry.displayPath}",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        is MediaPreviewState.Failed -> {
            Surface(
                modifier = modifier
                    .padding(vertical = 6.dp)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.BrokenImage,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = alt.ifBlank { current.message },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
