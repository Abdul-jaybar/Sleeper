package app.sleeper.core

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

enum class Mode { Film, Hours }

/** A short sound kept from the night, so you can hear what woke you (or everyone else). */
data class SoundClip(val file: String, val at: Long, val label: String, val seconds: Float)

/** One finished night. Everything here lives only on the phone. */
data class Night(
    val id: String,
    val start: Long,
    val end: Long,
    val mode: Mode,
    val tag: String = "",
    val note: String = "",
    /** One value a minute, 0..1. Camera movement. Empty when the camera was off. */
    val movement: List<Float> = emptyList(),
    /** One value a minute, 0..1. Loudness above the room's own quiet. Empty when the mic was off. */
    val noise: List<Float> = emptyList(),
    /** Minutes, counted from [start], in which snoring was heard. */
    val snore: List<Int> = emptyList(),
    val clips: List<SoundClip> = emptyList(),
    val video: String? = null,
    val cover: String? = null,
    val frames: Int = 0,
    val snoozes: Int = 0,
    val woke: Woke = Woke.Self,
    /** Made with "Try a one-minute night". Kept out of every total. */
    val test: Boolean = false,
    /** How long filming paused, and why, when it did not run all night. */
    val gap: String = "",
) {
    val millis: Long get() = (end - start).coerceAtLeast(0)
    val hours: Float get() = millis / 3_600_000f
    val startAt: LocalDateTime get() = start.local()
    val endAt: LocalDateTime get() = end.local()
    /** The morning a night belongs to. */
    val day: LocalDate get() = endAt.toLocalDate()
    val snoreMinutes: Int get() = snore.size
}

enum class Woke { Self, Alarm, Early }

fun Long.local(): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(this), ZoneId.systemDefault())
fun LocalDateTime.millis(): Long = atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
