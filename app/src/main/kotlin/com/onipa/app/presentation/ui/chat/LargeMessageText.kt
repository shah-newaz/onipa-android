package com.onipa.app.presentation.ui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.onipa.app.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private const val MAX_INLINE_MARKDOWN_CHUNKS = 16
private const val PREVIEW_MAX_NEWLINES = 12

internal fun shouldFoldMessage(
    foldResponses: Boolean,
    foldOldOnly: Boolean,
    isLatestMessage: Boolean
): Boolean = when {
    foldOldOnly -> !isLatestMessage
    foldResponses -> true
    else -> false
}

internal fun buildMarkdownPreview(
    text: String,
    isStreaming: Boolean,
    maxChars: Int = MESSAGE_PREVIEW_CHARS,
    maxNewlines: Int = PREVIEW_MAX_NEWLINES
): String {
    if (text.isEmpty()) return ""
    val slice = if (isStreaming) {
        val start = (text.length - maxChars).coerceAtLeast(0)
        val tail = text.substring(start)
        tailLinesCapped(tail, maxNewlines)
    } else {
        headLinesCapped(text, maxChars, maxNewlines)
    }
    return closeUnclosedCodeFence(slice)
}

private fun headLinesCapped(text: String, maxChars: Int, maxNewlines: Int): String {
    val limit = maxChars.coerceAtMost(text.length)
    var newlines = 0
    for (i in 0 until limit) {
        if (text[i] == '\n') {
            newlines++
            if (newlines >= maxNewlines) {
                return text.substring(0, i)
            }
        }
    }
    return text.substring(0, limit)
}

private fun tailLinesCapped(text: String, maxNewlines: Int): String {
    var newlines = 0
    for (i in text.lastIndex downTo 0) {
        if (text[i] == '\n') {
            newlines++
            if (newlines >= maxNewlines) {
                return text.substring(i + 1)
            }
        }
    }
    return text
}

private fun closeUnclosedCodeFence(text: String): String {
    var openFence: String? = null
    text.lineSequence().forEach { line ->
        val trimmed = line.trimStart()
        val fence = parseFenceMarker(trimmed)
        if (fence != null) {
            val activeFence = openFence
            openFence = when {
                activeFence == null -> fence.marker
                trimmed.startsWith(activeFence) && trimmed.dropWhile { it == activeFence[0] }.isBlank() -> null
                else -> activeFence
            }
        }
    }
    val closing = openFence ?: return text
    return if (text.endsWith('\n')) "$text$closing" else "$text\n$closing"
}

private data class FenceHeader(val marker: String, val fullLine: String)

private fun parseFenceMarker(trimmedLine: String): FenceHeader? {
    if (trimmedLine.length < 3) return null
    val ch = trimmedLine[0]
    if (ch != '`' && ch != '~') return null
    var count = 0
    while (count < trimmedLine.length && trimmedLine[count] == ch) {
        count++
    }
    if (count < 3) return null
    return FenceHeader(marker = ch.toString().repeat(count), fullLine = trimmedLine)
}

/**
 * Splits a long markdown body into chunks where each chunk fits [fitsDirectTextField],
 * preserving fenced code blocks by closing and reopening them across chunk boundaries.
 */
internal fun splitMarkdownIntoRenderChunks(
    text: String,
    maxChars: Int = DIRECT_FIELD_MAX_CHARS - 64,
    maxNewlines: Int = DIRECT_FIELD_MAX_NEWLINES - 4
): List<String> {
    if (text.isEmpty()) return emptyList()
    if (fitsDirectTextField(text)) return listOf(text)

    val chunks = mutableListOf<String>()
    val current = StringBuilder()
    var currentNewlines = 0
    var openFence: FenceHeader? = null

    fun flushCurrent(reopenFence: Boolean) {
        if (current.isEmpty()) return
        val fenceToClose = openFence
        if (fenceToClose != null) {
            if (current.last() != '\n') current.append('\n')
            current.append(fenceToClose.marker)
        }
        chunks.add(current.toString())
        current.clear()
        currentNewlines = 0
        if (reopenFence && fenceToClose != null) {
            current.append(fenceToClose.fullLine)
            current.append('\n')
            currentNewlines = 1
        }
    }

    val lines = text.split('\n')
    for ((lineIndex, line) in lines.withIndex()) {
        val lineWithBreak = if (lineIndex < lines.lastIndex) "$line\n" else line
        val trimmed = line.trimStart()
        val fence = parseFenceMarker(trimmed)
        val currentFence = openFence
        val isClosingFence = currentFence != null &&
            fence != null &&
            fence.marker[0] == currentFence.marker[0] &&
            fence.marker.length >= currentFence.marker.length &&
            trimmed.drop(fence.marker.length).isBlank()

        if (lineWithBreak.length > maxChars) {
            flushCurrent(reopenFence = openFence != null && !isClosingFence)
            var offset = 0
            while (offset < lineWithBreak.length) {
                val end = (offset + maxChars).coerceAtMost(lineWithBreak.length)
                val part = lineWithBreak.substring(offset, end)
                current.append(part)
                currentNewlines = part.count { it == '\n' }
                offset = end
                if (offset < lineWithBreak.length) {
                    flushCurrent(reopenFence = openFence != null && !isClosingFence)
                }
            }
        } else {
            val projectedChars = current.length + lineWithBreak.length
            val projectedNewlines = currentNewlines + if (lineIndex < lines.lastIndex) 1 else 0
            if (current.isNotEmpty() && (projectedChars > maxChars || projectedNewlines > maxNewlines)) {
                flushCurrent(reopenFence = openFence != null)
            }
            current.append(lineWithBreak)
            if (lineIndex < lines.lastIndex) currentNewlines++
        }

        if (isClosingFence) {
            openFence = null
        } else if (openFence == null && fence != null) {
            openFence = fence
        }
    }

    if (current.isNotEmpty()) {
        val trailingFence = openFence
        if (trailingFence != null) {
            if (current.last() != '\n') current.append('\n')
            current.append(trailingFence.marker)
        }
        chunks.add(current.toString())
    }
    return chunks
}

