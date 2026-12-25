package app.sleeper.night

import androidx.camera.core.ImageProxy
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** One finished frame, upright, as planar YUV (I420). */
class Shot(val width: Int, val height: Int, val data: ByteArray, val brightness: Float, val movement: Float)

/**
 * Turns a dark room into something you can see. When the picture is dim it adds several exposures
 * together before brightening them, which lifts you out of the noise instead of lifting the noise.
 */
class Developer {
    private var y = IntArray(0); private var u = IntArray(0); private var v = IntArray(0)
    private var sw = 0; private var sh = 0
    private var added = 0; private var need = 1
    private var gain = 1f
    private var grid: FloatArray? = null
    private var calm = 0.02f
    private var outW = 0; private var outH = 0
    private var rowBuf = ByteArray(0)

    fun reset() { added = 0 }

    /** Feed frames until it answers with a finished one. Always closes [img]. */
    fun add(img: ImageProxy): Shot? = img.use {
        if (img.width != sw || img.height != sh) { sw = img.width; sh = img.height; y = IntArray(sw * sh); u = IntArray(sw / 2 * (sh / 2)); v = IntArray(u.size); added = 0; grid = null }
        if (added == 0) { y.fill(0); u.fill(0); v.fill(0) }
        plane(img.planes[0].buffer, img.planes[0].rowStride, img.planes[0].pixelStride, sw, sh, y)
        plane(img.planes[1].buffer, img.planes[1].rowStride, img.planes[1].pixelStride, sw / 2, sh / 2, u)
        plane(img.planes[2].buffer, img.planes[2].rowStride, img.planes[2].pixelStride, sw / 2, sh / 2, v)
        added++
        if (added == 1) need = exposures(mean())
        if (added < need) return null
        val shot = develop(img.imageInfo.rotationDegrees)
        added = 0
        shot
    }

    private fun plane(b: ByteBuffer, row: Int, step: Int, w: Int, h: Int, into: IntArray) {
        if (rowBuf.size < row) rowBuf = ByteArray(row)
        b.rewind()
        for (r in 0 until h) {
            b.position(r * row)
            val n = min(row, b.remaining()); b.get(rowBuf, 0, n)
            var i = r * w; var x = 0
            while (x < w) { into[i] += rowBuf[x * step].toInt() and 0xFF; i++; x++ }
        }
    }

    private fun mean(): Float { var s = 0L; var n = 0; var i = 0; while (i < y.size) { s += y[i]; n++; i += 97 }; return s / n.toFloat() / added }

    private fun develop(rotation: Int): Shot {
        val bright = mean()
        val black = floor() * 0.7f
        val want = if (bright - black < TARGET) min(TARGET / max(0.5f, bright - black), 2f * sqrt(need.toFloat())).coerceAtLeast(1f) else 1f
        gain = if (gain == 1f && want > 1.5f) want else gain + (want - gain) * 0.35f
        val lift = gain; val base = if (lift > 1.05f) black else 0f

        // First frame decides the shape of the film; later ones are cropped to it.
        val across = rotation % 180 != 0
        val uw = if (across) sh else sw; val uh = if (across) sw else sh
        if (outW == 0) { if (uh >= uw) { outW = 720; outH = 1280 } else { outW = 1280; outH = 720 } }
        val scale = max(outW / uw.toFloat(), outH / uh.toFloat())
        val ox = (uw - outW / scale) / 2; val oy = (uh - outH / scale) / 2

        val out = ByteArray(outW * outH * 3 / 2)
        val curve = ByteArray(1024) { i -> tone((i / 4f - base) * lift) }
        val quarter = 4f / added
        walk(outW, outH, sw, sh, ox, oy, scale, rotation) { o, s -> out[o] = curve[(y[s.coerceIn(0, y.size - 1)] * quarter).toInt().coerceAtMost(1023)] }
        val size = outW * outH; val chroma = min(lift, 1.9f); val one = 1f / added
        walk(outW / 2, outH / 2, sw / 2, sh / 2, ox / 2, oy / 2, scale, rotation) { o, s ->
            val i = s.coerceIn(0, u.size - 1)
            out[size + o] = (128.5f + (u[i] * one - 128) * chroma).toInt().coerceIn(0, 255).toByte()
            out[size + size / 4 + o] = (128.5f + (v[i] * one - 128) * chroma).toInt().coerceIn(0, 255).toByte()
        }
        return Shot(outW, outH, out, bright, movement())
    }

