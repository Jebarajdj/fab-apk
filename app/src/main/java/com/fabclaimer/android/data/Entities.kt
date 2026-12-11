package com.fabclaimer.android.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "logs")
data class LogEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mode: String,             // "promos" | "sniper"
    val statusKey: String,        // "claimed" | "owned" | "skipped" | "queued" | "discovered"
    val assetCategory: String,    // 12 categories or "other"
    val title: String,
    val message: String,
    val url: String? = null,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "claimed_assets")
data class ClaimedAssetEntity(
    @PrimaryKey val listingId: String,
    val title: String,
    val seller: String,
    val url: String,
    val thumbnailUrl: String,
    val assetCategory: String,
    val mode: String,
    val claimedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "sniper_targets")
data class SniperTargetEntity(
    @PrimaryKey val id: String,
    val url: String,
    val isBundle: Boolean,
    val title: String,
    val status: String = "Pending",
    val addedAt: Long = System.currentTimeMillis()
)
