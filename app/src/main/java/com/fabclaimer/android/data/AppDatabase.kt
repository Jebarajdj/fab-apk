package com.fabclaimer.android.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [LogEntryEntity::class, ClaimedAssetEntity::class, SniperTargetEntity::class],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun logDao(): LogDao
    abstract fun claimedAssetDao(): ClaimedAssetDao
    abstract fun sniperTargetDao(): SniperTargetDao

    companion object {
        @Volatile private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "fab_auto_claimer.db"
                ).build().also { INSTANCE = it }
            }
    }
}
