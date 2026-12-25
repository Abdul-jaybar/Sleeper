package app.sleeper.wake

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.sleeper.R
import app.sleeper.SleeperApp
import app.sleeper.core.Fmt
import app.sleeper.core.WakeSound
import app.sleeper.core.local
import app.sleeper.night.NightHub
import app.sleeper.phone.Checks
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Where the morning has got to. Null when there is no sunrise and nothing is ringing. */
data class Waking(val light: Float, val ringing: Boolean, val snoozedUntil: Long? = null, val name: String = "", val snooze: Int = 9)

object WakeHub {
    internal val flow = MutableStateFlow<Waking?>(null)
    val state: StateFlow<Waking?> = flow
    /** The sunrise is already in front of them, so Android's banner would only cover it. */
    @Volatile var showing = false
}

/** First light, then the alarm. Runs on its own, with or without the rest of the app. */
class RingService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var player: MediaPlayer? = null
    private var dawn: Job? = null
    private var swell: Job? = null
    private var lock: PowerManager.WakeLock? = null
    private var volumeWas = -1
    private lateinit var audio: AudioManager

    override fun onBind(i: Intent?): IBinder? = null
    override fun onCreate() {
        super.onCreate()
        audio = getSystemService(AudioManager::class.java)
        lock = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "sleeper:wake").apply { setReferenceCounted(false); acquire(2 * 3_600_000L) }
    }

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        val p = Alarms.plan(this)
        val action = i?.action ?: Alarms.ACTION_RING
        // Android insists on a notification straight away, even if there turns out to be nothing to do.
        foreground(p, action != Alarms.ACTION_LIGHT)
        when {
            action == STOP || p == null -> finish()
            action == SNOOZE -> snooze(p, false)
            action == Alarms.ACTION_LIGHT -> light(p)
            else -> ring(p)
        }
        return START_NOT_STICKY
    }

    private fun light(p: Plan) {
        if (WakeHub.state.value?.ringing == true) return
        show()
        dawn?.cancel()
        dawn = scope.launch {
            while (isActive) {
                val now = System.currentTimeMillis()
                if (now >= p.ringAt) { ring(p); break }
                WakeHub.flow.value = Waking(((now - p.sunriseAt).toFloat() / (p.ringAt - p.sunriseAt)).coerceIn(0f, 1f) * 0.94f, false, null, p.name, p.snooze)
                delay(if (p.test) 250 else 1500)
            }
        }
    }

    private fun ring(p: Plan) {
        if (player != null) return
        dawn?.cancel()
        WakeHub.flow.value = Waking(1f, true, null, p.name, p.snooze)
        foreground(p, true)
        show()
        play(p)
        swell = scope.launch {
            val from = System.currentTimeMillis()
            while (isActive) {
                val t = ((System.currentTimeMillis() - from) / (p.swell * 1000f)).coerceIn(0f, 1f)
                val gain = 0.04f + 0.96f * t * t
                runCatching { player?.setVolume(gain, gain) }
                if (p.vibrate && (t > 0.5f || p.sound == WakeSound.Klaxon)) vibrate(t)
                delay(if (t < 1f) 1000 else 2000)
                // Nobody there: rest, then try again, three times.
                if (System.currentTimeMillis() - from > 10 * 60_000L) { if (p.unattended < 3) snooze(p.copy(unattended = p.unattended + 1, snooze = 5), true) else finish(); break }
            }
        }
    }

    private fun play(p: Plan) {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)
        if (volumeWas < 0) volumeWas = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        runCatching { audio.setStreamVolume(AudioManager.STREAM_ALARM, (max * p.volume).roundToInt().coerceIn(1, max), 0) }
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        fun start(uri: Uri) = MediaPlayer().apply { setAudioAttributes(attrs); setDataSource(this@RingService, uri); isLooping = true; setVolume(0.04f, 0.04f); prepare(); start() }
        player = runCatching { start(uri(this, p.sound)) }.onFailure { Log.e("Sleeper", "wake sound failed", it) }
            .recoverCatching { start(android.provider.Settings.System.DEFAULT_ALARM_ALERT_URI) }.getOrNull()
    }

    private fun vibrate(t: Float) {
        val v = if (Build.VERSION.SDK_INT >= 31) getSystemService(VibratorManager::class.java).defaultVibrator else @Suppress("DEPRECATION") getSystemService(Vibrator::class.java)
        val a = (80 + 175 * t).toInt().coerceAtMost(255)
        val e = if (v.hasAmplitudeControl()) VibrationEffect.createWaveform(longArrayOf(0, 70, 120, 110), intArrayOf(0, a / 2, 0, a), -1) else VibrationEffect.createWaveform(longArrayOf(0, 90, 120, 160), -1)
        if (Build.VERSION.SDK_INT >= 33) v.vibrate(e, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        else @Suppress("DEPRECATION") v.vibrate(e, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
    }

    private fun quiet() {
        swell?.cancel(); swell = null
        runCatching { player?.stop() }; player?.release(); player = null
        if (volumeWas >= 0) { runCatching { audio.setStreamVolume(AudioManager.STREAM_ALARM, volumeWas, 0) }; volumeWas = -1 }
    }

    private fun snooze(p: Plan, unattended: Boolean) {
        quiet()
        val minutes = if (p.test) 0 else p.snooze
        val at = System.currentTimeMillis() + if (p.test) 10_000L else minutes * 60_000L
        Alarms.set(this, p.copy(ringAt = at, sunriseAt = at, snooze = Alarms.plan(this)?.snooze ?: p.snooze, unattended = if (unattended) p.unattended else 0))
        if (!unattended) NightHub.snoozed()
        WakeHub.flow.value = Waking(0.62f, false, at, p.name, p.snooze)
        // The alarm is Android's again. Keep the screen for a few seconds, then let the room go dark.
        val n = notification("Snoozed", "Ringing again at ${Fmt.time(at.local())}", null)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        if (Build.VERSION.SDK_INT < 33 || Checks.has(this, android.Manifest.permission.POST_NOTIFICATIONS)) getSystemService(android.app.NotificationManager::class.java).notify(SNOOZE_ID, n)
        stopSelf()
    }

    private fun finish() {
        quiet(); dawn?.cancel()
        Alarms.clear(this)
        WakeHub.flow.value = null
        NotificationManagerCompat.from(this).cancel(SNOOZE_ID)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() { quiet(); scope.cancel(); lock?.release(); super.onDestroy() }

    /** Opens the sunrise when Android lets us; the full-screen notification does it when it doesn't. */
    private fun show() {
        if (!NightHub.onScreen) runCatching { startActivity(Intent(this, WakeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    /** Snoozed, or already on screen: stay in the shade. */
    private fun hushed(open: PendingIntent?) = open == null || NightHub.onScreen || WakeHub.showing

    private fun foreground(p: Plan?, ringing: Boolean) {
        NotificationManagerCompat.from(this).cancel(SNOOZE_ID)
        val open = PendingIntent.getActivity(this, 3, Intent(this, WakeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = notification(if (ringing) "Time to get up" else "First light", p?.let { if (ringing) Fmt.time(System.currentTimeMillis().local()) else "Alarm at ${Fmt.time(it.ringAt.local())}" } ?: "", open, ringing && p != null)
        ServiceCompat.startForeground(this, RING_ID, n, if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0)
    }

    private fun notification(title: String, text: String, open: PendingIntent?, actions: Boolean = false): Notification =
        NotificationCompat.Builder(this, if (hushed(open)) SleeperApp.NIGHT else SleeperApp.WAKE).setSmallIcon(R.drawable.ic_notification).setContentTitle(title).setContentText(text).setColor(0xFFFF6B3D.toInt())
            .setCategory(NotificationCompat.CATEGORY_ALARM).setPriority(if (hushed(open)) NotificationCompat.PRIORITY_LOW else NotificationCompat.PRIORITY_MAX).setVisibility(NotificationCompat.VISIBILITY_PUBLIC).setOngoing(open != null).setShowWhen(false)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .apply { if (open != null) { setContentIntent(open); if (!hushed(open)) setFullScreenIntent(open, true) }; if (actions) addAction(0, "Snooze", PendingIntent.getService(this@RingService, 4, Intent(this@RingService, RingService::class.java).setAction(SNOOZE), PendingIntent.FLAG_IMMUTABLE)) }
            .build()

    companion object {
        private const val RING_ID = 20
        private const val SNOOZE_ID = 21
        const val STOP = "app.sleeper.STOP"
        const val SNOOZE = "app.sleeper.SNOOZE"

        fun uri(c: Context, s: WakeSound): Uri = Uri.parse("android.resource://${c.packageName}/" + when (s) { WakeSound.FirstLight -> R.raw.first_light; WakeSound.Harbour -> R.raw.harbour; WakeSound.Birds -> R.raw.birds; WakeSound.Klaxon -> R.raw.klaxon })
        fun start(c: Context, action: String) = ContextCompat.startForegroundService(c, Intent(c, RingService::class.java).setAction(action))
    }
}
