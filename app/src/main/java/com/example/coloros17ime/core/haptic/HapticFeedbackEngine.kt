package com.example.coloros17ime.core.haptic

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

class HapticFeedbackEngine(context: Context) {

    enum class Intensity { LETTER, SPECIAL, GESTURE_TICK, LONG_PRESS }

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    fun perform(baseDurationMs: Int, intensity: Intensity = Intensity.LETTER) {
        if (baseDurationMs <= 0) return
        val v = vibrator ?: return
        if (!v.hasVibrator()) return

        try {
            val scale = (baseDurationMs / 35f).coerceIn(0.18f, 1.0f)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val primitive = when (intensity) {
                    Intensity.LETTER -> VibrationEffect.Composition.PRIMITIVE_TICK
                    Intensity.SPECIAL -> VibrationEffect.Composition.PRIMITIVE_CLICK
                    Intensity.GESTURE_TICK -> VibrationEffect.Composition.PRIMITIVE_LOW_TICK
                    Intensity.LONG_PRESS -> VibrationEffect.Composition.PRIMITIVE_CLICK
                }
                if (v.areAllPrimitivesSupported(primitive)) {
                    val gain = when (intensity) {
                        Intensity.LETTER -> scale * 0.65f
                        Intensity.SPECIAL -> scale * 0.85f
                        Intensity.GESTURE_TICK -> scale * 0.45f
                        Intensity.LONG_PRESS -> scale * 1.0f
                    }.coerceIn(0.15f, 1.0f)
                    val effect = VibrationEffect.startComposition()
                        .addPrimitive(primitive, gain)
                        .compose()
                    v.vibrate(effect)
                    return
                }
            }

            val duration = when (intensity) {
                Intensity.LETTER -> baseDurationMs.toLong()
                Intensity.SPECIAL -> (baseDurationMs * 1.15f).toLong()
                Intensity.GESTURE_TICK -> (baseDurationMs * 0.55f).toLong().coerceAtLeast(4L)
                Intensity.LONG_PRESS -> (baseDurationMs * 1.35f).toLong()
            }
            val amplitude = (scale * 220).toInt().coerceIn(32, 255)
            v.vibrate(VibrationEffect.createOneShot(duration, amplitude))
        } catch (_: Exception) {
        }
    }
}
