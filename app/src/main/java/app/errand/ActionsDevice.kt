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
    return Outcome(if (c.selfie) tr(R.string.device_say_cheese) else tr(R.string.device_opening_the_camera), speak = false, closeNow = true)
}

internal object Torch {
    @Volatile var on = false
}

internal fun CommandExecutor.flashlight(on: Boolean): Outcome {
    val cm = context.getSystemService(CameraManager::class.java)
    val id = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
        ?: return Outcome(tr(R.string.device_this_phone_doesn_t_have_a), kind = Kind.FAILED)
    return try {
        cm.setTorchMode(id, on); Torch.on = on
        Outcome(if (on) tr(R.string.device_flashlight_on) else tr(R.string.device_flashlight_off), speak = false)
    } catch (e: Exception) { Outcome(tr(R.string.device_the_flashlight_is_busy_right_now), kind = Kind.FAILED) }
}

internal fun CommandExecutor.toggle(c: Command.Toggle): Outcome {
    val word = when (c.on) { true -> tr(R.string.word_on); false -> tr(R.string.word_off); null -> "" }
    // Since Android 10, apps can't flip these switches themselves, so open the quick panel or settings page instead.
    val (intent, label) = when (c.setting) {
        PhoneSetting.WIFI -> Intent(Settings.Panel.ACTION_WIFI) to tr(R.string.device_wi_fi)
        PhoneSetting.NFC -> Intent(Settings.Panel.ACTION_NFC) to "NFC"
        PhoneSetting.MOBILE_DATA -> Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY) to tr(R.string.device_mobile_data)
        PhoneSetting.BLUETOOTH -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS) to "Bluetooth"
        PhoneSetting.AIRPLANE -> Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS) to tr(R.string.device_airplane_mode)
        PhoneSetting.LOCATION -> Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS) to tr(R.string.setting_location)
        PhoneSetting.HOTSPOT -> Intent().setClassName("com.android.settings", "com.android.settings.TetherSettings") to tr(R.string.setting_hotspot)
        PhoneSetting.BATTERY_SAVER -> Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS) to tr(R.string.device_battery_saver)
        PhoneSetting.DARK_MODE -> Intent(Settings.ACTION_DISPLAY_SETTINGS) to tr(R.string.device_dark_theme)
        PhoneSetting.DO_NOT_DISTURB -> return doNotDisturb(c.on)
        PhoneSetting.AUTO_ROTATE -> return autoRotate(c.on)
    }
    val target = if (intent.resolveActivity(context.packageManager) != null) intent else Intent(Settings.ACTION_WIRELESS_SETTINGS)
    start(target)
    return Outcome(if (word.isEmpty()) tr(R.string.device_here_s, label) else tr(R.string.device_tap_to_turn, label, word), speak = false, closeNow = true)
}

