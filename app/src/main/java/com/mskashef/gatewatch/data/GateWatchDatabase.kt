package com.mskashef.gatewatch.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        FlowEntity::class,
        DnsEntity::class,
        HttpExchangeEntity::class,
        VpnProfileEntity::class,
        SubscriptionEntity::class
    ],
    version = 8,
    exportSchema = false
)
abstract class GateWatchDatabase : RoomDatabase() {
    abstract fun dao(): GateWatchDao

    companion object {
        private const val DB_NAME = "gatewatch.db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `http_exchanges` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `uid` INTEGER NOT NULL,
                        `packageName` TEXT,
                        `appName` TEXT NOT NULL,
                        `scheme` TEXT NOT NULL,
                        `host` TEXT NOT NULL,
                        `port` INTEGER NOT NULL,
                        `method` TEXT NOT NULL,
                        `path` TEXT NOT NULL,
                        `responseCode` INTEGER NOT NULL,
                        `contentType` TEXT,
                        `requestHeaders` TEXT NOT NULL,
                        `requestBody` TEXT NOT NULL,
                        `responseHeaders` TEXT NOT NULL,
                        `responseBody` TEXT NOT NULL,
                        `requestSize` INTEGER NOT NULL,
                        `responseSize` INTEGER NOT NULL,
                        `inspectionStatus` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `durationMs` INTEGER NOT NULL,
                        `timestamp` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_http_exchanges_timestamp` ON `http_exchanges` (`timestamp`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_http_exchanges_host` ON `http_exchanges` (`host`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_http_exchanges_uid` ON `http_exchanges` (`uid`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_http_exchanges_status` ON `http_exchanges` (`status`)")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `connections` ADD COLUMN `isBlocked` INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `vpn_profiles` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `protocol` TEXT NOT NULL,
                        `address` TEXT NOT NULL,
                        `port` INTEGER NOT NULL,
                        `transport` TEXT NOT NULL,
                        `security` TEXT NOT NULL,
                        `rawConfig` TEXT NOT NULL,
                        `subscriptionId` INTEGER,
                        `lastDelayMs` INTEGER,
                        `addedAt` INTEGER NOT NULL,
                        `sortOrder` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_vpn_profiles_addedAt` ON `vpn_profiles` (`addedAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_vpn_profiles_sortOrder` ON `vpn_profiles` (`sortOrder`)")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `subscriptions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `url` TEXT NOT NULL,
                        `enabled` INTEGER NOT NULL,
                        `userAgent` TEXT NOT NULL,
                        `uploadBytes` INTEGER NOT NULL,
                        `downloadBytes` INTEGER NOT NULL,
                        `totalBytes` INTEGER NOT NULL,
                        `expireAtMs` INTEGER NOT NULL,
                        `lastUpdatedAt` INTEGER NOT NULL,
                        `nodeCount` INTEGER NOT NULL,
                        `lastError` TEXT,
                        `addedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_subscriptions_addedAt` ON `subscriptions` (`addedAt`)")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `subscriptions` ADD COLUMN `updateIntervalHours` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `subscriptions` ADD COLUMN `webPageUrl` TEXT")
                db.execSQL("ALTER TABLE `subscriptions` ADD COLUMN `supportUrl` TEXT")
                db.execSQL("ALTER TABLE `subscriptions` ADD COLUMN `announce` TEXT")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `vpn_profiles` ADD COLUMN `totalTxBytes` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `vpn_profiles` ADD COLUMN `totalRxBytes` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `vpn_profiles` ADD COLUMN `lastConnectedAt` INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `subscriptions` ADD COLUMN `sortOrder` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_subscriptions_sortOrder` ON `subscriptions` (`sortOrder`)")
            }
        }

        @Volatile
        private var INSTANCE: GateWatchDatabase? = null

        fun getInstance(context: Context): GateWatchDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    GateWatchDatabase::class.java,
                    DB_NAME
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8)
                    .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
