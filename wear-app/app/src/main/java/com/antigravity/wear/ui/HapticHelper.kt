package com.antigravity.wear.ui

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

class HapticHelper(context: Context) {

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        manager?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    fun alertPrompt() {
        if (vibrator?.hasVibrator() == true) {
            // Doble latido enérgico al recibir comando para aprobar
            val timings = longArrayOf(0, 100, 80, 150)
            val amplitudes = intArrayOf(0, 220, 0, 255)
            val effect = VibrationEffect.createWaveform(timings, amplitudes, -1)
            vibrator.vibrate(effect)
        }
    }

    fun approveClick() {
        if (vibrator?.hasVibrator() == true) {
            val effect = VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
            vibrator.vibrate(effect)
        }
    }

    fun denyClick() {
        if (vibrator?.hasVibrator() == true) {
            val effect = VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK)
            vibrator.vibrate(effect)
        }
    }

    fun evolveFanfare() {
        if (vibrator?.hasVibrator() == true) {
            // Patrón ascendente de Evolución
            val timings = longArrayOf(0, 60, 60, 80, 60, 120, 80, 250)
            val amplitudes = intArrayOf(0, 80, 0, 140, 0, 200, 0, 255)
            val effect = VibrationEffect.createWaveform(timings, amplitudes, -1)
            vibrator.vibrate(effect)
        }
    }
}

