package app.errand

import android.app.AlertDialog
import android.media.AudioAttributes
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.preference.PreferenceManager
import app.errand.speech.SherpaVoice
import app.errand.speech.Voices

/**
 * The "Voice" setting: the phone's voice, or one you download yourself, from the sherpa-onnx voice list or any
 * Piper voice on Hugging Face. Commander suggests no particular voice.
 */
object VoiceSettings {

    fun summary(f: Fragment): String {
        val ctx = f.requireContext()
        val v = Voices.byId(ctx, Prefs(ctx).voice)
        return v?.name ?: tr(R.string.voiceset_the_phone_s_voice)
    }

    fun show(f: Fragment, onChanged: () -> Unit) {
        val ctx = f.requireContext()
        val current = Prefs(ctx).voice
        val voices = Voices.installed(ctx)
        val canDownload = !BuildConfig.OFFLINE
        val labels = mutableListOf(tr(R.string.voiceset_the_phone_s_voice) + if (Voices.byId(ctx, current) == null) "  ✓" else "")
        voices.forEach { labels += it.name + if (it.id == current) "  ✓" else "" }
        if (canDownload) { labels += tr(R.string.voiceset_browse_voices); labels += tr(R.string.voiceset_add_a_voice_from_hugging_face) }
        AlertDialog.Builder(ctx)
            .setTitle(tr(R.string.voiceset_commander_s_voice))
            .setItems(labels.toTypedArray()) { _, i ->
                when {
                    i == 0 -> { choose(f, "system"); toast(f, tr(R.string.voiceset_commander_now_uses_the_phone_s)); onChanged() }
                    i <= voices.size -> manage(f, voices[i - 1], onChanged)
                    i == voices.size + 1 -> { if (downloadsAllowed(f)) browse(f, onChanged) }
                    else -> { if (downloadsAllowed(f)) askLink(f, onChanged) }
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun choose(f: Fragment, id: String) =
        PreferenceManager.getDefaultSharedPreferences(f.requireContext()).edit().putString(Prefs.VOICE, id).apply()

    private fun manage(f: Fragment, v: Voices.Voice, onChanged: () -> Unit) {
        val ctx = f.requireContext()
        AlertDialog.Builder(ctx)
            .setTitle(v.name)
            .setMessage(tr(R.string.voiceset_from_size_mb, v.source, (v.bytes + 500_000) / 1_000_000) +
                tr(R.string.voiceset_runs_on_the_phone_with_no) +
                tr(R.string.voiceset_if_it_ever_fails_commander_uses))
            .setPositiveButton(tr(R.string.modelset_use_it)) { _, _ -> choose(f, v.id); toast(f, tr(R.string.voiceset_commander_now_speaks_as, v.name)); onChanged() }
            .setNeutralButton("Delete") { _, _ ->
                AlertDialog.Builder(ctx).setMessage(tr(R.string.voiceset_delete, v.name))
                    .setPositiveButton("Delete") { _, _ ->
                        Voices.delete(ctx, v)
                        if (Prefs(ctx).voice == v.id) choose(f, "system")
                        onChanged()
                    }.setNegativeButton("Cancel", null).show()
            }
            .setNegativeButton(tr(R.string.voiceset_try_it)) { _, _ ->
                toast(f, tr(R.string.voiceset_speaking_a_sample))
                SherpaVoice.speak(v, tr(R.string.voiceset_hello_this_is_how_i_ll), AudioAttributes.USAGE_ASSISTANT) { ok ->
                    if (!ok) f.activity?.runOnUiThread { toast(f, tr(R.string.voiceset_that_voice_couldn_t_speak_try)) }
                }
            }
            .show()
    }

    private fun downloadsAllowed(f: Fragment): Boolean {
        if (Prefs(f.requireContext()).privacy.offline) { toast(f, tr(R.string.voiceset_your_privacy_level_is_offline_change)); return false }
        return true
    }

    // ---- Browsing the sherpa-onnx list ----

    private fun browse(f: Fragment, onChanged: () -> Unit) {
        val activity = f.requireActivity()
        val wait = AlertDialog.Builder(activity).setMessage(tr(R.string.voiceset_getting_the_list_of_voices)).setCancelable(true).show()
        Thread {
            val result = runCatching { Voices.catalogue() }
            activity.runOnUiThread {
                runCatching { wait.dismiss() }
                if (!f.isAdded) return@runOnUiThread
                result.onFailure { toast(f, tr(R.string.voiceset_couldn_t_get_the_list_of, it.message ?: "no connection?")) }
                result.onSuccess { list ->
                    pickFromList(f, tr(R.string.voiceset_browse_voices_2), list, { it.label }, { Voices.sameLanguage(it.lang) },
                        tr(R.string.voiceset_hear_samples) to { ModelSettings.open(f, Voices.SAMPLES_URL) }) { l -> confirmListing(f, l, onChanged) }
                }
            }
        }.start()
    }

    private fun confirmListing(f: Fragment, l: Voices.Listing, onChanged: () -> Unit) {
        AlertDialog.Builder(f.requireContext())
            .setTitle(tr(R.string.modelset_download, l.name))
            .setMessage(tr(R.string.voiceset_a_piper_voice_packaged_by_the, l.label) +
                tr(R.string.voiceset_some_are_trained_on_recordings_of) +
                tr(R.string.voiceset_high_voices_sound_best_but_are))
            .setPositiveButton("Download") { _, _ ->
                download(f, l.name, { p, c -> Voices.downloadListing(f.requireContext().applicationContext, l, p, c) }, onChanged)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ---- Adding from Hugging Face ----

    private fun askLink(f: Fragment, onChanged: () -> Unit) {
        val ctx = f.requireContext()
        val input = EditText(ctx).apply {
            hint = "huggingface.co/owner/name"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            isSingleLine = true
        }
        val pad = (20 * ctx.resources.displayMetrics.density).toInt()
        val box = LinearLayout(ctx).apply {
            setPadding(pad, pad / 2, pad, 0)
            addView(input, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        AlertDialog.Builder(ctx)
            .setTitle(tr(R.string.voiceset_add_a_voice_from_hugging_face_2))
            .setMessage(tr(R.string.voiceset_paste_a_link_to_a_piper) +
                tr(R.string.voiceset_a_folder_in_it_or_the))
            .setView(box)
            .setPositiveButton("Check") { _, _ -> inspect(f, input.text.toString(), onChanged) }
            .setNeutralButton(tr(R.string.voiceset_find_voices)) { _, _ -> ModelSettings.open(f, "https://huggingface.co/models?search=piper") }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun inspect(f: Fragment, link: String, onChanged: () -> Unit) {
        val activity = f.requireActivity()
        val wait = AlertDialog.Builder(activity).setMessage("Checking…").setCancelable(true).show()
        Thread {
            val result = runCatching { Voices.inspectHf(link) }
            activity.runOnUiThread {
                runCatching { wait.dismiss() }
                if (!f.isAdded) return@runOnUiThread
                val r = result.getOrElse { Voices.HfResult.NotUsable(tr(R.string.voiceset_couldn_t_reach_hugging_face, it.message ?: "no connection?")) }
                when (r) {
                    is Voices.HfResult.NotUsable -> AlertDialog.Builder(activity).setTitle(tr(R.string.voiceset_commander_can_t_use_that))
                        .setMessage(r.why).setPositiveButton("OK", null).show()
                    is Voices.HfResult.Found ->
                        if (r.voices.size == 1) confirmHf(f, r.voices[0], onChanged)
                        else pickFromList(f, tr(R.string.voiceset_voices_there, r.voices.size), r.voices, { it.label },
                            { v -> Voices.parseListing("vits-piper-${v.stem}.tar.bz2")?.first?.let(Voices::sameLanguage) ?: true }, null) { v -> confirmHf(f, v, onChanged) }
                }
            }
        }.start()
    }

    private fun confirmHf(f: Fragment, v: Voices.HfVoice, onChanged: () -> Unit) {
        AlertDialog.Builder(f.requireContext())
            .setTitle(tr(R.string.modelset_download, v.name))
            .setMessage(tr(R.string.voiceset_from_huggingface_co, v.label, v.repo) +
                (if (v.config != null) tr(R.string.voiceset_a_piper_voice_commander_sets_it) else tr(R.string.voiceset_a_voice_already_set_up_for)) +
                tr(R.string.voiceset_its_pronunciation_data_mb_is_downloaded) +
                tr(R.string.voiceset_anyone_can_post_voices_on_hugging))
            .setPositiveButton("Download") { _, _ ->
                download(f, v.name, { p, c -> Voices.downloadHf(f.requireContext().applicationContext, v, p, c) }, onChanged)
            }
            .setNeutralButton(tr(R.string.modelset_model_page)) { _, _ -> ModelSettings.open(f, "https://huggingface.co/${v.repo}") }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ---- Shared ----

    /** A searchable list. [mine] picks the items in the phone's language, shown first; a box shows the rest. */
    private fun <T> pickFromList(f: Fragment, title: String, items: List<T>, label: (T) -> String, mine: (T) -> Boolean,
                                 extra: Pair<String, () -> Unit>?, onPick: (T) -> Unit) {
        val ctx = f.requireContext()
        val d = ctx.resources.displayMetrics.density
        val search = EditText(ctx).apply { hint = "Search"; isSingleLine = true; inputType = InputType.TYPE_CLASS_TEXT }
        val hasMine = items.any(mine) && items.any { !mine(it) }
        val all = CheckBox(ctx).apply { text = tr(R.string.voiceset_all_languages); isChecked = !hasMine; visibility = if (hasMine) android.view.View.VISIBLE else android.view.View.GONE }
        val list = ListView(ctx)
        val adapter = ArrayAdapter<String>(ctx, android.R.layout.simple_list_item_1, mutableListOf())
        list.adapter = adapter
        var shown: List<T> = emptyList()
        fun refresh() {
            val words = search.text.toString().lowercase().split(' ').filter { it.isNotBlank() }
            shown = items.filter { (all.isChecked || mine(it)) && label(it).lowercase().let { l -> words.all(l::contains) } }
            adapter.clear(); adapter.addAll(shown.map(label)); adapter.notifyDataSetChanged()
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) = refresh()
        })
        all.setOnCheckedChangeListener { _, _ -> refresh() }
        val pad = (16 * d).toInt()
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
            addView(search, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(all)
            addView(list, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (ctx.resources.displayMetrics.heightPixels * 0.5).toInt()))
        }
        refresh()
        val dialog = AlertDialog.Builder(ctx).setTitle(title).setView(box).setNegativeButton("Close", null)
            .apply { extra?.let { (name, act) -> setNeutralButton(name) { _, _ -> act() } } }
            .show()
        list.setOnItemClickListener { _, _, i, _ -> shown.getOrNull(i)?.let { dialog.dismiss(); onPick(it) } }
    }

    private fun download(f: Fragment, name: String, work: ((Long, Long) -> Unit, () -> Boolean) -> Voices.Voice, onChanged: () -> Unit) {
        val ctx = f.requireContext().applicationContext
        val activity = f.requireActivity()
        val cancelled = java.util.concurrent.atomic.AtomicBoolean(false)
        val dialog = AlertDialog.Builder(activity).setTitle("Downloading $name").setMessage("Starting…").setCancelable(false)
            .setNegativeButton("Cancel") { _, _ -> cancelled.set(true) }.show()
        Thread {
            val result = runCatching {
                work({ got, total ->
                    activity.runOnUiThread { dialog.setMessage(if (total > 0) "%d of %d MB".format(got / 1_000_000, total / 1_000_000) else "${got / 1_000_000} MB") }
                }, { cancelled.get() })
            }
            activity.runOnUiThread {
                runCatching { dialog.dismiss() }
                result.onSuccess { v ->
                    PreferenceManager.getDefaultSharedPreferences(ctx).edit().putString(Prefs.VOICE, v.id).apply()
                    Toast.makeText(ctx, tr(R.string.voiceset_commander_now_speaks_as, v.name), Toast.LENGTH_LONG).show()
                    if (f.isAdded) onChanged()
                }
                result.onFailure { e ->
                    val msg = if (e is app.errand.speech.ExtraModels.Cancelled) tr(R.string.modelset_download_cancelled) else tr(R.string.modelset_download_failed, e.message ?: "no connection?")
                    if (f.isAdded) AlertDialog.Builder(activity).setTitle("$name didn't download").setMessage(msg).setPositiveButton("OK", null).show()
                    else Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun toast(f: Fragment, s: String) = Toast.makeText(f.requireContext(), s, Toast.LENGTH_LONG).show()
}
