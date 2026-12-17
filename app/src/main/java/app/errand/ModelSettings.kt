package app.errand

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.preference.PreferenceManager
import app.errand.speech.ExtraModels
import app.errand.speech.SherpaListener

/** Settings screens for the optional downloadable speech models. */
object ModelSettings {

    fun summary(f: Fragment): String {
        val have = ExtraModels.forLanguage(Lang.code).filter { ExtraModels.installed(f.requireContext(), it) }
        return if (have.isEmpty()) tr(R.string.modelset_optional_extra_recognizers_you_can_download)
        else tr(R.string.modelset_downloaded_list) + " " + have.joinToString(", ") { it.name } + tr(R.string.modelset_tap_to_manage)
    }

    /** The list of models: tap one to download, use or delete it. */
    fun show(f: Fragment, onChanged: () -> Unit) {
        val ctx = f.requireContext()
        val models = ExtraModels.forLanguage(Lang.code)
        val labels = models.map { m ->
            m.name + if (ExtraModels.installed(ctx, m)) " ✓" else " (${m.downloadMb} MB)"
        }
        AlertDialog.Builder(ctx)
            .setTitle(tr(R.string.modelset_extra_speech_models))
            .setItems(labels.toTypedArray()) { _, i -> manage(f, models[i], onChanged) }
            .setNegativeButton(tr(R.string.modelset_close), null)
            .show()
    }

