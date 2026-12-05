package com.eelam.tototwende.core.nfc

import android.nfc.Tag
import android.nfc.tech.IsoDep
import android.nfc.tech.MifareUltralight
import android.nfc.tech.NfcA
import android.nfc.tech.NfcB
import android.nfc.tech.NfcF
import android.nfc.tech.NfcV
import android.nfc.tech.TagTechnology
import android.os.SystemClock
import com.eelam.tototwende.core.model.NfcTagRead
import java.io.IOException

/**
 * Reads the UID and does one small real exchange with the card, so a card pulled away
 * too early shows up as a failed read instead of a silent success. On a trip only the
 * UID is needed; the exchange here measures link quality for the field tests.
 */
internal object TagProbe {

    fun probe(tag: Tag, startedNanos: Long, atEpochMillis: Long): NfcTagRead {
        val nfcA = NfcA.get(tag)
        var error: String? = null
        val success = try {
            exchange(tag)
            true
        } catch (e: IOException) {
            error = e.javaClass.simpleName
            false
        } catch (e: SecurityException) {
            // Tag object went stale: the card left and a new one arrived.
            error = e.javaClass.simpleName
            false
        }
        return NfcTagRead(
            atEpochMillis = atEpochMillis,
            uidHex = tag.id.toHex(),
            techs = tag.techList.map { it.substringAfterLast('.') },
            sak = nfcA?.sak?.toInt(),
            atqaHex = nfcA?.atqa?.toHex(),
            readMillis = (SystemClock.elapsedRealtimeNanos() - startedNanos) / 1_000_000.0,
            success = success,
            error = error,
        )
    }

    private fun exchange(tag: Tag) {
        // NTAG / Ultralight: read pages 0-3 (UID, lock bytes). The likely MVP card class.
        MifareUltralight.get(tag)?.let { return it.session { readPages(0) } }
        // Everything else: a successful connect proves the link held.
        val tech: TagTechnology = IsoDep.get(tag)
            ?: NfcA.get(tag)
            ?: NfcB.get(tag)
            ?: NfcF.get(tag)
            ?: NfcV.get(tag)
            ?: throw IOException("No supported NFC technology")
        tech.session { }
    }

    private inline fun <T : TagTechnology> T.session(block: T.() -> Unit) {
        try {
            connect()
            block()
        } finally {
            runCatching { close() }
        }
    }
}

internal fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
