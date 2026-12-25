package app.sleeper.wake

import android.app.KeyguardManager
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.sleeper.MainActivity
import app.sleeper.core.local
import app.sleeper.design.LocalPlatform
import app.sleeper.night.NightHub
import app.sleeper.phone.AndroidPlatform
import app.sleeper.screens.Sunrise
import app.sleeper.screens.SunriseUi
import kotlinx.coroutines.delay
import java.time.LocalDateTime

/** The sunrise over a locked phone. */
class WakeActivity : ComponentActivity() {
    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        enableEdgeToEdge(androidx.activity.SystemBarStyle.dark(0), androidx.activity.SystemBarStyle.dark(0))
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val platform = AndroidPlatform(this)
        setContent {
            CompositionLocalProvider(LocalPlatform provides platform) {
                BackHandler { }
                WakeScreen(::brightness, { finish() }) {
                    val km = getSystemService(KeyguardManager::class.java)
                    val open = { startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); finish() }
                    if (km.isKeyguardLocked) km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                        override fun onDismissSucceeded() = open()
                        override fun onDismissCancelled() = finish()
                        override fun onDismissError() = finish()
                    }) else open()
                }
            }
        }
    }

    override fun onResume() { super.onResume(); WakeHub.showing = true }
    override fun onPause() { super.onPause(); WakeHub.showing = false }

    private fun brightness(v: Float) { window.attributes = window.attributes.apply { screenBrightness = v } }
}

/** Shared by the lock-screen sunrise and the app itself, so the morning looks the same from either. */
@Composable
fun WakeScreen(brightness: (Float) -> Unit, onDark: () -> Unit, onUp: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val state by WakeHub.state.collectAsStateWithLifecycle()
    val now by produceState(LocalDateTime.now()) { while (true) { value = LocalDateTime.now(); delay(500) } }
    var last by remember { mutableStateOf(state) }
    if (state != null) last = state
    val w = last ?: Waking(0f, false)
    // The status bar turns dark once the sky is brighter than it is.
    val window = androidx.activity.compose.LocalActivity.current?.window
    val bright = w.light > 0.55f && w.snoozedUntil == null
    DisposableEffect(window, bright) {
        val bars = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        fun ink(dark: Boolean) { bars?.isAppearanceLightStatusBars = dark; bars?.isAppearanceLightNavigationBars = dark }
        ink(bright); onDispose { ink(false) }
    }
    LaunchedEffect(w.light, w.ringing) { brightness(if (w.ringing) 1f else (0.01f + w.light * w.light * 0.99f).coerceIn(0.01f, 1f)) }
    LaunchedEffect(state) {
        if (state == null) { delay(600); if (WakeHub.state.value == null) onDark() }
        else if (state?.snoozedUntil != null) { delay(6000); onDark() }
    }
    Sunrise(SunriseUi(now, w.light, w.ringing, w.name, w.snooze, w.snoozedUntil?.local()), { RingService.start(context, RingService.SNOOZE) }) {
        NightHub.finish(context, byAlarm = w.ringing || w.snoozedUntil != null)
        onUp()
        RingService.start(context, RingService.STOP)
    }
}
