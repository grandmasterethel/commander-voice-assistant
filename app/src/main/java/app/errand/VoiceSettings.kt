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
        return v?.name ?: "The phone's voice"
    }

    fun show(f: Fragment, onChanged: () -> Unit) {
        val ctx = f.requireContext()
        val current = Prefs(ctx).voice
        val voices = Voices.installed(ctx)
        val canDownload = !BuildConfig.OFFLINE
        val labels = mutableListOf("The phone's voice" + if (Voices.byId(ctx, current) == null) "  ✓" else "")
        voices.forEach { labels += it.name + if (it.id == current) "  ✓" else "" }
        if (canDownload) { labels += "Browse voices…"; labels += "Add a voice from Hugging Face…" }
        AlertDialog.Builder(ctx)
            .setTitle("Commander's voice")
            .setItems(labels.toTypedArray()) { _, i ->
                when {
                    i == 0 -> { choose(f, "system"); toast(f, "Commander now uses the phone's voice."); onChanged() }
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
            .setMessage("From: ${v.source}\nSize: ${(v.bytes + 500_000) / 1_000_000} MB\n\n" +
                "Runs on the phone, with no internet needed. The first reply after Commander starts takes a few seconds while the voice loads.\n\n" +
                "If it ever fails, Commander uses the phone's voice instead.")
            .setPositiveButton("Use it") { _, _ -> choose(f, v.id); toast(f, "Commander now speaks as ${v.name}."); onChanged() }
            .setNeutralButton("Delete") { _, _ ->
                AlertDialog.Builder(ctx).setMessage("Delete ${v.name}?")
                    .setPositiveButton("Delete") { _, _ ->
                        Voices.delete(ctx, v)
                        if (Prefs(ctx).voice == v.id) choose(f, "system")
                        onChanged()
                    }.setNegativeButton("Cancel", null).show()
            }
            .setNegativeButton("Try it") { _, _ ->
                toast(f, "Speaking a sample…")
                SherpaVoice.speak(v, "Hello. This is how I'll sound when I answer you.", AudioAttributes.USAGE_ASSISTANT) { ok ->
                    if (!ok) f.activity?.runOnUiThread { toast(f, "That voice couldn't speak. Try deleting and downloading it again.") }
                }
            }
            .show()
    }

    private fun downloadsAllowed(f: Fragment): Boolean {
        if (Prefs(f.requireContext()).privacy.offline) { toast(f, "Your privacy level is Offline. Change it to download voices."); return false }
        return true
    }

    // ---- Browsing the sherpa-onnx list ----

    private fun browse(f: Fragment, onChanged: () -> Unit) {
        val activity = f.requireActivity()
        val wait = AlertDialog.Builder(activity).setMessage("Getting the list of voices…").setCancelable(true).show()
        Thread {
            val result = runCatching { Voices.catalogue() }
            activity.runOnUiThread {
                runCatching { wait.dismiss() }
                if (!f.isAdded) return@runOnUiThread
                result.onFailure { toast(f, "Couldn't get the list of voices: ${it.message ?: "no connection?"}") }
                result.onSuccess { list ->
                    pickFromList(f, "Browse voices", list, { it.label }, { Voices.sameLanguage(it.lang) },
                        "Hear samples" to { ModelSettings.open(f, Voices.SAMPLES_URL) }) { l -> confirmListing(f, l, onChanged) }
                }
            }
        }.start()
    }

    private fun confirmListing(f: Fragment, l: Voices.Listing, onChanged: () -> Unit) {
        AlertDialog.Builder(f.requireContext())
            .setTitle("Download ${l.name}?")
            .setMessage("${l.label}\n\nA Piper voice, packaged by the sherpa-onnx project. Voices are made by volunteers; " +
                "some are trained on recordings of real people or characters, so check a voice's licence before sharing anything made with it.\n\n" +
                "“high” voices sound best but are slower; “low” and “medium” answer faster. Wi-Fi recommended.")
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
            .setTitle("Add a voice from Hugging Face")
            .setMessage("Paste a link to a Piper voice: a model with a .onnx file and its .onnx.json. A link to the model, " +
                "a folder in it, or the .onnx file all work. Commander checks it before downloading anything big.")
            .setView(box)
            .setPositiveButton("Check") { _, _ -> inspect(f, input.text.toString(), onChanged) }
            .setNeutralButton("Find voices") { _, _ -> ModelSettings.open(f, "https://huggingface.co/models?search=piper") }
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
                val r = result.getOrElse { Voices.HfResult.NotUsable("Couldn't reach Hugging Face: ${it.message ?: "no connection?"}") }
                when (r) {
                    is Voices.HfResult.NotUsable -> AlertDialog.Builder(activity).setTitle("Commander can't use that")
                        .setMessage(r.why).setPositiveButton("OK", null).show()
                    is Voices.HfResult.Found ->
                        if (r.voices.size == 1) confirmHf(f, r.voices[0], onChanged)
                        else pickFromList(f, "${r.voices.size} voices there", r.voices, { it.label },
                            { v -> Voices.parseListing("vits-piper-${v.stem}.tar.bz2")?.first?.let(Voices::sameLanguage) ?: true }, null) { v -> confirmHf(f, v, onChanged) }
                }
            }
        }.start()
    }

    private fun confirmHf(f: Fragment, v: Voices.HfVoice, onChanged: () -> Unit) {
        AlertDialog.Builder(f.requireContext())
            .setTitle("Download ${v.name}?")
            .setMessage("${v.label}\nFrom huggingface.co/${v.repo}\n\n" +
                (if (v.config != null) "A Piper voice. Commander sets it up on the phone after downloading. " else "A voice already set up for sherpa-onnx. ") +
                "Its pronunciation data (7 MB) is downloaded too the first time.\n\n" +
                "Anyone can post voices on Hugging Face: check the model page for its licence and how it was made.")
            .setPositiveButton("Download") { _, _ ->
                download(f, v.name, { p, c -> Voices.downloadHf(f.requireContext().applicationContext, v, p, c) }, onChanged)
            }
            .setNeutralButton("Model page") { _, _ -> ModelSettings.open(f, "https://huggingface.co/${v.repo}") }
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
        val all = CheckBox(ctx).apply { text = "All languages"; isChecked = !hasMine; visibility = if (hasMine) android.view.View.VISIBLE else android.view.View.GONE }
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
                    Toast.makeText(ctx, "Commander now speaks as ${v.name}.", Toast.LENGTH_LONG).show()
                    if (f.isAdded) onChanged()
                }
                result.onFailure { e ->
                    val msg = if (e is app.errand.speech.ExtraModels.Cancelled) "Download cancelled." else "Download failed: ${e.message ?: "no connection?"}"
                    if (f.isAdded) AlertDialog.Builder(activity).setTitle("$name didn't download").setMessage(msg).setPositiveButton("OK", null).show()
                    else Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun toast(f: Fragment, s: String) = Toast.makeText(f.requireContext(), s, Toast.LENGTH_LONG).show()
}
