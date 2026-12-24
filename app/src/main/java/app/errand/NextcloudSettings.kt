package app.errand

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.edit
import androidx.fragment.app.Fragment
import androidx.preference.PreferenceManager

/**
 * The "Nextcloud" setting, beside Home Assistant: log in through the browser (Nextcloud's Login Flow v2 hands
 * Commander an app password) or with a typed app password, then see what the server offers. The lists themselves are
 * chosen under Settings › Apps › Lists.
 */
object NextcloudSettings {

    fun summary(f: Fragment): String {
        val p = Prefs(f.requireContext())
        if (p.privacy.offline) return tr(R.string.home_assis_off_at_the_offline_privacy_level)
        val a = p.ncAccount ?: return tr(R.string.nc_summary)
        return tr(R.string.nc_connected_as, a.server.removePrefix("https://").removePrefix("http://"), a.login)
    }

    fun show(f: Fragment, onChanged: () -> Unit) {
        val p = Prefs(f.requireContext())
        if (p.privacy.offline) {
            AlertDialog.Builder(f.requireContext()).setMessage(tr(R.string.nc_offline_message)).setPositiveButton(android.R.string.ok, null).show()
            return
        }
        if (p.ncConnected) manage(f, onChanged) else connect(f, onChanged)
    }

    /** Asks the server what it offers and keeps the answer; [done] gets an error message, or null. */
    fun refresh(context: Context, done: (String?) -> Unit) {
        val app = context.applicationContext
        val a = Prefs(app).ncAccount ?: return done(null)
        Thread {
            val problem = try {
                val features = Nextcloud.features(a)
                PreferenceManager.getDefaultSharedPreferences(app).edit { putString(Prefs.NC_FEATURES, features.toJson()) }
                null
            } catch (e: Exception) {
                if (e.message == "refused") tr(R.string.nc_refused) else tr(R.string.nc_cant_reach, a.server)
            }
            android.os.Handler(android.os.Looper.getMainLooper()).post { done(problem) }
        }.start()
    }

    private fun manage(f: Fragment, onChanged: () -> Unit) {
        val ctx = f.requireContext()
        val p = Prefs(ctx)
        val a = p.ncAccount ?: return
        val features = p.ncFeatures
        val lines = listOfNotNull(
            tr(R.string.nc_connected_as, a.server.removePrefix("https://").removePrefix("http://"), a.login),
            "",
            features?.pantry?.let { tr(R.string.nc_found_pantry, it.size) } ?: tr(R.string.nc_no_pantry),
            features?.shopping?.let { tr(R.string.nc_found_shopping, it.size) } ?: tr(R.string.nc_no_shopping),
            tr(R.string.nc_found_tasks, features?.tasks?.size ?: 0),
            if (features?.notes == true) tr(R.string.nc_notes_found) else tr(R.string.nc_no_notes),
            "",
            tr(R.string.nc_choose_hint),
        )
        AlertDialog.Builder(ctx)
            .setTitle(tr(R.string.pref_nextcloud_title))
            .setMessage(lines.joinToString("\n"))
            .setPositiveButton(android.R.string.ok, null)
            .setNegativeButton(tr(R.string.nc_refresh)) { _, _ ->
                toast(f, tr(R.string.nc_checking))
                refresh(ctx) { problem ->
                    if (!f.isAdded) return@refresh
                    onChanged()
                    if (problem != null) toast(f, problem) else manage(f, onChanged)
                }
            }
            .setNeutralButton(tr(R.string.nc_disconnect)) { _, _ ->
                AlertDialog.Builder(ctx).setMessage(tr(R.string.nc_disconnect_confirm))
                    .setPositiveButton(tr(R.string.nc_disconnect)) { _, _ ->
                        PreferenceManager.getDefaultSharedPreferences(ctx).edit {
                            listOf(Prefs.NC_URL, Prefs.NC_LOGIN, Prefs.NC_PASSWORD, Prefs.NC_USER_ID, Prefs.NC_FEATURES).forEach(::remove)
                            // A list in Tasks.org stays chosen.
                            if (!TasksOrg.isTasks(p.shoppingList)) remove(Prefs.SHOPPING_LIST)
                            if (!TasksOrg.isTasks(p.todoList)) remove(Prefs.TODO_LIST)
                            if (p.notesApp == Prefs.NC_NOTES) remove(Prefs.NOTES_APP)
                        }
                        onChanged()
                    }.setNegativeButton(android.R.string.cancel, null).show()
            }
            .show()
    }

