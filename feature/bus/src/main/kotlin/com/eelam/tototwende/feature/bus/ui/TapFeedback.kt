package com.eelam.tototwende.feature.bus.ui

import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

/**
 * The app's own tap sounds and vibration (platform NFC sounds are off, notes §07.2.4):
 * distinct for success and failure so a handler knows without looking.
 */
class TapFeedback internal constructor(private val view: View) {
    private val tones: ToneGenerator? =
        runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, ToneGenerator.MAX_VOLUME) }.getOrNull()

    fun success() {
        tones?.startTone(ToneGenerator.TONE_PROP_ACK, 150)
        view.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS,
        )
    }

    fun failure() {
        tones?.startTone(ToneGenerator.TONE_PROP_NACK, 400)
        view.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS,
        )
    }

    internal fun release() {
        tones?.release()
    }
}

@Composable
fun rememberTapFeedback(): TapFeedback {
    val view = LocalView.current
    val feedback = remember(view) { TapFeedback(view) }
    DisposableEffect(feedback) { onDispose { feedback.release() } }
    return feedback
}
