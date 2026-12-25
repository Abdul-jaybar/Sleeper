package app.sleeper

import android.Manifest
import android.content.Context
import android.content.pm.ActivityInfo
import android.media.MediaPlayer
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.core.app.ActivityCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.sleeper.core.Fmt
import app.sleeper.core.Mode
import app.sleeper.core.Night
import app.sleeper.core.SoundClip
import app.sleeper.core.Stats
import app.sleeper.core.WakeSound
import app.sleeper.design.Icons
import app.sleeper.design.Ink
import app.sleeper.design.LocalPlatform
import app.sleeper.design.Look
import app.sleeper.design.Mark
import app.sleeper.design.Sheet
import app.sleeper.design.T
import app.sleeper.design.Tab
import app.sleeper.design.TabBar
import app.sleeper.design.Type
import app.sleeper.night.Eye
import app.sleeper.night.Live
import app.sleeper.night.NightHub
import app.sleeper.night.NightService
import app.sleeper.phone.AndroidPlatform
import app.sleeper.phone.Checks
import app.sleeper.phone.Power
import app.sleeper.phone.Store
import app.sleeper.screens.Detail
import app.sleeper.screens.Editor
import app.sleeper.screens.Journal
import app.sleeper.screens.Licences
import app.sleeper.screens.Morning
import app.sleeper.screens.NightSheet
import app.sleeper.screens.NightUi
import app.sleeper.screens.NightView
import app.sleeper.screens.Output
import app.sleeper.screens.SettingsPage
import app.sleeper.screens.Tonight
import app.sleeper.screens.TonightUi
import app.sleeper.screens.WakeSheet
import app.sleeper.screens.Welcome
import app.sleeper.screens.You
import app.sleeper.share.Export
import app.sleeper.wake.RingService
import app.sleeper.wake.WakeHub
import app.sleeper.wake.WakeScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime

class MainActivity : ComponentActivity() {
    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        enableEdgeToEdge(androidx.activity.SystemBarStyle.dark(0), androidx.activity.SystemBarStyle.dark(0))
        Store.open(this)
        val platform = AndroidPlatform(this)
        setContent {
            // Honour larger text up to the point where the big numbers would stop fitting.
            val d = androidx.compose.ui.platform.LocalDensity.current
            CompositionLocalProvider(LocalPlatform provides platform, androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density, d.fontScale.coerceAtMost(1.2f))) { Box(Modifier.fillMaxSize().background(Ink.room)) { App(platform) } }
        }
    }

    override fun onResume() { super.onResume(); NightHub.onScreen = true }
    override fun onPause() { super.onPause(); NightHub.onScreen = false }

    /** Night dress: hidden bars, a screen that stays on, free to turn on its side, and visible over the lock. */
    fun night(on: Boolean, waking: Boolean = false) {
        requestedOrientation = if (on) ActivityInfo.SCREEN_ORIENTATION_FULL_USER else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        if (Build.VERSION.SDK_INT >= 27) setShowWhenLocked(on)
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        // Never hide the bars over an alarm: Android may cover it with a card explaining how to get them back.
        if (on && !waking) { bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE; bars.hide(WindowInsetsCompat.Type.systemBars()) }
        else { bars.show(WindowInsetsCompat.Type.systemBars()); if (!on) { brightness(-1f); awake(false) } }
    }
    fun awake(on: Boolean) = if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    fun brightness(v: Float) { window.attributes = window.attributes.apply { screenBrightness = v } }
}

/** Pages that sit on top of the three tabs. */
private sealed interface Over {
    data class See(val id: String) : Over
    data class Share(val id: String) : Over
    data object Setup : Over
    data object Credits : Over
}

