package com.sa7eny.app

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDateTime

/** Goes through the app the way a person does, on a real Android system. */
@RunWith(AndroidJUnit4::class)
class RingTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val d = UiDevice.getInstance(inst)
    private val c: Context = inst.targetContext
    private val store = Store(c)
    private val audio = c.getSystemService(AudioManager::class.java)

    @Before fun setUp() {
        d.executeShellCommand("pm grant ${c.packageName} android.permission.POST_NOTIFICATIONS")
        d.executeShellCommand("dumpsys deviceidle whitelist +${c.packageName}")
        d.wakeUp(); d.executeShellCommand("wm dismiss-keyguard")
        // A failed test must not leave its ring behind for the next one.
        RingService.finish(c); store.recheck = null
        store.alarms.forEach { Scheduler.delete(c, it) }
        d.pressHome()
    }

    private fun shot(name: String) { d.waitForIdle(1500); Thread.sleep(900); File(c.getExternalFilesDir(null), "$name.png").let { d.takeScreenshot(it) } }
    private fun open() { c.startActivity(Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)); tapReady("منبهاتي", "My alarms") }
    private fun tapReady(vararg any: String) = assertTrue("none of ${any.toList()}", waitFor(15_000) { any.any { d.hasObject(By.text(it)) } })
    private fun tap(text: String) { val o = d.wait(Until.findObject(By.text(text)), 8000); assertNotNull("no '$text'", o); o.click() }
    private fun find(by: androidx.test.uiautomator.BySelector) = d.wait(Until.findObject(by), 8000).also { assertNotNull("no $by", it) }
    /** A number key, not the same number already typed above the keys. */
    private fun key(text: String) {
        assertTrue("no key $text", d.wait(Until.hasObject(By.text(text)), 8000))
        d.findObjects(By.text(text)).maxBy { it.visibleBounds.top }.click()
        d.waitForIdle(500)
    }
    private fun waitFor(ms: Long, ok: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { if (runCatching(ok).getOrDefault(false)) return true; Thread.sleep(200) }
        return false
    }
    private fun digits(s: String) = s.map { if (it in '٠'..'٩') '0' + (it - '٠') else it }.joinToString("")

    /** Reads the puzzle on screen and solves every round through the screen. */
    private fun solve(rounds: Int, shotName: String) {
        val tr = Tr(store.arabic)
        repeat(rounds) { n ->
            assertTrue("round ${n + 1}", d.wait(Until.hasObject(By.text(tr("لغز ${tr.digits(n + 1)} من ${tr.digits(rounds)}", "Puzzle ${n + 1} of $rounds"))), 10_000))
            when (store.lastPuzzle) {
                "MATH" -> {
                    val q = digits(d.wait(Until.findObject(By.textContains(" = ")), 5000).text).substringBefore(" =").split(" ")
                    fun op(a: Int, o: String, b: Int) = when (o) { "+" -> a + b; "−" -> a - b; "×" -> a * b; else -> a / b }
                    var v = op(q[0].toInt(), q[1], q[2].toInt()); if (q.size > 3) v = op(v, q[3], q[4].toInt())
                    if (n == 0) { key(tr.digits(1)); tap(tr("تأكيد", "Enter")); assertTrue(d.wait(Until.hasObject(By.text(tr("مش صح، جرّب تاني", "Not right, try again"))), 4000)); assertNotNull(store.ringing) }
                    v.toString().forEach { key(tr.digits(it)) }
                    if (n == 0) shot("$shotName-math")
                    tap(tr("تأكيد", "Enter"))
                }
                "MEMORY" -> {
                    val lit = tr(" منور", " lit")
                    if (n == 0) shot("$shotName-memory")
                    // The pattern may already be hidden: ask to see it again, then read it while it is lit.
                    assertTrue(d.wait(Until.hasObject(By.textContains(tr("اللي كانت", "that were"))), 8000))
                    tap(tr("اعرضها تاني", "Show again"))
                    var cells = emptyList<String>()
                    val total = store.alarm(store.ringing!!.id)!!.level.let { if (store.ringing!!.isRecheck) 3 else listOf(3, 5, 6)[it] }
                    assertTrue(waitFor(6000) {
                        cells = d.findObjects(By.descContains(lit)).map { it.contentDescription.removeSuffix(lit) }
                        if (cells.isEmpty() && d.hasObject(By.textContains(tr("اللي كانت", "that were")))) tap(tr("اعرضها تاني", "Show again"))
                        cells.size == total
                    })
                    assertTrue(d.wait(Until.hasObject(By.textContains(tr("اللي كانت", "that were"))), 8000))
                    cells.forEach { d.wait(Until.findObject(By.desc(it)), 4000).click() }
                }
                else -> {
                    if (n == 0) shot("$shotName-order")
                    val nums = d.findObjects(By.clickable(true)).mapNotNull { o -> (o.text ?: o.children.firstOrNull()?.text)?.let(::digits)?.toIntOrNull() }.sorted()
                    assertTrue(nums.size >= 6)
                    nums.forEach { key(tr.digits(it)) }
                }
            }
        }
    }

    private fun assertRinging() {
        assertTrue("rings", waitFor(90_000) { store.ringing != null })
        assertTrue("ring screen opens by itself", d.wait(Until.hasObject(By.text(Tr(store.arabic)("ابدأ اللغز", "Start puzzle"))), 20_000))
        assertTrue("alarm stream plays", waitFor(5000) { audio.activePlaybackConfigurations.any { it.audioAttributes.usage == android.media.AudioAttributes.USAGE_ALARM } })
        assertEquals("full volume", audio.getStreamMaxVolume(AudioManager.STREAM_ALARM), audio.getStreamVolume(AudioManager.STREAM_ALARM))
    }

    /** Every screen, in both looks and languages. */
    @Test fun a_screens() {
        store.alarms = emptyList(); store.theme = "light"; store.arabic = true; store.ringing = null; store.recheck = null
        open(); shot("01-empty")
        tap("منبه جديد"); shot("02-fajr")
        tap("احفظ المنبه"); tapReady("منبهاتي")
        assertTrue(store.alarms.single().fajr)
        listOf(
            Alarm(store.newId(), "الشغل", hour = 6, minute = 30, days = WORK_DAYS),
            Alarm(store.newId(), "الويك إند", hour = 9, days = setOf(5, 6), on = false),
            Alarm(store.newId(), "قيلولة", hour = 13, minute = 15, days = setOf(5), level = 0),
        ).forEach { Scheduler.save(c, it) }
        open(); shot("03-home")
        find(By.textStartsWith("الشغل")).click(); shot("04-edit")
        tap("غيّر"); shot("05-tones"); tap("تمام"); tap("إلغاء")
        find(By.textStartsWith("الفجر")).click()
        d.wait(Until.findObject(By.textContains("غيّر المكان")), 5000).click(); shot("06-place"); tap("تمام"); tap("إلغاء")
        find(By.desc("الإعدادات")).click(); shot("07-settings"); tap("تمام")
        find(By.desc("الوضع الغامق")).click(); shot("08-home-dark")
        find(By.textStartsWith("الفجر")).click(); shot("09-fajr-dark"); tap("إلغاء")
        store.arabic = false; open(); shot("10-home-en")
        find(By.textStartsWith("الشغل")).click(); shot("11-edit-en")
        store.arabic = true; store.theme = "light"
        store.alarms.forEach { Scheduler.delete(c, it) }
    }

    /** A clock alarm on a locked phone: rings, cannot be escaped, stops when solved, checks once more. */
    @Test fun b_ringsWhenLockedAndOnlyThePuzzleStopsIt() {
        store.ringing = null; store.lastPuzzle = PuzzleKind.MEMORY.name
        audio.setStreamVolume(AudioManager.STREAM_ALARM, 2, 0)
        audio.ringerMode = AudioManager.RINGER_MODE_VIBRATE
        val t = LocalDateTime.now().plusMinutes(if (LocalDateTime.now().second > 40) 2 else 1)
        val a = Alarm(store.newId(), "الشغل", hour = t.hour, minute = t.minute, level = 1, again = true, againMinutes = 1)
        Scheduler.save(c, a)
        d.pressHome(); d.sleep()
        assertRinging()
        assertEquals("on time", t.minute, LocalDateTime.now().minute)
        shot("20-ringing")
        assertFalse("the notification does not cover the screen", d.hasObject(By.text("افتح وحل اللغز عشان الصوت يقف")))

        audio.setStreamVolume(AudioManager.STREAM_ALARM, 1, 0)
        assertTrue("volume goes back up", waitFor(3000) { audio.getStreamVolume(AudioManager.STREAM_ALARM) == audio.getStreamMaxVolume(AudioManager.STREAM_ALARM) })
        d.pressBack(); d.pressBack()
        assertTrue("back does not close it", d.hasObject(By.text("ابدأ اللغز")))

        tap("ابدأ اللغز"); solve(2, "21"); tapReady("أنا صحيت"); shot("22-done")
        assertNull(store.ringing)
        assertNotNull(store.recheck)
        assertFalse("a one-time alarm turns itself off", store.alarm(a.id)!!.on)
        assertTrue("sound stops", waitFor(4000) { audio.activePlaybackConfigurations.none { it.audioAttributes.usage == android.media.AudioAttributes.USAGE_ALARM } })
        assertTrue("volume is restored", waitFor(3000) { audio.getStreamVolume(AudioManager.STREAM_ALARM) == 2 })
        tap("أنا صحيت"); d.sleep()

        assertRinging()
        assertTrue(store.ringing!!.isRecheck)
        shot("23-second-ring")
        tap("ابدأ اللغز"); solve(1, "24"); tapReady("أنا صحيت")
        assertNull("only one second ring", store.recheck)
        tap("أنا صحيت")
        Scheduler.delete(c, a)
    }

    /** The other puzzle kinds, at the hardest level, through the screen. */
    @Test fun c_everyPuzzleCanBeSolved() {
        audio.ringerMode = AudioManager.RINGER_MODE_NORMAL
        val a = Alarm(store.newId(), "صعب", level = 2, again = false, days = ALL_DAYS)
        store.alarms = store.alarms + a
        var last = PuzzleKind.MATH.name
        val seen = mutableSetOf<String>()
        repeat(12) {
            if (seen.size == 3) return@repeat
            store.lastPuzzle = last
            store.ringing = Ringing(a.id, Ringing.MAIN, System.currentTimeMillis())
            open2()
            tap("ابدأ اللغز")
            assertTrue(waitFor(5000) { store.lastPuzzle != last })
            last = store.lastPuzzle
            solve(3, "3${seen.size}-hard"); seen += last
            tapReady("أنا صحيت"); tap("أنا صحيت")
        }
        assertEquals(3, seen.size)
        Scheduler.delete(c, a)
    }

    private fun open2() { d.wakeUp(); c.startActivity(Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) }
}
