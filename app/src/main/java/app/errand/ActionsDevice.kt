package app.errand

import android.accessibilityservice.AccessibilityService
import android.app.NotificationManager
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.provider.MediaStore
import android.provider.Settings
import app.errand.CommandExecutor.Outcome
import app.errand.command.AudioStream
import app.errand.command.Command
import app.errand.command.LevelChange
import app.errand.command.PhoneSetting
import app.errand.command.RingerMode
import app.errand.keys.KeyTriggerService
import kotlin.math.roundToInt

internal fun CommandExecutor.takePhoto(c: Command.TakePhoto): Outcome {
    val i = Intent(if (c.video) MediaStore.INTENT_ACTION_VIDEO_CAMERA else MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
    if (c.selfie) {
        // Not standardized; these are the extras common camera apps honour.
        i.putExtra("android.intent.extras.CAMERA_FACING", 1)
            .putExtra("android.intent.extras.LENS_FACING_FRONT", 1)
            .putExtra("android.intent.extra.USE_FRONT_CAMERA", true)
            .putExtra("com.google.assistant.extra.USE_FRONT_CAMERA", true)
    }
    start(preferring(prefs.cameraApp, i))
    return Outcome(if (c.selfie) "Say cheese." else "Opening the camera.", speak = false, closeNow = true)
}

internal object Torch {
    @Volatile var on = false
}

internal fun CommandExecutor.flashlight(on: Boolean): Outcome {
    val cm = context.getSystemService(CameraManager::class.java)
    val id = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
        ?: return Outcome("This phone doesn't have a flashlight.", kind = Kind.FAILED)
    return try {
        cm.setTorchMode(id, on); Torch.on = on
        Outcome(if (on) "Flashlight on." else "Flashlight off.", speak = false)
    } catch (e: Exception) { Outcome("The flashlight is busy right now. Is the camera open?", kind = Kind.FAILED) }
}

internal fun CommandExecutor.toggle(c: Command.Toggle): Outcome {
    val word = when (c.on) { true -> "on"; false -> "off"; null -> "" }
    // Since Android 10, apps can't flip these switches themselves, so open the quick panel or settings page instead.
    val (intent, label) = when (c.setting) {
        PhoneSetting.WIFI -> Intent(Settings.Panel.ACTION_WIFI) to "Wi-Fi"
        PhoneSetting.NFC -> Intent(Settings.Panel.ACTION_NFC) to "NFC"
        PhoneSetting.MOBILE_DATA -> Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY) to "Mobile data"
        PhoneSetting.BLUETOOTH -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS) to "Bluetooth"
        PhoneSetting.AIRPLANE -> Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS) to "Airplane mode"
        PhoneSetting.LOCATION -> Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS) to "Location"
        PhoneSetting.HOTSPOT -> Intent().setClassName("com.android.settings", "com.android.settings.TetherSettings") to "Hotspot"
        PhoneSetting.BATTERY_SAVER -> Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS) to "Battery Saver"
        PhoneSetting.DARK_MODE -> Intent(Settings.ACTION_DISPLAY_SETTINGS) to "Dark theme"
        PhoneSetting.DO_NOT_DISTURB -> return doNotDisturb(c.on)
        PhoneSetting.AUTO_ROTATE -> return autoRotate(c.on)
    }
    val target = if (intent.resolveActivity(context.packageManager) != null) intent else Intent(Settings.ACTION_WIRELESS_SETTINGS)
    start(target)
    return Outcome(if (word.isEmpty()) "Here's $label." else "Tap to turn $label $word.", speak = false, closeNow = true)
}

private fun CommandExecutor.doNotDisturb(on: Boolean?): Outcome {
    val nm = context.getSystemService(NotificationManager::class.java)
    if (!nm.isNotificationPolicyAccessGranted) {
        start(Intent(Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS).takeIf { it.resolveActivity(context.packageManager) != null }
            ?: Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
        return Outcome("Here are the Do Not Disturb settings. To let me switch it for you, allow Commander under Settings › Notifications › Do Not Disturb access.", closeNow = true, kind = Kind.FAILED)
    }
    val turnOn = on ?: (nm.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL)
    nm.setInterruptionFilter(if (turnOn) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL)
    return Outcome(if (turnOn) "Do Not Disturb is on." else "Do Not Disturb is off.", speak = false)
}

private fun CommandExecutor.writeSettingsNeeded(what: String): Outcome {
    start(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}")))
    return Outcome("To change $what, turn on “Modify system settings” for Commander, then ask again.", closeNow = true, kind = Kind.FAILED)
}

private fun CommandExecutor.autoRotate(on: Boolean?): Outcome {
    if (!Settings.System.canWrite(context)) return writeSettingsNeeded("auto-rotate")
    val cr = context.contentResolver
    val target = on ?: (Settings.System.getInt(cr, Settings.System.ACCELEROMETER_ROTATION, 0) == 0)
    Settings.System.putInt(cr, Settings.System.ACCELEROMETER_ROTATION, if (target) 1 else 0)
    return Outcome(if (target) "Auto-rotate is on." else "Auto-rotate is off.", speak = false)
}

/** Brightness slider positions are perceptual (gamma), so work in percent of the slider like the system UI does. */
private fun toLevel(pct: Int): Int = (255.0 * Math.pow(pct.coerceIn(0, 100) / 100.0, 2.2)).roundToInt().coerceIn(1, 255)
private fun toPercent(level: Int): Int = (100.0 * Math.pow(level.coerceIn(0, 255) / 255.0, 1 / 2.2)).roundToInt()

internal fun CommandExecutor.brightness(c: Command.Brightness): Outcome {
    if (!Settings.System.canWrite(context)) return writeSettingsNeeded("brightness")
    val cr = context.contentResolver
    when (c.change) {
        LevelChange.AUTO_ON, LevelChange.AUTO_OFF -> {
            val on = c.change == LevelChange.AUTO_ON
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE,
                if (on) Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC else Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            return Outcome(if (on) "Adaptive brightness is on." else "Adaptive brightness is off.", speak = false)
        }
        else -> {}
    }
    val current = toPercent(Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, 128))
    val target = when (c.change) {
        LevelChange.SET -> c.percent ?: current
        LevelChange.MAX -> 100
        LevelChange.MIN -> 0
        LevelChange.UP -> (current + 20).coerceAtMost(100)
        else -> (current - 20).coerceAtLeast(0)
    }
    // A manual level is ignored while adaptive brightness is on.
    Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
    Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, toLevel(target))
    return Outcome("Brightness $target%.", speak = false)
}

