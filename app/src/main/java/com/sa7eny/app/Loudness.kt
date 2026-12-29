package com.sa7eny.app

import kotlin.math.pow

/**
 * How a ring grows: a minute of a gentle sound, then the alarm's own tone from its start volume,
 * a little louder every 30 seconds until its full volume.
 */
object Loudness {
    const val GENTLE_MS = 60_000L
    const val STEP_MS = 30_000L
    private const val STEPS = 5
    /** Every change slides over a few seconds instead of jumping. */
    private const val SLIDE_MS = 4_000f

    /** Nature sounds are recorded far quieter than the alarm tones; this brings them close. */
    const val NATURE_LIFT = 35
    private const val FILE_LIFT = 10

    data class Moment(val gentle: Boolean, val percent: Float)

    fun full(gentle: Boolean) = STEP_MS * STEPS + if (gentle) GENTLE_MS else 0L

    fun at(elapsedMs: Long, a: Alarm, gentle: Boolean): Moment {
        if (gentle && elapsedMs < GENTLE_MS) return Moment(true, gentlePercent(a) * slide(elapsedMs))
        val t = (elapsedMs - if (gentle) GENTLE_MS else 0L).coerceAtLeast(0)
        val step = (t / STEP_MS).coerceAtMost(STEPS.toLong()).toInt()
        val from = if (step == 0) 0f else level(a, step - 1)
        return Moment(false, from + (level(a, step) - from) * slide(t - step * STEP_MS))
    }

    fun gentlePercent(a: Alarm) = (a.startVolume + if (a.gentle.startsWith("file:")) FILE_LIFT else NATURE_LIFT).coerceAtMost(100).toFloat()

    private fun slide(ms: Long) = (ms / SLIDE_MS).coerceIn(0f, 1f)

    private fun level(a: Alarm, step: Int): Float {
        val start = minOf(a.startVolume, a.maxVolume)
        return start + (a.maxVolume - start) * step / STEPS.toFloat()
    }

    /** Decibels under the phone's full volume. Equal percents sound like equal steps to the ear. */
    fun db(percent: Float) = -45f * (1 - percent / 100)

    /**
     * The phone's volume has only a few steps, and the lowest can still be loud for someone asleep.
     * Returns the step to set and how far to turn the player itself down, to land on [percent].
     * [curve] is the loudness of each step from 1 up, in decibels.
     */
    fun split(percent: Float, curve: List<Float>): Pair<Int, Float> {
        if (percent <= 0) return 1 to 0f
        val target = curve.last() + db(percent)
        val i = curve.indexOfFirst { it >= target - .01f }.let { if (it < 0) curve.lastIndex else it }
        return i + 1 to 10f.pow((target - curve[i]) / 20).coerceIn(0f, 1f)
    }

    /** What the phone reports, or an even curve when that makes no sense. */
    fun curve(max: Int, reported: List<Float>?): List<Float> =
        reported?.takeIf { l -> l.size == max && l.all { it.isFinite() } && l.zipWithNext().all { (a, b) -> a <= b } && l.last() > -30 && l.last() - l.first() > 6 }
            ?: List(max) { -45f * (1 - (it + 1f) / max) }
}
