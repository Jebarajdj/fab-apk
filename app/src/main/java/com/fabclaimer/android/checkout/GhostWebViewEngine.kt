package com.fabclaimer.android.checkout

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import com.fabclaimer.android.network.FabApiClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

sealed class GhostClaimResult {
    object Claimed : GhostClaimResult()
    object AlreadyOwned : GhostClaimResult()
    data class Failed(val reason: String) : GhostClaimResult()
}

class GhostWebViewEngine(
    private val context: Context,
    private val api: FabApiClient
) {
    private val _activeCaptchaWebView = MutableStateFlow<WebView?>(null)
    val activeCaptchaWebView: StateFlow<WebView?> = _activeCaptchaWebView

    private val automationJs: String by lazy {
        context.assets.open("fab_ghost_automation.js").bufferedReader().use { it.readText() }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createConfiguredWebView(onFinished: (WebView) -> Unit): WebView {
        val wv = WebView(context)
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true)
        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            javaScriptCanOpenWindowsAutomatically = true
            userAgentString = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        }
        wv.webChromeClient = WebChromeClient()
        wv.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String?) {
                super.onPageFinished(view, url)
                onFinished(view)
            }
        }
        return wv
    }

    suspend fun scrapeTop3Promos(): List<Pair<Boolean, String>> = withContext(Dispatchers.Main) {
        val deferred = CompletableDeferred<List<Pair<Boolean, String>>>()
        var wv: WebView? = null
        try {
            wv = createConfiguredWebView { view ->
                view.evaluateJavascript(automationJs, null)
            }
            wv.addJavascriptInterface(object {
                @JavascriptInterface
                fun onPromosScraped(jsonStr: String) {
                    if (deferred.isCompleted) return
                    val list = try {
                        Json.parseToJsonElement(jsonStr).jsonArray.mapNotNull { el ->
                            val raw = el.jsonPrimitive.content
                            val parts = raw.split(":")
                            if (parts.size == 2) (parts[0] == "bundles") to parts[1] else null
                        }
                    } catch (_: Exception) {
                        emptyList()
                    }
                    deferred.complete(list)
                }
            }, "FabAndroidBridge")

            wv.loadUrl("https://www.fab.com/limited-time-free")
            withTimeoutOrNull(25_000L) { deferred.await() } ?: emptyList()
        } finally {
            wv?.stopLoading()
            wv?.destroy()
        }
    }

    suspend fun claimViaGhostWebView(
        url: String,
        verifyIds: List<String>,
        scope: CoroutineScope
    ): GhostClaimResult = withContext(Dispatchers.Main) {
        val deferred = CompletableDeferred<GhostClaimResult>()
        var buyClicked = false
        var pollJob: Job? = null
        var wv: WebView? = null

        fun finish(res: GhostClaimResult) {
            if (!deferred.isCompleted) {
                pollJob?.cancel()
                _activeCaptchaWebView.value = null
                deferred.complete(res)
            }
        }

        try {
            wv = createConfiguredWebView { view ->
                view.evaluateJavascript(automationJs, null)
            }
            val currentWv = wv
            wv.addJavascriptInterface(object {
                @JavascriptInterface
                fun onBuyClicked() {
                    buyClicked = true
                    if (pollJob == null && verifyIds.isNotEmpty()) {
                        pollJob = scope.launch(Dispatchers.IO) {
                            while (isActive && !deferred.isCompleted) {
                                delay(1500L)
                                val owned = api.checkOwnershipBatch(verifyIds)
                                if (verifyIds.any { it in owned }) {
                                    finish(GhostClaimResult.Claimed)
                                    break
                                }
                            }
                        }
                    }
                }

                @JavascriptInterface
                fun onCheckoutComplete(source: String) {
                    if (source == "dom_library" && buyClicked) {
                        finish(GhostClaimResult.Claimed)
                        return
                    }
                    scope.launch(Dispatchers.IO) {
                        if (verifyIds.isNotEmpty()) {
                            val ok = api.verifyOwnershipWithBackoff(verifyIds, listOf(1000L, 2000L, 3000L))
                            if (ok) finish(GhostClaimResult.Claimed)
                        } else if (buyClicked) {
                            delay(2500L)
                            finish(GhostClaimResult.Claimed)
                        }
                    }
                }

                @JavascriptInterface
                fun onAlreadyOwned() {
                    if (buyClicked) finish(GhostClaimResult.Claimed)
                    else finish(GhostClaimResult.AlreadyOwned)
                }

                @JavascriptInterface
                fun onCheckoutFailed(reason: String) {
                    finish(GhostClaimResult.Failed(reason))
                }

                @JavascriptInterface
                fun onCloudflareSos() {
                    _activeCaptchaWebView.value = currentWv
                }

                @JavascriptInterface
                fun onCloudflareSolved() {
                    _activeCaptchaWebView.value = null
                }
            }, "FabAndroidBridge")

            wv.loadUrl(url)
            withTimeoutOrNull(60_000L) { deferred.await() } ?: GhostClaimResult.Failed("TIMEOUT")
        } finally {
            pollJob?.cancel()
            _activeCaptchaWebView.value = null
            wv?.stopLoading()
            wv?.destroy()
        }
    }
}
