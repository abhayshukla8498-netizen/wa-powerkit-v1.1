package com.example.deleted

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DeletedMessageDao {

    @Query("SELECT * FROM deleted_messages ORDER BY timestamp DESC")
    fun observeAll(): Flow<List<SavedChatMessage>>

    @Query(
        "SELECT * FROM deleted_messages " +
            "WHERE sender = :sender AND message = :message AND sourcePackage = :sourcePackage " +
            "ORDER BY timestamp DESC LIMIT 1"
    )
    suspend fun findLatestMatch(
        sender: String,
        message: String,
        sourcePackage: String
    ): SavedChatMessage?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: SavedChatMessage): Long

    @Query("DELETE FROM deleted_messages WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM deleted_messages")
    suspend fun clearAll()
}
