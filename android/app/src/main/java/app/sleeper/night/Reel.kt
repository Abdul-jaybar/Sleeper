package app.sleeper.night

import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.util.Log
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer

/**
 * The film, written so that nothing can lose the whole night. Frames wait on disk until there are
 * [CHUNK] of them, are compressed in one short burst, and are appended to a plain H.264 file.
 * Turning that into an MP4 in the morning takes about a second, and works even after a crash.
 */
class Reel(private val folder: File) {
    private val pending = File(folder, "pending.yuv")
    private val stream = File(folder, "film.h264")
    private val index = File(folder, "film.idx")
    private val shape = File(folder, "film.shape")
    var width = 0; private set
    var height = 0; private set
    private var waiting = 0
    var frames = 0; private set
    private var brightest = 0f
    private var brightestAt = 0

    init {
        if (shape.exists()) shape.readText().split(" ").mapNotNull { it.toIntOrNull() }.let { if (it.size >= 2) { width = it[0]; height = it[1] } }
        if (width > 0) { waiting = (pending.length() / frameSize).toInt(); frames = samples().size + waiting }
    }

    private val frameSize get() = width * height * 3 / 2

    fun add(shot: Shot) {
        if (width == 0) { width = shot.width; height = shot.height; shape.writeText("$width $height") }
        FileOutputStream(pending, true).use { it.write(shot.data) }
        if (shot.brightness > brightest) { brightest = shot.brightness; brightestAt = frames }
        waiting++; frames++
        if (waiting >= CHUNK) flush()
    }

    /** Compresses whatever is waiting. */
    fun flush() {
        if (waiting == 0 || width == 0) return
        val ok = runCatching { encode() }.onFailure { Log.e("Sleeper", "encode failed", it) }.isSuccess
        if (ok || waiting > CHUNK * 4) { pending.delete(); if (!ok) frames -= waiting; waiting = 0 }
    }

