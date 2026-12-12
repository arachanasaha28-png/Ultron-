package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.SettingsRemote
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.ui.components.UltronHudBackdrop
import com.example.ui.screens.CommandScreen
import com.example.ui.screens.ControlHubScreen
import com.example.ui.screens.CoreScreen
import com.example.ui.screens.ProtocolsScreen
import com.example.ui.theme.UltronTheme
import kotlinx.coroutines.launch

enum class UltronDestination(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    COMMAND(
        labelRes = R.string.nav_command,
        selectedIcon = Icons.Filled.Terminal,
        unselectedIcon = Icons.Outlined.Terminal,
        testTag = "nav_tab_command"
    ),
    CONTROL(
        labelRes = R.string.nav_control,
        selectedIcon = Icons.Filled.SettingsRemote,
        unselectedIcon = Icons.Outlined.SettingsRemote,
        testTag = "nav_tab_control"
    ),
    PROTOCOLS(
        labelRes = R.string.nav_protocols,
        selectedIcon = Icons.Filled.Radar,
        unselectedIcon = Icons.Outlined.Radar,
        testTag = "nav_tab_protocols"
    ),
    CORE(
        labelRes = R.string.nav_core,
        selectedIcon = Icons.Filled.Memory,
        unselectedIcon = Icons.Outlined.Memory,
        testTag = "nav_tab_core"
    )
}

