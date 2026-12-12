package com.example.device

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val TAG = "PhoneActionController"

data class DeviceActionResult(
    val success: Boolean,
    val message: String
)

data class DeviceTelemetry(
    val batteryPercent: Int,
    val isCharging: Boolean,
    val networkStatus: String,
    val mediaVolumePercent: Int,
    val flashlightOn: Boolean
)

class PhoneActionController(context: Context) {

    private val appContext = context.applicationContext
    private val cameraManager = appContext.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val batteryManager = appContext.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val _isFlashlightOn = MutableStateFlow(false)
    val isFlashlightOn: StateFlow<Boolean> = _isFlashlightOn.asStateFlow()

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            _isFlashlightOn.value = enabled
        }
    }

    init {
        try {
            cameraManager?.registerTorchCallback(torchCallback, Handler(Looper.getMainLooper()))
        } catch (e: Exception) {
            Log.w(TAG, "Torch callback registration unavailable", e)
        }
    }

    fun release() {
        try {
            cameraManager?.unregisterTorchCallback(torchCallback)
        } catch (e: Exception) {
            Log.w(TAG, "Error unregistering torch callback", e)
        }
    }

    fun getDeviceTelemetry(): DeviceTelemetry {
        val batteryPct = batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            ?.takeIf { it in 0..100 } ?: 100
        val isCharging = batteryManager?.isCharging ?: false

        val network = connectivityManager?.activeNetwork
        val caps = connectivityManager?.getNetworkCapabilities(network)
        val networkLabel = when {
            caps == null -> "Offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> "Connected"
        }

        val currentVol = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
        val maxVol = (audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15).coerceAtLeast(1)
        val volPct = ((currentVol.toFloat() / maxVol) * 100f).toInt().coerceIn(0, 100)

        return DeviceTelemetry(
            batteryPercent = batteryPct,
            isCharging = isCharging,
            networkStatus = networkLabel,
            mediaVolumePercent = volPct,
            flashlightOn = _isFlashlightOn.value
        )
    }

    fun toggleFlashlight(enabled: Boolean): DeviceActionResult {
        val manager = cameraManager
            ?: return DeviceActionResult(false, "Camera hardware service unavailable on this device.")
        return try {
            val cameraId = manager.cameraIdList.firstOrNull { id ->
                val chars = manager.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                hasFlash && facing == CameraCharacteristics.LENS_FACING_BACK
            } ?: manager.cameraIdList.firstOrNull { id ->
                manager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }

            if (cameraId == null) {
                DeviceActionResult(false, "No flashlight hardware detected on this device.")
            } else {
                manager.setTorchMode(cameraId, enabled)
                _isFlashlightOn.value = enabled
                DeviceActionResult(
                    true,
                    if (enabled) "Flashlight enabled." else "Flashlight disabled."
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to toggle flashlight", e)
            DeviceActionResult(false, "Unable to toggle flashlight: ${e.localizedMessage ?: "hardware error"}")
        }
    }

    fun setAlarm(hour: Int, minute: Int, label: String): DeviceActionResult {
        val clampedHour = hour.coerceIn(0, 23)
        val clampedMinute = minute.coerceIn(0, 59)
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, clampedHour)
            putExtra(AlarmClock.EXTRA_MINUTES, clampedMinute)
            if (label.isNotBlank()) {
                putExtra(AlarmClock.EXTRA_MESSAGE, label)
            }
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return launchIntentSafely(
            intent,
            "Alarm configured for %02d:%02d%s.".format(
                clampedHour,
                clampedMinute,
                if (label.isNotBlank()) " ($label)" else ""
            ),
            "No Clock app available to set alarms."
        )
    }

    fun setTimer(seconds: Int, label: String): DeviceActionResult {
        val clampedSeconds = seconds.coerceIn(1, 86_400)
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, clampedSeconds)
            if (label.isNotBlank()) {
                putExtra(AlarmClock.EXTRA_MESSAGE, label)
            }
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return launchIntentSafely(
            intent,
            "Timer initialized for ${clampedSeconds}s${if (label.isNotBlank()) " ($label)" else ""}.",
            "No Clock app available to start timers."
        )
    }

    fun openApp(appName: String): DeviceActionResult {
        val normalized = appName.trim().lowercase()
        val packageCandidates = when {
            "youtube" in normalized -> listOf("com.google.android.youtube")
            "chrome" in normalized -> listOf("com.android.chrome")
            "map" in normalized -> listOf("com.google.android.apps.maps")
            "gmail" in normalized -> listOf("com.google.android.gm")
            "calendar" in normalized -> listOf("com.google.android.calendar")
            "clock" in normalized || "alarm" in normalized -> listOf("com.google.android.deskclock")
            "calc" in normalized -> listOf("com.google.android.calculator")
            "message" in normalized || "sms" in normalized -> listOf("com.google.android.apps.messaging")
            "phone" in normalized || "dialer" in normalized -> listOf("com.google.android.dialer")
            "spotify" in normalized -> listOf("com.spotify.music")
            "whatsapp" in normalized -> listOf("com.whatsapp")
            else -> emptyList()
        }

        val pm = appContext.packageManager
        for (pkg in packageCandidates) {
            val launchIntent = pm.getLaunchIntentForPackage(pkg)
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                return launchIntentSafely(
                    launchIntent,
                    "Launched $appName.",
                    "Unable to launch $appName."
                )
            }
        }

        val fallbackIntent = when {
            "setting" in normalized -> Intent(Settings.ACTION_SETTINGS)
            "camera" in normalized -> Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
            "browser" in normalized || "chrome" in normalized -> Intent.makeMainSelectorActivity(
                Intent.ACTION_MAIN,
                Intent.CATEGORY_APP_BROWSER
            )
            "email" in normalized || "mail" in normalized -> Intent.makeMainSelectorActivity(
                Intent.ACTION_MAIN,
                Intent.CATEGORY_APP_EMAIL
            )
            "map" in normalized -> Intent.makeMainSelectorActivity(
                Intent.ACTION_MAIN,
                Intent.CATEGORY_APP_MAPS
            )
            "music" in normalized -> Intent.makeMainSelectorActivity(
                Intent.ACTION_MAIN,
                Intent.CATEGORY_APP_MUSIC
            )
            "calc" in normalized -> Intent.makeMainSelectorActivity(
                Intent.ACTION_MAIN,
                Intent.CATEGORY_APP_CALCULATOR
            )
            "calendar" in normalized -> Intent.makeMainSelectorActivity(
                Intent.ACTION_MAIN,
                Intent.CATEGORY_APP_CALENDAR
            )
            "message" in normalized || "sms" in normalized -> Intent.makeMainSelectorActivity(
                Intent.ACTION_MAIN,
                Intent.CATEGORY_APP_MESSAGING
            )
            "phone" in normalized || "dial" in normalized -> Intent(Intent.ACTION_DIAL)
            else -> null
        }

        return if (fallbackIntent != null) {
            fallbackIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            launchIntentSafely(
                fallbackIntent,
                "Opened $appName.",
                "$appName is not installed on this device."
            )
        } else {
            DeviceActionResult(
                false,
                "App '$appName' is not in Ultron's supported quick-launch targets."
            )
        }
    }

    fun openSettings(section: String): DeviceActionResult {
        val action = when (section.trim().lowercase()) {
            "wifi", "wi-fi", "network" -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth", "bt" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "display", "brightness", "screen" -> Settings.ACTION_DISPLAY_SETTINGS
            "sound", "audio", "volume" -> Settings.ACTION_SOUND_SETTINGS
            "battery", "power" -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            "location", "gps" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            "apps", "applications" -> Settings.ACTION_APPLICATION_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return launchIntentSafely(
            intent,
            "Opened ${section.ifBlank { "system" }} settings.",
            "Settings screen unavailable on this device."
        )
    }

    fun dialNumber(phoneNumber: String): DeviceActionResult {
        val cleaned = phoneNumber.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
        if (cleaned.isBlank()) {
            return DeviceActionResult(false, "Invalid phone number.")
        }
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$cleaned"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return launchIntentSafely(
            intent,
            "Opened phone dialer for $cleaned.",
            "No phone dialer available."
        )
    }

    fun draftSms(phoneNumber: String, message: String): DeviceActionResult {
        val cleaned = phoneNumber.filter { it.isDigit() || it == '+' }
        val uri = if (cleaned.isNotBlank()) Uri.parse("smsto:$cleaned") else Uri.parse("smsto:")
        val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
            if (message.isNotBlank()) {
                putExtra("sms_body", message)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return launchIntentSafely(
            intent,
            "Opened SMS composer${if (cleaned.isNotBlank()) " for $cleaned" else ""}.",
            "No messaging app available."
        )
    }

    fun webSearch(query: String): DeviceActionResult {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return DeviceActionResult(false, "Search query cannot be empty.")
        val url = "https://www.google.com/search?q=${Uri.encode(trimmed)}"
        return openUrl(url, successMsg = "Opened web search for \"$trimmed\".")
    }

    fun openUrl(rawUrl: String, successMsg: String? = null): DeviceActionResult {
        val parsed = Uri.parse(rawUrl.trim())
        val scheme = parsed.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") {
            return DeviceActionResult(false, "Only http and https URLs are permitted.")
        }
        val intent = Intent(Intent.ACTION_VIEW, parsed).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return launchIntentSafely(
            intent,
            successMsg ?: "Opened $rawUrl.",
            "No web browser available."
        )
    }

    fun controlMedia(command: String): DeviceActionResult {
        val manager = audioManager
            ?: return DeviceActionResult(false, "Audio service unavailable.")
        return try {
            when (command.trim().lowercase()) {
                "play_pause", "play", "pause" -> {
                    dispatchMediaKey(manager, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                    DeviceActionResult(true, "Sent media play/pause signal.")
                }
                "next", "skip" -> {
                    dispatchMediaKey(manager, KeyEvent.KEYCODE_MEDIA_NEXT)
                    DeviceActionResult(true, "Skipped to next media track.")
                }
                "previous", "prev", "back" -> {
                    dispatchMediaKey(manager, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                    DeviceActionResult(true, "Returned to previous media track.")
                }
                "volume_up", "louder" -> {
                    manager.adjustStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        AudioManager.ADJUST_RAISE,
                        AudioManager.FLAG_SHOW_UI
                    )
                    DeviceActionResult(true, "Increased media volume.")
                }
                "volume_down", "quieter" -> {
                    manager.adjustStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        AudioManager.ADJUST_LOWER,
                        AudioManager.FLAG_SHOW_UI
                    )
                    DeviceActionResult(true, "Decreased media volume.")
                }
                "mute" -> {
                    manager.adjustStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        AudioManager.ADJUST_MUTE,
                        AudioManager.FLAG_SHOW_UI
                    )
                    DeviceActionResult(true, "Muted media audio.")
                }
                else -> DeviceActionResult(false, "Unsupported media command: $command")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Media control failed", e)
            DeviceActionResult(false, "Media control failed: ${e.localizedMessage}")
        }
    }

    private fun dispatchMediaKey(manager: AudioManager, keyCode: Int) {
        manager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        manager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    }

    private fun launchIntentSafely(
        intent: Intent,
        successMessage: String,
        failureMessage: String
    ): DeviceActionResult {
        return try {
            appContext.startActivity(intent)
            DeviceActionResult(true, successMessage)
        } catch (e: Exception) {
            Log.w(TAG, "Intent launch failed: $failureMessage", e)
            DeviceActionResult(false, failureMessage)
        }
    }
}