    /** One model: offers download if it's missing, otherwise use or delete. */
    fun manage(f: Fragment, m: ExtraModels.Model, onChanged: () -> Unit) {
        val ctx = f.requireContext()
        if (ExtraModels.installed(ctx, m)) {
            AlertDialog.Builder(ctx)
                .setTitle(m.name)
                .setMessage(about(m))
                .setPositiveButton(tr(R.string.modelset_use_it)) { _, _ -> use(f, m); onChanged() }
                .apply { if (!ExtraModels.bundled(ctx, m)) setNeutralButton(tr(R.string.modelset_delete)) { _, _ ->
                    ExtraModels.delete(ctx, m)
                    val sp = PreferenceManager.getDefaultSharedPreferences(ctx)
                    if (ExtraModels.resolve(sp.getString(Prefs.RECOGNIZER, "")!!, m.lang)?.id == m.id)
                        sp.edit().putString(Prefs.RECOGNIZER, "vosk").apply()
                    onChanged()
                } }
                .setNegativeButton(tr(R.string.modelset_close), null)
                .show()
            return
        }
        when {
            BuildConfig.OFFLINE -> { toast(f, tr(R.string.modelset_downloads_need_the_full_version_of)); return }
            Prefs(ctx).privacy.offline -> { toast(f, tr(R.string.modelset_your_privacy_level_is_offline_change)); return }
        }
        AlertDialog.Builder(ctx)
            .setTitle(tr(R.string.modelset_download, m.name))
            .setMessage(about(m) + tr(R.string.modelset_download_about_mb_wi_fi_recommended, m.downloadMb))
            .setPositiveButton(if (m.needsToken) tr(R.string.modelset_next) else tr(R.string.kroko_offer_download)) { _, _ -> if (m.needsToken) askToken(f, m, onChanged) else download(f, m, null, onChanged) }
            .setNeutralButton(tr(R.string.modelset_model_page)) { _, _ -> open(f, m.pageUrl) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }


    private fun about(m: ExtraModels.Model) = if (m.prefValue == ExtraModels.KROKO_001) tr(R.string.modelset_kroko_001_about) else when (m.id) {
        ExtraModels.PARAKEET.id ->
            tr(R.string.modelset_nvidia_s_parakeet_very_accurate_english) +
                tr(R.string.modelset_it_works_on_the_whole_sentence) +
                tr(R.string.modelset_commander_decides_you_ve_stopped_when) +
                tr(R.string.modelset_it_may_keep_listening_until_its, SherpaListener.MAX_OFFLINE_MS / 1000) +
                tr(R.string.modelset_needs_more_memory_than_the_others)
        ExtraModels.KROKO.id ->
            tr(R.string.modelset_kroko_by_banafo_a_small_fast) +
                tr(R.string.modelset_so_it_s_a_good_choice) +
                tr(R.string.modelset_open_source_cc_by_sa_banafo)
        ExtraModels.NEMO_STREAMING.id ->
            tr(R.string.modelset_nvidia_s_streaming_fastconformer_english_recognition) +
                tr(R.string.modelset_bigger_than_kroko_so_it_needs) +
                tr(R.string.modelset_open_cc_by_nvidia_no_account)
        else ->
            tr(R.string.modelset_a_small_fast_english_model_that) +
                tr(R.string.modelset_it_s_new_and_its_accuracy) +
                tr(R.string.modelset_licence_free_for_personal_use_voxnexus) +
                tr(R.string.modelset_to_download_it_you_need_a) +
                tr(R.string.modelset_then_create_an_access_token_settings)
    }

    private fun askToken(f: Fragment, m: ExtraModels.Model, onChanged: () -> Unit) {
        val ctx = f.requireContext()
        val input = EditText(ctx).apply {
            hint = "hf_…"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            isSingleLine = true
        }
        val pad = (20 * ctx.resources.displayMetrics.density).toInt()
        val box = LinearLayout(ctx).apply {
            setPadding(pad, pad / 2, pad, 0)
            addView(input, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        AlertDialog.Builder(ctx)
            .setTitle(tr(R.string.modelset_hugging_face_access_token))
            .setMessage(tr(R.string.modelset_paste_a_read_token_from_huggingface) +
                tr(R.string.modelset_it_s_used_only_for_this))
            .setView(box)
            .setPositiveButton(tr(R.string.kroko_offer_download)) { _, _ -> download(f, m, ExtraModels.cleanToken(input.text.toString()), onChanged) }
            .setNeutralButton(tr(R.string.modelset_get_a_token)) { _, _ -> open(f, "https://huggingface.co/settings/tokens") }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun download(f: Fragment, m: ExtraModels.Model, token: String?, onChanged: () -> Unit) =
        download(f.requireActivity(), m, token) { if (f.isAdded) onChanged() }

    /** Downloads [m] with a progress dialog, then makes it the recognizer. [done] runs on success. */
    fun download(activity: android.app.Activity, m: ExtraModels.Model, token: String?, done: () -> Unit) {
        val ctx = activity.applicationContext
        val cancelled = java.util.concurrent.atomic.AtomicBoolean(false)
        val dialog = AlertDialog.Builder(activity)
            .setTitle(tr(R.string.modelset_downloading, m.name))
            .setMessage(tr(R.string.modelset_starting))
            .setCancelable(false)
            .setNegativeButton(android.R.string.cancel) { _, _ -> cancelled.set(true) }
            .show()
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        Thread {
            val error = try {
                ExtraModels.download(ctx, m, token, { got, total ->
                    main.post {
                        dialog.setMessage(if (total > 0) tr(R.string.modelset_mb_of, (got / 1_000_000).toInt(), (total / 1_000_000).toInt()) else "${got / 1_000_000} MB")
                    }
                }, { cancelled.get() })
                null
            } catch (_: ExtraModels.Cancelled) { tr(R.string.modelset_download_cancelled)
            } catch (e: ExtraModels.NotAllowed) {
                e.message
            } catch (e: Exception) { tr(R.string.modelset_download_failed, e.message ?: "no connection?") }
            main.post {
                runCatching { dialog.dismiss() }
                if (error != null) {
                    if (!activity.isFinishing && !activity.isDestroyed) AlertDialog.Builder(activity).setTitle(tr(R.string.modelset_didn_t_download, m.name)).setMessage(error)
                        .setPositiveButton(android.R.string.ok, null).apply { if (m.needsToken) setNeutralButton(tr(R.string.modelset_model_page)) { _, _ -> runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(m.pageUrl))) } } }.show()
                    else Toast.makeText(ctx, error, Toast.LENGTH_LONG).show()
                    return@post
                }
                PreferenceManager.getDefaultSharedPreferences(ctx).edit().putString(Prefs.RECOGNIZER, m.prefValue).apply()
                Toast.makeText(ctx, tr(R.string.modelset_is_ready_and_now_used_for, m.name), Toast.LENGTH_LONG).show()
                done()
            }
        }.start()
    }

    private fun use(f: Fragment, m: ExtraModels.Model) {
        PreferenceManager.getDefaultSharedPreferences(f.requireContext()).edit().putString(Prefs.RECOGNIZER, m.prefValue).apply()
        toast(f, tr(R.string.modelset_using_for_speech_recognition, m.name))
    }

    /**
     * Once per language, when nothing better than Vosk is set up: offer Kroko for Commander's language. English gets
     * a choice of the newer model or the older, smaller one. Not in the offline build (it carries English Kroko).
     */
    fun offerKroko(activity: android.app.Activity, onChanged: () -> Unit) {
        val lang = Lang.code
        val newer = ExtraModels.kroko001(lang) ?: return
        val prefs = Prefs(activity)
        val sp = PreferenceManager.getDefaultSharedPreferences(activity)
        val key = "kroko_offered_$lang"
        if (BuildConfig.OFFLINE || prefs.privacy.offline || sp.getBoolean(key, false)) return
        if (ExtraModels.forLanguage(lang).any { ExtraModels.installed(activity, it) }) return
        // Counted as offered once answered, so a rotation or language switch that closes it shows it again.
        val answered = { sp.edit().putBoolean(key, true).apply() }
        val b = AlertDialog.Builder(activity).setTitle(tr(R.string.kroko_offer_title)).setOnCancelListener { answered() }
        if (lang == "en") {
            val older = ExtraModels.KROKO
            b.setMessage(tr(R.string.kroko_offer_message_en, newer.downloadMb, older.downloadMb))
                .setPositiveButton(tr(R.string.kroko_offer_newer)) { _, _ -> answered(); download(activity, newer, null, onChanged) }
                .setNeutralButton(tr(R.string.kroko_offer_older)) { _, _ -> answered(); download(activity, older, null, onChanged) }
        } else {
            b.setMessage(tr(R.string.kroko_offer_message, newer.downloadMb))
                .setPositiveButton(tr(R.string.kroko_offer_download)) { _, _ -> answered(); download(activity, newer, null, onChanged) }
        }
        b.setNegativeButton(tr(R.string.kroko_offer_not_now)) { _, _ -> answered() }.show()
    }

    internal fun open(f: Fragment, url: String) { runCatching { f.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }
    private fun toast(f: Fragment, s: String) = Toast.makeText(f.requireContext(), s, Toast.LENGTH_LONG).show()
}
