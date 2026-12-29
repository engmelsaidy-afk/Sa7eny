package com.sa7eny.app

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

val ALL_DAYS = setOf(0, 1, 2, 3, 4, 5, 6) // 0 = Sunday
val WORK_DAYS = setOf(0, 1, 2, 3, 4)

data class Alarm(
    val id: Int,
    val name: String,
    val fajr: Boolean = false,
    /** Minutes before Fajr, used when [fajr] is true. */
    val before: Int = 10,
    val hour: Int = 7,
    val minute: Int = 0,
    /** Empty means the alarm rings once. */
    val days: Set<Int> = emptySet(),
    /** 0 easy, 1 medium, 2 hard. */
    val level: Int = 1,
    val again: Boolean = true,
    val againMinutes: Int = 5,
    val on: Boolean = true,
    /** Built-in tone key, or "file:<name>" for a file copied from the phone. */
    val tone: String = "bell",
    val toneTitle: String = "",
    /** The sound of the first minute: a nature key, "file:<name>", or empty for none. */
    val gentle: String = "birds",
    val gentleTitle: String = "",
    /** Where the tone starts and ends up, 1 to 100. */
    val startVolume: Int = 15,
    val maxVolume: Int = 100,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name).put("fajr", fajr).put("before", before)
        .put("hour", hour).put("minute", minute).put("days", JSONArray(days.sorted()))
        .put("level", level).put("again", again).put("againMinutes", againMinutes)
        .put("on", on).put("tone", tone).put("toneTitle", toneTitle)
        .put("gentle", gentle).put("gentleTitle", gentleTitle).put("startVolume", startVolume).put("maxVolume", maxVolume)

    companion object {
        fun fromJson(o: JSONObject): Alarm {
            val d = o.getJSONArray("days")
            return Alarm(
                o.getInt("id"), o.getString("name"), o.getBoolean("fajr"), o.getInt("before"),
                o.getInt("hour"), o.getInt("minute"), (0 until d.length()).map { d.getInt(it) }.toSet(),
                o.getInt("level"), o.getBoolean("again"), o.getInt("againMinutes"),
                o.getBoolean("on"), o.optString("tone", "bell"), o.optString("toneTitle", ""),
                o.optString("gentle", "birds"), o.optString("gentleTitle", ""), o.optInt("startVolume", 15), o.optInt("maxVolume", 100),
            )
        }
    }
}

data class City(val ar: String, val en: String, val lat: Double, val lng: Double)

val CITIES = listOf(
    City("القاهرة", "Cairo", 30.04, 31.24), City("الجيزة", "Giza", 30.01, 31.21),
    City("إسكندرية", "Alexandria", 31.20, 29.92), City("بنها", "Banha", 30.46, 31.18),
    City("الزقازيق", "Zagazig", 30.59, 31.50), City("المنصورة", "Mansoura", 31.04, 31.38),
    City("طنطا", "Tanta", 30.79, 31.00), City("شبين الكوم", "Shebin El Kom", 30.55, 31.01),
    City("دمنهور", "Damanhour", 31.04, 30.47), City("كفر الشيخ", "Kafr El Sheikh", 31.11, 30.94),
    City("دمياط", "Damietta", 31.42, 31.81), City("بورسعيد", "Port Said", 31.26, 32.30),
    City("الإسماعيلية", "Ismailia", 30.60, 32.27), City("السويس", "Suez", 29.97, 32.53),
    City("الفيوم", "Faiyum", 29.31, 30.84), City("بني سويف", "Beni Suef", 29.07, 31.10),
    City("المنيا", "Minya", 28.11, 30.75), City("أسيوط", "Asyut", 27.18, 31.18),
    City("سوهاج", "Sohag", 26.56, 31.70), City("قنا", "Qena", 26.16, 32.72),
    City("الأقصر", "Luxor", 25.69, 32.64), City("أسوان", "Aswan", 24.09, 32.90),
    City("الغردقة", "Hurghada", 27.26, 33.81), City("الخارجة", "Kharga", 25.45, 30.55),
    City("مطروح", "Matrouh", 31.35, 27.24), City("العريش", "Arish", 31.13, 33.80),
    City("الطور", "El Tor", 28.24, 33.62), City("شرم الشيخ", "Sharm El Sheikh", 27.91, 34.33),
)

/** Where Fajr is calculated for. [city] is an index in [CITIES], or -1 for a GPS position. */
data class Place(val city: Int, val lat: Double, val lng: Double, val adjust: Int)

/** What is ringing now. Saved, so a killed app or a restarted phone goes on ringing. */
data class Ringing(val id: Int, val kind: String, val since: Long) {
    val isRecheck get() = kind == RECHECK
    /** Started from test mode; its second ring counts too. */
    val isTest get() = id == TRIAL_ID

