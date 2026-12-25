package app.sleeper

import app.sleeper.core.Fmt
import app.sleeper.core.Mode
import app.sleeper.core.Night
import app.sleeper.core.Score
import app.sleeper.core.Settings
import app.sleeper.core.Stats
import app.sleeper.core.millis
import app.sleeper.night.Developer
import app.sleeper.screens.untilWake
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

class CoreTest {
    private val day = LocalDate.of(2026, 12, 25)
    private fun night(d: LocalDate, hours: Float, test: Boolean = false, bed: Int = 23) =
        d.minusDays(1).atTime(bed, 0).millis().let { Night("n$d$test", it, it + (hours * 3_600_000).toLong(), Mode.Hours, test = test) }

    @Test fun `wake time is today if still ahead, otherwise tomorrow`() {
        val s = Settings(alarmHour = 7, alarmMinute = 0)
        assertEquals(8 * 60 + 12, untilWake(LocalDateTime.of(2026, 12, 24, 22, 48, 31), s))
        assertEquals(10, untilWake(LocalDateTime.of(2026, 12, 25, 6, 50), s))
        assertEquals(24 * 60, untilWake(LocalDateTime.of(2026, 12, 25, 7, 0), s))
    }

    @Test fun `streak counts good mornings in a row and forgives a day not slept yet`() {
        val n = listOf(night(day.minusDays(1), 8f), night(day.minusDays(2), 7f), night(day.minusDays(3), 3f))
        assertEquals(2, Stats(n, 8f, day).streak)
        assertEquals(3, Stats(n + night(day, 9f), 8f, day).streak)
        assertEquals(0, Stats(n, 8f, day.plusDays(2)).streak)
    }

    @Test fun `test nights never count`() {
        val s = Stats(listOf(night(day, 8f, test = true)), 8f, day)
        assertEquals(0, s.count); assertEquals(0L, s.total); assertEquals(0f, s.hoursOn(day))
    }

    @Test fun `week starts on Monday and adds naps to nights`() {
        val s = Stats(listOf(night(day, 7f), night(day.plusDays(1), 1f, bed = 14)), 8f, day)
        assertEquals(1, s.week().first().first.dayOfWeek.value)
        assertEquals(8f, s.hoursOn(day), 0.01f)
    }

    @Test fun `a month is only compared when both have enough nights`() {
        val now = (1..4L).map { night(LocalDate.of(2026, 12, it.toInt()), 8f) }
        assertNull(Stats(now, 8f, day).change(YearMonth.of(2026, 12)))
        val both = now + (1..4L).map { night(LocalDate.of(2026, 11, it.toInt()), 4f) }
        assertEquals(1f, Stats(both, 8f, day).change(YearMonth.of(2026, 12))!!, 0.01f)
    }

    @Test fun `score rewards length and punishes snoring`() {
        val good = night(day, 8f).copy(movement = List(480) { 0f }, noise = List(480) { 0f })
        val bad = good.copy(id = "b", snore = (0 until 200).toList(), movement = List(480) { 0.3f })
        val a = Score.of(good, 8f, emptyList()); val b = Score.of(bad, 8f, emptyList())
        assertEquals(50, a.length); assertTrue(a.total in 90..100); assertTrue(b.total < a.total - 25)
        assertTrue(Score.of(night(day, 3f), 8f, emptyList()).length < 20)
    }

    @Test fun `bedtimes either side of midnight are neighbours`() {
        val late = night(day, 7f, bed = 23)
        val after = Night("x", day.minusDays(1).atTime(0, 10).millis(), day.minusDays(1).atTime(8, 0).millis(), Mode.Hours)
        assertTrue(Score.of(late, 8f, listOf(after)).steady >= 4)
    }

    @Test fun `times read the way people say them`() {
        Fmt.twentyFour = false
        assertEquals("12:05 AM", Fmt.time(0, 5)); assertEquals("12:00 PM", Fmt.time(12, 0)); assertEquals("7h", Fmt.hours(7f)); assertEquals("7h 52m", Fmt.hours(7.87f))
        Fmt.twentyFour = true; assertEquals("00:05", Fmt.time(0, 5)); Fmt.twentyFour = false
    }

    @Test fun `darker rooms get more exposures and lamps never wrap round to black`() {
        assertEquals(1, Developer.exposures(90f)); assertEquals(16, Developer.exposures(4f))
        var last = -1
        for (v in 0..2000 step 5) { val t = Developer.tone(v.toFloat()).toInt() and 0xFF; assertTrue(t >= last); last = t }
        assertEquals(0, Developer.tone(-40f).toInt()); assertNotNull(last)
    }
}
