package com.sa7eny.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import java.io.File

val TONES = linkedMapOf(
    "bell" to R.raw.bell, "siren" to R.raw.siren, "digital" to R.raw.digital,
    "horn" to R.raw.horn, "urgent" to R.raw.urgent,
)

/** For the first minute. Sources and licenses are in licenses/SOUNDS.md. */
val NATURE = linkedMapOf(
    "birds" to R.raw.birds, "garden" to R.raw.garden, "waves" to R.raw.waves,
    "stream" to R.raw.stream, "night" to R.raw.night,
)

val ALARM_AUDIO: AudioAttributes = AudioAttributes.Builder()
    .setUsage(AudioAttributes.USAGE_ALARM)
    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
    .build()

fun toneFile(store: Store, tone: String) = File(File(store.safe.filesDir, "tones"), tone.removePrefix("file:"))

/** A prepared player for [tone]. A missing or broken file falls back to the school bell. */
fun tonePlayer(c: Context, store: Store, tone: String): MediaPlayer {
    fun make(set: MediaPlayer.() -> Unit) = MediaPlayer().apply {
        try { setAudioAttributes(ALARM_AUDIO); set(); isLooping = true; prepare() } catch (e: Exception) { release(); throw e }
    }
    if (tone.startsWith("file:")) {
        runCatching { return make { setDataSource(toneFile(store, tone).path) } }
            .onFailure { Log.w("Sa7eny", "custom tone failed", it) }
    }
    val res = TONES[tone] ?: NATURE[tone] ?: R.raw.bell
    return make { setDataSource(c, Uri.parse("android.resource://${c.packageName}/$res")) }
}

/** Makes the noise. Runs until the puzzle is solved, or for [MAX_MS] if nobody is there. */
class RingService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var sound: RingSound
    private var shaking = false
    private var wake: PowerManager.WakeLock? = null
    private var focus: AudioFocusRequest? = null
    private var playing: Ringing? = null
    /** The ring screen is showing, so the notification must not cover it. */
    private var onScreen = false
    private lateinit var store: Store

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        store = Store(this)
        sound = RingSound(this, store)
    }

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        val r = store.ringing
        if (r != playing) onScreen = false
        if (i?.hasExtra(ON_SCREEN) == true) onScreen = i.getBooleanExtra(ON_SCREEN, false)
        val type = if (android.os.Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0
        runCatching { ServiceCompat.startForeground(this, NOTE_ID, notification(r), type) }
            .onFailure { Log.e("Sa7eny", "startForeground", it) }
        if (r == null) { stopSelf(); return START_NOT_STICKY }
        if (r != playing) start(r)
        return START_STICKY
    }

    private fun start(r: Ringing) {
        release()
        playing = r
        wake = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "sa7eny:ring").apply { acquire(MAX_MS + 60_000) }
        val audio = getSystemService(AudioManager::class.java)
        focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            .setAudioAttributes(ALARM_AUDIO).build().also { runCatching { audio.requestAudioFocus(it) } }
        handler.post(tick)
    }

    private val tick = object : Runnable {
        override fun run() {
            val r = playing ?: return
            val elapsed = System.currentTimeMillis() - r.since
            if (elapsed > MAX_MS) { finish(this@RingService); return }
            val a = store.alarm(r.id) ?: Alarm(r.id, "")
            val test = if (r.isTest) store.test.volume else TestSetup.REAL
            if (test >= 0) sound.play(a.tone, test.toFloat())
            else {
                // Someone who already solved a puzzle is awake: no nature sounds the second time.
                val main = sound.ring(a, elapsed * if (test == TestSetup.FAST) TestSetup.SPEED else 1, a.gentle.isNotEmpty() && !r.isRecheck)
                if (main && !shaking) vibrate()
            }
            handler.postDelayed(this, 200)
        }
    }

    private fun vibrate() {
        shaking = true
        @Suppress("DEPRECATION")
        runCatching {
            (getSystemService(Context.VIBRATOR_SERVICE) as Vibrator)
                .vibrate(VibrationEffect.createWaveform(longArrayOf(0, 700, 300), 0), ALARM_AUDIO)
        }
    }

    private fun release() {
        handler.removeCallbacks(tick)
        sound.stop()
        shaking = false
        @Suppress("DEPRECATION")
        runCatching { (getSystemService(Context.VIBRATOR_SERVICE) as Vibrator).cancel() }
        focus?.let { f -> runCatching { getSystemService(AudioManager::class.java).abandonAudioFocusRequest(f) } }; focus = null
        wake?.let { if (it.isHeld) it.release() }; wake = null
        playing = null
    }

    override fun onDestroy() {
        release()
        super.onDestroy()
    }

    private fun notification(r: Ringing?): Notification {
        val tr = Tr(store.arabic)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, tr("المنبه", "Alarm"), NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null); enableVibration(false); setBypassDnd(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(QUIET, tr("المنبه وهو مفتوح", "Alarm while open"), NotificationManager.IMPORTANCE_LOW),
        )
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val open = PendingIntent.getActivity(this, 1, Intent(this, RingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), flags)
        // Newer Android versions let the notification be swiped away: put it straight back.
        val again = PendingIntent.getForegroundService(this, 2, Intent(this, RingService::class.java), flags)
        return NotificationCompat.Builder(this, if (onScreen) QUIET else CHANNEL)
            .setSmallIcon(R.drawable.ic_alarm)
            .setContentTitle(r?.let { tr.ringName(it, store.alarm(it.id)) } ?: tr("المنبه", "Alarm"))
            .setContentText(tr("افتح وحل اللغز عشان الصوت يقف", "Open and solve the puzzle to stop the sound"))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setOngoing(true).setAutoCancel(false)
            .setContentIntent(open).setDeleteIntent(again)
            .apply { if (!onScreen) setFullScreenIntent(open, true) }
            .build()
    }

    companion object {
        /** Test mode does not wait minutes for the second ring. */
        const val TEST_AGAIN_MS = 20_000L
        const val MAX_MS = 60 * 60_000L
        private const val CHANNEL = "ring"
        private const val QUIET = "ring_open"
        const val ON_SCREEN = "onScreen"
        private const val NOTE_ID = 1

        /** The puzzle is solved. Returns when the second ring comes, or null when there is none. */
        fun solved(c: Context): Long? {
            val store = Store(c)
            val r = store.ringing
            val a = r?.let { store.alarm(it.id) }
            val at = if (r != null && a != null && !r.isRecheck && a.again) Scheduler.recheckIn(c, a.id, if (r.isTest) TEST_AGAIN_MS else a.againMinutes * 60_000L) else null
            finish(c)
            return at
        }

        fun finish(c: Context) {
            Store(c).ringing = null
            c.stopService(Intent(c, RingService::class.java))
        }
    }
}
