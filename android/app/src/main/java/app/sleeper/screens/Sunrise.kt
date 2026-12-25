package app.sleeper.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sleeper.core.Fmt
import app.sleeper.design.Gap
import app.sleeper.design.Mark
import app.sleeper.design.T
import app.sleeper.design.Type
import app.sleeper.design.dawn
import app.sleeper.design.press
import java.time.LocalDateTime

data class SunriseUi(
    val now: LocalDateTime,
    /** 0 at first light, 1 when the alarm goes off. */
    val light: Float,
    val ringing: Boolean,
    val name: String,
    val snoozeMinutes: Int,
    val snoozedUntil: LocalDateTime? = null,
)

@Composable
fun Sunrise(ui: SunriseUi, onSnooze: () -> Unit, onUp: () -> Unit) {
    val light by animateFloatAsState(if (ui.ringing) 1f else ui.light, tween(900))
    val ink = lerp(Color(0xFFFF7A4D), Color(0xFF2A130A), ((light - 0.6f) * 5f).coerceIn(0f, 1f))
    // Lower down the sky is brighter sooner, so its type turns to linen, then to dark.
    val low = if (light < 0.72f) lerp(Color(0xFFE8552F), Color(0xFFFFE9CF), (light * 4f).coerceIn(0f, 1f)) else ink
    val open = remember { Animatable(if (ui.ringing) 1f else 0f) }
    LaunchedEffect(ui.ringing) { open.animateTo(if (ui.ringing) 1f else 0f, tween(1400, easing = FastOutSlowInEasing)) }
    val breath by rememberInfiniteTransition().animateFloat(1f, 1.05f, infiniteRepeatable(tween(1100), RepeatMode.Reverse))

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > maxHeight
        val digits = ((if (wide) maxHeight.value * 0.42f else maxWidth.value * 0.36f) / LocalDensity.current.fontScale).sp
        Canvas(Modifier.fillMaxSize()) { dawn(light) }
        Column(Modifier.align(if (wide) Alignment.CenterStart else Alignment.TopCenter).padding(top = if (wide) 0.dp else 118.dp, start = if (wide) 60.dp else 0.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            T(
                when {
                    ui.ringing -> (when (ui.now.hour) { in 4..11 -> "Good morning"; in 12..17 -> "Good afternoon"; else -> "Good evening" }) + if (ui.name.isBlank()) "" else ", ${ui.name}"
                    ui.snoozedUntil != null -> "Ringing again at ${Fmt.time(ui.snoozedUntil)}"
                    else -> "First light"
                },
                Type.text(18.sp, ink.copy(alpha = 0.85f), FontWeight.Medium),
            )
            Gap(4.dp)
            T(Fmt.digits(ui.now.hour, ui.now.minute), Type.display(digits, ink))
        }
        Column(Modifier.align(if (wide) Alignment.CenterEnd else Alignment.BottomCenter).padding(bottom = if (wide) 0.dp else 62.dp, end = if (wide) 70.dp else 0.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            HoldRing("Hold to get up", low, 176.dp, 1300, onUp, Modifier.graphicsLayer { if (ui.ringing) { scaleX = breath; scaleY = breath } }) {
                Mark(84.dp, open = open.value, color = low)
            }
            Gap(16.dp)
            T("Hold to get up", Type.text(17.sp, low, FontWeight.SemiBold))
            Gap(6.dp)
            Box(Modifier.graphicsLayer { alpha = if (ui.ringing) 1f else 0f }.press(enabled = ui.ringing, onClick = onSnooze).padding(horizontal = 26.dp, vertical = 13.dp)) {
                T("Snooze ${ui.snoozeMinutes} minutes", Type.text(16.sp, ink.copy(alpha = 0.72f), FontWeight.Medium))
            }
        }
    }
}
