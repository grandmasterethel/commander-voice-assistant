package app.errand

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/** Differences between Android 11 (the oldest Commander supports, e.g. an Echo Show on LineageOS) and later. */
object Compat {
    /** Permissions that didn't exist yet on this Android version are granted by default there. */
    private val since = mapOf(
        Manifest.permission.POST_NOTIFICATIONS to 33,
        Manifest.permission.BLUETOOTH_CONNECT to 31,
    )

    fun granted(context: Context, permission: String) =
        Build.VERSION.SDK_INT < (since[permission] ?: 0) ||
            context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    /** [permissions] without the ones this Android version doesn't have, for permission requests. */
    fun existing(permissions: Array<String>) = permissions.filter { Build.VERSION.SDK_INT >= (since[it] ?: 0) }.toTypedArray()
}
