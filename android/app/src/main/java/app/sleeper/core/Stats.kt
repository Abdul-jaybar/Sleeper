package app.sleeper.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters

/** Totals for a list of nights. Test nights never count. */
class Stats(all: List<Night>, val goal: Float, val today: LocalDate = LocalDate.now()) {
    val nights = all.filter { !it.test }.sortedByDescending { it.start }
    private val byDay: Map<LocalDate, Float> =
        nights.groupBy { it.day }.mapValues { (_, n) -> n.sumOf { it.hours.toDouble() }.toFloat() }

    fun hoursOn(day: LocalDate): Float = byDay[day] ?: 0f

    val count get() = nights.size
    val total: Long get() = nights.sumOf { it.millis }
    val average: Long get() = if (byDay.isEmpty()) 0 else total / byDay.size
    val longest: Long get() = nights.maxOfOrNull { it.millis } ?: 0

    /** Mornings in a row, up to today, with at least 85% of the goal slept. */
    val streak: Int
        get() {
            val good = byDay.filterValues { it >= goal * 0.85f }.keys
            var day = if (today in good) today else today.minusDays(1)
            var n = 0
            while (day in good) { n++; day = day.minusDays(1) }
            return n
        }

    /** The week holding [day], Monday first. */
    fun week(day: LocalDate = today): List<Pair<LocalDate, Float>> {
        val monday = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        return List(7) { monday.plusDays(it.toLong()) }.map { it to hoursOn(it) }
    }

    /** Change in the average night against the month before, as a fraction. Null when there is nothing to compare. */
    fun change(month: YearMonth): Float? {
        fun avg(m: YearMonth) = byDay.filterKeys { YearMonth.from(it) == m }.values.takeIf { it.size >= 3 }?.average()
        val now = avg(month) ?: return null
        val then = avg(month.minusMonths(1)) ?: return null
        return ((now - then) / then).toFloat()
    }
}
