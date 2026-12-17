package app.errand

import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.fragment.app.Fragment
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** Settings → Reminders: every reminder still to come; tap one to reword, move or delete it. */
object RemindersScreen {

    fun summary(f: Fragment): String = Reminders.entries(f.requireContext()).size.let { n ->
        when (n) { 0 -> tr(R.string.reminders__none_say_remind_me_to_to); 1 -> tr(R.string.reminders__reminder_tap_to_see_change_or); else -> tr(R.string.reminders__reminders_tap_to_see_change_or, n) }
    }

    fun show(f: Fragment, onChanged: () -> Unit) {
        if (!f.isAdded) return
        val ctx = f.requireContext()
        val list = Reminders.entries(ctx)
        if (list.isEmpty()) {
            AlertDialog.Builder(ctx).setTitle("Reminders")
                .setMessage(tr(R.string.reminders__none_yet_try_remind_me_to) +
                    tr(R.string.reminders__remind_me_to_buy_eggs_when))
                .setPositiveButton(android.R.string.ok, null).show()
            return
        }
        AlertDialog.Builder(ctx).setTitle("Reminders")
            .setItems(list.map { "${Reminders.whenText(ctx, it)}\n${it.text}" }.toTypedArray()) { _, i -> one(f, list[i], onChanged) }
            .setNegativeButton("Close", null).show()
    }

    private fun one(f: Fragment, e: Reminders.Entry, onChanged: () -> Unit) {
        val ctx = f.requireContext()
        val back = { onChanged(); show(f, onChanged) }
        val delete = { Reminders.cancel(ctx, e); Toast.makeText(ctx, "Deleted: ${e.text}", Toast.LENGTH_SHORT).show(); back() }
        AlertDialog.Builder(ctx).setTitle(Reminders.whenText(ctx, e)).setMessage(e.text)
            .setPositiveButton("Change") { _, _ -> if (e.timed) chooseChange(f, e, back) else reword(f, e, back) }
            .setNeutralButton("Delete") { _, _ -> delete() }
            .setNegativeButton("Back") { _, _ -> show(f, onChanged) }
            .show()
    }

    private fun chooseChange(f: Fragment, e: Reminders.Entry, back: () -> Unit) {
        AlertDialog.Builder(f.requireContext()).setTitle("Change")
            .setItems(arrayOf(tr(R.string.reminders__the_wording), tr(R.string.reminders__the_time))) { _, i -> if (i == 0) reword(f, e, back) else retime(f, e, back) }
            .setNegativeButton(android.R.string.cancel) { _, _ -> back() }.show()
    }

    private fun reword(f: Fragment, e: Reminders.Entry, back: () -> Unit) {
        val ctx = f.requireContext()
        val input = EditText(ctx).apply {
            setText(e.text); setSelection(e.text.length)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
        val pad = (20 * ctx.resources.displayMetrics.density).toInt()
        AlertDialog.Builder(ctx).setTitle(tr(R.string.reminders__remind_me_to))
            .setView(LinearLayout(ctx).apply { setPadding(pad, pad / 2, pad, 0); addView(input) })
            .setPositiveButton("Save") { _, _ ->
                val t = input.text.toString().trim()
                if (t.isNotEmpty()) Reminders.edit(ctx, e, t.replaceFirstChar { it.uppercase() })
                back()
            }
            .setNegativeButton(android.R.string.cancel) { _, _ -> back() }.show()
    }

    private fun retime(f: Fragment, e: Reminders.Entry, back: () -> Unit) {
        val ctx = f.requireContext()
        val now = LocalDateTime.ofInstant(Instant.ofEpochMilli(e.at ?: System.currentTimeMillis()), ZoneId.systemDefault())
        DatePickerDialog(ctx, { _, y, m, d ->
            TimePickerDialog(ctx, { _, h, min ->
                val at = LocalDateTime.of(y, m + 1, d, h, min).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                if (at <= System.currentTimeMillis()) Toast.makeText(ctx, tr(R.string.calendar_that_time_has_already_passed), Toast.LENGTH_LONG).show()
                else Reminders.edit(ctx, e, e.text, at)
                back()
            }, now.hour, now.minute, android.text.format.DateFormat.is24HourFormat(ctx)).show()
        }, now.year, now.monthValue - 1, now.dayOfMonth).apply { datePicker.minDate = System.currentTimeMillis() - 1000 }.show()
    }
}
