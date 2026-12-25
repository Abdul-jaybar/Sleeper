package app.sleeper.core

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

object Fmt {
    /** Set from the phone's own 12 or 24 hour setting. */
    var twentyFour = false

    fun span(millis: Long): String {
        val s = (millis / 1000).coerceAtLeast(0)
        val h = s / 3600; val m = s / 60 % 60
        return when { h > 0 && m == 0L -> "${h}h"; h > 0 -> "${h}h ${m}m"; m > 0 -> "${m}m"; else -> "${s}s" }
    }
    /** What a wake time means right now: the hours still on offer, or in the daytime, when to be asleep. */
    data class Rest(val from: Int, val minutes: Int, val line: String)
    fun rest(now: Int, wake: Int, goal: Float): Rest {
        val left = (wake - now + 1440) % 1440
        if (left in 1..660) return Rest(now, left, "${span(left * 60_000L)} if you sleep now")
        val want = (goal * 60).toInt(); val bed = (wake - want + 1440) % 1440
        return Rest(bed, want, "Asleep by ${time(bed / 60, bed % 60)} for ${hours(goal)}")
    }
    fun hours(h: Float): String = span((h * 3_600_000).toLong())

    fun stopwatch(millis: Long): String {
        val s = (millis / 1000).coerceAtLeast(0)
        return "%d:%02d:%02d".format(Locale.US, s / 3600, s / 60 % 60, s % 60)
    }

    /** Hours and minutes only, for the big clock: "6:30" or "06:30". */
    fun digits(hour: Int, minute: Int): String =
        if (twentyFour) "%02d:%02d".format(Locale.US, hour, minute)
        else "%d:%02d".format(Locale.US, (hour + 11) % 12 + 1, minute)
    fun half(hour: Int): String = if (twentyFour) "" else if (hour < 12) "AM" else "PM"
    fun time(hour: Int, minute: Int): String = (digits(hour, minute) + " " + half(hour)).trim()
    fun time(t: LocalDateTime): String = time(t.hour, t.minute)
    fun range(n: Night): String = "${time(n.startAt)} – ${time(n.endAt)}"

    private val dayName = DateTimeFormatter.ofPattern("EEEE")
    private val short = DateTimeFormatter.ofPattern("MMM d")
    private val month = DateTimeFormatter.ofPattern("MMMM yyyy")
    fun month(d: LocalDate): String = month.format(d)
    fun short(d: LocalDate): String = short.format(d)
    fun weekday(d: LocalDate): String = dayName.format(d)
    fun day(d: LocalDate, today: LocalDate = LocalDate.now()): String = when (ChronoUnit.DAYS.between(d, today)) {
        0L -> "Last night"
        1L -> "The night before"
        in 2L..6L -> dayName.format(d)
        else -> short.format(d)
    }
}
