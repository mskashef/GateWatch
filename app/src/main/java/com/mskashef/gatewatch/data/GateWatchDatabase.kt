package com.mskashef.gatewatch.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [FlowEntity::class, DnsEntity::class],
    version = 1,
    exportSchema = false
)
abstract class GateWatchDatabase : RoomDatabase() {
    abstract fun dao(): GateWatchDao

    companion object {
        private const val DB_NAME = "gatewatch.db"

        @Volatile
        private var INSTANCE: GateWatchDatabase? = null

        fun getInstance(context: Context): GateWatchDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    GateWatchDatabase::class.java,
                    DB_NAME
                )
                    .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
