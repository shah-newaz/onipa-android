package com.onipa.app.data.network

import com.onipa.app.data.dto.openai.request.ChatCompletionRequest
import com.onipa.app.data.dto.openai.request.CompactResponsesRequest
import com.onipa.app.data.dto.openai.request.CompactResponsesResult
import com.onipa.app.data.dto.openai.request.ResponsesRequest
import com.onipa.app.data.dto.openai.response.ChatCompletionChunk
import com.onipa.app.data.dto.openai.response.ResponsesStreamEvent
import kotlinx.coroutines.flow.Flow

interface OpenAIAPI {
    fun streamChatCompletion(
        request: ChatCompletionRequest,
        timeoutSeconds: Int,
        config: ProviderRequestConfig
    ): Flow<ChatCompletionChunk>

    fun streamResponses(
        request: ResponsesRequest,
        timeoutSeconds: Int,
        config: ProviderRequestConfig
    ): Flow<ResponsesStreamEvent>

    suspend fun uploadFile(
        filePath: String,
        fileName: String,
        mimeType: String,
        config: ProviderRequestConfig
    ): UploadedProviderFile

    suspend fun isFileAvailable(fileId: String, config: ProviderRequestConfig): Boolean

    suspend fun compactResponses(
        request: CompactResponsesRequest,
        timeoutSeconds: Int,
        config: ProviderRequestConfig
    ): CompactResponsesResult
}
