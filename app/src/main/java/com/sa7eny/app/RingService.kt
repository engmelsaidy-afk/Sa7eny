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
import android.media.audiofx.LoudnessEnhancer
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
    val res = TONES[tone] ?: R.raw.bell
    return make { setDataSource(c, Uri.parse("android.resource://${c.packageName}/$res")) }
}

/** Makes the noise. Runs until the puzzle is solved, or for [MAX_MS] if nobody is there. */
class RingService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var enhancer: LoudnessEnhancer? = null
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
        if (store.savedVolume < 0) store.savedVolume = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            .setAudioAttributes(ALARM_AUDIO).build().also { runCatching { audio.requestAudioFocus(it) } }
        play(r)
        setLoudness(r, audio)
        @Suppress("DEPRECATION")
        if (!r.isTest || store.test.volume == TestSetup.REAL) runCatching {
            (getSystemService(Context.VIBRATOR_SERVICE) as Vibrator)
                .vibrate(VibrationEffect.createWaveform(longArrayOf(0, 700, 300), 0), ALARM_AUDIO)
        }
        handler.post(tick)
    }

    private fun play(r: Ringing) {
        runCatching {
            player = tonePlayer(this, store, store.alarm(r.id)?.tone ?: "bell").apply { setVolume(0f, 0f); start() }
            // Lifts quiet files once the ring is at full volume.
            enhancer = runCatching { LoudnessEnhancer(player!!.audioSessionId).apply { setTargetGain(900); enabled = false } }.getOrNull()
        }.onFailure { Log.e("Sa7eny", "play", it) }
    }

    private fun setLoudness(r: Ringing, audio: AudioManager) {
        val test = if (r.isTest) store.test.volume else TestSetup.REAL
        val percent = if (test == TestSetup.REAL) Loudness.percent(System.currentTimeMillis() - r.since, store.startVolume) else test
        val (step, player1) = Loudness.split(percent, audio.getStreamMaxVolume(AudioManager.STREAM_ALARM))
        val now = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        // A real alarm may be turned up by hand, never down. A test stays exactly where it was set.
        if (now < step || (now > step && test != TestSetup.REAL)) runCatching { audio.setStreamVolume(AudioManager.STREAM_ALARM, step, 0) }
        // Not loudly into the ear of someone on a call.
        val call = audio.mode == AudioManager.MODE_IN_CALL || audio.mode == AudioManager.MODE_IN_COMMUNICATION
        val v = if (call) minOf(player1, 0.08f) else player1
        runCatching { player?.setVolume(v, v) }
        runCatching { enhancer?.let { if (it.enabled != (percent >= 100)) it.enabled = percent >= 100 } }
    }

    /** Raises the volume as time passes, brings it back when someone turns it down, and restarts a player that stopped. */
    private val tick = object : Runnable {
        override fun run() {
            val r = playing ?: return
            if (System.currentTimeMillis() - r.since > MAX_MS) { finish(this@RingService); return }
            val audio = getSystemService(AudioManager::class.java)
            val ok = runCatching { player!!.isPlaying }.getOrDefault(false)
            if (!ok) { releasePlayer(); play(r) }
            setLoudness(r, audio)
            handler.postDelayed(this, 500)
        }
    }

    private fun releasePlayer() {
        runCatching { enhancer?.release() }; enhancer = null
        runCatching { player?.release() }; player = null
    }

    private fun release() {
        handler.removeCallbacks(tick)
        releasePlayer()
        @Suppress("DEPRECATION")
        runCatching { (getSystemService(Context.VIBRATOR_SERVICE) as Vibrator).cancel() }
        focus?.let { f -> runCatching { getSystemService(AudioManager::class.java).abandonAudioFocusRequest(f) } }; focus = null
        wake?.let { if (it.isHeld) it.release() }; wake = null
        playing = null
    }

    override fun onDestroy() {
        release()
        if (store.ringing == null && store.savedVolume >= 0) {
            runCatching { getSystemService(AudioManager::class.java).setStreamVolume(AudioManager.STREAM_ALARM, store.savedVolume, 0) }
            store.savedVolume = -1
        }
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
