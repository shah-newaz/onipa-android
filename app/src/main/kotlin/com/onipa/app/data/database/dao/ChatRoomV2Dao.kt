package com.onipa.app.data.database.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.onipa.app.data.database.entity.ChatRoomV2

@Dao
interface ChatRoomV2Dao {

    @Query("SELECT * FROM chats_v2 ORDER BY updated_at DESC")
    suspend fun getChatRooms(): List<ChatRoomV2>

    @Query("SELECT * FROM chats_v2 WHERE title LIKE '%' || :query || '%' ORDER BY updated_at DESC")
    suspend fun searchChatRoomsByTitle(query: String): List<ChatRoomV2>

    @Insert
    suspend fun addChatRoom(chatRoom: ChatRoomV2): Long

    @Update
    suspend fun editChatRoom(chatRoom: ChatRoomV2)

    @Query("UPDATE chats_v2 SET thinking_effort = :thinkingEffort WHERE chat_id = :chatId")
    suspend fun updateThinkingEffort(chatId: Int, thinkingEffort: String?)

    @Query("UPDATE chats_v2 SET fold_responses = :foldResponses, fold_old_only = :foldOldOnly WHERE chat_id = :chatId")
    suspend fun updateResponseFoldSettings(chatId: Int, foldResponses: Boolean, foldOldOnly: Boolean)

    @Delete
    suspend fun deleteChatRooms(vararg chatRooms: ChatRoomV2)
}