    private fun encode() {
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, 6_000_000); setInteger(MediaFormat.KEY_FRAME_RATE, FPS); setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED); setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT601_NTSC); setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        val out = ArrayList<Pair<ByteArray, Boolean>>()
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); codec.start()
            RandomAccessFile(pending, "r").use { raf ->
                val frame = ByteArray(frameSize); val info = MediaCodec.BufferInfo()
                var fed = 0; var ended = false; var head = ByteArray(0); val until = System.currentTimeMillis() + 60_000
                while (!ended) {
                    check(System.currentTimeMillis() < until) { "encoder stalled" }
                    if (fed <= waiting) {
                        val i = codec.dequeueInputBuffer(10_000)
                        if (i >= 0) {
                            if (fed < waiting) {
                                raf.readFully(frame)
                                fill(codec.getInputImage(i)!!, frame)
                                codec.queueInputBuffer(i, 0, frameSize, fed * 1_000_000L / FPS, 0)
                            } else codec.queueInputBuffer(i, 0, 0, fed * 1_000_000L / FPS, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            fed++
                        }
                    }
                    val o = codec.dequeueOutputBuffer(info, 10_000)
                    if (o >= 0) {
                        val b = codec.getOutputBuffer(o)!!; b.position(info.offset); b.limit(info.offset + info.size)
                        val bytes = ByteArray(info.size); b.get(bytes)
                        val key = info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0
                        if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) head = bytes
                        else if (info.size > 0) out += (if (key && head.isNotEmpty() && !startsWith(bytes, head)) head + bytes else bytes) to key
                        ended = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        codec.releaseOutputBuffer(o, false)
                    }
                }
                if (head.isNotEmpty() && !File(folder, "film.csd").exists()) File(folder, "film.csd").writeBytes(head)
            }
        } finally { runCatching { codec.stop() }; codec.release() }
        check(out.isNotEmpty()) { "encoder gave nothing" }
        FileOutputStream(stream, true).use { s -> out.forEach { s.write(it.first) }; s.fd.sync() }
        DataOutputStream(FileOutputStream(index, true)).use { d -> out.forEach { d.writeInt(if (it.second) -it.first.size else it.first.size) } }
        frames += out.size - waiting
    }

    private fun startsWith(a: ByteArray, b: ByteArray) = a.size >= b.size && b.indices.all { a[it] == b[it] }

    /** Full-range camera values into the video's limited range, whatever layout the encoder asked for. */
    private fun fill(img: android.media.Image, d: ByteArray) {
        val size = width * height
        for (p in 0..2) {
            val plane = img.planes[p]; val b = plane.buffer
            val w = if (p == 0) width else width / 2; val h = if (p == 0) height else height / 2
            var at = when (p) { 0 -> 0; 1 -> size; else -> size + size / 4 }
            val map = if (p == 0) LUMA else CHROMA
            val row = ByteArray(w)
            for (r in 0 until h) {
                for (c in 0 until w) row[c] = map[d[at++].toInt() and 0xFF]
                if (plane.pixelStride == 1) { b.position(r * plane.rowStride); b.put(row) } else { var o = r * plane.rowStride; for (c in 0 until w) { b.put(o, row[c]); o += plane.pixelStride } }
            }
        }
    }

    private fun samples(): List<Int> {
        if (!index.exists()) return emptyList()
        val l = ArrayList<Int>()
        DataInputStream(FileInputStream(index).buffered()).use { d -> try { while (true) l += d.readInt() } catch (_: EOFException) { } }
        // A crash can leave the two files out of step; only trust what the film really holds.
        var left = stream.length(); return l.takeWhile { left -= kotlin.math.abs(it); left >= 0 }
    }

    /** Writes the MP4 and a cover, and clears up. Returns the number of frames, or 0 if there is no film. */
    fun finish(video: File, cover: File): Int {
        flush()
        val all = samples()
        if (all.isEmpty()) { clean(); return 0 }
        val csd = File(folder, "film.csd").readBytes()
        val split = nal(csd, 4).let { if (it < 0) csd.size else it }
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setByteBuffer("csd-0", ByteBuffer.wrap(csd, 0, split)); if (split < csd.size) setByteBuffer("csd-1", ByteBuffer.wrap(csd.copyOfRange(split, csd.size)))
            setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
        }
        val mux = MediaMuxer(video.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        try {
            val track = mux.addTrack(format); mux.start()
            FileInputStream(stream).buffered().use { s ->
                val info = MediaCodec.BufferInfo()
                all.forEachIndexed { i, n ->
                    val size = kotlin.math.abs(n); val b = ByteArray(size); DataInputStream(s).readFully(b)
                    info.set(0, size, i * 1_000_000L / FPS, if (n < 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                    mux.writeSampleData(track, ByteBuffer.wrap(b), info)
                }
            }
            mux.stop()
        } finally { mux.release() }
        runCatching { cover(video, cover, brightestAt.coerceIn(0, all.size - 1)) }.onFailure { Log.w("Sleeper", "no cover", it) }
        clean()
        return all.size
    }

    private fun cover(video: File, cover: File, frame: Int) {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(video.path)
            val b = r.getFrameAtTime(frame * 1_000_000L / FPS, MediaMetadataRetriever.OPTION_CLOSEST) ?: r.getFrameAtTime(0) ?: return
            val s = Bitmap.createScaledBitmap(b, b.width * 2 / 3, b.height * 2 / 3, true)
            FileOutputStream(cover).use { s.compress(Bitmap.CompressFormat.JPEG, 86, it) }
        } finally { r.release() }
    }

    private fun nal(b: ByteArray, from: Int): Int { for (i in from until b.size - 3) if (b[i] == 0.toByte() && b[i + 1] == 0.toByte() && b[i + 2] == 0.toByte() && b[i + 3] == 1.toByte()) return i; return -1 }
    private fun clean() = listOf(pending, stream, index, shape, File(folder, "film.csd")).forEach { it.delete() }

    companion object {
        const val FPS = 30
        const val CHUNK = 20
        private val LUMA = ByteArray(256) { (16 + it * 219 / 255).toByte() }
        private val CHROMA = ByteArray(256) { (128 + (it - 128) * 224 / 255).toByte() }
    }
}
