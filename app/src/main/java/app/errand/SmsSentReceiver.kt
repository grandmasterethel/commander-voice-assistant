package app.errand

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Told by the system whether a text Commander sent went out; on failure, posts a notification to retry by hand. */
class SmsSentReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (resultCode == Activity.RESULT_OK) return
        Notifications.postSmsFailed(context,
            intent.getStringExtra(EXTRA_NAME).orEmpty(), intent.getStringExtra(EXTRA_NUMBER).orEmpty(), intent.getStringExtra(EXTRA_BODY).orEmpty())
    }

    companion object {
        const val EXTRA_NAME = "name"
        const val EXTRA_NUMBER = "number"
        const val EXTRA_BODY = "body"
    }
}
