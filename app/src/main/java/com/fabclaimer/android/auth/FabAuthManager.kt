package com.fabclaimer.android.auth

import android.webkit.CookieManager
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

class FabAuthManager {
    fun getFabCookieHeader(): String {
        val cm = CookieManager.getInstance()
        return cm.getCookie("https://www.fab.com")
            ?: cm.getCookie("https://fab.com")
            ?: ""
    }

    fun getCsrfToken(): String? {
        val raw = getFabCookieHeader()
        if (raw.isBlank()) return null
        val pairs = raw.split(";").map { it.trim() }
        for (name in listOf("fab_csrftoken", "csrftoken")) {
            val match = pairs.firstOrNull { it.startsWith("$name=") }
            if (match != null) {
                return match.substringAfter("=").trim().ifBlank { null }
            }
        }
        return null
    }

    fun buildCookieJar(): CookieJar = object : CookieJar {
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            val cm = CookieManager.getInstance()
            val urlStr = url.toString()
            cookies.forEach { cookie ->
                cm.setCookie(urlStr, cookie.toString())
            }
            cm.flush()
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val raw = CookieManager.getInstance().getCookie(url.toString()) ?: return emptyList()
            return raw.split(";").mapNotNull { part ->
                val trimmed = part.trim()
                val eq = trimmed.indexOf('=')
                if (eq <= 0) return@mapNotNull null
                val name = trimmed.substring(0, eq).trim()
                val value = trimmed.substring(eq + 1).trim()
                try {
                    Cookie.Builder()
                        .name(name)
                        .value(value)
                        .domain(url.host)
                        .path("/")
                        .build()
                } catch (_: Exception) {
                    null
                }
            }
        }
    }
}
