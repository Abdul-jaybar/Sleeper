package app.sleeper.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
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
import app.sleeper.design.Lids
import app.sleeper.design.LocalPlatform
import app.sleeper.design.T
import app.sleeper.design.Ticking
import app.sleeper.design.Type
import app.sleeper.design.dawn
import app.sleeper.design.dial
import app.sleeper.design.press
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDateTime

data class NightUi(
    val now: LocalDateTime,
    val elapsed: Long,
    val settings: Settings,
    /** 0 at the start of the night, 1 at the alarm. */
    val progress: Float,
    val charging: Boolean,
    val battery: Int,
    val frames: Int = 0,
    /** Shown once, quietly, when filming had to stop. */
    val trouble: String? = null,
    val test: Boolean = false,
)

/** From "you're recording" to a screen with its eyes shut, and back when touched. */
@Composable
fun NightView(ui: NightUi, startDark: Boolean = false, onEnd: () -> Unit, onDim: (Float) -> Unit, onDark: (Boolean) -> Unit) {
    val p = LocalPlatform.current
    var dark by remember { mutableStateOf(startDark) }
    var left by remember { mutableStateOf(if (startDark) 0 else 8) }
    val lids = remember { Animatable(if (startDark) 1f else 0f) }

    LaunchedEffect(dark) {
        onDark(dark)
        if (dark) {
            p.feel.exhale()
            lids.animateTo(1f, tween(if (lids.value == 1f) 0 else 1500, easing = FastOutSlowInEasing))
        } else {
            lids.animateTo(0f, tween(700, easing = FastOutSlowInEasing))
            left = 8
            while (left > 0) { delay(1000); left-- }
            dark = true
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (lids.value < 1f) Live(ui, left, { dark = true }, onEnd)
        Lids(lids.value)
        if (lids.value > 0.98f) BedsideClock(ui, onEnd, onDim) { dark = false }
        PlugMoment(ui.charging, ui.battery)
    }
}

@Composable
private fun Live(ui: NightUi, left: Int, onClose: () -> Unit, onEnd: () -> Unit) {
    val p = LocalPlatform.current
    val film = ui.settings.mode == Mode.Film
    Box(Modifier.fillMaxSize()) {
        if (film) p.Viewfinder(Modifier.fillMaxSize()) else Canvas(Modifier.fillMaxSize()) { dawn(0.24f) }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x8C000000), 0.35f to Color(0x14000000), 0.55f to Color.Transparent, 1f to Color(0xB3000000))))
        Column(Modifier.align(Alignment.TopCenter).padding(top = 64.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).background(Ink.ember, CircleShape)); Gap(8.dp)
                T(if (film) "Filming your night" else "Counting your night", Type.text(14.sp, Color.White.copy(alpha = 0.85f), FontWeight.Medium).copy(shadow = onFilm))
            }
            Ticking(Fmt.stopwatch(ui.elapsed), 72.sp, shadow = onFilm)
        }
        Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 54.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Notice(Icons.Moon, "Eyes closing in $left", "Tap here to close them now", Modifier.press(onClick = onClose))
            Gap(26.dp)
            StartButton(ui.now.hour * 60 + ui.now.minute, untilWake(ui.now, ui.settings).takeIf { ui.settings.alarmOn } ?: 0, 1f, true, 138.dp, onEnd)
        }
    }
}

