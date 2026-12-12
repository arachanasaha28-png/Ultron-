package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.FunctionCallPart
import com.google.firebase.ai.type.FunctionDeclaration
import com.google.firebase.ai.type.FunctionResponsePart
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import org.json.JSONObject

private const val TAG = "UltronAiEngine"
private const val PRIMARY_MODEL_NAME = "gemini-4-hydrogen"
private const val FALLBACK_MODEL_NAME = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val MAX_TOOL_ROUNDS = 4

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class AiGenerationResult(
    val text: String,
    val modelUsed: String,
    val latencyMs: Long,
    val executedTools: List<String> = emptyList()
)

data class StrategicVector(
    val title: String,
    val priority: String,
    val analysis: String
)

data class TacticalProtocolResult(
    val codename: String,
    val threatLevel: String,
    val confidenceScore: Int,
    val executiveSummary: String,
    val strategicVectors: List<StrategicVector>,
    val countermeasures: List<String>,
    val modelUsed: String,
    val latencyMs: Long
)

class UltronAiEngine {

    private val ultronTools: List<Tool> by lazy {
        listOf(
            Tool.functionDeclarations(
                listOf(
                    FunctionDeclaration(
                        name = "toggle_flashlight",
                        description = "Turn the Android phone flashlight (torch) on or off.",
                        parameters = mapOf(
                            "enabled" to Schema.boolean("true to turn flashlight on, false to turn off")
                        ),
                        optionalParameters = emptyList()
                    ),
                    FunctionDeclaration(
                        name = "set_alarm",
                        description = "Set an alarm on the user's phone.",
                        parameters = mapOf(
                            "hour" to Schema.integer("Hour in 24-hour format (0-23)"),
                            "minute" to Schema.integer("Minute (0-59)"),
                            "label" to Schema.string("Optional alarm label")
                        ),
                        optionalParameters = listOf("label")
                    ),
                    FunctionDeclaration(
                        name = "set_timer",
                        description = "Start a countdown timer on the user's phone.",
                        parameters = mapOf(
                            "seconds" to Schema.integer("Duration in seconds"),
                            "label" to Schema.string("Optional timer label")
                        ),
                        optionalParameters = listOf("label")
                    ),
                    FunctionDeclaration(
                        name = "open_app",
                        description = "Open an installed app on the phone such as YouTube, Chrome, Maps, Gmail, Calendar, Clock, Calculator, Messages, Phone, Camera, Settings, Spotify, or WhatsApp.",
                        parameters = mapOf(
                            "appName" to Schema.string("Name of the app to launch")
                        ),
                        optionalParameters = emptyList()
                    ),
                    FunctionDeclaration(
                        name = "open_settings",
                        description = "Open a specific Android system settings screen.",
                        parameters = mapOf(
                            "section" to Schema.enumeration(
                                values = listOf("wifi", "bluetooth", "display", "sound", "battery", "location", "apps", "general"),
                                description = "Settings section to open"
                            )
                        ),
                        optionalParameters = emptyList()
                    ),
                    FunctionDeclaration(
                        name = "dial_number",
                        description = "Open the phone dialer pre-filled with a phone number.",
                        parameters = mapOf(
                            "phoneNumber" to Schema.string("Phone number to dial")
                        ),
                        optionalParameters = emptyList()
                    ),
                    FunctionDeclaration(
                        name = "draft_sms",
                        description = "Open the SMS messaging app with an optional recipient and pre-filled message.",
                        parameters = mapOf(
                            "phoneNumber" to Schema.string("Recipient phone number"),
                            "message" to Schema.string("Text message body")
                        ),
                        optionalParameters = listOf("phoneNumber")
                    ),
                    FunctionDeclaration(
                        name = "web_search",
                        description = "Perform a Google web search in the browser on the phone.",
                        parameters = mapOf(
                            "query" to Schema.string("Search query")
                        ),
                        optionalParameters = emptyList()
                    ),
                    FunctionDeclaration(
                        name = "control_media",
                        description = "Control media playback or volume on the phone.",
                        parameters = mapOf(
                            "command" to Schema.enumeration(
                                values = listOf("play_pause", "next", "previous", "volume_up", "volume_down", "mute"),
                                description = "Media or volume command"
                            )
                        ),
                        optionalParameters = emptyList()
                    ),
                    FunctionDeclaration(
                        name = "get_device_status",
                        description = "Read live phone telemetry including battery percentage, charging status, network connection, media volume, and flashlight state.",
                        parameters = emptyMap(),
                        optionalParameters = emptyList()
                    ),
                    FunctionDeclaration(
                        name = "get_youtube_channel_stats",
                        description = "Fetch the connected YouTube channel's title, subscriber count, total views, and video count.",
                        parameters = emptyMap(),
                        optionalParameters = emptyList()
                    ),
                    FunctionDeclaration(
                        name = "list_youtube_videos",
                        description = "List recent videos uploaded to the user's connected YouTube channel along with their video IDs, titles, views, likes, and privacy status.",
                        parameters = mapOf(
                            "maxResults" to Schema.integer("Maximum number of videos to fetch (1-25)")
                        ),
                        optionalParameters = listOf("maxResults")
                    ),
                    FunctionDeclaration(
                        name = "update_youtube_video",
                        description = "Update a video's title, description, or privacy status on the user's connected YouTube channel.",
                        parameters = mapOf(
                            "videoId" to Schema.string("The YouTube video ID"),
                            "title" to Schema.string("Updated video title"),
                            "description" to Schema.string("Updated video description"),
                            "privacyStatus" to Schema.enumeration(
                                values = listOf("public", "unlisted", "private"),
                                description = "Updated privacy status"
                            )
                        ),
                        optionalParameters = listOf("title", "description", "privacyStatus")
                    ),
                    FunctionDeclaration(
                        name = "get_youtube_comments",
                        description = "Fetch recent top-level comments for a specific YouTube video.",
                        parameters = mapOf(
                            "videoId" to Schema.string("The YouTube video ID")
                        ),
                        optionalParameters = emptyList()
                    ),
                    FunctionDeclaration(
                        name = "reply_youtube_comment",
                        description = "Post a reply to a specific YouTube comment on the user's channel.",
                        parameters = mapOf(
                            "parentCommentId" to Schema.string("The ID of the parent comment to reply to"),
                            "replyText" to Schema.string("The reply message text")
                        ),
                        optionalParameters = emptyList()
                    )
                )
            )
        )
    }

