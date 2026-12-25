package app.sleeper.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sleeper.core.Fmt
import app.sleeper.core.Mode
import app.sleeper.core.Night
import app.sleeper.design.Bar
import app.sleeper.design.Gap
import app.sleeper.design.Glyph
import app.sleeper.design.Icons
import app.sleeper.design.Ink
import app.sleeper.design.LocalPlatform
import app.sleeper.design.Look
import app.sleeper.design.LookPainter
import app.sleeper.design.MainButton
import app.sleeper.design.QuietButton
import app.sleeper.design.RoundButton
import app.sleeper.design.Segments
import app.sleeper.design.Sheet
import app.sleeper.design.Sticker
import app.sleeper.design.T
import app.sleeper.design.Timer
import app.sleeper.design.Type
import app.sleeper.design.press
import kotlin.math.roundToInt

enum class Output { Film, Picture, Gallery }

@OptIn(ExperimentalTextApi::class)
@Composable
fun Editor(night: Night, goal: Float, top: Dp, bottom: Dp, busy: Float?, onBack: () -> Unit, onOut: (Look, Output) -> Unit, startTab: Int = 0, start: Look? = null) {
    val film = night.mode == Mode.Film && night.video != null
    var look by remember { mutableStateOf(start ?: Look(timer = if (film) Timer.Clock else Timer.None)) }
    var tab by remember { mutableStateOf(startTab) }
    var send by remember { mutableStateOf(false) }
    var head by remember { mutableStateOf(0.35f) }
    val measurer = rememberTextMeasurer(64)
    val painter = remember(measurer, goal) { LookPainter(measurer, goal) }
    val feel = LocalPlatform.current.feel
    val seconds = if (night.frames > 0) night.frames / 30f else 0f
    val length = seconds * (look.to - look.from) / look.speed

    Column(Modifier.fillMaxSize().background(Ink.room).padding(top = top)) {
        Bar("Share", left = { RoundButton(Icons.Close, "Close", onClick = onBack) }, right = { RoundButton(Icons.Check, "Done", fill = Ink.linen, tint = Ink.room) { send = true } })
        Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 10.dp), Alignment.Center) {
            Box(Modifier.fillMaxHeight().aspectRatio(9f / 16f, true).clip(RoundedCornerShape(24.dp)).background(Ink.surface)) {
                NightPicture(night, busy == null, Modifier.fillMaxSize(), look.speed, look.sticker != Sticker.Lashes) { head = it }
                val now by rememberUpdatedState(look)
                Canvas(Modifier.fillMaxSize().pointerInput(Unit) {
                    detectDragGestures(onDragEnd = { feel.tick() }) { _, d ->
                        var x = (now.x + d.x / size.width).coerceIn(0.15f, 0.85f)
                        val y = (now.y + d.y / size.height).coerceIn(0.12f, 0.88f)
                        if (kotlin.math.abs(x - 0.5f) < 0.012f && kotlin.math.abs(d.x) < 6) x = 0.5f
                        look = now.copy(x = x, y = y)
                    }
                }) { with(painter) { paint(night, look, if (film) head else 1f) } }
            }
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(Ink.surface).padding(horizontal = 14.dp).padding(top = 14.dp, bottom = bottom + 12.dp)) {
            val tabs = if (film) listOf("Sticker", "Clock", "Speed", "Trim") else listOf("Sticker")
            if (film) { Segments(tabs, tab) { tab = it }; Gap(12.dp) }
            Box(Modifier.fillMaxWidth().height(204.dp)) {
                when (tab) {
                    0 -> Options(Sticker.values().toList(), look.sticker, { it.title }, { look = look.copy(sticker = it) }) { k -> with(painter) { sticker(night, k, Offset(size.width / 2, size.height * if (k == Sticker.Verdict) 0.45f else if (k == Sticker.Lashes) 0.5f else if (k == Sticker.Hours) 0.32f else if (k == Sticker.Small) 0.42f else 0.42f), size.width * when (k) { Sticker.Dial -> 0.98f; Sticker.Lashes -> 0.98f; Sticker.Small -> 1.7f; Sticker.Hours -> 1.15f; else -> 1.02f }) } }
                    1 -> Options(Timer.values().toList(), look.timer, { it.title }, { look = look.copy(timer = it) }) { k -> TimerThumb(painter, night, k) }
                    2 -> SpeedPick(look.speed, length) { look = look.copy(speed = it) }
                    3 -> TrimPick(night, look.from, look.to, length) { a, b -> look = look.copy(from = a, to = b) }
                }
            }
        }
    }
    Sheet(send, bottom, { send = false }) {
        T(if (film) "Send ${Fmt.span(night.millis)} in ${length.roundToInt().coerceAtLeast(1)} seconds" else "Show them your hours", Type.display(30.sp)); Gap(6.dp)
        T(if (film) "Pick an app next. Nothing leaves this phone until you do." else "No film, just the numbers. Pick an app next.", Type.body); Gap(20.dp)
        if (film) { MainButton("Share the film", Modifier.fillMaxWidth(), Icons.Share) { send = false; onOut(look, Output.Film) }; Gap(10.dp) }
        if (film) QuietButton("Share a picture", Modifier.fillMaxWidth(), Icons.Sticker, height = 56.dp) { send = false; onOut(look, Output.Picture) }
        else MainButton("Share the picture", Modifier.fillMaxWidth(), Icons.Share) { send = false; onOut(look, Output.Picture) }
        Gap(10.dp)
        QuietButton("Save to your gallery", Modifier.fillMaxWidth(), Icons.Save, height = 56.dp) { send = false; onOut(look, Output.Gallery) }
    }
    if (busy != null) Rendering(busy)
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.TimerThumb(p: LookPainter, night: Night, k: Timer) {
    // Timers place themselves inside a tall frame, so borrow one and slide it into view.
    val was = drawContext.size
    val w = was.width * if (k == Timer.Dial) 1.7f else if (k == Timer.Lashes) 1f else 1.5f
    val tall = androidx.compose.ui.geometry.Size(w, w * 16 / 9)
    val y = when (k) { Timer.Dial -> 0.19f; Timer.Lashes -> 0.93f - 0.034f; Timer.Elapsed -> 0.19f; else -> 0.17f } * tall.height
    drawContext.canvas.save()
    drawContext.transform.translate((was.width - w) / 2, was.height / 2 - y)
    drawContext.size = tall
    with(p) { timer(night, k, 0.36f) }
    drawContext.size = was
    drawContext.canvas.restore()
}

