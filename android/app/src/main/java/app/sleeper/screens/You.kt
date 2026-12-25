package app.sleeper.screens

import app.sleeper.design.TopFade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sleeper.core.Fmt
import app.sleeper.core.Mode
import app.sleeper.core.Night
import app.sleeper.core.Settings
import app.sleeper.core.Stats
import app.sleeper.core.bedMinute
import app.sleeper.design.Chip
import app.sleeper.design.Figure
import app.sleeper.design.Gap
import app.sleeper.design.Glyph
import app.sleeper.design.Icons
import app.sleeper.design.Ink
import app.sleeper.design.LocalPlatform
import app.sleeper.design.Panel
import app.sleeper.design.QuietButton
import app.sleeper.design.RoundButton
import app.sleeper.design.T
import app.sleeper.design.Type
import app.sleeper.design.press
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun You(all: List<Night>, settings: Settings, today: LocalDate, top: Dp, bottom: Dp, onOpen: (Night) -> Unit, onSettings: () -> Unit, onEdit: () -> Unit, onShare: () -> Unit, startAt: Int = 0) {
    var page by remember { mutableStateOf(startAt) }
    var tag by remember { mutableStateOf("") }
    val real = all.filter { !it.test }
    val everything = remember(all, settings.goal, today) { Stats(all, settings.goal, today) }
    val picked = if (tag.isBlank()) real else real.filter { it.tag == tag }
    val stats = remember(picked, settings.goal, today) { Stats(picked, settings.goal, today) }

    Box(Modifier.fillMaxSize().background(Ink.room)) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = top, bottom = bottom)) {
        item {
            Box(Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 16.dp), Alignment.CenterEnd) { RoundButton(Icons.Gear, "Settings", onClick = onSettings) }
            Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(78.dp).background(Ink.light(everything.average / 3_600_000f), CircleShape), Alignment.Center) {
                    T(settings.name.take(1).uppercase().ifBlank { "S" }, Type.display(42.sp, Ink.onLight(everything.average / 3_600_000f)))
                }
                Gap(16.dp)
                Column(Modifier.weight(1f)) {
                    T(settings.name.ifBlank { "Sleeper" }, Type.display(34.sp), lines = 1)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Glyph(Icons.Sun, 16.dp, if (everything.streak > 0) Ink.ember else Ink.faint); Gap(6.dp)
                        T(when (val n = everything.streak) { 0 -> "No streak yet"; 1 -> "1 good night"; else -> "$n good nights in a row" }, Type.text(14.sp, Ink.dim, FontWeight.Medium))
                    }
                }
            }
            Gap(20.dp)
            Row(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(10.dp)) {
                QuietButton("Edit", Modifier.weight(1f), onClick = onEdit)
                QuietButton("Share my week", Modifier.weight(1.4f), Icons.Share, onClick = onShare)
            }
            Gap(22.dp)
            Pages(page) { page = it }
        }
        if (page == 0) {
            if (settings.tags.any { t -> real.any { it.tag == t } }) item {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 18.dp), Arrangement.spacedBy(8.dp)) {
                    Chip("All", tag.isBlank()) { tag = "" }
                    settings.tags.filter { t -> real.any { it.tag == t } }.forEach { t -> Chip(t, tag == t) { tag = t } }
                }
            } else item { Gap(20.dp) }
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
                    Figure("Nights", "${stats.count}", Modifier.weight(0.8f))
                    Figure("Total", if (stats.total >= 100 * 3_600_000L) "${stats.total / 3_600_000}h" else Fmt.span(stats.total), Modifier.weight(1f))
                    Figure("Average", Fmt.span(stats.average), Modifier.weight(1f))
                    Figure("Longest", Fmt.span(stats.longest), Modifier.weight(1f))
                }
                Gap(20.dp)
            }
            item { Column(Modifier.padding(horizontal = 16.dp)) { Calendar(stats) { d -> picked.firstOrNull { it.day == d }?.let(onOpen) }; Gap(12.dp); Bedtimes(stats) } }
        } else {
            if (real.isEmpty()) item { Box(Modifier.fillMaxWidth().padding(44.dp), Alignment.Center) { T("Your films will fill this wall.", Type.body) } }
            items(real.chunked(3)) { row ->
                Row(Modifier.fillMaxWidth().padding(top = 2.dp), Arrangement.spacedBy(2.dp)) {
                    row.forEach { n -> Tile(n, Modifier.weight(1f)) { onOpen(n) } }
                    repeat(3 - row.size) { Box(Modifier.weight(1f)) }
                }
            }
        }
    }
    TopFade(top)
    }
}