    /** Where upright pixel ([px], [py]) sits in the sensor's own rows. */
    private fun source(px: Float, py: Float, w: Int, h: Int, rotation: Int): Int {
        val sx: Float; val sy: Float
        when (rotation) { 90 -> { sx = py; sy = h - 1 - px }; 180 -> { sx = w - 1 - px; sy = h - 1 - py }; 270 -> { sx = w - 1 - py; sy = px }; else -> { sx = px; sy = py } }
        return sy.toInt().coerceIn(0, h - 1) * w + sx.toInt().coerceIn(0, w - 1)
    }

    /** Visits every output pixel with its source. Unscaled rows are a single stride, which keeps old phones quick. */
    private inline fun walk(ow: Int, oh: Int, w: Int, h: Int, ox: Float, oy: Float, scale: Float, rotation: Int, put: (Int, Int) -> Unit) {
        val step = when (rotation) { 90 -> -w; 180 -> -1; 270 -> w; else -> 1 }
        for (r in 0 until oh) {
            val n = r * ow
            if (scale == 1f) { var s = source(ox, oy + r, w, h, rotation); for (c in 0 until ow) { put(n + c, s); s += step } }
            else for (c in 0 until ow) put(n + c, source(ox + c / scale, oy + r / scale, w, h, rotation))
        }
    }

    /** The darkest parts of the picture, ignoring stray pixels. */
    private fun floor(): Float {
        val h = IntArray(256); var n = 0; var i = 0
        while (i < y.size) { h[(y[i] / added).coerceIn(0, 255)]++; n++; i += 53 }
        var left = n / 50; for (b in 0..255) { left -= h[b]; if (left <= 0) return b.toFloat() }
        return 0f
    }

    /** How much changed since the last frame, wherever in the picture it happened, evened out for light. */
    private fun movement(): Float {
        val gw = 32; val gh = 18; val now = FloatArray(gw * gh); val cw = sw / gw; val ch = sh / gh
        for (gy in 0 until gh) for (gx in 0 until gw) {
            var s = 0L; var n = 0
            var py = gy * ch; while (py < (gy + 1) * ch) { var px = gx * cw; while (px < (gx + 1) * cw) { s += y[py * sw + px]; n++; px += 3 }; py += 3 }
            now[gy * gw + gx] = s / n.toFloat() / added
        }
        val avg = now.average().toFloat().coerceAtLeast(2f); for (i in now.indices) now[i] /= avg
        val was = grid; grid = now
        if (was == null || was.size != now.size) return 0f
        val diff = FloatArray(now.size) { abs(now[it] - was[it]) }.apply { sort() }
        val top = diff.copyOfRange(diff.size * 88 / 100, diff.size).average().toFloat()
        // Learn what "nothing moved" looks like in this room, slowly upward and quickly downward.
        calm = if (top < calm) calm + (top - calm) * 0.3f else calm + (min(top, calm * 2) - calm) * 0.03f
        return ((top - calm * 1.6f) / 0.28f).coerceIn(0f, 1f)
    }

    companion object {
        const val TARGET = 72f
        fun exposures(mean: Float) = when { mean < 12 -> 16; mean < 25 -> 10; mean < 45 -> 5; mean < 66 -> 2; else -> 1 }
        /** Straight until the highlights, then a soft shoulder so a bedside lamp doesn't burn out. */
        fun tone(v: Float): Byte = (if (v <= 190f) max(0f, v) else 190f + 62f * (1 - exp(-(v - 190f) / 62f))).toInt().coerceIn(0, 255).toByte()
    }
}
