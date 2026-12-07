package com.eelam.tototwende.feature.bus.device

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.telephony.CellSignalStrength
import android.telephony.CellSignalStrengthCdma
import android.telephony.CellSignalStrengthGsm
import android.telephony.CellSignalStrengthLte
import android.telephony.CellSignalStrengthNr
import android.telephony.CellSignalStrengthTdscdma
import android.telephony.CellSignalStrengthWcdma
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.eelam.tototwende.core.location.LocationHardware
import com.eelam.tototwende.core.location.LocationSource
import com.eelam.tototwende.core.nfc.NfcReader
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import javax.inject.Inject
import javax.inject.Singleton

/** Bus mode refuses devices below Android 10 (notes §07.1.5). */
const val BUS_MODE_MIN_SDK = Build.VERSION_CODES.Q

enum class NetworkKind { NONE, WIFI, CELLULAR, OTHER }

/** [level] 0-4; [generation] "2g" to "5g"; [dbm] -150 to 0. */
data class CellSignal(val level: Int, val generation: String?, val dbm: Int?)

data class BatteryState(val percent: Int, val charging: Boolean)

/**
 * Approved-device check (notes §07.1.2, §07.2.1). The app installs from Android 8 for
 * parent mode, so bus mode checks for Android 10 here.
 */
data class DeviceCheck(
    val androidVersionOk: Boolean = false,
    val nfcPresent: Boolean = false,
    val gnssPresent: Boolean = false,
    val playServices: Boolean = false,
    val locationOn: Boolean = false,
) {
    val approved: Boolean
        get() = androidVersionOk && nfcPresent && gnssPresent && playServices && locationOn
}

@Singleton
class DeviceStatusMonitor @Inject constructor(
    @ApplicationContext private val context: Context,
    private val locationSource: LocationSource,
    private val locationHardware: LocationHardware,
    private val nfcReader: NfcReader,
) {
    fun deviceCheck() = DeviceCheck(
        androidVersionOk = Build.VERSION.SDK_INT >= BUS_MODE_MIN_SDK,
        nfcPresent = nfcReader.isPresent(),
        gnssPresent = locationHardware.hasGnss(),
        playServices = locationHardware.hasPlayServices(),
        locationOn = locationSource.isLocationEnabled(),
    )

    /**
     * Network right now, for tagging individual samples (e.g. each route fix): which
     * network is up, i.e. whether there is coverage here.
     *
     * Not `ConnectivityManager.activeNetwork`: it returns null whenever the system thinks
     * this app's networking is blocked. On the Android 17 emulator image the system
     * wrongly reported the app as blocked (`blockedReasons=40`) while it was on screen and
     * its traffic flowed, so every fix was logged as offline.
     */
    fun currentNetwork(): NetworkKind = networkState.value

    /**
     * Cellular signal right now, or null on tablets without a SIM or telephony. Needs no
     * permission. The generation is the radio the modem is camped on (with 5G NSA both LTE
     * and NR report; NR wins), which is close to but not always the data network.
     */
    fun cellSignal(): CellSignal? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null // bus mode needs Android 10
        val strength = context.getSystemService(TelephonyManager::class.java)?.signalStrength ?: return null
        val cells = strength.cellSignalStrengths
        fun CellSignalStrength.validDbm() = dbm.takeIf { it in -150..0 }
        val best = cells.firstOrNull { it is CellSignalStrengthNr && it.validDbm() != null }
            ?: cells.firstOrNull { it.validDbm() != null }
            ?: cells.firstOrNull()
        val generation = when (best) {
            is CellSignalStrengthNr -> "5g"
            is CellSignalStrengthLte -> "4g"
            is CellSignalStrengthWcdma, is CellSignalStrengthTdscdma -> "3g"
            is CellSignalStrengthGsm, is CellSignalStrengthCdma -> "2g"
            else -> null
        }
        return CellSignal(level = strength.level, generation = generation, dbm = best?.validDbm())
    }

    /** NFC present and switched on right now. */
    fun nfcOn(): Boolean = android.nfc.NfcAdapter.getDefaultAdapter(context)?.isEnabled == true

    fun batteryNow(): BatteryState? =
        ContextCompat.registerReceiver(
            context,
            null,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )?.toBatteryState()

    fun network(): Flow<NetworkKind> = networkState

    /**
     * One callback for the whole process, registered on first use and never removed
     * (this class is a singleton). Callbacks arrive on one ConnectivityThread. The
     * blocked status (Doze, battery saver, background restriction) is ignored on
     * purpose: route logging maps coverage along the road, which app power policy does
     * not change, and the system's blocked flag proved unreliable (see [currentNetwork]).
     * Upload code must still handle request failures on its own.
     */
    private val networkState: StateFlow<NetworkKind> by lazy {
        val state = MutableStateFlow(NetworkKind.NONE)
        val manager = context.getSystemService(ConnectivityManager::class.java)
        manager.registerDefaultNetworkCallback(
            object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    state.value = caps.toKind()
                }

                override fun onLost(network: Network) {
                    state.value = NetworkKind.NONE
                }
            },
        )
        state.asStateFlow()
    }

    fun battery(): Flow<BatteryState> = callbackFlow {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                intent.toBatteryState()?.let { trySend(it) }
            }
        }
        val sticky = ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        sticky?.toBatteryState()?.let { trySend(it) }
        awaitClose { context.unregisterReceiver(receiver) }
    }.distinctUntilChanged()

    private fun NetworkCapabilities.toKind(): NetworkKind = when {
        !hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) -> NetworkKind.NONE
        hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkKind.WIFI
        hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkKind.CELLULAR
        else -> NetworkKind.OTHER
    }

    private fun Intent.toBatteryState(): BatteryState? {
        val level = getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (level < 0 || scale <= 0) return null
        val status = getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        return BatteryState(percent = level * 100 / scale, charging = charging)
    }
}
