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
    builtInPages[key]?.let { start(Intent(it)); return Outcome(tr(R.string.apps_opening, name.lowercase()), speak = false, closeNow = true) }
    val pm = context.packageManager
    val launchable = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), PackageManager.MATCH_ALL)
        .filter { it.activityInfo.packageName != context.packageName }
        .map { it to it.loadLabel(pm).toString() }
    val (hit, label) = Fuzzy.best(name, launchable, 0.78) { it.second }
        ?: Fuzzy.best(name, launchable, 0.7) { it.first.activityInfo.packageName.substringAfterLast('.') }
        ?: return Outcome(tr(R.string.apps_i_couldn_t_find_an_app, name), kind = Kind.FAILED)
    start(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        .setClassName(hit.activityInfo.packageName, hit.activityInfo.name)
        .addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED))
    return Outcome(tr(R.string.apps_opening, label), speak = false, closeNow = true)
}

internal fun CommandExecutor.playVideo(query: String): Outcome {
    if (prefs.privacy.noGoogle && prefs.videoApp.isEmpty()) {
        // Prefer a YouTube front end that doesn't use Google's app; otherwise a non-Google video search.
        val alt = apps.videoApps().firstOrNull { !Privacy.isGoogle(it.pkg) }
        if (alt == null) return openUrl("https://duckduckgo.com/?ia=videos&iax=videos&q=" + Uri.encode(query))
            .copy(message = tr(R.string.apps_here_are_videos_of, query))
        return searchIn(alt.pkg, query) ?: openUrl("https://duckduckgo.com/?ia=videos&iax=videos&q=" + Uri.encode(query))
    }
    val url = "https://www.youtube.com/results?search_query=" + Uri.encode(query)
    val pkg = prefs.videoApp.ifEmpty { AppResolver.YOUTUBE }
    val i = Intent(Intent.ACTION_VIEW, Uri.parse(url))
    if (pkg == AppResolver.YOUTUBE && apps.isInstalled(pkg)) i.setPackage(pkg)
    else if (pkg != AppResolver.YOUTUBE) {
        // Other video apps: hand them a search and let them pick.
        val search = Intent(Intent.ACTION_SEARCH).setPackage(pkg).putExtra(android.app.SearchManager.QUERY, query)
        if (search.resolveActivity(context.packageManager) != null) { start(search); return Outcome(tr(R.string.apps_searching_for, query), speak = false, closeNow = true) }
    }
    start(i)
    return Outcome(tr(R.string.apps_here_are_videos_of, query), speak = false, closeNow = true)
}

/** Hand a search to [pkg], or to a YouTube link it claims; null if it takes neither. */
private fun CommandExecutor.searchIn(pkg: String, query: String): Outcome? {
    val search = Intent(Intent.ACTION_SEARCH).setPackage(pkg).putExtra(android.app.SearchManager.QUERY, query)
    val link = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(query))).setPackage(pkg)
    val i = listOf(search, link).firstOrNull { it.resolveActivity(context.packageManager) != null } ?: return null
    start(i)
    return Outcome(tr(R.string.apps_searching_for, query), speak = false, closeNow = true)
}

internal fun CommandExecutor.showPhotos(c: Command.ShowPhotos): Outcome {
    val googlePhotosOk = !prefs.privacy.noGoogle && apps.isInstalled(AppResolver.GOOGLE_PHOTOS)
    val pkg = prefs.galleryApp.ifEmpty { if (googlePhotosOk) AppResolver.GOOGLE_PHOTOS else "" }
    if (c.query != null && pkg == AppResolver.GOOGLE_PHOTOS) {
        // Google Photos understands places, people, things and dates in its search.
        start(Intent(Intent.ACTION_VIEW, Uri.parse("https://photos.google.com/search/" + Uri.encode(c.query))).setPackage(pkg))
        return Outcome(tr(R.string.apps_here_are_your_photos_of, c.query), speak = false, closeNow = true)
    }
    val launch = pkg.takeIf { it.isNotEmpty() }?.let { context.packageManager.getLaunchIntentForPackage(it) }
        ?: Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY)
    start(launch)
    return Outcome(if (c.query != null) tr(R.string.apps_here_s_your_gallery_search_it, c.query) else tr(R.string.apps_here_are_your_photos), speak = false, closeNow = true)
}

internal fun CommandExecutor.storeSearch(query: String): Outcome {
    val i = Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=" + Uri.encode(query) + "&c=apps"))
    if (prefs.privacy.noGoogle) {
        // F-Droid and other stores also understand market:// links.
        context.packageManager.queryIntentActivities(i, 0).map { it.activityInfo.packageName }
            .firstOrNull { !Privacy.isGoogle(it) }?.let { i.setPackage(it) }
    }
    start(i)
    return Outcome(tr(R.string.apps_searching_the_app_store_for, query), speak = false, closeNow = true)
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
    val maps = prefs.mapsApp.ifEmpty { if (!prefs.privacy.noGoogle) AppResolver.GOOGLE_MAPS else if (apps.isInstalled(AppResolver.VELA)) AppResolver.VELA else "" }
    if (maps.isEmpty()) return showMap(d)
    // Vela opens the same directions link on its route screen, with times and traffic.
    if (AppResolver.isVela(maps) && apps.isInstalled(maps)) { start(i.setPackage(maps)); return Outcome(tr(R.string.apps_here_s_the_route_to, d), speak = false, closeNow = true) }
    if (maps == AppResolver.GOOGLE_MAPS && apps.isInstalled(maps)) i.setPackage(maps)
    else if (maps != AppResolver.GOOGLE_MAPS) return showMap(d)
    if (i.`package` == null) { openUrl(url); return Outcome(tr(R.string.apps_here_s_the_route_to, dest), speak = false, closeNow = true) }
    start(i)
    return Outcome(tr(R.string.apps_here_s_the_route_to, dest), speak = false, closeNow = true)
}

internal fun CommandExecutor.showMap(query: String): Outcome {
    val q = place(query)
    val i = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(q)))
    preferring(prefs.mapsApp, i)
    if (handled(i)) start(i)
    else openUrl(webMapUrl(q)) // no maps app: use the web
    return Outcome(tr(R.string.apps_here_s_on_the_map, query), speak = false, closeNow = true)
}

/** Map search on the web: OpenStreetMap in No Google mode, otherwise Google Maps. */
internal fun CommandExecutor.webMapUrl(q: String): String =
    if (prefs.privacy.noGoogle) "https://www.openstreetmap.org/search?query=" + Uri.encode(q)
    else "https://www.google.com/maps/search/?api=1&query=" + Uri.encode(q)
