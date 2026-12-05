package com.eelam.tototwende.core.nfc

import android.app.Activity
import com.eelam.tototwende.core.model.NfcTagRead
import kotlinx.coroutines.flow.Flow

enum class NfcState { NOT_PRESENT, OFF, ON }

interface NfcReader {
    fun isPresent(): Boolean

    /** Current adapter state, updated when the user turns NFC on or off. */
    fun state(): Flow<NfcState>

    /**
     * Reader mode (notes §07.2.4): emits one [NfcTagRead] per card presented. Platform
     * sounds are off; the caller plays its own feedback. Collect only while [activity]
     * is resumed (e.g. inside repeatOnLifecycle(RESUMED)); cancelling turns reader mode off.
     */
    fun reads(activity: Activity): Flow<NfcTagRead>
}
