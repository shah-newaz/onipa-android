package com.onipa.app.presentation.ui.chat

import com.onipa.app.data.database.entity.MessageV2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatEnhancementsTest {

    @Test
    fun shouldFoldMessage_respectsAllCombinations() {
        // Default: foldResponses = true, foldOldOnly = false -> all folded
        assertEquals(true, shouldFoldMessage(foldResponses = true, foldOldOnly = false, isLatestMessage = true))
        assertEquals(true, shouldFoldMessage(foldResponses = true, foldOldOnly = false, isLatestMessage = false))

        // Fold old only: latest unfolded, previous folded
        assertEquals(false, shouldFoldMessage(foldResponses = false, foldOldOnly = true, isLatestMessage = true))
        assertEquals(true, shouldFoldMessage(foldResponses = false, foldOldOnly = true, isLatestMessage = false))

        // Both checked: old only takes precedence
        assertEquals(false, shouldFoldMessage(foldResponses = true, foldOldOnly = true, isLatestMessage = true))
        assertEquals(true, shouldFoldMessage(foldResponses = true, foldOldOnly = true, isLatestMessage = false))

        // Both unticked: all unfolded
        assertEquals(false, shouldFoldMessage(foldResponses = false, foldOldOnly = false, isLatestMessage = true))
        assertEquals(false, shouldFoldMessage(foldResponses = false, foldOldOnly = false, isLatestMessage = false))
    }

    @Test
    fun buildMarkdownPreview_closesUnclosedCodeFence() {
        val text = "```kotlin\nfun main() {\n    println(\"hi\")\n}\n" + "x\n".repeat(30)
        val preview = buildMarkdownPreview(text, isStreaming = false, maxChars = 60, maxNewlines = 6)
        assertTrue(preview.endsWith("```"))
    }

    @Test
    fun splitMarkdownIntoRenderChunks_preservesCodeFencesAndBoundsEachChunk() {
        val codeBody = (1..80).joinToString("\n") { "val line$it = $it" }
        val markdown = "## Header\n\n```kotlin\n$codeBody\n```\n\nDone."
        val chunks = splitMarkdownIntoRenderChunks(markdown)
        assertTrue(chunks.size > 1)
        chunks.forEach { chunk ->
            assertTrue("Chunk exceeded direct field bounds", fitsDirectTextField(chunk))
            val fenceCount = chunk.lines().count { it.trimStart().startsWith("```") }
            assertEquals("Code fences should be balanced in chunk", 0, fenceCount % 2)
        }
    }

    @Test
    fun filterPromptHistorySuggestions_prioritizesPrefixAndExcludesExactMatch() {
        val entries = listOf(
            "Explain !system-status",
            "!status",
            "!system-status",
            "!sys",
            "!stop-tunnel",
            "!models"
        )
        assertEquals(emptyList<String>(), filterPromptHistorySuggestions("", entries))
        assertEquals(emptyList<String>(), filterPromptHistorySuggestions("   ", entries))
        assertEquals(
            listOf("!system-status", "Explain !system-status"),
            filterPromptHistorySuggestions("!sys", entries)
        )
    }

    @Test
    fun resolveIndexStatesAfterPlatformSwitch_pointsToNonEmptyOverflowReply() {
        val oldReply = MessageV2(chatId = 1, content = "Hello from A", platformType = "A")
        val normalized = normalizeAssistantRow(listOf(oldReply), listOf("B"), chatId = 1)
        assertEquals(2, normalized.size)
        assertEquals("B", normalized[0].platformType)
        assertEquals("", normalized[0].content)
        assertEquals("A", normalized[1].platformType)
        assertEquals("Hello from A", normalized[1].content)

        val resolved = resolveIndexStatesAfterPlatformSwitch(
            currentStates = listOf(0),
            assistantRows = listOf(normalized),
            activePlatformCount = 1
        )
        assertEquals(listOf(1), resolved)
    }

    @Test
    fun resolveIndexStatesAfterPlatformSwitch_keepsSelectedNonEmptySlot() {
        val replyA = MessageV2(chatId = 1, content = "From A", platformType = "A")
        val replyB = MessageV2(chatId = 1, content = "From B", platformType = "B")
        val resolved = resolveIndexStatesAfterPlatformSwitch(
            currentStates = listOf(1),
            assistantRows = listOf(listOf(replyA, replyB)),
            activePlatformCount = 2
        )
        assertEquals(listOf(1), resolved)
    }

    @Test
    fun resolveIndexStatesAfterPlatformSwitch_ignoresPlatformSwitchNotice() {
        val emptyB = MessageV2(chatId = 1, content = "", platformType = "B")
        val notice = MessageV2(chatId = 1, content = "Switched platform to B", platformType = PLATFORM_SWITCH_NOTICE_TYPE)
        val resolved = resolveIndexStatesAfterPlatformSwitch(
            currentStates = listOf(1),
            assistantRows = listOf(listOf(emptyB, notice)),
            activePlatformCount = 1
        )
        assertEquals(listOf(0), resolved)
    }
}
