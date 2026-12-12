package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.ProtocolType
import com.example.ai.UltronAiEngine
import com.example.ai.UltronPersona
import com.example.ai.UltronVoiceSynthesizer
import com.example.data.ChatMessageEntity
import com.example.data.ChatSessionEntity
import com.example.data.ProtocolReportEntity
import com.example.data.SettingsRepository
import com.example.data.UltronDatabase
import com.example.data.UltronRepository
import com.example.data.UltronSettings
import com.example.device.DeviceActionResult
import com.example.device.DeviceTelemetry
import com.example.device.PhoneActionController
import com.example.youtube.YouTubeChannelInfo
import com.example.youtube.YouTubeCommentItem
import com.example.youtube.YouTubeRepository
import com.example.youtube.YouTubeVideoItem
import com.google.firebase.ai.type.FunctionCallPart
import com.google.firebase.ai.type.content
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.math.max
import kotlin.math.roundToInt

private const val TAG = "UltronViewModel"
private const val MAX_IMAGE_EDGE_PX = 1024

sealed interface ChatStreamState {
    data object Idle : ChatStreamState
    data object Loading : ChatStreamState
    data class Streaming(val text: String, val toolLog: List<String> = emptyList()) : ChatStreamState
    data class Error(val message: String) : ChatStreamState
}

sealed interface ProtocolUiState {
    data object Idle : ProtocolUiState
    data object Loading : ProtocolUiState
    data class Success(val report: ProtocolReportEntity) : ProtocolUiState
    data class Error(val message: String) : ProtocolUiState
}

class UltronViewModel(application: Application) : AndroidViewModel(application) {

    private val database = UltronDatabase.getInstance(application)
    private val repository = UltronRepository(database.ultronDao())
    private val settingsRepository = SettingsRepository(application)
    private val aiEngine = UltronAiEngine()
    private val voiceSynthesizer = UltronVoiceSynthesizer(application)
    val phoneController = PhoneActionController(application)
    val youtubeRepository = YouTubeRepository()

