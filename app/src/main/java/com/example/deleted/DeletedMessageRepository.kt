package com.example.deleted

import android.content.Context
import kotlinx.coroutines.flow.Flow

class DeletedMessageRepository(private val dao: DeletedMessageDao) {

    val allMessages: Flow<List<SavedChatMessage>> = dao.observeAll()

    suspend fun saveIncomingMessage(
        sender: String,
        message: String,
        sourcePackage: String,
        timestamp: Long
    ) {
        val cleanSender = sender.trim()
        val cleanMessage = message.trim()
        if (cleanSender.isEmpty() || cleanMessage.isEmpty()) return

        // Avoid storing exact duplicate notification updates fired within a short window
        val latestSame = dao.findLatestMatch(cleanSender, cleanMessage, sourcePackage)
        if (latestSame != null && kotlin.math.abs(timestamp - latestSame.timestamp) < DUPLICATE_WINDOW_MS) {
            return
        }

        dao.insert(
            SavedChatMessage(
                sender = cleanSender,
                message = cleanMessage,
                sourcePackage = sourcePackage,
                timestamp = timestamp
            )
        )
    }

    suspend fun deleteMessage(id: Long) {
        dao.deleteById(id)
    }

    suspend fun clearAll() {
        dao.clearAll()
    }

    companion object {
        private const val DUPLICATE_WINDOW_MS = 8_000L

        fun getInstance(context: Context): DeletedMessageRepository {
            return DeletedMessageRepository(AppDatabase.getInstance(context).deletedMessageDao())
        }
    }
}
