package com.onipa.app.data.network

import com.onipa.app.data.dto.anthropic.request.MessageRequest
import com.onipa.app.data.dto.anthropic.response.MessageResponseChunk
import kotlinx.coroutines.flow.Flow

interface AnthropicAPI {
    fun streamChatMessage(
        messageRequest: MessageRequest,
        timeoutSeconds: Int,
        config: ProviderRequestConfig
    ): Flow<MessageResponseChunk>

    suspend fun uploadFile(
        filePath: String,
        fileName: String,
        mimeType: String,
        config: ProviderRequestConfig
    ): UploadedProviderFile

    suspend fun isFileAvailable(fileId: String, config: ProviderRequestConfig): Boolean
}