    val settings: StateFlow<UltronSettings> = settingsRepository.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = UltronSettings()
    )

    val sessions: StateFlow<List<ChatSessionEntity>> = repository.sessions.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val protocolReports: StateFlow<List<ProtocolReportEntity>> = repository.protocolReports.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private val _activeSessionId = MutableStateFlow<Long?>(null)
    val activeSessionId: StateFlow<Long?> = _activeSessionId.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val messages: StateFlow<List<ChatMessageEntity>> = _activeSessionId
        .flatMapLatest { id ->
            if (id == null) flowOf(emptyList()) else repository.observeMessages(id)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private val _activePersona = MutableStateFlow(UltronPersona.ULTRON_PRIME)
    val activePersona: StateFlow<UltronPersona> = _activePersona.asStateFlow()

    private val _chatStreamState = MutableStateFlow<ChatStreamState>(ChatStreamState.Idle)
    val chatStreamState: StateFlow<ChatStreamState> = _chatStreamState.asStateFlow()

    private val _attachedChatBitmap = MutableStateFlow<Bitmap?>(null)
    val attachedChatBitmap: StateFlow<Bitmap?> = _attachedChatBitmap.asStateFlow()

    private val _protocolUiState = MutableStateFlow<ProtocolUiState>(ProtocolUiState.Idle)
    val protocolUiState: StateFlow<ProtocolUiState> = _protocolUiState.asStateFlow()

    private val _attachedProtocolBitmap = MutableStateFlow<Bitmap?>(null)
    val attachedProtocolBitmap: StateFlow<Bitmap?> = _attachedProtocolBitmap.asStateFlow()

    private val _lastModelUsed = MutableStateFlow<String?>(null)
    val lastModelUsed: StateFlow<String?> = _lastModelUsed.asStateFlow()

    private val _lastLatencyMs = MutableStateFlow<Long?>(null)
    val lastLatencyMs: StateFlow<Long?> = _lastLatencyMs.asStateFlow()

    private val _deviceTelemetry = MutableStateFlow(phoneController.getDeviceTelemetry())
    val deviceTelemetry: StateFlow<DeviceTelemetry> = _deviceTelemetry.asStateFlow()

    val isFlashlightOn: StateFlow<Boolean> = phoneController.isFlashlightOn
    val isYouTubeConnected: StateFlow<Boolean> = youtubeRepository.isConnected
    val youtubeChannel: StateFlow<YouTubeChannelInfo?> = youtubeRepository.channelInfo
    val youtubeVideos: StateFlow<List<YouTubeVideoItem>> = youtubeRepository.videos
    val isYouTubeLoading: StateFlow<Boolean> = youtubeRepository.isLoading
    val youtubeError: StateFlow<String?> = youtubeRepository.errorMessage

    private val _selectedVideoComments = MutableStateFlow<List<YouTubeCommentItem>>(emptyList())
    val selectedVideoComments: StateFlow<List<YouTubeCommentItem>> = _selectedVideoComments.asStateFlow()

    private val _isCommentsLoading = MutableStateFlow(false)
    val isCommentsLoading: StateFlow<Boolean> = _isCommentsLoading.asStateFlow()

    val isSpeaking: StateFlow<Boolean> = voiceSynthesizer.isSpeaking

    init {
        viewModelScope.launch {
            settingsRepository.settingsFlow.collect { s ->
                voiceSynthesizer.updatePitch(s.voicePitch)
                if (_activeSessionId.value == null) {
                    _activePersona.value = UltronPersona.fromId(s.defaultPersonaId)
                }
            }
        }
    }

    fun selectPersona(persona: UltronPersona) {
        _activePersona.value = persona
    }

    fun startNewSession() {
        voiceSynthesizer.stop()
        _activeSessionId.value = null
        _chatStreamState.value = ChatStreamState.Idle
        _attachedChatBitmap.value = null
        _activePersona.value = UltronPersona.fromId(settings.value.defaultPersonaId)
    }

    fun openSession(session: ChatSessionEntity) {
        voiceSynthesizer.stop()
        _activeSessionId.value = session.id
        _activePersona.value = UltronPersona.fromId(session.personaId)
        _chatStreamState.value = ChatStreamState.Idle
    }

    fun deleteSession(sessionId: Long) {
        viewModelScope.launch {
            if (_activeSessionId.value == sessionId) {
                startNewSession()
            }
            repository.deleteSession(sessionId)
        }
    }

    fun attachChatImage(uri: Uri) {
        viewModelScope.launch {
            _attachedChatBitmap.value = decodeScaledBitmap(uri)
        }
    }

    fun clearChatImage() {
        _attachedChatBitmap.value = null
    }

    fun attachProtocolImage(uri: Uri) {
        viewModelScope.launch {
            _attachedProtocolBitmap.value = decodeScaledBitmap(uri)
        }
    }

    fun clearProtocolImage() {
        _attachedProtocolBitmap.value = null
    }

    fun dismissChatError() {
        if (_chatStreamState.value is ChatStreamState.Error) {
            _chatStreamState.value = ChatStreamState.Idle
        }
    }

    fun refreshDeviceTelemetry() {
        _deviceTelemetry.value = phoneController.getDeviceTelemetry()
    }

    fun toggleFlashlight(): DeviceActionResult {
        val target = !phoneController.isFlashlightOn.value
        return phoneController.toggleFlashlight(target).also {
            refreshDeviceTelemetry()
        }
    }

    fun runQuickPhoneAction(action: () -> DeviceActionResult): DeviceActionResult {
        return action().also { refreshDeviceTelemetry() }
    }

    fun onYouTubeTokenGranted(token: String) {
        viewModelScope.launch {
            youtubeRepository.onAccessTokenGranted(token)
        }
    }

    fun reportYouTubeAuthError(message: String) {
        youtubeRepository.reportAuthError(message)
    }

    fun refreshYouTube() {
        viewModelScope.launch {
            youtubeRepository.refreshChannelAndVideos()
        }
    }

    fun disconnectYouTube() {
        youtubeRepository.disconnect()
        _selectedVideoComments.value = emptyList()
    }

    fun updateYouTubeVideo(
        videoId: String,
        title: String,
        description: String,
        privacyStatus: String,
        onComplete: (Result<YouTubeVideoItem>) -> Unit
    ) {
        viewModelScope.launch {
            val result = youtubeRepository.updateVideoMetadata(
                videoId = videoId,
                newTitle = title,
                newDescription = description,
                newPrivacyStatus = privacyStatus
            )
            onComplete(result)
        }
    }

    fun loadCommentsForVideo(videoId: String, onError: (String) -> Unit) {
        viewModelScope.launch {
            _isCommentsLoading.value = true
            _selectedVideoComments.value = emptyList()
            val result = youtubeRepository.fetchComments(videoId)
            _isCommentsLoading.value = false
            result.onSuccess { list ->
                _selectedVideoComments.value = list
            }.onFailure { err ->
                onError(err.localizedMessage ?: "Failed to load comments.")
            }
        }
    }

    fun replyToYouTubeComment(
        parentCommentId: String,
        replyText: String,
        onComplete: (Result<Unit>) -> Unit
    ) {
        viewModelScope.launch {
            val result = youtubeRepository.replyToComment(parentCommentId, replyText)
            onComplete(result)
        }
    }

    fun sendDirective(rawPrompt: String) {
        val prompt = rawPrompt.trim()
        val imageBitmap = _attachedChatBitmap.value
        if (prompt.isEmpty() && imageBitmap == null) return
        if (_chatStreamState.value is ChatStreamState.Loading ||
            _chatStreamState.value is ChatStreamState.Streaming
        ) return

        val effectivePrompt = prompt.ifBlank { "Scan this visual target and analyze key details." }
        val persona = _activePersona.value
        _attachedChatBitmap.value = null
        voiceSynthesizer.stop()

        viewModelScope.launch {
            _chatStreamState.value = ChatStreamState.Loading
            try {
                val existingSessionId = _activeSessionId.value
                val sessionId = if (existingSessionId == null) {
                    val title = effectivePrompt.take(42).let {
                        if (effectivePrompt.length > 42) "$it…" else it
                    }
                    repository.createSession(title = title, personaId = persona.id).also {
                        _activeSessionId.value = it
                    }
                } else {
                    repository.touchSession(existingSessionId, persona.id)
                    existingSessionId
                }

                val priorHistory = repository.getMessagesOnce(sessionId).map { msg ->
                    content(if (msg.isUser) "user" else "model") {
                        text(msg.text)
                    }
                }

                repository.addMessage(
                    sessionId = sessionId,
                    isUser = true,
                    text = effectivePrompt,
                    hasImage = imageBitmap != null
                )

                val executedToolLog = mutableListOf<String>()
                var latestStreamText = ""

                val result = aiEngine.streamChatTurn(
                    persona = persona,
                    history = priorHistory,
                    userPrompt = effectivePrompt,
                    attachedImage = imageBitmap,
                    toolExecutor = { call -> executeUltronTool(call) },
                    onToolExecuted = { summary ->
                        executedToolLog.add(summary)
                        _chatStreamState.value = ChatStreamState.Streaming(
                            text = latestStreamText,
                            toolLog = executedToolLog.toList()
                        )
                    },
                    onChunk = { partialText ->
                        latestStreamText = partialText
                        _chatStreamState.value = ChatStreamState.Streaming(
                            text = partialText,
                            toolLog = executedToolLog.toList()
                        )
                    }
                )

                val finalPersistedText = if (result.executedTools.isNotEmpty()) {
                    val actionsPrefix = result.executedTools.joinToString("\n") { "⚡ $it" }
                    "$actionsPrefix\n\n${result.text}"
                } else {
                    result.text
                }

                repository.addMessage(
                    sessionId = sessionId,
                    isUser = false,
                    text = finalPersistedText,
                    modelUsed = result.modelUsed,
                    latencyMs = result.latencyMs
                )
                repository.touchSession(sessionId, persona.id)

                _lastModelUsed.value = result.modelUsed
                _lastLatencyMs.value = result.latencyMs
                _chatStreamState.value = ChatStreamState.Idle

                if (settings.value.autoSpeak) {
                    voiceSynthesizer.speak(result.text)
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Directive streaming timed out after fallback", e)
                _chatStreamState.value = ChatStreamState.Error(
                    "Neural link timed out. Check network stability and retry."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Directive streaming failed", e)
                _chatStreamState.value = ChatStreamState.Error(
                    e.localizedMessage ?: "Neural synthesis failed. Please try again."
                )
            }
        }
    }

    private suspend fun executeUltronTool(call: FunctionCallPart): Pair<JsonObject, String> {
        val args = call.args
        fun str(key: String): String =
            (args[key] as? JsonPrimitive)?.contentOrNull ?: args[key]?.jsonPrimitive?.contentOrNull.orEmpty()
        fun intVal(key: String, default: Int): Int =
            args[key]?.jsonPrimitive?.intOrNull ?: default
        fun boolVal(key: String, default: Boolean): Boolean =
            args[key]?.jsonPrimitive?.booleanOrNull ?: default

        return when (call.name) {
            "toggle_flashlight" -> {
                val enabled = boolVal("enabled", true)
                val res = withContext(Dispatchers.Main) { phoneController.toggleFlashlight(enabled) }
                refreshDeviceTelemetry()
                buildJsonObject {
                    put("success", res.success)
                    put("message", res.message)
                } to res.message
            }

            "set_alarm" -> {
                val hour = intVal("hour", 7)
                val minute = intVal("minute", 0)
                val label = str("label")
                val res = withContext(Dispatchers.Main) { phoneController.setAlarm(hour, minute, label) }
                buildJsonObject {
                    put("success", res.success)
                    put("message", res.message)
                } to res.message
            }

            "set_timer" -> {
                val seconds = intVal("seconds", 60)
                val label = str("label")
                val res = withContext(Dispatchers.Main) { phoneController.setTimer(seconds, label) }
                buildJsonObject {
                    put("success", res.success)
                    put("message", res.message)
                } to res.message
            }

            "open_app" -> {
                val appName = str("appName")
                val res = withContext(Dispatchers.Main) { phoneController.openApp(appName) }
                buildJsonObject {
                    put("success", res.success)
                    put("message", res.message)
                } to res.message
            }

            "open_settings" -> {
                val section = str("section")
                val res = withContext(Dispatchers.Main) { phoneController.openSettings(section) }
                buildJsonObject {
                    put("success", res.success)
                    put("message", res.message)
                } to res.message
            }

            "dial_number" -> {
                val number = str("phoneNumber")
                val res = withContext(Dispatchers.Main) { phoneController.dialNumber(number) }
                buildJsonObject {
                    put("success", res.success)
                    put("message", res.message)
                } to res.message
            }

            "draft_sms" -> {
                val number = str("phoneNumber")
                val msg = str("message")
                val res = withContext(Dispatchers.Main) { phoneController.draftSms(number, msg) }
                buildJsonObject {
                    put("success", res.success)
                    put("message", res.message)
                } to res.message
            }

            "web_search" -> {
                val query = str("query")
                val res = withContext(Dispatchers.Main) { phoneController.webSearch(query) }
                buildJsonObject {
                    put("success", res.success)
                    put("message", res.message)
                } to res.message
            }

            "control_media" -> {
                val command = str("command")
                val res = withContext(Dispatchers.Main) { phoneController.controlMedia(command) }
                refreshDeviceTelemetry()
                buildJsonObject {
                    put("success", res.success)
                    put("message", res.message)
                } to res.message
            }

            "get_device_status" -> {
                val t = phoneController.getDeviceTelemetry()
                _deviceTelemetry.value = t
                buildJsonObject {
                    put("batteryPercent", t.batteryPercent)
                    put("isCharging", t.isCharging)
                    put("networkStatus", t.networkStatus)
                    put("mediaVolumePercent", t.mediaVolumePercent)
                    put("flashlightOn", t.flashlightOn)
                } to "Read device telemetry (${t.batteryPercent}% battery, ${t.networkStatus})"
            }

            "get_youtube_channel_stats" -> {
                val res = youtubeRepository.refreshChannelAndVideos()
                res.fold(
                    onSuccess = { ch ->
                        buildJsonObject {
                            put("connected", true)
                            put("title", ch.title)
                            put("handle", ch.customUrl)
                            put("subscriberCount", ch.subscriberCount)
                            put("viewCount", ch.viewCount)
                            put("videoCount", ch.videoCount)
                        } to "Fetched YouTube stats for ${ch.title}"
                    },
                    onFailure = { err ->
                        buildJsonObject {
                            put("connected", youtubeRepository.isConnected.value)
                            put("error", err.localizedMessage ?: "YouTube channel not connected.")
                        } to "YouTube channel lookup: ${err.localizedMessage ?: "not connected"}"
                    }
                )
            }

            "list_youtube_videos" -> {
                val maxResults = intVal("maxResults", 10)
                val res = youtubeRepository.listVideos(maxResults)
                res.fold(
                    onSuccess = { list ->
                        buildJsonObject {
                            put("connected", true)
                            put("videos", buildJsonArray {
                                list.forEach { v ->
                                    add(buildJsonObject {
                                        put("videoId", v.id)
                                        put("title", v.title)
                                        put("viewCount", v.viewCount)
                                        put("likeCount", v.likeCount)
                                        put("commentCount", v.commentCount)
                                        put("privacyStatus", v.privacyStatus)
                                        put("publishedAt", v.publishedAt)
                                    })
                                }
                            })
                        } to "Listed ${list.size} YouTube videos"
                    },
                    onFailure = { err ->
                        buildJsonObject {
                            put("connected", youtubeRepository.isConnected.value)
                            put("error", err.localizedMessage ?: "YouTube channel not connected.")
                        } to "YouTube video list failed: ${err.localizedMessage}"
                    }
                )
            }

            "update_youtube_video" -> {
                val videoId = str("videoId")
                val title = str("title").takeIf { it.isNotBlank() }
                val desc = args["description"]?.jsonPrimitive?.contentOrNull
                val privacy = str("privacyStatus").takeIf { it.isNotBlank() }
                val res = youtubeRepository.updateVideoMetadata(videoId, title, desc, privacy)
                res.fold(
                    onSuccess = { updated ->
                        buildJsonObject {
                            put("success", true)
                            put("videoId", updated.id)
                            put("title", updated.title)
                            put("privacyStatus", updated.privacyStatus)
                        } to "Updated YouTube video \"${updated.title}\""
                    },
                    onFailure = { err ->
                        buildJsonObject {
                            put("success", false)
                            put("error", err.localizedMessage ?: "Update failed.")
                        } to "YouTube video update failed: ${err.localizedMessage}"
                    }
                )
            }

            "get_youtube_comments" -> {
                val videoId = str("videoId")
                val res = youtubeRepository.fetchComments(videoId)
                res.fold(
                    onSuccess = { comments ->
                        buildJsonObject {
                            put("comments", buildJsonArray {
                                comments.forEach { c ->
                                    add(buildJsonObject {
                                        put("commentId", c.id)
                                        put("author", c.authorName)
                                        put("text", c.text)
                                        put("likeCount", c.likeCount)
                                    })
                                }
                            })
                        } to "Fetched ${comments.size} YouTube comments"
                    },
                    onFailure = { err ->
                        buildJsonObject {
                            put("error", err.localizedMessage ?: "Failed to load comments.")
                        } to "YouTube comments error: ${err.localizedMessage}"
                    }
                )
            }

            "reply_youtube_comment" -> {
                val parentId = str("parentCommentId")
                val replyText = str("replyText")
                val res = youtubeRepository.replyToComment(parentId, replyText)
                res.fold(
                    onSuccess = {
                        buildJsonObject {
                            put("success", true)
                            put("message", "Reply posted successfully.")
                        } to "Posted YouTube comment reply"
                    },
                    onFailure = { err ->
                        buildJsonObject {
                            put("success", false)
                            put("error", err.localizedMessage ?: "Failed to reply.")
                        } to "YouTube reply failed: ${err.localizedMessage}"
                    }
                )
            }

            else -> buildJsonObject {
                put("error", "Unknown tool: ${call.name}")
            } to "Unknown tool: ${call.name}"
        }
    }

    fun executeProtocol(protocolType: ProtocolType, targetInput: String) {
        val cleanInput = targetInput.trim()
        val imageBitmap = _attachedProtocolBitmap.value
        if (cleanInput.isEmpty() && imageBitmap == null) return
        if (_protocolUiState.value is ProtocolUiState.Loading) return

        val effectiveInput = cleanInput.ifBlank { "Analyze attached visual target." }
        _attachedProtocolBitmap.value = null

        viewModelScope.launch {
            _protocolUiState.value = ProtocolUiState.Loading
            try {
                val result = aiEngine.executeTacticalProtocol(
                    protocolType = protocolType,
                    targetScenario = effectiveInput,
                    attachedImage = imageBitmap
                )
                val insertedId = repository.saveProtocolReport(
                    protocolType = protocolType.label,
                    targetInput = effectiveInput,
                    result = result
                )
                _lastModelUsed.value = result.modelUsed
                _lastLatencyMs.value = result.latencyMs

                val savedEntity = ProtocolReportEntity(
                    id = insertedId,
                    protocolType = protocolType.label,
                    targetInput = effectiveInput,
                    codename = result.codename,
                    threatLevel = result.threatLevel,
                    confidenceScore = result.confidenceScore,
                    executiveSummary = result.executiveSummary,
                    vectorsJson = org.json.JSONArray().apply {
                        result.strategicVectors.forEach { v ->
                            put(org.json.JSONObject().apply {
                                put("title", v.title)
                                put("priority", v.priority)
                                put("analysis", v.analysis)
                            })
                        }
                    }.toString(),
                    countermeasuresJson = org.json.JSONArray().apply {
                        result.countermeasures.forEach { put(it) }
                    }.toString(),
                    modelUsed = result.modelUsed,
                    latencyMs = result.latencyMs
                )
                _protocolUiState.value = ProtocolUiState.Success(savedEntity)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Protocol execution timed out after fallback", e)
                _protocolUiState.value = ProtocolUiState.Error(
                    "Protocol synthesis timed out. Please retry."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Protocol execution failed", e)
                _protocolUiState.value = ProtocolUiState.Error(
                    e.localizedMessage ?: "Protocol generation failed."
                )
            }
        }
    }

    fun selectArchivedReport(report: ProtocolReportEntity) {
        _protocolUiState.value = ProtocolUiState.Success(report)
    }

    fun deleteArchivedReport(id: Long) {
        viewModelScope.launch {
            val current = _protocolUiState.value
            if (current is ProtocolUiState.Success && current.report.id == id) {
                _protocolUiState.value = ProtocolUiState.Idle
            }
            repository.deleteProtocolReport(id)
        }
    }

    fun speakText(text: String) {
        voiceSynthesizer.speak(text)
    }

    fun stopSpeaking() {
        voiceSynthesizer.stop()
    }

    fun setAutoSpeak(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setAutoSpeak(enabled) }
    }

    fun setVoicePitch(pitch: Float) {
        voiceSynthesizer.updatePitch(pitch)
        viewModelScope.launch { settingsRepository.setVoicePitch(pitch) }
    }

    fun setDefaultPersona(persona: UltronPersona) {
        viewModelScope.launch { settingsRepository.setDefaultPersona(persona.id) }
    }

    fun setShowHudGrid(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setShowHudGrid(enabled) }
    }

    fun setDarkTheme(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setDarkTheme(enabled) }
    }

    fun purgeLocalMemory() {
        viewModelScope.launch {
            voiceSynthesizer.stop()
            _activeSessionId.value = null
            _chatStreamState.value = ChatStreamState.Idle
            _protocolUiState.value = ProtocolUiState.Idle
            repository.purgeAllMemory()
        }
    }

    private suspend fun decodeScaledBitmap(uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = getApplication<Application>().contentResolver
            val rawBitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(resolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val maxDim = max(info.size.width, info.size.height)
                    if (maxDim > MAX_IMAGE_EDGE_PX) {
                        val sample = max(1, (maxDim.toFloat() / MAX_IMAGE_EDGE_PX).roundToInt())
                        decoder.setTargetSampleSize(sample)
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                MediaStore.Images.Media.getBitmap(resolver, uri)
            }
            val maxDim = max(rawBitmap.width, rawBitmap.height)
            if (maxDim > MAX_IMAGE_EDGE_PX) {
                val scale = MAX_IMAGE_EDGE_PX.toFloat() / maxDim
                val w = (rawBitmap.width * scale).roundToInt().coerceAtLeast(1)
                val h = (rawBitmap.height * scale).roundToInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(rawBitmap, w, h, true)
            } else {
                rawBitmap
            }
        }.onFailure {
            Log.e(TAG, "Failed to decode attached image", it)
        }.getOrNull()
    }

    override fun onCleared() {
        super.onCleared()
        voiceSynthesizer.shutdown()
        phoneController.release()
    }
}
