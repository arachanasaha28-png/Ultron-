package com.example.youtube

import android.util.Log
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

private const val TAG = "YouTubeRepository"
private const val YT_BASE = "https://www.googleapis.com/youtube/v3"

data class YouTubeChannelInfo(
    val id: String,
    val title: String,
    val customUrl: String,
    val description: String,
    val thumbnailUrl: String,
    val subscriberCount: Long,
    val viewCount: Long,
    val videoCount: Long,
    val uploadsPlaylistId: String
)

data class YouTubeVideoItem(
    val id: String,
    val title: String,
    val description: String,
    val thumbnailUrl: String,
    val publishedAt: String,
    val viewCount: Long,
    val likeCount: Long,
    val commentCount: Long,
    val privacyStatus: String
)

data class YouTubeCommentItem(
    val id: String,
    val authorName: String,
    val authorAvatarUrl: String,
    val text: String,
    val likeCount: Long,
    val publishedAt: String
)

class YouTubeRepository {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private var accessToken: String? = null

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _channelInfo = MutableStateFlow<YouTubeChannelInfo?>(null)
    val channelInfo: StateFlow<YouTubeChannelInfo?> = _channelInfo.asStateFlow()

    private val _videos = MutableStateFlow<List<YouTubeVideoItem>>(emptyList())
    val videos: StateFlow<List<YouTubeVideoItem>> = _videos.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    suspend fun onAccessTokenGranted(token: String) {
        accessToken = token
        _isConnected.value = true
        _errorMessage.value = null
        refreshChannelAndVideos()
    }

    fun reportAuthError(message: String) {
        _errorMessage.value = message
    }

    fun disconnect() {
        accessToken = null
        _isConnected.value = false
        _channelInfo.value = null
        _videos.value = emptyList()
        _errorMessage.value = null
    }

    suspend fun refreshChannelAndVideos(): Result<YouTubeChannelInfo> = withContext(Dispatchers.IO) {
        val token = accessToken
            ?: return@withContext Result.failure(IllegalStateException("YouTube account is not connected."))
        _isLoading.value = true
        _errorMessage.value = null
        try {
            val channelJson = executeGet(
                token = token,
                url = "$YT_BASE/channels?part=snippet,statistics,contentDetails&mine=true"
            )
            val items = channelJson.optJSONArray("items")
            if (items == null || items.length() == 0) {
                throw IllegalStateException("No YouTube channel found on this Google account.")
            }
            val ch = items.getJSONObject(0)
            val snippet = ch.optJSONObject("snippet") ?: JSONObject()
            val stats = ch.optJSONObject("statistics") ?: JSONObject()
            val contentDetails = ch.optJSONObject("contentDetails") ?: JSONObject()
            val relatedPlaylists = contentDetails.optJSONObject("relatedPlaylists") ?: JSONObject()
            val thumbs = snippet.optJSONObject("thumbnails") ?: JSONObject()
            val thumbUrl = thumbs.optJSONObject("high")?.optString("url")
                ?: thumbs.optJSONObject("medium")?.optString("url")
                ?: thumbs.optJSONObject("default")?.optString("url")
                ?: ""

            val channel = YouTubeChannelInfo(
                id = ch.getString("id"),
                title = snippet.optString("title", "My YouTube Channel"),
                customUrl = snippet.optString("customUrl", ""),
                description = snippet.optString("description", ""),
                thumbnailUrl = thumbUrl,
                subscriberCount = stats.optString("subscriberCount", "0").toLongOrNull() ?: 0L,
                viewCount = stats.optString("viewCount", "0").toLongOrNull() ?: 0L,
                videoCount = stats.optString("videoCount", "0").toLongOrNull() ?: 0L,
                uploadsPlaylistId = relatedPlaylists.optString("uploads", "")
            )
            _channelInfo.value = channel

            val loadedVideos = if (channel.uploadsPlaylistId.isNotBlank()) {
                fetchVideosInternal(token, channel.uploadsPlaylistId, maxResults = 15)
            } else {
                emptyList()
            }
            _videos.value = loadedVideos
            Result.success(channel)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load YouTube channel", e)
            val msg = e.localizedMessage ?: "Failed to load YouTube channel."
            _errorMessage.value = msg
            Result.failure(e)
        } finally {
            _isLoading.value = false
        }
    }

