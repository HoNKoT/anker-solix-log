package app.ankermonitor.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import app.ankermonitor.appContainer
import kotlinx.coroutines.launch

/**
 * 端末が起きている間、数分おきにウィジェットを読み直す。
 * ホーム画面が表示されたことはアプリからは分からないので、「画面が点いたとき」で代える。
 */
class WidgetWakeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!hasWidget(context)) {
            cancel(context)
            return
        }
        val container = context.appContainer
        val pending = goAsync()
        container.scope.launch {
            try {
                container.widgetRefresher.refresh()
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val INTERVAL_MILLIS = 5 * 60_000L

        /** ウィジェットが置かれている間だけ動かす。アプリの起動のたびに呼んでよい (同じアラームを置き換えるだけ) */
        fun scheduleIfNeeded(context: Context) {
            if (!hasWidget(context)) return
            // ELAPSED_REALTIME は端末を起こさない。画面が消えている間の分は持ち越され、画面が点いたときに届く
            alarms(context).setInexactRepeating(
                AlarmManager.ELAPSED_REALTIME,
                SystemClock.elapsedRealtime() + INTERVAL_MILLIS,
                INTERVAL_MILLIS,
                pendingIntent(context),
            )
        }

        fun cancel(context: Context) {
            alarms(context).cancel(pendingIntent(context))
        }

        private fun hasWidget(context: Context): Boolean =
            AppWidgetManager.getInstance(context)
                .getAppWidgetIds(ComponentName(context, AnkerWidgetReceiver::class.java))
                .isNotEmpty()

        private fun alarms(context: Context): AlarmManager = context.getSystemService(AlarmManager::class.java)

        private fun pendingIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, WidgetWakeReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
