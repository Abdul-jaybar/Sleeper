package app.sleeper.night

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import app.sleeper.core.SoundClip
import org.tensorflow.lite.Interpreter
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Listens to the room. Loudness is measured against the room's own quiet; only when something rises
 * above it does the sound classifier (Google's YAMNet, on this phone) wake up to say what it was.
 * Audio is dropped as it is heard, except for a few short clips if the person asked for them.
 */
class Ears(private val context: Context, private val folder: File, private val keep: Boolean, private val onMinute: (Heard) -> Unit) {
    data class Heard(val loud: Float, val snoring: Boolean)

    @Volatile private var run = false
    private var thread: Thread? = null
    val clips = ArrayList<SoundClip>()
    private val strength = HashMap<String, Float>()
    /** Loudness right now, 0..1. Used to tell whether someone is stirring. */
    @Volatile var level = 0f; private set
    @Volatile var failed = false; private set

    @SuppressLint("MissingPermission")
    fun start() {
        run = true
        thread = Thread({
            val rec = runCatching {
                val size = max(AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), RATE * 2)
                AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size * 2).apply { check(state == AudioRecord.STATE_INITIALIZED); startRecording() }
            }.onFailure { Log.w("Sleeper", "no microphone", it); failed = true }.getOrNull() ?: return@Thread
            try { listen(rec) } catch (e: Exception) { Log.w("Sleeper", "stopped listening", e); failed = true } finally { runCatching { rec.stop() }; rec.release() }
        }, "ears").apply { priority = Thread.MIN_PRIORITY + 1; start() }
    }

    fun stop() { run = false; thread?.join(1500) }

    private fun listen(rec: AudioRecord) {
        val step = ShortArray(RATE / 2)
        val ring = ShortArray(RATE * 8); var head = 0L
        var floor = -55f
        var peak = 0f; var snores = 0; var minuteAt = System.currentTimeMillis()
        var saveAt = 0L; var saveLabel = ""; var saveLoud = 0f; var lastClip = 0L
        val who = runCatching { Classifier(context) }.onFailure { Log.w("Sleeper", "no classifier", it) }.getOrNull()
        try {
            while (run) {
                var got = 0
                while (got < step.size && run) { val n = rec.read(step, got, step.size - got); if (n <= 0) { failed = true; return }; got += n }
                for (s in step) { ring[(head % ring.size).toInt()] = s; head++ }
                var sum = 0.0; for (s in step) sum += s.toDouble() * s
                val db = (20 * log10(max(1.0, sqrt(sum / step.size)) / 32768)).toFloat()
                // The room's quiet: drops at once, creeps up over a few minutes.
                floor = if (db < floor) floor + (db - floor) * 0.4f else floor + min(0.02f, (db - floor) * 0.004f)
                val loud = ((db - floor - 4f) / 26f).coerceIn(0f, 1f)
                level = loud; peak = max(peak, loud)

                if (loud > 0.12f && who != null && head >= Classifier.LENGTH) {
                    val (label, sure) = who.hear(ring, head)
                    if (label == "Snoring" && sure > 0.25f) snores++
                    val now = System.currentTimeMillis()
                    if (keep && saveAt == 0L && loud > 0.3f && label != null && sure > 0.3f && now - lastClip > SPACING) { saveAt = head + RATE * 4L; saveLabel = label; saveLoud = loud }
                }
                if (saveAt in 1..head) { clip(ring, head, saveLabel, saveLoud); saveAt = 0; lastClip = System.currentTimeMillis() }

                if (System.currentTimeMillis() - minuteAt >= 60_000) { onMinute(Heard(peak, snores >= 2)); peak = 0f; snores = 0; minuteAt += 60_000 }
            }
        } finally { who?.close() }
    }

    private fun clip(ring: ShortArray, head: Long, label: String, loud: Float) {
        if (clips.size >= MOST) {
            val quietest = clips.minBy { strength[it.file] ?: 0f }
            if ((strength[quietest.file] ?: 0f) >= loud) return
            File(folder, quietest.file).delete(); clips.remove(quietest)
        }
        val name = "sound-${System.currentTimeMillis()}.wav"
        val n = ring.size
        DataOutputStream(File(folder, name).outputStream().buffered()).use { o ->
            fun le(v: Int, bytes: Int) { for (i in 0 until bytes) o.writeByte(v shr (8 * i)) }
            o.writeBytes("RIFF"); le(36 + n * 2, 4); o.writeBytes("WAVEfmt "); le(16, 4); le(1, 2); le(1, 2); le(RATE, 4); le(RATE * 2, 4); le(2, 2); le(16, 2); o.writeBytes("data"); le(n * 2, 4)
            // Quiet rooms record quietly, so bring each clip up to a level you can hear.
            var top = 1; for (s in ring) top = max(top, kotlin.math.abs(s.toInt())); val g = min(12f, 26000f / top)
            for (i in 0 until n) { val edge = min(1f, min(i, n - 1 - i) / 800f); le((ring[((head + i) % n).toInt()] * g * edge).toInt(), 2) }
        }
        clips += SoundClip(name, System.currentTimeMillis() - 4000, label, 8f); strength[name] = loud
    }

    private class Classifier(context: Context) {
        private val net: Interpreter
        private val input: ByteBuffer
        private val output: Array<FloatArray>
        init {
            val fd = context.assets.openFd("yamnet.tflite")
            val map = FileInputStream(fd.fileDescriptor).use { it.channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength) }
            net = Interpreter(map, Interpreter.Options().setNumThreads(1))
            val shape = net.getInputTensor(0).shape()
            if (shape.fold(1) { a, b -> a * b } != LENGTH) net.resizeInput(0, if (shape.size == 2) intArrayOf(1, LENGTH) else intArrayOf(LENGTH))
            net.allocateTensors()
            input = ByteBuffer.allocateDirect(LENGTH * 4).order(ByteOrder.nativeOrder())
            output = Array(1) { FloatArray(net.getOutputTensor(0).shape().last()) }
        }

        /** The most likely sound that matters at night, and how sure it is. */
        fun hear(ring: ShortArray, head: Long): Pair<String?, Float> {
            input.rewind(); val from = head - LENGTH
            for (i in 0 until LENGTH) input.putFloat(ring[((from + i) % ring.size).toInt()] / 32768f)
            input.rewind(); net.run(input, output)
            val s = output[0]
            val best = NAMES.maxBy { (_, ids) -> ids.maxOf { s.getOrElse(it) { 0f } } }
            val sure = best.second.maxOf { s.getOrElse(it) { 0f } }
            return (if (sure > 0.12f) best.first else null) to sure
        }
        fun close() = net.close()

        companion object {
            const val LENGTH = 15600
            /** AudioSet class numbers, grouped into words a person would use. */
            val NAMES = listOf("Snoring" to listOf(38, 41), "Talking" to listOf(0, 1, 2, 3, 12), "Coughing" to listOf(42, 43), "Sneezing" to listOf(44), "Laughing" to listOf(13, 14, 15, 16, 17, 18), "Baby crying" to listOf(20), "Dog" to listOf(69, 70, 71, 72, 73, 74, 75), "Cat" to listOf(76, 77, 78, 79), "Thunder" to listOf(280, 281), "Siren" to listOf(390, 317, 318, 319), "Traffic" to listOf(294, 300, 321))
        }
    }

    companion object {
        const val RATE = 16_000
        const val MOST = 12
        const val SPACING = 8 * 60_000L
    }
}
