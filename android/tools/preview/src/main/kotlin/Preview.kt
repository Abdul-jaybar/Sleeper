import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.*
import app.sleeper.core.*
import app.sleeper.design.*
import app.sleeper.screens.*
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.random.Random

val today: LocalDate = LocalDate.of(2026, 12, 26)
val nowNight: LocalDateTime = today.minusDays(1).atTime(22, 48)

/** Made-up nights, only ever used to draw previews. */
fun night(day: LocalDate, hours: Float, bed: Int, mode: Mode, tag: String, note: String = "", seed: Int = day.dayOfYear): Night {
    val r = Random(seed)
    val start = day.minusDays(1).atTime(12, 0).plusMinutes(bed.toLong()).millis()
    val mins = (hours * 60).toInt()
    var calm = 0f
    val move = List(mins) { i -> if (r.nextFloat() < 0.045f) calm = 0.3f + r.nextFloat() * 0.7f; calm *= 0.72f; (calm + r.nextFloat() * 0.05f + if (i < 18) 0.35f * (1 - i / 18f) else 0f).coerceIn(0f, 1f) }
    val snores = buildList { repeat(3) { val s = r.nextInt(maxOf(1, mins - 40)); addAll(s until s + 8 + r.nextInt(22)) } }.distinct().filter { it < mins }
    val noise = List(mins) { if (it in snores) 0.35f + r.nextFloat() * 0.3f else r.nextFloat() * 0.08f }
    return Night("p$day", start, start + mins * 60_000L, mode, tag, note, move, noise, snores,
        clips = listOf(SoundClip("a", start + 72 * 60_000L, "Snoring", 9f), SoundClip("b", start + 191 * 60_000L, "Snoring", 8f), SoundClip("c", start + 305 * 60_000L, "Talking", 6f)),
        video = if (mode == Mode.Film) "x" else null, cover = if (mode == Mode.Film) "x" else null, frames = 760)
}
val nights = listOf(
    night(today, 7.87f, 668, Mode.Film, "School night", "Slept through the snow plough."),
    night(today.minusDays(1), 9.2f, 700, Mode.Film, "Weekend"), night(today.minusDays(2), 5.1f, 812, Mode.Hours, "School night"),
    night(today.minusDays(3), 7.2f, 690, Mode.Film, "School night"), night(today.minusDays(4), 6.6f, 705, Mode.Film, "School night"), night(today.minusDays(5), 3.4f, 850, Mode.Film, "School night"),
    night(today.minusDays(6), 8.3f, 668, Mode.Hours, "Weekend"), night(today.minusDays(7), 8.9f, 650, Mode.Film, "Weekend"), night(today.minusDays(8), 7.5f, 672, Mode.Film, "School night"),
    night(today.minusDays(9), 6.9f, 684, Mode.Film, "School night"), night(today.minusDays(11), 7.8f, 660, Mode.Film, ""), night(today.minusDays(12), 6.1f, 733, Mode.Film, "School night"), night(today.minusDays(14), 9.4f, 690, Mode.Film, "Weekend"),
    night(today.minusDays(16), 7f, 690, Mode.Film, ""), night(today.minusDays(17), 4.6f, 800, Mode.Film, ""), night(today.minusDays(18), 8f, 690, Mode.Film, ""),
) + (30..52 step 2).map { night(today.minusDays(it.toLong()), 6.2f, 700, Mode.Film, "") }

/** A stand-in bedroom at night: lamp glow, headboard, duvet. No people. */
val room: ImageBitmap by lazy {
    val b = ImageBitmap(720, 1080); val c = androidx.compose.ui.graphics.Canvas(b)
    androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, c, Size(720f, 1080f)) {
        drawRect(Brush.verticalGradient(listOf(Color(0xFF3B2A22), Color(0xFF241A17), Color(0xFF15100E))))
        drawCircle(Brush.radialGradient(listOf(Color(0xCCF2B573), Color(0x55B86C3A), Color.Transparent), Offset(600f, 330f), 520f), 520f, Offset(600f, 330f))
        drawRoundRect(Color(0xFF2B1D17), Offset(-40f, 430f), Size(620f, 260f), androidx.compose.ui.geometry.CornerRadius(30f))
        drawRoundRect(Color(0xFF8C7763), Offset(40f, 560f), Size(300f, 130f), androidx.compose.ui.geometry.CornerRadius(60f))
        drawRoundRect(Color(0xFF75624F), Offset(290f, 580f), Size(280f, 120f), androidx.compose.ui.geometry.CornerRadius(60f))
        drawPath(Path().apply { moveTo(-20f, 760f); cubicTo(120f, 600f, 300f, 700f, 420f, 680f); cubicTo(560f, 650f, 640f, 740f, 760f, 720f); lineTo(760f, 1100f); lineTo(-20f, 1100f); close() }, Brush.verticalGradient(listOf(Color(0xFF6A5A4C), Color(0xFF2E2620)), 640f, 1080f))
        drawPath(Path().apply { moveTo(-20f, 900f); cubicTo(200f, 800f, 360f, 900f, 760f, 850f); lineTo(760f, 1100f); lineTo(-20f, 1100f); close() }, Color(0x33201812))
        drawRect(Color(0xFF16100D), Offset(560f, 480f), Size(200f, 260f)); drawCircle(Color(0xFFFFE0AE), 46f, Offset(640f, 380f)); drawRect(Color(0xFF402A1C), Offset(632f, 420f), Size(16f, 64f))
    }
    b
}

