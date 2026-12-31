package com.onipa.app.data.agent.provider

import com.onipa.app.data.agent.AgentProviderSession
import com.onipa.app.data.context.ConversationTurn
import com.onipa.app.data.database.entity.PlatformV2
import com.onipa.app.data.network.OpenAIAPI
import javax.inject.Inject

class MistralAdapter @Inject constructor(
    private val openAIAPI: OpenAIAPI,
    private val attachmentEncoder: ProviderAttachmentEncoder
) {
    suspend fun openSession(
        turns: List<ConversationTurn>,
        platform: PlatformV2
    ): AgentProviderSession = openChatCompletionsSession(
        openAIAPI,
        attachmentEncoder.openAIChatMessages(turns, platform.systemPrompt),
        platform
    )
}
