package com.fabclaimer.android.network

import com.fabclaimer.android.auth.FabAuthManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class FabUserInfo(val authenticated: Boolean, val username: String = "Not Signed In", val uid: String = "")

data class FabAssetMeta(
    val listingId: String,
    val title: String,
    val seller: String,
    val url: String,
    val thumbnailUrl: String,
    val assetCategory: String,
    val licenses: JsonArray? = null,
    val childListingIds: List<String> = emptyList(),
    val isBundle: Boolean = false
)

sealed class FastClaimResult {
    object Claimed : FastClaimResult()
    object AlreadyOwned : FastClaimResult()
    data class FallbackToWebView(val reason: String) : FastClaimResult()
}

class FabApiClient(private val authManager: FabAuthManager) {
    private val json = Json { ignoreUnknownKeys = true }
    private val uuidRegex = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$", RegexOption.IGNORE_CASE)

    private val client: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(authManager.buildCookieJar())
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private fun baseRequest(url: String): Request.Builder = Request.Builder()
        .url(url)
        .header("Accept", "application/json")
        .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36")

    suspend fun fetchCurrentUser(): FabUserInfo = withContext(Dispatchers.IO) {
        try {
            val req = baseRequest("https://www.fab.com/i/users/me").build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext FabUserInfo(false)
                val body = resp.body?.string().orEmpty()
                val obj = json.parseToJsonElement(body).jsonObject
                val uid = (obj["uid"] as? JsonPrimitive)?.contentOrNull
                    ?: (obj["id"] as? JsonPrimitive)?.contentOrNull
                    ?: return@withContext FabUserInfo(false)
                val name = (obj["displayName"] as? JsonPrimitive)?.contentOrNull
                    ?: (obj["username"] as? JsonPrimitive)?.contentOrNull
                    ?: "Fab User"
                FabUserInfo(true, name, uid)
            }
        } catch (_: Exception) {
            FabUserInfo(false)
        }
    }

    suspend fun checkOwnershipBatch(listingIds: List<String>): Set<String> = withContext(Dispatchers.IO) {
        val owned = mutableSetOf<String>()
        val cleanIds = listingIds.map { it.lowercase() }.distinct()
        for (chunk in cleanIds.chunked(24)) {
            val query = chunk.joinToString("&") { "listing_ids=$it" }
            val url = "https://www.fab.com/i/users/me/listings-states?$query"
            try {
                client.newCall(baseRequest(url).build()).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val body = resp.body?.string().orEmpty()
                    val arr = json.parseToJsonElement(body).jsonArray
                    for (el in arr) {
                        val o = el.jsonObject
                        val acquired = (o["acquired"] as? JsonPrimitive)?.booleanOrNull == true
                        val uid = (o["uid"] as? JsonPrimitive)?.contentOrNull?.lowercase()
                        if (acquired && uid != null) owned.add(uid)
                    }
                }
            } catch (_: Exception) {}
        }
        owned
    }

    suspend fun verifyOwnershipWithBackoff(
        listingIds: List<String>,
        delaysMs: List<Long> = listOf(1000L, 2000L, 3000L)
    ): Boolean {
        val targets = listingIds.map { it.lowercase() }.distinct()
        if (targets.isEmpty()) return false
        for (d in delaysMs) {
            delay(d)
            val owned = checkOwnershipBatch(targets)
            if (targets.any { it in owned }) return true
        }
        return false
    }

    suspend fun fetchAssetMeta(id: String, isBundle: Boolean): FabAssetMeta = withContext(Dispatchers.IO) {
        val cleanId = id.lowercase()
        val prefix = if (isBundle) "/bundles/" else "/listings/"
        val fullUrl = "https://www.fab.com$prefix$cleanId"
        val apiUrl = "https://www.fab.com/i$prefix$cleanId"
        try {
            client.newCall(baseRequest(apiUrl).build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext FabAssetMeta(cleanId, cleanId, "Fab Seller", fullUrl, "", "other", isBundle = isBundle)
                }
                val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                val title = (obj["title"] as? JsonPrimitive)?.contentOrNull ?: cleanId
                val seller = ((obj["user"] as? JsonObject)?.get("sellerName") as? JsonPrimitive)?.contentOrNull
                    ?: ((obj["user"] as? JsonObject)?.get("displayName") as? JsonPrimitive)?.contentOrNull
                    ?: "Fab Seller"
                val thumb = extractThumbnail(obj)
                val cat = CategoryClassifier.classifyFromJson(obj)
                val licenses = obj["licenses"] as? JsonArray
                val childIds = if (isBundle) extractBundleChildIds(obj, cleanId) else emptyList()
                FabAssetMeta(cleanId, title, seller, fullUrl, thumb, cat, licenses, childIds, isBundle)
            }
        } catch (_: Exception) {
            FabAssetMeta(cleanId, cleanId, "Fab Seller", fullUrl, "", "other", isBundle = isBundle)
        }
    }

    private fun extractThumbnail(obj: JsonObject): String {
        val thumbs = obj["thumbnails"] as? JsonArray ?: return ""
        for (el in thumbs) {
            val o = el as? JsonObject ?: continue
            val mediaUrl = (o["mediaUrl"] as? JsonPrimitive)?.contentOrNull
            if (!mediaUrl.isNullOrBlank()) return mediaUrl
            val images = o["images"] as? JsonArray
            val firstImg = (images?.firstOrNull() as? JsonObject)?.get("url") as? JsonPrimitive
            if (!firstImg?.contentOrNull.isNullOrBlank()) return firstImg!!.content
        }
        return ""
    }

    private fun extractBundleChildIds(obj: JsonObject, bundleId: String): List<String> {
        val found = linkedSetOf<String>()
        val keys = listOf("listings", "bundledListings", "items", "products", "listingItems")
        for (k in keys) {
            val arr = obj[k] as? JsonArray ?: continue
            for (el in arr) {
                val raw = when (el) {
                    is JsonPrimitive -> el.contentOrNull
                    is JsonObject -> (el["uid"] as? JsonPrimitive)?.contentOrNull
                        ?: (el["id"] as? JsonPrimitive)?.contentOrNull
                        ?: (el["listingId"] as? JsonPrimitive)?.contentOrNull
                        ?: ((el["listing"] as? JsonObject)?.get("uid") as? JsonPrimitive)?.contentOrNull
                    else -> null
                }
                if (raw != null && uuidRegex.matches(raw) && raw.lowercase() != bundleId) {
                    found.add(raw.lowercase())
                }
            }
        }
        return found.toList()
    }

    private fun pickFreeOfferId(licenses: JsonArray?): String? {
        if (licenses == null || licenses.isEmpty()) return null
        val freeList = licenses.mapNotNull { it as? JsonObject }.filter { lic ->
            val isFree = (lic["isFree"] as? JsonPrimitive)?.booleanOrNull == true
            val pt = lic["priceTier"] as? JsonObject
            val price = ((pt?.get("price") ?: lic["price"]) as? JsonPrimitive)?.doubleOrNull
            val discountPct = ((pt?.get("discountPercentage") ?: lic["discountPercentage"]) as? JsonPrimitive)?.doubleOrNull
            val discountPrice = ((pt?.get("discountPrice") ?: lic["discountPrice"]) as? JsonPrimitive)?.doubleOrNull
            isFree || (price != null && price == 0.0) || (discountPct != null && discountPct >= 100.0) || (discountPrice != null && discountPrice == 0.0 && (price ?: 0.0) > 0.0)
        }
        if (freeList.isEmpty()) return null
        val chosen = freeList.firstOrNull {
            val n = "${(it["slug"] as? JsonPrimitive)?.contentOrNull} ${(it["name"] as? JsonPrimitive)?.contentOrNull}".lowercase()
            "professional" in n
        } ?: freeList.firstOrNull {
            val n = "${(it["slug"] as? JsonPrimitive)?.contentOrNull} ${(it["name"] as? JsonPrimitive)?.contentOrNull}".lowercase()
            "personal" in n
        } ?: freeList.first()

        return (chosen["offerId"] as? JsonPrimitive)?.contentOrNull
            ?: (chosen["offer_id"] as? JsonPrimitive)?.contentOrNull
    }

    suspend fun tryDirectAddToLibrary(meta: FabAssetMeta): FastClaimResult = withContext(Dispatchers.IO) {
        if (meta.isBundle) return@withContext FastClaimResult.FallbackToWebView("BUNDLE")
        val csrf = authManager.getCsrfToken() ?: return@withContext FastClaimResult.FallbackToWebView("NO_CSRF")
        val offerId = pickFreeOfferId(meta.licenses) ?: return@withContext FastClaimResult.FallbackToWebView("NO_OFFER_ID")

        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("offer_id", offerId)
            .build()

        val req = baseRequest("https://www.fab.com/i/listings/${meta.listingId}/add-to-library")
            .post(body)
            .header("x-csrftoken", csrf)
            .header("x-requested-with", "XMLHttpRequest")
            .build()

        try {
            client.newCall(req).execute().use { resp ->
                when {
                    resp.isSuccessful || resp.code == 204 -> FastClaimResult.Claimed
                    resp.code == 409 -> FastClaimResult.AlreadyOwned
                    else -> FastClaimResult.FallbackToWebView("HTTP_${resp.code}")
                }
            }
        } catch (e: Exception) {
            FastClaimResult.FallbackToWebView(e.message ?: "NETWORK_ERROR")
        }
    }
}
