package app.sleeper.screens

import androidx.compose.ui.graphics.graphicsLayer
import app.sleeper.design.TopFade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sleeper.core.Fmt
import app.sleeper.core.Mode
import app.sleeper.core.Night
import app.sleeper.core.Phase
import app.sleeper.core.Score
import app.sleeper.core.SoundClip
import app.sleeper.core.Stats
import app.sleeper.core.local
import app.sleeper.core.phases
import app.sleeper.core.verdict
import app.sleeper.design.Chip
import app.sleeper.design.Gap
import app.sleeper.design.Glyph
import app.sleeper.design.Icons
import app.sleeper.design.Ink
import app.sleeper.design.MainButton
import app.sleeper.design.Panel
import app.sleeper.design.RoundButton
import app.sleeper.design.T
import app.sleeper.design.Type
import app.sleeper.design.nightLashes
import app.sleeper.design.press

@Composable
fun Detail(
    night: Night, stats: Stats, tags: List<String>, top: Dp, bottom: Dp, playingClip: String?,
    onBack: () -> Unit, onShare: () -> Unit, onDelete: () -> Unit, onTag: (String) -> Unit, onNote: (String) -> Unit, onClip: (SoundClip) -> Unit,
    scrolled: Int = 0,
) {
    var playing by remember { mutableStateOf(true) }
    var speed by remember { mutableStateOf(1f) }
    var head by remember { mutableStateOf(0f) }
    var sure by remember { mutableStateOf(false) }
    val rise = remember { Animatable(0f) }
    LaunchedEffect(Unit) { rise.animateTo(1f, tween(900, 150, FastOutSlowInEasing)) }
    val score = remember(night, stats) { Score.of(night, stats.goal, stats.nights) }
    val film = night.mode == Mode.Film && night.video != null

    val scroll = rememberScrollState(scrolled)
    val far = with(androidx.compose.ui.platform.LocalDensity.current) { 130.dp.toPx() }
    Box(Modifier.fillMaxSize().background(Ink.room)) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            Box(Modifier.fillMaxWidth().aspectRatio(if (film) 0.74f else 0.95f).clip(RoundedCornerShape(bottomStart = 34.dp, bottomEnd = 34.dp))) {
                NightPicture(night, playing, Modifier.fillMaxSize().press(if (playing) "Pause" else "Play", give = 1f) { playing = !playing }, speed) { head = it }
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x73000000), 0.25f to Color.Transparent, 0.55f to Color.Transparent, 1f to Color(0xE0000000))))
                if (!playing && film) Box(Modifier.align(Alignment.Center).size(74.dp).background(Color(0x73000000), CircleShape), Alignment.Center) { Glyph(Icons.Play, 30.dp) }
                Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().graphicsLayer { alpha = 1f - ((scroll.value - far) / far).coerceIn(0f, 1f) }.padding(22.dp), Arrangement.SpaceBetween, Alignment.Bottom) {
                    Column {
                        T(Fmt.span(night.millis), Type.display(76.sp, Ink.light(maxOf(night.hours, 4.6f))), lines = 1)
                        T(Fmt.range(night), Type.stamp(Color.White.copy(alpha = 0.78f), 13.sp))
                    }
                    if (film) Box(Modifier.press("Speed") { speed = when (speed) { 1f -> 2f; 2f -> 4f; 4f -> 0.5f; else -> 1f } }.size(52.dp, 34.dp).background(Color(0x8C000000), CircleShape), Alignment.Center) {
                        T(if (speed == 0.5f) "½×" else "${speed.toInt()}×", Type.text(13.sp, weight = FontWeight.SemiBold))
                    }
                }
            }
            Column(Modifier.padding(horizontal = 16.dp)) {
                Gap(18.dp)
                Row(Modifier.padding(horizontal = 4.dp)) { T(night.note.ifBlank { verdict(night.hours, stats.goal) }, Type.display(30.sp)) }
                if (night.gap.isNotBlank()) T(night.gap, Type.small, Modifier.padding(horizontal = 4.dp))
                Gap(16.dp)
                if (night.movement.isNotEmpty() || night.noise.isNotEmpty()) { Timeline(night, rise.value, if (film) head else -1f); Gap(12.dp) }
                if (!night.test) { ScorePanel(score, rise.value); Gap(12.dp) }
                if (night.clips.isNotEmpty()) { Clips(night.clips, playingClip, onClip); Gap(12.dp) }
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), Arrangement.spacedBy(8.dp)) { tags.forEach { t -> Chip(t, night.tag == t) { onTag(if (night.tag == t) "" else t) } } }
                Gap(8.dp)
                var note by remember(night.id) { mutableStateOf(night.note) }
                NoteField(note, "Add a note") { note = it; onNote(it) }
                Gap(22.dp)
                Box(Modifier.fillMaxWidth().press(onClick = { sure = true }).padding(14.dp), Alignment.Center) { T("Delete this night", Type.text(15.sp, Ink.faint, FontWeight.Medium)) }
                Gap(bottom + 92.dp)
            }
        }
        TopFade(top + 46.dp) { ((scroll.value - far) / far).coerceIn(0f, 1f) }
        Row(Modifier.fillMaxWidth().padding(top = top + 8.dp, start = 16.dp, end = 16.dp), Arrangement.SpaceBetween) { FilmButton(Icons.Back, "Back", onBack) }
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(0f to Color.Transparent, 0.45f to Ink.room)).padding(start = 20.dp, end = 20.dp, top = 30.dp, bottom = bottom + 14.dp)) {
            MainButton("Share this night", Modifier.fillMaxWidth(), Icons.Share, onClick = onShare)
        }
        Ask(sure, "Delete this night?", "The film, the sounds and the hours are deleted for good.", "Delete it", bottom, { sure = false }) { sure = false; onDelete() }
    }
}