@Composable
private fun App(platform: AndroidPlatform) {
    val activity = androidx.activity.compose.LocalActivity.current as MainActivity
    val scope = rememberCoroutineScope()
    val settings by Store.settings.collectAsStateWithLifecycle()
    val nights by Store.nights.collectAsStateWithLifecycle()
    val live by NightHub.now.collectAsStateWithLifecycle()
    val done by NightHub.finished.collectAsStateWithLifecycle()
    val developing by NightHub.developing.collectAsStateWithLifecycle()
    val waking by WakeHub.state.collectAsStateWithLifecycle()
    val safe = WindowInsets.safeDrawing.asPaddingValues()
    val top = max(safe.calculateTopPadding(), 12.dp)
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    var tab by rememberSaveable { mutableIntStateOf(1) }
    var over by remember { mutableStateOf(listOf<Over>()) }
    var sheet by remember { mutableStateOf("") }
    var power by remember { mutableStateOf(Power(true, 100, 25f)) }
    var looked by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf<Float?>(null) }
    val now by produceState(LocalDateTime.now()) { while (true) { value = LocalDateTime.now(); delay(1000L - System.currentTimeMillis() % 1000) } }

    DisposableEffect(Unit) { val stop = Power.watch(activity) { power = it }; onDispose { stop() } }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { looked++; Fmt.twentyFour = android.text.format.DateFormat.is24HourFormat(activity) }
    // A night cut short by a crash or a dead battery is put together the next time the app opens.
    LaunchedEffect(Unit) { val n = withContext(Dispatchers.IO) { NightService.rescue(activity) }; if (n != null && NightHub.now.value == null) over = listOf(Over.See(n.id)) }

    val checks = remember(looked, settings) { Checks.all(activity, settings) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { looked++ }
    val askThenOpen = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { looked++; Store.change { it.copy(onboarded = true, silence = it.silence) }; tab = 1 }

    fun request(p: String, fallback: String) {
        // After two refusals Android stops asking, so go to the app's own settings page instead.
        val asked = activity.getPreferences(Context.MODE_PRIVATE)
        if (asked.getBoolean(p, false) && !ActivityCompat.shouldShowRequestPermissionRationale(activity, p)) Checks.fix(activity, fallback)?.let { runCatching { activity.startActivity(it) } }
        else { asked.edit().putBoolean(p, true).apply(); ask.launch(arrayOf(p)) }
    }
    fun fix(id: String) {
        when (id) {
            "camera" -> request(Manifest.permission.CAMERA, "app")
            "mic" -> request(Manifest.permission.RECORD_AUDIO, "app")
            "notes" -> if (Build.VERSION.SDK_INT >= 33 && !Checks.has(activity, Manifest.permission.POST_NOTIFICATIONS)) request(Manifest.permission.POST_NOTIFICATIONS, "notes") else Checks.fix(activity, "notes")?.let { activity.startActivity(it) }
            else -> Checks.fix(activity, id)?.let { runCatching { activity.startActivity(it) }.onFailure { Checks.fix(activity, "app")?.let { a -> activity.startActivity(a) } } }
        }
    }
    fun say(s: String) = Toast.makeText(activity, s, Toast.LENGTH_LONG).show()
    fun begin(test: Boolean) {
        over = emptyList(); sheet = ""; tab = 1
        val s = if (settings.mode == Mode.Film && !Checks.camera(activity)) settings.copy(mode = Mode.Hours) else settings
        if (!NightHub.start(activity, s, test)) say("Android wouldn't start the night. Open Settings and allow Sleeper to run in the background.")
    }
    fun output(n: Night, look: Look, out: Output) = scope.launch {
        busy = 0f
        try {
            val film = n.mode == Mode.Film && n.video != null
            val f = if (out == Output.Film || (out == Output.Gallery && film)) Export.film(activity, n, look, settings.goal) { busy = it } else Export.still(activity, n, look, settings.goal)
            if (out == Output.Gallery) { Export.keep(activity, f); platform.feel.success(); say("Saved to your gallery") } else Export.send(activity, f)
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { android.util.Log.e("Sleeper", "export failed", e); say("That didn't work. Try a different speed, or share a picture instead.") }
        busy = null
    }

    // The sunrise takes over whatever is on screen; a snooze hands the room back to the dark.
    var hideWake by remember { mutableStateOf(false) }
    LaunchedEffect(waking?.ringing, waking?.snoozedUntil == null, waking == null) { hideWake = false }

    val scene = when {
        !settings.onboarded -> "welcome"
        waking != null && !hideWake -> "wake"
        done != null -> "morning"
        live != null && !developing -> "night"
        developing -> "saving"
        else -> "home"
    }
    LaunchedEffect(scene) {
        when (scene) {
            "night" -> { activity.night(true); activity.awake(live?.settings?.screen != app.sleeper.core.Screen.Off) }
            "wake" -> { activity.night(true, waking = true); activity.awake(true) }
            else -> activity.night(false)
        }
    }

    AnimatedContent(scene, Modifier.fillMaxSize(), transitionSpec = { fadeIn(tween(if (targetState == "wake") 1200 else 450)) togetherWith fadeOut(tween(350)) }, label = "scene") { at ->
        when (at) {
            "welcome" -> Box(Modifier.fillMaxSize().imePadding()) {
                Welcome(settings, now, top, bottom, { Store.change(it) }, {
                    askThenOpen.launch(buildList { add(Manifest.permission.CAMERA); add(Manifest.permission.RECORD_AUDIO); if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS) }.toTypedArray())
                })
            }
            "wake" -> { BackHandler { }; WakeScreen(activity::brightness, { hideWake = true }) { } }
            "saving" -> Developing()
            "night" -> live?.let { NightScene(activity, it, now, power) { NightHub.finish(activity) } }
            "morning" -> done?.let { n ->
                Box(Modifier.fillMaxSize().imePadding()) {
                    Morning(n, settings.goal, settings.tags, top, bottom,
                        onSave = { t, note -> Store.save(n.copy(tag = t, note = note)); NightHub.seen(); tab = 0 },
                        onShare = { t, note -> Store.save(n.copy(tag = t, note = note)); NightHub.seen(); tab = 0; over = listOf(Over.Share(n.id)) },
                        onDiscard = { Store.delete(n); NightHub.seen(); tab = 1 })
                }
            }
            else -> {
                val stats = remember(nights, settings.goal, now.toLocalDate()) { Stats(nights, settings.goal, now.toLocalDate()) }
                Home(tab, { tab = it }, over, bottom,
                    journal = { Journal(nights, stats, top, bottom + 104.dp, { over = over + Over.See(it.id) }, { over = over + Over.Share(it.id) }, { over = over + Over.Setup }, { begin(true) }, { tab = 1 }) },
                    tonight = {
                        val warn = checks.filter { !it.ok && it.id != "camera" && !(it.id == "battery" && activity.getPreferences(0).getBoolean("battery-skip", false)) }
                        Tonight(TonightUi(now, settings, power.charging, power.percent, Checks.camera(activity).also { looked }, warn.map { if (it.id == "battery") "Let Sleeper run all night" else it.line }),
                            onStart = { begin(false) }, onAlarm = { sheet = "wake" }, onDim = { sheet = "night" },
                            onMode = { m -> Store.change { it.copy(mode = m) } }, onFlip = { Store.change { it.copy(frontCamera = !it.frontCamera, zoom = 1f) } },
                            onZoom = { val z = Eye.steps(); Store.change { s -> s.copy(zoom = z[(z.indexOfFirst { it >= s.zoom - 0.05f } + 1) % z.size]) } },
                            onAllowCamera = { fix("camera") }, onCheck = { warn.firstOrNull()?.let { fix(it.id) } },
                            modifier = Modifier.padding(top = top, start = 6.dp, end = 6.dp, bottom = bottom + 78.dp))
                    },
                    you = { You(nights, settings, now.toLocalDate(), top, bottom + 104.dp, { over = over + Over.See(it.id) }, { over = over + Over.Setup }, { over = over + Over.Setup }, { scope.launch { runCatching { Export.send(activity, Export.week(activity, stats, settings.name)) } } }) },
                ) { page ->
                    Box(Modifier.fillMaxSize().imePadding()) {
                        when (page) {
                            is Over.See -> nights.firstOrNull { it.id == page.id }?.let { n ->
                                platform.keep = true
                                val player = rememberClips(n)
                                Detail(n, stats, settings.tags, top, bottom, player.playing, { over = over.dropLast(1) }, { over = over + Over.Share(n.id) }, { over = over.filterNot { it is Over.See }; Store.delete(n) },
                                    { Store.save(n.copy(tag = it)) }, { Store.save(n.copy(note = it)) }, player::toggle)
                                DisposableEffect(Unit) { onDispose { platform.keep = false } }
                            }
                            is Over.Share -> nights.firstOrNull { it.id == page.id }?.let { n -> Editor(n, settings.goal, top, bottom, busy, { if (busy == null) over = over.dropLast(1) }, { l, o -> output(n, l, o) }) }
                            Over.Setup -> SettingsPage(settings, checks, "${stats.count} ${if (stats.count == 1) "night" else "nights"}, ${size(Store.bytes())}. ${size(Store.freeBytes())} free.", BuildConfig.VERSION_NAME, top, bottom,
                                { over = over.dropLast(1) }, { Store.change(it) }, { fix(it.id) }, { begin(true) }, { Store.deleteAll(); over = emptyList(); tab = 1 }, { over = over + Over.Credits })
                            Over.Credits -> Licences(remember { activity.assets.open("licences.txt").reader().readText() }, top, bottom) { over = over.dropLast(1) }
                        }
                    }
                }
                BackHandler(sheet.isEmpty() && over.isNotEmpty()) { if (busy == null) over = over.dropLast(1) }
                BackHandler(sheet.isNotEmpty()) { sheet = "" }
                val sounds = remember { Preview(activity) }
                DisposableEffect(Unit) { onDispose { sounds.stop() } }
                Sheet(sheet == "wake", bottom, { sheet = ""; sounds.stop() }) { WakeSheet(settings, now, { Store.change(it) }, { sounds.play(it, settings.volume) }) { sheet = ""; sounds.stop() } }
                Sheet(sheet == "night", bottom, { sheet = "" }) {
                    NightSheet(settings, remember(looked) { Checks.silence(activity) }, { Store.change(it) }, { on -> Store.change { it.copy(silence = on) }; if (on && !Checks.silence(activity)) fix("silence") }) { sheet = "" }
                }
            }
        }
    }
}

