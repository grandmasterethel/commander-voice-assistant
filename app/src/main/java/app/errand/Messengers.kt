package app.errand

import android.content.Context

/** Chat apps Commander knows, and how each can open a conversation with a phone number. */
object Messengers {
    enum class Link {
        /** api.whatsapp.com link: opens the chat with the message filled in. */
        WHATSAPP,
        /** signal.me link: opens the chat; no prefilled text. */
        SIGNAL,
        /** tg://resolve?phone=: opens the chat; no prefilled text. */
        TELEGRAM,
        /** No way to open a chat by number: share the text into the app and the user picks the person. */
        SHARE,
    }

    class Messenger(val key: String, val label: String, val packages: List<String>, val link: Link)

    val ALL = listOf(
        Messenger("signal", "Signal", listOf("org.thoughtcrime.securesms", "im.molly.app"), Link.SIGNAL),
        Messenger("whatsapp", "WhatsApp", listOf("com.whatsapp", "com.whatsapp.w4b"), Link.WHATSAPP),
        Messenger("telegram", "Telegram", listOf("org.telegram.messenger", "org.telegram.messenger.web", "org.thunderdog.challegram"), Link.TELEGRAM),
        Messenger("messenger", "Messenger", listOf("com.facebook.orca", "com.facebook.mlite"), Link.SHARE),
        Messenger("instagram", "Instagram", listOf("com.instagram.android"), Link.SHARE),
        Messenger("kik", "Kik", listOf("kik.android"), Link.SHARE),
        Messenger("viber", "Viber", listOf("com.viber.voip"), Link.SHARE),
        Messenger("threema", "Threema", listOf("ch.threema.app", "ch.threema.app.libre"), Link.SHARE),
        Messenger("discord", "Discord", listOf("com.discord"), Link.SHARE),
        Messenger("snapchat", "Snapchat", listOf("com.snapchat.android"), Link.SHARE),
        Messenger("wechat", "WeChat", listOf("com.tencent.mm"), Link.SHARE),
        Messenger("element", "Element", listOf("im.vector.app"), Link.SHARE),
        Messenger("nextcloud talk", "Nextcloud Talk", listOf("com.nextcloud.talk2"), Link.SHARE),
    )

    fun byKey(key: String) = ALL.firstOrNull { it.key == key }
    fun byPackage(pkg: String) = ALL.firstOrNull { pkg in it.packages }

    private fun installed(context: Context, pkg: String) = runCatching { context.packageManager.getPackageInfo(pkg, 0) }.isSuccess

    /** The installed package for [m], preferring [preferred] if it's one of its packages. */
    fun installedPackage(context: Context, m: Messenger, preferred: String = ""): String? =
        preferred.takeIf { it in m.packages && installed(context, it) } ?: m.packages.firstOrNull { installed(context, it) }

    /** Installed known chat apps, for the Messenger setting. */
    fun installedApps(context: Context): List<AppResolver.App> = ALL.flatMap { m ->
        m.packages.filter { installed(context, it) }.mapNotNull { p ->
            runCatching { context.packageManager.getApplicationInfo(p, 0).loadLabel(context.packageManager).toString() }.getOrNull()?.let { AppResolver.App(p, it) }
        }
    }.sortedBy { it.label.lowercase() }
}
