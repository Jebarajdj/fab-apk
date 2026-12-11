package com.fabclaimer.android.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface LogDao {
    @Insert
    suspend fun insert(entry: LogEntryEntity)

    @Query("SELECT * FROM logs ORDER BY timestamp DESC LIMIT 500")
    fun observeAll(): Flow<List<LogEntryEntity>>

    @Query("DELETE FROM logs")
    suspend fun clearAll()
}

@Dao
interface ClaimedAssetDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(asset: ClaimedAssetEntity)

    @Query("SELECT * FROM claimed_assets ORDER BY claimedAt DESC")
    fun observeAll(): Flow<List<ClaimedAssetEntity>>

    @Query("DELETE FROM claimed_assets")
    suspend fun clearAll()
}

@Dao
interface SniperTargetDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(target: SniperTargetEntity)

    @Query("SELECT * FROM sniper_targets ORDER BY addedAt DESC")
    fun observeAll(): Flow<List<SniperTargetEntity>>

    @Query("SELECT * FROM sniper_targets ORDER BY addedAt DESC")
    suspend fun getAllSnapshot(): List<SniperTargetEntity>

    @Query("UPDATE sniper_targets SET status = :status, title = :title WHERE id = :id")
    suspend fun updateStatus(id: String, title: String, status: String)

    @Query("DELETE FROM sniper_targets WHERE id = :id")
    suspend fun deleteById(id: String)
}