/** What sits by the bed all night. Mostly black, on purpose. */
@Composable
fun BedsideClock(ui: NightUi, onEnd: () -> Unit, onDim: (Float) -> Unit, controls: Boolean = false, onPeek: () -> Unit) {
    val s = ui.settings
    var awake by remember { mutableStateOf(controls) }
    var touched by remember { mutableStateOf(0) }
    var dim by remember { mutableStateOf(s.dim) }
    val setDim by rememberUpdatedState(onDim)
    LaunchedEffect(touched) { if (touched > 0) { awake = true; delay(7000); awake = false } }

    // OLED care: everything drifts a few pixels a minute.
    val drift = ui.now.minute
    val dx = ((drift % 7) - 3) * 4; val dy = ((drift % 11) - 5) * 4

    val base = if (s.red) Ink.nightRed else Color(0xFFFFE2BD)
    val glow by animateFloatAsState(if (awake) 0.95f else 0.42f + 0.5f * dim, tween(600))
    val ink = lerp(Color.Black, base, glow)

    BoxWithConstraints(
        Modifier.fillMaxSize().background(Color.Black)
            .pointerInput(Unit) { detectTapGestures { touched++ } }
            .pointerInput(Unit) { detectVerticalDragGestures(onDragEnd = { setDim(dim) }) { _, d -> dim = (dim - d / size.height * 1.3f).coerceIn(0f, 1f); touched++ } },
    ) {
        val wide = maxWidth > maxHeight
        // Sized to the screen, not to the phone's text setting, so four digits always fit.
        val digits = ((if (wide) maxHeight.value * 0.53f else maxWidth.value * 0.4f) / LocalDensity.current.fontScale).sp
        Column(
            Modifier.align(Alignment.Center).offset(dx.dp / 3, dy.dp / 3 - if (wide) 0.dp else 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            T(Fmt.digits(ui.now.hour, ui.now.minute), Type.display(digits, ink))
            Gap(if (wide) 4.dp else 10.dp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (s.alarmOn) {
                    Glyph(Icons.Alarm, 17.dp, ink.copy(alpha = 0.8f)); Gap(8.dp)
                    T(Fmt.time(s.alarmHour, s.alarmMinute), Type.text(17.sp, ink.copy(alpha = 0.8f), FontWeight.Medium))
                }
                if (ui.charging) { Gap(14.dp); Glyph(Icons.Bolt, 15.dp, ink.copy(alpha = 0.55f)); Gap(3.dp); T("${ui.battery}%", Type.text(15.sp, ink.copy(alpha = 0.55f))) }
            }
        }

        NightRuler(ui.progress, ink, Modifier.align(Alignment.BottomCenter).padding(bottom = if (wide) 22.dp else 34.dp).offset(dx.dp / 3).width(if (wide) 420.dp else 300.dp).height(16.dp))

        AnimatedVisibility(awake, Modifier.align(if (wide) Alignment.CenterEnd else Alignment.BottomCenter), enter = fadeIn(tween(250)) + slideInVertically { it / 8 }, exit = fadeOut(tween(700)) + slideOutVertically { it / 10 }) {
            Column(
                if (wide) Modifier.padding(end = 34.dp) else Modifier.fillMaxWidth().padding(bottom = 84.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                T(ui.trouble ?: ("${Fmt.span(ui.elapsed)} so far" + if (ui.frames > 0) ", ${ui.frames} frames" else ""), Type.text(14.sp, base.copy(alpha = 0.75f)))
                Gap(16.dp)
                HoldRing("Hold to end the night", base, 92.dp, 1100, onEnd) { Glyph(Icons.Sun, 30.dp, base) }
                Gap(12.dp)
                T("Hold to end", Type.text(14.sp, base.copy(alpha = 0.75f), FontWeight.Medium))
                if (s.mode == Mode.Film) { Gap(6.dp); T("Look at the camera", Type.text(14.sp, base.copy(alpha = 0.55f)), Modifier.press(onClick = onPeek).padding(10.dp)) }
            }
        }
    }
}

/** The night as a ruler: a tick for each slice, lit once it has passed. */
@Composable
private fun NightRuler(progress: Float, ink: Color, modifier: Modifier) = Canvas(modifier) {
    val n = 48
    for (i in 0 until n) {
        val x = size.width * (i + 0.5f) / n
        val on = i / n.toFloat() < progress
        val h = size.height * (if (i % 6 == 0) 1f else 0.55f)
        drawLine(ink.copy(alpha = if (on) 0.75f else 0.2f), Offset(x, size.height), Offset(x, size.height - h), 1.6.dp.toPx(), StrokeCap.Round)
    }
}

/** A deliberate action: ticks fill while you hold, and it lets go if you do. */
@Composable
fun HoldRing(label: String, color: Color, size: Dp, millis: Int, onDone: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val feel = LocalPlatform.current.feel
    val fill = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val done by rememberUpdatedState(onDone)
    LaunchedEffect((fill.value * 24).toInt()) { if (fill.value > 0f && fill.targetValue == 1f) feel.build(fill.value) }
    Box(
        modifier.size(size).semantics { contentDescription = label; onClick { done(); true } }
            .graphicsLayer { val s = 1f + fill.value * 0.12f; scaleX = s; scaleY = s }
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    val job = scope.launch {
                        fill.animateTo(1f, tween((millis * (1 - fill.value)).toInt(), easing = LinearEasing))
                        feel.success(); done()
                    }
                    tryAwaitRelease()
                    if (fill.value < 1f) { job.cancel(); scope.launch { fill.animateTo(0f, spring(1f, 300f)) } }
                })
            },
        Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val r = this.size.minDimension / 2
            for (i in 0 until 60) {
                val a = Math.toRadians(i * 6.0 - 90)
                val dir = Offset(kotlin.math.cos(a).toFloat(), kotlin.math.sin(a).toFloat())
                val on = i / 60f < fill.value
                drawLine(color.copy(alpha = if (on) 1f else 0.28f), center + dir * (r * (if (on) 0.8f else 0.87f)), center + dir * (r * 0.98f), r * 0.032f, StrokeCap.Round)
            }
        }
        content()
    }
}

/** The moment the charger goes in. */
@Composable
private fun PlugMoment(charging: Boolean, battery: Int) {
    val feel = LocalPlatform.current.feel
    var was by remember { mutableStateOf(charging) }
    val t = remember { Animatable(0f) }
    LaunchedEffect(charging) {
        if (charging && !was) {
            feel.plug()
            t.snapTo(0f); t.animateTo(1f, spring(0.7f, 120f)); delay(1500); t.animateTo(0f, tween(600))
        }
        was = charging
    }
    if (t.value > 0.001f) PlugRing(t.value.coerceIn(0f, 1.1f), battery)
}

@Composable
fun PlugRing(t: Float, battery: Int) = Box(Modifier.fillMaxSize().graphicsLayer { alpha = t.coerceIn(0f, 1f) }.background(Color(0xE6000000)), Alignment.Center) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(210.dp), Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val w = 5.dp.toPx()
                drawArc(Ink.line, 0f, 360f, false, Offset(w, w), Size(size.width - 2 * w, size.height - 2 * w), style = Stroke(w))
                drawArc(Ink.ember, -90f, 360f * battery / 100 * t, false, Offset(w, w), Size(size.width - 2 * w, size.height - 2 * w), style = Stroke(w, cap = StrokeCap.Round))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Glyph(Icons.Bolt, 26.dp, Ink.ember)
                T("$battery%", Type.display(58.sp))
            }
        }
        Gap(22.dp)
        T("Charging. You're good till morning.", Type.text(16.sp, Ink.dim, FontWeight.Medium))
    }
}
