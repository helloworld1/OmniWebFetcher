package org.liberty.android.owf.domain.util

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

object UrlNormalizer {

    private val ignoredSchemes = listOf(
        "javascript:",
        "mailto:",
        "tel:",
        "sms:",
        "about:",
        "cid:",
        "blob:"
    )

    fun normalizeUserInput(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null

        val withScheme = when {
            trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            trimmed.contains("://") -> return null
            trimmed.startsWith("//") -> "https:$trimmed"
            else -> "https://$trimmed"
        }

        val parsed = withScheme.toHttpUrlOrNull() ?: return null
        if (parsed.scheme !in listOf("http", "https")) return null
        if (parsed.host.isBlank()) return null

        return parsed.toString()
    }

    fun resolveUrl(baseUrl: String, rawUrl: String?): String? {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("#")) return null

        val lower = trimmed.lowercase()
        if (ignoredSchemes.any { lower.startsWith(it) }) return null
        if (lower.startsWith("data:")) return trimmed

        val base = baseUrl.toHttpUrlOrNull() ?: return null
        val resolved: HttpUrl = base.resolve(trimmed) ?: return null
        if (resolved.scheme !in listOf("http", "https")) return null
        return stripFragment(resolved.toString())
    }

    fun canonicalizeForDedup(url: String): String {
        val trimmed = url.trim()
        if (trimmed.startsWith("data:", ignoreCase = true)) {
            return trimmed
        }
        return stripFragment(trimmed)
    }

    fun extractOrigin(url: String): String? {
        val parsed = url.toHttpUrlOrNull() ?: return null
        val defaultPort = when (parsed.scheme) {
            "http" -> 80
            "https" -> 443
            else -> -1
        }
        return if (parsed.port != defaultPort && parsed.port > 0) {
            "${parsed.scheme}://${parsed.host}:${parsed.port}"
        } else {
            "${parsed.scheme}://${parsed.host}"
        }
    }

    fun extractHost(url: String): String? = url.toHttpUrlOrNull()?.host

    private fun stripFragment(url: String): String {
        val hashIndex = url.indexOf('#')
        return if (hashIndex >= 0) url.substring(0, hashIndex) else url
    }
}
