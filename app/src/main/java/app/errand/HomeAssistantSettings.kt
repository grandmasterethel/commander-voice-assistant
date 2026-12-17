package app.errand

import android.app.AlertDialog
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.edit
import androidx.fragment.app.Fragment
import androidx.preference.PreferenceManager

/** The "Connect to Home Assistant" setting: an address and access token, then what Commander does with it. */
object HomeAssistantSettings {

    fun summary(f: Fragment): String {
        val p = Prefs(f.requireContext())
        if (p.privacy.offline) return tr(R.string.home_assis_off_at_the_offline_privacy_level)
        if (!p.haConnected) return tr(R.string.home_assis_control_your_lights_and_devices_by)
        val uses = listOfNotNull(
            tr(R.string.home_assis_voice_control).takeIf { p.haVoice },
            tr(R.string.home_assis_alerts_read_aloud).takeIf { p.haAlerts },
        ).ifEmpty { listOf(tr(R.string.home_assis_nothing_turned_on)) }
        return tr(R.string.home_assis_connected_to, p.haAddresses.first(), uses.joinToString(" and "))
    }

    fun show(f: Fragment, onChanged: () -> Unit) {
        val p = Prefs(f.requireContext())
        if (p.privacy.offline) {
            AlertDialog.Builder(f.requireContext())
                .setMessage(tr(R.string.home_assis_at_the_offline_privacy_level_commander))
                .setPositiveButton("OK", null).show()
            return
        }
        if (p.haConnected) manage(f, onChanged) else connect(f, onChanged)
    }

    private fun manage(f: Fragment, onChanged: () -> Unit) {
        val ctx = f.requireContext()
        val sp = PreferenceManager.getDefaultSharedPreferences(ctx)
        val p = Prefs(ctx)
        val names = arrayOf(
            tr(R.string.home_assis_control_your_home_by_voice_requests),
            tr(R.string.home_assis_read_out_home_assistant_alerts_while),
        )
        val on = booleanArrayOf(p.haVoice, p.haAlerts)
        AlertDialog.Builder(ctx)
            .setTitle(tr(R.string.home_assis_home_assistant, p.haAddresses.first()))
            .setMultiChoiceItems(names, on) { _, i, checked -> on[i] = checked }
            .setPositiveButton("Done") { _, _ ->
                sp.edit { putBoolean(Prefs.HA_VOICE, on[0]); putBoolean(Prefs.HA_ALERTS, on[1]) }
                if (on[1] && (Prefs(ctx).announceDevices.isEmpty() || !MediaListener.enabled(ctx)))
                    toast(f, tr(R.string.home_assis_for_alerts_allow_notification_access_read))
                onChanged()
            }
            .setNeutralButton("Disconnect") { _, _ ->
                AlertDialog.Builder(ctx).setMessage(tr(R.string.home_assis_disconnect_from_home_assistant_commander_forgets))
                    .setPositiveButton("Disconnect") { _, _ ->
                        sp.edit { remove(Prefs.HA_URL); remove(Prefs.HA_URL2); remove(Prefs.HA_TOKEN) }
                        onChanged()
                    }.setNegativeButton("Cancel", null).show()
            }
            .setNegativeButton("Change…") { _, _ -> connect(f, onChanged) }
            .show()
    }

    private fun connect(f: Fragment, onChanged: () -> Unit) {
        val ctx = f.requireContext()
        val sp = PreferenceManager.getDefaultSharedPreferences(ctx)
        val pad = (20 * ctx.resources.displayMetrics.density).toInt()
        fun field(hint: String, value: String, secret: Boolean = false) = EditText(ctx).apply {
            this.hint = hint; setText(value); isSingleLine = true
            inputType = if (secret) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        }
        val url = field(tr(R.string.home_assis_address_e_g_http_homeassistant_local), sp.getString(Prefs.HA_URL, "")!!)
        val url2 = field(tr(R.string.home_assis_second_address_optional), sp.getString(Prefs.HA_URL2, "")!!)
        val token = field(tr(R.string.home_assis_long_lived_access_token), sp.getString(Prefs.HA_TOKEN, "")!!, secret = true)
        val help = TextView(ctx).apply {
            text = tr(R.string.home_assis_the_address_you_use_to_open) +
                tr(R.string.home_assis_for_the_token_open_home_assistant) +
                tr(R.string.home_assis_it_stays_on_this_phone_and)
        }
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; setPadding(pad, pad / 2, pad, 0)
            addView(url); addView(url2); addView(token); addView(help)
        }
        AlertDialog.Builder(ctx)
            .setTitle(tr(R.string.home_assis_connect_to_home_assistant))
            .setView(android.widget.ScrollView(ctx).apply { addView(box) })
            .setPositiveButton("Connect") { _, _ ->
                val a = HomeAssistant.normalise(url.text.toString())
                val b = url2.text.toString().takeIf { it.isNotBlank() }?.let { HomeAssistant.normalise(it) ?: "" }
                val t = token.text.toString().trim()
                when {
                    a == null -> toast(f, tr(R.string.home_assis_that_address_doesn_t_look_right))
                    b == "" -> toast(f, tr(R.string.home_assis_the_second_address_doesn_t_look))
                    t.isEmpty() -> toast(f, tr(R.string.home_assis_paste_a_long_lived_access_token))
                    else -> test(f, listOfNotNull(a, b), t, onChanged)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun test(f: Fragment, addresses: List<String>, token: String, onChanged: () -> Unit) {
        val ctx = f.requireContext().applicationContext
        toast(f, "Checking…")
        Thread {
            val problem = HomeAssistant.check(addresses, token)
            f.activity?.runOnUiThread {
                if (!f.isAdded) return@runOnUiThread
                if (problem != null) {
                    AlertDialog.Builder(f.requireContext()).setTitle(tr(R.string.home_assis_couldn_t_connect)).setMessage(problem)
                        .setPositiveButton("OK", null).show()
                    return@runOnUiThread
                }
                PreferenceManager.getDefaultSharedPreferences(ctx).edit {
                    putString(Prefs.HA_URL, addresses[0]); putString(Prefs.HA_URL2, addresses.getOrElse(1) { "" })
                    putString(Prefs.HA_TOKEN, token)
                }
                onChanged()
                toast(f, tr(R.string.home_assis_connected_to_home_assistant_try_turn))
                manage(f, onChanged)
            }
        }.start()
    }

    private fun toast(f: Fragment, s: String) = Toast.makeText(f.requireContext(), s, Toast.LENGTH_LONG).show()
}
