package com.sa7eny.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDateTime

/** Leaves one alarm a few minutes ahead; phone-test.sh then restarts the phone. */
@RunWith(AndroidJUnit4::class)
class RebootPrep {
    @Test fun arm() {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val s = Store(c)
        s.alarms = emptyList(); s.ringing = null; s.recheck = null; s.arabic = true
        val t = LocalDateTime.now().plusMinutes(4)
        Scheduler.save(c, Alarm(s.newId(), "بعد الريستارت", hour = t.hour, minute = t.minute))
    }
}