internal fun CommandExecutor.volume(c: Command.Volume): Outcome {
    val am = context.getSystemService(AudioManager::class.java)
    val stream = when (c.stream) {
        AudioStream.MEDIA -> AudioManager.STREAM_MUSIC; AudioStream.RING -> AudioManager.STREAM_RING
        AudioStream.ALARM -> AudioManager.STREAM_ALARM; AudioStream.NOTIFICATION -> AudioManager.STREAM_NOTIFICATION
        AudioStream.CALL -> AudioManager.STREAM_VOICE_CALL
    }
    val name = when (c.stream) {
        AudioStream.MEDIA -> "Media volume"; AudioStream.RING -> "Ring volume"; AudioStream.ALARM -> "Alarm volume"
        AudioStream.NOTIFICATION -> "Notification volume"; AudioStream.CALL -> "Call volume"
    }
    val max = am.getStreamMaxVolume(stream)
    val min = am.getStreamMinVolume(stream)
    val cur = am.getStreamVolume(stream)
    val flags = AudioManager.FLAG_SHOW_UI // never FLAG_PLAY_SOUND
    val step = maxOf(1, (max + 5) / 10)
    return try {
        when (c.change) {
            LevelChange.MUTE -> { am.adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, flags); Outcome("Muted.", speak = false) }
            LevelChange.UNMUTE -> {
                am.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, flags)
                if (am.getStreamVolume(stream) == 0) am.setStreamVolume(stream, maxOf(min, max * 3 / 10), flags)
                Outcome("Unmuted.", speak = false)
            }
            else -> {
                val target = when (c.change) {
                    LevelChange.SET -> (max * (c.percent ?: 50) / 100.0).roundToInt()
                    LevelChange.MAX -> max
                    LevelChange.MIN -> min
                    LevelChange.UP -> cur + step
                    else -> cur - step
                }.coerceIn(min, max)
                if (target > 0) am.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, 0)
                am.setStreamVolume(stream, target, flags)
                Outcome("$name ${(100.0 * target / max).roundToInt()}%.", speak = false)
            }
        }
    } catch (e: SecurityException) {
        // Changing ring/notification volume to or from zero counts as changing Do Not Disturb.
        start(Intent(Settings.ACTION_SOUND_SETTINGS))
        Outcome("Android won't let me change that while Do Not Disturb is on. Here are the sound settings.", closeNow = true, kind = Kind.FAILED)
    }
}

internal fun CommandExecutor.ringer(c: Command.Ringer): Outcome {
    val am = context.getSystemService(AudioManager::class.java)
    val nm = context.getSystemService(NotificationManager::class.java)
    val mode = when (c.mode) { RingerMode.SILENT -> AudioManager.RINGER_MODE_SILENT; RingerMode.VIBRATE -> AudioManager.RINGER_MODE_VIBRATE; RingerMode.NORMAL -> AudioManager.RINGER_MODE_NORMAL }
    val words = when (c.mode) { RingerMode.SILENT -> "Phone is on silent."; RingerMode.VIBRATE -> "Phone is on vibrate."; RingerMode.NORMAL -> "Ringer is on." }
    return try {
        if (c.mode != RingerMode.VIBRATE && !nm.isNotificationPolicyAccessGranted) throw SecurityException()
        am.ringerMode = mode
        Outcome(words, speak = false)
    } catch (e: SecurityException) {
        start(Intent(Settings.ACTION_SOUND_SETTINGS))
        Outcome("Here are the sound settings. To let me switch silent mode for you, allow Commander under Do Not Disturb access.", closeNow = true, kind = Kind.FAILED)
    }
}

private fun CommandExecutor.accessibility(action: Int, what: String): Outcome {
    val svc = KeyTriggerService.instance
        ?: return Outcome("To $what, turn on Commander's accessibility service (Settings › Accessibility › Commander button trigger). It's the same one the button trigger uses.", kind = Kind.FAILED)
    return Outcome("", speak = false, closeNow = true, afterClose = { svc.performGlobalAction(action) })
}

internal fun CommandExecutor.screenshot() = accessibility(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT, "take screenshots")
internal fun CommandExecutor.lockScreen() = accessibility(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN, "lock the screen")
