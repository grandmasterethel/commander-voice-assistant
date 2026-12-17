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
        if (p.privacy.offline) return "Off at the Offline privacy level, which makes no network requests"
        if (!p.haConnected) return "Control your lights and devices by voice, and hear your Home Assistant alerts"
        val uses = listOfNotNull(
            "voice control".takeIf { p.haVoice },
            "alerts read aloud".takeIf { p.haAlerts },
        ).ifEmpty { listOf("nothing turned on") }
        return "✓ Connected to ${p.haAddresses.first()}: ${uses.joinToString(" and ")}"
    }

    fun show(f: Fragment, onChanged: () -> Unit) {
        val p = Prefs(f.requireContext())
        if (p.privacy.offline) {
            AlertDialog.Builder(f.requireContext())
                .setMessage("At the Offline privacy level Commander makes no network requests, so it can't talk to Home Assistant. Choose Standard or No Google to connect.")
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
            "Control your home by voice: requests Commander doesn't know go to Home Assistant's Assist",
            "Read out Home Assistant alerts while connected to the devices chosen under “Announce new messages”",
        )
        val on = booleanArrayOf(p.haVoice, p.haAlerts)
        AlertDialog.Builder(ctx)
            .setTitle("Home Assistant: ${p.haAddresses.first()}")
            .setMultiChoiceItems(names, on) { _, i, checked -> on[i] = checked }
            .setPositiveButton("Done") { _, _ ->
                sp.edit { putBoolean(Prefs.HA_VOICE, on[0]); putBoolean(Prefs.HA_ALERTS, on[1]) }
                if (on[1] && (Prefs(ctx).announceDevices.isEmpty() || !MediaListener.enabled(ctx)))
                    toast(f, "For alerts, allow notification access (“Read notifications aloud”) and choose your car under “Announce new messages”.")
                onChanged()
            }
            .setNeutralButton("Disconnect") { _, _ ->
                AlertDialog.Builder(ctx).setMessage("Disconnect from Home Assistant? Commander forgets the address and token.")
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
        val url = field("Address, e.g. http://homeassistant.local:8123", sp.getString(Prefs.HA_URL, "")!!)
        val url2 = field("Second address (optional)", sp.getString(Prefs.HA_URL2, "")!!)
        val token = field("Long-lived access token", sp.getString(Prefs.HA_TOKEN, "")!!, secret = true)
        val help = TextView(ctx).apply {
            text = "The address you use to open Home Assistant. If you have one for home and one for away (such as Tailscale), add both: Commander tries the second when the first doesn't answer.\n\n" +
                "For the token, open Home Assistant, tap your name (bottom left) → Security → Long-lived access tokens → Create token, then copy it here. " +
                "It stays on this phone and is only sent to your Home Assistant."
        }
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; setPadding(pad, pad / 2, pad, 0)
            addView(url); addView(url2); addView(token); addView(help)
        }
        AlertDialog.Builder(ctx)
            .setTitle("Connect to Home Assistant")
            .setView(android.widget.ScrollView(ctx).apply { addView(box) })
            .setPositiveButton("Connect") { _, _ ->
                val a = HomeAssistant.normalise(url.text.toString())
                val b = url2.text.toString().takeIf { it.isNotBlank() }?.let { HomeAssistant.normalise(it) ?: "" }
                val t = token.text.toString().trim()
                when {
                    a == null -> toast(f, "That address doesn't look right.")
                    b == "" -> toast(f, "The second address doesn't look right.")
                    t.isEmpty() -> toast(f, "Paste a long-lived access token from Home Assistant.")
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
                    AlertDialog.Builder(f.requireContext()).setTitle("Couldn't connect").setMessage(problem)
                        .setPositiveButton("OK", null).show()
                    return@runOnUiThread
                }
                PreferenceManager.getDefaultSharedPreferences(ctx).edit {
                    putString(Prefs.HA_URL, addresses[0]); putString(Prefs.HA_URL2, addresses.getOrElse(1) { "" })
                    putString(Prefs.HA_TOKEN, token)
                }
                onChanged()
                toast(f, "Connected to Home Assistant. Try “turn on the kitchen light”.")
                manage(f, onChanged)
            }
        }.start()
    }

    private fun toast(f: Fragment, s: String) = Toast.makeText(f.requireContext(), s, Toast.LENGTH_LONG).show()
}
