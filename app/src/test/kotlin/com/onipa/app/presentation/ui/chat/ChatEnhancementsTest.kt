package com.onipa.app.presentation.ui.chat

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
}
