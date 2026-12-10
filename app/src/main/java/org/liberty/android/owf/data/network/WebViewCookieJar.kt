package org.liberty.android.owf.data.network

import android.webkit.CookieManager
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import java.util.concurrent.ConcurrentHashMap

class WebViewCookieJar : CookieJar {

    private val fallbackStore = ConcurrentHashMap<String, List<Cookie>>()

    private val cookieManager: CookieManager? by lazy {
        try {
            CookieManager.getInstance()
        } catch (_: Throwable) {
            null
        }
    }

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isEmpty()) return
        val cm = cookieManager
        if (cm != null) {
            val urlStr = url.toString()
            cookies.forEach { cookie ->
                cm.setCookie(urlStr, cookie.toString())
            }
        } else {
            val existing = fallbackStore[url.host].orEmpty().associateBy { it.name }.toMutableMap()
            cookies.forEach { existing[it.name] = it }
            fallbackStore[url.host] = existing.values.toList()
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val cm = cookieManager
        if (cm != null) {
            val raw = cm.getCookie(url.toString()) ?: return emptyList()
            return raw.split(';')
                .mapNotNull { part ->
                    val trimmed = part.trim()
                    if (trimmed.isEmpty()) null
                    else Cookie.parse(url, trimmed)
                }
        }
        return fallbackStore[url.host].orEmpty()
    }

    fun cookieHeaderFor(url: String): String? {
        return try {
            cookieManager?.getCookie(url)
        } catch (_: Throwable) {
            null
        }
    }
}
