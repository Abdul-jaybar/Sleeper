package app.sleeper.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sleeper.core.Fmt
import app.sleeper.core.Mode
import app.sleeper.core.Night
import app.sleeper.core.verdict
import app.sleeper.design.Chip
import app.sleeper.design.Gap
import app.sleeper.design.Icons
import app.sleeper.design.Ink
import app.sleeper.design.LocalPlatform
import app.sleeper.design.MainButton
import app.sleeper.design.Mark
import app.sleeper.design.QuietButton
import app.sleeper.design.T
import app.sleeper.design.Type
import app.sleeper.design.dawn
import app.sleeper.design.nightLashes
import app.sleeper.design.press

/** The film (or, without a camera, the night's own light), wherever a night is shown large. */
@Composable
fun NightPicture(night: Night, playing: Boolean, modifier: Modifier = Modifier, speed: Float = 1f, lashes: Boolean = true, onProgress: (Float) -> Unit = {}) {
    val p = LocalPlatform.current
    Box(modifier) {
        if (night.mode == Mode.Film && night.video != null) p.Video(night, playing, speed, Modifier.fillMaxSize(), onProgress)
        else HoursPicture(night, Modifier.fillMaxSize(), lashes)
    }
}

/** A night with no film: as much daylight as it earned, over its own lashes. */
@Composable
fun HoursPicture(night: Night, modifier: Modifier = Modifier, lashes: Boolean = true) = Canvas(modifier) {
    dawn((0.18f + night.hours.coerceIn(0f, 9f) / 9f * 0.42f))
    if (lashes) {
        val h = size.height * 0.3f
        drawContext.canvas.save()
        drawContext.transform.translate(size.width * 0.07f, size.height * 0.33f)
        val keep = drawContext.size
        drawContext.size = androidx.compose.ui.geometry.Size(size.width * 0.86f, h)
        nightLashes(night, 54, still = Color.White.copy(alpha = 0.7f), snore = Color(0xFF2A0A05))
        drawContext.size = keep
        drawContext.canvas.restore()
    }
}

@Composable
fun Morning(
    night: Night, goal: Float, tags: List<String>, top: Dp, bottom: Dp,
    onSave: (tag: String, note: String) -> Unit, onShare: (tag: String, note: String) -> Unit, onDiscard: () -> Unit,
    settled: Boolean = false,
) {
    val p = LocalPlatform.current
    val count = remember { Animatable(if (settled) 1f else 0f) }
    val rest = remember { Animatable(if (settled) 1f else 0f) }
    var tag by remember { mutableStateOf(night.tag) }
    var note by remember { mutableStateOf(night.note) }
    var sure by remember { mutableStateOf(false) }

    LaunchedEffect(night.id) {
        if (settled) return@LaunchedEffect
        count.animateTo(1f, tween(1500, 350, FastOutSlowInEasing))
        p.feel.success()
        rest.animateTo(1f, tween(700))
    }
    LaunchedEffect((count.value * 16).toInt()) { if (count.value in 0.02f..0.98f) p.feel.tick() }

    val shown = night.hours * count.value
    Column(Modifier.fillMaxSize().background(Ink.room)) {
        Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(bottomStart = 34.dp, bottomEnd = 34.dp))) {
            NightPicture(night, true, Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x73000000), 0.25f to Color.Transparent, 0.5f to Color(0x1A000000), 1f to Color(0xE6000000))))
            Row(Modifier.fillMaxWidth().padding(top = top + 8.dp, start = 16.dp, end = 16.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                FilmButton(Icons.Close, "Throw this night away") { sure = true }
                Mark(34.dp, open = count.value, color = Ink.linen)
            }
            Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 22.dp, vertical = 20.dp)) {
                T(Fmt.hours(shown), Type.display(96.sp, Ink.light(maxOf(shown, 4.6f))), lines = 1)
                T(Fmt.range(night), Type.stamp(Color.White.copy(alpha = 0.78f), 14.sp))
                Gap(14.dp)
                Canvas(Modifier.fillMaxWidth().height(44.dp)) { nightLashes(night, 72, rest.value) }
            }
        }
        Column(Modifier.padding(horizontal = 20.dp)) {
            Gap(20.dp)
            T(if (night.test) "Your test night worked." else verdict(night.hours, goal), Type.display(30.sp))
            if (night.gap.isNotBlank()) { Gap(4.dp); T(night.gap, Type.small) }
            Gap(14.dp)
            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                tags.forEach { t -> Chip(t, tag == t) { tag = if (tag == t) "" else t } }
            }
            Gap(12.dp)
            NoteField(note, "Dreams, excuses, who stole the blanket") { note = it }
            Gap(18.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuietButton("Share", Modifier.weight(1f), Icons.Share, height = 56.dp) { onShare(tag, note) }
                MainButton("Keep it", Modifier.weight(1.5f)) { onSave(tag, note) }
            }
            Gap(bottom + 14.dp)
        }
    }
    Ask(sure, "Throw this night away?", "The film, the sounds and the hours are deleted for good.", "Throw it away", bottom, { sure = false }) { sure = false; onDiscard() }
}

@Composable
fun NoteField(value: String, hint: String, modifier: Modifier = Modifier, single: Boolean = false, onChange: (String) -> Unit) =
    BasicTextField(
        value, { onChange(it.take(140)) }, modifier.fillMaxWidth(), textStyle = Type.text(16.sp), singleLine = single, maxLines = 3, cursorBrush = SolidColor(Ink.ember),
        decorationBox = { inner ->
            Box(Modifier.fillMaxWidth().background(Ink.surface, RoundedCornerShape(16.dp)).border(1.dp, Ink.line, RoundedCornerShape(16.dp)).padding(horizontal = 16.dp, vertical = 14.dp)) {
                if (value.isEmpty()) T(hint, Type.text(16.sp, Ink.faint), lines = 1)
                inner()
            }
        },
    )

/** A question before something that can't be undone. */
@Composable
fun Ask(open: Boolean, title: String, line: String, yes: String, bottom: Dp, onNo: () -> Unit, onYes: () -> Unit) =
    app.sleeper.design.Sheet(open, bottom, onNo) {
        T(title, Type.display(30.sp)); Gap(8.dp)
        T(line, Type.body); Gap(22.dp)
        QuietButton(yes, Modifier.fillMaxWidth(), Icons.Trash, Ink.ember, 56.dp, onYes); Gap(10.dp)
        MainButton("Keep it", Modifier.fillMaxWidth(), onClick = onNo)
    }
