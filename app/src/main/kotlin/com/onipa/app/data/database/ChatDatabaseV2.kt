package com.onipa.app.data.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.onipa.app.data.database.dao.AgentPersistenceDao
import com.onipa.app.data.database.dao.AgentRunDao
import com.onipa.app.data.database.dao.ChatPlatformModelV2Dao
import com.onipa.app.data.database.dao.ChatRoomV2Dao
import com.onipa.app.data.database.dao.CompactionDao
import com.onipa.app.data.database.dao.LocalModelDao
import com.onipa.app.data.database.dao.MessageV2Dao
import com.onipa.app.data.database.dao.PlatformV2Dao
import com.onipa.app.data.database.dao.ToolConnectionDao
import com.onipa.app.data.database.entity.AgentRun
import com.onipa.app.data.database.entity.AgentToolBinding
import com.onipa.app.data.database.entity.AssistantRevisionListConverter
import com.onipa.app.data.database.entity.AssistantTimelineListConverter
import com.onipa.app.data.database.entity.ChatAttachmentListConverter
import com.onipa.app.data.database.entity.ChatPlatformModelV2
import com.onipa.app.data.database.entity.ChatRoomV2
import com.onipa.app.data.database.entity.ContextCheckpointEntity
import com.onipa.app.data.database.entity.LocalModel
import com.onipa.app.data.database.entity.MessageV2
import com.onipa.app.data.database.entity.ModelCapacityEntity
import com.onipa.app.data.database.entity.PlatformV2
import com.onipa.app.data.database.entity.StringListConverter
import com.onipa.app.data.database.entity.ToolConnection
import com.onipa.app.data.database.entity.ToolEvent

@Database(
    entities = [
        ChatRoomV2::class,
        MessageV2::class,
        PlatformV2::class,
        ChatPlatformModelV2::class,
        ToolConnection::class,
        AgentToolBinding::class,
        AgentRun::class,
        ToolEvent::class,
        LocalModel::class,
        ContextCheckpointEntity::class,
        ModelCapacityEntity::class
    ],
    version = 14,
    exportSchema = true
)
@TypeConverters(
    StringListConverter::class,
    ChatAttachmentListConverter::class,
    AssistantRevisionListConverter::class,
    AssistantTimelineListConverter::class
)
abstract class ChatDatabaseV2 : RoomDatabase() {

    abstract fun platformDao(): PlatformV2Dao
    abstract fun chatRoomDao(): ChatRoomV2Dao
    abstract fun messageDao(): MessageV2Dao
    abstract fun chatPlatformModelDao(): ChatPlatformModelV2Dao
    abstract fun agentRunDao(): AgentRunDao
    abstract fun agentPersistenceDao(): AgentPersistenceDao
    abstract fun toolConnectionDao(): ToolConnectionDao
    abstract fun localModelDao(): LocalModelDao
    abstract fun compactionDao(): CompactionDao
}
