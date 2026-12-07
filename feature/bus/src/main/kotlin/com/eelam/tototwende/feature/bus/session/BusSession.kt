package com.eelam.tototwende.feature.bus.session

import android.content.Context
import android.content.Intent
import com.eelam.tototwende.core.auth.SecureStores
import com.eelam.tototwende.core.database.bus.BusDatabaseProvider
import com.eelam.tototwende.core.mode.AppMode
import com.eelam.tototwende.core.mode.ModeStore
import com.eelam.tototwende.core.model.AppInfo
import com.eelam.tototwende.core.network.ApiClient
import com.eelam.tototwende.core.network.ApiResult
import com.eelam.tototwende.core.network.BusApi
import com.eelam.tototwende.core.network.DeviceConfig
import com.eelam.tototwende.feature.bus.kiosk.BusKiosk
import com.eelam.tototwende.feature.bus.sync.UploadSettings
import com.eelam.tototwende.feature.bus.trip.TripService
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.inject.Inject
import javax.inject.Singleton

/** Why a config refresh did not give a new config. */
enum class SessionProblem { NOT_ENROLLED, OFFLINE, REVOKED, UPDATE_REQUIRED, SUSPENDED, OTHER }

/**
 * The enrolled tablet: its server and token ([UploadSettings]), the last
 * `GET /device/config` (kept encrypted: it carries the card UID hash key), the local
 * coordinator PIN, and the wipe that ends bus mode (notes 07 §1.3, §2.8).
 */
@Singleton
class BusSession @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val settings: UploadSettings,
    private val stores: SecureStores,
    private val databases: BusDatabaseProvider,
    private val modes: ModeStore,
    private val appInfo: AppInfo,
) {
    private val _config = MutableStateFlow(readConfig())
    val config: StateFlow<DeviceConfig?> = _config.asStateFlow()

    private val _lastConfigAt = MutableStateFlow(stores.bus.getString(KEY_CONFIG_AT)?.toLongOrNull())
    val lastConfigAt: StateFlow<Long?> = _lastConfigAt.asStateFlow()

    /** Set when the school removed this tablet; the UI shows why it left bus mode. */
    private val _wiped = MutableStateFlow(false)
    val wiped: StateFlow<Boolean> = _wiped.asStateFlow()

    val enrolment get() = settings.enrolment

    /** A client for this tablet, or null when it is not enrolled. */
    fun api(): BusApi? = settings.target.value?.let { BusApi(it, appInfo.versionName) }

    /** Fetches `GET /device/config`; a revoked tablet is wiped here. */
    suspend fun refreshConfig(): SessionProblem? {
        val api = api() ?: return SessionProblem.NOT_ENROLLED
        return when (val result = api.config()) {
            is ApiResult.Ok -> {
                stores.bus.putString(KEY_CONFIG, ApiClient.json.encodeToString(DeviceConfig.serializer(), result.body))
                val now = System.currentTimeMillis()
                stores.bus.putString(KEY_CONFIG_AT, now.toString())
                _lastConfigAt.value = now
                _config.value = result.body
                null
            }
            is ApiResult.Offline -> SessionProblem.OFFLINE
            is ApiResult.Failed -> problemOf(result)
        }
    }

    /** Sorts a failed device call; wipes the tablet on `device_revoked`. */
    suspend fun problemOf(result: ApiResult.Failed): SessionProblem = when {
        BusApi.isRevoked(result) -> {
            wipe(revoked = true)
            SessionProblem.REVOKED
        }
        result.status == 426 -> SessionProblem.UPDATE_REQUIRED
        result.status == 403 && result.code == "tenant_suspended" -> SessionProblem.SUSPENDED
        else -> SessionProblem.OTHER
    }

    // ---------------------------------------------------------------- coordinator PIN

    /**
     * Field tools sit behind a coordinator PIN (notes 07 §2.2). The contract has no call
     * to check a coordinator PIN, so it is set on this tablet at enrolment and kept as a
     * salted PBKDF2 hash. Open question for the lead: move it to the server (S3 release
     * requests already check a coordinator PIN there).
     */
    val hasCoordinatorPin: Boolean get() = stores.bus.contains(KEY_COORD_PIN)

    fun setCoordinatorPin(pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        stores.bus.putString(KEY_COORD_PIN, salt.hex() + ":" + pbkdf2(pin, salt).hex())
    }

    fun checkCoordinatorPin(pin: String): Boolean {
        val stored = stores.bus.getString(KEY_COORD_PIN) ?: return false
        val (salt, hash) = stored.split(':').takeIf { it.size == 2 } ?: return false
        return MessageDigest.isEqual(pbkdf2(pin, salt.unhex()), hash.unhex())
    }

    // ---------------------------------------------------------------- wipe

    /**
     * Ends bus mode (notes 07 §2.8): deletes the encrypted database and its key, the
     * token, config, UID hash key and roster, and returns the app to the chooser. Field
     * test results in the separate field-test database stay (they hold no child data).
     */
    suspend fun wipe(revoked: Boolean) {
        // A trip may be running: stop its location service before its database goes.
        context.stopService(Intent(context, TripService::class.java))
        BusKiosk.releaseLabOwner(context)
        databases.destroy()
        stores.bus.destroy()
        settings.clearAll()
        _config.value = null
        _lastConfigAt.value = null
        context.getSharedPreferences(PREFS_TRIP, Context.MODE_PRIVATE).edit().clear().apply()
        if (revoked) _wiped.value = true
        modes.set(AppMode.UNSET)
    }

    fun acknowledgeWipe() {
        _wiped.value = false
    }

    private fun readConfig(): DeviceConfig? = stores.bus.getString(KEY_CONFIG)?.let {
        runCatching { ApiClient.json.decodeFromString(DeviceConfig.serializer(), it) }.getOrNull()
    }

    private fun pbkdf2(pin: String, salt: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(pin.toCharArray(), salt, 20_000, 256)).encoded

    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

    private fun String.unhex() = ByteArray(length / 2) { i -> substring(2 * i, 2 * i + 2).toInt(16).toByte() }

    companion object {
        private const val KEY_CONFIG = "config"
        private const val KEY_CONFIG_AT = "config_at"
        private const val KEY_COORD_PIN = "coordinator_pin"
        const val PREFS_TRIP = "bus_trip_ui"
    }
}