/**
 * Long messages render as markdown in both collapsed preview and expanded view.
 * Each chunk stays bounded so Compose never exceeds its maximum layout constraints.
 */
@Composable
internal fun LargeMessageText(
    text: String,
    isStreaming: Boolean,
    shouldFold: Boolean = true,
    modifier: Modifier = Modifier,
    contentIdentity: Any = text
) {
    var expanded by rememberSaveable(contentIdentity) { mutableStateOf(false) }
    val showExpanded = !shouldFold || expanded
    LaunchedEffect(text, isStreaming) {
        if (isStreaming) delay(200)
        ChatMarkdownCache.parse(text)
    }
    Column(modifier = modifier) {
        if (!showExpanded) {
            val preview = remember(text, isStreaming) {
                buildMarkdownPreview(text, isStreaming = isStreaming)
            }
            ShortChatMarkdown(
                content = preview,
                contentIdentity = "$contentIdentity:preview",
                isStreaming = isStreaming,
                modifier = Modifier.fillMaxWidth()
            )
            TextButton(onClick = { expanded = true }) {
                Text(stringResource(R.string.show_more))
            }
        } else {
            ChunkedMarkdownContent(
                text = text,
                isStreaming = isStreaming,
                contentIdentity = contentIdentity,
                modifier = Modifier.fillMaxWidth()
            )
            if (shouldFold) {
                TextButton(onClick = { expanded = false }) {
                    Text(stringResource(R.string.show_less))
                }
            }
        }
    }
}

@Composable
private fun ChunkedMarkdownContent(
    text: String,
    isStreaming: Boolean,
    contentIdentity: Any,
    modifier: Modifier = Modifier
) {
    val chunks by produceState(initialValue = emptyList<String>(), text) {
        value = withContext(Dispatchers.Default) { splitMarkdownIntoRenderChunks(text) }
    }
    if (chunks.isEmpty()) {
        val preview = remember(text, isStreaming) {
            buildMarkdownPreview(text, isStreaming = isStreaming)
        }
        ShortChatMarkdown(
            content = preview,
            contentIdentity = "$contentIdentity:chunk-init",
            isStreaming = isStreaming,
            modifier = modifier
        )
        return
    }
    if (chunks.size <= MAX_INLINE_MARKDOWN_CHUNKS) {
        Column(
            modifier = modifier,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            chunks.forEachIndexed { index, chunk ->
                ShortChatMarkdown(
                    content = chunk,
                    contentIdentity = "$contentIdentity:chunk:$index",
                    isStreaming = isStreaming && index == chunks.lastIndex,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    } else {
        LazyColumn(
            modifier = modifier.height(360.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            itemsIndexed(items = chunks, key = { index, _ -> index }) { index, chunk ->
                ShortChatMarkdown(
                    content = chunk,
                    contentIdentity = "$contentIdentity:chunk:$index",
                    isStreaming = isStreaming && index == chunks.lastIndex,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/**
 * Select-text sheet. A single Text inside verticalScroll is unbounded and crashes past the constraint limit.
 */
@Composable
internal fun SelectableMessageText(
    text: String,
    modifier: Modifier = Modifier
) {
    if (fitsDirectTextField(text)) {
        SelectionContainer(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 200.dp, max = 480.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(text)
        }
    } else {
        ChunkedPlainText(
            text = text,
            modifier = modifier
                .fillMaxWidth()
                .height(480.dp),
            selectable = true
        )
    }
}

@Composable
private fun ChunkedPlainText(
    text: String,
    modifier: Modifier,
    selectable: Boolean = false
) {
    val ends by produceState(initialValue = IntArray(0), text) {
        value = withContext(Dispatchers.Default) { chunkEndOffsets(text) }
    }
    if (ends.isEmpty()) {
        Text(
            text = text.take(MESSAGE_PREVIEW_CHARS),
            maxLines = 8,
            overflow = TextOverflow.Ellipsis
        )
        return
    }
    LazyColumn(modifier = modifier) {
        items(count = ends.size, key = { it }) { index ->
            val start = if (index == 0) 0 else ends[index - 1]
            val chunk = text.substring(start, ends[index])
            if (selectable) {
                SelectionContainer {
                    Text(chunk)
                }
            } else {
                Text(chunk)
            }
        }
    }
}
