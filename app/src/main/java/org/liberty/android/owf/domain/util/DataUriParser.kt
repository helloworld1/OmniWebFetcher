package org.liberty.android.owf.domain.util

import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Base64

data class DataUriPayload(
    val mimeType: String,
    val bytes: ByteArray,
    val isBase64: Boolean
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DataUriPayload) return false
        return mimeType == other.mimeType && isBase64 == other.isBase64 && bytes.contentEquals(other.bytes)
    }

    override fun hashCode(): Int {
        var result = mimeType.hashCode()
        result = 31 * result + bytes.contentHashCode()
        result = 31 * result + isBase64.hashCode()
        return result
    }
}

object DataUriParser {

    fun parse(uri: String): DataUriPayload? {
        if (!uri.startsWith("data:", ignoreCase = true)) return null
        val commaIndex = uri.indexOf(',')
        if (commaIndex < 5) return null

        val header = uri.substring(5, commaIndex)
        val rawData = uri.substring(commaIndex + 1)

        val parts = header.split(';').map { it.trim() }.filter { it.isNotEmpty() }
        val isBase64 = parts.any { it.equals("base64", ignoreCase = true) }
        val mimeType = parts.firstOrNull { !it.equals("base64", ignoreCase = true) && it.contains('/') }
            ?.lowercase()
            ?: "text/plain"

        val bytes = try {
            if (isBase64) {
                val sanitized = rawData.replace("\\s+".toRegex(), "")
                try {
                    Base64.getDecoder().decode(sanitized)
                } catch (_: IllegalArgumentException) {
                    Base64.getUrlDecoder().decode(sanitized)
                }
            } else {
                // Preserve literal '+' while percent-decoding UTF-8 data URIs
                val preserved = rawData.replace("+", "%2B")
                URLDecoder.decode(preserved, StandardCharsets.UTF_8.name())
                    .toByteArray(StandardCharsets.UTF_8)
            }
        } catch (_: Exception) {
            return null
        }

        return DataUriPayload(
            mimeType = mimeType,
            bytes = bytes,
            isBase64 = isBase64
        )
    }

    fun inferMimeType(uri: String): String? {
        if (!uri.startsWith("data:", ignoreCase = true)) return null
        val commaIndex = uri.indexOf(',')
        if (commaIndex < 5) return null
        val header = uri.substring(5, commaIndex)
        return header.split(';')
            .map { it.trim() }
            .firstOrNull { !it.equals("base64", ignoreCase = true) && it.contains('/') }
            ?.lowercase()
    }
}
