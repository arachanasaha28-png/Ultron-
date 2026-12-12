package com.example.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "chat_sessions")
data class ChatSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val personaId: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "chat_messages",
    foreignKeys = [
        ForeignKey(
            entity = ChatSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("sessionId")]
)
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val isUser: Boolean,
    val text: String,
    val hasImage: Boolean = false,
    val modelUsed: String? = null,
    val latencyMs: Long? = null,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "protocol_reports")
data class ProtocolReportEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val protocolType: String,
    val targetInput: String,
    val codename: String,
    val threatLevel: String,
    val confidenceScore: Int,
    val executiveSummary: String,
    val vectorsJson: String,
    val countermeasuresJson: String,
    val modelUsed: String,
    val latencyMs: Long,
    val timestamp: Long = System.currentTimeMillis()
)
