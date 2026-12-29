package com.sa7eny.app

import kotlin.math.ceil

/** How loud a ring is: it starts bearable and goes up every 30 seconds until it is at full volume. */
object Loudness {
    const val STEP_MS = 30_000L
    private const val STEPS = 5

    /** From [start] to 100 percent, in equal steps. */
    fun percent(elapsedMs: Long, start: Int): Int {
        val step = (elapsedMs / STEP_MS).coerceIn(0, STEPS.toLong()).toInt()
        return start + (100 - start) * step / STEPS
    }

    /**
     * The phone's volume has only a few steps (often 7 or 15), and the first is not silent. Returns the
     * step to use and how much to turn the player itself down to land on [percent].
     */
    fun split(percent: Int, max: Int): Pair<Int, Float> {
        val step = ceil(max * percent / 100.0).toInt().coerceIn(1, max)
        return step to (percent / 100f * max / step).coerceIn(0f, 1f)
    }
}