    suspend fun listVideos(maxResults: Int = 10): Result<List<YouTubeVideoItem>> =
        withContext(Dispatchers.IO) {
            val token = accessToken
                ?: return@withContext Result.failure(IllegalStateException("YouTube account is not connected."))
            val channel = _channelInfo.value ?: refreshChannelAndVideos().getOrElse {
                return@withContext Result.failure(it)
            }
            if (channel.uploadsPlaylistId.isBlank()) {
                return@withContext Result.success(emptyList())
            }
            return@withContext runCatching {
                val items = fetchVideosInternal(token, channel.uploadsPlaylistId, maxResults.coerceIn(1, 25))
                _videos.value = items
                items
            }
        }

    suspend fun updateVideoMetadata(
        videoId: String,
        newTitle: String?,
        newDescription: String?,
        newPrivacyStatus: String?
    ): Result<YouTubeVideoItem> = withContext(Dispatchers.IO) {
        val token = accessToken
            ?: return@withContext Result.failure(IllegalStateException("YouTube account is not connected."))
        try {
            val encodedId = URLEncoder.encode(videoId, "UTF-8")
            val existingRes = executeGet(
                token = token,
                url = "$YT_BASE/videos?part=snippet,status,statistics&id=$encodedId"
            )
            val items = existingRes.optJSONArray("items")
            if (items == null || items.length() == 0) {
                throw IllegalStateException("Video $videoId not found on your channel.")
            }
            val currentObj = items.getJSONObject(0)
            val currentSnippet = currentObj.getJSONObject("snippet")
            val currentStatus = currentObj.optJSONObject("status") ?: JSONObject()

            val updatedTitle = newTitle?.takeIf { it.isNotBlank() } ?: currentSnippet.optString("title")
            val updatedDesc = newDescription ?: currentSnippet.optString("description")
            val categoryId = currentSnippet.optString("categoryId", "22")
            val updatedPrivacy = newPrivacyStatus
                ?.lowercase()
                ?.takeIf { it in setOf("public", "unlisted", "private") }
                ?: currentStatus.optString("privacyStatus", "private")

            val payload = JSONObject().apply {
                put("id", videoId)
                put("snippet", JSONObject().apply {
                    put("title", updatedTitle)
                    put("description", updatedDesc)
                    put("categoryId", categoryId)
                    currentSnippet.optJSONArray("tags")?.let { put("tags", it) }
                })
                put("status", JSONObject().apply {
                    put("privacyStatus", updatedPrivacy)
                })
            }

            val updatedJson = executePut(
                token = token,
                url = "$YT_BASE/videos?part=snippet,status",
                body = payload
            )
            val updatedItem = parseVideoObject(
                updatedJson.apply {
                    if (!has("statistics") && currentObj.has("statistics")) {
                        put("statistics", currentObj.getJSONObject("statistics"))
                    }
                }
            )
            _videos.value = _videos.value.map { if (it.id == updatedItem.id) updatedItem else it }
            Result.success(updatedItem)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to update YouTube video", e)
            Result.failure(e)
        }
    }

    suspend fun fetchComments(videoId: String): Result<List<YouTubeCommentItem>> =
        withContext(Dispatchers.IO) {
            val token = accessToken
                ?: return@withContext Result.failure(IllegalStateException("YouTube account is not connected."))
            runCatching {
                val encodedId = URLEncoder.encode(videoId, "UTF-8")
                val json = executeGet(
                    token = token,
                    url = "$YT_BASE/commentThreads?part=snippet&videoId=$encodedId&maxResults=15&order=relevance"
                )
                val items = json.optJSONArray("items") ?: JSONArray()
                buildList {
                    for (i in 0 until items.length()) {
                        val thread = items.optJSONObject(i) ?: continue
                        val topComment = thread.optJSONObject("snippet")
                            ?.optJSONObject("topLevelComment") ?: continue
                        val cSnippet = topComment.optJSONObject("snippet") ?: continue
                        add(
                            YouTubeCommentItem(
                                id = topComment.getString("id"),
                                authorName = cSnippet.optString("authorDisplayName", "Viewer"),
                                authorAvatarUrl = cSnippet.optString("authorProfileImageUrl", ""),
                                text = cSnippet.optString("textDisplay", ""),
                                likeCount = cSnippet.optLong("likeCount", 0L),
                                publishedAt = cSnippet.optString("publishedAt", "")
                            )
                        )
                    }
                }
            }
        }

