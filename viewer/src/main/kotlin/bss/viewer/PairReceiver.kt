// The pairing code is typed into a notification, because Android's pairing box closes when another app opens.
// Entry points: PairReceiver.ask, onReceive.
package bss.viewer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import kotlin.concurrent.thread

class PairReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val code = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(CODE)?.filter(Char::isDigit)?.toString().orEmpty()
        val before = intent.getIntArrayExtra(BEFORE)?.toSet().orEmpty()
        val pending = goAsync()
        thread {
            try {
                Starter(context) {}.pair(code, before)
                show(context, context.getString(R.string.pair_ok), null)
            } catch (e: Exception) {
                show(context, "${e.message}", before)
            } finally { pending.finish() }
        }
    }

    companion object {
        private const val CODE = "code"
        private const val BEFORE = "before"
        private const val ID = 1

        fun ask(context: Context, before: Set<Int>) = show(context, context.getString(R.string.pair_text), before)

        /** With a field for the code if [before] is given. */
        private fun show(context: Context, text: String, before: Set<Int>?) {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel("pair", context.getString(R.string.pair_channel), NotificationManager.IMPORTANCE_HIGH))
            val n = Notification.Builder(context, "pair").setSmallIcon(R.drawable.icon_start_front).setContentTitle(context.getString(R.string.pair_title))
                .setContentText(text).setStyle(Notification.BigTextStyle().bigText(text))
            if (before != null) {
                val intent = Intent(context, PairReceiver::class.java).putExtra(BEFORE, before.toIntArray())
                // Android writes the typed code into the intent, so it has to be mutable; it names our own receiver.
                val mutable = if (android.os.Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                val send = PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or mutable)
                val label = context.getString(R.string.pair_reply)
                n.addAction(Notification.Action.Builder(Icon.createWithResource(context, R.drawable.icon_start_front), label, send)
                    .addRemoteInput(RemoteInput.Builder(CODE).setLabel(label).build()).build())
            }
            manager.notify(ID, n.build())
        }
    }
}
