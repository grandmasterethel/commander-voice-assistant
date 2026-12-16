package app.errand

import android.Manifest
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SwitchPreferenceCompat
import app.errand.keys.KeyTriggerService
import app.errand.wake.WakeWordService

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        setSupportActionBar(findViewById(R.id.toolbar))
        // Android 15+ draws edge to edge: keep the toolbar below the status bar and clear of cutouts.
        // The teal root shows through behind the status bar.
        val bars = androidx.core.view.WindowInsetsCompat.Type.systemBars() or
            androidx.core.view.WindowInsetsCompat.Type.displayCutout()
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main_root)) { v, insets ->
            val i = insets.getInsets(bars)
            v.setPadding(i.left, i.top, i.right, 0)
            insets
        }
        androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = false
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction().replace(R.id.settings_container, SettingsFragment()).commit()
        }
    }
}

class SettingsFragment : PreferenceFragmentCompat() {
    private companion object { const val OTHER_APP = "__other__" }
    private lateinit var apps: AppResolver

    private val wakePermissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result[Manifest.permission.RECORD_AUDIO] == true) {
            WakeWordService.start(requireContext())
        } else {
            findPreference<SwitchPreferenceCompat>(Prefs.WAKE_ENABLED)?.isChecked = false
            Toast.makeText(requireContext(), "The wake word needs microphone access.", Toast.LENGTH_LONG).show()
        }
    }
    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { refresh() }
    private val calendarWrite = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.all { it }) fillEventCalendars()
        else findPreference<SwitchPreferenceCompat>(Prefs.ADD_EVENTS_DIRECTLY)?.isChecked = false
    }

    /** Calendars that accept new events, for "Calendar for new events". */
    private fun fillEventCalendars() {
        val p = findPreference<ListPreference>(Prefs.EVENT_CALENDAR) ?: return
        val cals = if (Compat.granted(requireContext(), Manifest.permission.READ_CALENDAR)) writableCalendars(requireContext()) else emptyList()
        if (cals.isEmpty()) {
            p.entries = arrayOf("First available calendar"); p.entryValues = arrayOf("")
        } else {
            p.entries = cals.map { it.name }.toTypedArray(); p.entryValues = cals.map { it.id.toString() }.toTypedArray()
            if (p.value.isNullOrEmpty() || p.value !in p.entryValues) p.value = cals.first().id.toString()
        }
    }
    private val smsPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (!ok) Toast.makeText(requireContext(), "Without SMS permission, texts open for you to send. Signal and WhatsApp replies still work.", Toast.LENGTH_LONG).show()
    }
    private var chooseDevicesAfterPermission = false
    private val btPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (chooseDevicesAfterPermission) { chooseDevicesAfterPermission = false; chooseAnnounceDevices(); refresh(); return@registerForActivityResult }
        if (chooseWakeDevicesAfterPermission) { chooseWakeDevicesAfterPermission = false; chooseWakeDevices(); refresh(); return@registerForActivityResult }
        if (ok) app.errand.speech.BtAudio.init(requireContext())
        else Toast.makeText(requireContext(), "Without it, the car's voice button may not reach Commander. Listening through the car still works.", Toast.LENGTH_LONG).show()
        refresh()
    }
    private var placeToSave: String? = null
    private val locationPermission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        val place = placeToSave ?: return@registerForActivityResult
        if (r.values.any { it }) saveCurrentPlace(place)
        else Toast.makeText(requireContext(), "Commander needs your location to save it.", Toast.LENGTH_LONG).show()
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        Prefs(requireContext()) // migrates old settings before the screen reads them
        setPreferencesFromResource(R.xml.preferences, rootKey)
        apps = AppResolver(requireContext())

        fillApps(Prefs.MUSIC_APP, apps.musicApps(), "Ask each time / system default")
        fillApps(Prefs.MAPS_APP, apps.mapsApps(), "Google Maps if installed")
        fillApps(Prefs.CLOCK_APP, apps.clockApps(), "System default")
        fillApps(Prefs.CAMERA_APP, apps.cameraApps(), "System default")
        fillApps(Prefs.GALLERY_APP, apps.galleryApps(), "Google Photos if installed")
        fillApps(Prefs.VIDEO_APP, apps.videoApps(), "YouTube")
        fillApps(Prefs.BROWSER_APP, apps.browserApps(), "System default")
        fillApps(Prefs.CALENDAR_APP, apps.calendarApps(), "System default")
        fillNotesApps()
        fillApps(Prefs.SMS_APP, apps.smsApps(), "Default SMS app")
        fillMessengerApps()
        fillApps(Prefs.EMAIL_APP, apps.emailApps(), "System default")
        click("setup_write_settings") {
            startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.parse("package:${requireContext().packageName}")))
        }
        click("setup_dnd") { startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
        click("setup_notifications") { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        click("setup_bluetooth") {
            if (Compat.granted(requireContext(), Manifest.permission.BLUETOOTH_CONNECT)) refresh()
            else btPermission.launch(Manifest.permission.BLUETOOTH_CONNECT)
        }
        click("announce_devices") {
            if (!Compat.granted(requireContext(), Manifest.permission.BLUETOOTH_CONNECT)) {
                chooseDevicesAfterPermission = true
                btPermission.launch(Manifest.permission.BLUETOOTH_CONNECT)
            } else chooseAnnounceDevices()
        }
        click("wake_devices") {
            if (!Compat.granted(requireContext(), Manifest.permission.BLUETOOTH_CONNECT)) {
                chooseWakeDevicesAfterPermission = true
                btPermission.launch(Manifest.permission.BLUETOOTH_CONNECT)
            } else chooseWakeDevices()
        }
        findPreference<Preference>(Prefs.WAKE_WHEN)?.setOnPreferenceChangeListener { _, _ ->
            view?.post { refresh(); if (WakeWordService.running) WakeWordService.start(requireContext()) }; true
        }
        for (place in listOf("home", "work")) {
            findPreference<Preference>(if (place == "home") Prefs.HOME_ADDRESS else Prefs.WORK_ADDRESS)?.setOnPreferenceChangeListener { _, _ ->
                // A new address: find it on the map, unless the spot was saved by standing there.
                view?.post { if (Places.savedFrom(requireContext(), place) != "here") lookUpAddress(place, quietIfEmpty = true) }
                true
            }
        }
        click("place_home") { choosePlace("home") }
        click("place_work") { choosePlace("work") }
        click("place_reminders") { RemindersScreen.show(this) { refresh() } }
        fillEventCalendars()
        findPreference<SwitchPreferenceCompat>(Prefs.ADD_EVENTS_DIRECTLY)?.setOnPreferenceChangeListener { _, value ->
            if (value == true) calendarWrite.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR))
            true
        }
        findPreference<EditTextPreference>(Prefs.ROUTINES)?.apply {
            setOnBindEditTextListener { it.isSingleLine = false; it.minLines = 3 }
            summaryProvider = Preference.SummaryProvider<EditTextPreference> { p ->
                val r = Prefs.parseRoutines(p.text.orEmpty())
                if (r.isEmpty()) "None. Tap to add one" else r.keys.joinToString(" · ") { "\u201c$it\u201d" }
            }
        }
        setUpPrivacy()

        click("talk") { startActivity(Intent(requireContext(), AssistActivity::class.java)) }
        click("setup_assistant") { openDefaultApps() }
        click("setup_mic") { micPermission.launch(Manifest.permission.RECORD_AUDIO) }
        click("setup_accessibility") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        click("power_button") { openDefaultApps() }
        click("help") { showHelp() }
        findPreference<SwitchPreferenceCompat>(Prefs.AUTO_SEND)?.setOnPreferenceChangeListener { _, value ->
            if (value == true && ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED)
                smsPermission.launch(Manifest.permission.SEND_SMS)
            true
        }

        findPreference<SwitchPreferenceCompat>(Prefs.WAKE_ENABLED)?.setOnPreferenceChangeListener { p, value ->
            val turnOn = { wakePermissions.launch(Compat.existing(arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS))) }
            when {
                value != true -> { WakeWordService.stop(requireContext()); true }
                requireContext().getSystemService(android.os.BatteryManager::class.java).isCharging -> { turnOn(); true }
                else -> {
                    // Not plugged in: warn first, and only switch on if they confirm.
                    AlertDialog.Builder(requireContext())
                        .setTitle("Wake word uses a lot of battery")
                        .setMessage("Listening for the wake word keeps the microphone and processor running all the time. " +
                            "It isn't recommended unless the phone is plugged in, for example in the car or on a charger.\n\n" +
                            "The power button or assistant gesture opens Commander without using extra battery.")
                        .setPositiveButton("Turn on anyway") { _, _ -> (p as SwitchPreferenceCompat).isChecked = true; turnOn() }
                        .setNegativeButton(android.R.string.cancel, null)
                        .show()
                    false
                }
            }
        }
        for (key in listOf(Prefs.MIC_BOOST, Prefs.MIC_SOURCE)) findPreference<ListPreference>(key)?.setOnPreferenceChangeListener { _, _ ->
            view?.post { if (WakeWordService.running) WakeWordService.start(requireContext()) }
            true
        }
        findPreference<EditTextPreference>(Prefs.WAKE_PHRASE)?.setOnPreferenceChangeListener { _, value ->
            val ok = (value as String).trim().matches(Regex("[A-Za-z' ]{2,40}"))
            if (!ok) Toast.makeText(requireContext(), "Use plain English words, e.g. “hey commander”.", Toast.LENGTH_LONG).show()
            else view?.post { if (WakeWordService.running) WakeWordService.start(requireContext()) }
            ok
        }
        findPreference<ListPreference>(Prefs.BUTTON_TRIGGER)?.setOnPreferenceChangeListener { _, value ->
            if (value != "off" && !accessibilityEnabled()) {
                Toast.makeText(requireContext(), "Turn on “Commander button trigger” on the next screen.", Toast.LENGTH_LONG).show()
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            true
        }
        click("extra_models") { ModelSettings.show(this) { refresh() } }
        findPreference<ListPreference>(Prefs.VOICE)?.setOnPreferenceChangeListener { _, value ->
            app.errand.speech.ExtraModels.voiceById(value as String)?.let { m ->
                if (!app.errand.speech.ExtraModels.installed(requireContext(), m)) {
                    ModelSettings.manage(this, m) { refresh() }
                    return@setOnPreferenceChangeListener false // set once the download finishes
                }
            }
            true
        }
        findPreference<ListPreference>(Prefs.RECOGNIZER)?.setOnPreferenceChangeListener { _, value ->
            app.errand.speech.ExtraModels.byId(value as String)?.let { m ->
                if (!app.errand.speech.ExtraModels.installed(requireContext(), m)) {
                    ModelSettings.manage(this, m) { refresh() }
                    return@setOnPreferenceChangeListener false // set once the download finishes
                }
            }
            if (value == "futo" && app.errand.speech.FutoListener.intent().resolveActivity(requireContext().packageManager) == null) {
                Toast.makeText(requireContext(), "FUTO Voice Input isn't installed; Commander will use the phone's recognizer until it is.", Toast.LENGTH_LONG).show()
            }
            true
        }
    }

    override fun onResume() { super.onResume(); refresh() }

    private fun setUpPrivacy() {
        val pref = findPreference<ListPreference>(Prefs.PRIVACY) ?: return
        pref.summaryProvider = Preference.SummaryProvider<ListPreference> { p ->
            if (BuildConfig.OFFLINE) "Offline build: Commander has no internet permission, so it can't go online at all"
            else when (Privacy.from(p.value)) {
                Privacy.STANDARD -> "Standard. Uses Google services where they work best"
                Privacy.NO_GOOGLE -> "No Google. Nothing goes to Google unless you choose a Google app yourself"
                Privacy.OFFLINE -> "Offline. Commander makes no network requests and avoids Google"
            }
        }
        if (BuildConfig.OFFLINE) {
            pref.isEnabled = false
            listOf(Prefs.ONLINE_LOOKUPS, Prefs.YTM_LOOKUP, Prefs.FALLBACK_SEARCH, Prefs.TEMP_UNIT)
                .forEach { findPreference<Preference>(it)?.isEnabled = false }
            // First run of the offline build: set everything up for it once.
            val sp = preferenceManager.sharedPreferences!!
            if (!sp.getBoolean("offline_applied", false)) {
                Privacy.apply(requireContext(), Privacy.OFFLINE)
                sp.edit().putBoolean("offline_applied", true).apply()
                syncFromStorage()
            }
            return
        }
        pref.setOnPreferenceChangeListener { _, value ->
            val level = Privacy.from(value as String)
            val changes = Privacy.apply(requireContext(), level)
            syncFromStorage()
            AlertDialog.Builder(requireContext())
                .setTitle(when (level) { Privacy.STANDARD -> "Standard"; Privacy.NO_GOOGLE -> "No Google"; Privacy.OFFLINE -> "Offline" })
                .setMessage((listOf(when (level) {
                    Privacy.STANDARD -> "Commander will use whatever works best, including Google services."
                    Privacy.NO_GOOGLE -> "Commander won't send anything to Google: no Google speech recognition, search, maps or YouTube defaults. Any app you pick yourself is still used."
                    Privacy.OFFLINE -> "Commander itself won't use the internet: no weather, dictionary or music lookups, and only offline speech recognition. Apps you open, such as a browser, can still go online. For a guarantee, use the Commander Offline build, which has no internet permission at all."
                }) + (if (changes.size > 1) listOf("", "Changed:") + changes.filterNot { it.startsWith("Privacy:") }.map { "• $it" } else emptyList()))
                    .joinToString("\n"))
                .setPositiveButton("OK", null)
                .show()
            false // apply() already saved it
        }
    }

    /** Settings changed behind the preference objects' backs (by Privacy.apply): reload what they show. */
    private fun syncFromStorage() {
        val sp = preferenceManager.sharedPreferences!!
        fun walk(group: androidx.preference.PreferenceGroup) {
            for (i in 0 until group.preferenceCount) when (val p = group.getPreference(i)) {
                is androidx.preference.PreferenceGroup -> walk(p)
                is ListPreference -> sp.getString(p.key, null)?.let { if (p.value != it) p.value = it }
                is SwitchPreferenceCompat -> if (sp.contains(p.key)) p.isChecked = sp.getBoolean(p.key, p.isChecked)
            }
        }
        walk(preferenceScreen)
    }

    override fun onViewCreated(view: android.view.View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        // Keep the last settings clear of the navigation bar (Android 15+ is edge to edge).
        listView.clipToPadding = false
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(listView) { v, insets ->
            v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight,
                insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom)
            insets
        }
    }

    private fun refresh() {
        val ctx = requireContext()
        val isAssistant = ctx.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_ASSISTANT)
        findPreference<Preference>("setup_assistant")?.summary =
            if (isAssistant) "✓ Commander is your digital assistant" else "Not set. Tap, then choose Digital assistant app → Commander"
        val mic = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        findPreference<Preference>("setup_mic")?.apply {
            summary = if (mic) "✓ Granted" else "Not granted. Tap to allow"
            isEnabled = !mic
        }
        findPreference<Preference>("setup_accessibility")?.summary =
            if (accessibilityEnabled()) "✓ On" else "Off. Needed for volume-key triggers"
        findPreference<Preference>("setup_write_settings")?.summary =
            if (Settings.System.canWrite(ctx)) "✓ Commander can change brightness and auto-rotate"
            else "Tap and turn on \u201cModify system settings\u201d so Commander can change brightness and auto-rotate"
        findPreference<Preference>("setup_dnd")?.summary =
            if (ctx.getSystemService(android.app.NotificationManager::class.java).isNotificationPolicyAccessGranted) "✓ Commander can switch silent mode and Do Not Disturb"
            else "Tap and allow Commander so it can switch silent mode and Do Not Disturb"
        for (place in listOf("home", "work")) findPreference<Preference>("place_$place")?.summary =
            if (Places.savedFrom(ctx, place) == "address") "✓ Found from your $place address: " + Places.savedLabel(ctx, place).split(", ").take(3).joinToString(", ")
            else if (Places.isSaved(ctx, place)) "✓ Saved from your location. Used for place reminders and journey times"
            else "Not set. Type the $place address above, or tap to use where you are now (needed for “remind me when I get ${if (place == "home") "home" else "to work"}”)"
        findPreference<Preference>("announce_devices")?.summary = Prefs(ctx).announceDevices.let { d ->
            if (d.isEmpty()) "Off. Tap to choose your car (or headphones): when a message arrives while it's connected, Commander asks \u201cShall I read it?\u201d"
            else "While connected to ${d.joinToString(", ")}: \u201cNew message from Sam. Shall I read it?\u201d"
        }
        findPreference<Preference>("setup_notifications")?.summary =
            if (MediaListener.enabled(ctx)) "✓ Commander can read out your messages and notifications when you ask"
            else "Tap and allow Commander, so you can say “read my messages”"
        findPreference<Preference>("setup_bluetooth")?.summary =
            if (Compat.granted(ctx, Manifest.permission.BLUETOOTH_CONNECT))
                "✓ The car's voice button can start Commander"
            else "Tap to allow Nearby devices, so the voice button on your steering wheel can start Commander"
        findPreference<Preference>("place_reminders")?.summary = RemindersScreen.summary(this)
        Prefs(ctx).let { pr ->
            findPreference<Preference>("wake_devices")?.apply {
                isVisible = pr.wakeWhen == "bluetooth" || pr.wakeWhen == "either"
                summary = pr.wakeDevices.ifEmpty { null }?.joinToString(", ") ?: "None chosen. Tap to choose your car"
            }
        }
        findPreference<Preference>("extra_models")?.apply { isVisible = !BuildConfig.OFFLINE; summary = ModelSettings.summary(this@SettingsFragment) }
        findPreference<ListPreference>(Prefs.RECOGNIZER)?.let { lp -> Prefs(ctx).recognizer.let { if (lp.value != it) lp.value = it } }
        // A chosen voice that isn't downloaded (or is an older version): show the phone's voice, so choosing it again offers the download.
        app.errand.speech.ExtraModels.voiceById(Prefs(ctx).voice)?.takeIf { !app.errand.speech.ExtraModels.installed(ctx, it) }?.let {
            androidx.preference.PreferenceManager.getDefaultSharedPreferences(ctx).edit().putString(Prefs.VOICE, "system").apply()
        }
        findPreference<ListPreference>(Prefs.VOICE)?.let { lp -> Prefs(ctx).voice.let { if (lp.value != it) lp.value = it } }
        findPreference<SwitchPreferenceCompat>(Prefs.WAKE_ENABLED)?.summary =
            "Uses a lot of battery: the microphone and processor stay on. Best only when the phone is plugged in." +
                if (!isAssistant) " Works best with Commander as the default assistant, so it can open over other apps." else ""
    }

    private var chooseWakeDevicesAfterPermission = false

    /** Pick the Bluetooth devices (the car) the wake word listens with, when "When to listen" uses them. */
    @android.annotation.SuppressLint("MissingPermission")
    private fun chooseWakeDevices() {
        val ctx = requireContext()
        val prefs = Prefs(ctx)
        val bonded = runCatching {
            ctx.getSystemService(android.bluetooth.BluetoothManager::class.java).adapter?.bondedDevices.orEmpty().mapNotNull { it.name }
        }.getOrDefault(emptyList())
        val names = (bonded + Announcer.connectedNames(ctx) + prefs.wakeDevices).distinct().sorted()
        if (names.isEmpty()) {
            Toast.makeText(ctx, "No Bluetooth devices found. Pair your car first, or allow Nearby devices.", Toast.LENGTH_LONG).show()
            return
        }
        val checked = names.map { it in prefs.wakeDevices }.toBooleanArray()
        AlertDialog.Builder(ctx)
            .setTitle("Listen for the wake word while connected to")
            .setMultiChoiceItems(names.toTypedArray(), checked) { _, i, on -> checked[i] = on }
            .setPositiveButton("OK") { _, _ ->
                prefs.wakeDevices = names.filterIndexed { i, _ -> checked[i] }.toSet()
                if (WakeWordService.running) WakeWordService.start(ctx)
                refresh()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /** Pick the Bluetooth devices (the car) that make Commander offer to read new messages. */
    @android.annotation.SuppressLint("MissingPermission")
    private fun chooseAnnounceDevices() {
        val ctx = requireContext()
        val prefs = Prefs(ctx)
        val bonded = runCatching {
            ctx.getSystemService(android.bluetooth.BluetoothManager::class.java).adapter?.bondedDevices.orEmpty()
                .mapNotNull { it.name }
        }.getOrDefault(emptyList())
        val names = (bonded + Announcer.connectedNames(ctx) + prefs.announceDevices).distinct().sorted()
        if (names.isEmpty()) {
            Toast.makeText(ctx, "No Bluetooth devices found. Pair your car first, or allow Nearby devices.", Toast.LENGTH_LONG).show()
            return
        }
        val checked = names.map { it in prefs.announceDevices }.toBooleanArray()
        AlertDialog.Builder(ctx)
            .setTitle("Offer to read new messages while connected to")
            .setMultiChoiceItems(names.toTypedArray(), checked) { _, i, on -> checked[i] = on }
            .setPositiveButton("OK") { _, _ ->
                prefs.announceDevices = names.filterIndexed { i, _ -> checked[i] }.toSet()
                if (prefs.announceDevices.isNotEmpty() && !MediaListener.enabled(ctx)) {
                    Toast.makeText(ctx, "Also allow notification access for Commander, so it can see new messages.", Toast.LENGTH_LONG).show()
                    startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }
                refresh()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /** Home or work as a point on the map, for "remind me when I get home" and journey times. */
    private fun choosePlace(place: String) {
        val ctx = requireContext()
        val options = arrayOf("Use where I am now", "Look up the $place address")
        AlertDialog.Builder(ctx)
            .setTitle("${place.replaceFirstChar { it.uppercase() }} location")
            .setItems(options) { _, which ->
                if (which == 0) {
                    placeToSave = place
                    locationPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                } else lookUpAddress(place, quietIfEmpty = false)
            }
            .show()
    }

    /** Finds the typed address on the map and saves it, saying what was found (or that nothing was). */
    private fun lookUpAddress(place: String, quietIfEmpty: Boolean) {
        val ctx = requireContext().applicationContext
        val prefs = Prefs(ctx)
        val address = if (place == "home") prefs.homeAddress else prefs.workAddress
        if (address.isEmpty()) {
            if (!quietIfEmpty) Toast.makeText(ctx, "Type the $place address first (just above).", Toast.LENGTH_LONG).show()
            return
        }
        if (prefs.privacy.offline) {
            Toast.makeText(ctx, "Looking up an address needs the internet, and your privacy level is Offline. Use “where I am now” instead.", Toast.LENGTH_LONG).show()
            return
        }
        Toast.makeText(ctx, "Looking up your $place address…", Toast.LENGTH_SHORT).show()
        Thread {
            val found = runCatching { Places.lookUpAddress(ctx, place) }.getOrNull()
            view?.post {
                if (!isAdded) return@post
                AlertDialog.Builder(requireContext())
                    .setTitle(if (found != null) "Found your $place" else "Couldn't find that address")
                    .setMessage(found?.let { "$it\n\nIf that's wrong, add the town and postcode to the address, or stand there and choose “Use where I am now”." }
                        ?: "OpenStreetMap didn't recognise “$address”. Try adding the town and postcode, or check the spelling. " +
                            "Or, when you're there, choose “Use where I am now”.")
                    .setPositiveButton(android.R.string.ok, null).show()
                refresh()
            }
        }.start()
    }

    private fun saveCurrentPlace(place: String) {
        val ctx = requireContext().applicationContext
        Toast.makeText(ctx, "Finding where you are…", Toast.LENGTH_SHORT).show()
        Thread {
            val spot = Places.current(ctx, maxAgeMs = 60_000L, timeoutMs = 20_000L)
            view?.post {
                if (spot == null) Toast.makeText(ctx, "Couldn't get your location. Is location turned on?", Toast.LENGTH_LONG).show()
                else { Places.save(ctx, place, spot); Toast.makeText(ctx, "Saved this spot as $place.", Toast.LENGTH_SHORT).show() }
                refresh()
            }
        }.start()
    }

    private fun accessibilityEnabled(): Boolean {
        val me = ComponentName(requireContext(), KeyTriggerService::class.java).flattenToString()
        val enabled = Settings.Secure.getString(requireContext().contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return enabled.split(':').any { it.equals(me, ignoreCase = true) }
    }

    private fun openDefaultApps() {
        runCatching { startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) }
            .onFailure { startActivity(Intent(Settings.ACTION_SETTINGS)) }
    }

    private fun click(key: String, action: () -> Unit) {
        findPreference<Preference>(key)?.setOnPreferenceClickListener { action(); true }
    }

    private fun fillApps(key: String, list: List<AppResolver.App>, defaultLabel: String) {
        findPreference<ListPreference>(key)?.apply {
            entries = (listOf(defaultLabel) + list.map { it.label }).toTypedArray()
            entryValues = (listOf("") + list.map { it.pkg }).toTypedArray()
            if (value == null) value = ""
            summaryProvider = Preference.SummaryProvider<ListPreference> { p ->
                list.firstOrNull { it.pkg == p.value }?.label ?: defaultLabel
            }
        }
    }

    /** Notes apps, plus "Other app…" to pick from every app that accepts text. */
    private fun fillNotesApps() = fillWithOther(Prefs.NOTES_APP, apps.notesApps(), "Ask each time", "Save notes with")

    /** Known chat apps that are installed, plus "Other app…". */
    private fun fillMessengerApps() =
        fillWithOther(Prefs.MESSENGER_APP, Messengers.installedApps(requireContext()), "Same as text messages (SMS)", "Send messages with")

    /** [list], plus the saved app if it isn't in it, plus "Other app…" to choose from every app that accepts text. */
    private fun fillWithOther(key: String, list: List<AppResolver.App>, defaultLabel: String, otherTitle: String) {
        val pref = findPreference<ListPreference>(key) ?: return
        val saved = pref.value.orEmpty()
        val shown = if (saved.isEmpty() || list.any { it.pkg == saved }) list
            else list + listOfNotNull(apps.label(saved)?.let { AppResolver.App(saved, it) })
        fillApps(key, shown, defaultLabel)
        pref.entries = pref.entries + "Other app…"
        pref.entryValues = pref.entryValues + OTHER_APP
        pref.setOnPreferenceChangeListener { p, value ->
            if (value != OTHER_APP) return@setOnPreferenceChangeListener true
            val all = apps.shareTargets()
            AlertDialog.Builder(requireContext())
                .setTitle(otherTitle)
                .setItems(all.map { it.label }.toTypedArray()) { _, i ->
                    (p as ListPreference).value = all[i].pkg
                    fillWithOther(key, list, defaultLabel, otherTitle)
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
            false
        }
    }

    /** Repeating place reminders: tap one to stop it. */
    private fun showHelp() {
        AlertDialog.Builder(requireContext())
            .setTitle("Things you can say")
            .setMessage(
                """
                Timers
                  • Set a timer for 10 minutes
                  • Set a pasta timer for 8 minutes
                  • Remind me in 20 minutes to move the laundry
                  • Cancel the timer · Show my timers

                Alarms
                  • Set an alarm for 6:30 am
                  • Wake me up at 7 every weekday
                  • Set an alarm for 45 minutes from now
                  • Alarm at 8 called take medicine
                  • Snooze · Cancel my alarm · Show my alarms

                Music
                  • Play some music
                  • Play Radiohead on Spotify
                  • Play Hey Jude by The Beatles
                  • Play the album Rumours
                  • Play my workout playlist on YouTube Music
                  • Pause · Resume · Skip · Previous song

                Navigation
                  • Navigate to 1600 Amphitheatre Parkway
                  • Take me home · Directions to work
                  • How do I get to the library by foot
                  • Map of Paris · Where is the Eiffel Tower
                  • Nearest gas station · Coffee near me
                  • How far is Boston · How long to get to work
                  • Traffic to work

                Phone
                  • Turn on the flashlight · Flashlight off
                  • Volume up · Set volume to 40% · Mute
                  • Brightness down · Set brightness to 70%
                  • Turn on Wi-Fi / Bluetooth / NFC
                  • Put my phone on vibrate · Turn on Do Not Disturb
                  • Take a picture · Take a selfie · Record a video
                  • Take a screenshot · Lock the phone
                  • Battery level

                People
                  • Call Mom · Call 555 123 4567
                  • Text Sam I'm running late (your SMS app)
                  • Message Alex saying on my way (your messenger)
                  • Send a WhatsApp to Alex saying on my way
                  • Send a Telegram message to Bob (I'll ask what it says)
                  • Email Jo about dinner
                  (Messages and emails open ready to send; you press send.)

                Calendar, reminders and notes
                  • Add dentist appointment tomorrow at 3 pm
                  • What's on my calendar today
                  • When's my next meeting · Where's my next meeting
                  • Remind me to call the bank at 5 pm
                  • Remind me tomorrow morning to water the plants
                  • Remind me to call Mum when I get home
                  • Remind me to buy eggs when I go to the supermarket
                  • If I go near a CVS, remind me to get my prescription
                  • Remind me to start dinner when I'm an hour from home
                  • Remind me to buy milk when I leave work
                  • Note to self: buy more coffee · Start a shopping list

                Answers
                  • What time is it · What's the date
                  • What's the weather · Will it rain tomorrow
                  • What's 15% of 80 · Square root of 144
                  • Define serendipity · Synonyms for happy
                  • Search for pizza recipes · Show me pictures of otters
                  • How many cups in a litre · 5 miles in km
                  • 30 degrees in Fahrenheit · 50 dollars in euros
                  • Flip a coin · Roll two dice · Pick a number from 1 to 10

                Messages and notifications
                  • Read my messages · Any new messages on Signal
                  • Read my notifications · Read my texts from Sam
                  After reading a message: "Do you wish to reply?"
                  Say yes, wait for the bing, say your message, then
                  confirm with yes to send it (through the app's own reply button).
                  (Needs notification access.)

                Several at once
                  • Turn on the flashlight and set a timer for 5 minutes
                  • Take me home and then play some music
                  • Routines: say “good morning”, or make your own in settings

                In the car
                  • With a Bluetooth car kit connected, Commander listens through
                    the car's microphone and answers through its speakers.
                  • The steering-wheel voice button can start it too.

                Apps and web
                  • Open Calculator · Open Wi-Fi settings
                  • Go to wikipedia.org
                  • Play videos of cats on YouTube
                  • Show my photos from Paris
                """.trimIndent(),
            )
            .setPositiveButton("OK", null)
            .show()
    }
}