private fun size(b: Long) = if (b >= 1_000_000_000) "%.1f GB".format(b / 1e9) else "${b / 1_000_000} MB"

/** The three tabs, with pages that slide over them. */
@Composable
private fun Home(tab: Int, onTab: (Int) -> Unit, over: List<Over>, bottom: Dp, journal: @Composable () -> Unit, tonight: @Composable () -> Unit, you: @Composable () -> Unit, page: @Composable (Over) -> Unit) {
    val tabs = remember { listOf(Tab(Icons.Journal, "Journal"), Tab(Icons.Moon, "Tonight"), Tab(Icons.User, "You")) }
    BackHandler(over.isEmpty() && tab != 1) { onTab(1) }
    AnimatedContent(over.lastOrNull(), Modifier.fillMaxSize(), contentKey = { it?.toString() }, transitionSpec = {
        val deeper = targetState != null && (initialState == null || targetState is Over.Share || targetState is Over.Credits)
        if (deeper) (fadeIn(tween(260)) + slideInVertically(tween(420, easing = FastOutSlowInEasing)) { it / 9 }) togetherWith (fadeOut(tween(220)) + scaleOut(tween(420), 0.97f))
        else (fadeIn(tween(260)) + scaleIn(tween(420), 0.97f)) togetherWith (fadeOut(tween(200)) + slideOutVertically(tween(320)) { it / 10 })
    }, label = "over") { top ->
        if (top != null) { Box(Modifier.fillMaxSize().background(Ink.room)) { page(top) } }
        else Box(Modifier.fillMaxSize()) {
            Crossfade(tab, animationSpec = tween(260), label = "tab") { t -> Box(Modifier.fillMaxSize()) { when (t) { 0 -> journal(); 1 -> tonight(); else -> you() } } }
            val shade by animateFloatAsState(if (tab == 1) 0f else 1f, label = "shade")
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(bottom + 128.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Ink.room.copy(alpha = shade)))))
            TabBar(tabs, tab, Modifier.align(Alignment.BottomCenter).padding(bottom = bottom + 9.dp), onTab)
        }
    }
}

