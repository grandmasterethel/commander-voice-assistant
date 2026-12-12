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
        setPreferencesFromResource(R.xml.preferences, rootKey)
        apps = AppResolver(requireContext())

        fillApps(Prefs.MUSIC_APP, apps.musicApps(), "Ask each time / system default")
        fillApps(Prefs.MAPS_APP, apps.mapsApps(), "Google Maps if installed")
        fillApps(Prefs.CLOCK_APP, apps.clockApps(), "System default")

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
            if (!ok) Toast.makeText(requireContext(), "Use plain English words, e.g. “hey computer”.", Toast.LENGTH_LONG).show()
            else view?.post { if (WakeWordService.running) WakeWordService.start(requireContext()) }
            ok
        }
        findPreference<ListPreference>(Prefs.BUTTON_TRIGGER)?.setOnPreferenceChangeListener { _, value ->
            if (value != "off" && !accessibilityEnabled()) {
                Toast.makeText(requireContext(), "Turn on “Errand button trigger” on the next screen.", Toast.LENGTH_LONG).show()
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            true
        }
        findPreference<ListPreference>(Prefs.RECOGNIZER)?.setOnPreferenceChangeListener { _, value ->
            if (value == "futo" && app.errand.speech.FutoListener.intent().resolveActivity(requireContext().packageManager) == null) {
                Toast.makeText(requireContext(), "FUTO Voice Input isn't installed; Errand will use the phone's recognizer until it is.", Toast.LENGTH_LONG).show()
            }
            true
        }
    }

    override fun onResume() { super.onResume(); refresh() }

    private fun refresh() {
        val ctx = requireContext()
        val isAssistant = ctx.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_ASSISTANT)
        findPreference<Preference>("setup_assistant")?.summary =
            if (isAssistant) "✓ Errand is your digital assistant" else "Not set. Tap, then choose Digital assistant app → Errand"
        val mic = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        findPreference<Preference>("setup_mic")?.apply {
            summary = if (mic) "✓ Granted" else "Not granted. Tap to allow"
            isEnabled = !mic
        }
        findPreference<Preference>("setup_accessibility")?.summary =
            if (accessibilityEnabled()) "✓ On" else "Off. Needed for volume-key triggers"
        findPreference<SwitchPreferenceCompat>(Prefs.WAKE_ENABLED)?.summary =
            if (!isAssistant) "Works best with Errand as the default assistant (so it can open over other apps)"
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
                """.trimIndent(),
            )
            .setPositiveButton("OK", null)
            .show()
    }
}
