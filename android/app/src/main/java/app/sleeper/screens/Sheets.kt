package app.sleeper.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sleeper.core.Fmt
import app.sleeper.core.NightSound
import app.sleeper.core.Screen
import app.sleeper.core.Settings
import app.sleeper.core.WakeSound
import app.sleeper.design.Bar
import app.sleeper.design.Chip
import app.sleeper.design.Gap
import app.sleeper.design.Glyph
import app.sleeper.design.Icons
import app.sleeper.design.Ink
import app.sleeper.design.LocalPlatform
import app.sleeper.design.MainButton
import app.sleeper.design.Panel
import app.sleeper.design.QuietButton
import app.sleeper.design.RoundButton
import app.sleeper.design.Rule
import app.sleeper.design.Segments
import app.sleeper.design.Setting
import app.sleeper.design.T
import app.sleeper.design.Ticking
import app.sleeper.design.Toggle
import app.sleeper.design.Type
import app.sleeper.design.dial
import app.sleeper.design.press
import java.time.LocalDateTime
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Turn the ring to set the time. Five minutes a click; crossing twelve flips morning and evening. */
@Composable
fun WakeDial(minute: Int, now: LocalDateTime, size: Dp, on: Boolean = true, goal: Float = 8f, onMinute: (Int) -> Unit) {
    val feel = LocalPlatform.current.feel
    val current by rememberUpdatedState(minute)
    val push by rememberUpdatedState(onMinute)
    val rest = Fmt.rest(now.hour * 60 + now.minute, minute, goal)
    Box(Modifier.size(size), Alignment.Center) {
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = "Wake time ${Fmt.time(minute / 60, minute % 60)}" }.pointerInput(Unit) {
            var angle = 0f; var exact = 0f
            fun of(p: Offset) = atan2(p.y - this.size.height / 2f, p.x - this.size.width / 2f)
            detectDragGestures(onDragStart = { angle = of(it); exact = current.toFloat() }) { c, _ ->
                c.consume()
                var d = of(c.position) - angle
                if (d > PI) d -= (2 * PI).toFloat(); if (d < -PI) d += (2 * PI).toFloat()
                angle = of(c.position)
                exact = (exact + d / (2 * PI).toFloat() * 720f + 1440f) % 1440f
                val snapped = ((exact / 5).roundToInt() * 5) % 1440
                if (snapped != current) { feel.tick(); push(snapped) }
            }
        }) {
            dial(rest.from, if (on) rest.minutes else 0, length = 0.12f, stroke = 0.0095f)
            val a = (minute % 720) / 720f * 2 * PI.toFloat() - PI.toFloat() / 2
            val r = this.size.minDimension / 2
            val at = center + Offset(cos(a), sin(a)) * (r * 0.74f)
            drawCircle(if (on) Ink.ember else Ink.faint, r * 0.062f, at)
            drawLine(if (on) Ink.ember else Ink.faint, center + Offset(cos(a), sin(a)) * (r * 0.8f), center + Offset(cos(a), sin(a)) * (r * 0.985f), r * 0.024f, StrokeCap.Round)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.Bottom) {
                Ticking(Fmt.digits(minute / 60, minute % 60), (size.value * 0.235f).sp, if (on) Ink.linen else Ink.faint)
                if (!Fmt.twentyFour) T(Fmt.half(minute / 60).lowercase(), Type.display((size.value * 0.075f).sp, Ink.dim), Modifier.press("Morning or evening") { onMinute((minute + 720) % 1440) }.padding(start = 5.dp, bottom = (size.value * 0.032f).dp))
            }
            T(if (on) rest.line else "No alarm", Type.text(13.sp, Ink.dim))
        }
    }
}