@Composable
private fun NightScene(activity: MainActivity, live: Live, now: LocalDateTime, power: Power, onEnd: () -> Unit) {
    BackHandler { activity.moveTaskToBack(true) }
    val saved by Store.settings.collectAsStateWithLifecycle()
    val s = live.settings.copy(dim = saved.dim, alarmOn = live.ringAt > 0)
    val shown = if (live.test) java.time.Instant.ofEpochMilli(live.ringAt).atZone(java.time.ZoneId.systemDefault()).let { s.copy(alarmHour = it.hour, alarmMinute = it.minute, screen = app.sleeper.core.Screen.Clock) } else s
    val clock = System.currentTimeMillis().also { now.second }
    val progress = if (live.ringAt > live.start) ((clock - live.start) / (live.ringAt - live.start).toFloat()).coerceIn(0f, 1f) else ((clock - live.start) / (8 * 3_600_000f)).coerceIn(0f, 1f)
    NightView(
        NightUi(now, clock - live.start, shown, progress, power.charging, power.percent, live.frames, live.trouble, live.test),
        startDark = clock - live.start > 12_000,
        onEnd = onEnd, onDim = { d -> Store.change { it.copy(dim = d) } },
        onDark = { dark ->
            activity.brightness(if (dark) 0.01f + 0.22f * saved.dim * saved.dim else -1f)
            // "Screen off" lets Android put the display to sleep; the night carries on without it.
            activity.awake(!dark || shown.screen == app.sleeper.core.Screen.Clock)
        },
    )
}

