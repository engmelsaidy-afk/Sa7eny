package com.sa7eny.app

/** Typing a time on a number pad: the hour, then the minute. 24-hour input such as 17 works too. */
data class TimeEntry(val hour: Int, val minute: Int, val onMinute: Boolean = false, val typed: String = "") {
    fun select(minute: Boolean) = copy(onMinute = minute, typed = "")

    fun digit(n: Int): TimeEntry {
        val v = (typed + n).toInt()
        val s = typed + n
        if (onMinute) {
            // 7 can only be 07, and a third digit starts again.
            return copy(minute = v, typed = if (s.length == 2 || n > 5) "" else s)
        }
        if (v > 23) return copy(hour = keepHalf(n), typed = "", onMinute = true).let { if (typed.isEmpty()) it else select(true).digit(n) }
        val done = s.length == 2 || n > 2
        val h = when { v == 0 && !done -> 0; v == 0 -> 0; v > 12 -> v; else -> keepHalf(v) }
        return copy(hour = h, onMinute = done, typed = if (done) "" else s)
    }

    fun delete() = if (onMinute) copy(minute = 0, typed = "") else copy(typed = "")

    fun flip() = copy(hour = (hour + 12) % 24)

    /** 1 to 12 stays in the morning or evening already chosen. */
    private fun keepHalf(h: Int) = h % 12 + if (hour >= 12) 12 else 0
}
