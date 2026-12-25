package app.sleeper.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sleeper.core.Fmt
import app.sleeper.core.Mode
import app.sleeper.core.Settings
import app.sleeper.design.Gap
import app.sleeper.design.Glyph
import app.sleeper.design.Icons
import app.sleeper.design.Ink
import app.sleeper.design.LocalPlatform
import app.sleeper.design.Mark
import app.sleeper.design.QuietButton
import app.sleeper.design.T
import app.sleeper.design.Type
import app.sleeper.design.dawn
import app.sleeper.design.dial
import app.sleeper.design.press
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

data class TonightUi(
    val now: LocalDateTime,
    val settings: Settings,
    val charging: Boolean = true,
    val battery: Int = 80,
    val cameraAllowed: Boolean = true,
    /** Things on this phone that could stop the alarm or the film. Empty when all is well. */
    val warnings: List<String> = emptyList(),
)

/** Minutes from [now] until the clock next shows the wake time. */
fun untilWake(now: LocalDateTime, s: Settings): Int {
    var at = now.withHour(s.alarmHour).withMinute(s.alarmMinute).withSecond(0).withNano(0)
    if (!at.isAfter(now)) at = at.plusDays(1)
    return ChronoUnit.MINUTES.between(now.withSecond(0).withNano(0), at).toInt()
}

internal val onFilm = Shadow(Color(0x99000000), Offset(0f, 2f), 18f)

@Composable
fun Tonight(
    ui: TonightUi,
    onStart: () -> Unit,
    onAlarm: () -> Unit,
    onDim: () -> Unit,
    onMode: (Mode) -> Unit,
    onFlip: () -> Unit,
    onZoom: () -> Unit,
    onAllowCamera: () -> Unit,
    onCheck: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = LocalPlatform.current
    val s = ui.settings
    val film = s.mode == Mode.Film
    val until = untilWake(ui.now, s)
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(Unit) { reveal.animateTo(1f, tween(1100, 120, FastOutSlowInEasing)) }

    Box(modifier.fillMaxSize().clip(RoundedCornerShape(30.dp)).background(Ink.surface)) {
        Crossfade(film && ui.cameraAllowed, animationSpec = tween(450)) { on ->
            if (on) p.Viewfinder(Modifier.fillMaxSize()) else Canvas(Modifier.fillMaxSize()) { dawn(0.24f) }
        }
        // Just enough shade for the type to sit on any room.
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x8C000000), 0.3f to Color(0x14000000), 0.55f to Color.Transparent, 1f to Color(0xB3000000))))

        Row(Modifier.fillMaxWidth().padding(14.dp), Arrangement.SpaceBetween) {
            FilmButton(if (film) Icons.Camera else Icons.CameraOff, if (film) "Turn the camera off" else "Turn the camera on") { onMode(if (film) Mode.Hours else Mode.Film) }
            FilmButton(Icons.MoonStars, "Night screen") { onDim() }
        }

        Column(Modifier.align(Alignment.TopCenter).padding(top = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.press("Wake time", onClick = onAlarm).padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                T(if (s.alarmOn) "Wake at" else "No alarm", Type.text(14.sp, Color.White.copy(alpha = 0.78f), FontWeight.Medium).copy(shadow = onFilm))
                if (s.alarmOn) Row(verticalAlignment = Alignment.Bottom) {
                    T(Fmt.digits(s.alarmHour, s.alarmMinute), Type.display(84.sp).copy(shadow = onFilm))
                    if (!Fmt.twentyFour) T(Fmt.half(s.alarmHour).lowercase(), Type.display(26.sp).copy(shadow = onFilm), Modifier.padding(start = 6.dp, bottom = 13.dp))
                } else T("Sleep in", Type.display(64.sp).copy(shadow = onFilm))
            }
        }

        if (film && !ui.cameraAllowed) Column(Modifier.align(Alignment.Center).padding(36.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            T("Sleeper films with your camera", Type.text(17.sp, weight = FontWeight.SemiBold), align = androidx.compose.ui.text.style.TextAlign.Center)
            Gap(6.dp)
            T("The film stays on this phone until you share it.", Type.body, align = androidx.compose.ui.text.style.TextAlign.Center)
            Gap(18.dp)
            QuietButton("Allow the camera", onClick = onAllowCamera)
        } else if (!film) Column(Modifier.align(Alignment.Center).padding(bottom = 30.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Mark(76.dp, color = Ink.linen.copy(alpha = 0.92f))
            Gap(12.dp)
            T("Hours only", Type.text(16.sp, weight = FontWeight.SemiBold))
            T("Nothing is filmed tonight.", Type.small)
        }

        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            when {
                ui.warnings.isNotEmpty() -> Notice(Icons.Warning, ui.warnings.first(), "Tap to fix it", Modifier.press(onClick = onCheck))
                !ui.charging -> Notice(Icons.Bolt, "Plug in before you sleep", "${ui.battery}% won't last a filmed night")
            }
            Gap(14.dp)
            AnimatedVisibility(film && ui.cameraAllowed, enter = fadeIn(), exit = fadeOut()) {
                Box(Modifier.press("Zoom", onClick = onZoom).size(52.dp, 34.dp).background(Color(0x8C000000), CircleShape), Alignment.Center) {
                    T("%.1f×".format(s.zoom), Type.text(13.sp, weight = FontWeight.SemiBold))
                }
            }
            Gap(12.dp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(30.dp)) {
                Side(Icons.Alarm, "Alarm", onAlarm)
                StartButton(ui.now.hour * 60 + ui.now.minute, if (s.alarmOn) until else 0, reveal.value, false, 138.dp, onStart)
                Side(Icons.Flip, "Switch camera", onFlip, film && ui.cameraAllowed)
            }
            Gap(12.dp)
            T(
                when {
                    !s.alarmOn -> "Start when you're in bed"
                    until <= 14 * 60 -> "${Fmt.span(until * 60_000L)} if you sleep now"
                    else -> "Alarm set for tomorrow"
                },
                Type.text(14.sp, Color.White.copy(alpha = 0.82f), FontWeight.Medium).copy(shadow = onFilm),
            )
        }
    }
}

