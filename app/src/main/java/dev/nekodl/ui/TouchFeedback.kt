package dev.nekodl

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType

/** Opt-in taps use Android's touch usage, so device vibration policy still applies. */
internal class TouchFeedback(private val view: View) : HapticFeedback {
    @Suppress("DEPRECATION")
    private val motor by lazy {
        if (Build.VERSION.SDK_INT >= 31)
            view.context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        else view.context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }
    private val sound = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    private val pulse = VibrationEffect.createOneShot(24, VibrationEffect.DEFAULT_AMPLITUDE)

    @Suppress("DEPRECATION")
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
        val vibrator = motor
        if (vibrator != null && vibrator.hasVibrator()) {
            try {
                vibrator.vibrate(pulse, sound)
                return
            } catch (_: SecurityException) {
                // A managed device may deny direct access to the motor.
            }
        }
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }
}
