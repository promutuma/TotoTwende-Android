package com.eelam.tototwende.core.database.bus

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.eelam.tototwende.core.auth.SecureStores
import dagger.hilt.android.qualifiers.ApplicationContext
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton

@Database(
    entities = [
        BusTripEntity::class,
        BusTapEntity::class,
        BusPingEntity::class,
        BusTripEventEntity::class,
        RosterRouteEntity::class,
        RosterStopEntity::class,
        RosterStudentEntity::class,
        RosterCardEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class BusDatabase : RoomDatabase() {
    abstract fun trips(): BusTripDao

    abstract fun taps(): BusTapDao

    abstract fun pings(): BusPingDao

    abstract fun tripEvents(): BusTripEventDao

    abstract fun roster(): RosterDao
}

/**
 * Opens the encrypted bus-mode database on first use and destroys it on a wipe (notes 07
 * §1.3, §2.8). The SQLCipher passphrase is 32 random bytes kept in the bus [SecureStores]
 * entry (Keystore-wrapped). Parent mode never opens it.
 */
@Singleton
class BusDatabaseProvider @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val stores: SecureStores,
) {
    @Volatile private var instance: BusDatabase? = null

    /** Changes on every [destroy]: long-running writers (the trip service) stop when it moves. */
    @Volatile var generation: Int = 0
        private set

    val db: BusDatabase
        get() = instance ?: synchronized(this) { instance ?: open().also { instance = it } }

    private fun open(): BusDatabase {
        System.loadLibrary("sqlcipher")
        return Room.databaseBuilder(context, BusDatabase::class.java, FILE)
            .openHelperFactory(SupportOpenHelperFactory(passphrase()))
            .addCallback(DurableWrites)
            .build()
    }

    /** Closes and deletes the database file. The passphrase goes with the bus secure store. */
    @Synchronized
    fun destroy() {
        generation++
        instance?.close()
        instance = null
        context.deleteDatabase(FILE)
    }

    private fun passphrase(): ByteArray {
        val stored = stores.bus.getString(KEY_PASSPHRASE)
        if (stored != null) return hexToBytes(stored)
        // A database without its key can't be read: start a fresh one.
        context.deleteDatabase(FILE)
        val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        stores.bus.putString(KEY_PASSPHRASE, bytes.joinToString("") { "%02x".format(it) })
        return bytes
    }

    private fun hexToBytes(hex: String) = ByteArray(hex.length / 2) { i -> hex.substring(2 * i, 2 * i + 2).toInt(16).toByte() }

    /** Every commit reaches storage before it returns: tablets lose power on buses. */
    private object DurableWrites : RoomDatabase.Callback() {
        override fun onOpen(db: SupportSQLiteDatabase) {
            db.query("PRAGMA synchronous = FULL").close()
        }
    }

    private companion object {
        const val FILE = "tototwende-bus.db"
        const val KEY_PASSPHRASE = "db_passphrase"
    }
}