    private fun box(ctx: Context, vararg views: android.view.View): android.widget.ScrollView {
        val pad = (20 * ctx.resources.displayMetrics.density).toInt()
        return android.widget.ScrollView(ctx).apply {
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL; setPadding(pad, pad / 2, pad, 0)
                views.forEach { addView(it) }
            })
        }
    }

    private fun field(ctx: Context, hint: String, value: String = "", secret: Boolean = false, uri: Boolean = false) = EditText(ctx).apply {
        this.hint = hint; setText(value); isSingleLine = true
        inputType = InputType.TYPE_CLASS_TEXT or when {
            secret -> InputType.TYPE_TEXT_VARIATION_PASSWORD
            uri -> InputType.TYPE_TEXT_VARIATION_URI
            else -> InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
    }

    private fun connect(f: Fragment, onChanged: () -> Unit) {
        val ctx = f.requireContext()
        val sp = PreferenceManager.getDefaultSharedPreferences(ctx)
        val url = field(ctx, tr(R.string.nc_address_hint), sp.getString(Prefs.NC_URL, "")!!, uri = true)
        val help = TextView(ctx).apply { text = tr(R.string.nc_connect_help) }
        AlertDialog.Builder(ctx)
            .setTitle(tr(R.string.nc_connect_title))
            .setView(box(ctx, url, help))
            .setPositiveButton(tr(R.string.nc_log_in)) { _, _ ->
                val server = Nextcloud.normalise(url.text.toString()) ?: return@setPositiveButton toast(f, tr(R.string.nc_bad_address))
                loginInBrowser(f, server, onChanged)
            }
            .setNeutralButton(tr(R.string.nc_use_app_password)) { _, _ ->
                val server = Nextcloud.normalise(url.text.toString()) ?: return@setNeutralButton toast(f, tr(R.string.nc_bad_address))
                appPassword(f, server, onChanged)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /** Login Flow v2: the user logs in and allows Commander in the browser, while this asks every 2 s whether they have. */
    private fun loginInBrowser(f: Fragment, server: String, onChanged: () -> Unit) {
        val activity = f.requireActivity()
        toast(f, tr(R.string.nc_checking))
        Thread {
            val flow = Nextcloud.startLogin(server)
            activity.runOnUiThread {
                if (!f.isAdded) return@runOnUiThread
                val fl = flow.getOrElse { e ->
                    fail(f, if (e.message == "notfound") tr(R.string.nc_not_nextcloud, server) else tr(R.string.nc_cant_reach, server))
                    return@runOnUiThread
                }
                val cancelled = java.util.concurrent.atomic.AtomicBoolean(false)
                val waiting = AlertDialog.Builder(activity).setMessage(tr(R.string.nc_waiting))
                    .setNegativeButton(android.R.string.cancel) { _, _ -> cancelled.set(true) }
                    .setCancelable(false).show()
                runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(fl.loginUrl))) }
                Thread {
                    val until = System.currentTimeMillis() + 20 * 60_000L
                    var account: Nextcloud.Account? = null
                    while (!cancelled.get() && account == null && System.currentTimeMillis() < until) {
                        Thread.sleep(2000)
                        account = Nextcloud.pollLogin(fl)
                    }
                    activity.runOnUiThread {
                        runCatching { waiting.dismiss() }
                        if (account != null && f.isAdded) connected(f, account, onChanged)
                    }
                }.start()
            }
        }.start()
    }

    private fun appPassword(f: Fragment, server: String, onChanged: () -> Unit) {
        val ctx = f.requireContext()
        val login = field(ctx, tr(R.string.nc_login_hint))
        val password = field(ctx, tr(R.string.nc_password_hint), secret = true)
        val help = TextView(ctx).apply { text = tr(R.string.nc_app_password_help) }
        AlertDialog.Builder(ctx)
            .setTitle(tr(R.string.nc_connect_title))
            .setView(box(ctx, login, password, help))
            .setPositiveButton(tr(R.string.nc_log_in)) { _, _ ->
                val l = login.text.toString().trim(); val pw = password.text.toString().trim()
                if (l.isEmpty() || pw.isEmpty()) return@setPositiveButton toast(f, tr(R.string.nc_wrong_password))
                toast(f, tr(R.string.nc_checking))
                val activity = f.requireActivity()
                Thread {
                    val r = Nextcloud.signIn(server, l, pw)
                    activity.runOnUiThread {
                        if (!f.isAdded) return@runOnUiThread
                        r.onSuccess { connected(f, it, onChanged) }.onFailure { e ->
                            fail(f, when (e.message) {
                                "refused" -> tr(R.string.nc_wrong_password)
                                "notfound" -> tr(R.string.nc_not_nextcloud, server)
                                else -> tr(R.string.nc_cant_reach, server)
                            })
                        }
                    }
                }.start()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun connected(f: Fragment, a: Nextcloud.Account, onChanged: () -> Unit) {
        val ctx = f.requireContext()
        PreferenceManager.getDefaultSharedPreferences(ctx).edit {
            putString(Prefs.NC_URL, a.server); putString(Prefs.NC_LOGIN, a.login)
            putString(Prefs.NC_PASSWORD, a.password); putString(Prefs.NC_USER_ID, a.userId)
        }
        toast(f, tr(R.string.nc_connected_toast))
        refresh(ctx) { problem ->
            if (!f.isAdded) return@refresh
            onChanged()
            if (problem != null) toast(f, problem) else manage(f, onChanged)
        }
    }

    private fun fail(f: Fragment, message: String) =
        AlertDialog.Builder(f.requireContext()).setTitle(tr(R.string.nc_connect_title)).setMessage(message)
            .setPositiveButton(android.R.string.ok, null).show()

    private fun toast(f: Fragment, s: String) { Toast.makeText(f.requireContext(), s, Toast.LENGTH_LONG).show() }
}
