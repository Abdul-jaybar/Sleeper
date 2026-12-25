package app.sleeper.screens

import app.sleeper.design.TopFade
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sleeper.core.Fmt
import app.sleeper.core.Mode
import app.sleeper.core.Night
import app.sleeper.core.Score
import app.sleeper.core.Stats
import app.sleeper.core.verdict
import app.sleeper.design.Gap
import app.sleeper.design.Glyph
import app.sleeper.design.Icons
import app.sleeper.design.Ink
import app.sleeper.design.MainButton
import app.sleeper.design.Mark
import app.sleeper.design.RoundButton
import app.sleeper.design.T
import app.sleeper.design.Type
import app.sleeper.design.dawn
import app.sleeper.design.press
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun Journal(nights: List<Night>, stats: Stats, top: Dp, bottom: Dp, onOpen: (Night) -> Unit, onShare: (Night) -> Unit, onSettings: () -> Unit, onTest: () -> Unit, onTonight: () -> Unit) {
    val list = rememberLazyListState()
    // Only the night in view plays; the rest hold still.
    val playing by remember { derivedStateOf {
        val info = list.layoutInfo
        val mid = (info.viewportStartOffset + info.viewportEndOffset) / 2
        info.visibleItemsInfo.filter { it.key is String && (it.key as String).startsWith("n") }.minByOrNull { kotlin.math.abs(it.offset + it.size / 2 - mid) }?.key
    } }
    Box(Modifier.fillMaxSize().background(Ink.room)) {
    LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(top = top, bottom = bottom)) {
        item("head") {
            Row(Modifier.fillMaxWidth().height(60.dp).padding(start = 20.dp, end = 16.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) { Mark(34.dp); Gap(8.dp); T("Sleeper", Type.display(31.sp)) }
                RoundButton(Icons.Gear, "Settings", onClick = onSettings)
            }
        }
        if (nights.isEmpty()) item("empty") { Empty(onTonight, onTest) }
        else {
            item("week") { WeekStrip(stats, Modifier.padding(horizontal = 20.dp).padding(top = 6.dp, bottom = 26.dp)) }
            items(nights, key = { "n" + it.id }) { n -> NightCard(n, stats, playing == "n" + n.id, { onShare(n) }) { onOpen(n) } }
        }
    }
    TopFade(top)
    }
}

/** Seven mornings, each as tall and as bright as the night before it. */
@Composable
fun WeekStrip(stats: Stats, modifier: Modifier = Modifier) {
    val week = stats.week()
    val slept = week.filter { it.second > 0 }
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Bottom) {
            Column {
                T("This week", Type.text(13.sp, Ink.faint, FontWeight.Medium))
                T(if (slept.isEmpty()) "0h" else Fmt.hours(slept.sumOf { it.second.toDouble() }.toFloat()), Type.display(44.sp))
            }
            if (stats.streak > 0) Row(Modifier.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Glyph(Icons.Sun, 18.dp, Ink.ember); Gap(6.dp)
                T(if (stats.streak == 1) "1 good night" else "${stats.streak} good nights in a row", Type.text(14.sp, weight = FontWeight.SemiBold))
            }
        }
        Gap(14.dp)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(7.dp)) {
            week.forEach { (day, h) ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Canvas(Modifier.fillMaxWidth().height(76.dp)) {
                        val r = CornerRadius(9.dp.toPx())
                        drawRoundRect(Ink.surface, cornerRadius = r)
                        if (h > 0) {
                            val tall = size.height * (h / 10f).coerceIn(0.14f, 1f)
                            drawRoundRect(Ink.light(h), Offset(0f, size.height - tall), Size(size.width, tall), r)
                        }
                        val y = size.height * (1 - stats.goal / 10f)
                        drawLine(Color.White.copy(alpha = 0.16f), Offset(size.width * 0.3f, y), Offset(size.width * 0.7f, y), 1.5.dp.toPx())
                    }
                    Gap(6.dp)
                    T(day.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()), Type.text(12.sp, if (day == stats.today) Ink.linen else Ink.faint, FontWeight.Medium))
                }
            }
        }
    }
}

