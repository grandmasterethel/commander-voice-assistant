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
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction().replace(android.R.id.content, SettingsFragment()).commit()
        }
    }
}

class SettingsFragment : PreferenceFragmentCompat() {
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
        fillApps(Prefs.NOTES_APP, apps.notesApps(), "Ask each time")
        fillApps(Prefs.EMAIL_APP, apps.emailApps(), "System default")
        click("setup_write_settings") {
            startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.parse("package:${requireContext().packageName}")))
        }
        click("setup_dnd") { startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
        setUpPrivacy()

        click("talk") { startActivity(Intent(requireContext(), AssistActivity::class.java)) }
        click("setup_assistant") { openDefaultApps() }
        click("setup_mic") { micPermission.launch(Manifest.permission.RECORD_AUDIO) }
        click("setup_accessibility") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        click("power_button") { openDefaultApps() }
        click("help") { showHelp() }

        findPreference<SwitchPreferenceCompat>(Prefs.WAKE_ENABLED)?.setOnPreferenceChangeListener { _, value ->
            if (value == true) {
                wakePermissions.launch(arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS))
            } else WakeWordService.stop(requireContext())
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
        findPreference<ListPreference>(Prefs.RECOGNIZER)?.setOnPreferenceChangeListener { _, value ->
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
        findPreference<SwitchPreferenceCompat>(Prefs.WAKE_ENABLED)?.summary =
            if (!isAssistant) "Works best with Commander as the default assistant (so it can open over other apps)"
            else "Mic stays on in the background; uses some battery"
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
                  • How far is Boston · Traffic to work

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
                  • Text Sam I'm running late
                  • Send a WhatsApp to Alex saying on my way
                  • Email Jo about dinner
                  (Messages and emails open ready to send; you press send.)

                Calendar, reminders and notes
                  • Add dentist appointment tomorrow at 3 pm
                  • What's on my calendar today
                  • When's my next meeting · Where's my next meeting
                  • Remind me to call the bank at 5 pm
                  • Remind me tomorrow morning to water the plants
                  • Note to self: buy more coffee · Start a shopping list

                Answers
                  • What time is it · What's the date
                  • What's the weather · Will it rain tomorrow
                  • What's 15% of 80 · Square root of 144
                  • Define serendipity · Synonyms for happy
                  • Search for pizza recipes · Show me pictures of otters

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
