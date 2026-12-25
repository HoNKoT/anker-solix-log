package app.ankermonitor.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ankermonitor.shared.DayEnergy
import app.ankermonitor.shared.EnergyReport
import app.ankermonitor.shared.MonthEnergy
import app.ankermonitor.shared.MonthEntry
import app.ankermonitor.shared.dayLabel
import app.ankermonitor.shared.fixed
import app.ankermonitor.shared.isWeekend
import app.ankermonitor.shared.kwh
import app.ankermonitor.shared.plain
import app.ankermonitor.shared.showsKwh
import app.ankermonitor.shared.weatherIcon
import app.ankermonitor.shared.yen
import kotlin.math.roundToInt

/** はじめに出す月の数と、「さらに前の月」で増やす数 (ダッシュボードと同じ 3 か月ずつ) */
private const val MONTH_STEP = 3

@Composable
fun EnergyContent(
    state: EnergyState,
    modifier: Modifier = Modifier,
    initialOpen: Set<String> = emptySet(),
) {
    when (state) {
        EnergyState.Loading -> Box(modifier.padding(32.dp), contentAlignment = Alignment.TopCenter) { CircularProgressIndicator() }
        is EnergyState.Failed -> Box(modifier.padding(16.dp)) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Text(state.message, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(16.dp))
            }
        }
        is EnergyState.Loaded -> EnergyList(state.report, modifier, initialOpen)
    }
}

@Composable
private fun EnergyList(report: EnergyReport, modifier: Modifier, initialOpen: Set<String>) {
    var shown by rememberSaveable { mutableStateOf(MONTH_STEP) }
    // 開いている月は画面の中だけで覚える (保存はしない)
    var open by remember { mutableStateOf(initialOpen) }
    val rest = report.months.size - shown
    val currentKey = report.months.firstOrNull()?.key
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(report.months.take(shown), key = { it.key }) { m ->
            MonthCard(m, report, past = m.key != currentKey, isOpen = m.key in open) {
                open = if (m.key in open) open - m.key else open + m.key
            }
        }
        if (rest > 0) {
            item(key = "more") {
                OutlinedButton(onClick = { shown += MONTH_STEP }, modifier = Modifier.fillMaxWidth()) {
                    Text("さらに前の月を表示 (あと $rest か月)")
                }
            }
        }
        item(key = "note") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MarkLegend()
                Text(
                    "節約 = ソーラーで賄えた出力 × 単価 ${plain(report.pricePerKwh)} 円/kWh。" +
                        "ソーラーの入力は全機器の合計で貯め、出力 (Transfer とバイパスは除く) がその貯めから使います。" +
                        "Transfer は入力・出力に含めず、バイパスは両方に含みます。ロスは推定です。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun MonthCard(entry: MonthEntry, report: EnergyReport, past: Boolean, isOpen: Boolean, onToggle: () -> Unit) {
    val e = entry.energy
    Card(Modifier.fillMaxWidth()) {
        Column(
            Modifier.then(if (e != null) Modifier.clickable(onClick = onToggle) else Modifier).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (isOpen && e != null) "▾" else "▸", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    "${entry.year}年${entry.month}月",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 6.dp),
                )
                if (e == null) {
                    Text(
                        "記録はありません",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 12.dp),
                    )
                }
            }
            if (e != null) {
                MonthSummary(e, report, past)
                if (isOpen) DayTable(e, report, past)
            }
        }
    }
}

/** 今月は全項目。先月より前は節約・ソーラー・出力と日照だけ (ダッシュボードの履歴と同じ絞り方) */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MonthSummary(e: MonthEnergy, report: EnergyReport, past: Boolean) {
    val style = if (past) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        MarkStat(EnergyMark.SAVED, yen(report.yenOf(e.whSaved)), "円", style = style)
        if (!past) MarkStat(EnergyMark.IN, kwh(e.whIn), "kWh", style = style)
        MarkStat(EnergyMark.SOLAR, kwh(e.whSolar), "kWh", style = style)
        MarkStat(EnergyMark.OUT, kwh(e.whOut), "kWh", style = style)
        if (!past) {
            if (e.hasTransfer) MarkStat(EnergyMark.TRANSFER, kwh(e.whTransfer), "kWh", style = style)
            if (e.hasBypass) MarkStat(EnergyMark.BYPASS, kwh(e.whBypass), "kWh", style = style)
            MarkStat(EnergyMark.LOSS, kwh(e.whLoss), "kWh", style = style)
        }
        e.sunHours?.let {
            MarkStat(EnergyMark.SUN, it.roundToInt().toString(), "h", style = MaterialTheme.typography.labelMedium)
        }
    }
}

