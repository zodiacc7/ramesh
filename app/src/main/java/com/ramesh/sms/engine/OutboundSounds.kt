package com.ramesh.sms.engine

import android.content.Context
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Looper
import android.util.Log

/**
 * The two optional clicks of an outbound message: one when it leaves the phone, one when the
 * network reports that it arrived.
 *
 * Both use the sound the phone already plays for an incoming SMS (the system default notification
 * tone, which is what the alert channel is built on) - nothing new is bundled, and a change made in
 * Android's own sound settings is picked up here too.
 *
 * A short send produces one result per part on some radios and one delivery report per part on
 * others, so repeats inside [THROTTLE_MILLIS] are dropped: three parts should not chirp three times.
 */
object OutboundSounds {

    private const val TAG = "OutboundSounds"
    private const val THROTTLE_MILLIS = 1_500L

    @Volatile
    private var lastPlayedAt = 0L

    private var tone: Ringtone? = null

    /**
     * Plays the notification tone. Silent when the phone itself is silenced, because a message
     * feedback sound must not be louder than the ringer the user just set.
     */
    fun play(context: Context) {
        val now = System.currentTimeMillis()
        if (now - lastPlayedAt < THROTTLE_MILLIS) return
        lastPlayedAt = now

        val appContext = context.applicationContext
        // Ringtone owns a MediaPlayer, and the platform wants that on a thread with a looper.
        val handler = android.os.Handler(Looper.getMainLooper())
        handler.post {
            runCatching {
                val audio = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                if (audio != null && audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return@runCatching

                val uri = RingtoneManager.getActualDefaultRingtoneUri(
                    appContext,
                    RingtoneManager.TYPE_NOTIFICATION
                ) ?: return@runCatching

                tone?.stop()
                tone = RingtoneManager.getRingtone(appContext, uri)?.apply {
                    audioAttributes = android.media.AudioAttributes.Builder()
                        .setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                    play()
                }
            }.onFailure { error ->
                // Never let a chirp break a send: the message itself matters more than the sound.
                Log.d(TAG, "Could not play outbound feedback sound", error)
            }
        }
    }
}