@Composable
private fun Pages(at: Int, onPick: (Int) -> Unit) = Column {
    val x by animateFloatAsState(at.toFloat(), androidx.compose.animation.core.spring(0.85f, 500f))
    Row(Modifier.fillMaxWidth()) {
        listOf(Icons.Trend to "Numbers", Icons.Grid to "Films").forEachIndexed { i, (icon, label) ->
            Box(Modifier.weight(1f).press(label) { onPick(i) }.height(46.dp), Alignment.Center) { Glyph(icon, 22.dp, if (i == at) Ink.linen else Ink.faint) }
        }
    }
    Canvas(Modifier.fillMaxWidth().height(2.dp)) {
        drawRect(Ink.line, Offset(0f, size.height / 2), Size(size.width, size.height / 2))
        drawRect(Ink.linen, Offset(size.width / 2 * x + size.width * 0.05f, 0f), Size(size.width * 0.4f, size.height))
    }
}

@Composable
private fun Tile(night: Night, modifier: Modifier, onOpen: () -> Unit) {
    val p = LocalPlatform.current
    Box(modifier.press(Fmt.short(night.day), give = 0.97f, onClick = onOpen).aspectRatio(0.8f).background(Ink.surface)) {
        if (night.mode == Mode.Film && night.cover != null) p.Cover(night, Modifier.fillMaxSize()) else HoursPicture(night, Modifier.fillMaxSize(), lashes = false)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color(0x99000000))))
        T(Fmt.span(night.millis), Type.display(21.sp), Modifier.align(Alignment.BottomStart).padding(horizontal = 9.dp, vertical = 7.dp))
        if (night.mode == Mode.Hours) Glyph(Icons.CameraOff, 14.dp, Color.White.copy(alpha = 0.7f), Modifier.align(Alignment.TopEnd).offset((-9).dp, 9.dp))
    }
}

