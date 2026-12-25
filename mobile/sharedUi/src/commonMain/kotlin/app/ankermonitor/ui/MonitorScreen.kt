package app.ankermonitor.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.ankermonitor.shared.Connection
import app.ankermonitor.shared.DayEnergy
import app.ankermonitor.shared.Device
import app.ankermonitor.shared.EnergyReport
import app.ankermonitor.shared.MonitorState
import app.ankermonitor.shared.PowerFlow
import app.ankermonitor.shared.StatusChip
import app.ankermonitor.shared.badge
import app.ankermonitor.shared.batteryPercent
import app.ankermonitor.shared.displayName
import app.ankermonitor.shared.feedLabels
import app.ankermonitor.shared.hasReading
import app.ankermonitor.shared.flowInWatts
import app.ankermonitor.shared.inputIsBypass
import app.ankermonitor.shared.kwh
import app.ankermonitor.shared.label
import app.ankermonitor.shared.flowOutWatts
import app.ankermonitor.shared.outputIsBypass
import app.ankermonitor.shared.powerFlow
import app.ankermonitor.shared.showsKwh
import app.ankermonitor.shared.stateLabel
import app.ankermonitor.shared.statusChips
import app.ankermonitor.shared.transferLabel
import app.ankermonitor.shared.yen
import kotlin.math.roundToInt

/** 画面下のタブ。「いま」はダッシュボードの「いま」タブ、「月ごと」は履歴タブの日ごとの電力量 */
enum class HomeTab(val label: String) { NOW("いま"), ENERGY("月ごと") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MonitorScreen(
    connection: Connection,
    state: MonitorState,
    onOpenSettings: () -> Unit,
    hourly: HourlyState? = null,
    onToggleWeather: () -> Unit = {},
    energy: EnergyState = EnergyState.Loading,
    initialTab: HomeTab = HomeTab.NOW,
) {
    var tab by rememberSaveable { mutableStateOf(initialTab) }
    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = { Text("Anker Monitor") },
                    actions = {
                        if (tab == HomeTab.NOW) {
                            state.status?.weather.badge()?.let { WeatherBadgeButton(it, open = hourly != null, onClick = onToggleWeather) }
                        }
                        TextButton(onClick = onOpenSettings) { Text("接続先") }
                    },
                )
                PrimaryTabRow(selectedTabIndex = tab.ordinal) {
                    HomeTab.entries.forEach { t ->
                        Tab(selected = tab == t, onClick = { tab = t }, text = { Text(t.label) })
                    }
                }
            }
        },
    ) { padding ->
        when (tab) {
            HomeTab.NOW -> NowContent(connection, state, hourly, energy, Modifier.fillMaxSize().padding(padding))
            HomeTab.ENERGY -> EnergyContent(energy, Modifier.fillMaxSize().padding(padding))
        }
    }
}