/** Dragged left and right, with the fill as its own label. */
@Composable
fun Level(value: Float, label: String, modifier: Modifier = Modifier, onChange: (Float) -> Unit) {
    val feel = LocalPlatform.current.feel
    val set by rememberUpdatedState(onChange)
    val now by rememberUpdatedState(value)
    Canvas(modifier.fillMaxWidth().height(34.dp).semantics { contentDescription = label }
        .pointerInput(Unit) { detectTapGestures { set((it.x / size.width).coerceIn(0f, 1f)); feel.tick() } }
        .pointerInput(Unit) { detectHorizontalDragGestures { c, _ -> val v = (c.position.x / size.width).coerceIn(0f, 1f); if ((v * 20).toInt() != (now * 20).toInt()) feel.tick(); set(v) } }) {
        val n = 41
        for (i in 0 until n) {
            val x = size.width * (i + 0.5f) / n; val on = i / (n - 1f) <= value
            val h = size.height * if (on) 0.72f else 0.4f
            drawLine(if (on) Ink.linen else Ink.line, Offset(x, (size.height - h) / 2), Offset(x, (size.height + h) / 2), 2.4.dp.toPx(), StrokeCap.Round)
        }
        val x = size.width * (0.5f / n + value * (n - 1f) / n)
        drawLine(Ink.ember, Offset(x, 0f), Offset(x, size.height), 4.dp.toPx(), StrokeCap.Round)
    }
}

@Composable
private fun Picks(options: List<Pair<String, Boolean>>, onPick: (Int) -> Unit) =
    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { options.forEachIndexed { i, (t, on) -> Chip(t, on) { onPick(i) } } }

@Composable
fun androidx.compose.foundation.layout.ColumnScope.WakeSheet(s: Settings, now: LocalDateTime, onChange: (Settings) -> Unit, onHear: (WakeSound) -> Unit, onDone: () -> Unit) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        T("Wake up", Type.display(32.sp)); Toggle(s.alarmOn, "Alarm") { onChange(s.copy(alarmOn = it)) }
    }
    T(if (s.alarmOn) "Rings on nights you start in Sleeper." else "Sleep until you're done.", Type.small)
    Gap(12.dp)
    Column(Modifier.weight(1f, false).fillMaxWidth().heightIn(max = 470.dp).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        WakeDial(s.alarmHour * 60 + s.alarmMinute, now, 278.dp, s.alarmOn, s.goal) { onChange(s.copy(alarmHour = it / 60, alarmMinute = it % 60, alarmOn = true)) }
        Gap(8.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(-1, 1).forEach { d ->
                QuietButton(if (d < 0) "1 minute earlier" else "1 minute later", height = 40.dp) { val m = (s.alarmHour * 60 + s.alarmMinute + d + 1440) % 1440; onChange(s.copy(alarmHour = m / 60, alarmMinute = m % 60)) }
            }
        }
        Gap(24.dp)
        Column(Modifier.fillMaxWidth()) {
            Heading("Sunrise", if (s.sunrise == 0) "The screen stays dark until the alarm." else "Your screen brightens for ${s.sunrise} minutes before the alarm.")
            val sun = listOf(0, 10, 20, 30, 45)
            Picks(sun.map { (if (it == 0) "Off" else "$it min") to (s.sunrise == it) }) { onChange(s.copy(sunrise = sun[it])) }
            Gap(22.dp)
            Heading("Sound", s.sound.line)
            Picks(WakeSound.values().map { it.title to (it == s.sound) }) { val w = WakeSound.values()[it]; onChange(s.copy(sound = w)); onHear(w) }
            Gap(14.dp)
            Level(s.volume, "Alarm volume") { onChange(s.copy(volume = it.coerceAtLeast(0.2f))) }
            Gap(22.dp)
            Heading("Wake me early", if (s.early == 0) "Rings at the time you set, always." else "Rings up to ${s.early} minutes sooner if you're already stirring.")
            val early = listOf(0, 10, 20, 30)
            Picks(early.map { (if (it == 0) "Never" else "$it min") to (s.early == it) }) { onChange(s.copy(early = early[it])) }
            Gap(22.dp)
            Heading("Snooze")
            val sn = listOf(5, 9, 15)
            Picks(sn.map { "$it min" to (s.snooze == it) }) { onChange(s.copy(snooze = sn[it])) }
            Gap(12.dp)
            Setting("Vibrate too", trailing = { Toggle(s.vibrate, "Vibrate") { onChange(s.copy(vibrate = it)) } })
        }
    }
    Gap(12.dp)
    MainButton("Done", Modifier.fillMaxWidth(), onClick = onDone)
}

