package app.ankermonitor.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import app.ankermonitor.shared.AnkerApi
import app.ankermonitor.shared.MonitorStorage
import app.ankermonitor.shared.Problem
import app.ankermonitor.shared.refreshSnapshot
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** ウィジェットの値を読み直す入口。15 分ごとの実行・端末が起きたとき・アプリを開閉したときが、どれもここを通る */
class WidgetRefresher(
    private val context: Context,
    private val api: AnkerApi,
    private val storage: MonitorStorage,
) {
    private val running = Mutex()

    // 保存しない。プロセスが途中で落ちても、次に起きたときは「読んでいない」から始まる
    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing

    suspend fun refresh() {
        // 読んでいる最中に別のきっかけが重なっても、得られる値は同じ
        if (!running.tryLock()) return
        try {
            val connection = storage.connection.first() ?: return
            _refreshing.value = true
            AnkerWidget().updateAll(context)
            val previous = storage.snapshot.first()
            val done = withTimeoutOrNull(TIMEOUT_MILLIS) { refreshSnapshot(api, storage, connection, previous) }
            if (done == null) {
                storage.saveSnapshot(
                    previous.copy(problemMessage = Problem.Unreachable(null).message, problemAtMillis = System.currentTimeMillis()),
                )
            }
        } finally {
            // 呼び出し元が打ち切られても「更新中」の表示を残さない
            withContext(NonCancellable) {
                _refreshing.value = false
                AnkerWidget().updateAll(context)
            }
            running.unlock()
        }
    }

    private companion object {
        // 通信の時間切れ (ローカル 2 秒 + グローバル 5 秒) より長く、ブロードキャストの受信側が使える 10 秒より短く
        const val TIMEOUT_MILLIS = 8_000L
    }
}
