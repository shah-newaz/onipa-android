package com.onipa.app.data.database.entity

import android.os.Parcelable
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.TypeConverter
import kotlinx.parcelize.Parcelize

@Parcelize
@Entity(tableName = "chats_v2")
data class ChatRoomV2(
    /**
     Now, enabled platforms are stored as list of strings.
     The strings are UUID V4 strings from PlatformV2.uid
     */
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "chat_id")
    val id: Int = 0,

    @ColumnInfo(name = "title")
    val title: String,

    @ColumnInfo(name = "enabled_platform")
    val enabledPlatform: List<String>,

    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis() / 1000,

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long = System.currentTimeMillis() / 1000,

    /**
     * Null keeps each enabled profile's base thinking effort.
     * A stored value overrides every profile in this chat.
     */
    @ColumnInfo(name = "thinking_effort")
    val thinkingEffort: String? = null,

    /**
     * When true, long assistant responses are folded in this chat (default).
     */
    @ColumnInfo(name = "fold_responses", defaultValue = "1")
    val foldResponses: Boolean = true,

    /**
     * When true, only older assistant responses are folded; the latest message stays unfolded.
     */
    @ColumnInfo(name = "fold_old_only", defaultValue = "0")
    val foldOldOnly: Boolean = false
) : Parcelable

class StringListConverter {
    @TypeConverter
    fun fromString(value: String): List<String> = if (value.isEmpty()) emptyList() else value.split(",")

    @TypeConverter
    fun fromList(value: List<String>): String = if (value.isEmpty()) "" else value.joinToString(",")
}
