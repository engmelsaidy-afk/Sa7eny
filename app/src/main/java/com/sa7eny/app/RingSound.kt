package com.sa7eny.app

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.util.Log

/** Plays an alarm's sounds at an exact loudness. The ring itself and every preview use it, so they match. */
class RingSound(private val c: Context, private val store: Store) {
    private val audio = c.getSystemService(AudioManager::class.java)
    private val curve = curve(audio)
    private var player: MediaPlayer? = null
    private var tone: String? = null

    /** The sound of [a] after [elapsedMs] of ringing. Call it often. Returns true once the gentle part is over. */
    fun ring(a: Alarm, elapsedMs: Long, gentle: Boolean): Boolean {
        val m = Loudness.at(elapsedMs, a, gentle)
        play(if (m.gentle) a.gentle else a.tone, m.percent)
        return !m.gentle
    }

    fun play(tone: String, percent: Float) {
        if (store.savedVolume < 0) store.savedVolume = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        val alive = player != null && this.tone == tone && runCatching { player!!.isPlaying }.getOrDefault(false)
        if (!alive) {
            releasePlayer()
            this.tone = tone
            player = runCatching { tonePlayer(c, store, tone).apply { setVolume(0f, 0f) } }
                .onFailure { Log.e("Sa7eny", "play", it) }.getOrNull()
        }
        val (step, gain) = Loudness.split(percent, curve)
        // Exactly this step, down as well as up: the phone's own alarm volume may be far too loud to start with.
        if (audio.getStreamVolume(AudioManager.STREAM_ALARM) != step) runCatching { audio.setStreamVolume(AudioManager.STREAM_ALARM, step, 0) }
        // Not loudly into the ear of someone on a call.
        val call = audio.mode == AudioManager.MODE_IN_CALL || audio.mode == AudioManager.MODE_IN_COMMUNICATION
        val v = if (call) minOf(gain, 0.08f) else gain
        runCatching { player?.run { setVolume(v, v); if (!isPlaying) start() } }
    }

    private fun releasePlayer() { runCatching { player?.release() }; player = null; tone = null }

    /** Stops. The phone gets its own alarm volume back, unless an alarm is ringing. */
    fun stop() {
        releasePlayer()
        restoreVolume(c, store)
    }

    companion object {
        fun curve(audio: AudioManager): List<Float> {
            val max = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            return Loudness.curve(max, if (Build.VERSION.SDK_INT < 28) null else runCatching {
                (1..max).map { audio.getStreamVolumeDb(AudioManager.STREAM_ALARM, it, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) }
            }.getOrNull())
        }

        fun restoreVolume(c: Context, store: Store) {
            val v = store.savedVolume
            if (store.ringing != null || v < 0) return
            runCatching { c.getSystemService(AudioManager::class.java).setStreamVolume(AudioManager.STREAM_ALARM, v, 0) }
            store.savedVolume = -1
        }
    }
}
