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

class MainActivity : AppCompatActivity(), PreferenceFragmentCompat.OnPreferenceStartScreenCallback {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Prefs(this).watchAddress.isNotEmpty()) app.errand.watch.WatchLinkService.update(this)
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
        // The toolbar names the sub-screen that's open.
        supportFragmentManager.addOnBackStackChangedListener { updateTitle() }
        updateTitle()
    }

    private fun updateTitle() {
        val n = supportFragmentManager.backStackEntryCount
        val title = if (n == 0) null else supportFragmentManager.getBackStackEntryAt(n - 1).name
        supportActionBar?.title = title ?: this.title
        supportActionBar?.setDisplayHomeAsUpEnabled(n > 0)
    }

    override fun onSupportNavigateUp(): Boolean { supportFragmentManager.popBackStack(); return true }

    /** A sub-screen of settings: the same fragment, rooted at that screen. */
    override fun onPreferenceStartScreen(caller: PreferenceFragmentCompat, pref: androidx.preference.PreferenceScreen): Boolean {
        val f = SettingsFragment().apply { arguments = Bundle().apply { putString(PreferenceFragmentCompat.ARG_PREFERENCE_ROOT, pref.key) } }
        supportFragmentManager.beginTransaction().replace(R.id.settings_container, f)
            .addToBackStack(pref.title?.toString()).commit()
        return true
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
            Toast.makeText(requireContext(), tr(R.string.main_activ_the_wake_word_needs_microphone_access), Toast.LENGTH_LONG).show()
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
            p.entries = arrayOf(tr(R.string.main_activ_first_available_calendar)); p.entryValues = arrayOf("")
        } else {
            p.entries = cals.map { it.name }.toTypedArray(); p.entryValues = cals.map { it.id.toString() }.toTypedArray()
            if (p.value.isNullOrEmpty() || p.value !in p.entryValues) p.value = cals.first().id.toString()
        }
    }
    private val smsPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (!ok) Toast.makeText(requireContext(), tr(R.string.main_activ_without_sms_permission_texts_open_for), Toast.LENGTH_LONG).show()
    }
    private var chooseDevicesAfterPermission = false
    private val btPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (chooseDevicesAfterPermission) { chooseDevicesAfterPermission = false; chooseAnnounceDevices(); refresh(); return@registerForActivityResult }
        if (chooseWakeDevicesAfterPermission) { chooseWakeDevicesAfterPermission = false; chooseWakeDevices(); refresh(); return@registerForActivityResult }
        if (chooseWatchAfterPermission) { chooseWatchAfterPermission = false; if (ok) { chooseWatch(); refresh(); return@registerForActivityResult } }
        if (ok) app.errand.speech.BtAudio.init(requireContext())
        else Toast.makeText(requireContext(), tr(R.string.main_activ_without_it_the_car_s_voice), Toast.LENGTH_LONG).show()
        refresh()
    }
    private var placeToSave: String? = null
    private val locationPermission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        val place = placeToSave ?: return@registerForActivityResult
        if (r.values.any { it }) saveCurrentPlace(place)
        else Toast.makeText(requireContext(), tr(R.string.main_activ_commander_needs_your_location_to_save), Toast.LENGTH_LONG).show()
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        Prefs(requireContext()) // migrates old settings before the screen reads them
        setPreferencesFromResource(R.xml.preferences, rootKey)
        apps = AppResolver(requireContext())

        fillApps(Prefs.MUSIC_APP, apps.musicApps(), tr(R.string.main_activ_ask_each_time_system_default))
        fillApps(Prefs.PODCAST_APP, apps.podcastApps(), tr(R.string.main_activ_first_podcast_app))
        fillApps(Prefs.SONG_ID_APP, apps.songIdApps(), tr(R.string.song_id_first_installed))
        fillApps(Prefs.MAPS_APP, apps.mapsApps(), tr(R.string.main_activ_google_maps_if_installed))
        fillApps(Prefs.RIDE_APP, apps.rideApps(), tr(R.string.ride_first_installed))
        fillApps(Prefs.CLOCK_APP, apps.clockApps(), tr(R.string.main_activ_system_default))
        fillApps(Prefs.CAMERA_APP, apps.cameraApps(), tr(R.string.main_activ_system_default))
        fillWithOther(Prefs.GALLERY_APP, apps.galleryApps(), tr(R.string.main_activ_google_photos_if_installed), tr(R.string.pref_gallery_app_title)) { apps.launcherApps() }
        fillApps(Prefs.VIDEO_APP, apps.videoApps(), "YouTube")
        fillApps(Prefs.BROWSER_APP, apps.browserApps(), tr(R.string.main_activ_system_default))
        fillApps(Prefs.CALENDAR_APP, apps.calendarApps(), tr(R.string.main_activ_system_default))
        fillNotesApps()
        fillApps(Prefs.SMS_APP, apps.smsApps(), tr(R.string.main_activ_default_sms_app))
        fillMessengerApps()
        fillApps(Prefs.EMAIL_APP, apps.emailApps(), tr(R.string.main_activ_system_default))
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
        click("watch") {
            if (!Compat.granted(requireContext(), Manifest.permission.BLUETOOTH_CONNECT)) {
                chooseWatchAfterPermission = true
                btPermission.launch(Manifest.permission.BLUETOOTH_CONNECT)
            } else chooseWatch()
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
                if (r.isEmpty()) tr(R.string.main_activ_none_tap_to_add_one) else r.keys.joinToString(" · ") { "\u201c$it\u201d" }
            }
        }
        setUpPrivacy()

        click("talk") { startActivity(Intent(requireContext(), AssistActivity::class.java)) }
        click("setup_assistant") { openDefaultApps() }
        click("setup_mic") { micPermission.launch(Manifest.permission.RECORD_AUDIO) }
        click("setup_accessibility") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        click("android_access") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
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
                        .setTitle(tr(R.string.main_activ_wake_word_uses_a_lot_of))
                        .setMessage(tr(R.string.main_activ_listening_for_the_wake_word_keeps) +
                            tr(R.string.main_activ_it_isn_t_recommended_unless_the) +
                            tr(R.string.main_activ_the_power_button_or_assistant_gesture))
                        .setPositiveButton(tr(R.string.main_activ_turn_on_anyway)) { _, _ -> (p as SwitchPreferenceCompat).isChecked = true; turnOn() }
                        .setNegativeButton(android.R.string.cancel, null)
                        .show()
                    false
                }
            }
        }
        for (key in listOf(Prefs.MIC_BOOST, Prefs.MIC_SOURCE, Prefs.WAKE_SENSITIVITY)) findPreference<ListPreference>(key)?.setOnPreferenceChangeListener { _, _ ->
            view?.post { if (WakeWordService.running) WakeWordService.start(requireContext()) }
            true
        }
        findPreference<EditTextPreference>(Prefs.WAKE_PHRASE)?.setOnPreferenceChangeListener { _, value ->
            val ok = (value as String).trim().matches(Regex("[A-Za-z' ]{2,40}"))
            if (!ok) Toast.makeText(requireContext(), tr(R.string.main_activ_use_plain_english_words_e_g), Toast.LENGTH_LONG).show()
            else view?.post { if (WakeWordService.running) WakeWordService.start(requireContext()) }
            ok
        }
        findPreference<ListPreference>(Prefs.BUTTON_TRIGGER)?.setOnPreferenceChangeListener { _, value ->
            if (value != "off" && !accessibilityEnabled()) {
                Toast.makeText(requireContext(), tr(R.string.main_activ_turn_on_commander_button_trigger_on), Toast.LENGTH_LONG).show()
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            true
        }
        findPreference<ListPreference>("language")?.setOnPreferenceChangeListener { _, value ->
            val tag = value as String
            androidx.appcompat.app.AppCompatDelegate.setApplicationLocales(
                if (tag.isEmpty()) androidx.core.os.LocaleListCompat.getEmptyLocaleList() else androidx.core.os.LocaleListCompat.forLanguageTags(tag))
            true
        }
        click("language_model") { languageModel() }
        click("extra_models") { ModelSettings.show(this) { refresh() } }
        click(Prefs.VOICE) { VoiceSettings.show(this) { refresh() } }
        click(Prefs.HOME_ASSISTANT) { HomeAssistantSettings.show(this) { refresh() } }
        click("tasks_org") {
            if (TasksOrg.allowed(requireContext())) refreshTasks(choose = true) else tasksPermission.launch(TasksOrg.PERMISSIONS.toTypedArray())
        }
        refreshTasks()
        click(Prefs.NEXTCLOUD) { NextcloudSettings.show(this) { refresh() } }
        findPreference<ListPreference>(Prefs.RECOGNIZER)?.setOnPreferenceChangeListener { _, value ->
            app.errand.speech.ExtraModels.resolve(value as String, Lang.code)?.let { m ->
                if (!app.errand.speech.ExtraModels.installed(requireContext(), m)) {
                    ModelSettings.manage(this, m) { refresh() }
                    return@setOnPreferenceChangeListener false // set once the download finishes
                }
            }
            if (value == "futo" && app.errand.speech.FutoListener.intent().resolveActivity(requireContext().packageManager) == null) {
                Toast.makeText(requireContext(), tr(R.string.main_activ_futo_voice_input_isn_t_installed), Toast.LENGTH_LONG).show()
            }
            true
        }
    }

    override fun onResume() { super.onResume(); refresh() }


    /** Kroko for Commander's language: the offline recognizer. */
    private fun kroko() = app.errand.speech.ExtraModels.kroko001(Lang.code)

    /** Offline speech model: Kroko, downloaded, used and deleted in its own dialog. */
    private fun languageModel() {
        if (BuildConfig.OFFLINE) return
        val k = kroko() ?: return
        ModelSettings.manage(this, k) { refresh() }
    }

    private fun setUpPrivacy() {
        val pref = findPreference<ListPreference>(Prefs.PRIVACY) ?: return
        pref.summaryProvider = Preference.SummaryProvider<ListPreference> { p ->
            if (BuildConfig.OFFLINE) tr(R.string.main_activ_offline_build_commander_has_no_internet)
            else when (Privacy.from(p.value)) {
                Privacy.STANDARD -> tr(R.string.main_activ_standard_uses_google_services_where_they)
                Privacy.NO_GOOGLE -> tr(R.string.main_activ_no_google_nothing_goes_to_google)
                Privacy.OFFLINE -> tr(R.string.main_activ_offline_commander_makes_no_network_requests)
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
                .setTitle(when (level) { Privacy.STANDARD -> "Standard"; Privacy.NO_GOOGLE -> tr(R.string.main_activ_no_google); Privacy.OFFLINE -> "Offline" })
                .setMessage((listOf(when (level) {
                    Privacy.STANDARD -> tr(R.string.main_activ_commander_will_use_whatever_works_best)
                    Privacy.NO_GOOGLE -> tr(R.string.main_activ_commander_won_t_send_anything_to)
                    Privacy.OFFLINE -> tr(R.string.main_activ_commander_itself_won_t_use_the)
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
        // Once per language: offer Kroko, Commander's own offline recognizer (also right after switching language).
        if (arguments?.getString(ARG_PREFERENCE_ROOT) == null) view.post { if (isAdded) ModelSettings.offerKroko(requireActivity()) { if (isAdded) refresh() } }
    }

    private fun refresh() {
        val ctx = requireContext()
        findPreference<ListPreference>("language")?.let { lp ->
            val chosen = androidx.appcompat.app.AppCompatDelegate.getApplicationLocales().takeIf { !it.isEmpty }?.get(0)?.language.orEmpty()
            if (lp.value != chosen) lp.value = chosen
        }
        findPreference<Preference>("language_model")?.apply {
            val k = kroko()
            val krokoIn = k != null && app.errand.speech.ExtraModels.installed(ctx, k)
            val krokoUsed = krokoIn && app.errand.speech.ExtraModels.resolve(Prefs(ctx).recognizer, Lang.code)?.id == k!!.id
            val wake = if (Lang.code == "en") "" else " " + tr(R.string.language_wake_note)
            summary = when {
                BuildConfig.OFFLINE -> if (krokoIn) tr(R.string.language_model_offline_en, k!!.name) else tr(R.string.language_model_offline_flavor)
                krokoUsed -> tr(R.string.language_model_kroko_in_use, k!!.name) + wake
                krokoIn -> tr(R.string.language_model_kroko_installed, k!!.name) + wake
                k == null -> tr(R.string.language_model_english)
                app.errand.speech.ExtraModels.forLanguage(Lang.code).any { app.errand.speech.ExtraModels.bundled(ctx, it) } ->
                    tr(R.string.language_model_en_none, k.downloadMb)
                else -> tr(R.string.language_model_none, k.downloadMb) + wake
            }
            isEnabled = !BuildConfig.OFFLINE && k != null
        }
        val isAssistant = ctx.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_ASSISTANT)
        // Setup steps that are done step aside, to keep the main screen short.
        findPreference<Preference>("setup_assistant")?.apply {
            summary = tr(R.string.main_activ_not_set_tap_then_choose_digital)
            isVisible = !isAssistant
        }
        val mic = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        findPreference<Preference>("setup_mic")?.apply {
            summary = tr(R.string.main_activ_not_granted_tap_to_allow)
            isVisible = !mic
        }
        findPreference<Preference>("setup_accessibility")?.summary =
            if (accessibilityEnabled()) "✓ On" else tr(R.string.main_activ_off_needed_for_volume_key_triggers)
        findPreference<Preference>("setup_write_settings")?.summary =
            if (Settings.System.canWrite(ctx)) tr(R.string.main_activ_commander_can_change_brightness_and_auto)
            else tr(R.string.main_activ_tap_and_turn_on_modify_system)
        findPreference<Preference>("setup_dnd")?.summary =
            if (ctx.getSystemService(android.app.NotificationManager::class.java).isNotificationPolicyAccessGranted) tr(R.string.main_activ_commander_can_switch_silent_mode_and)
            else tr(R.string.main_activ_tap_and_allow_commander_so_it)
        for (place in listOf("home", "work")) findPreference<Preference>("place_$place")?.summary =
            if (Places.savedFrom(ctx, place) == "address") tr(R.string.main_activ_found_from_your_address, place) + Places.savedLabel(ctx, place).split(", ").take(3).joinToString(", ")
            else if (Places.isSaved(ctx, place)) tr(R.string.main_activ_saved_from_your_location_used_for)
            else tr(R.string.main_activ_not_set_type_the_address_above, place, if (place == "home") "home" else "to work")
        findPreference<Preference>("announce_devices")?.summary = Prefs(ctx).announceDevices.let { d ->
            if (d.isEmpty()) tr(R.string.main_activ_off_tap_to_choose_your_car)
            else tr(R.string.main_activ_while_connected_to_new_message_from, d.joinToString(", "))
        }
        findPreference<Preference>("setup_notifications")?.summary =
            if (MediaListener.enabled(ctx)) tr(R.string.main_activ_commander_can_read_out_your_messages)
            else tr(R.string.main_activ_tap_and_allow_commander_so_you)
        findPreference<Preference>("setup_bluetooth")?.summary =
            if (Compat.granted(ctx, Manifest.permission.BLUETOOTH_CONNECT))
                tr(R.string.main_activ_the_car_s_voice_button_can)
            else tr(R.string.main_activ_tap_to_allow_nearby_devices_so)
        findPreference<Preference>("watch")?.summary = Prefs(ctx).let { p ->
            if (p.watchAddress.isEmpty()) tr(R.string.watch_summary_off) else tr(R.string.watch_summary_on, p.watchName)
        }
        findPreference<Preference>("place_reminders")?.summary = RemindersScreen.summary(this)
        Prefs(ctx).let { pr ->
            findPreference<Preference>("wake_devices")?.apply {
                isVisible = pr.wakeWhen == "bluetooth" || pr.wakeWhen == "either"
                summary = pr.wakeDevices.ifEmpty { null }?.joinToString(", ") ?: tr(R.string.main_activ_none_chosen_tap_to_choose_your)
            }
        }
        findPreference<Preference>("extra_models")?.apply { isVisible = !BuildConfig.OFFLINE; summary = ModelSettings.summary(this@SettingsFragment) }
        findPreference<ListPreference>(Prefs.RECOGNIZER)?.let { lp -> Prefs(ctx).recognizer.let { if (lp.value != it) lp.value = it } }
        // A chosen voice that's been deleted: back to the phone's voice.
        if (app.errand.speech.Voices.byId(ctx, Prefs(ctx).voice) == null && Prefs(ctx).voice != "system")
            androidx.preference.PreferenceManager.getDefaultSharedPreferences(ctx).edit().putString(Prefs.VOICE, "system").apply()
        findPreference<Preference>(Prefs.VOICE)?.summary = VoiceSettings.summary(this)
        findPreference<Preference>("home_assistant_category")?.isVisible = !BuildConfig.OFFLINE
        findPreference<Preference>(Prefs.HOME_ASSISTANT)?.summary = HomeAssistantSettings.summary(this)
        findPreference<Preference>(Prefs.NEXTCLOUD)?.apply { isVisible = !BuildConfig.OFFLINE; summary = NextcloudSettings.summary(this@SettingsFragment) }
        fillLists()
        fillNotesApps()
        findPreference<SwitchPreferenceCompat>(Prefs.WAKE_ENABLED)?.summary =
            tr(R.string.main_activ_uses_a_lot_of_battery_the) +
                if (!isAssistant) tr(R.string.main_activ_works_best_with_commander_as_the) else ""
    }

    private var chooseWakeDevicesAfterPermission = false
    private var chooseWatchAfterPermission = false

    /** Pick the one paired watch that may give Commander requests, or none. */
    @android.annotation.SuppressLint("MissingPermission")
    private fun chooseWatch() {
        val ctx = requireContext()
        val prefs = Prefs(ctx)
        val paired = runCatching {
            ctx.getSystemService(android.bluetooth.BluetoothManager::class.java).adapter?.bondedDevices.orEmpty().toList()
        }.getOrDefault(emptyList()).sortedWith(compareBy(
            { it.bluetoothClass?.majorDeviceClass != android.bluetooth.BluetoothClass.Device.Major.WEARABLE }, { it.name ?: it.address }))
        if (paired.isEmpty()) {
            Toast.makeText(ctx, tr(R.string.watch_none_paired), Toast.LENGTH_LONG).show()
            return
        }
        AlertDialog.Builder(ctx)
            .setTitle(tr(R.string.watch_choose))
            .setSingleChoiceItems((listOf(tr(R.string.watch_off)) + paired.map { it.name ?: it.address }).toTypedArray(),
                paired.indexOfFirst { it.address == prefs.watchAddress } + 1) { d, i ->
                paired.getOrNull(i - 1).let { prefs.chooseWatch(it?.address.orEmpty(), it?.name ?: it?.address.orEmpty()) }
                app.errand.watch.WatchLinkService.update(ctx)
                d.dismiss(); refresh()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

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
            Toast.makeText(ctx, tr(R.string.main_activ_no_bluetooth_devices_found_pair_your), Toast.LENGTH_LONG).show()
            return
        }
        val checked = names.map { it in prefs.wakeDevices }.toBooleanArray()
        AlertDialog.Builder(ctx)
            .setTitle(tr(R.string.main_activ_listen_for_the_wake_word_while))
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
            Toast.makeText(ctx, tr(R.string.main_activ_no_bluetooth_devices_found_pair_your), Toast.LENGTH_LONG).show()
            return
        }
        val checked = names.map { it in prefs.announceDevices }.toBooleanArray()
        AlertDialog.Builder(ctx)
            .setTitle(tr(R.string.main_activ_offer_to_read_new_messages_while))
            .setMultiChoiceItems(names.toTypedArray(), checked) { _, i, on -> checked[i] = on }
            .setPositiveButton("OK") { _, _ ->
                prefs.announceDevices = names.filterIndexed { i, _ -> checked[i] }.toSet()
                if (prefs.announceDevices.isNotEmpty() && !MediaListener.enabled(ctx)) {
                    Toast.makeText(ctx, tr(R.string.main_activ_also_allow_notification_access_for_commander), Toast.LENGTH_LONG).show()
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
        val options = arrayOf(tr(R.string.main_activ_use_where_i_am_now), tr(R.string.main_activ_look_up_the_address, place))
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
            if (!quietIfEmpty) Toast.makeText(ctx, tr(R.string.main_activ_type_the_address_first_just_above, place), Toast.LENGTH_LONG).show()
            return
        }
        if (prefs.privacy.offline) {
            Toast.makeText(ctx, tr(R.string.main_activ_looking_up_an_address_needs_the), Toast.LENGTH_LONG).show()
            return
        }
        Toast.makeText(ctx, tr(R.string.main_activ_looking_up_your_address, place), Toast.LENGTH_SHORT).show()
        Thread {
            val found = runCatching { Places.lookUpAddress(ctx, place) }.getOrNull()
            view?.post {
                if (!isAdded) return@post
                AlertDialog.Builder(requireContext())
                    .setTitle(if (found != null) tr(R.string.main_activ_found_your, place) else tr(R.string.main_activ_couldn_t_find_that_address))
                    .setMessage(found?.let { tr(R.string.main_activ_if_that_s_wrong_add_the, it) }
                        ?: tr(R.string.main_activ_openstreetmap_didn_t_recognise_try_adding, address) +
                            tr(R.string.main_activ_or_when_you_re_there_choose))
                    .setPositiveButton(android.R.string.ok, null).show()
                refresh()
            }
        }.start()
    }

    private fun saveCurrentPlace(place: String) {
        val ctx = requireContext().applicationContext
        Toast.makeText(ctx, tr(R.string.main_activ_finding_where_you_are), Toast.LENGTH_SHORT).show()
        Thread {
            val spot = Places.current(ctx, maxAgeMs = 60_000L, timeoutMs = 20_000L)
            view?.post {
                if (spot == null) Toast.makeText(ctx, tr(R.string.main_activ_couldn_t_get_your_location_is), Toast.LENGTH_LONG).show()
                else { Places.save(ctx, place, spot); Toast.makeText(ctx, tr(R.string.main_activ_saved_this_spot_as, place), Toast.LENGTH_SHORT).show() }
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

    /** Notes apps (and Nextcloud Notes, when the connected server has it), plus "Other app…" for any app that takes text. */
    private fun fillNotesApps() {
        val p = Prefs(requireContext())
        val nc = if (p.ncConnected && p.ncFeatures?.notes == true) listOf(AppResolver.App(Prefs.NC_NOTES, tr(R.string.nc_notes_option))) else emptyList()
        // Disconnected or Notes gone: the saved choice no longer works.
        if (nc.isEmpty() && p.notesApp == Prefs.NC_NOTES) findPreference<ListPreference>(Prefs.NOTES_APP)?.value = ""
        fillWithOther(Prefs.NOTES_APP, nc + apps.notesApps(), tr(R.string.main_activ_ask_each_time), tr(R.string.main_activ_save_notes_with))
    }

    /** Shopping and to-do lists on the connected Nextcloud (Pantry, Shopping List and task lists) and in Tasks.org, or "notes app". */
    private fun fillLists() {
        val ctx = requireContext()
        val p = Prefs(ctx)
        val f = p.ncFeatures.takeIf { p.ncConnected }
        val tasksOrg = TasksOrg.installed(ctx)
        val allowed = TasksOrg.allowed(ctx)
        findPreference<Preference>("lists_category")?.isVisible = f != null || tasksOrg
        findPreference<Preference>("tasks_org")?.apply {
            isVisible = tasksOrg
            summary = tr(if (allowed) R.string.tasks_connected else R.string.tasks_tap_to_allow)
        }
        for (key in listOf(Prefs.SHOPPING_LIST, Prefs.TODO_LIST)) findPreference<Preference>(key)?.isVisible = f != null || allowed
        if (f == null && !allowed) return
        val pantry = f?.pantry.orEmpty().let { l ->
            val houses = l.map { it.household }.distinct().size
            l.map { "pantry:${it.id}" to tr(R.string.nc_pantry_list, if (houses > 1 && it.household.isNotEmpty()) "${it.household}: ${it.name}" else it.name) }
        }
        val org = if (allowed) TasksOrg.saved(ctx).map { it.pref to tr(R.string.tasks_list, it.name) } else emptyList()
        val shopping = pantry + f?.shopping.orEmpty().map { "sl:${it.id}" to it.title }
        val tasks = f?.tasks.orEmpty().map { "dav:${it.href}" to tr(R.string.nc_task_list, it.name) } + org
        fun fill(key: String, options: List<Pair<String, String>>) = findPreference<ListPreference>(key)?.apply {
            entries = (listOf(tr(R.string.nc_list_notes_app)) + options.map { it.second }).toTypedArray()
            entryValues = (listOf("") + options.map { it.first }).toTypedArray()
            if (value == null || options.none { it.first == value }) value = ""
            summaryProvider = Preference.SummaryProvider<ListPreference> { lp ->
                options.firstOrNull { it.first == lp.value }?.second ?: tr(R.string.nc_list_notes_app)
            }
        }
        // A to-do list on the Shopping List app is fine too, but task lists come first there.
        fill(Prefs.SHOPPING_LIST, shopping + tasks)
        fill(Prefs.TODO_LIST, tasks + shopping)
    }

    private val tasksPermission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.all { it }) refreshTasks(choose = true)
        else {
            // Refused for good: Android doesn't ask again, so say where to change it.
            Toast.makeText(requireContext(), tr(R.string.tasks_refused), Toast.LENGTH_LONG).show()
            refresh()
        }
    }

    /** Gets the lists from Tasks.org again. [choose]: just connected, so also ask which one is the to-do list. */
    private fun refreshTasks(choose: Boolean = false) {
        if (!TasksOrg.allowed(requireContext())) return
        TasksOrg.refresh(requireContext()) { lists ->
            if (!isAdded) return@refresh
            if (lists == null) { if (choose) Toast.makeText(requireContext(), tr(R.string.tasks_failed), Toast.LENGTH_LONG).show(); return@refresh }
            fillLists()
            if (choose && lists.isEmpty()) Toast.makeText(requireContext(), tr(R.string.tasks_no_lists), Toast.LENGTH_LONG).show()
            val todo = findPreference<ListPreference>(Prefs.TODO_LIST) ?: return@refresh
            if (!choose || !todo.value.isNullOrEmpty()) return@refresh
            if (lists.size == 1) todo.value = lists[0].pref else if (lists.isNotEmpty() && isResumed) onDisplayPreferenceDialog(todo)
        }
    }

    /** Known chat apps that are installed, plus "Other app…". */
    private fun fillMessengerApps() =
        fillWithOther(Prefs.MESSENGER_APP, Messengers.installedApps(requireContext()), tr(R.string.main_activ_same_as_text_messages_sms), tr(R.string.main_activ_send_messages_with))

    /** [list], plus the saved app if it isn't in it, plus "Other app…" to choose from [others] (every app that accepts text). */
    private fun fillWithOther(key: String, list: List<AppResolver.App>, defaultLabel: String, otherTitle: String,
                              others: () -> List<AppResolver.App> = { apps.shareTargets() }) {
        val pref = findPreference<ListPreference>(key) ?: return
        val saved = pref.value.orEmpty()
        val shown = if (saved.isEmpty() || list.any { it.pkg == saved }) list
            else list + listOfNotNull(apps.label(saved)?.let { AppResolver.App(saved, it) })
        fillApps(key, shown, defaultLabel)
        pref.entries = pref.entries + tr(R.string.main_activ_other_app)
        pref.entryValues = pref.entryValues + OTHER_APP
        pref.setOnPreferenceChangeListener { p, value ->
            if (value != OTHER_APP) return@setOnPreferenceChangeListener true
            val all = others()
            AlertDialog.Builder(requireContext())
                .setTitle(otherTitle)
                .setItems(all.map { it.label }.toTypedArray()) { _, i ->
                    (p as ListPreference).value = all[i].pkg
                    fillWithOther(key, list, defaultLabel, otherTitle, others)
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
            false
        }
    }

    /** Repeating place reminders: tap one to stop it. */
    private fun showHelp() {
        AlertDialog.Builder(requireContext())
            .setTitle(tr(R.string.main_activ_things_you_can_say))
            .setMessage(tr(R.string.help_text))
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }
}
