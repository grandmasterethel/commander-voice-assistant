package app.errand

import android.Manifest
import android.app.Notification
import android.app.Person
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Parcelable

/** Differences between Android 10 (the oldest Commander supports), Android 11 (e.g. an Echo Show on LineageOS) and later. */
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

    /** The messages in a chat notification's [Notification.EXTRA_MESSAGES]. Android 10 has no public call for it, but the same contents. */
    fun messages(bundles: Array<Parcelable>): List<Notification.MessagingStyle.Message> =
        if (Build.VERSION.SDK_INT >= 30) Notification.MessagingStyle.Message.getMessagesFromBundleArray(bundles)
        else bundles.filterIsInstance<Bundle>().mapNotNull { b ->
            val text = b.getCharSequence("text") ?: return@mapNotNull null
            @Suppress("DEPRECATION") // the typed call is Android 13's
            val sender = b.getParcelable<Person>("sender_person") ?: b.getCharSequence("sender")?.let { Person.Builder().setName(it).build() }
            Notification.MessagingStyle.Message(text, b.getLong("time"), sender)
        }
}
