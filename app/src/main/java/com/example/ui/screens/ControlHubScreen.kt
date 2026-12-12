package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Comment
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircleFilled
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.device.DeviceActionResult
import com.example.device.DeviceTelemetry
import com.example.device.PhoneActionController
import com.example.ui.components.tacticalCornerBrackets
import com.example.youtube.YouTubeChannelInfo
import com.example.youtube.YouTubeCommentItem
import com.example.youtube.YouTubeRepository
import com.example.youtube.YouTubeVideoItem
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import java.text.NumberFormat
import java.util.Locale

@Composable
fun ControlHubScreen(
    telemetry: DeviceTelemetry,
    isFlashlightOn: Boolean,
    phoneController: PhoneActionController,
    isYouTubeConnected: Boolean,
    youtubeChannel: YouTubeChannelInfo?,
    youtubeVideos: List<YouTubeVideoItem>,
    isYouTubeLoading: Boolean,
    youtubeError: String?,
    selectedVideoComments: List<YouTubeCommentItem>,
    isCommentsLoading: Boolean,
    onRefreshTelemetry: () -> Unit,
    onToggleFlashlight: () -> DeviceActionResult,
    onRunQuickAction: (() -> DeviceActionResult) -> DeviceActionResult,
    onYouTubeTokenGranted: (String) -> Unit,
    onYouTubeAuthError: (String) -> Unit,
    onRefreshYouTube: () -> Unit,
    onDisconnectYouTube: () -> Unit,
    onUpdateVideo: (String, String, String, String, (Result<YouTubeVideoItem>) -> Unit) -> Unit,
    onLoadComments: (String, (String) -> Unit) -> Unit,
    onReplyComment: (String, String, (Result<Unit>) -> Unit) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }

    var editingVideo by remember { mutableStateOf<YouTubeVideoItem?>(null) }
    var commentsTargetVideo by remember { mutableStateOf<YouTubeVideoItem?>(null) }

    LaunchedEffect(Unit) {
        onRefreshTelemetry()
    }

    val authLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { activityResult ->
        val act = activity ?: return@rememberLauncherForActivityResult
        if (activityResult.resultCode == Activity.RESULT_OK && activityResult.data != null) {
            try {
                val authResult = Identity.getAuthorizationClient(act)
                    .getAuthorizationResultFromIntent(activityResult.data)
                val token = authResult.accessToken
                if (!token.isNullOrBlank()) {
                    onYouTubeTokenGranted(token)
                } else {
                    onYouTubeAuthError("YouTube authorization returned an empty token.")
                }
            } catch (e: ApiException) {
                onYouTubeAuthError("YouTube authorization failed (${e.statusCode}): ${e.localizedMessage ?: "cancelled"}")
            }
        } else {
            onYouTubeAuthError("YouTube authorization was cancelled.")
        }
    }

    fun launchYouTubeOAuth() {
        val act = activity
        if (act == null) {
            onYouTubeAuthError("Unable to resolve host activity for OAuth.")
            return
        }
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(YouTubeRepository.REQUIRED_SCOPES)
            .build()
        Identity.getAuthorizationClient(act)
            .authorize(request)
            .addOnSuccessListener { result ->
                if (result.hasResolution()) {
                    val pendingIntent = result.pendingIntent
                    if (pendingIntent != null) {
                        authLauncher.launch(
                            IntentSenderRequest.Builder(pendingIntent.intentSender).build()
                        )
                    } else {
                        onYouTubeAuthError("OAuth consent resolution unavailable.")
                    }
                } else {
                    val token = result.accessToken
                    if (!token.isNullOrBlank()) {
                        onYouTubeTokenGranted(token)
                    } else {
                        onYouTubeAuthError("No access token received from Google Play services.")
                    }
                }
            }
            .addOnFailureListener { e ->
                onYouTubeAuthError(e.localizedMessage ?: "YouTube OAuth setup failed.")
            }
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier.fillMaxSize()
    ) {
        item {
            Column {
                Text(
                    text = stringResource(R.string.ctrl_title),
                    style = MaterialTheme.typography.headlineSmall
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.ctrl_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // PHONE COMMAND MATRIX
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.ctrl_phone_section),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                IconButton(
                    onClick = onRefreshTelemetry,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("refresh_telemetry_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Refresh telemetry",
                        tint = MaterialTheme.colorScheme.tertiary
                    )
                }
            }
        }

        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                TelemetryPill(
                    label = "BATTERY",
                    value = "${telemetry.batteryPercent}%${if (telemetry.isCharging) "+" else ""}",
                    modifier = Modifier.weight(1f)
                )
                TelemetryPill(
                    label = "NETWORK",
                    value = telemetry.networkStatus.uppercase(),
                    modifier = Modifier.weight(1f)
                )
                TelemetryPill(
                    label = "VOLUME",
                    value = "${telemetry.mediaVolumePercent}%",
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .tacticalCornerBrackets(MaterialTheme.colorScheme.primary.copy(alpha = 0.65f))
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(14.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        DeviceQuickActionButton(
                            icon = if (isFlashlightOn) Icons.Default.FlashlightOn else Icons.Default.FlashlightOff,
                            label = if (isFlashlightOn) "Torch ON" else "Torch OFF",
                            highlighted = isFlashlightOn,
                            onClick = { onShowMessage(onToggleFlashlight().message) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("quick_flashlight_button")
                        )
                        DeviceQuickActionButton(
                            icon = Icons.Default.Timer,
                            label = "5m Timer",
                            highlighted = false,
                            onClick = {
                                val res = onRunQuickAction { phoneController.setTimer(300, "Ultron Timer") }
                                onShowMessage(res.message)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("quick_timer_button")
                        )
                        DeviceQuickActionButton(
                            icon = Icons.Default.Wifi,
                            label = "Wi-Fi",
                            highlighted = false,
                            onClick = {
                                val res = onRunQuickAction { phoneController.openSettings("wifi") }
                                onShowMessage(res.message)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("quick_wifi_button")
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        DeviceQuickActionButton(
                            icon = Icons.Default.PlayArrow,
                            label = "Play/Pause",
                            highlighted = false,
                            onClick = {
                                val res = onRunQuickAction { phoneController.controlMedia("play_pause") }
                                onShowMessage(res.message)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("quick_media_play_button")
                        )
                        DeviceQuickActionButton(
                            icon = Icons.AutoMirrored.Filled.VolumeDown,
                            label = "Vol -",
                            highlighted = false,
                            onClick = {
                                val res = onRunQuickAction { phoneController.controlMedia("volume_down") }
                                onShowMessage(res.message)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("quick_vol_down_button")
                        )
                        DeviceQuickActionButton(
                            icon = Icons.AutoMirrored.Filled.VolumeUp,
                            label = "Vol +",
                            highlighted = false,
                            onClick = {
                                val res = onRunQuickAction { phoneController.controlMedia("volume_up") }
                                onShowMessage(res.message)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("quick_vol_up_button")
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        DeviceQuickActionButton(
                            icon = Icons.Default.PlayCircleFilled,
                            label = "YouTube App",
                            highlighted = false,
                            onClick = {
                                val res = onRunQuickAction { phoneController.openApp("YouTube") }
                                onShowMessage(res.message)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("quick_open_youtube_button")
                        )
                        DeviceQuickActionButton(
                            icon = Icons.Default.CameraAlt,
                            label = "Camera",
                            highlighted = false,
                            onClick = {
                                val res = onRunQuickAction { phoneController.openApp("Camera") }
                                onShowMessage(res.message)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("quick_open_camera_button")
                        )
                        DeviceQuickActionButton(
                            icon = Icons.Default.Phone,
                            label = "Dialer",
                            highlighted = false,
                            onClick = {
                                val res = onRunQuickAction { phoneController.openApp("Phone") }
                                onShowMessage(res.message)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("quick_open_dialer_button")
                        )
                    }
                }
            }
        }

        // YOUTUBE CHANNEL UPLINK
        item {
            Text(
                text = stringResource(R.string.ctrl_youtube_section),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 6.dp)
            )
        }

        if (youtubeError != null) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = youtubeError,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        if (!isYouTubeConnected) {
            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "YouTube Channel Offline",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.ctrl_youtube_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(14.dp))
                        Button(
                            onClick = { launchYouTubeOAuth() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("connect_youtube_button")
                        ) {
                            Icon(Icons.Default.PlayCircleFilled, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.ctrl_connect_youtube),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }
        } else {
            if (isYouTubeLoading) {
                item {
                    LinearProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            youtubeChannel?.let { ch ->
                item {
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .tacticalCornerBrackets(MaterialTheme.colorScheme.primary)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (ch.thumbnailUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = ch.thumbnailUrl,
                                        contentDescription = ch.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(52.dp)
                                            .clip(CircleShape)
                                            .border(1.dp, MaterialTheme.colorScheme.primary, CircleShape)
                                    )
                                    Spacer(Modifier.width(12.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = ch.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (ch.customUrl.isNotBlank()) {
                                        Text(
                                            text = ch.customUrl,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.tertiary
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = onRefreshYouTube,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("refresh_youtube_button")
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = "Refresh channel")
                                }
                                IconButton(
                                    onClick = onDisconnectYouTube,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("disconnect_youtube_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.LinkOff,
                                        contentDescription = stringResource(R.string.ctrl_disconnect_youtube),
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }

                            Spacer(Modifier.height(12.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                TelemetryPill(
                                    label = "SUBSCRIBERS",
                                    value = formatCompact(ch.subscriberCount),
                                    modifier = Modifier.weight(1f)
                                )
                                TelemetryPill(
                                    label = "VIEWS",
                                    value = formatCompact(ch.viewCount),
                                    modifier = Modifier.weight(1f)
                                )
                                TelemetryPill(
                                    label = "VIDEOS",
                                    value = formatCompact(ch.videoCount),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }

            items(youtubeVideos, key = { it.id }) { video ->
                YouTubeVideoCard(
                    video = video,
                    onEdit = { editingVideo = video },
                    onComments = {
                        commentsTargetVideo = video
                        onLoadComments(video.id) { err -> onShowMessage(err) }
                    },
                    onOpen = {
                        val res = phoneController.openUrl("https://www.youtube.com/watch?v=${video.id}")
                        if (!res.success) onShowMessage(res.message)
                    }
                )
            }
        }
    }

    editingVideo?.let { target ->
        EditYouTubeVideoDialog(
            video = target,
            onDismiss = { editingVideo = null },
            onSave = { newTitle, newDesc, newPrivacy ->
                onUpdateVideo(target.id, newTitle, newDesc, newPrivacy) { result ->
                    result.onSuccess {
                        editingVideo = null
                        onShowMessage("Updated \"${it.title}\".")
                    }.onFailure { err ->
                        onShowMessage(err.localizedMessage ?: "Failed to update video.")
                    }
                }
            }
        )
    }

    commentsTargetVideo?.let { target ->
        YouTubeCommentsDialog(
            video = target,
            comments = selectedVideoComments,
            isLoading = isCommentsLoading,
            onDismiss = { commentsTargetVideo = null },
            onSendReply = { commentId, replyText ->
                onReplyComment(commentId, replyText) { res ->
                    res.onSuccess {
                        onShowMessage("Reply posted.")
                        onLoadComments(target.id) { }
                    }.onFailure { err ->
                        onShowMessage(err.localizedMessage ?: "Failed to post reply.")
                    }
                }
            }
        )
    }
}

@Composable
private fun TelemetryPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.tertiary,
                maxLines = 1
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun DeviceQuickActionButton(
    icon: ImageVector,
    label: String,
    highlighted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (highlighted) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
        },
        border = BorderStroke(
            1.dp,
            if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier
            .height(66.dp)
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun YouTubeVideoCard(
    video: YouTubeVideoItem,
    onEdit: () -> Unit,
    onComments: () -> Unit,
    onOpen: () -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                if (video.thumbnailUrl.isNotBlank()) {
                    AsyncImage(
                        model = video.thumbnailUrl,
                        contentDescription = video.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .width(116.dp)
                            .height(66.dp)
                            .clip(MaterialTheme.shapes.small)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    )
                    Spacer(Modifier.width(12.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = video.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "${formatCompact(video.viewCount)} views · ${formatCompact(video.likeCount)} likes · ${video.privacyStatus.uppercase()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = onEdit,
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .testTag("edit_yt_video_${video.id}")
                ) {
                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Edit", style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = onComments,
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .testTag("comments_yt_video_${video.id}")
                ) {
                    Icon(Icons.Default.Comment, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Comments", style = MaterialTheme.typography.labelMedium)
                }
                IconButton(
                    onClick = onOpen,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("open_yt_video_${video.id}")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = "Watch on YouTube"
                    )
                }
            }
        }
    }
}

@Composable
private fun EditYouTubeVideoDialog(
    video: YouTubeVideoItem,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit
) {
    var title by remember(video.id) { mutableStateOf(video.title) }
    var description by remember(video.id) { mutableStateOf(video.description) }
    var privacy by remember(video.id) { mutableStateOf(video.privacyStatus.lowercase()) }
    var saving by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("Edit Video Metadata") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("public", "unlisted", "private").forEach { option ->
                        FilterChip(
                            selected = privacy == option,
                            onClick = { privacy = option },
                            label = { Text(option.uppercase(), style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !saving && title.isNotBlank(),
                onClick = {
                    saving = true
                    onSave(title, description, privacy)
                }
            ) {
                Text(if (saving) "Saving…" else stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
private fun YouTubeCommentsDialog(
    video: YouTubeVideoItem,
    comments: List<YouTubeCommentItem>,
    isLoading: Boolean,
    onDismiss: () -> Unit,
    onSendReply: (String, String) -> Unit
) {
    var replyTargetId by remember { mutableStateOf<String?>(null) }
    var replyText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Comments · ${video.title}",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (isLoading) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp)
                    ) {
                        CircularProgressIndicator()
                    }
                } else if (comments.isEmpty()) {
                    Text(
                        text = "No comments found on this video.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.height(260.dp)
                    ) {
                        items(comments, key = { it.id }) { comment ->
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(
                                        text = comment.authorName,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = comment.text,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    TextButton(
                                        onClick = { replyTargetId = comment.id }
                                    ) {
                                        Text("Reply")
                                    }
                                    if (replyTargetId == comment.id) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            OutlinedTextField(
                                                value = replyText,
                                                onValueChange = { replyText = it },
                                                placeholder = { Text("Write reply…") },
                                                singleLine = true,
                                                modifier = Modifier.weight(1f)
                                            )
                                            TextButton(
                                                enabled = replyText.isNotBlank(),
                                                onClick = {
                                                    val toSend = replyText
                                                    replyText = ""
                                                    replyTargetId = null
                                                    onSendReply(comment.id, toSend)
                                                }
                                            ) {
                                                Text("Post")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

private fun formatCompact(count: Long): String = when {
    count >= 1_000_000_000L -> String.format(Locale.US, "%.1fB", count / 1_000_000_000.0)
    count >= 1_000_000L -> String.format(Locale.US, "%.1fM", count / 1_000_000.0)
    count >= 1_000L -> String.format(Locale.US, "%.1fK", count / 1_000.0)
    else -> NumberFormat.getIntegerInstance(Locale.US).format(count)
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
