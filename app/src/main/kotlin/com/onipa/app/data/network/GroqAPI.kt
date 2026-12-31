package com.onipa.app.data.network

import com.onipa.app.data.dto.groq.request.GroqChatCompletionRequest
import com.onipa.app.data.dto.groq.response.GroqChatCompletionChunk
import kotlinx.coroutines.flow.Flow

interface GroqAPI {
    fun streamChatCompletion(
        request: GroqChatCompletionRequest,
        timeoutSeconds: Int,
        config: ProviderRequestConfig
    ): Flow<GroqChatCompletionChunk>
}