private fun CommandExecutor.doNotDisturb(on: Boolean?): Outcome {
    val nm = context.getSystemService(NotificationManager::class.java)
    if (!nm.isNotificationPolicyAccessGranted) {
        start(Intent(Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS).takeIf { it.resolveActivity(context.packageManager) != null }
            ?: Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
        return Outcome(tr(R.string.device_here_are_the_do_not_disturb), closeNow = true, kind = Kind.FAILED)
    }
    val turnOn = on ?: (nm.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL)
    nm.setInterruptionFilter(if (turnOn) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL)
    return Outcome(if (turnOn) tr(R.string.device_do_not_disturb_is_on) else tr(R.string.device_do_not_disturb_is_off), speak = false)
}

private fun CommandExecutor.writeSettingsNeeded(what: String): Outcome {
    start(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}")))
    return Outcome(tr(R.string.device_to_change_turn_on_modify_system, what), closeNow = true, kind = Kind.FAILED)
}

private fun CommandExecutor.autoRotate(on: Boolean?): Outcome {
    if (!Settings.System.canWrite(context)) return writeSettingsNeeded(tr(R.string.setting_auto_rotate))
    val cr = context.contentResolver
    val target = on ?: (Settings.System.getInt(cr, Settings.System.ACCELEROMETER_ROTATION, 0) == 0)
    Settings.System.putInt(cr, Settings.System.ACCELEROMETER_ROTATION, if (target) 1 else 0)
    return Outcome(if (target) tr(R.string.device_auto_rotate_is_on) else tr(R.string.device_auto_rotate_is_off), speak = false)
}

/** Brightness slider positions are perceptual (gamma), so work in percent of the slider like the system UI does. */
private fun toLevel(pct: Int): Int = (255.0 * Math.pow(pct.coerceIn(0, 100) / 100.0, 2.2)).roundToInt().coerceIn(1, 255)
private fun toPercent(level: Int): Int = (100.0 * Math.pow(level.coerceIn(0, 255) / 255.0, 1 / 2.2)).roundToInt()

internal fun CommandExecutor.brightness(c: Command.Brightness): Outcome {
    if (!Settings.System.canWrite(context)) return writeSettingsNeeded(tr(R.string.setting_brightness))
    val cr = context.contentResolver
    when (c.change) {
        LevelChange.AUTO_ON, LevelChange.AUTO_OFF -> {
            val on = c.change == LevelChange.AUTO_ON
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE,
                if (on) Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC else Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            return Outcome(if (on) tr(R.string.device_adaptive_brightness_is_on) else tr(R.string.device_adaptive_brightness_is_off), speak = false)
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
    return Outcome(tr(R.string.device_brightness, target), speak = false)
}

internal fun CommandExecutor.volume(c: Command.Volume): Outcome {
    val am = context.getSystemService(AudioManager::class.java)
    val stream = when (c.stream) {
        AudioStream.MEDIA -> AudioManager.STREAM_MUSIC; AudioStream.RING -> AudioManager.STREAM_RING
        AudioStream.ALARM -> AudioManager.STREAM_ALARM; AudioStream.NOTIFICATION -> AudioManager.STREAM_NOTIFICATION
        AudioStream.CALL -> AudioManager.STREAM_VOICE_CALL
    }
    val name = when (c.stream) {
        AudioStream.MEDIA -> tr(R.string.device_media_volume); AudioStream.RING -> tr(R.string.device_ring_volume); AudioStream.ALARM -> tr(R.string.device_alarm_volume)
        AudioStream.NOTIFICATION -> tr(R.string.device_notification_volume); AudioStream.CALL -> tr(R.string.device_call_volume)
    }
    val max = am.getStreamMaxVolume(stream)
    val min = am.getStreamMinVolume(stream)
    val cur = am.getStreamVolume(stream)
    val flags = AudioManager.FLAG_SHOW_UI // never FLAG_PLAY_SOUND
    val step = maxOf(1, (max + 5) / 10)
    return try {
        when (c.change) {
            LevelChange.MUTE -> { am.adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, flags); Outcome(tr(R.string.device_muted), speak = false) }
            LevelChange.UNMUTE -> {
                am.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, flags)
                if (am.getStreamVolume(stream) == 0) am.setStreamVolume(stream, maxOf(min, max * 3 / 10), flags)
                Outcome(tr(R.string.device_unmuted), speak = false)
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
        Outcome(tr(R.string.device_android_won_t_let_me_change), closeNow = true, kind = Kind.FAILED)
    }
}

internal fun CommandExecutor.ringer(c: Command.Ringer): Outcome {
    val am = context.getSystemService(AudioManager::class.java)
    val nm = context.getSystemService(NotificationManager::class.java)
    val mode = when (c.mode) { RingerMode.SILENT -> AudioManager.RINGER_MODE_SILENT; RingerMode.VIBRATE -> AudioManager.RINGER_MODE_VIBRATE; RingerMode.NORMAL -> AudioManager.RINGER_MODE_NORMAL }
    val words = when (c.mode) { RingerMode.SILENT -> tr(R.string.device_phone_is_on_silent); RingerMode.VIBRATE -> tr(R.string.device_phone_is_on_vibrate); RingerMode.NORMAL -> tr(R.string.device_ringer_is_on) }
    return try {
        if (c.mode != RingerMode.VIBRATE && !nm.isNotificationPolicyAccessGranted) throw SecurityException()
        am.ringerMode = mode
        Outcome(words, speak = false)
    } catch (e: SecurityException) {
        start(Intent(Settings.ACTION_SOUND_SETTINGS))
        Outcome(tr(R.string.device_here_are_the_sound_settings_to), closeNow = true, kind = Kind.FAILED)
    }
}

private fun CommandExecutor.accessibility(action: Int, what: String): Outcome {
    val svc = KeyTriggerService.instance
        ?: return Outcome(tr(R.string.device_to_turn_on_commander_s_accessibility, what), kind = Kind.FAILED)
    return Outcome("", speak = false, closeNow = true, afterClose = { svc.performGlobalAction(action) })
}

internal fun CommandExecutor.screenshot() = accessibility(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT, tr(R.string.device_take_screenshots))
internal fun CommandExecutor.lockScreen() = accessibility(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN, tr(R.string.device_lock_the_screen))
