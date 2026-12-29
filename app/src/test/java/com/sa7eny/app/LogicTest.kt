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

    @Test fun ringGrowsGently() {
        val a = Alarm(1, "a", startVolume = 15, maxVolume = 100)
        fun at(s: Int) = Loudness.at(s * 1000L, a, true)
        assertEquals(Loudness.Moment(true, 0f), at(0))
        assertEquals(Loudness.Moment(true, 50f), at(30))
        assertEquals(Loudness.Moment(false, 0f), at(60))
        assertEquals(listOf(15f, 32f, 49f, 66f, 83f, 100f, 100f), listOf(65, 95, 125, 155, 185, 215, 3000).map { at(it).percent })
        assertEquals(Loudness.Moment(false, 15f), Loudness.at(10_000, a, false))
        // No jump: never more than 5 percent, about 2 dB, between two updates.
        (0L..400_000L step 200).zipWithNext().forEach { (x, y) ->
            val p = Loudness.at(x, a, true); val q = Loudness.at(y, a, true)
            if (p.gentle == q.gentle) assertTrue("$x", q.percent - p.percent in 0f..5f)
        }
        assertEquals(60f, Loudness.at(900_000, a.copy(maxVolume = 60), true).percent)
    }

    @Test fun volumeLandsOnTheSameLoudnessOnEveryPhone() {
        val curves = listOf(Loudness.curve(7, null), Loudness.curve(15, null), Loudness.curve(7, listOf(-36f, -29f, -22f, -16f, -10f, -5f, 0f)))
        for (curve in curves) for (percent in 1..100) {
            val (step, gain) = Loudness.split(percent.toFloat(), curve)
            assertEquals(Loudness.db(percent.toFloat()), curve[step - 1] + 20 * kotlin.math.log10(gain), 0.1f)
        }
        assertEquals(1 to 0f, Loudness.split(0f, curves[0]))
        assertEquals(7 to 1f, Loudness.split(100f, curves[0]))
        assertEquals(Loudness.curve(7, null), Loudness.curve(7, List(7) { Float.NEGATIVE_INFINITY }))
    }

    @Test fun typedTimes() {
        fun type(keys: String, from: TimeEntry = TimeEntry(7, 0)) = keys.fold(from) { e, k -> e.digit(k - '0') }.let { it.hour to it.minute }
        assertEquals(6 to 30, type("630"))
        assertEquals(6 to 30, type("0630"))
        assertEquals(12 to 45, type("1245", TimeEntry(13, 0)))
        assertEquals(0 to 45, type("1245"))
        assertEquals(17 to 5, type("1705"))
        assertEquals(17 to 5, type("505", TimeEntry(13, 0)))
        assertEquals(0 to 5, type("0005"))
        assertEquals(2 to 50, type("250"))
        assertEquals(11 to 7, type("117"))
        assertEquals(7 to 42, type("42", TimeEntry(7, 0, true)))
        assertEquals(19 to 0, TimeEntry(7, 0).flip().let { it.hour to it.minute })
    }

    /** Alarms saved by version 1.0.12 have none of the new sound settings. */
    @Test fun oldAlarmsGetTheGentleStart() {
        val o = Alarm(1, "a").toJson(); listOf("gentle", "gentleTitle", "startVolume", "maxVolume").forEach(o::remove)
        assertEquals(Alarm(1, "a"), Alarm.fromJson(o))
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