@Composable
private fun NowContent(
    connection: Connection,
    state: MonitorState,
    hourly: HourlyState?,
    energy: EnergyState,
    modifier: Modifier,
) {
    val devices = state.status?.devices.orEmpty()
    val report = (energy as? EnergyState.Loaded)?.report
    val listState = rememberLazyListState()
    // 天気と「今日」は機器のカードより後に読めて、その上に入る。リストはキーで先頭のカードに留まるので、
    // 一番上を見ていたときは、入った欄が画面の上に隠れる
    val headCount = listOf(hourly, state.problem, report?.today).count { it != null }
    val shownHeadCount = remember { mutableIntStateOf(headCount) }
    SideEffect {
        val atTop = listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
        if (headCount > shownHeadCount.intValue && atTop) listState.requestScrollToItem(0)
        shownHeadCount.intValue = headCount
    }
    LazyColumn(
        modifier = modifier,
        state = listState,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        hourly?.let { item(key = "hourly") { HourlyStrip(it) } }
        state.problem?.let { problem ->
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Text(
                        problem.message,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        }
        report?.today?.let { today -> item(key = "today") { TodayCard(today, report) } }
        when {
            state.loading -> item {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            state.status != null && devices.isEmpty() -> item {
                Text("機器が登録されていません。記録している Mac のダッシュボードで追加してください。")
            }
            else -> items(devices, key = { it.id }) { DeviceCard(it) }
        }
        item {
            val fetched = state.fetchedAtMillis?.let { formatClock(it, withSeconds = true) }
            Text(
                text = connectionLabel(connection, state.baseUrl) + (fetched?.let { "  ·  $it 更新" } ?: ""),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** ダッシュボードの「いま」の一番上と同じ、今日のぶんの電力量 (全機器の合計)。項目は 月ごと タブと同じ色と印で出す */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TodayCard(today: DayEnergy, report: EnergyReport) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("今日", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                MarkStat(EnergyMark.SAVED, yen(report.yenOf(today.whSaved)), "円")
                MarkStat(EnergyMark.IN, kwh(today.whIn), "kWh")
                MarkStat(EnergyMark.OUT, kwh(today.whOut), "kWh")
                if (showsKwh(today.whBypass)) MarkStat(EnergyMark.BYPASS, kwh(today.whBypass), "kWh")
            }
        }
    }
}

@Composable
private fun DeviceCard(device: Device) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(device.displayName, style = MaterialTheme.typography.titleMedium)
                    device.modelLabel?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                ConnectionChip(device)
            }
            if (device.hasReading) {
                val pct = device.batteryPercent ?: 0
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("$pct%", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(12.dp))
                    val flow = device.powerFlow
                    Text(
                        flow.label,
                        style = MaterialTheme.typography.titleMedium,
                        color = when (flow) {
                            PowerFlow.CHARGING -> flowInColor()
                            PowerFlow.DISCHARGING -> flowOutColor()
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
                LinearProgressIndicator(progress = { pct.coerceIn(0, 100) / 100f }, modifier = Modifier.fillMaxWidth())
                PowerFlowRow(device)
                device.statusChips.takeIf { it.isNotEmpty() }?.let { StatusChips(it) }
                device.transferLabel?.let {
                    Text(it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.tertiary)
                }
                device.feedLabels.forEach {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                }
                device.remainingHours?.let {
                    Text(
                        "残り時間の目安 ${(it * 10).roundToInt() / 10.0} 時間",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                device.detail?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun ConnectionChip(device: Device) {
    val via = when (device.via) {
        "ble" -> " (Bluetooth)"
        "cloud" -> " (クラウド)"
        else -> ""
    }
    AssistChip(onClick = {}, label = { Text(device.stateLabel + if (device.hasReading) via else "") })
}

/** いま読めている接続先。両方あるときはローカル / グローバルのどちらで読めたかも出す */
private fun connectionLabel(connection: Connection, baseUrl: String?): String {
    val url = baseUrl?.takeIf { it.isNotEmpty() } ?: connection.candidates.firstOrNull().orEmpty()
    if (connection.localUrl.isEmpty() || connection.globalUrl.isEmpty()) return url
    val kind = if (url == connection.localUrl) "ローカル" else "グローバル"
    return "$kind $url"
}

/**
 * ダッシュボードと同じく、入力 (緑) が機器へ流れ込み、出力 (オレンジ) が流れ出る矢印。0 W の側は灰色で止める。
 * AC 入力をそのまま AC 出力へ流している側 (バイパス) は紫にする
 */
@Composable
private fun PowerFlowRow(device: Device) {
    val inW = device.flowInWatts
    val outW = device.flowOutWatts
    val inColor = if (device.inputIsBypass) flowBypassColor() else flowInColor()
    val outColor = if (device.outputIsBypass) flowBypassColor() else flowOutColor()
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        FlowWatts("入力", inW, if (inW >= 1) inColor else flowOffColor())
        Spacer(Modifier.width(8.dp))
        FlowArrow(on = inW >= 1, color = inColor)
        Spacer(Modifier.weight(1f))
        FlowArrow(on = outW >= 1, color = outColor)
        Spacer(Modifier.width(8.dp))
        FlowWatts("出力", outW, if (outW >= 1) outColor else flowOffColor())
    }
}

/** スイッチ・動作モード・バイパスの札。見るだけで、押しても何も起きない */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatusChips(chips: List<StatusChip>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        chips.forEach { chip ->
            val color = when {
                chip.bypass -> flowBypassColor()
                chip.on -> flowInColor()
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            Text(
                chip.text,
                style = MaterialTheme.typography.labelMedium,
                color = color,
                modifier = Modifier
                    .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(50))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
private fun FlowWatts(label: String, watts: Int, color: Color) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("$watts W", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = color)
    }
}
