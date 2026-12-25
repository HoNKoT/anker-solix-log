package app.ankermonitor.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.ankermonitor.shared.AnkerApi
import app.ankermonitor.shared.Connection
import app.ankermonitor.shared.EnergyReport
import app.ankermonitor.shared.HourlyWeather
import app.ankermonitor.shared.Loaded
import app.ankermonitor.shared.currentDayOf
import app.ankermonitor.shared.currentMonthOf
import app.ankermonitor.shared.summarizeEnergy
import app.ankermonitor.shared.FetchResult
import app.ankermonitor.shared.MonitorState
import app.ankermonitor.shared.MonitorStorage
import app.ankermonitor.shared.Snapshot
import app.ankermonitor.shared.StatusPoller
import app.ankermonitor.shared.currentTimeMillis
import app.ankermonitor.shared.normalizeServerUrl
import app.ankermonitor.shared.problem
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** 月ごと・今日の電力量を読み直す間隔。全期間を読むので、3 秒おきの /status よりずっと間を空ける */
private const val ENERGY_RELOAD_MILLIS = 60_000L

sealed interface ConnectionState {
    data object Loading : ConnectionState
    data object NotSet : ConnectionState
    data class Set(val connection: Connection) : ConnectionState
}

/** 天気をタップして開く 1 時間ごとの天気 */
sealed interface HourlyState {
    data object Loading : HourlyState
    data class Loaded(val weather: HourlyWeather) : HourlyState
    data class Failed(val message: String) : HourlyState
}

/** 月ごとの電力量 */
sealed interface EnergyState {
    data object Loading : EnergyState
    data class Loaded(val report: EnergyReport) : EnergyState
    data class Failed(val message: String) : EnergyState
}

sealed interface SaveResult {
    data object Saved : SaveResult
    /** 保存はしたが、いまは読めない (amon remote と同じく、Tailscale が切れているだけのこともあるので保存する) */
    data class SavedButUnreachable(val message: String) : SaveResult
    /** 401 / 403 / 空欄: 保存しない */
    data class Rejected(val message: String) : SaveResult
}

class MainViewModel(
    private val storage: MonitorStorage,
    private val api: AnkerApi,
    poller: StatusPoller,
    /** 接続先を保存できたとき (Android はウィジェットの即時更新を積む) */
    private val onSaved: () -> Unit,
) : ViewModel() {

    val connection: StateFlow<ConnectionState> = storage.connection
        .map { it?.let(ConnectionState::Set) ?: ConnectionState.NotSet }
        .stateIn(viewModelScope, SharingStarted.Eagerly, ConnectionState.Loading)

    // 画面が見えている間だけ読み続ける (WhileSubscribed: 裏に回って 5 秒で止まる)
    @OptIn(ExperimentalCoroutinesApi::class)
    val monitor: StateFlow<MonitorState> = connection
        .flatMapLatest { state ->
            if (state is ConnectionState.Set) poller.poll(state.connection) else flowOf(MonitorState(loading = false))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MonitorState())

    private val _hourly = MutableStateFlow<HourlyState?>(null)
    /** null = 閉じている */
    val hourly: StateFlow<HourlyState?> = _hourly.asStateFlow()
    private var hourlyJob: Job? = null

    /** 開いていれば閉じ、閉じていれば開いて読み直す (ダッシュボードと同じく、開くたびに読む) */
    fun toggleHourly() {
        hourlyJob?.cancel()
        if (_hourly.value != null) {
            _hourly.value = null
            return
        }
        val c = (connection.value as? ConnectionState.Set)?.connection ?: return
        _hourly.value = HourlyState.Loading
        hourlyJob = viewModelScope.launch {
            _hourly.value = when (val r = api.fetchHourlyWeather(c)) {
                is Loaded.Ok -> HourlyState.Loaded(r.value)
                is Loaded.Failed -> HourlyState.Failed(r.problem.message)
            }
        }
    }

    // 読めなかったときに出したままにする、最後に読めた値 (接続先を変えたら使わない)
    private var lastEnergy: Pair<Connection, EnergyState.Loaded>? = null

    // 「今日」は時間とともに進み、日付も変わる。開いたときに 1 回読むだけだと、開いたままの画面や
    // 翌朝に戻ってきた画面に古い値が残るので、monitor と同じく見えている間だけ読み直す
    @OptIn(ExperimentalCoroutinesApi::class)
    val energy: StateFlow<EnergyState> = connection
        .flatMapLatest { state ->
            if (state !is ConnectionState.Set) {
                flowOf<EnergyState>(EnergyState.Loading)
            } else {
                flow {
                    while (true) {
                        emit(loadEnergy(state.connection))
                        delay(ENERGY_RELOAD_MILLIS)
                    }
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EnergyState.Loading)

    private suspend fun loadEnergy(c: Connection): EnergyState {
        val now = currentTimeMillis()
        return when (val r = api.fetchDaily(c, now / 1000)) {
            is Loaded.Ok -> {
                val tz = r.value.tzOffset
                EnergyState.Loaded(summarizeEnergy(r.value, currentMonthOf(now, tz), today = currentDayOf(now, tz)))
                    .also { lastEnergy = c to it }
            }
            is Loaded.Failed -> lastEnergy?.takeIf { it.first == c }?.second ?: EnergyState.Failed(r.problem.message)
        }
    }

    // 初回は保存した瞬間に設定画面が消えて呼び出し元のスコープが止まるので、続きの保存は viewModelScope で最後までやる
    suspend fun testAndSave(localInput: String, globalInput: String, tokenInput: String): SaveResult =
        viewModelScope.async { checkAndSave(localInput, globalInput, tokenInput) }.await()

    private suspend fun checkAndSave(localInput: String, globalInput: String, tokenInput: String): SaveResult {
        val candidate = Connection(normalizeServerUrl(localInput), normalizeServerUrl(globalInput), tokenInput.trim())
        if (candidate.candidates.isEmpty()) return SaveResult.Rejected("ローカルかグローバルの接続先を入れてください")
        return when (val result = api.fetchStatus(candidate)) {
            is FetchResult.Success -> {
                storage.saveConnection(candidate)
                storage.saveSnapshot(Snapshot(result.status, currentTimeMillis()))
                onSaved()
                SaveResult.Saved
            }
            is FetchResult.Unreachable -> {
                storage.saveConnection(candidate)
                SaveResult.SavedButUnreachable(result.problem(candidate)!!.message)
            }
            else -> SaveResult.Rejected(result.problem(candidate)!!.message)
        }
    }
}
