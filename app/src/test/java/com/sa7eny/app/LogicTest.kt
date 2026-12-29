package com.sa7eny.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.random.Random

class LogicTest {
    private val cairo = ZoneId.of("Africa/Cairo")
    private fun place(name: String, adjust: Int = 0) = CITIES.first { it.en == name }.let { Place(0, it.lat, it.lng, adjust) }
    private fun fajr(d: String, city: String) = Fajr.at(LocalDate.parse(d), place(city)).atZone(cairo).toLocalTime().toString()
    private fun next(a: Alarm, now: String, p: Place = place("Cairo")) =
        Scheduler.next(a, p, LocalDateTime.parse(now).atZone(cairo).toInstant(), cairo).atZone(cairo).toLocalDateTime().toString()

    /** Times published in Egyptian newspapers. */
    @Test fun fajrMatchesPublishedTimes() {
        assertEquals("04:41", fajr("2026-04-28", "Cairo"))
        assertEquals("04:43", fajr("2026-04-28", "Alexandria"))
        assertEquals("05:02", fajr("2026-09-01", "Cairo"))
        assertEquals("05:03", fajr("2025-12-30", "Aswan"))
    }

    @Test fun clockAlarm() {
        val a = Alarm(1, "a", hour = 6, minute = 30, days = WORK_DAYS)
        assertEquals("2026-12-29T06:30", next(a, "2026-12-28T21:00")) // Monday night
        assertEquals("2027-01-03T06:30", next(a, "2026-12-31T06:30")) // Thursday, just rang: Sunday
        assertEquals("2026-12-29T06:30", next(a.copy(days = emptySet()), "2026-12-28T21:00"))
        assertEquals("2027-01-04T06:30", next(a.copy(days = setOf(1)), "2026-12-28T06:30")) // a week later
    }

    @Test fun fajrAlarmMovesWithFajr() {
        val a = Alarm(1, "f", fajr = true, before = 10, days = ALL_DAYS)
        assertEquals("2026-12-29T05:07", next(a, "2026-12-28T21:00"))
        assertEquals("2026-12-30T05:08", next(a, "2026-12-29T05:07"))
        assertEquals("2026-12-29T05:09", next(a, "2026-12-28T21:00", place("Cairo", 2)))
        assertEquals("2026-09-01T04:42", next(a.copy(before = 20), "2026-08-31T22:00")) // summer time
    }

    /** Egypt moves its clocks at midnight at the end of April and October. */
    @Test fun clockAlarmKeepsItsHourAcrossSummerTime() {
        val a = Alarm(1, "a", hour = 6, minute = 30, days = ALL_DAYS)
        assertEquals("2026-04-24T06:30", next(a, "2026-04-23T22:00"))
        assertEquals("2026-10-30T06:30", next(a, "2026-10-29T22:00"))
    }

    @Test fun puzzlesAreSolvable() {
        val rnd = Random(7)
        repeat(3000) { n ->
            val level = n % 3
            for (kind in PuzzleKind.entries) {
                val p = Puzzles.make(kind, level, rnd)
                assertEquals(level + 1, p.rounds.size)
                p.rounds.forEach { r ->
                    when (r) {
                        is MathRound -> { assertEquals(eval(r.text), r.answer); assertTrue(r.answer in 1..999) }
                        is MemoryRound -> assertTrue(r.cells.isNotEmpty() && r.cells.all { it in 0 until r.size * r.size })
                        is OrderRound -> assertEquals(r.numbers.size, r.numbers.toSet().size)
                    }
                }
            }
        }
    }

    private fun eval(s: String): Int {
        val t = s.split(" ")
        fun op(a: Int, o: String, b: Int) = when (o) { "+" -> a + b; "−" -> a - b; "×" -> a * b; else -> { assertEquals(0, a % b); a / b } }
        val first = op(t[0].toInt(), t[1], t[2].toInt())
        return if (t.size == 3) first else op(first, t[3], t[4].toInt())
    }

    @Test fun neverTheSamePuzzleTwice() = PuzzleKind.entries.forEach { k -> repeat(50) { assertTrue(Puzzles.pick(k.name) != k) } }

    @Test fun alarmSurvivesSaving() {
        val a = Alarm(3, "الفجر", true, 15, 4, 5, setOf(0, 5), 2, true, 7, true, "file:x", "نغمة")
        assertEquals(a, Alarm.fromJson(a.toJson()))
    }

    @Test fun volumeRisesEveryThirtySeconds() {
        assertEquals(listOf(40, 40, 52, 64, 76, 88, 100, 100), listOf(0L, 29_999, 30_000, 60_000, 90_000, 120_000, 150_000, 3_000_000).map { Loudness.percent(it, 40) })
        for (max in listOf(7, 15, 16, 100)) for (percent in 0..100) {
            val (step, player) = Loudness.split(percent, max)
            assertTrue(step in 1..max)
            assertEquals(percent / 100f, player * step / max, 0.001f)
        }
        assertEquals(0f, Loudness.split(0, 7).second)
        assertEquals(7 to 1f, Loudness.split(100, 7))
    }

    @Test fun arabicText() {
        val t = Tr(true)
        assertEquals("٥:٠٧", t.clock(5, 7))
        assertEquals("١٢:٣٠", t.clock(0, 30))
        assertEquals("٧ ساعات و١٢ دقيقة", t.left((7 * 60 + 12) * 60_000L))
        assertEquals("الجمعة", t.days(setOf(5)))
        assertEquals("السبت والجمعة", t.days(setOf(5, 6)))
    }
}
