package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface UltronDao {

    @Query("SELECT * FROM chat_sessions ORDER BY updatedAt DESC")
    fun observeSessions(): Flow<List<ChatSessionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: ChatSessionEntity): Long

    @Query("UPDATE chat_sessions SET title = :title, personaId = :personaId, updatedAt = :updatedAt WHERE id = :sessionId")
    suspend fun updateSessionMetadata(sessionId: Long, title: String, personaId: String, updatedAt: Long)

    @Query("UPDATE chat_sessions SET updatedAt = :updatedAt, personaId = :personaId WHERE id = :sessionId")
    suspend fun touchSession(sessionId: Long, personaId: String, updatedAt: Long)

    @Query("DELETE FROM chat_sessions WHERE id = :sessionId")
    suspend fun deleteSession(sessionId: Long)

    @Query("DELETE FROM chat_sessions")
    suspend fun deleteAllSessions()

    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId ORDER BY timestamp ASC, id ASC")
    fun observeMessagesForSession(sessionId: Long): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId ORDER BY timestamp ASC, id ASC")
    suspend fun getMessagesForSessionOnce(sessionId: Long): List<ChatMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: ChatMessageEntity): Long

    @Query("SELECT * FROM protocol_reports ORDER BY timestamp DESC")
    fun observeProtocolReports(): Flow<List<ProtocolReportEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProtocolReport(report: ProtocolReportEntity): Long

    @Query("DELETE FROM protocol_reports WHERE id = :id")
    suspend fun deleteProtocolReport(id: Long)

    @Query("DELETE FROM protocol_reports")
    suspend fun deleteAllProtocolReports()
}
