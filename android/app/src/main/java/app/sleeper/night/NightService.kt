package app.sleeper.night

import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.AtomicFile
import android.util.Log
import android.view.OrientationEventListener
import android.view.Surface
import androidx.camera.core.ImageProxy
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.edit
import app.sleeper.MainActivity
import app.sleeper.R
import app.sleeper.SleeperApp
import app.sleeper.core.Fmt
import app.sleeper.core.Mode
import app.sleeper.core.Night
import app.sleeper.core.NightSound
import app.sleeper.core.SoundClip
import app.sleeper.core.Woke
import app.sleeper.core.local
import app.sleeper.phone.Checks
import app.sleeper.phone.Power
import app.sleeper.phone.Store
import app.sleeper.wake.Alarms
import app.sleeper.wake.RingService
import app.sleeper.wake.WakeHub
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.max

/**
 * Runs the night: films, listens, keeps count, and stays out of the way of heat and an empty battery.
 * Everything it learns is written down every minute, so a night survives the app being closed.
 */
class NightService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val disk = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private var lock: PowerManager.WakeLock? = null
    private var stopPower: (() -> Unit)? = null
    private var power = Power(true, 100, 25f)
    private var ears: Ears? = null
    private var reel: Reel? = null
    private var lull: MediaPlayer? = null
    private var jobs = ArrayList<Job>()
    private var tilt: OrientationEventListener? = null
    private val developer = Developer()

    private val movement = ArrayList<Float>()
    private val noise = ArrayList<Float>()
    private val snore = ArrayList<Int>()
    @Volatile private var minuteMove = 0f
    @Volatile private var filming = false
    @Volatile private var asked = 0L
    private var gap = ""
    private var ending = false

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        when (i?.action) {
            BEGIN -> begin()
            END, END_ALARM -> end(i.action == END_ALARM)
            // Android closed us and brought us back empty-handed. Keep what the night already has.
            else -> { foreground(null); scope.launch { withContext(disk) { rescue(this@NightService) }; stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() } }
        }
        return START_STICKY
    }

    private fun begin() {
        val n = NightHub.live.value ?: run { foreground(null); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); return }
        if (!foreground(n)) { NightHub.live.value = n.copy(trouble = "Android wouldn't let Sleeper film tonight."); gap = "Android refused the camera, so only the hours were kept." }
        lock = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "sleeper:night").apply { setReferenceCounted(false); acquire(16 * 3_600_000L) }
        val s = n.settings
        val folder = Store.folder(n.id)
        stopPower = Power.watch(this) { power = it }
        if (s.silence && Checks.silence(this)) Silence.on(this)
        if (s.nightSound != NightSound.Off && !n.test) lullaby(s.nightSound, s.nightSoundMinutes)

        if (s.listen && Checks.mic(this)) ears = Ears(this, folder, s.keepClips) { h ->
            scope.launch { noise += h.loud; if (h.snoring) snore += noise.size - 1 }
        }.also { it.start() }

        if (s.mode == Mode.Film && Checks.camera(this) && gap.isEmpty()) {
            Eye.turn = Surface.ROTATION_0
            watchTilt()
            reel = Reel(folder)
            jobs += scope.launch { film(n) }
        }
        jobs += scope.launch { count(n) }
    }

    /** One frame every so often, for a film of about half a minute however long the night is. */
    private suspend fun film(n: Live) {
        val planned = if (n.ringAt > 0) n.ringAt - n.start else 8 * 3_600_000L
        val every = if (n.test) 500L else (planned / 900).coerceIn(4_000, 40_000)
        delay(if (n.test) 1_000 else 9_000)
        var next = System.currentTimeMillis()
        var misses = 0
        while (scope.isActive) {
            val stop = when {
                power.percent <= 12 && !power.charging -> "to save your battery"
                power.celsius >= 44f -> "because the phone got hot"
                Store.freeBytes() < 200_000_000 -> "because the phone is full"
                else -> null
            }
            if (stop != null) {
                Eye.film(this, null)
                if (gap.isEmpty()) { gap = "Filming stopped at ${Fmt.time(System.currentTimeMillis().local())} $stop."; NightHub.live.value = NightHub.live.value?.copy(trouble = gap) }
                if (!stop.contains("hot")) return
                delay(120_000)
                if (power.celsius < 40f) { gap = ""; NightHub.live.value = NightHub.live.value?.copy(trouble = null) }
                continue
            }
            // Warm, or on battery: take fewer frames and let the camera sleep in between.
            val warm = power.celsius >= 39f
            val gentle = !n.test && (warm || !power.charging)
            developer.reset(); filming = true; asked = System.currentTimeMillis()
            Eye.film(this, taker)
            val until = asked + 15_000
            while (filming && System.currentTimeMillis() < until) delay(40)
            if (filming) {
                filming = false
                if (++misses % 5 == 0) { Eye.film(this, null); delay(2_000) }
                if (misses == 20 && gap.isEmpty()) gap = "The camera was busy for part of the night."
            } else misses = 0
            if (gentle && every > 8_000) Eye.film(this, null)
            next = max(next + if (warm) every * 2 else every, System.currentTimeMillis() + 30)
            delay(next - System.currentTimeMillis())
        }
    }

    private val taker: (ImageProxy) -> Unit = { img ->
        // Give the exposure a moment to settle when the camera has only just opened.
        if (!filming || System.currentTimeMillis() - asked < settle) img.close()
        else developer.add(img)?.let { shot ->
            filming = false; settle = 0
            minuteMove = max(minuteMove, shot.movement)
            scope.launch(disk) {
                runCatching { reel?.add(shot) }.onFailure { Log.e("Sleeper", "frame lost", it) }
                NightHub.live.value = NightHub.live.value?.copy(frames = reel?.frames ?: 0)
            }
        }
    }
    @Volatile private var settle = 900L

    /** Follows the phone being stood up or laid on its side, until the first frame fixes the shape. */
    private fun watchTilt() {
        tilt = object : OrientationEventListener(this) {
            override fun onOrientationChanged(d: Int) {
                if (d == ORIENTATION_UNKNOWN) return
                val r = when (d) { in 60..120 -> Surface.ROTATION_270; in 150..210 -> Surface.ROTATION_180; in 240..300 -> Surface.ROTATION_90; in 330..359, in 0..30 -> Surface.ROTATION_0; else -> return }
                if (r != Eye.turn) { Eye.turn = r; settle = 900; Eye.film(this@NightService, null) }
            }
        }.apply { if (canDetectOrientation()) enable() }
    }

    /** Every minute: note the minute, write it down, and see whether it is time to wake early. */
    private suspend fun count(n: Live) {
        val film = n.settings.mode == Mode.Film
        val minute = if (n.test) 2_000L else 60_000L
        while (scope.isActive) {
            delay(minute)
            if (film && reel != null) { movement += minuteMove }
            val stirring = max(minuteMove, noise.lastOrNull()?.times(0.7f) ?: 0f)
            minuteMove = 0f
            withContext(disk) { runCatching { note(n) } }
            val s = n.settings
            if (s.early > 0 && n.ringAt > 0 && !n.test && WakeHub.state.value?.ringing != true && NightHub.snoozes == 0) {
                val left = n.ringAt - System.currentTimeMillis()
                if (left in 1..s.early * 60_000L && stirring > 0.35f) { early = true; Alarms.plan(this)?.let { Alarms.set(this, it.copy(ringAt = System.currentTimeMillis() + 500, sunriseAt = it.sunriseAt)) }; RingService.start(this, Alarms.ACTION_RING) }
            }
        }
    }
    private var early = false

    private fun draft(n: Live, end: Long, woke: Woke) = Night(
        n.id, n.start, end, n.settings.mode, if (n.test) "" else habit(n.start), "", movement.toList(), noise.toList(), snore.toList(), ears?.clips?.toList().orEmpty(),
        snoozes = NightHub.snoozes, woke = woke, test = n.test, gap = gap,
    )

    /** The same tag as the last night that started on the same kind of evening. */
    private fun habit(start: Long): String {
        val d = start.local().dayOfWeek.value
        return Store.nights.value.firstOrNull { !it.test && it.tag.isNotBlank() && it.startAt.dayOfWeek.value == d }?.tag ?: ""
    }

    private fun note(n: Live) {
        val f = AtomicFile(File(Store.folder(n.id), DRAFT)); val o = f.startWrite()
        o.write(Store.json(draft(n, System.currentTimeMillis(), Woke.Self)).toString().toByteArray()); f.finishWrite(o)
    }

    private fun lullaby(sound: NightSound, minutes: Int) {
        val res = when (sound) { NightSound.Rain -> R.raw.rain; NightSound.Ocean -> R.raw.ocean; else -> R.raw.brown }
        lull = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                setDataSource(this@NightService, android.net.Uri.parse("android.resource://$packageName/$res")); isLooping = true; prepare(); start()
            }
        }.getOrNull()
        jobs += scope.launch {
            delay(minutes * 60_000L)
            for (i in 100 downTo 0) { runCatching { lull?.setVolume(i / 100f, i / 100f) }; delay(600) }
            hush()
        }
    }
    private fun hush() { runCatching { lull?.stop() }; lull?.release(); lull = null }

    private fun end(byAlarm: Boolean) {
        val n = NightHub.live.value
        if (n == null || ending) { if (n == null) { NightHub.saving.value = false; stopSelf() }; return }
        ending = true
        val at = System.currentTimeMillis()
        jobs.forEach { it.cancel() }; filming = false
        Eye.film(this, null); hush(); tilt?.disable(); Silence.off(this)
        scope.launch {
            val folder = Store.folder(n.id)
            val night = withContext(disk) {
                ears?.stop()
                val d = draft(n, at, when { !byAlarm -> Woke.Self; early -> Woke.Early; else -> Woke.Alarm })
                val frames = runCatching { reel?.finish(File(folder, "film.mp4"), File(folder, "cover.jpg")) ?: 0 }.onFailure { Log.e("Sleeper", "film lost", it) }.getOrDefault(0)
                val out = d.copy(video = "film.mp4".takeIf { frames > 0 }, cover = "cover.jpg".takeIf { File(folder, "cover.jpg").exists() }, frames = frames,
                    gap = d.gap.ifBlank { if (n.settings.mode == Mode.Film && frames == 0) "The camera didn't give Sleeper any pictures, so there's no film." else "" })
                Store.save(out); File(folder, DRAFT).delete()
                out
            }
            NightHub.live.value = null; NightHub.done.value = night; NightHub.saving.value = false
            ServiceCompat.stopForeground(this@NightService, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    override fun onDestroy() {
        tilt?.disable(); stopPower?.invoke(); hush(); lock?.release(); scope.cancel(); disk.close()
        super.onDestroy()
    }

    private fun foreground(n: Live?): Boolean {
        val open = PendingIntent.getActivity(this, 5, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
        val text = when { n == null -> "Putting your night away"; n.ringAt > 0 -> "Alarm at ${Fmt.time(n.ringAt.local())}"; else -> "No alarm set" }
        val note = NotificationCompat.Builder(this, SleeperApp.NIGHT).setSmallIcon(R.drawable.ic_notification).setContentTitle(if (n?.settings?.mode == Mode.Film) "Filming your night" else "Counting your night")
            .setContentText(text).setColor(0xFFFF6B3D.toInt()).setOngoing(true).setSilent(true).setContentIntent(open).setCategory(NotificationCompat.CATEGORY_SERVICE)
            .apply { if (n != null) { setWhen(n.start); setUsesChronometer(true); setShowWhen(true) } }.build()
        var type = 0
        if (Build.VERSION.SDK_INT >= 30 && n != null) {
            if (n.settings.mode == Mode.Film && Checks.camera(this)) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
            if (n.settings.listen && Checks.mic(this)) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        }
        if (type == 0 && Build.VERSION.SDK_INT >= 34) type = ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        return try { ServiceCompat.startForeground(this, 10, note, type); true } catch (e: Exception) {
            Log.e("Sleeper", "foreground refused", e)
            runCatching { ServiceCompat.startForeground(this, 10, note, if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0) }
            false
        }
    }

    companion object {
        const val BEGIN = "begin"; const val END = "end"; const val END_ALARM = "end-alarm"
        private const val DRAFT = "draft.json"

        /** Finishes nights that were cut short by a crash, a restart or an empty battery. Not on the main thread. */
        fun rescue(c: Context): Night? {
            var last: Night? = null
            File(c.filesDir, "nights").listFiles().orEmpty().filter { File(it, DRAFT).exists() && it.name != NightHub.live.value?.id }.forEach { dir ->
                runCatching {
                    val d = Store.readNight(JSONObject(String(AtomicFile(File(dir, DRAFT)).readFully())))
                    val frames = runCatching { Reel(dir).finish(File(dir, "film.mp4"), File(dir, "cover.jpg")) }.getOrDefault(0)
                    val clips = dir.listFiles().orEmpty().filter { it.name.endsWith(".wav") }.map { f -> d.clips.firstOrNull { it.file == f.name } ?: SoundClip(f.name, f.lastModified(), "Noise", 8f) }
                    val n = d.copy(video = "film.mp4".takeIf { frames > 0 }, cover = "cover.jpg".takeIf { File(dir, "cover.jpg").exists() }, frames = frames, clips = clips, gap = "The phone closed Sleeper at ${Fmt.time(d.endAt)}. This is what it had by then.")
                    Store.save(n); last = n
                }.onFailure { Log.e("Sleeper", "could not rescue ${dir.name}", it) }
                File(dir, DRAFT).delete()
            }
            if (NightHub.live.value == null) Silence.off(c)
            return last
        }
    }
}

/** Do Not Disturb for the night. Remembers what it changed, so it is always put back. */
object Silence {
    private fun prefs(c: Context) = c.getSharedPreferences("silence", Context.MODE_PRIVATE)
    fun on(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java)
        val was = nm.currentInterruptionFilter
        if (was != NotificationManager.INTERRUPTION_FILTER_ALL) return
        prefs(c).edit(commit = true) { putInt("was", was) }
        runCatching { nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALARMS) }
    }
    fun off(c: Context) {
        val was = prefs(c).getInt("was", 0); if (was == 0) return
        val nm = c.getSystemService(NotificationManager::class.java)
        if (nm.isNotificationPolicyAccessGranted) runCatching { nm.setInterruptionFilter(was) }
        prefs(c).edit { clear() }
    }
}
