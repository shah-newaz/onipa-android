package com.onipa.app.di

import android.content.Context
import com.onipa.app.data.agent.tool.AgentToolResolver
import com.onipa.app.data.context.ContextBuilder
import com.onipa.app.data.context.HttpRemoteContextWindowLookup
import com.onipa.app.data.context.ModelCapacityCache
import com.onipa.app.data.context.RoomCompactionStore
import com.onipa.app.data.database.dao.AgentPersistenceDao
import com.onipa.app.data.database.dao.AgentRunDao
import com.onipa.app.data.database.dao.ChatPlatformModelV2Dao
import com.onipa.app.data.database.dao.ChatRoomDao
import com.onipa.app.data.database.dao.ChatRoomV2Dao
import com.onipa.app.data.database.dao.CompactionDao
import com.onipa.app.data.database.dao.MessageDao
import com.onipa.app.data.database.dao.MessageV2Dao
import com.onipa.app.data.localmodel.LocalModelReplacementCoordinator
import com.onipa.app.data.localruntime.LocalRuntime
import com.onipa.app.data.network.AnthropicAPI
import com.onipa.app.data.network.GoogleAPI
import com.onipa.app.data.network.GroqAPI
import com.onipa.app.data.network.NetworkClient
import com.onipa.app.data.network.OpenAIAPI
import com.onipa.app.data.repository.ChatRepository
import com.onipa.app.data.repository.ChatRepositoryImpl
import com.onipa.app.data.repository.LocalModelRepository
import com.onipa.app.data.repository.ModelCatalogRepository
import com.onipa.app.data.repository.SettingRepository
import com.onipa.app.data.repository.ToolEventRecorder
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object ChatRepositoryModule {

    @Provides
    @Singleton
    fun provideChatRepository(
        @ApplicationContext context: Context,
        chatRoomDao: ChatRoomDao,
        messageDao: MessageDao,
        chatRoomV2Dao: ChatRoomV2Dao,
        messageV2Dao: MessageV2Dao,
        chatPlatformModelV2Dao: ChatPlatformModelV2Dao,
        agentPersistenceDao: AgentPersistenceDao,
        agentRunDao: AgentRunDao,
        settingRepository: SettingRepository,
        openAIAPI: OpenAIAPI,
        groqAPI: GroqAPI,
        anthropicAPI: AnthropicAPI,
        googleAPI: GoogleAPI,
        attachmentUploadCoordinator: com.onipa.app.data.repository.AttachmentUploadCoordinator,
        contextBuilder: ContextBuilder,
        agentToolResolver: AgentToolResolver,
        toolEventRecorder: ToolEventRecorder,
        localRuntime: LocalRuntime,
        localModelRepository: LocalModelRepository,
        modelCatalogRepository: ModelCatalogRepository,
        @DeviceSocModel
        deviceSocModel: String,
        compactionDao: CompactionDao,
        networkClient: NetworkClient,
        localModelReplacementCoordinator: LocalModelReplacementCoordinator,
        modelCapacityCache: ModelCapacityCache
    ): ChatRepository = ChatRepositoryImpl(
        context,
        chatRoomDao,
        messageDao,
        chatRoomV2Dao,
        messageV2Dao,
        chatPlatformModelV2Dao,
        agentPersistenceDao,
        agentRunDao,
        settingRepository,
        openAIAPI,
        groqAPI,
        anthropicAPI,
        googleAPI,
        attachmentUploadCoordinator,
        contextBuilder,
        agentToolResolver,
        toolEventRecorder,
        localRuntime,
        localModelRepository,
        modelCatalogRepository,
        deviceSocModel,
        RoomCompactionStore(compactionDao),
        HttpRemoteContextWindowLookup(networkClient),
        localModelReplacementCoordinator,
        modelCapacityCache
    )
}
