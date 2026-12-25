package app.sleeper.phone

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.core.content.ContextCompat

data class Power(val charging: Boolean, val percent: Int, val celsius: Float) {
    companion object {
        fun of(i: Intent?): Power {
            if (i == null) return Power(true, 100, 25f)
            val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 100); val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            return Power(i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0, level * 100 / scale, i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 250) / 10f)
        }
        fun now(c: Context): Power = of(ContextCompat.registerReceiver(c, null, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED))
        fun watch(c: Context, on: (Power) -> Unit): () -> Unit {
            val r = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) = on(of(i)) }
            of(ContextCompat.registerReceiver(c, r, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)).let(on)
            return { runCatching { c.unregisterReceiver(r) } }
        }
    }
}