object Fake : Platform {
    override val feel = object : Haptics {}
    @Composable override fun Viewfinder(modifier: Modifier) = Image(room, null, modifier, contentScale = ContentScale.Crop)
    @Composable override fun Cover(night: Night, modifier: Modifier) = Image(room, null, modifier, contentScale = ContentScale.Crop)
    @Composable override fun Video(night: Night, playing: Boolean, speed: Float, modifier: Modifier, onProgress: (Float) -> Unit) { LaunchedEffect(Unit) { onProgress(0.42f) }; Image(room, null, modifier, contentScale = ContentScale.Crop) }
}

val top = 34.dp
val bottom = 20.dp
val base = Settings(name = "Noaman", onboarded = true)
val tabs = listOf(Tab(Icons.Journal, "Journal"), Tab(Icons.Moon, "Tonight"), Tab(Icons.User, "You"))

@Composable fun Tabbed(at: Int, content: @Composable () -> Unit) = Box(Modifier.fillMaxSize().background(Ink.room)) {
    content()
    if (at != 1) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(130.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Ink.room))))
    TabBar(tabs, at, Modifier.align(Alignment.BottomCenter).padding(bottom = bottom + 6.dp)) {}
}
@Composable fun Tonight1(ui: TonightUi) = Tabbed(1) { Tonight(ui, {}, {}, {}, {}, {}, {}, {}, {}, Modifier.padding(top = top, start = 6.dp, end = 6.dp, bottom = bottom + 78.dp)) }
@Composable fun OverTonight(h: @Composable ColumnScope.() -> Unit) = Box { Tonight1(TonightUi(nowNight, base)); Sheet(true, bottom, {}, h) }