@Composable
private fun Heading(title: String, line: String? = null) = Column(Modifier.padding(bottom = 11.dp)) {
    T(title, Type.text(16.sp, weight = FontWeight.SemiBold)); if (line != null) T(line, Type.small)
}

@Composable
fun androidx.compose.foundation.layout.ColumnScope.NightSheet(s: Settings, silenceAllowed: Boolean, onChange: (Settings) -> Unit, onSilence: (Boolean) -> Unit, onDone: () -> Unit) {
    T("While you sleep", Type.display(32.sp)); Gap(18.dp)
    Column(Modifier.weight(1f, false).fillMaxWidth().heightIn(max = 470.dp).verticalScroll(rememberScrollState())) {
        Heading("The screen", s.screen.line)
        Segments(Screen.values().map { it.title }, s.screen.ordinal) { onChange(s.copy(screen = Screen.values()[it])) }
        Gap(16.dp)
        if (s.screen == Screen.Clock) {
            ClockPreview(s); Gap(14.dp)
            Level(s.dim, "Clock brightness") { onChange(s.copy(dim = it)) }
            Setting("Red digits", "Keeps your eyes used to the dark", trailing = { Toggle(s.red, "Red digits") { onChange(s.copy(red = it)) } })
        }
        Rule()
        Setting("Silence notifications", "Calls and pings wait until morning. Your alarm doesn't.", trailing = { Toggle(s.silence && silenceAllowed, "Silence notifications", onSilence) })
        Rule()
        Setting("Listen for snoring", "Worked out on this phone. Nothing is uploaded.", trailing = { Toggle(s.listen, "Listen for snoring") { onChange(s.copy(listen = it)) } })
        if (s.listen) Setting("Keep the loud bits", "Up to 12 short clips a night, to hear for yourself", trailing = { Toggle(s.keepClips, "Keep sound clips") { onChange(s.copy(keepClips = it)) } })
        Rule(); Gap(16.dp)
        Heading("Fall asleep to", if (s.nightSound == NightSound.Off) null else "Fades out after ${s.nightSoundMinutes} minutes.")
        Picks(NightSound.values().map { it.title to (it == s.nightSound) }) { onChange(s.copy(nightSound = NightSound.values()[it])) }
        if (s.nightSound != NightSound.Off) { Gap(10.dp); val m = listOf(15, 30, 60); Picks(m.map { "$it min" to (it == s.nightSoundMinutes) }) { onChange(s.copy(nightSoundMinutes = m[it])) } }
        Gap(8.dp)
    }
    Gap(12.dp)
    MainButton("Done", Modifier.fillMaxWidth(), onClick = onDone)
}

@Composable
private fun ClockPreview(s: Settings) = Box(Modifier.fillMaxWidth().height(118.dp).background(Color.Black, androidx.compose.foundation.shape.RoundedCornerShape(20.dp)), Alignment.Center) {
    T(Fmt.digits(3, 24), Type.display(78.sp, androidx.compose.ui.graphics.lerp(Color.Black, if (s.red) Ink.nightRed else Color(0xFFFFE2BD), 0.42f + 0.5f * s.dim)))
}

/** One thing this phone needs to get right for the night to work. */
data class Check(val title: String, val line: String, val ok: Boolean, val fix: String = "Fix", val id: String)

