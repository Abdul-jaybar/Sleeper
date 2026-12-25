package app.sleeper.design

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import app.sleeper.core.Fmt
import app.sleeper.core.Night
import app.sleeper.core.Stats
import app.sleeper.core.local
import app.sleeper.core.verdict
import kotlin.math.roundToInt

enum class Sticker(val title: String) { None("None"), Hours("Hours"), Dial("Dial"), Lashes("Lashes"), Verdict("Verdict"), Small("Small") }
enum class Timer(val title: String) { None("None"), Clock("Clock"), Elapsed("Asleep"), Dial("Dial"), Lashes("Lashes") }

/** How a night is dressed for sharing. [x] and [y] are where the sticker's centre sits, 0..1. */
data class Look(
    val sticker: Sticker = Sticker.Hours,
    val timer: Timer = Timer.Clock,
    val x: Float = 0.5f,
    val y: Float = 0.72f,
    val speed: Float = 1f,
    val from: Float = 0f,
    val to: Float = 1f,
)

private val drop = Shadow(Color(0x8C000000), Offset(0f, 2f), 16f)

/**
 * Draws the overlays. The editor's preview, the exported film and the picture all call this one
 * function, so what you see is what your friends get. Sizes are fractions of the frame's width.
 */
class LookPainter(private val text: TextMeasurer, private val goal: Float) {

    fun DrawScope.paint(night: Night, look: Look, at: Float) {
        timer(night, look.timer, at)
        if (look.sticker != Sticker.None) {
            val c = Offset(size.width * look.x, size.height * look.y)
            sticker(night, look.sticker, c, size.width)
        }
    }

    private fun DrawScope.sp(px: Float): TextUnit = px.toSp()

    private fun DrawScope.line(s: String, style: TextStyle, center: Offset) = line(AnnotatedString(s), style, center)

    private fun DrawScope.line(s: AnnotatedString, style: TextStyle, center: Offset, align: Float = 0.5f, shade: Boolean = true) {
        val m = text.measure(s, if (shade) style.copy(shadow = drop) else style, softWrap = false, maxLines = 1, constraints = Constraints())
        drawText(m, topLeft = center - Offset(m.size.width * align, m.size.height / 2f))
    }

    fun DrawScope.sticker(night: Night, kind: Sticker, c: Offset, w: Float) {
        val span = Fmt.span(night.millis)
        // On the camera-free picture the background already carries the colour.
        val glow = if (night.video == null) Ink.linen else Ink.light(maxOf(night.hours, 5.8f))
        when (kind) {
            Sticker.None -> {}
            Sticker.Hours -> {
                line(span, Type.display(sp(w * 0.2f), glow), c)
                line(Fmt.range(night), Type.stamp(Color.White, sp(w * 0.034f)), c + Offset(0f, w * 0.125f))
                signature(c + Offset(0f, w * 0.205f), w)
            }
            Sticker.Dial -> {
                val d = w * 0.52f
                translate(c.x - d / 2, c.y - d / 2) { sized(Size(d, d)) { dial(night.startAt.let { it.hour * 60 + it.minute }, (night.millis / 60_000).toInt(), base = Color.White, length = 0.13f) } }
                line(span, Type.display(sp(w * 0.105f)), c)
                line(Fmt.short(night.day), Type.text(sp(w * 0.034f), Color.White, FontWeight.SemiBold), c + Offset(0f, w * 0.078f))
                signature(c + Offset(0f, w * 0.335f), w)
            }
            Sticker.Lashes -> {
                val strip = Size(w * 0.78f, w * 0.17f)
                line(span, Type.display(sp(w * 0.135f), glow), c - Offset(0f, w * 0.15f))
                translate(c.x - strip.width / 2, c.y - strip.height / 2 + w * 0.03f) { sized(strip) { nightLashes(night, 60, still = Color.White.copy(alpha = 0.85f)) } }
                line(Fmt.range(night), Type.stamp(Color.White, sp(w * 0.032f)), c + Offset(0f, w * 0.16f))
                signature(c + Offset(0f, w * 0.235f), w)
            }
            Sticker.Verdict -> {
                line(verdict(night.hours, goal), Type.display(sp(w * 0.105f)), c - Offset(0f, w * 0.05f))
                line("$span of sleep", Type.text(sp(w * 0.042f), glow, FontWeight.SemiBold), c + Offset(0f, w * 0.045f))
                signature(c + Offset(0f, w * 0.13f), w)
            }
            Sticker.Small -> {
                line(span, Type.display(sp(w * 0.1f)), c)
                signature(c + Offset(0f, w * 0.085f), w)
            }
        }
    }