// 日の表の列の幅 (日付の列だけ広い)。Transfer の列は、今月に給電があったときだけ出す
private const val DAY_COL = 1.5f
private const val NUM_COL = 1f
// ロスの「(0.010 loss)」が 1 行に収まる幅
private const val XFER_COL = 1.4f

@Composable
private fun DayTable(e: MonthEnergy, report: EnergyReport, past: Boolean) {
    val hasX = !past && e.hasTransfer
    Column {
        HorizontalDivider()
        Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.Bottom) {
            Text(
                "日",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(DAY_COL),
            )
            if (!past) HeaderMark(EnergyMark.IN, NUM_COL)
            HeaderMark(EnergyMark.SOLAR, NUM_COL)
            HeaderMark(EnergyMark.OUT, NUM_COL)
            if (hasX) HeaderMark(EnergyMark.TRANSFER, XFER_COL)
            // 節約の列は、値に付く「円」で分かるので見出しを出さない
            Spacer(Modifier.weight(NUM_COL))
        }
        HorizontalDivider()
        e.days.forEach { d -> DayRow(d, report, past, hasX) }
    }
}

@Composable
private fun RowScope.HeaderMark(mark: EnergyMark, weight: Float) {
    Column(Modifier.weight(weight), horizontalAlignment = Alignment.End) {
        MarkIcon(mark, iconHeight(MaterialTheme.typography.bodyMedium))
        Text("kWh", style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = mark.color())
    }
}

@Composable
private fun DayRow(d: DayEnergy, report: EnergyReport, past: Boolean, hasX: Boolean) {
    val sub = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp)
    Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(DAY_COL)) {
            Text(
                dayLabel(d.day),
                style = MaterialTheme.typography.bodySmall,
                color = if (isWeekend(d.day)) MaterialTheme.colorScheme.error else Color.Unspecified,
            )
            d.weather?.let { w ->
                val t = "${w.tmax?.roundToInt() ?: "-"}/${w.tmin?.roundToInt() ?: "-"}℃"
                Text(
                    "${weatherIcon(w.code).emoji} $t",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (!past) NumCell(kwh(d.whIn), EnergyMark.IN.color())
        NumCell(kwh(d.whSolar), EnergyMark.SOLAR.color())
        Column(Modifier.weight(NUM_COL), horizontalAlignment = Alignment.End) {
            Text(kwh(d.whOut), style = MaterialTheme.typography.bodySmall, color = EnergyMark.OUT.color())
            // バイパスは列にしない (列を増やすと、Transfer もある月に日付の列が折り返す)
            if (!past && showsKwh(d.whBypass)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    MarkIcon(EnergyMark.BYPASS, iconHeight(sub))
                    Text(kwh(d.whBypass), style = sub, maxLines = 1, color = EnergyMark.BYPASS.color())
                }
            }
        }
        if (hasX) {
            Column(Modifier.weight(XFER_COL), horizontalAlignment = Alignment.End) {
                if (showsKwh(d.whTransfer)) {
                    Text(kwh(d.whTransfer), style = MaterialTheme.typography.bodySmall, color = EnergyMark.TRANSFER.color())
                    // ロスは数 Wh のことが多く、小数 2 桁の kWh だと 0.00 になるので 3 桁で出す
                    if (d.whTransferLoss >= 0.5) {
                        Text(
                            "(${fixed(d.whTransferLoss / 1000, 3)} loss)",
                            style = sub,
                            maxLines = 1,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        Text(
            buildAnnotatedString {
                append(yen(report.yenOf(d.whSaved)))
                withStyle(SpanStyle(fontSize = MaterialTheme.typography.labelSmall.fontSize)) { append("円") }
            },
            style = MaterialTheme.typography.bodySmall,
            color = EnergyMark.SAVED.color(),
            textAlign = TextAlign.End,
            modifier = Modifier.weight(NUM_COL),
        )
    }
}

@Composable
private fun RowScope.NumCell(text: String, color: Color) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = color, textAlign = TextAlign.End, modifier = Modifier.weight(NUM_COL))
}
