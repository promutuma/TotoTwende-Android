package com.eelam.tototwende.core.database

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Database(
    entities = [
        GpsAccuracyTestEntity::class,
        GpsTestSampleEntity::class,
        NfcTestSessionEntity::class,
        NfcTestAttemptEntity::class,
        RouteRecordingEntity::class,
        RoutePointEntity::class,
        RouteStopMarkEntity::class,
    ],
    version = 5,
    exportSchema = true,
    autoMigrations = [
        // v2: NFC read test tables.
        AutoMigration(from = 1, to = 2),
        // v3: route recording tables.
        AutoMigration(from = 2, to = 3),
        // v4: route accuracy/battery columns, syncError on every uploadable table.
        AutoMigration(from = 3, to = 4),
        // v5: cell generation and dBm on route points (device API connectivity logs).
        AutoMigration(from = 4, to = 5),
    ],
)
abstract class TabletDatabase : RoomDatabase() {
    abstract fun gpsTestDao(): GpsTestDao

    abstract fun nfcTestDao(): NfcTestDao

    abstract fun routeRecordingDao(): RouteRecordingDao
}

@Module
@InstallIn(SingletonComponent::class)
internal object DatabaseModule {
    /*
     * Plain Room for now: field-test data holds no child data. SQLCipher encryption
     * (notes §07.1) must be switched on before the roster (children's names) is stored,
     * in sprint S1, and must not be skipped.
     */
    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): TabletDatabase =
        Room.databaseBuilder(context, TabletDatabase::class.java, "tototwende-tablet.db")
            .addCallback(DurableWrites)
            .build()

    /**
     * Android's default in WAL mode is synchronous=NORMAL: a committed row can be lost if
     * power is cut before the OS flushes it. Seen in testing: a saved GPS result vanished
     * after a hard emulator stop. Tablets lose power on buses, and un-synced events must
     * never be lost (notes §07.2.6), so every commit is flushed to storage.
     */
    private object DurableWrites : RoomDatabase.Callback() {
        override fun onOpen(db: SupportSQLiteDatabase) {
            db.query("PRAGMA synchronous = FULL").close()
        }
    }

    @Provides
    fun gpsTestDao(db: TabletDatabase): GpsTestDao = db.gpsTestDao()

    @Provides
    fun nfcTestDao(db: TabletDatabase): NfcTestDao = db.nfcTestDao()

    @Provides
    fun routeRecordingDao(db: TabletDatabase): RouteRecordingDao = db.routeRecordingDao()
}
