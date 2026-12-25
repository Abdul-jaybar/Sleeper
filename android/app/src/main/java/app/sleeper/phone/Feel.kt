package app.sleeper.phone

import android.content.Context
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibrationEffect.Composition
import android.os.Vibrator
import android.os.VibratorManager
import androidx.annotation.RequiresApi
import app.sleeper.design.Haptics

/** Haptics built from the phone's own primitives where it has them, and from short pulses where it doesn't. */
class Feel(context: Context) : Haptics {
    private val v: Vibrator = if (Build.VERSION.SDK_INT >= 31) context.getSystemService(VibratorManager::class.java).defaultVibrator else @Suppress("DEPRECATION") context.getSystemService(Vibrator::class.java)
    private val rich = Build.VERSION.SDK_INT >= 31 && v.areAllPrimitivesSupported(Composition.PRIMITIVE_TICK, Composition.PRIMITIVE_CLICK, Composition.PRIMITIVE_THUD, Composition.PRIMITIVE_LOW_TICK, Composition.PRIMITIVE_SLOW_RISE)
    private val levels = v.hasAmplitudeControl()

    private fun play(e: VibrationEffect) {
        if (!v.hasVibrator() || (Store.ready && !Store.settings.value.haptics)) return
        if (Build.VERSION.SDK_INT >= 33) v.vibrate(e, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH)) else v.vibrate(e)
    }

    @RequiresApi(31) private fun compose(vararg steps: Triple<Int, Float, Int>) = play(VibrationEffect.startComposition().apply { steps.forEach { (p, s, d) -> addPrimitive(p, s, d) } }.compose())
    private fun pulse(ms: Long, amp: Int) = play(VibrationEffect.createOneShot(ms, if (levels) amp else VibrationEffect.DEFAULT_AMPLITUDE))
    private fun wave(times: LongArray, amps: IntArray) = play(if (levels) VibrationEffect.createWaveform(times, amps, -1) else VibrationEffect.createWaveform(times, -1))

    override fun tick() = if (rich) compose(Triple(Composition.PRIMITIVE_TICK, 0.55f, 0)) else pulse(8, 60)
    override fun press() = if (rich) compose(Triple(Composition.PRIMITIVE_CLICK, 0.9f, 0)) else pulse(18, 160)
    override fun thud() = if (rich) compose(Triple(Composition.PRIMITIVE_THUD, 0.8f, 0)) else pulse(38, 200)

    override fun exhale() =
        if (rich) compose(Triple(Composition.PRIMITIVE_THUD, 0.6f, 0), Triple(Composition.PRIMITIVE_LOW_TICK, 0.7f, 120), Triple(Composition.PRIMITIVE_LOW_TICK, 0.5f, 170), Triple(Composition.PRIMITIVE_LOW_TICK, 0.32f, 230), Triple(Composition.PRIMITIVE_LOW_TICK, 0.18f, 300))
        else wave(longArrayOf(0, 40, 140, 14, 190, 10, 250, 8), intArrayOf(0, 120, 0, 80, 0, 50, 0, 25))

    override fun build(at: Float) = if (rich) compose(Triple(Composition.PRIMITIVE_TICK, 0.2f + 0.8f * at.coerceIn(0f, 1f), 0)) else pulse(9, (40 + 190 * at.coerceIn(0f, 1f)).toInt())

    override fun success() =
        if (rich) compose(Triple(Composition.PRIMITIVE_CLICK, 0.7f, 0), Triple(Composition.PRIMITIVE_CLICK, 1f, 90)) else wave(longArrayOf(0, 18, 80, 28), intArrayOf(0, 140, 0, 230))

    /** Two parts sliding together: a rise, a stop, a settling. */
    override fun plug() =
        if (rich) compose(Triple(Composition.PRIMITIVE_SLOW_RISE, 0.5f, 0), Triple(Composition.PRIMITIVE_THUD, 1f, 0), Triple(Composition.PRIMITIVE_TICK, 0.5f, 110), Triple(Composition.PRIMITIVE_LOW_TICK, 0.3f, 110))
        else wave(longArrayOf(0, 60, 0, 60, 0, 45, 100, 12), intArrayOf(0, 40, 0, 90, 0, 255, 0, 60))
}
