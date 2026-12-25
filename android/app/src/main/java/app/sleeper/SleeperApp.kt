package app.sleeper

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.UserManager
import android.text.format.DateFormat
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import app.sleeper.core.Fmt
import app.sleeper.design.Type
import app.sleeper.phone.Store

class SleeperApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Type.serif = FontFamily(Font(R.font.caslon))
        Type.sans = FontFamily(Font(R.font.inter_regular, FontWeight.Normal), Font(R.font.inter_medium, FontWeight.Medium), Font(R.font.inter_semibold, FontWeight.SemiBold))
        Type.mono = FontFamily(Font(R.font.mono))
        Fmt.twentyFour = DateFormat.is24HourFormat(this)

        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(NIGHT, "Night in progress", NotificationManager.IMPORTANCE_LOW).apply { description = "Shown quietly while Sleeper films or listens"; setShowBadge(false) })
        nm.createNotificationChannel(NotificationChannel(WAKE, "Alarm", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Opens the sunrise and the alarm"; setSound(null, null); enableVibration(false); setBypassDnd(true); lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        })
        // After a restart the alarm can fire before the phone is unlocked; nights can't be read until it is.
        if (getSystemService(UserManager::class.java).isUserUnlocked) Store.open(this)
    }

    companion object {
        const val NIGHT = "night"
        const val WAKE = "wake"
    }
}

/** Storage the alarm can read before the first unlock after a restart. */
val Context.early: Context get() = createDeviceProtectedStorageContext()
