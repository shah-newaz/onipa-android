package com.onipa.app.data.database.entity

import kotlinx.serialization.Serializable

@Serializable
enum class AssistantTimelineItemType {
    THINKING,
    TEXT,
    TOOL,
    IMAGE,
    NOTICE,
    LEGACY_ORDER
}

@Serializable
data class AssistantTimelineItem(
    val type: AssistantTimelineItemType,
    val content: String = "",
    val toolSequence: Int? = null,
    val image: GeneratedImage? = null
)

/** An image the model made. The bytes live in a private file; only its name is stored here. */
@Serializable
data class GeneratedImage(
    val id: String,
    val status: GeneratedImageStatus,
    val fileName: String = "",
    val width: Int = 0,
    val height: Int = 0
)

@Serializable
enum class GeneratedImageStatus {
    GENERATING,
    READY,
    FAILED,
    UNREADABLE
}

// Fallback for callers without a resource context; keep in sync with R.string.legacy_assistant_order_unavailable.
internal const val LEGACY_ORDER_NOTICE =
    "Original event order is unavailable. Reasoning, response text, and tool calls are shown without implying chronology."

internal fun rebuildAssistantTimelineForEdit(
    currentTimeline: List<AssistantTimelineItem>,
    updatedContent: String,
    updatedThoughts: String,
    hasToolTrace: Boolean = currentTimeline.any { it.type == AssistantTimelineItemType.TOOL }
): List<AssistantTimelineItem> {
    val toolMarkers = currentTimeline.filter { it.type == AssistantTimelineItemType.TOOL }
    val noticeItems = currentTimeline.filter { it.type == AssistantTimelineItemType.NOTICE }
    val (leadingImages, trailingImages) = currentTimeline.withIndex()
        .filter { it.value.type == AssistantTimelineItemType.IMAGE }
        .partition { image -> image.index < currentTimeline.firstTextIndex() }
        .let { (leading, trailing) -> leading.map { it.value } to trailing.map { it.value } }
    val chronologyUnavailable = hasToolTrace ||
        toolMarkers.isNotEmpty() ||
        currentTimeline.any { it.type == AssistantTimelineItemType.LEGACY_ORDER }
    if (chronologyUnavailable) {
        return listOf(AssistantTimelineItem(AssistantTimelineItemType.LEGACY_ORDER)) + noticeItems + toolMarkers + leadingImages + trailingImages
    }

    return buildList {
        addAll(noticeItems)
        updatedThoughts.takeIf(String::isNotBlank)?.let {
            add(AssistantTimelineItem(AssistantTimelineItemType.THINKING, content = it))
        }
        addAll(leadingImages)
        updatedContent.takeIf(String::isNotBlank)?.let {
            add(AssistantTimelineItem(AssistantTimelineItemType.TEXT, content = it))
        }
        addAll(trailingImages)
    }
}

internal fun List<AssistantTimelineItem>.firstTextIndex(): Int = indexOfFirst { it.type == AssistantTimelineItemType.TEXT }.takeIf { it >= 0 } ?: size

internal fun List<AssistantTimelineItem>.appendChronologicalText(text: String): List<AssistantTimelineItem> {
    if (text.isEmpty()) return this
    val last = lastOrNull()
    return if (last?.type == AssistantTimelineItemType.TEXT && last.toolSequence == null) {
        dropLast(1) + last.copy(content = last.content + text)
    } else {
        this + AssistantTimelineItem(AssistantTimelineItemType.TEXT, content = text)
    }
}

internal fun hasUnavailableAssistantOrder(
    timeline: List<AssistantTimelineItem>,
    content: String,
    thoughts: String,
    hasToolEvents: Boolean
): Boolean = timeline.any { it.type == AssistantTimelineItemType.LEGACY_ORDER } ||
    (timeline.isEmpty() && (hasToolEvents || (content.isNotBlank() && thoughts.isNotBlank())))
