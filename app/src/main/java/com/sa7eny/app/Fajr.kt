package com.sa7eny.app

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToLong
import kotlin.math.sin

/** Fajr by the Egyptian General Authority of Survey method: the sun 19.5° below the horizon. */
object Fajr {
    private const val ANGLE = 19.5
    private const val RAD = Math.PI / 180

    fun at(date: LocalDate, place: Place): Instant {
        val midnight = date.atStartOfDay(ZoneOffset.UTC).toInstant().epochSecond
        val days = (midnight - 946_728_000L) / 86_400.0 + (5 - place.lng / 15) / 24
        val g = (357.529 + 0.98560028 * days) * RAD
        val q = (280.459 + 0.98564736 * days).mod(360.0)
        val lon = (q + 1.915 * sin(g) + 0.020 * sin(2 * g)) * RAD
        val tilt = 23.439 * RAD
        val ra = (atan2(cos(tilt) * sin(lon), cos(lon)) / RAD / 15).mod(24.0)
        val dec = asin(sin(tilt) * sin(lon))
        var eq = q / 15 - ra
        if (eq > 12) eq -= 24
        if (eq < -12) eq += 24
        val lat = place.lat * RAD
        // Far north the sun may never get this low; clamping then gives the middle of the night.
        val c = ((-sin(ANGLE * RAD) - sin(lat) * sin(dec)) / (cos(lat) * cos(dec))).coerceIn(-1.0, 1.0)
        val hours = 12 - place.lng / 15 - eq - acos(c) / RAD / 15
        return Instant.ofEpochSecond(midnight + (hours * 60).roundToLong() * 60 + place.adjust * 60L)
    }
}