class Shot(val name: String, val w: Int = 412, val h: Int = 915, val at: Double = 3.0, val body: @Composable () -> Unit)
fun nui(now: LocalDateTime = today.atTime(3, 24), s: Settings = base, ch: Boolean = true) = NightUi(now, 4L * 3600_000 + 36 * 60_000, s, 0.56f, ch, 84, 828)

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
val shots: List<Shot> get() {
    val st = Stats(nights, 8f, today)
    return listOf(
        Shot("01-welcome") { Welcome(base.copy(name = ""), nowNight, top, bottom, {}, {}) },
        Shot("02-welcome-wake") { Welcome(base, nowNight, top, bottom, {}, {}, 1) },
        Shot("03-welcome-name") { Welcome(base, nowNight, top, bottom, {}, {}, 2) },
        Shot("04-tonight") { Tonight1(TonightUi(nowNight, base)) },
        Shot("05-tonight-hours") { Tonight1(TonightUi(nowNight, base.copy(mode = Mode.Hours), charging = false, battery = 46)) },
        Shot("06-wake") { OverTonight { WakeSheet(base, nowNight, {}, {}, {}) } },
        Shot("07-night-sheet") { OverTonight { NightSheet(base, true, {}, {}, {}) } },
        Shot("08-live", at = 2.0) { NightView(nui().copy(elapsed = 6000, now = nowNight), onEnd = {}, onDim = {}, onDark = {}) },
        Shot("09-lids") { Box { Fake.Viewfinder(Modifier.fillMaxSize()); Lids(0.3f) } },
        Shot("09b-lids") { Box { Fake.Viewfinder(Modifier.fillMaxSize()); Lids(0.7f) } },
        Shot("10-clock") { BedsideClock(nui(), {}, {}) {} },
        Shot("11-clock-awake") { BedsideClock(nui(), {}, {}, true) {} },
        Shot("12-clock-wide", 915, 412) { BedsideClock(nui(), {}, {}) {} },
        Shot("13-plug") { PlugRing(1f, 84) },
        Shot("14-first-light") { Sunrise(SunriseUi(today.atTime(6, 48), 0.45f, false, "Noaman", 9), {}, {}) },
        Shot("15-ringing") { Sunrise(SunriseUi(today.atTime(7, 0), 1f, true, "Noaman", 9), {}, {}) },
        Shot("16-morning") { Morning(nights[0], 8f, base.tags, top, bottom, { _, _ -> }, { _, _ -> }, {}) },
        Shot("17-journal") { Tabbed(0) { Journal(nights, st, top, bottom + 90.dp, {}, {}, {}, {}, {}) } },
        Shot("18-journal-empty") { Tabbed(0) { Journal(emptyList(), Stats(emptyList(), 8f, today), top, bottom + 90.dp, {}, {}, {}, {}, {}) } },
        Shot("19-detail") { Detail(nights[0], st, base.tags, top, bottom, "b", {}, {}, {}, {}, {}, {}) },
        Shot("20-detail-down") { Detail(nights[0], st, base.tags, top, bottom, "b", {}, {}, {}, {}, {}, {}, 1150) },
        Shot("21-you") { Tabbed(2) { You(nights, base, today, top, bottom + 90.dp, {}, {}, {}, {}) } },
        Shot("21b-you-tall", h = 1500) { Tabbed(2) { You(nights, base, today, top, bottom + 90.dp, {}, {}, {}, {}) } },
        Shot("22-you-films") { Tabbed(2) { You(nights, base, today, top, bottom + 90.dp, {}, {}, {}, {}, 1) } },
        Shot("23-editor-sticker") { Editor(nights[0], 8f, top, bottom, null, {}, { _, _ -> }) },
        Shot("24-editor-clock") { Editor(nights[0], 8f, top, bottom, null, {}, { _, _ -> }, 1, Look(Sticker.Dial, app.sleeper.design.Timer.Lashes, y = 0.55f)) },
        Shot("25-editor-speed") { Editor(nights[0], 8f, top, bottom, null, {}, { _, _ -> }, 2, Look(Sticker.Lashes, app.sleeper.design.Timer.Dial)) },
        Shot("26-editor-trim") { Editor(nights[0], 8f, top, bottom, null, {}, { _, _ -> }, 3, Look(Sticker.Verdict, app.sleeper.design.Timer.Elapsed, from = 0.1f, to = 0.8f)) },
        Shot("27-editor-hours") { Editor(nights[2], 8f, top, bottom, null, {}, { _, _ -> }) },
        Shot("29-week-card", 360, 640) { val m = androidx.compose.ui.text.rememberTextMeasurer(); Canvas(Modifier.fillMaxSize()) { with(LookPainter(m, 8f)) { week(st, "Noaman") } } },
        Shot("30-small-wake", 360, 640) { OverTonight { WakeSheet(base, nowNight, {}, {}, {}) } },
        Shot("31-small-tonight", 360, 640) { Tonight1(TonightUi(nowNight, base)) },
        Shot("32-small-morning", 360, 640) { Morning(nights[0], 8f, base.tags, top, bottom, { _, _ -> }, { _, _ -> }, {}) },
        Shot("33-small-editor", 360, 640) { Editor(nights[0], 8f, top, bottom, null, {}, { _, _ -> }) },
        Shot("34-small-welcome", 360, 640) { Welcome(base, nowNight, top, bottom, {}, {}, 1) },
        Shot("36-day-welcome") { Welcome(base, today.atTime(15, 20), top, bottom, {}, {}, 1) },
        Shot("37-day-tonight") { Tonight1(TonightUi(today.atTime(15, 20), base)) },
        Shot("35-small-ring", 360, 640) { Sunrise(SunriseUi(today.atTime(7, 0), 1f, true, "Noaman", 9), {}, {}) },
        Shot("28-settings") { SettingsPage(base, listOf(Check("Alarm", "Allowed to ring at an exact time", true, id = "a"), Check("Battery", "Android may put Sleeper to sleep", false, "Allow", "b"), Check("Over the lock screen", "The sunrise can open by itself", true, id = "c")), "14 nights, 312 MB. 41 GB free.", "1.0", top, bottom, {}, {}, {}, {}, {}, {}) },
    )
}

@OptIn(ExperimentalComposeUiApi::class, androidx.compose.ui.text.ExperimentalTextApi::class)
fun main(args: Array<String>) {
    val res = File("../../app/src/main/res/font").let { if (it.exists()) it else File("android/app/src/main/res/font") }
    Type.serif = FontFamily(Font(File(res, "caslon.ttf")))
    Type.sans = FontFamily(Font(File(res, "inter_regular.ttf"), FontWeight.Normal), Font(File(res, "inter_medium.ttf"), FontWeight.Medium), Font(File(res, "inter_semibold.ttf"), FontWeight.SemiBold))
    Type.mono = FontFamily(Font(File(res, "mono.ttf")))
    val out = File(args.getOrElse(0) { "out" }).apply { mkdirs() }
    val want = args.getOrNull(1)
    for (s in shots) {
        if (want != null && !want.split(",").any { s.name.startsWith(it) }) continue
        val scene = ImageComposeScene(s.w * 2, s.h * 2, Density(2f)) { CompositionLocalProvider(LocalPlatform provides Fake) { s.body() } }
        var t = 0.0; while (t < s.at) { scene.render((t * 1e9).toLong()); t += 0.05; Thread.sleep(if (s.at > 5) 50 else 4) }
        val png = scene.render((s.at * 1e9).toLong()).encodeToData(EncodedImageFormat.PNG)!!.bytes
        File(out, s.name + ".png").writeBytes(png); scene.close(); println(s.name)
    }
    System.exit(0)
}
