package app.ankermonitor

import android.app.Application
import android.content.Context
import androidx.glance.appwidget.updateAll
import app.ankermonitor.shared.AnkerApi
import app.ankermonitor.shared.DataStoreMonitorStorage
import app.ankermonitor.shared.Snapshot
import app.ankermonitor.shared.StatusPoller
import app.ankermonitor.shared.StatusResponse
import app.ankermonitor.shared.createAnkerHttpClient
import app.ankermonitor.widget.AnkerWidget
import app.ankermonitor.widget.WidgetRefresher
import app.ankermonitor.widget.WidgetWakeReceiver
import app.ankermonitor.work.StatusRefreshWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AnkerApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        StatusRefreshWorker.schedulePeriodic(this)
        // アラームは再起動や強制停止で消えるので、プロセスが立ち上がるたびに入れ直す
        WidgetWakeReceiver.scheduleIfNeeded(this)
    }
}

val Context.appContainer: AppContainer get() = (applicationContext as AnkerApplication).container

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val storage = DataStoreMonitorStorage(appContext)
    val api = AnkerApi(createAnkerHttpClient())
    val poller = StatusPoller(api, onSuccess = ::pushToWidget)
    val widgetRefresher = WidgetRefresher(appContext, api, storage)

    // 画面を閉じた後も読み終えるまで続けたいので、画面ではなくアプリの寿命に合わせる
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var lastWidgetPushMillis = 0L

    fun refreshWidget() {
        scope.launch { widgetRefresher.refresh() }
    }

    // 画面は 3 秒おきに読むが、ウィジェットの描き直しと DataStore への書き込みは 1 分に 1 回で足りる
    private suspend fun pushToWidget(status: StatusResponse) {
        val now = System.currentTimeMillis()
        if (now - lastWidgetPushMillis < WIDGET_PUSH_INTERVAL_MILLIS) return
        lastWidgetPushMillis = now
        storage.saveSnapshot(Snapshot(status, now))
        AnkerWidget().updateAll(appContext)
    }

    private companion object {
        const val WIDGET_PUSH_INTERVAL_MILLIS = 60_000L
    }
}