@Composable
fun UltronApp(viewModel: UltronViewModel = viewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val sessions by viewModel.sessions.collectAsStateWithLifecycle()
    val activeSessionId by viewModel.activeSessionId.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val activePersona by viewModel.activePersona.collectAsStateWithLifecycle()
    val streamState by viewModel.chatStreamState.collectAsStateWithLifecycle()
    val attachedChatBitmap by viewModel.attachedChatBitmap.collectAsStateWithLifecycle()
    val protocolUiState by viewModel.protocolUiState.collectAsStateWithLifecycle()
    val protocolReports by viewModel.protocolReports.collectAsStateWithLifecycle()
    val attachedProtocolBitmap by viewModel.attachedProtocolBitmap.collectAsStateWithLifecycle()
    val isSpeaking by viewModel.isSpeaking.collectAsStateWithLifecycle()
    val lastModelUsed by viewModel.lastModelUsed.collectAsStateWithLifecycle()
    val lastLatencyMs by viewModel.lastLatencyMs.collectAsStateWithLifecycle()

    val telemetry by viewModel.deviceTelemetry.collectAsStateWithLifecycle()
    val isFlashlightOn by viewModel.isFlashlightOn.collectAsStateWithLifecycle()
    val isYouTubeConnected by viewModel.isYouTubeConnected.collectAsStateWithLifecycle()
    val youtubeChannel by viewModel.youtubeChannel.collectAsStateWithLifecycle()
    val youtubeVideos by viewModel.youtubeVideos.collectAsStateWithLifecycle()
    val isYouTubeLoading by viewModel.isYouTubeLoading.collectAsStateWithLifecycle()
    val youtubeError by viewModel.youtubeError.collectAsStateWithLifecycle()
    val selectedVideoComments by viewModel.selectedVideoComments.collectAsStateWithLifecycle()
    val isCommentsLoading by viewModel.isCommentsLoading.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable { mutableStateOf(UltronDestination.COMMAND) }
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    if (currentTab != UltronDestination.COMMAND) {
        BackHandler {
            currentTab = UltronDestination.COMMAND
        }
    }

    UltronTheme(darkTheme = settings.darkTheme) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavigationRail = maxWidth >= 600.dp

            UltronHudBackdrop(showGrid = settings.showHudGrid) {
                Scaffold(
                    containerColor = Color.Transparent,
                    contentWindowInsets = WindowInsets.safeDrawing,
                    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                    bottomBar = {
                        if (!useNavigationRail) {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                                windowInsets = WindowInsets.navigationBars
                            ) {
                                UltronDestination.entries.forEach { dest ->
                                    val selected = dest == currentTab
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { currentTab = dest },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                contentDescription = stringResource(dest.labelRes)
                                            )
                                        },
                                        label = {
                                            Text(
                                                text = stringResource(dest.labelRes),
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = MaterialTheme.colorScheme.primary,
                                            selectedTextColor = MaterialTheme.colorScheme.primary,
                                            indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                        ),
                                        modifier = Modifier.testTag(dest.testTag)
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        if (useNavigationRail) {
                            NavigationRail(
                                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                                modifier = Modifier.fillMaxHeight()
                            ) {
                                UltronDestination.entries.forEach { dest ->
                                    val selected = dest == currentTab
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { currentTab = dest },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                contentDescription = stringResource(dest.labelRes)
                                            )
                                        },
                                        label = {
                                            Text(
                                                text = stringResource(dest.labelRes),
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        },
                                        colors = NavigationRailItemDefaults.colors(
                                            selectedIconColor = MaterialTheme.colorScheme.primary,
                                            selectedTextColor = MaterialTheme.colorScheme.primary,
                                            indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                        ),
                                        modifier = Modifier.testTag(dest.testTag)
                                    )
                                }
                            }
                        }

                        Box(
                            contentAlignment = Alignment.TopCenter,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .widthIn(max = 840.dp)
                            ) {
                                when (currentTab) {
                                    UltronDestination.COMMAND -> CommandScreen(
                                        activePersona = activePersona,
                                        sessions = sessions,
                                        activeSessionId = activeSessionId,
                                        messages = messages,
                                        streamState = streamState,
                                        attachedBitmap = attachedChatBitmap,
                                        isSpeaking = isSpeaking,
                                        lastModelUsed = lastModelUsed,
                                        onSelectPersona = viewModel::selectPersona,
                                        onNewSession = viewModel::startNewSession,
                                        onOpenSession = viewModel::openSession,
                                        onDeleteSession = viewModel::deleteSession,
                                        onAttachImageUri = viewModel::attachChatImage,
                                        onClearImage = viewModel::clearChatImage,
                                        onSendDirective = viewModel::sendDirective,
                                        onDismissError = viewModel::dismissChatError,
                                        onSpeakText = viewModel::speakText,
                                        onStopSpeaking = viewModel::stopSpeaking,
                                        onShowMessage = { msg ->
                                            coroutineScope.launch {
                                                snackbarHostState.showSnackbar(msg)
                                            }
                                        }
                                    )

                                    UltronDestination.CONTROL -> ControlHubScreen(
                                        telemetry = telemetry,
                                        isFlashlightOn = isFlashlightOn,
                                        phoneController = viewModel.phoneController,
                                        isYouTubeConnected = isYouTubeConnected,
                                        youtubeChannel = youtubeChannel,
                                        youtubeVideos = youtubeVideos,
                                        isYouTubeLoading = isYouTubeLoading,
                                        youtubeError = youtubeError,
                                        selectedVideoComments = selectedVideoComments,
                                        isCommentsLoading = isCommentsLoading,
                                        onRefreshTelemetry = viewModel::refreshDeviceTelemetry,
                                        onToggleFlashlight = viewModel::toggleFlashlight,
                                        onRunQuickAction = viewModel::runQuickPhoneAction,
                                        onYouTubeTokenGranted = viewModel::onYouTubeTokenGranted,
                                        onYouTubeAuthError = viewModel::reportYouTubeAuthError,
                                        onRefreshYouTube = viewModel::refreshYouTube,
                                        onDisconnectYouTube = viewModel::disconnectYouTube,
                                        onUpdateVideo = viewModel::updateYouTubeVideo,
                                        onLoadComments = viewModel::loadCommentsForVideo,
                                        onReplyComment = viewModel::replyToYouTubeComment,
                                        onShowMessage = { msg ->
                                            coroutineScope.launch {
                                                snackbarHostState.showSnackbar(msg)
                                            }
                                        }
                                    )

                                    UltronDestination.PROTOCOLS -> ProtocolsScreen(
                                        protocolUiState = protocolUiState,
                                        archivedReports = protocolReports,
                                        attachedBitmap = attachedProtocolBitmap,
                                        onAttachImageUri = viewModel::attachProtocolImage,
                                        onClearImage = viewModel::clearProtocolImage,
                                        onExecuteProtocol = viewModel::executeProtocol,
                                        onSelectArchivedReport = viewModel::selectArchivedReport,
                                        onDeleteArchivedReport = viewModel::deleteArchivedReport
                                    )

                                    UltronDestination.CORE -> CoreScreen(
                                        settings = settings,
                                        sessionCount = sessions.size,
                                        reportCount = protocolReports.size,
                                        lastModelUsed = lastModelUsed,
                                        lastLatencyMs = lastLatencyMs,
                                        onToggleAutoSpeak = viewModel::setAutoSpeak,
                                        onVoicePitchChange = viewModel::setVoicePitch,
                                        onSelectDefaultPersona = viewModel::setDefaultPersona,
                                        onToggleHudGrid = viewModel::setShowHudGrid,
                                        onToggleDarkTheme = viewModel::setDarkTheme,
                                        onPurgeMemory = viewModel::purgeLocalMemory
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
