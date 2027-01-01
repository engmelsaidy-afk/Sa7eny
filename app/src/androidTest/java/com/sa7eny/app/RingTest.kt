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
    private fun tap(text: String) { var o: androidx.test.uiautomator.UiObject2? = null
        waitFor(10_000) { fresh(); o = d.findObject(By.text(text)); o != null }
        if (o == null) shot("99-failed"); assertNotNull("no '$text'", o); o!!.click()
    }
    /** Android 14 can go on serving an old picture of the screen: setting the service info empties that cache. */
    private fun fresh() { if (android.os.Build.VERSION.SDK_INT >= 34) inst.uiAutomation.run { serviceInfo = serviceInfo } }
    /** Closes a page opened from the alarm, and waits for the alarm to be back. */
    private fun backToAlarm() {
        tap("تمام")
        if (!waitFor(8000) { d.hasObject(By.text("احفظ المنبه")) }) { shot("99-failed"); throw AssertionError("still on the other page") }
        d.waitForIdle(); Thread.sleep(500)
    }
    /** Scrolls the page in small steps until [text] is fully in view. */
    private fun scrollTo(text: String) {
        val bottom = d.displayHeight * 8 / 10
        repeat(12) {
            fresh()
            if (d.findObject(By.text(text))?.visibleBounds?.let { it.height() > 20 && it.bottom < bottom } == true) return
            d.swipe(d.displayWidth / 2, d.displayHeight * 7 / 10, d.displayWidth / 2, d.displayHeight * 5 / 10, 40); d.waitForIdle(); Thread.sleep(400)
        }
    }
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
    private fun solve(rounds: Int, shotName: String, ringing: Boolean = true) {
        val tr = Tr(store.arabic)
        repeat(rounds) { n ->
            assertTrue("round ${n + 1}", d.wait(Until.hasObject(By.text(tr("لغز ${tr.digits(n + 1)} من ${tr.digits(rounds)}", "Puzzle ${n + 1} of $rounds"))), 10_000))
            when (store.lastPuzzle) {
                "MATH" -> {
                    val q = digits(d.wait(Until.findObject(By.textContains(" = ")), 5000).text).substringBefore(" =").split(" ")
                    fun op(a: Int, o: String, b: Int) = when (o) { "+" -> a + b; "−" -> a - b; "×" -> a * b; else -> a / b }
                    var v = op(q[0].toInt(), q[1], q[2].toInt()); if (q.size > 3) v = op(v, q[3], q[4].toInt())
                    if (n == 0) { key(tr.digits(1)); tap(tr("تأكيد", "Enter")); assertTrue(d.wait(Until.hasObject(By.text(tr("مش صح، جرّب تاني", "Not right, try again"))), 4000)); if (ringing) assertNotNull(store.ringing) }
                    v.toString().forEach { key(tr.digits(it)) }
                    if (n == 0) shot("$shotName-math")
                    tap(tr("تأكيد", "Enter"))
                }
                "MEMORY" -> {
                    val lit = tr(" منور", " lit")
                    val ready = tr("حفظتها", "Got it")
                    assertTrue(d.wait(Until.hasObject(By.text(ready)), 8000))
                    if (n == 0) shot("$shotName-memory")
                    fun lit() = d.findObjects(By.descContains(lit)).map { it.contentDescription.removeSuffix(lit) }
                    var cells = emptyList<String>()
                    assertTrue(waitFor(6000) { val a = lit(); Thread.sleep(300); cells = lit(); a == cells && cells.size >= 3 })
                    find(By.desc(cells[0] + lit)).click() // a tap while they are lit explains, and breaks nothing
                    assertTrue(d.wait(Until.hasObject(By.textContains(tr("احفظها ودوس", "Learn them"))), 4000))
                    tap(ready)
                    if (n == 0) {
                        val total = if (cells.size == 3) 9 else 16
                        val bad = (1..total).map { tr("مربع ", "Square ") + tr.digits(it) }.filter { it !in cells }
                        find(By.desc(cells[0])).click(); find(By.desc(bad[0])).click()
                        assertTrue("one slip keeps what was found", d.wait(Until.hasObject(By.desc(cells[0] + lit)), 4000))
                        shot("$shotName-memory-slip")
                        find(By.desc(bad[1])).click()
                        tap(ready)
                    }
                    cells.forEach { find(By.desc(it)).click() }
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
        val a = store.alarm(store.ringing!!.id)!!
        assertTrue("starts quietly: ${volume()}", waitFor(8000) { volume() <= step(Loudness.gentlePercent(a)) })
        assertTrue(step(Loudness.gentlePercent(a)) < max)
    }

    private val max = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)
    private fun step(percent: Float) = Loudness.split(percent, RingSound.curve(audio)).first
    private fun volume() = audio.getStreamVolume(AudioManager.STREAM_ALARM)

    /** Test mode: every puzzle in silence, then a ring that can be turned down and stopped. */
    @Test fun d_testMode() {
        store.arabic = true; store.theme = "light"; store.test = TestSetup()
        audio.setStreamVolume(AudioManager.STREAM_ALARM, 5, 0)
        open(); tap("اختبار"); shot("50-test-mode")
        listOf("حساب", "مربعات", "ترتيب").forEachIndexed { i, kind ->
            tap(kind); tap("جرّب اللغز من غير صوت"); solve(1, "5${i + 1}-practice", ringing = false)
            assertTrue("back in test mode", d.wait(Until.hasObject(By.text("وضع الاختبار")), 8000))
            assertNull(store.ringing)
        }
        tap("مربعات"); tap("جرّب اللغز من غير صوت"); tap("حفظتها"); tap("وريني الحل"); shot("54-answer"); tap("وقف")
        store.test = store.test.copy(volume = 0)
        Scheduler.trialNow(c)
        assertTrue(waitFor(10_000) { d.hasObject(By.text("وقف الاختبار")) && volume() == 1 })
        shot("55-test-ring")
        store.test = store.test.copy(volume = TestSetup.FAST)
        assertTrue("fast stages reach the top", waitFor(45_000) { volume() == max })
        tap("وقف الاختبار")
        assertTrue("volume is restored", waitFor(5000) { store.ringing == null && volume() == 5 })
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
        // Type 5:45 PM, on the pad.
        find(By.descContains("الساعة")).click()
        assertTrue(d.wait(Until.hasObject(By.text("مسح")), 5000))
        listOf("٥", "٤", "٥").forEach(::key); shot("04-pad"); tap("ص"); tap("تمام")
        assertTrue("pad closed", waitFor(5000) { !d.hasObject(By.text("مسح")) })
        shot("04-typed")
        scrollTo("النغمة")
        shot("05-sound")
        tap("النغمة"); shot("05-tones"); backToAlarm()
        scrollTo("أول دقيقة")
        tap("أول دقيقة"); shot("05-gentle"); tap("موج البحر"); backToAlarm()
        scrollTo("اسمع المراحل كلها في نص دقيقة")
        audio.setStreamVolume(AudioManager.STREAM_ALARM, 3, 0)
        tap("اسمع المراحل كلها في نص دقيقة")
        assertTrue("preview reaches the full volume", waitFor(45_000) { volume() == max })
        assertTrue("and gives the volume back", waitFor(15_000) { volume() == 3 })
        tap("احفظ المنبه"); tapReady("منبهاتي")
        store.alarms.first { it.name == "الشغل" }.let { assertEquals(listOf(17, 45, "waves"), listOf(it.hour, it.minute, it.gentle)) }
        find(By.textStartsWith("قيلولة")).longClick(); shot("05-delete"); tap("إلغاء")
        assertEquals(4, store.alarms.size)
        find(By.textStartsWith("قيلولة")).longClick(); tap("امسح")
        assertTrue(waitFor(4000) { store.alarms.size == 3 })
        find(By.textStartsWith("الفجر")).click()
        d.wait(Until.findObject(By.textContains("غيّر المكان")), 5000).click(); shot("06-place"); tap("تمام"); tap("إلغاء")
        find(By.desc("الإعدادات")).click(); shot("07-settings")
        val version = "صحّيني، النسخة " + c.packageManager.getPackageInfo(c.packageName, 0).versionName
        scrollTo(version); assertTrue(d.hasObject(By.text(version))); shot("07-version")
        tap("تمام")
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
        // Louder than the ring should start: it has to come down first.
        audio.setStreamVolume(AudioManager.STREAM_ALARM, max - 1, 0)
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
        assertTrue("volume goes back up", waitFor(8000) { volume() >= step(Loudness.gentlePercent(a)) })
        val since = store.ringing!!.since
        val seen = linkedSetOf<Int>()
        assertTrue("full volume in the end", waitFor(240_000) { seen += volume(); volume() == audio.getStreamMaxVolume(AudioManager.STREAM_ALARM) })
        assertTrue("not before three minutes", System.currentTimeMillis() - since > 195_000)
        assertTrue("in steps: $seen", seen.size >= 4)
        d.pressBack(); d.pressBack()
        assertTrue("back does not close it", d.hasObject(By.text("ابدأ اللغز")))

        tap("ابدأ اللغز"); solve(2, "21"); tapReady("أنا صحيت"); shot("22-done")
        assertNull(store.ringing)
        assertNotNull(store.recheck)
        assertFalse("a one-time alarm turns itself off", store.alarm(a.id)!!.on)
        assertTrue("sound stops", waitFor(4000) { audio.activePlaybackConfigurations.none { it.audioAttributes.usage == android.media.AudioAttributes.USAGE_ALARM } })
        assertTrue("volume is restored", waitFor(3000) { volume() == max - 1 })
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