    suspend fun replyToComment(parentCommentId: String, replyText: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val token = accessToken
                ?: return@withContext Result.failure(IllegalStateException("YouTube account is not connected."))
            if (replyText.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Reply text cannot be blank."))
            }
            runCatching {
                val payload = JSONObject().apply {
                    put("snippet", JSONObject().apply {
                        put("parentId", parentCommentId)
                        put("textOriginal", replyText.trim())
                    })
                }
                executePost(
                    token = token,
                    url = "$YT_BASE/comments?part=snippet",
                    body = payload
                )
                Unit
            }
        }

    private fun fetchVideosInternal(
        token: String,
        uploadsPlaylistId: String,
        maxResults: Int
    ): List<YouTubeVideoItem> {
        val encodedPlaylist = URLEncoder.encode(uploadsPlaylistId, "UTF-8")
        val playlistJson = executeGet(
            token = token,
            url = "$YT_BASE/playlistItems?part=contentDetails&playlistId=$encodedPlaylist&maxResults=$maxResults"
        )
        val pItems = playlistJson.optJSONArray("items") ?: return emptyList()
        val videoIds = buildList {
            for (i in 0 until pItems.length()) {
                val vid = pItems.optJSONObject(i)
                    ?.optJSONObject("contentDetails")
                    ?.optString("videoId")
                if (!vid.isNullOrBlank()) add(vid)
            }
        }
        if (videoIds.isEmpty()) return emptyList()

        val idsParam = URLEncoder.encode(videoIds.joinToString(","), "UTF-8")
        val videosJson = executeGet(
            token = token,
            url = "$YT_BASE/videos?part=snippet,statistics,status&id=$idsParam"
        )
        val vItems = videosJson.optJSONArray("items") ?: return emptyList()
        return buildList {
            for (i in 0 until vItems.length()) {
                val obj = vItems.optJSONObject(i) ?: continue
                add(parseVideoObject(obj))
            }
        }
    }

    private fun parseVideoObject(obj: JSONObject): YouTubeVideoItem {
        val snippet = obj.optJSONObject("snippet") ?: JSONObject()
        val stats = obj.optJSONObject("statistics") ?: JSONObject()
        val status = obj.optJSONObject("status") ?: JSONObject()
        val thumbs = snippet.optJSONObject("thumbnails") ?: JSONObject()
        val thumbUrl = thumbs.optJSONObject("high")?.optString("url")
            ?: thumbs.optJSONObject("medium")?.optString("url")
            ?: thumbs.optJSONObject("default")?.optString("url")
            ?: ""

        return YouTubeVideoItem(
            id = obj.getString("id"),
            title = snippet.optString("title", "Untitled Video"),
            description = snippet.optString("description", ""),
            thumbnailUrl = thumbUrl,
            publishedAt = snippet.optString("publishedAt", ""),
            viewCount = stats.optString("viewCount", "0").toLongOrNull() ?: 0L,
            likeCount = stats.optString("likeCount", "0").toLongOrNull() ?: 0L,
            commentCount = stats.optString("commentCount", "0").toLongOrNull() ?: 0L,
            privacyStatus = status.optString("privacyStatus", "private")
        )
    }

    private fun executeGet(token: String, url: String): JSONObject {
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .get()
            .build()
        return executeRequest(req)
    }

    private fun executePut(token: String, url: String, body: JSONObject): JSONObject {
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .put(body.toString().toRequestBody(jsonMediaType))
            .build()
        return executeRequest(req)
    }

    private fun executePost(token: String, url: String, body: JSONObject): JSONObject {
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .post(body.toString().toRequestBody(jsonMediaType))
            .build()
        return executeRequest(req)
    }

    private fun executeRequest(req: Request): JSONObject {
        httpClient.newCall(req).execute().use { resp ->
            val rawBody = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val errMsg = runCatching {
                    JSONObject(rawBody).optJSONObject("error")?.optString("message")
                }.getOrNull()?.takeIf { it.isNotBlank() }
                    ?: "YouTube API error (${resp.code})"
                if (resp.code == 401) {
                    accessToken = null
                    _isConnected.value = false
                }
                throw IllegalStateException(errMsg)
            }
            return if (rawBody.isBlank()) JSONObject() else JSONObject(rawBody)
        }
    }

    companion object {
        val REQUIRED_SCOPES: List<Scope> = listOf(
            Scope("https://www.googleapis.com/auth/youtube.readonly"),
            Scope("https://www.googleapis.com/auth/youtube.force-ssl")
        )
    }
}
