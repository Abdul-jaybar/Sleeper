package app.sleeper.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.sleeper.core.Night

/**
 * Sleeper's look: a dark room, linen text, one ember.
 * The only other colour in the app is [light], and it always means the same thing: hours slept.
 */
object Ink {
    val room = Color(0xFF0B0A09)
    val surface = Color(0xFF151311)
    val raised = Color(0xFF211E1A)
    val line = Color(0xFF2B2723)
    val linen = Color(0xFFF5EFE4)
    val dim = Color(0xFFA59D91)
    val faint = Color(0xFF6E675E)
    val ember = Color(0xFFFF6B3D)
    /** Digits on the bedside clock. Long wavelengths only, so it does not wake you. */
    val nightRed = Color(0xFFD8331C)

    private val ramp = listOf(
        0f to Color(0xFF2A100B), 2f to Color(0xFF4C170E), 4f to Color(0xFF8C2A15), 5f to Color(0xFFC2431F),
        6f to Color(0xFFF0672F), 7f to Color(0xFFFA9A4E), 8f to Color(0xFFFFCB8E), 9.5f to Color(0xFFFFF0D6),
    )

    /** Hours as light: two hours is the last of the coals, nine is full daylight. */
    fun light(hours: Float): Color {
        val h = hours.coerceIn(0f, 9.5f)
        val i = ramp.indexOfLast { it.first <= h }.coerceAtMost(ramp.size - 2)
        val (a, ca) = ramp[i]; val (b, cb) = ramp[i + 1]
        return lerp(ca, cb, (h - a) / (b - a))
    }

    /** Text that stays readable on top of [light]. */
    fun onLight(hours: Float): Color = if (hours >= 5.6f) Color(0xFF1C0F08) else linen
}

object Type {
    lateinit var serif: FontFamily
    lateinit var sans: FontFamily
    lateinit var mono: FontFamily

    /** Every time and duration in the app is set in this. */
    fun display(size: TextUnit, color: Color = Ink.linen, tabular: Boolean = false) = TextStyle(
        fontFamily = serif, fontSize = size, color = color, lineHeight = 1.02.em, letterSpacing = (-0.012).em,
        fontFeatureSettings = if (tabular) "lnum, tnum" else "lnum",
    )
    /** Ticking digits keep their places, but the colons between them stay close. */
    fun ticking(s: String): AnnotatedString = buildAnnotatedString {
        append(s)
        s.forEachIndexed { i, c -> if (!c.isDigit()) addStyle(SpanStyle(fontFeatureSettings = "lnum, pnum"), i, i + 1) }
    }

    fun text(size: TextUnit = 15.sp, color: Color = Ink.linen, weight: FontWeight = FontWeight.Normal) = TextStyle(
        fontFamily = sans, fontSize = size, color = color, fontWeight = weight, lineHeight = 1.42.em, letterSpacing = (-0.006).em,
    )
    val label get() = text(15.sp, weight = FontWeight.SemiBold)
    val body get() = text(15.sp, Ink.dim)
    val small get() = text(13.sp, Ink.dim)
    fun stamp(color: Color = Ink.dim, size: TextUnit = 12.sp) =
        TextStyle(fontFamily = mono, fontSize = size, color = color, lineHeight = 1.4.em)
}

/** Small physical answers to touch. The phone supplies the real ones. */
interface Haptics {
    fun tick() {}
    fun press() {}
    fun thud() {}
    /** Long fade as the screen closes its eyes. */
    fun exhale() {}
    /** Building pressure while something is held. 0..1 */
    fun build(at: Float) {}
    fun success() {}
    fun plug() {}
}

/** Everything a screen needs from the phone that Compose alone can't draw. */
interface Platform {
    val feel: Haptics
    @Composable fun Viewfinder(modifier: Modifier)
    @Composable fun Cover(night: Night, modifier: Modifier)
    @Composable fun Video(night: Night, playing: Boolean, speed: Float, modifier: Modifier, onProgress: (Float) -> Unit)
}

val LocalPlatform = staticCompositionLocalOf<Platform> { error("No platform") }
