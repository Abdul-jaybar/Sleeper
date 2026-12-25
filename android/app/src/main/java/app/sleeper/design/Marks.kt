package app.sleeper.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import app.sleeper.core.Night
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The Sleeper mark. A closed eye with its lashes down; turned half way round it is the sun coming up.
 * [open] 0 is asleep, 1 is awake.
 */
@Composable
fun Mark(size: Dp, modifier: Modifier = Modifier, open: Float = 0f, color: Color = Ink.linen, rays: Float = 1f) =
    Canvas(modifier.size(size)) { mark(open, color, rays) }

fun DrawScope.mark(open: Float, color: Color, rays: Float = 1f) = rotate(180f * open) {
    val u = size.minDimension
    val c = Offset(size.width / 2, size.height / 2 - u * 0.17f)
    val r = u * 0.27f
    val w = u * 0.062f
    val sweep = 148f
    drawArc(color, 90f - sweep / 2, sweep, false, Offset(c.x - r, c.y - r), Size(r * 2, r * 2), style = Stroke(w, cap = StrokeCap.Round))
    val n = 5
    for (i in 0 until n) {
        val a = (90f - 56f + 112f * i / (n - 1)) * PI.toFloat() / 180
        val from = r + u * 0.115f
        val to = from + u * (0.105f + 0.05f * open) * rays
        drawLine(color, c + Offset(cos(a) * from, sin(a) * from), c + Offset(cos(a) * to, sin(a) * to), w, StrokeCap.Round)
    }
}

/**
 * The ring round the start button is a real twelve-hour dial, one tick for ten minutes.
 * Lit ticks are the sleep you would get if you started now, coloured by how much light it is worth.
 */
fun DrawScope.dial(fromMinute: Int, sleepMinutes: Int, reveal: Float = 1f, base: Color = Ink.linen, length: Float = 0.10f, stroke: Float = 0.013f) {
    val r = size.minDimension / 2
    val c = Offset(size.width / 2, size.height / 2)
    val first = (fromMinute % 720) / 10
    val lit = min(72, sleepMinutes / 10)
    for (i in 0 until 72) {
        val step = (i - first + 72) % 72
        val on = step < lit * reveal
        val hour = i % 6 == 0
        val a = (i / 72f * 360f - 90f) * PI.toFloat() / 180
        val inner = r * (1 - if (hour) length * 1.45f else length)
        val color = if (on) Ink.light(max(3.6f, step / 6f)) else base.copy(alpha = if (hour) 0.42f else 0.2f)
        drawLine(color, c + Offset(cos(a) * inner, sin(a) * inner), c + Offset(cos(a) * r * 0.985f, sin(a) * r * 0.985f), max(2f, size.minDimension * stroke), StrokeCap.Round)
    }
}

/**
 * The night drawn as lashes: one line per slice of time, longer when you moved or the room was loud,
 * ember where you snored.
 */
fun DrawScope.nightLashes(night: Night, lines: Int, reveal: Float = 1f, still: Color = Ink.linen.copy(alpha = 0.55f), snore: Color = Ink.ember, head: Float = -1f) {
    val minutes = max(1, max(night.movement.size, night.noise.size))
    val snores = night.snore.toHashSet()
    val gap = size.width / lines
    val w = gap * 0.42f
    for (i in 0 until lines) {
        val a = i * minutes / lines
        val b = max(a + 1, (i + 1) * minutes / lines)
        var level = 0f; var hit = 0
        for (m in a until b) {
            level = max(level, max(night.movement.getOrElse(m) { 0f }, night.noise.getOrElse(m) { 0f } * 0.7f))
            if (m in snores) hit++
        }
        val grow = ((reveal * 1.5f - i / lines.toFloat() * 0.5f)).coerceIn(0f, 1f)
        val h = size.height * (0.08f + 0.92f * level.coerceIn(0f, 1f)) * grow
        val x = gap * (i + 0.5f)
        val color = if (hit * 3 >= b - a) snore else still
        val passed = head < 0 || i / lines.toFloat() <= head
        drawLine(if (passed) color else color.copy(alpha = color.alpha * 0.35f), Offset(x, size.height), Offset(x, size.height - max(h, w)), w, StrokeCap.Round)
    }
}

/** The screen closes its eyes: two lids meet in the middle. [closed] 0..1 */
@Composable
fun Lids(closed: Float, color: Color = Color.Black, modifier: Modifier = Modifier) = Canvas(modifier.fillMaxSize()) {
    if (closed <= 0f) return@Canvas
    if (closed >= 1f) { drawRect(color); return@Canvas }
    val h = size.height; val w = size.width
    val edge = h * 0.5f * closed
    val curve = h * 0.22f * (1 - closed) + h * 0.05f * (1 - closed * closed)
    drawPath(Path().apply {
        moveTo(0f, 0f); lineTo(w, 0f); lineTo(w, edge + curve * closed)
        quadraticBezierTo(w / 2, edge - curve, 0f, edge + curve * closed); close()
    }, color)
    drawPath(Path().apply {
        moveTo(0f, h); lineTo(w, h); lineTo(w, h - edge - curve * closed)
        quadraticBezierTo(w / 2, h - edge + curve, 0f, h - edge - curve * closed); close()
    }, color)
}

/**
 * Dawn, [t] 0..1. Starts as coals on the horizon and ends as plain daylight.
 * The same picture is the alarm, the share card for nights without a camera, and the end of the intro.
 */
fun DrawScope.dawn(t: Float) {
    fun ramp(vararg s: Pair<Float, Color>): Color {
        val i = s.indexOfLast { it.first <= t }.coerceIn(0, s.size - 2)
        return lerp(s[i].second, s[i + 1].second, ((t - s[i].first) / (s[i + 1].first - s[i].first)).coerceIn(0f, 1f))
    }
    val sky = ramp(0f to Color(0xFF050302), 0.35f to Color(0xFF2B0B08), 0.65f to Color(0xFF8A3A22), 0.85f to Color(0xFFE7A06A), 1f to Color(0xFFFBE3BF))
    val mid = ramp(0f to Color(0xFF0B0403), 0.35f to Color(0xFF741D0E), 0.65f to Color(0xFFE8703A), 0.85f to Color(0xFFFFC98F), 1f to Color(0xFFFFF1DA))
    val low = ramp(0f to Color(0xFF2A0A05), 0.35f to Color(0xFFD0431C), 0.65f to Color(0xFFFFB067), 0.85f to Color(0xFFFFE9C6), 1f to Color(0xFFFFFAF0))
    drawRect(Brush.verticalGradient(0f to sky, 0.55f to mid, 1f to low))
    val c = Offset(size.width / 2, size.height * (1.16f - 0.42f * t))
    val r = size.maxDimension * (0.34f + 0.5f * t)
    drawCircle(Brush.radialGradient(0f to low.copy(alpha = 0.95f), 0.35f to low.copy(alpha = 0.5f), 1f to Color.Transparent, center = c, radius = r), r, c)
}
