package com.sa7eny.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

object Scheduler {
    /** A ring missed by up to this long (phone was off or restarting) still happens. */
    const val LATE_MS = 30 * 60_000L

    fun next(a: Alarm, place: Place, now: Instant, zone: ZoneId): Instant {
        val today = now.atZone(zone).toLocalDate()
        for (i in 0L..8L) {
            val date = today.plusDays(i)
            if (a.days.isNotEmpty() && date.dayOfWeek.value % 7 !in a.days) continue
            val at = if (a.fajr) Fajr.at(date, place).minusSeconds(a.before * 60L)
            else date.atTime(LocalTime.of(a.hour, a.minute)).atZone(zone).toInstant()
            if (at > now) return at
        }
        error("no next ring for $a")
    }

    fun next(a: Alarm, store: Store): Instant = next(a, store.place, Instant.now(), ZoneId.systemDefault())

    private fun intent(c: Context, kind: String, id: Int) = PendingIntent.getBroadcast(
        c, id, Intent(c, AlarmReceiver::class.java).setAction(kind).putExtra("id", id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun set(c: Context, kind: String, id: Int, at: Long) {
        val am = c.getSystemService(AlarmManager::class.java)
        val show = PendingIntent.getActivity(
            c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        try {
            am.setAlarmClock(AlarmManager.AlarmClockInfo(at, show), intent(c, kind, id))
        } catch (e: SecurityException) {
            // Android 12 lets the user take exact alarms away: ring roughly on time rather than never.
            Log.w("Sa7eny", "exact alarm refused", e)
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent(c, kind, id))
        }
    }

    private fun cancel(c: Context, kind: String, id: Int) =
        c.getSystemService(AlarmManager::class.java).cancel(intent(c, kind, id))

    fun canBeExact(c: Context) =
        Build.VERSION.SDK_INT < 31 || c.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    /** Sets every alarm again from what is saved. Safe to call at any time. */
    fun sync(c: Context) {
        val store = Store(c)
        val now = System.currentTimeMillis()
        for (a in store.alarms) {
            val due = store.dueAt(a.id)
            when {
                !a.on -> { cancel(c, Ringing.MAIN, a.id); store.setDueAt(a.id, 0) }
                // Was due while the phone was off, or its broadcast is on the way: ring it now.
                due in (now - LATE_MS)..now -> set(c, Ringing.MAIN, a.id, now + 1500)
                due in 1 until now && a.days.isEmpty() -> {
                    store.update(a.copy(on = false)); store.setDueAt(a.id, 0)
                }
                else -> {
                    val at = next(a, store).toEpochMilli()
                    store.setDueAt(a.id, at)
                    set(c, Ringing.MAIN, a.id, at)
                }
            }
        }
        store.recheck?.let { (id, at) ->
            if (at < now - LATE_MS || store.alarm(id) == null) store.recheck = null
            else set(c, Ringing.RECHECK, id, maxOf(at, now + 1500))
        }
    }

    fun save(c: Context, a: Alarm) {
        val store = Store(c)
        val list = store.alarms
        store.alarms = if (list.any { it.id == a.id }) list.map { if (it.id == a.id) a else it } else list + a
        store.setDueAt(a.id, 0)
        sync(c)
    }

    fun delete(c: Context, a: Alarm) {
        val store = Store(c)
        cancel(c, Ringing.MAIN, a.id)
        cancel(c, Ringing.RECHECK, a.id)
        if (store.recheck?.first == a.id) store.recheck = null
        store.setDueAt(a.id, 0)
        store.alarms = store.alarms.filter { it.id != a.id }
    }

    fun recheckIn(c: Context, id: Int, ms: Long): Long {
        val at = System.currentTimeMillis() + ms
        Store(c).recheck = id to at
        set(c, Ringing.RECHECK, id, at)
        return at
    }

    fun trialIn(c: Context, ms: Long) = set(c, Ringing.TRIAL, TRIAL_ID, System.currentTimeMillis() + ms)

    /** Rings the test alarm at once. */
    fun trialNow(c: Context) {
        val store = Store(c)
        if (store.ringing == null) store.ringing = Ringing(TRIAL_ID, Ringing.TRIAL, System.currentTimeMillis())
        c.startActivity(Intent(c, RingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun stopTrial(c: Context) {
        val store = Store(c)
        cancel(c, Ringing.TRIAL, TRIAL_ID)
        cancel(c, Ringing.RECHECK, TRIAL_ID)
        if (store.recheck?.first == TRIAL_ID) store.recheck = null
        if (store.ringing?.isTest == true) RingService.finish(c)
    }

    /** After a restart in the middle of ringing, goes on ringing. */
    fun resumeRinging(c: Context) {
        val r = Store(c).ringing ?: return
        if (System.currentTimeMillis() - r.since < LATE_MS) set(c, RESUME, r.id, System.currentTimeMillis() + 1500)
        else Store(c).ringing = null
    }

    const val RESUME = "resume"
}

/** Fired by the system at ring time. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val store = Store(c)
        val id = i.getIntExtra("id", 0)
        val kind = i.action ?: return
        val now = System.currentTimeMillis()
        if (kind != Scheduler.RESUME) {
            val alarm = store.alarm(id) ?: return
            if (kind == Ringing.MAIN && !alarm.on) return
            val current = store.ringing?.takeIf { now - it.since < RingService.MAX_MS }
            // One ring at a time; a real alarm takes over from a second ring or a trial.
            if (current == null || ((current.isTest || current.kind != Ringing.MAIN) && kind == Ringing.MAIN)) {
                store.ringing = Ringing(id, kind, now)
            }
        }
        runCatching { ContextCompat.startForegroundService(c, Intent(c, RingService::class.java)) }
            .onFailure { Log.e("Sa7eny", "could not start ringing", it) }

        if (kind == Ringing.RECHECK) store.recheck = null
        if (kind == Ringing.MAIN) {
            store.setDueAt(id, 0)
            store.alarm(id)?.let { if (it.days.isEmpty()) store.update(it.copy(on = false)) }
            Scheduler.sync(c)
        }
    }
}

/** Alarms are lost on restart, and move when the clock or time zone changes. */
class RescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        Scheduler.sync(c)
        if (i.action == Intent.ACTION_LOCKED_BOOT_COMPLETED || i.action == Intent.ACTION_BOOT_COMPLETED ||
            i.action == Intent.ACTION_MY_PACKAGE_REPLACED
        ) Scheduler.resumeRinging(c)
    }
}
