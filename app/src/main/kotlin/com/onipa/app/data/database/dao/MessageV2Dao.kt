package com.onipa.app.data.database.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.onipa.app.data.database.entity.MessageV2
import kotlinx.coroutines.flow.Flow

@Dao
interface MessageV2Dao {

    @Query("SELECT * FROM messages_v2 WHERE chat_id=:chatInt ORDER BY message_id")
    suspend fun loadMessages(chatInt: Int): List<MessageV2>

    @Query("SELECT EXISTS(SELECT 1 FROM messages_v2 WHERE instr(timeline, :fileName) > 0 OR instr(revisions, :fileName) > 0)")
    suspend fun isGeneratedImageUsed(fileName: String): Boolean

    @Query("SELECT * FROM messages_v2 WHERE chat_id = :chatId ORDER BY message_id")
    fun observeMessages(chatId: Int): Flow<List<MessageV2>>

    @Query(
        "SELECT DISTINCT chat_id FROM messages_v2 " +
            "WHERE content LIKE '%' || :query || '%' OR " +
            "revisions LIKE '%' || :query || '%'"
    )
    suspend fun searchMessagesByContent(query: String): List<Int>

    @Insert
    suspend fun addMessages(vararg messages: MessageV2)

    @Update
    suspend fun editMessages(vararg message: MessageV2)

    @Delete
    suspend fun deleteMessages(vararg message: MessageV2)
}