    /** A whole week on one tall picture, for sharing. */
    fun DrawScope.week(stats: Stats, name: String) {
        val w = size.width; val h = size.height
        val week = stats.week()
        val slept = week.filter { it.second > 0 }
        val average = if (slept.isEmpty()) 0f else slept.map { it.second }.average().toFloat()
        drawRect(Ink.room)
        val left = w * 0.09f
        line(AnnotatedString(if (name.isBlank()) "My week" else "$name's week"), Type.text(sp(w * 0.042f), Ink.dim, FontWeight.SemiBold), Offset(left, h * 0.095f), 0f, false)
        line(AnnotatedString(Fmt.hours(slept.sumOf { it.second.toDouble() }.toFloat())), Type.display(sp(w * 0.225f), Ink.light(maxOf(average, 4.6f))), Offset(left, h * 0.18f), 0f, false)
        line(AnnotatedString("${Fmt.hours(average)} a night, over ${slept.size} ${if (slept.size == 1) "night" else "nights"}"), Type.text(sp(w * 0.038f), Ink.linen, FontWeight.Medium), Offset(left, h * 0.262f), 0f, false)
        val full = w - left * 2; val gap = w * 0.018f; val bar = (full - gap * 6) / 7
        val base = h * 0.82f; val tall = h * 0.5f
        week.forEachIndexed { i, (day, hours) ->
            val x = left + i * (bar + gap)
            val r = CornerRadius(bar * 0.24f)
            drawRoundRect(Ink.surface, Offset(x, base - tall), Size(bar, tall), r)
            if (hours > 0) {
                val t = tall * (hours / 10f).coerceIn(0.09f, 1f)
                drawRoundRect(Ink.light(hours), Offset(x, base - t), Size(bar, t), r)
                line(AnnotatedString("%.1f".format(hours)), Type.display(sp(w * 0.044f), Ink.onLight(hours)), Offset(x + bar / 2, base - w * 0.045f), shade = false)
            }
            line(AnnotatedString(day.dayOfWeek.getDisplayName(java.time.format.TextStyle.NARROW, java.util.Locale.getDefault())), Type.text(sp(w * 0.034f), Ink.dim, FontWeight.SemiBold), Offset(x + bar / 2, base + w * 0.05f), shade = false)
        }
        signature(Offset(w / 2, h * 0.92f), w * 1.15f)
    }

    private fun DrawScope.signature(c: Offset, w: Float) {
        val style = Type.display(sp(w * 0.052f))
        val m = text.measure(AnnotatedString("Sleeper"), style.copy(shadow = drop), softWrap = false, maxLines = 1)
        val icon = w * 0.058f
        val x = c.x - (icon + w * 0.012f + m.size.width) / 2
        translate(x, c.y - icon / 2) { sized(Size(icon, icon)) { mark(0f, Color.White) } }
        drawText(m, topLeft = Offset(x + icon + w * 0.012f, c.y - m.size.height / 2f))
    }

    fun DrawScope.timer(night: Night, kind: Timer, at: Float) {
        val w = size.width
        val now = (night.start + (night.millis * at).toLong())
        val c = Offset(w / 2, size.height * 0.17f)
        when (kind) {
            Timer.None -> {}
            Timer.Clock -> line(Type.ticking(Fmt.time(now.local())), Type.display(sp(w * 0.115f), tabular = true), c)
            Timer.Elapsed -> {
                line(Type.ticking(Fmt.stopwatch(now - night.start)), Type.display(sp(w * 0.115f), tabular = true), c)
                line("asleep", Type.text(sp(w * 0.034f), Color.White, FontWeight.SemiBold), c + Offset(0f, w * 0.078f))
            }
            Timer.Dial -> {
                val d = w * 0.36f
                val at0 = Offset(w / 2, size.height * 0.19f)
                translate(at0.x - d / 2, at0.y - d / 2) { sized(Size(d, d)) { dial(night.startAt.let { it.hour * 60 + it.minute }, (night.millis / 60_000 * at).roundToInt(), base = Color.White, length = 0.13f) } }
                line(Type.ticking(Fmt.digits(now.local().hour, now.local().minute)), Type.display(sp(w * 0.088f), tabular = true), at0)
            }
            Timer.Lashes -> {
                val strip = Size(w * 0.84f, w * 0.12f)
                translate((w - strip.width) / 2, size.height * 0.93f - strip.height) { sized(strip) { nightLashes(night, 60, still = Color.White.copy(alpha = 0.9f), head = at) } }
            }
        }
    }

    private inline fun DrawScope.sized(s: Size, crossinline draw: DrawScope.() -> Unit) {
        val was = drawContext.size
        drawContext.size = s
        draw()
        drawContext.size = was
    }
}