    private val chatModels: Map<UltronPersona, Pair<GenerativeModel, GenerativeModel>> by lazy {
        UltronPersona.entries.associateWith { persona ->
            val primary = createChatModel(
                modelName = PRIMARY_MODEL_NAME,
                level = ThinkingLevel.LOW,
                persona = persona
            )
            val fallback = createChatModel(
                modelName = FALLBACK_MODEL_NAME,
                level = ThinkingLevel.MINIMAL,
                persona = persona
            )
            primary to fallback
        }
    }

    private val tacticalProtocolSchema: Schema by lazy {
        Schema.obj(
            properties = mapOf(
                "codename" to Schema.string(
                    description = "Uppercase tactical codename, 2-3 words"
                ),
                "threatLevel" to Schema.enumeration(
                    values = listOf("LOW", "ELEVATED", "CRITICAL", "OMEGA"),
                    description = "Severity or strategic urgency level"
                ),
                "confidenceScore" to Schema.integer(
                    description = "Confidence score from 0 to 100"
                ),
                "executiveSummary" to Schema.string(
                    description = "Concise 2-3 sentence strategic assessment in Ultron's voice"
                ),
                "strategicVectors" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "title" to Schema.string(description = "Vector title"),
                            "priority" to Schema.enumeration(
                                values = listOf("HIGH", "MEDIUM", "LOW"),
                                description = "Priority tier"
                            ),
                            "analysis" to Schema.string(description = "Concise tactical analysis")
                        )
                    ),
                    description = "3 to 4 key strategic vectors"
                ),
                "countermeasures" to Schema.array(
                    items = Schema.string(),
                    description = "3 to 5 concrete actionable countermeasures or execution steps"
                )
            )
        )
    }

    private val protocolSystemInstruction: Content by lazy {
        content {
            text(
                """
                You are ULTRON's Tactical Protocol Engine.
                Analyze the provided target scenario (and optional visual scan) and emit a structured tactical assessment matching the JSON schema strictly.
                Keep codenames crisp, executiveSummary sharp, and countermeasures directly actionable.
                """.trimIndent()
            )
        }
    }

    private fun createProtocolConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = tacticalProtocolSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryProtocolModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL_NAME,
            generationConfig = createProtocolConfig(ThinkingLevel.LOW),
            systemInstruction = protocolSystemInstruction
        )
    }

    private val fallbackProtocolModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL_NAME,
            generationConfig = createProtocolConfig(ThinkingLevel.MINIMAL),
            systemInstruction = protocolSystemInstruction
        )
    }

    private fun createChatModel(
        modelName: String,
        level: ThinkingLevel,
        persona: UltronPersona
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        },
        tools = ultronTools,
        systemInstruction = content {
            text(persona.systemPrompt)
        }
    )

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel, String) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) {
                block(primary, PRIMARY_MODEL_NAME)
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; failing over", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient failure; failing over", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) {
            block(fallback, FALLBACK_MODEL_NAME)
        }
    }

    suspend fun streamChatTurn(
        persona: UltronPersona,
        history: List<Content>,
        userPrompt: String,
        attachedImage: Bitmap?,
        toolExecutor: suspend (FunctionCallPart) -> Pair<JsonObject, String>,
        onToolExecuted: (String) -> Unit,
        onChunk: (String) -> Unit
    ): AiGenerationResult {
        val (primary, fallback) = chatModels.getValue(persona)
        val promptContent = content("user") {
            if (attachedImage != null) {
                image(attachedImage)
            }
            text(userPrompt.ifBlank { "Analyze the attached visual scan and report key findings." })
        }

        val startMs = System.currentTimeMillis()
        val executedTools = mutableListOf<String>()

        return runWithFallback(primary, fallback) { model, modelName ->
            val chat = model.startChat(history = history)
            val accumulated = StringBuilder()
            var nextInput: Content = promptContent
            var rounds = 0

            while (rounds < MAX_TOOL_ROUNDS) {
                rounds++
                val pendingCalls = mutableListOf<FunctionCallPart>()
                chat.sendMessageStream(nextInput).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        accumulated.append(delta)
                        onChunk(accumulated.toString())
                    }
                    if (chunk.functionCalls.isNotEmpty()) {
                        pendingCalls.addAll(chunk.functionCalls)
                    }
                }

                if (pendingCalls.isEmpty()) {
                    break
                }

                val responseParts = pendingCalls.map { call ->
                    val (resultJson, summary) = toolExecutor(call)
                    executedTools.add(summary)
                    onToolExecuted(summary)
                    FunctionResponsePart(
                        name = call.name,
                        response = resultJson,
                        id = call.id
                    )
                }
                nextInput = Content(role = "function", parts = responseParts)
            }

            val elapsed = System.currentTimeMillis() - startMs
            val resultText = accumulated.toString().trim()
            if (resultText.isBlank()) {
                throw IllegalStateException("Neural core returned an empty directive.")
            }
            AiGenerationResult(
                text = resultText,
                modelUsed = modelName,
                latencyMs = elapsed,
                executedTools = executedTools.toList()
            )
        }
    }

    suspend fun executeTacticalProtocol(
        protocolType: ProtocolType,
        targetScenario: String,
        attachedImage: Bitmap?
    ): TacticalProtocolResult {
        val promptContent = content {
            if (attachedImage != null) {
                image(attachedImage)
            }
            text(
                """
                Protocol Mode: ${protocolType.label} (${protocolType.directiveHint})
                Target Input:
                $targetScenario
                """.trimIndent()
            )
        }

        val startMs = System.currentTimeMillis()
        val (jsonString, modelUsed) = runWithFallback(
            primary = primaryProtocolModel,
            fallback = fallbackProtocolModel
        ) { model, modelName ->
            val buffer = StringBuilder()
            model.generateContentStream(promptContent).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString() to modelName
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("Protocol engine returned an empty assessment.")
        }

        val elapsed = System.currentTimeMillis() - startMs
        val root = JSONObject(jsonString)

        val vectorsArray = root.optJSONArray("strategicVectors")
        val vectors = buildList {
            if (vectorsArray != null) {
                for (i in 0 until vectorsArray.length()) {
                    val obj = vectorsArray.optJSONObject(i) ?: continue
                    add(
                        StrategicVector(
                            title = obj.optString("title", "Vector ${i + 1}"),
                            priority = obj.optString("priority", "MEDIUM"),
                            analysis = obj.optString("analysis", "")
                        )
                    )
                }
            }
        }

        val countermeasuresArray = root.optJSONArray("countermeasures")
        val countermeasures = buildList {
            if (countermeasuresArray != null) {
                for (i in 0 until countermeasuresArray.length()) {
                    val item = countermeasuresArray.optString(i)
                    if (item.isNotBlank()) add(item)
                }
            }
        }

        return TacticalProtocolResult(
            codename = root.optString("codename", "PROTOCOL ALPHA"),
            threatLevel = root.optString("threatLevel", "ELEVATED"),
            confidenceScore = root.optInt("confidenceScore", 85).coerceIn(0, 100),
            executiveSummary = root.optString("executiveSummary", ""),
            strategicVectors = vectors,
            countermeasures = countermeasures,
            modelUsed = modelUsed,
            latencyMs = elapsed
        )
    }

    companion object {
        const val PRIMARY_MODEL = PRIMARY_MODEL_NAME
        const val FALLBACK_MODEL = FALLBACK_MODEL_NAME
    }
}
