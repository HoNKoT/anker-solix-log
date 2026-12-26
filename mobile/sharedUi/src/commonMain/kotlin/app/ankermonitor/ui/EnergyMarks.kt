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
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp

/**
 * 電力量の項目。色を付けるのは印 (絵か、項目名のラベル) だけで、数値は地の文字色、単位は灰色で出す
 * (ダッシュボード dashboard.html の mark() / stat() と同じ決まり)。
 * 絵にするのは、絵だけで言い切れるソーラー・Transfer・日照だけ。入力と出力を同じ矢印の色違いにすると、
 * 数値に色が無いので色だけが見分ける手がかりになる。だからラベルにする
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

    val hasIcon: Boolean get() = this == SOLAR || this == TRANSFER || this == SUN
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
 * 絵の印 ([EnergyMark.hasIcon] の項目だけ)。絵文字は使わない (☀ は日の行で「晴れ」の意味に使っていて、形も Android と iOS で違う)。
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
    val named = if (description != null) Modifier.semantics { contentDescription = description } else Modifier
    Canvas(modifier.size(height).then(named)) {
        val k = size.height / 24f
        when (mark) {
            EnergyMark.SOLAR -> solar(k, color)
            EnergyMark.TRANSFER -> transfer(k, color)
            EnergyMark.SUN -> horizonSun(k, color)
            else -> Unit
        }
    }
}

/** ラベルの印 (絵の無い項目)。数値より小さい字で、項目の色で出す */
@Composable
internal fun MarkLabel(
    mark: EnergyMark,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.labelSmall,
) {
    Text(mark.label, modifier, style = style, fontWeight = FontWeight.SemiBold, color = mark.color(), maxLines = 1)
}

// 形は dashboard.html の INICON.solar / INICON.share / EI.sun と同じ座標 (24 の升目)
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

/** 数値 + 小さい灰色の単位。数値の色は、これを出す Text の色のまま */
@Composable
internal fun valueWithUnit(
    value: String,
    unit: String,
    valueWeight: FontWeight? = null,
    unitSize: TextUnit = MaterialTheme.typography.labelSmall.fontSize,
): AnnotatedString {
    val unitStyle = SpanStyle(fontSize = unitSize, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    return buildAnnotatedString {
        withStyle(SpanStyle(fontWeight = valueWeight)) { append(value) }
        withStyle(unitStyle) { append(unit) }
    }
}

/** 印 + 数値 + 単位。絵の印は [style] の文字の大きさに合わせる */
@Composable
internal fun MarkStat(
    mark: EnergyMark,
    value: String,
    unit: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.titleMedium,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        // 絵にはベースラインが無いので、ベースラインでそろえるのはラベルと数値だけ
        if (mark.hasIcon) MarkIcon(mark, iconHeight(style)) else MarkLabel(mark, Modifier.alignByBaseline())
        Text(
            // 日照は電力量ではないので、太字にしない
            valueWithUnit(value, unit, valueWeight = if (mark == EnergyMark.SUN) FontWeight.Medium else FontWeight.Bold),
            modifier = Modifier.alignByBaseline(),
            style = style,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** 絵の印の一覧。スマホでは印に触れても説明が出ないので、絵だけで出す項目の名前はここに書く */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MarkLegend(modifier: Modifier = Modifier) {
    val style = MaterialTheme.typography.labelSmall
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        EnergyMark.entries.filter { it.hasIcon }.forEach { mark ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                MarkIcon(mark, iconHeight(style), description = null)
                Text(mark.label, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