@Composable
private fun <O> Options(all: List<O>, at: O, title: (O) -> String, onPick: (O) -> Unit, draw: androidx.compose.ui.graphics.drawscope.DrawScope.(O) -> Unit) =
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        all.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { o ->
                    val on = o == at
                    val edge by animateColorAsState(if (on) Ink.ember else Color.Transparent)
                    Column(Modifier.weight(1f).press(title(o), give = 0.95f) { onPick(o) }.semantics { selected = on }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.fillMaxWidth().height(74.dp).clip(RoundedCornerShape(15.dp)).background(Ink.raised).border(2.dp, edge, RoundedCornerShape(15.dp)), Alignment.Center) {
                            if (title(o) == "None") Glyph(Icons.None, 24.dp, Ink.faint) else Canvas(Modifier.fillMaxSize()) { draw(o) }
                        }
                        T(title(o), Type.text(12.sp, if (on) Ink.linen else Ink.faint, FontWeight.Medium), Modifier.padding(top = 4.dp))
                    }
                }
                repeat(3 - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }

@Composable
private fun SpeedPick(speed: Float, seconds: Float, onSpeed: (Float) -> Unit) = Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
    T("%.0f seconds".format(seconds.coerceAtLeast(1f)), Type.display(44.sp))
    T("The whole night, start to finish", Type.small)
    Gap(20.dp)
    val all = listOf(0.5f, 1f, 2f, 3f, 4f)
    Segments(listOf("½×", "1×", "2×", "3×", "4×"), all.indexOf(speed).coerceAtLeast(0), height = 50.dp) { onSpeed(all[it]) }
}

@Composable
private fun TrimPick(night: Night, from: Float, to: Float, seconds: Float, onTrim: (Float, Float) -> Unit) = Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
    val p = LocalPlatform.current
    val a by rememberUpdatedState(from); val b by rememberUpdatedState(to)
    fun at(f: Float) = with(app.sleeper.core.Fmt) { val t = java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(night.start + (night.millis * f).toLong()), java.time.ZoneId.systemDefault()); time(t) }
    T("${at(from)} – ${at(to)}", Type.display(34.sp))
    T("%.0f seconds of film".format(seconds.coerceAtLeast(1f)), Type.small)
    Gap(18.dp)
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(64.dp)) {
        val w = maxWidth
        Row(Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp))) { repeat(6) { p.Cover(night, Modifier.weight(1f).fillMaxHeight()) } }
        Box(Modifier.width(w * from).fillMaxHeight().background(Color(0xCC151311)))
        Box(Modifier.offset(w * to).width(w * (1 - to)).fillMaxHeight().background(Color(0xCC151311)))
        Box(Modifier.offset(w * from).width(w * (to - from)).fillMaxHeight().border(3.dp, Ink.ember, RoundedCornerShape(12.dp)))
        fun Modifier.grip(start: Boolean) = pointerInput(Unit) {
            detectHorizontalDragGestures(onDragEnd = { p.feel.tick() }) { _, d ->
                val f = d / w.toPx()
                if (start) onTrim((a + f).coerceIn(0f, b - 0.08f), b) else onTrim(a, (b + f).coerceIn(a + 0.08f, 1f))
            }
        }
        Box(Modifier.offset(w * from - 14.dp).width(34.dp).fillMaxHeight().grip(true), Alignment.CenterStart) { Box(Modifier.padding(start = 14.dp).size(12.dp, 64.dp).background(Ink.ember, RoundedCornerShape(12.dp, 0.dp, 0.dp, 12.dp)), Alignment.Center) { Box(Modifier.size(2.dp, 18.dp).background(Ink.room)) } }
        Box(Modifier.offset(w * to - 20.dp).width(34.dp).fillMaxHeight().grip(false), Alignment.CenterStart) { Box(Modifier.padding(start = 8.dp).size(12.dp, 64.dp).background(Ink.ember, RoundedCornerShape(0.dp, 12.dp, 12.dp, 0.dp)), Alignment.Center) { Box(Modifier.size(2.dp, 18.dp).background(Ink.room)) } }
    }
}

@Composable
private fun Rendering(done: Float) = Box(Modifier.fillMaxSize().background(Color(0xE60B0A09)).pointerInput(Unit) { detectDragGestures { _, _ -> } }, Alignment.Center) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.size(120.dp)) {
            for (i in 0 until 60) {
                val r = size.minDimension / 2; val a = Math.toRadians(i * 6.0 - 90)
                val dir = Offset(kotlin.math.cos(a).toFloat(), kotlin.math.sin(a).toFloat())
                drawLine(if (i / 60f < done) Ink.light(3.6f + i / 60f * 6f) else Ink.line, center + dir * (r * 0.84f), center + dir * r, r * 0.032f, androidx.compose.ui.graphics.StrokeCap.Round)
            }
        }
        Gap(20.dp)
        T("Making your film", Type.text(16.sp, Ink.dim, FontWeight.Medium))
    }
}