@Composable
private fun NightCard(night: Night, stats: Stats, playing: Boolean, onShare: () -> Unit, onOpen: () -> Unit) = Column(Modifier.fillMaxWidth().padding(bottom = 34.dp)) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(38.dp).background(Ink.light(night.hours), CircleShape), Alignment.Center) { Mark(27.dp, color = Ink.onLight(night.hours)) }
        Gap(12.dp)
        Column(Modifier.weight(1f)) {
            T(Fmt.day(night.day, stats.today), Type.text(16.sp, weight = FontWeight.SemiBold))
            T(listOf(if (night.test) "Test" else night.tag, Fmt.short(night.day)).filter { it.isNotBlank() }.joinToString(", "), Type.text(13.sp, Ink.faint))
        }
        Box(Modifier.press("Share", onClick = onShare).size(44.dp), Alignment.Center) { Glyph(Icons.Share, 21.dp, Ink.dim) }
    }
    Box(Modifier.press("Open ${Fmt.day(night.day, stats.today)}", give = 0.985f, onClick = onOpen).fillMaxWidth().aspectRatio(if (night.mode == Mode.Film) 0.88f else 1.25f).padding(horizontal = 8.dp).clip(RoundedCornerShape(24.dp)).background(Ink.surface)) {
        NightPicture(night, playing, Modifier.fillMaxSize(), 2f)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color(0xB8000000))))
        Column(Modifier.align(Alignment.BottomStart).padding(18.dp)) {
            T(Fmt.span(night.millis), Type.display(54.sp), lines = 1)
            T(Fmt.range(night), Type.stamp(Color.White.copy(alpha = 0.75f)))
        }
        if (night.mode == Mode.Hours) Box(Modifier.align(Alignment.TopEnd).padding(14.dp).size(32.dp).background(Color(0x59000000), CircleShape), Alignment.Center) { Glyph(Icons.CameraOff, 15.dp) }
    }
    Column(Modifier.padding(horizontal = 20.dp)) {
        Gap(12.dp)
        T(night.note.ifBlank { if (night.test) "A one-minute test night." else verdict(night.hours, stats.goal) }, Type.text(16.sp))
        val facts = buildList {
            if (!night.test) add("${Score.of(night, stats.goal, stats.nights).total} out of 100")
            if (night.noise.isNotEmpty()) add(if (night.snoreMinutes == 0) "no snoring" else "${Fmt.span(night.snoreMinutes * 60_000L)} snoring")
            if (night.snoozes > 0) add(if (night.snoozes == 1) "1 snooze" else "${night.snoozes} snoozes")
        }
        if (facts.isNotEmpty()) T(facts.joinToString(", "), Type.text(14.sp, Ink.faint))
    }
}

@Composable
private fun Empty(onTonight: () -> Unit, onTest: () -> Unit) = Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Gap(8.dp)
    Box(Modifier.fillMaxWidth().aspectRatio(0.92f).clip(RoundedCornerShape(28.dp))) {
        Canvas(Modifier.fillMaxSize()) { dawn(0.36f) }
        Mark(150.dp, Modifier.align(Alignment.Center).padding(bottom = 20.dp))
        Column(Modifier.align(Alignment.BottomStart).padding(22.dp)) {
            T("Nothing here yet.\nGo to bed.", Type.display(44.sp))
        }
    }
    Gap(18.dp)
    T("Every night you film lands here in the morning, with its hours, its noises and the bits you slept through.", Type.body)
    Gap(22.dp)
    MainButton("Set up tonight", Modifier.fillMaxWidth(), onClick = onTonight)
    Box(Modifier.press(onClick = onTest).padding(18.dp)) { T("Try a one-minute night first", Type.text(15.sp, Ink.dim, FontWeight.Medium)) }
}
