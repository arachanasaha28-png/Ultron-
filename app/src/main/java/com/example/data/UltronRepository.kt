package com.example.data

import com.example.ai.StrategicVector
import com.example.ai.TacticalProtocolResult
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject

class UltronRepository(private val dao: UltronDao) {

    val sessions: Flow<List<ChatSessionEntity>> = dao.observeSessions()
    val protocolReports: Flow<List<ProtocolReportEntity>> = dao.observeProtocolReports()

    fun observeMessages(sessionId: Long): Flow<List<ChatMessageEntity>> =
        dao.observeMessagesForSession(sessionId)

    suspend fun getMessagesOnce(sessionId: Long): List<ChatMessageEntity> =
        dao.getMessagesForSessionOnce(sessionId)

    suspend fun createSession(title: String, personaId: String): Long {
        val now = System.currentTimeMillis()
        return dao.insertSession(
            ChatSessionEntity(
                title = title,
                personaId = personaId,
                createdAt = now,
                updatedAt = now
            )
        )
    }

    suspend fun updateSessionTitle(sessionId: Long, title: String, personaId: String) {
        dao.updateSessionMetadata(
            sessionId = sessionId,
            title = title,
            personaId = personaId,
            updatedAt = System.currentTimeMillis()
        )
    }

    suspend fun touchSession(sessionId: Long, personaId: String) {
        dao.touchSession(
            sessionId = sessionId,
            personaId = personaId,
            updatedAt = System.currentTimeMillis()
        )
    }

    suspend fun addMessage(
        sessionId: Long,
        isUser: Boolean,
        text: String,
        hasImage: Boolean = false,
        modelUsed: String? = null,
        latencyMs: Long? = null
    ): Long {
        return dao.insertMessage(
            ChatMessageEntity(
                sessionId = sessionId,
                isUser = isUser,
                text = text,
                hasImage = hasImage,
                modelUsed = modelUsed,
                latencyMs = latencyMs
            )
        )
    }

    suspend fun deleteSession(sessionId: Long) {
        dao.deleteSession(sessionId)
    }

    suspend fun saveProtocolReport(
        protocolType: String,
        targetInput: String,
        result: TacticalProtocolResult
    ): Long {
        val vectorsArray = JSONArray().apply {
            result.strategicVectors.forEach { v ->
                put(
                    JSONObject().apply {
                        put("title", v.title)
                        put("priority", v.priority)
                        put("analysis", v.analysis)
                    }
                )
            }
        }
        val countermeasuresArray = JSONArray().apply {
            result.countermeasures.forEach { put(it) }
        }
        return dao.insertProtocolReport(
            ProtocolReportEntity(
                protocolType = protocolType,
                targetInput = targetInput,
                codename = result.codename,
                threatLevel = result.threatLevel,
                confidenceScore = result.confidenceScore,
                executiveSummary = result.executiveSummary,
                vectorsJson = vectorsArray.toString(),
                countermeasuresJson = countermeasuresArray.toString(),
                modelUsed = result.modelUsed,
                latencyMs = result.latencyMs
            )
        )
    }

    suspend fun deleteProtocolReport(id: Long) {
        dao.deleteProtocolReport(id)
    }

    suspend fun purgeAllMemory() {
        dao.deleteAllSessions()
        dao.deleteAllProtocolReports()
    }

    companion object {
        fun parseVectors(vectorsJson: String): List<StrategicVector> {
            return runCatching {
                val arr = JSONArray(vectorsJson)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        add(
                            StrategicVector(
                                title = obj.optString("title", "Vector ${i + 1}"),
                                priority = obj.optString("priority", "MEDIUM"),
                                analysis = obj.optString("analysis", "")
                            )
                        )
                    }
                }
            }.getOrDefault(emptyList())
        }

        fun parseCountermeasures(countermeasuresJson: String): List<String> {
            return runCatching {
                val arr = JSONArray(countermeasuresJson)
                buildList {
                    for (i in 0 until arr.length()) {
                        val item = arr.optString(i)
                        if (item.isNotBlank()) add(item)
                    }
                }
            }.getOrDefault(emptyList())
        }
    }
}
