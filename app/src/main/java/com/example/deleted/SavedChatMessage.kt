package com.example.deleted

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "deleted_messages")
data class SavedChatMessage(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val sender: String,
    val message: String,
    val sourcePackage: String,
    val timestamp: Long
)