    companion object {
        const val MAIN = "main"
        const val RECHECK = "recheck"
        const val TRIAL = "trial"
    }
}

const val TRIAL_ID = -1

/** Choices made in test mode. They never touch a real alarm. */
data class TestSetup(
    /** 0 to 100, [REAL] for the stages of a real alarm, or [FAST] for all of them in half a minute. */
    val volume: Int = 20,
    /** A [PuzzleKind] name, or empty for a random one. */
    val kind: String = "",
    val alarm: Alarm = Alarm(TRIAL_ID, "", level = 0, again = false),
) {
    companion object { const val REAL = -1; const val FAST = -2; const val SPEED = 7 }
}

/** Everything the app saves. Uses device protected storage, readable before the first unlock. */
class Store(context: Context) {
    private val app = context.applicationContext ?: context
    val safe: Context = app.createDeviceProtectedStorageContext()
    private val p: SharedPreferences = safe.getSharedPreferences("sa7eny", Context.MODE_PRIVATE)

    // Alarms must survive the process dying right after a save, so every write is a commit.
    private fun put(f: SharedPreferences.Editor.() -> Unit) { p.edit().apply(f).commit() }

    var alarms: List<Alarm>
        get() = p.getString("alarms", null)?.let { s ->
            runCatching { JSONArray(s).let { a -> (0 until a.length()).map { Alarm.fromJson(a.getJSONObject(it)) } } }.getOrNull()
        } ?: emptyList()
        set(v) = put { putString("alarms", JSONArray(v.map { it.toJson() }).toString()) }

    fun alarm(id: Int): Alarm? =
        if (id == TRIAL_ID) test.alarm else alarms.find { it.id == id }

    fun update(a: Alarm) { alarms = alarms.map { if (it.id == a.id) a else it } }

    fun newId(): Int { val n = p.getInt("lastId", 0) + 1; put { putInt("lastId", n) }; return n }

    var arabic: Boolean
        get() = p.getBoolean("arabic", true)
        set(v) = put { putBoolean("arabic", v) }

    /** "system", "light" or "dark". */
    var theme: String
        get() = p.getString("theme", "system")!!
        set(v) = put { putString("theme", v) }

    var place: Place
        get() = Place(
            p.getInt("city", 0),
            p.getString("lat", null)?.toDoubleOrNull() ?: CITIES[0].lat,
            p.getString("lng", null)?.toDoubleOrNull() ?: CITIES[0].lng,
            p.getInt("adjust", 0),
        )
        set(v) = put {
            putInt("city", v.city); putString("lat", v.lat.toString())
            putString("lng", v.lng.toString()); putInt("adjust", v.adjust)
        }

    /** When alarm [id] was last scheduled to ring, or 0 once it has rung. */
    fun dueAt(id: Int): Long = p.getLong("due_$id", 0)
    fun setDueAt(id: Int, at: Long) = put { if (at == 0L) remove("due_$id") else putLong("due_$id", at) }

    var ringing: Ringing?
        get() = p.getString("ringing", null)?.split("|")?.let { runCatching { Ringing(it[0].toInt(), it[1], it[2].toLong()) }.getOrNull() }
        set(v) = put { if (v == null) remove("ringing") else putString("ringing", "${v.id}|${v.kind}|${v.since}") }

    /** The pending second ring: alarm id and time. */
    var recheck: Pair<Int, Long>?
        get() = p.getString("recheck", null)?.split("|")?.let { runCatching { it[0].toInt() to it[1].toLong() }.getOrNull() }
        set(v) = put { if (v == null) remove("recheck") else putString("recheck", "${v.first}|${v.second}") }

    /** The phone's own alarm volume, put back after ringing; -1 when there is none to restore. */
    var savedVolume: Int
        get() = p.getInt("savedVolume", -1)
        set(v) = put { putInt("savedVolume", v) }

    /** The person says the phone's own "never sleeping" list is done; no app can read it. */
    var sleepListDone: Boolean
        get() = p.getBoolean("sleepListDone", false)
        set(v) = put { putBoolean("sleepListDone", v) }

    var test: TestSetup
        get() = runCatching {
            TestSetup(p.getInt("testVolume", 20), p.getString("testKind", "")!!, Alarm.fromJson(JSONObject(p.getString("testAlarm", null)!!)))
        }.getOrDefault(TestSetup())
        set(v) = put { putInt("testVolume", v.volume); putString("testKind", v.kind); putString("testAlarm", v.alarm.toJson().toString()) }

    var lastPuzzle: String
        get() = p.getString("lastPuzzle", "")!!
        set(v) = put { putString("lastPuzzle", v) }
}