@Composable
fun SettingsPage(
    s: Settings, checks: List<Check>, storage: String, version: String, top: Dp, bottom: Dp,
    onBack: () -> Unit, onChange: (Settings) -> Unit, onFix: (Check) -> Unit, onTest: () -> Unit, onDeleteAll: () -> Unit, onLicences: () -> Unit,
) {
    var sure by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(Ink.room).padding(top = top)) {
        Bar("Settings", left = { RoundButton(Icons.Back, "Back", onClick = onBack) })
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Gap(10.dp)
            val bad = checks.filter { !it.ok }
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Glyph(if (bad.isEmpty()) Icons.Shield else Icons.Warning, 22.dp, if (bad.isEmpty()) Ink.linen else Ink.ember); Gap(12.dp)
                    Column {
                        T(if (bad.isEmpty()) "This phone is ready" else if (bad.size == 1) "One thing to fix" else "${bad.size} things to fix", Type.display(26.sp))
                        T(if (bad.isEmpty()) "Your alarm can ring through a locked, sleeping phone." else "So the alarm rings and the film runs all night.", Type.small)
                    }
                }
                Gap(8.dp)
                checks.forEach { c ->
                    Rule()
                    Setting(c.title, c.line, onClick = if (c.ok) null else ({ onFix(c) }), trailing = {
                        if (c.ok) Glyph(Icons.Check, 18.dp, Ink.faint) else Box(Modifier.height(32.dp).background(Ink.ember, CircleShape).padding(horizontal = 14.dp), Alignment.Center) { T(c.fix, Type.text(13.sp, Ink.room, FontWeight.SemiBold)) }
                    })
                }
            }
            Gap(12.dp)
            Panel {
                T("Your name", Type.text(13.sp, Ink.faint, FontWeight.Medium)); Gap(8.dp)
                NoteField(s.name, "First name", single = true) { onChange(s.copy(name = it.take(24))) }
                Gap(18.dp)
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Column { T("A good night", Type.text(13.sp, Ink.faint, FontWeight.Medium)); T(Fmt.hours(s.goal), Type.display(32.sp)) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        QuietButton("Less", height = 42.dp) { onChange(s.copy(goal = (s.goal - 0.25f).coerceAtLeast(5f))) }
                        QuietButton("More", height = 42.dp) { onChange(s.copy(goal = (s.goal + 0.25f).coerceAtMost(11f))) }
                    }
                }
            }
            Gap(12.dp)
            Panel {
                Setting("Haptics", "Small taps you feel as you touch things", trailing = { Toggle(s.haptics, "Haptics") { onChange(s.copy(haptics = it)) } })
                Rule()
                Setting("Try a one-minute night", "Films, dims, wakes you and saves, in about a minute", onClick = onTest, trailing = { Glyph(Icons.Forward, 15.dp, Ink.faint) })
            }
            Gap(12.dp)
            Panel {
                Setting("On this phone", storage)
                Rule()
                Setting("Delete everything", "Every night, film and sound", onClick = { sure = true }, tint = Ink.ember)
            }
            Gap(12.dp)
            Panel { Setting("Fonts and icons", "Open source licences", onClick = onLicences, trailing = { Glyph(Icons.Forward, 15.dp, Ink.faint) }) }
            Gap(18.dp)
            T("Sleeper $version. No account, no ads, no uploads. Hours and scores are estimates, not medical advice.", Type.text(12.sp, Ink.faint), Modifier.padding(horizontal = 14.dp).fillMaxWidth(), TextAlign.Center)
            Gap(bottom + 24.dp)
        }
    }
    Ask(sure, "Delete everything?", "Every night, film and sound on this phone, for good.", "Delete everything", bottom, { sure = false }) { sure = false; onDeleteAll() }
}

@Composable
fun Licences(text: String, top: Dp, bottom: Dp, onBack: () -> Unit) = Column(Modifier.fillMaxSize().background(Ink.room).padding(top = top)) {
    Bar("Fonts and icons", left = { RoundButton(Icons.Back, "Back", onClick = onBack) })
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp)) { Gap(12.dp); T(text, Type.text(13.sp, Ink.dim)); Gap(bottom + 24.dp) }
}
