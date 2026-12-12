package app.errand

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import app.errand.CommandExecutor.Outcome
import app.errand.command.Command

private val builtInPages = mapOf(
    "settings" to Settings.ACTION_SETTINGS, "wi-fi settings" to Settings.ACTION_WIFI_SETTINGS, "wifi settings" to Settings.ACTION_WIFI_SETTINGS,
    "bluetooth settings" to Settings.ACTION_BLUETOOTH_SETTINGS, "display settings" to Settings.ACTION_DISPLAY_SETTINGS,
    "sound settings" to Settings.ACTION_SOUND_SETTINGS, "battery settings" to Intent.ACTION_POWER_USAGE_SUMMARY,
    "app settings" to Settings.ACTION_APPLICATION_SETTINGS, "location settings" to Settings.ACTION_LOCATION_SOURCE_SETTINGS,
    "accessibility settings" to Settings.ACTION_ACCESSIBILITY_SETTINGS, "storage settings" to Settings.ACTION_INTERNAL_STORAGE_SETTINGS,
    "notification settings" to Settings.ACTION_ALL_APPS_NOTIFICATION_SETTINGS, "network settings" to Settings.ACTION_WIRELESS_SETTINGS,
    "date settings" to Settings.ACTION_DATE_SETTINGS, "security settings" to Settings.ACTION_SECURITY_SETTINGS,
)

internal fun CommandExecutor.openApp(name: String): Outcome {
    val key = Fuzzy.normalize(name)
    builtInPages[key]?.let { start(Intent(it)); return Outcome("Opening ${name.lowercase()}.", speak = false, closeNow = true) }
    val pm = context.packageManager
    val launchable = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), PackageManager.MATCH_ALL)
        .filter { it.activityInfo.packageName != context.packageName }
        .map { it to it.loadLabel(pm).toString() }
    val (hit, label) = Fuzzy.best(name, launchable, 0.78) { it.second }
        ?: Fuzzy.best(name, launchable, 0.7) { it.first.activityInfo.packageName.substringAfterLast('.') }
        ?: return Outcome("I couldn't find an app called $name.")
    start(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        .setClassName(hit.activityInfo.packageName, hit.activityInfo.name)
        .addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED))
    return Outcome("Opening $label.", speak = false, closeNow = true)
}

internal fun CommandExecutor.playVideo(query: String): Outcome {
    val url = "https://www.youtube.com/results?search_query=" + Uri.encode(query)
    val pkg = prefs.videoApp.ifEmpty { AppResolver.YOUTUBE }
    val i = Intent(Intent.ACTION_VIEW, Uri.parse(url))
    if (pkg == AppResolver.YOUTUBE && apps.isInstalled(pkg)) i.setPackage(pkg)
    else if (pkg != AppResolver.YOUTUBE) {
        // Other video apps: hand them a search and let them pick.
        val search = Intent(Intent.ACTION_SEARCH).setPackage(pkg).putExtra(android.app.SearchManager.QUERY, query)
        if (search.resolveActivity(context.packageManager) != null) { start(search); return Outcome("Searching for $query.", speak = false, closeNow = true) }
    }
    start(i)
    return Outcome("Here are videos of $query.", speak = false, closeNow = true)
}

internal fun CommandExecutor.showPhotos(c: Command.ShowPhotos): Outcome {
    val pkg = prefs.galleryApp.ifEmpty { if (apps.isInstalled(AppResolver.GOOGLE_PHOTOS)) AppResolver.GOOGLE_PHOTOS else "" }
    if (c.query != null && pkg == AppResolver.GOOGLE_PHOTOS) {
        // Google Photos understands places, people, things and dates in its search.
        start(Intent(Intent.ACTION_VIEW, Uri.parse("https://photos.google.com/search/" + Uri.encode(c.query))).setPackage(pkg))
        return Outcome("Here are your photos of ${c.query}.", speak = false, closeNow = true)
    }
    val launch = pkg.takeIf { it.isNotEmpty() }?.let { context.packageManager.getLaunchIntentForPackage(it) }
        ?: Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY)
    start(launch)
    return Outcome(if (c.query != null) "Here's your gallery. Search it for ${c.query}." else "Here are your photos.", speak = false, closeNow = true)
}

internal fun CommandExecutor.storeSearch(query: String): Outcome {
    start(Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=" + Uri.encode(query) + "&c=apps")))
    return Outcome("Searching the app store for $query.", speak = false, closeNow = true)
}

/** Destination with home/work substituted, as navigate() does. */
internal fun CommandExecutor.place(dest: String): String = when (dest.lowercase().removePrefix("my ").trim()) {
    "home", "house", "my place" -> prefs.homeAddress.ifEmpty { dest }
    "work", "office", "the office", "job" -> prefs.workAddress.ifEmpty { dest }
    else -> dest
}

/** Route preview (distance, time, traffic) without starting turn-by-turn. */
internal fun CommandExecutor.routeOverview(dest: String): Outcome {
    val d = place(dest)
    val url = "https://www.google.com/maps/dir/?api=1&destination=" + Uri.encode(d)
    val i = Intent(Intent.ACTION_VIEW, Uri.parse(url))
    val maps = prefs.mapsApp.ifEmpty { AppResolver.GOOGLE_MAPS }
    if (maps == AppResolver.GOOGLE_MAPS && apps.isInstalled(maps)) i.setPackage(maps)
    else if (maps != AppResolver.GOOGLE_MAPS) return showMap(d)
    if (i.`package` == null) { openUrl(url); return Outcome("Here's the route to $dest.", speak = false, closeNow = true) }
    start(i)
    return Outcome("Here's the route to $dest.", speak = false, closeNow = true)
}

internal fun CommandExecutor.showMap(query: String): Outcome {
    val q = place(query)
    val i = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(q)))
    preferring(prefs.mapsApp, i)
    if (handled(i)) start(i)
    else openUrl("https://www.google.com/maps/search/?api=1&query=" + Uri.encode(q)) // no maps app: use the web
    return Outcome("Here's $query on the map.", speak = false, closeNow = true)
}