/** A month of mornings. The brighter the square, the longer the night. */
@Composable
private fun Calendar(stats: Stats, onDay: (LocalDate) -> Unit) {
    var month by remember { mutableStateOf(YearMonth.from(stats.today)) }
    val change = stats.change(month)
    Panel {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Box(Modifier.press("Month before") { month = month.minusMonths(1) }.size(40.dp), Alignment.Center) { Glyph(Icons.Back, 16.dp, Ink.dim) }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                T(Fmt.month(month.atDay(1)), Type.text(16.sp, weight = FontWeight.SemiBold))
                if (change != null) T((if (change >= 0) "%d%% more sleep than the month before" else "%d%% less sleep than the month before").format(kotlin.math.abs(change * 100).roundToInt()), Type.text(12.sp, Ink.faint))
            }
            val can = month < YearMonth.from(stats.today)
            Box(Modifier.press("Month after", can) { month = month.plusMonths(1) }.size(40.dp), Alignment.Center) { Glyph(Icons.Forward, 16.dp, if (can) Ink.dim else Ink.line) }
        }
        Gap(12.dp)
        val first = month.atDay(1)
        val lead = first.dayOfWeek.value - 1
        Row { java.time.DayOfWeek.values().forEach { T(it.getDisplayName(TextStyle.NARROW, Locale.getDefault()), Type.text(12.sp, Ink.faint, FontWeight.Medium), Modifier.weight(1f), androidx.compose.ui.text.style.TextAlign.Center) } }
        Gap(6.dp)
        val cells = lead + month.lengthOfMonth()
        for (r in 0 until (cells + 6) / 7) Row(Modifier.padding(vertical = 2.5.dp), Arrangement.spacedBy(5.dp)) {
            for (c in 0 until 7) {
                val n = r * 7 + c - lead + 1
                if (n !in 1..month.lengthOfMonth()) { Box(Modifier.weight(1f)); continue }
                val d = month.atDay(n)
                val h = stats.hoursOn(d)
                val shape = RoundedCornerShape(11.dp)
                Box(
                    Modifier.weight(1f).aspectRatio(1f).then(if (h > 0) Modifier.press("${Fmt.short(d)}, ${Fmt.hours(h)}") { onDay(d) } else Modifier)
                        .background(if (h > 0) Ink.light(h) else Color(0xFF1B1815), shape)
                        .then(if (d == stats.today) Modifier.border(1.5.dp, Ink.linen, shape) else Modifier),
                    Alignment.Center,
                ) { T("$n", Type.text(14.sp, if (h > 0) Ink.onLight(h) else if (d.isAfter(stats.today)) Color(0xFF443E37) else Ink.faint, FontWeight.SemiBold)) }
            }
        }
        Gap(14.dp)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            T("2h", Type.stamp(Ink.faint, 11.sp))
            Canvas(Modifier.weight(1f).height(8.dp)) { drawRoundRect(Brush.horizontalGradient(List(12) { Ink.light(2f + it * 7f / 11) }), cornerRadius = CornerRadius(99f)) }
            T("9h", Type.stamp(Ink.faint, 11.sp))
        }
    }
}

/** The last two weeks as bars from lights out to getting up, on one shared clock. */
@Composable
private fun Bedtimes(stats: Stats) {
    val nights = stats.nights.take(14).reversed()
    if (nights.size < 3) return
    val beds = nights.map { it.start.bedMinute() }
    val ups = nights.map { it.start.bedMinute() + (it.millis / 60_000).toInt() }
    val lo = (beds.min() / 60) * 60; val hi = (ups.max() / 60 + 1) * 60
    val usual = beds.average().toInt()
    val spread = beds.map { kotlin.math.abs(it - usual) }.average().roundToInt()
    Panel {
        T("Lights out", Type.text(13.sp, Ink.faint, FontWeight.Medium))
        val t = (usual + 720) % 1440
        T("Around " + Fmt.time(t / 60, t % 60), Type.display(30.sp))
        T(if (spread <= 25) "Steady. Within $spread minutes most nights." else "It moves by about $spread minutes a night.", Type.small)
        Gap(18.dp)
        val grow by animateFloatAsState(1f, tween(700))
        Row {
            Canvas(Modifier.weight(1f).height(150.dp)) {
                val span = (hi - lo).toFloat()
                var h = lo
                while (h <= hi) { val y = (h - lo) / span * size.height; drawLine(Ink.line, Offset(0f, y), Offset(size.width, y), 1f); h += 120 }
                val gap = size.width / nights.size
                nights.forEachIndexed { i, n ->
                    val y0 = (beds[i] - lo) / span * size.height; val y1 = (ups[i] - lo) / span * size.height
                    val w = (gap * 0.46f).coerceAtMost(14.dp.toPx())
                    drawRoundRect(Ink.light(n.hours), Offset(gap * (i + 0.5f) - w / 2, y0), Size(w, (y1 - y0) * grow), CornerRadius(w / 2))
                }
            }
            Gap(10.dp)
            Box(Modifier.height(150.dp)) {
                var h = lo
                while (h <= hi) {
                    val c = (h + 720) % 1440
                    T(if (Fmt.twentyFour) "%02d".format(c / 60) else Fmt.digits(c / 60, 0).substringBefore(":") + Fmt.half(c / 60).lowercase(), Type.stamp(Ink.faint, 11.sp), Modifier.offset(y = 150.dp * ((h - lo) / (hi - lo).toFloat()) - 8.dp))
                    h += 120
                }
            }
        }
    }
}