@Composable
private fun Timeline(night: Night, reveal: Float, head: Float) = Panel {
    val phases = remember(night.id) { night.phases() }
    val n = phases.size.coerceAtLeast(1)
    fun share(p: Phase) = Fmt.span(phases.count { it == p } * 60_000L)
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        listOf("Still" to share(Phase.Still), "Light" to share(Phase.Light), "Restless" to share(Phase.Restless), "Snoring" to if (night.noise.isEmpty()) "Off" else Fmt.span(night.snoreMinutes * 60_000L)).forEach { (a, b) ->
            Column { T(a, Type.text(12.sp, if (a == "Snoring") Ink.ember else Ink.faint, FontWeight.Medium)); T(b, Type.display(24.sp)) }
        }
    }
    Gap(18.dp)
    Canvas(Modifier.fillMaxWidth().height(86.dp)) { nightLashes(night, 72, reveal, head = head) }
    Gap(8.dp)
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        val step = night.millis / 4
        for (i in 0..4) { val t = (night.start + step * i).local(); T(Fmt.digits(t.hour, t.minute), Type.stamp(Ink.faint, 11.sp)) }
    }
    if (n >= 60) { Gap(12.dp); T("Estimated from movement and sound. Phones can't measure sleep stages.", Type.text(12.sp, Ink.faint)) }
}

@Composable
private fun ScorePanel(score: Score, reveal: Float) = Panel {
    Row(verticalAlignment = Alignment.CenterVertically) {
        T("${(score.total * reveal).toInt()}", Type.display(76.sp), Modifier.width(112.dp))
        Column(Modifier.weight(1f)) {
            listOf(Triple("Length", score.length, Score.LENGTH), Triple("Calm", score.calm, Score.CALM), Triple("Quiet", score.quiet, Score.QUIET), Triple("Routine", score.steady, Score.STEADY)).forEach { (name, v, of) ->
                Row(Modifier.padding(vertical = 3.5.dp), verticalAlignment = Alignment.CenterVertically) {
                    T(name, Type.text(13.sp, Ink.dim), Modifier.width(62.dp))
                    Box(Modifier.weight(1f).height(5.dp).background(Ink.line, CircleShape)) { Box(Modifier.fillMaxWidth((v / of.toFloat() * reveal).coerceIn(0.02f, 1f)).height(5.dp).background(Ink.linen, CircleShape)) }
                    Gap(10.dp); T("$v", Type.stamp(Ink.dim), Modifier.width(18.dp))
                }
            }
        }
    }
}

@Composable
private fun Clips(clips: List<SoundClip>, playing: String?, onClip: (SoundClip) -> Unit) = Panel(pad = 8.dp) {
    T("What the room heard", Type.text(13.sp, Ink.faint, FontWeight.Medium), Modifier.padding(start = 10.dp, top = 10.dp, bottom = 4.dp))
    clips.forEach { c ->
        val on = c.file == playing
        Row(Modifier.fillMaxWidth().press("Play ${c.label}", give = 0.985f) { onClip(c) }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(38.dp).background(if (on) Ink.ember else Ink.raised, CircleShape), Alignment.Center) { Glyph(if (on) Icons.Pause else Icons.Play, 15.dp, if (on) Ink.room else Ink.linen) }
            Gap(13.dp)
            T(c.label, Type.text(15.sp, weight = FontWeight.Medium), Modifier.weight(1f))
            T(Fmt.time(c.at.local()), Type.stamp(Ink.dim))
        }
    }
}