@Composable
private fun Developing() = Box(Modifier.fillMaxSize().background(Ink.room), Alignment.Center) {
    androidx.compose.foundation.layout.Column(horizontalAlignment = Alignment.CenterHorizontally) {
        val breath by androidx.compose.animation.core.rememberInfiniteTransition(label = "b").animateFloat(0.35f, 1f, androidx.compose.animation.core.infiniteRepeatable(tween(900), androidx.compose.animation.core.RepeatMode.Reverse), label = "b")
        Mark(96.dp, open = 1f, color = Ink.linen.copy(alpha = breath)); T("Developing your night", Type.body)
    }
}

/** Plays the night's sound clips, one at a time. */
private class Clips(private val c: Context, private val night: Night) {
    var playing by mutableStateOf<String?>(null); private set
    private var p: MediaPlayer? = null
    fun toggle(clip: SoundClip) {
        val same = playing == clip.file; stop(); if (same) return
        p = runCatching { MediaPlayer().apply { setDataSource(Store.file(night, clip.file).path); setOnCompletionListener { this@Clips.stop() }; prepare(); start() } }.getOrNull()
        if (p != null) playing = clip.file else Toast.makeText(c, "That sound can't be played", Toast.LENGTH_SHORT).show()
    }
    fun stop() { runCatching { p?.stop() }; p?.release(); p = null; playing = null }
}

@Composable
private fun rememberClips(n: Night): Clips { val c = LocalContext.current; val k = remember(n.id) { Clips(c, n) }; DisposableEffect(n.id) { onDispose { k.stop() } }; return k }

/** A few seconds of a wake sound, so you know what you're choosing. */
private class Preview(private val c: Context) {
    private var p: MediaPlayer? = null
    fun play(s: WakeSound, volume: Float) {
        stop()
        p = runCatching { MediaPlayer().apply { setDataSource(c, RingService.uri(c, s)); setVolume(volume, volume); prepare(); start(); android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ if (p === this) stop() }, 7000) } }.getOrNull()
    }
    fun stop() { runCatching { p?.stop() }; p?.release(); p = null }
}
