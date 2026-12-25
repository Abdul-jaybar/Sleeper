package app.sleeper.wake

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import app.sleeper.MainActivity
import app.sleeper.core.Settings
import app.sleeper.core.WakeSound
import app.sleeper.early

/** Everything the alarm needs, kept where it can be read before the phone's first unlock. */
data class Plan(
    val ringAt: Long, val sunriseAt: Long, val sound: WakeSound, val volume: Float, val vibrate: Boolean, val snooze: Int, val name: String,
    /** Seconds the sound takes to reach full volume. */
    val swell: Int = 40,
    val test: Boolean = false, val unattended: Int = 0,
)

/**
 * The alarm itself belongs to Android, not to this app: it is set with setAlarmClock, which rings on
 * time in deep sleep and with the app closed. The night service is only a second pair of hands.
 */
object Alarms {
    private const val RING = 1
    private const val LIGHT = 2
    const val ACTION_RING = "app.sleeper.RING"
    const val ACTION_LIGHT = "app.sleeper.LIGHT"

    private fun prefs(c: Context) = c.early.getSharedPreferences("alarm", Context.MODE_PRIVATE)

    fun plan(c: Context): Plan? = prefs(c).run {
        val at = getLong("ringAt", 0); if (at == 0L) return null
        Plan(at, getLong("sunriseAt", at), runCatching { WakeSound.valueOf(getString("sound", "")!!) }.getOrDefault(WakeSound.FirstLight), getFloat("volume", 0.8f), getBoolean("vibrate", true), getInt("snooze", 9), getString("name", "")!!, getInt("swell", 40), getBoolean("test", false), getInt("unattended", 0))
    }

    fun arm(c: Context, ringAt: Long, s: Settings, sunriseMillis: Long = s.sunrise * 60_000L, test: Boolean = false) =
        set(c, Plan(ringAt, ringAt - sunriseMillis, s.sound, s.volume, s.vibrate, s.snooze, s.name, if (test) 6 else if (s.sound == WakeSound.Klaxon) 10 else 40, test))

    fun set(c: Context, p: Plan) {
        prefs(c).edit(commit = true) {
            putLong("ringAt", p.ringAt); putLong("sunriseAt", p.sunriseAt); putString("sound", p.sound.name); putFloat("volume", p.volume); putBoolean("vibrate", p.vibrate)
            putInt("snooze", p.snooze); putString("name", p.name); putInt("swell", p.swell); putBoolean("test", p.test); putInt("unattended", p.unattended)
        }
        schedule(c, p)
    }

    @SuppressLint("MissingPermission")
    private fun schedule(c: Context, p: Plan) {
        val am = c.getSystemService(AlarmManager::class.java)
        val show = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        try {
            if (exact) am.setAlarmClock(AlarmManager.AlarmClockInfo(p.ringAt, show), fire(c, ACTION_RING, RING))
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, p.ringAt, fire(c, ACTION_RING, RING))
            if (p.sunriseAt < p.ringAt && p.sunriseAt > System.currentTimeMillis()) {
                if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, p.sunriseAt, fire(c, ACTION_LIGHT, LIGHT)) else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, p.sunriseAt, fire(c, ACTION_LIGHT, LIGHT))
            } else am.cancel(fire(c, ACTION_LIGHT, LIGHT))
        } catch (e: SecurityException) { Log.e("Sleeper", "exact alarm refused", e); am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, p.ringAt, fire(c, ACTION_RING, RING)) }
    }

    /** After a restart, an update or a change of clock. A missed alarm still rings if it is under an hour late. */
    fun restore(c: Context) {
        val p = plan(c) ?: return
        val late = System.currentTimeMillis() - p.ringAt
        when {
            late < 0 -> schedule(c, p)
            late < 3_600_000 -> RingService.start(c, ACTION_RING)
            else -> clear(c)
        }
    }

    fun clear(c: Context) {
        val am = c.getSystemService(AlarmManager::class.java)
        am.cancel(fire(c, ACTION_RING, RING)); am.cancel(fire(c, ACTION_LIGHT, LIGHT))
        prefs(c).edit(commit = true) { clear() }
    }

    private fun fire(c: Context, action: String, code: Int) =
        PendingIntent.getBroadcast(c, code, Intent(c, AlarmReceiver::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { if (Alarms.plan(c) != null) RingService.start(c, i.action ?: Alarms.ACTION_RING) }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) = Alarms.restore(c)
}
