package com.mj.liftlog

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue

/** Rest timer between sets. Buzzes and beeps when time is up. */
object RestTimer {
    /** elapsedRealtime() at which rest ends; 0 when no timer is running. */
    var endAt by mutableLongStateOf(0L)
        private set
    var total by mutableIntStateOf(0)
        private set

    private val handler = Handler(Looper.getMainLooper())
    private var alert: Runnable? = null

    fun start(ctx: Context, seconds: Int) {
        if (seconds <= 0) return
        total = seconds
        endAt = SystemClock.elapsedRealtime() + seconds * 1000L
        schedule(ctx)
    }

    fun add(ctx: Context, seconds: Int) {
        if (endAt == 0L) return
        val now = SystemClock.elapsedRealtime()
        endAt = maxOf(now + 1000, endAt + seconds * 1000L)
        total = maxOf(1, total + seconds)
        schedule(ctx)
    }

    fun cancel() {
        alert?.let(handler::removeCallbacks)
        alert = null
        endAt = 0L
    }

    private fun schedule(ctx: Context) {
        alert?.let(handler::removeCallbacks)
        val app = ctx.applicationContext
        val r = Runnable {
            endAt = 0L
            alert = null
            buzz(app)
        }
        alert = r
        handler.postDelayed(r, (endAt - SystemClock.elapsedRealtime()).coerceAtLeast(0))
    }

    @Suppress("DEPRECATION")
    private fun buzz(ctx: Context) {
        val vibrator = if (Build.VERSION.SDK_INT >= 31) {
            ctx.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            ctx.getSystemService(Vibrator::class.java)
        }
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
        vibrator?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 400, 200, 400, 200, 700), -1), attrs)
        try {
            val tone = ToneGenerator(AudioManager.STREAM_ALARM, 90)
            tone.startTone(ToneGenerator.TONE_PROP_BEEP2, 700)
            handler.postDelayed({ tone.release() }, 1000)
        } catch (_: RuntimeException) {
            // Some devices refuse a ToneGenerator; the vibration still fires.
        }
    }
}
