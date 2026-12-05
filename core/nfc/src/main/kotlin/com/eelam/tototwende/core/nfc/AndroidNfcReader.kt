package com.eelam.tototwende.core.nfc

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.nfc.NfcAdapter
import android.os.Bundle
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.eelam.tototwende.core.model.NfcTagRead
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class AndroidNfcReader @Inject constructor(
    @ApplicationContext private val context: Context,
) : NfcReader {

    private val adapter: NfcAdapter? get() = NfcAdapter.getDefaultAdapter(context)

    override fun isPresent(): Boolean = adapter != null

    override fun state(): Flow<NfcState> = callbackFlow {
        val nfc = adapter
        if (nfc == null) {
            trySend(NfcState.NOT_PRESENT)
            awaitClose { }
            return@callbackFlow
        }
        fun current() = if (nfc.isEnabled) NfcState.ON else NfcState.OFF
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                trySend(current())
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(NfcAdapter.ACTION_ADAPTER_STATE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        trySend(current())
        awaitClose { context.unregisterReceiver(receiver) }
    }.distinctUntilChanged()

    override fun reads(activity: Activity): Flow<NfcTagRead> = callbackFlow {
        val nfc = adapter
        if (nfc == null) {
            close(IllegalStateException("No NFC hardware"))
            return@callbackFlow
        }
        // Runs on a binder thread: blocking tag I/O is expected here.
        val callback = NfcAdapter.ReaderCallback { tag ->
            val startedNanos = SystemClock.elapsedRealtimeNanos()
            trySend(TagProbe.probe(tag, startedNanos, System.currentTimeMillis()))
        }
        val extras = Bundle().apply {
            // How often Android checks the card is still there; lower = faster re-detection.
            putInt(NfcAdapter.EXTRA_READER_PRESENCE_CHECK_DELAY, PRESENCE_CHECK_DELAY_MILLIS)
        }
        nfc.enableReaderMode(activity, callback, READER_FLAGS, extras)
        awaitClose {
            // Throws if the activity is already past onPause; reader mode is off then anyway.
            runCatching { nfc.disableReaderMode(activity) }
        }
    }

    private companion object {
        const val READER_FLAGS = NfcAdapter.FLAG_READER_NFC_A or
            NfcAdapter.FLAG_READER_NFC_B or
            NfcAdapter.FLAG_READER_NFC_F or
            NfcAdapter.FLAG_READER_NFC_V or
            NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK or
            NfcAdapter.FLAG_READER_NO_PLATFORM_SOUNDS
        const val PRESENCE_CHECK_DELAY_MILLIS = 250
    }
}
