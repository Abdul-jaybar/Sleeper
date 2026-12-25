package app.sleeper.phone

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.sleeper.core.Mode
import app.sleeper.screens.Check

/** What has to be true on this phone for the alarm to ring and the film to run all night. */
object Checks {
    fun has(c: Context, permission: String) = ContextCompat.checkSelfPermission(c, permission) == PackageManager.PERMISSION_GRANTED
    fun camera(c: Context) = has(c, Manifest.permission.CAMERA)
    fun mic(c: Context) = has(c, Manifest.permission.RECORD_AUDIO)
    fun silence(c: Context) = c.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted
    private fun exact(c: Context) = Build.VERSION.SDK_INT < 31 || c.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
    private fun overLock(c: Context) = Build.VERSION.SDK_INT < 34 || c.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
    private fun unrestricted(c: Context) = c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName)

    fun all(c: Context, s: app.sleeper.core.Settings): List<Check> = buildList {
        val notes = NotificationManagerCompat.from(c).areNotificationsEnabled()
        add(Check("Alarm", if (notes) "Can appear when it rings" else "Notifications are off, so the alarm can't show itself", notes, "Allow", "notes"))
        add(exact(c).let { Check("On time", if (it) "Allowed to ring at the exact minute" else "Android may ring late without this", it, "Allow", "exact") })
        add(overLock(c).let { Check("Over the lock screen", if (it) "The sunrise can open by itself" else "The sunrise can't open while locked", it, "Allow", "lock") })
        add(unrestricted(c).let { Check("All night", if (it) "Android won't put Sleeper to sleep" else "Android may stop filming to save power", it, "Allow", "battery") })
        if (s.mode == Mode.Film) add(camera(c).let { Check("Camera", if (it) "Ready to film" else "Needed for the timelapse", it, "Allow", "camera") })
        if (s.listen) add(mic(c).let { Check("Microphone", if (it) "Ready to listen for snoring" else "Needed to hear snoring", it, "Allow", "mic") })
        if (s.mode == Mode.Film && Store.ready) (Store.freeBytes() > 500_000_000).let { add(Check("Space", if (it) "Enough room for tonight" else "Less than half a gigabyte free", it, "Open", "space")) }
    }

    /** The settings page that fixes [id], or null when it is an ordinary permission request. */
    @SuppressLint("BatteryLife", "InlinedApi")
    fun fix(c: Context, id: String): Intent? {
        val me = Uri.parse("package:" + c.packageName)
        return when (id) {
            "exact" -> Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, me)
            "lock" -> Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, me)
            "battery" -> Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, me)
            "notes" -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName)
            "silence" -> Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
            "space" -> Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
            "app" -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, me)
            else -> null
        }
    }
}
