package app.sleeper.night

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import app.sleeper.core.Night
import app.sleeper.core.Settings
import app.sleeper.core.millis
import app.sleeper.screens.untilWake
import app.sleeper.wake.Alarms
import app.sleeper.wake.RingService
import app.sleeper.wake.WakeHub
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.LocalDateTime

/** A night while it is happening. */
data class Live(val id: String, val start: Long, val ringAt: Long, val settings: Settings, val test: Boolean, val frames: Int = 0, val trouble: String? = null)

/** The door between the screens and the night service. */
object NightHub {
    internal val live = MutableStateFlow<Live?>(null)
    internal val done = MutableStateFlow<Night?>(null)
    internal val saving = MutableStateFlow(false)
    /** The night in progress, if there is one. */
    val now: StateFlow<Live?> = live
    /** A night that has just ended and is waiting to be looked at. */
    val finished: StateFlow<Night?> = done
    val developing: StateFlow<Boolean> = saving
    /** The app itself is in front, so it can show the sunrise without help. */
    @Volatile var onScreen = false
    @Volatile internal var snoozes = 0
    fun snoozed() { snoozes++ }

    /** Starts a night and hands the alarm to Android. Returns false if the service was refused. */
    fun start(c: Context, s: Settings, test: Boolean = false): Boolean {
        if (live.value != null) return true
        val now = System.currentTimeMillis()
        val ringAt = when { test -> now + TEST; s.alarmOn -> now + untilWake(LocalDateTime.now(), s) * 60_000L - now % 60_000; else -> 0L }
        snoozes = 0
        live.value = Live("n$now", now, ringAt, s, test)
        return try {
            ContextCompat.startForegroundService(c, Intent(c, NightService::class.java).setAction(NightService.BEGIN))
            if (ringAt > 0) Alarms.arm(c, ringAt, s, if (test) 15_000 else s.sunrise * 60_000L, test) else Alarms.clear(c)
            true
        } catch (e: Exception) { Log.e("Sleeper", "night refused", e); live.value = null; false }
    }

    fun finish(c: Context, byAlarm: Boolean = false) {
        if (!byAlarm) { Alarms.clear(c); if (WakeHub.state.value != null) RingService.start(c, RingService.STOP) }
        if (live.value == null) return
        saving.value = true
        c.startService(Intent(c, NightService::class.java).setAction(if (byAlarm) NightService.END_ALARM else NightService.END))
    }

    fun seen() { done.value = null }

    const val TEST = 60_000L
}
