package app.ankermonitor.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 電力量の項目。画面には項目名を書かず、ダッシュボード (dashboard.html の EI / EL) と同じ色と印で見分ける。
 * 節約は「円」で分かるので印を付けない。ロスはダッシュボードにも印が無いので、言葉のまま出す
 */
internal enum class EnergyMark(val label: String) {
    SAVED("節約"),
    IN("入力"),
    SOLAR("ソーラー"),
    OUT("出力"),
    TRANSFER("Transfer"),
    BYPASS("バイパス"),
    LOSS("ロス"),
    SUN("日照"),
    ;

    val hasIcon: Boolean get() = this != SAVED && this != LOSS
}

@Composable
internal fun EnergyMark.color(): Color = when (this) {
    EnergyMark.SAVED, EnergyMark.IN, EnergyMark.SOLAR -> flowInColor()
    EnergyMark.OUT -> flowOutColor()
    EnergyMark.TRANSFER -> flowTransferColor()
    EnergyMark.BYPASS -> flowBypassColor()
    EnergyMark.LOSS, EnergyMark.SUN -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
internal fun iconHeight(style: TextStyle): Dp = with(LocalDensity.current) { style.fontSize.toDp() }

/**
 * 項目の印。絵文字は使わない (☀ は日の行で「晴れ」の意味に使っていて、形も Android と iOS で違う)。
 * [description] は、すぐ横に項目名を書くとき (凡例) だけ null にする
 */
@Composable
internal fun MarkIcon(
    mark: EnergyMark,
    height: Dp,
    modifier: Modifier = Modifier,
    description: String? = mark.label,
) {
    val color = mark.color()
    val wide = mark == EnergyMark.IN || mark == EnergyMark.OUT || mark == EnergyMark.BYPASS
    val named = if (description != null) Modifier.semantics { contentDescription = description } else Modifier
    Canvas(modifier.size(if (wide) height * (32f / 24f) else height, height).then(named)) {
        val k = size.height / 24f
        when (mark) {
            EnergyMark.IN, EnergyMark.OUT, EnergyMark.BYPASS -> chevrons(k, color)
            EnergyMark.SOLAR -> solar(k, color)
            EnergyMark.TRANSFER -> transfer(k, color)
            EnergyMark.SUN -> horizonSun(k, color)
            EnergyMark.SAVED, EnergyMark.LOSS -> Unit
        }
    }
}

// 形は dashboard.html の CHEV / INICON.solar / INICON.share / EI.sun と同じ座標 (24 の升目。矢印だけ 32×24)。
// FlowArrow は流れ続けるので使わない (表の行ごとに無限のアニメーションが走る)
private fun DrawScope.chevrons(k: Float, color: Color) {
    val stroke = Stroke(width = 3f * k, cap = StrokeCap.Round, join = StrokeJoin.Round)
    listOf(3f to 0.4f, 12f to 0.7f, 21f to 1f).forEach { (x, alpha) ->
        val path = Path().apply {
            moveTo(x * k, 4f * k)
            lineTo((x + 8f) * k, 12f * k)
            lineTo(x * k, 20f * k)
        }
        drawPath(path, color = color, alpha = alpha, style = stroke)
    }
}

private fun DrawScope.ray(k: Float, color: Color, x1: Float, y1: Float, x2: Float, y2: Float) =
    drawLine(color, Offset(x1 * k, y1 * k), Offset(x2 * k, y2 * k), strokeWidth = 2f * k, cap = StrokeCap.Round)

private fun DrawScope.solar(k: Float, color: Color) {
    drawCircle(color, radius = 5f * k, center = Offset(12f * k, 12f * k))
    ray(k, color, 12f, 2f, 12f, 5f)
    ray(k, color, 12f, 19f, 12f, 22f)
    ray(k, color, 2f, 12f, 5f, 12f)
    ray(k, color, 19f, 12f, 22f, 12f)
    ray(k, color, 4.9f, 4.9f, 7f, 7f)
    ray(k, color, 17f, 17f, 19.1f, 19.1f)
    ray(k, color, 4.9f, 19.1f, 7f, 17f)
    ray(k, color, 17f, 7f, 19.1f, 4.9f)
}

private fun DrawScope.transfer(k: Float, color: Color) {
    val stroke = Stroke(width = 2f * k, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val path = Path().apply {
        moveTo(4f * k, 8f * k)
        lineTo(18f * k, 8f * k)
        lineTo(15f * k, 5f * k)
        moveTo(20f * k, 16f * k)
        lineTo(6f * k, 16f * k)
        lineTo(9f * k, 19f * k)
    }
    drawPath(path, color = color, style = stroke)
}

// ソーラー (kWh) の太陽と取り違えないように、日照は地平線から出る半分の太陽にする
private fun DrawScope.horizonSun(k: Float, color: Color) {
    ray(k, color, 2f, 19f, 22f, 19f)
    drawArc(
        color = color,
        startAngle = 180f,
        sweepAngle = 180f,
        useCenter = false,
        topLeft = Offset(6.5f * k, 13.5f * k),
        size = Size(11f * k, 11f * k),
        style = Stroke(width = 2f * k, cap = StrokeCap.Round),
    )
    ray(k, color, 12f, 6f, 12f, 9f)
    ray(k, color, 4.6f, 11.6f, 6.7f, 13.7f)
    ray(k, color, 19.4f, 11.6f, 17.3f, 13.7f)
}

/** 印 + 数値 + 小さい単位。印は [style] の文字の大きさに合わせる */
@Composable
internal fun MarkStat(
    mark: EnergyMark,
    value: String,
    unit: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.titleMedium,
) {
    val color = mark.color()
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        if (mark.hasIcon) MarkIcon(mark, iconHeight(style))
        if (mark == EnergyMark.LOSS) Text(mark.label, style = MaterialTheme.typography.labelSmall, color = color)
        Text(
            buildAnnotatedString {
                // 日照は電力量ではないので、太字にしない
                withStyle(SpanStyle(fontWeight = if (mark == EnergyMark.SUN) FontWeight.Medium else FontWeight.Bold)) { append(value) }
                withStyle(SpanStyle(fontSize = MaterialTheme.typography.labelSmall.fontSize)) { append(unit) }
            },
            style = style,
            color = color,
        )
    }
}

/** 印の一覧。スマホでは印に触れても説明が出ないので、項目名はここにだけ書く */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MarkLegend(modifier: Modifier = Modifier) {
    val style = MaterialTheme.typography.labelSmall
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        EnergyMark.entries.filter { it != EnergyMark.LOSS }.forEach { mark ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                if (mark.hasIcon) {
                    MarkIcon(mark, iconHeight(style), description = null)
                } else {
                    Text("円", style = style, fontWeight = FontWeight.Bold, color = mark.color())
                }
                Text(mark.label, style = style, color = mark.color())
            }
        }
    }
}