@Composable
internal fun FilmButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) =
    Box(Modifier.press(label, onClick = onClick).size(44.dp).background(Color(0x8C0B0A09), CircleShape), Alignment.Center) { Glyph(icon, 20.dp) }

@Composable
private fun Side(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit, enabled: Boolean = true) {
    val a by animateFloatAsState(if (enabled) 1f else 0.25f)
    Box(Modifier.press(label, enabled, onClick = onClick).size(52.dp), Alignment.Center) { Glyph(icon, 25.dp, Ink.linen.copy(alpha = a)) }
}

@Composable
internal fun Notice(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, line: String, modifier: Modifier = Modifier) =
    Row(
        modifier.background(Color(0x9E0B0A09), RoundedCornerShape(18.dp)).border(1.dp, Color.White.copy(alpha = 0.07f), RoundedCornerShape(18.dp)).padding(start = 14.dp, end = 18.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph(icon, 18.dp, Ink.ember)
        Gap(12.dp)
        Column {
            T(title, Type.text(14.sp, weight = FontWeight.SemiBold), lines = 1)
            T(line, Type.text(12.sp, Ink.dim), lines = 1)
        }
    }

/** The dial and its ember. [recording] folds the disc into a stop square. */
@Composable
fun StartButton(minuteOfDay: Int, sleepMinutes: Int, reveal: Float, recording: Boolean, size: Dp, onClick: () -> Unit) {
    val fold by animateFloatAsState(if (recording) 1f else 0f, spring(0.62f, 300f))
    Box(Modifier.press(if (recording) "End the night" else "Start the night", give = 0.93f, strong = true, onClick = onClick).size(size), Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            dial(minuteOfDay, sleepMinutes, reveal)
            ember(fold)
        }
    }
}

private fun DrawScope.ember(fold: Float) {
    val side = size.minDimension * (0.56f - 0.16f * fold)
    val corner = side * (0.5f - 0.24f * fold)
    val at = Offset((size.width - side) / 2, (size.height - side) / 2)
    drawRoundRect(Ink.ember, at, Size(side, side), CornerRadius(corner))
}
