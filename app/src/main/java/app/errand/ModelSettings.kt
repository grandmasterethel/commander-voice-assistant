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
        val have = ExtraModels.all.filter { ExtraModels.installed(f.requireContext(), it) }
        return if (have.isEmpty()) "Optional extra recognizers you can download: VoxNexus 24M (live words) and Parakeet 110M (whole sentence)"
        else "Downloaded: " + have.joinToString(", ") { it.name } + ". Tap to manage"
    }

    /** The list of models: tap one to download, use or delete it. */
    fun show(f: Fragment, onChanged: () -> Unit) {
        val ctx = f.requireContext()
        val labels = ExtraModels.all.map { m ->
            m.name + if (ExtraModels.installed(ctx, m)) " ✓ downloaded" else " (${m.downloadMb} MB)"
        }
        AlertDialog.Builder(ctx)
            .setTitle("Extra speech models")
            .setItems(labels.toTypedArray()) { _, i -> manage(f, ExtraModels.all[i], onChanged) }
            .setNegativeButton("Close", null)
            .show()
    }

    /** One model: offers download if it's missing, otherwise use or delete. */
    fun manage(f: Fragment, m: ExtraModels.Model, onChanged: () -> Unit) {
        val ctx = f.requireContext()
        if (ExtraModels.installed(ctx, m)) {
            AlertDialog.Builder(ctx)
                .setTitle(m.name)
                .setMessage(about(m))
                .setPositiveButton("Use it") { _, _ -> use(f, m); onChanged() }
                .setNeutralButton("Delete") { _, _ ->
                    ExtraModels.delete(ctx, m)
                    val sp = PreferenceManager.getDefaultSharedPreferences(ctx)
                    if (sp.getString(prefKey(m), "") == m.id)
                        sp.edit().putString(prefKey(m), if (prefKey(m) == Prefs.VOICE) "system" else "vosk").apply()
                    onChanged()
                }
                .setNegativeButton("Close", null)
                .show()
            return
        }
        when {
            BuildConfig.OFFLINE -> { toast(f, "Downloads need the full version of Commander: this one has no internet access."); return }
            Prefs(ctx).privacy.offline -> { toast(f, "Your privacy level is Offline. Change it to download models."); return }
        }
        AlertDialog.Builder(ctx)
            .setTitle("Download ${m.name}?")
            .setMessage(about(m) + "\n\nDownload: about ${m.downloadMb} MB. Wi-Fi recommended.")
            .setPositiveButton(if (m.needsToken) "Next" else "Download") { _, _ -> if (m.needsToken) askToken(f, m, onChanged) else download(f, m, null, onChanged) }
            .setNeutralButton("Model page") { _, _ -> open(f, m.pageUrl) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /** The setting a model is chosen in: a voice, or a recognizer. */
    private fun prefKey(m: ExtraModels.Model) = if (m.kind == ExtraModels.Kind.VOICE_VITS) Prefs.VOICE else Prefs.RECOGNIZER

    private fun about(m: ExtraModels.Model) = when (m.id) {
        ExtraModels.GLADOS.id ->
            "Commander answers in the voice of GLaDOS from Portal.\n\n" +
                "A fan-made voice (Piper, trained on the character's lines), packaged by the sherpa-onnx project. " +
                "It runs on the phone, with no internet needed once downloaded. For personal use.\n\n" +
                "If it ever fails, Commander uses the phone's voice instead."
        ExtraModels.PARAKEET.id ->
            "NVIDIA's Parakeet: very accurate English recognition, running on the phone.\n\n" +
                "⚠ It works on the whole sentence: no words appear while you speak; they come all at once after you stop.\n\n" +
                "⚠ Commander decides you've stopped when it goes quiet. With a lot of background noise (a loud car, wind, music) " +
                "it may keep listening until its ${SherpaListener.MAX_OFFLINE_MS / 1000}-second limit.\n\n" +
                "Needs more memory than the others, so it may be slow or fail on older devices. Licence: CC BY 4.0 (NVIDIA)."
        else ->
            "A small, fast English model that shows words as you speak, like the built-in offline one, but aims to be more accurate.\n\n" +
                "It's new, and its accuracy claims haven't been checked independently yet.\n\n" +
                "Licence: free for personal use (VoxNexus ASR Community License). Powered by VoxNexus.\n\n" +
                "To download it you need a free Hugging Face account: open the model page, sign in, and accept the licence. " +
                "Then create an access token (Settings → Access Tokens, type “Read”)."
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
            .setTitle("Hugging Face access token")
            .setMessage("Paste a “Read” token from huggingface.co/settings/tokens, from the account that accepted the licence. " +
                "It's used only for this download and isn't saved.")
            .setView(box)
            .setPositiveButton("Download") { _, _ -> download(f, m, ExtraModels.cleanToken(input.text.toString()), onChanged) }
            .setNeutralButton("Get a token") { _, _ -> open(f, "https://huggingface.co/settings/tokens") }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun download(f: Fragment, m: ExtraModels.Model, token: String?, onChanged: () -> Unit) {
        val ctx = f.requireContext().applicationContext
        val activity = f.requireActivity()
        val cancelled = java.util.concurrent.atomic.AtomicBoolean(false)
        val dialog = AlertDialog.Builder(activity)
            .setTitle("Downloading ${m.name}")
            .setMessage("Starting…")
            .setCancelable(false)
            .setNegativeButton("Cancel") { _, _ -> cancelled.set(true) }
            .show()
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        Thread {
            val error = try {
                ExtraModels.download(ctx, m, token, { got, total ->
                    main.post {
                        dialog.setMessage(if (total > 0) "%d of %d MB".format(got / 1_000_000, total / 1_000_000) else "${got / 1_000_000} MB")
                    }
                }, { cancelled.get() })
                null
            } catch (_: ExtraModels.Cancelled) { "Download cancelled."
            } catch (e: ExtraModels.NotAllowed) {
                e.message
            } catch (e: Exception) { "Download failed: ${e.message ?: "no connection?"}" }
            main.post {
                runCatching { dialog.dismiss() }
                if (error != null) {
                    if (f.isAdded) AlertDialog.Builder(activity).setTitle("${m.name} didn't download").setMessage(error)
                        .setPositiveButton("OK", null).apply { if (m.needsToken) setNeutralButton("Model page") { _, _ -> open(f, m.pageUrl) } }.show()
                    else Toast.makeText(ctx, error, Toast.LENGTH_LONG).show()
                    return@post
                }
                PreferenceManager.getDefaultSharedPreferences(ctx).edit().putString(prefKey(m), m.id).apply()
                Toast.makeText(ctx, if (prefKey(m) == Prefs.VOICE) "Commander now speaks as ${m.name}." else "${m.name} is ready and now used for speech recognition.", Toast.LENGTH_LONG).show()
                if (f.isAdded) onChanged()
            }
        }.start()
    }

    private fun use(f: Fragment, m: ExtraModels.Model) {
        PreferenceManager.getDefaultSharedPreferences(f.requireContext()).edit().putString(prefKey(m), m.id).apply()
        toast(f, if (prefKey(m) == Prefs.VOICE) "Commander now speaks as ${m.name}." else "Using ${m.name} for speech recognition.")
    }

    private fun open(f: Fragment, url: String) { runCatching { f.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }
    private fun toast(f: Fragment, s: String) = Toast.makeText(f.requireContext(), s, Toast.LENGTH_LONG).show()
}
