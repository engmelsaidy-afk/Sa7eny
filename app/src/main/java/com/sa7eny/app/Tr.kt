package com.sa7eny.app

import java.time.Instant
import java.time.ZoneId

/** App text in Egyptian Arabic or English, with matching digits. */
class Tr(val arabic: Boolean) {
    operator fun invoke(ar: String, en: String) = if (arabic) ar else en

    fun digits(v: Any): String = v.toString().let { s ->
        if (arabic) s.map { if (it in '0'..'9') '٠' + (it - '0') else it }.joinToString("") else s
    }

    fun two(n: Int) = digits(n.toString().padStart(2, '0'))
    fun hour12(h: Int) = (h + 11) % 12 + 1
    fun clock(h: Int, m: Int) = digits(hour12(h)) + ":" + two(m)
    fun half(h: Int) = if (h < 12) invoke("ص", "AM") else invoke("م", "PM")
    fun clock(at: Instant): String = at.atZone(ZoneId.systemDefault()).let { clock(it.hour, it.minute) }

    fun minutes(n: Int) = when {
        !arabic -> if (n == 1) "1 minute" else "$n minutes"
        n == 1 -> "دقيقة"
        n == 2 -> "دقيقتين"
        else -> digits(n) + if (n <= 10) " دقايق" else " دقيقة"
    }

    private fun hours(n: Int) = when {
        !arabic -> if (n == 1) "1 hour" else "$n hours"
        n == 1 -> "ساعة"
        n == 2 -> "ساعتين"
        else -> digits(n) + if (n <= 10) " ساعات" else " ساعة"
    }

    /** Time left, such as "7 hours and 12 minutes". */
    fun left(ms: Long): String {
        val total = ((ms + 59_999) / 60_000).toInt()
        val h = total / 60; val m = total % 60
        return when {
            h >= 48 -> (h / 24).let { d -> if (!arabic) "$d days" else if (d == 2) "يومين" else digits(d) + " أيام" }
            h > 0 && m > 0 -> hours(h) + invoke(" و", " and ") + minutes(m)
            h > 0 -> hours(h)
            else -> minutes(m)
        }
    }

    fun day(d: Int) = if (arabic) AR[d] else EN[d]
    fun dayLetter(d: Int) = if (arabic) listOf("ح", "ن", "ث", "ر", "خ", "ج", "س")[d] else listOf("S", "M", "T", "W", "T", "F", "S")[d]

    fun days(days: Set<Int>): String = when (days) {
        emptySet<Int>() -> invoke("مرة واحدة", "Once")
        ALL_DAYS -> invoke("كل يوم", "Every day")
        WORK_DAYS -> invoke("من الأحد للخميس", "Sunday to Thursday")
        else -> WEEK.filter { it in days }.let { l ->
            if (arabic) l.joinToString(" و") { AR[it] } else l.joinToString(", ") { if (l.size > 2) EN[it].take(3) else EN[it] }
        }
    }

    fun level(l: Int) = if (arabic) listOf("بسيط", "متوسط", "صعب")[l] else listOf("Easy", "Medium", "Hard")[l]

    fun tone(a: Alarm) = if (a.tone.startsWith("file:")) a.toneTitle.ifBlank { invoke("نغمة من ملفاتك", "Your own tone") } else tone(a.tone)
    fun gentle(a: Alarm) = when {
        a.gentle.isEmpty() -> invoke("من غير بداية هادية", "No gentle start")
        a.gentle.startsWith("file:") -> a.gentleTitle.ifBlank { invoke("نغمة من ملفاتك", "Your own tone") }
        else -> tone(a.gentle)
    }

    fun percent(n: Int) = if (arabic) digits(n) + "٪" else "$n%"

    fun tone(key: String) = when (key) {
        "birds" -> invoke("عصافير", "Birds")
        "garden" -> invoke("عصافير في الجنينة", "Garden birds")
        "waves" -> invoke("موج البحر", "Sea waves")
        "stream" -> invoke("مية جارية", "Stream")
        "night" -> invoke("ليل صيف", "Summer night")
        "siren" -> invoke("صفارة إنذار", "Siren")
        "digital" -> invoke("منبه رقمي", "Digital beep")
        "horn" -> invoke("كلاكس", "Horn")
        "urgent" -> invoke("إنذار سريع", "Fast alert")
        else -> invoke("جرس المدرسة", "School bell")
    }

    fun ringName(r: Ringing, a: Alarm?) = when {
        r.isRecheck -> invoke("لسه صاحي؟", "Still awake?")
        r.isTest -> invoke("وضع الاختبار", "Test mode")
        else -> a?.name.orEmpty().ifBlank { invoke("المنبه", "Alarm") }
    }

    companion object {
        /** The week as people in Egypt read it, from Saturday. */
        val WEEK = listOf(6, 0, 1, 2, 3, 4, 5)
        private val AR = listOf("الأحد", "الاتنين", "التلات", "الأربع", "الخميس", "الجمعة", "السبت")
        private val EN = listOf("Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")
    }
}
