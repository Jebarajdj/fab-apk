package com.fabclaimer.android.engine

import android.content.Context
import com.fabclaimer.android.checkout.GhostClaimResult
import com.fabclaimer.android.checkout.GhostWebViewEngine
import com.fabclaimer.android.data.AppDatabase
import com.fabclaimer.android.data.ClaimedAssetEntity
import com.fabclaimer.android.data.LogEntryEntity
import com.fabclaimer.android.data.PrefsManager
import com.fabclaimer.android.data.SniperTargetEntity
import com.fabclaimer.android.network.FabApiClient
import com.fabclaimer.android.network.FabAssetMeta
import com.fabclaimer.android.network.FabUserInfo
import com.fabclaimer.android.network.FastClaimResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

data class SweepStats(
    val discovered: Int = 0,
    val claimed: Int = 0,
    val owned: Int = 0,
    val skipped: Int = 0,
    val isRunning: Boolean = false,
    val statusText: String = "Idle"
)

class FabClaimEngine(
    context: Context,
    private val db: AppDatabase,
    private val prefs: PrefsManager,
    private val api: FabApiClient
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val ghostEngine = GhostWebViewEngine(context, api)

    private val _userInfo = MutableStateFlow(FabUserInfo(false))
    val userInfo: StateFlow<FabUserInfo> = _userInfo

    private val _stats = MutableStateFlow(SweepStats())
    val stats: StateFlow<SweepStats> = _stats

    suspend fun refreshAuth(): FabUserInfo {
        val info = api.fetchCurrentUser()
        _userInfo.value = info
        return info
    }

    private suspend fun log(
        mode: String,
        statusKey: String,
        assetCategory: String,
        title: String,
        message: String,
        url: String? = null
    ) {
        db.logDao().insert(
            LogEntryEntity(
                mode = mode,
                statusKey = statusKey,
                assetCategory = assetCategory,
                title = title,
                message = message,
                url = url
            )
        )
    }

    suspend fun runAutoPromosSweep(): Int = withContext(Dispatchers.IO) {
        if (_stats.value.isRunning) return@withContext 0
        val user = refreshAuth()
        if (!user.authenticated) {
            log("promos", "skipped", "other", "Auth Required", "Sign in to Fab first.")
            return@withContext 0
        }

        _stats.value = SweepStats(isRunning = true, statusText = "Scanning Giveaways (Top 3)...")
        var claimedCount = 0
        var ownedCount = 0
        var skippedCount = 0

        try {
            log("promos", "discovered", "other", "Auto Promos", "Scraping Limited-Time Free top 3...")
            val scraped = ghostEngine.scrapeTop3Promos()
            if (scraped.isEmpty()) {
                log("promos", "skipped", "other", "Auto Promos", "No active Limited-Time promos found.")
                _stats.value = SweepStats(isRunning = false, statusText = "Completed (0 found)")
                return@withContext 0
            }

            _stats.value = _stats.value.copy(discovered = scraped.size)
            val ids = scraped.map { it.second }
            val ownedSet = api.checkOwnershipBatch(ids)

            for ((isBundle, id) in scraped) {
                val meta = api.fetchAssetMeta(id, isBundle)
                val alreadyOwned = id in ownedSet || (isBundle && meta.childListingIds.isNotEmpty() && api.checkOwnershipBatch(meta.childListingIds).containsAll(meta.childListingIds))

                if (alreadyOwned) {
                    ownedCount++
                    log("promos", "owned", meta.assetCategory, meta.title, "Owned (In Library)", meta.url)
                } else {
                    when (claimAssetHybrid(meta, "promos")) {
                        "claimed" -> claimedCount++
                        "owned" -> ownedCount++
                        else -> skippedCount++
                    }
                }
                _stats.value = _stats.value.copy(claimed = claimedCount, owned = ownedCount, skipped = skippedCount)
                delay(1500L)
            }
            _stats.value = _stats.value.copy(
                isRunning = false,
                statusText = "Done ($claimedCount claimed, $ownedCount owned)"
            )
        } catch (e: Exception) {
            log("promos", "skipped", "other", "Auto Promos Error", e.message ?: "Unknown error")
            _stats.value = _stats.value.copy(isRunning = false, statusText = "Error")
        }
        claimedCount
    }

    suspend fun addSniperTarget(rawUrl: String): Boolean = withContext(Dispatchers.IO) {
        val m = Regex("(listings|bundles)/([0-9a-f\-]{36})", RegexOption.IGNORE_CASE).find(rawUrl)
            ?: return@withContext false
        val isBundle = m.groupValues[1].equals("bundles", ignoreCase = true)
        val id = m.groupValues[2].lowercase()
        val meta = api.fetchAssetMeta(id, isBundle)
        db.sniperTargetDao().upsert(
            SniperTargetEntity(
                id = id,
                url = meta.url,
                isBundle = isBundle,
                title = meta.title,
                status = "Pending"
            )
        )
        log("sniper", "discovered", meta.assetCategory, meta.title, "Added to Sniper", meta.url)
        true
    }

    suspend fun removeSniperTarget(id: String) = withContext(Dispatchers.IO) {
        db.sniperTargetDao().deleteById(id)
    }

    suspend fun runSniperSweep(): Int = withContext(Dispatchers.IO) {
        if (_stats.value.isRunning) return@withContext 0
        val user = refreshAuth()
        if (!user.authenticated) {
            log("sniper", "skipped", "other", "Auth Required", "Sign in to Fab first.")
            return@withContext 0
        }

        val targets = db.sniperTargetDao().getAllSnapshot()
        if (targets.isEmpty()) return@withContext 0

        _stats.value = SweepStats(discovered = targets.size, isRunning = true, statusText = "Running Sniper (${targets.size})...")
        var claimedCount = 0
        var ownedCount = 0
        var skippedCount = 0

        try {
            val ownedSet = api.checkOwnershipBatch(targets.map { it.id })
            for (t in targets) {
                val meta = api.fetchAssetMeta(t.id, t.isBundle)
                val isOwned = t.id in ownedSet || (t.isBundle && meta.childListingIds.isNotEmpty() && api.checkOwnershipBatch(meta.childListingIds).containsAll(meta.childListingIds))
                if (isOwned) {
                    ownedCount++
                    db.sniperTargetDao().updateStatus(t.id, meta.title, "Owned")
                    log("sniper", "owned", meta.assetCategory, meta.title, "Owned (In Library)", meta.url)
                } else {
                    db.sniperTargetDao().updateStatus(t.id, meta.title, "Processing...")
                    when (claimAssetHybrid(meta, "sniper")) {
                        "claimed" -> {
                            claimedCount++
                            db.sniperTargetDao().updateStatus(t.id, meta.title, "Claimed")
                        }
                        "owned" -> {
                            ownedCount++
                            db.sniperTargetDao().updateStatus(t.id, meta.title, "Owned")
                        }
                        else -> {
                            skippedCount++
                            db.sniperTargetDao().updateStatus(t.id, meta.title, "Not Free / Skipped")
                        }
                    }
                }
                _stats.value = _stats.value.copy(claimed = claimedCount, owned = ownedCount, skipped = skippedCount)
                delay(1500L)
            }
            _stats.value = _stats.value.copy(isRunning = false, statusText = "Sniper Done ($claimedCount claimed)")
        } catch (e: Exception) {
            log("sniper", "skipped", "other", "Sniper Error", e.message ?: "Unknown error")
            _stats.value = _stats.value.copy(isRunning = false, statusText = "Error")
        }
        claimedCount
    }

    private suspend fun claimAssetHybrid(meta: FabAssetMeta, mode: String): String {
        log(mode, "queued", meta.assetCategory, meta.title, "In Queue (Claiming)", meta.url)
        when (api.tryDirectAddToLibrary(meta)) {
            is FastClaimResult.Claimed -> {
                recordClaimed(meta, mode)
                log(mode, "claimed", meta.assetCategory, meta.title, "Claimed (Fast API)", meta.url)
                return "claimed"
            }
            is FastClaimResult.AlreadyOwned -> {
                log(mode, "owned", meta.assetCategory, meta.title, "Owned (In Library)", meta.url)
                return "owned"
            }
            is FastClaimResult.FallbackToWebView -> {
                val verifyIds = if (meta.isBundle) meta.childListingIds else listOf(meta.listingId)
                return when (val gRes = ghostEngine.claimViaGhostWebView(meta.url, verifyIds, scope)) {
                    is GhostClaimResult.Claimed -> {
                        recordClaimed(meta, mode)
                        log(mode, "claimed", meta.assetCategory, meta.title, "Claimed (WebView)", meta.url)
                        "claimed"
                    }
                    is GhostClaimResult.AlreadyOwned -> {
                        log(mode, "owned", meta.assetCategory, meta.title, "Owned (In Library DOM)", meta.url)
                        "owned"
                    }
                    is GhostClaimResult.Failed -> {
                        log(mode, "skipped", meta.assetCategory, meta.title, "Skipped (${gRes.reason})", meta.url)
                        "skipped"
                    }
                }
            }
        }
    }

    private suspend fun recordClaimed(meta: FabAssetMeta, mode: String) {
        db.claimedAssetDao().upsert(
            ClaimedAssetEntity(
                listingId = meta.listingId,
                title = meta.title,
                seller = meta.seller,
                url = meta.url,
                thumbnailUrl = meta.thumbnailUrl,
                assetCategory = meta.assetCategory,
                mode = mode
            )
        )
    }
}
