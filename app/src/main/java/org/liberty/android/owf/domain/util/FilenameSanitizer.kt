package org.liberty.android.owf.domain.util

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.liberty.android.owf.domain.model.ResourceType
import org.liberty.android.owf.domain.model.WebResource

object FilenameSanitizer {

    private val illegalCharsRegex = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]+")
    private val multiUnderscoreRegex = Regex("_+")

    private val mimeToExtension = mapOf(
        "image/png" to "png",
        "image/jpeg" to "jpg",
        "image/jpg" to "jpg",
        "image/webp" to "webp",
        "image/gif" to "gif",
        "image/svg+xml" to "svg",
        "image/x-icon" to "ico",
        "image/vnd.microsoft.icon" to "ico",
        "image/ico" to "ico",
        "image/avif" to "avif",
        "image/bmp" to "bmp",
        "image/tiff" to "tiff",
        "video/mp4" to "mp4",
        "video/webm" to "webm",
        "video/quicktime" to "mov",
        "video/x-m4v" to "m4v",
        "video/ogg" to "ogv",
        "application/x-mpegurl" to "m3u8",
        "application/vnd.apple.mpegurl" to "m3u8",
        "audio/mpegurl" to "m3u8",
        "application/dash+xml" to "mpd",
        "audio/mpeg" to "mp3",
        "audio/mp3" to "mp3",
        "audio/mp4" to "m4a",
        "audio/x-m4a" to "m4a",
        "audio/aac" to "aac",
        "audio/ogg" to "ogg",
        "audio/opus" to "opus",
        "audio/wav" to "wav",
        "audio/x-wav" to "wav",
        "audio/wave" to "wav",
        "audio/flac" to "flac",
        "audio/x-flac" to "flac",
        "audio/webm" to "weba",
        "audio/midi" to "mid",
        "audio/x-midi" to "mid",
        "application/javascript" to "js",
        "text/javascript" to "js",
        "application/x-javascript" to "js",
        "application/ecmascript" to "js",
        "text/ecmascript" to "js",
        "text/html" to "html",
        "application/xhtml+xml" to "xhtml"
    )

    private val knownExtensions = setOf(
        "ico", "png", "jpg", "jpeg", "webp", "gif", "svg", "avif", "bmp", "tiff",
        "mp4", "webm", "mov", "m4v", "ogv", "m3u8", "mpd",
        "mp3", "m4a", "aac", "ogg", "oga", "opus", "wav", "flac", "weba", "mid", "midi",
        "js", "mjs", "cjs",
        "html", "htm", "xhtml"
    )

    fun extensionForMime(mimeType: String?): String? {
        val clean = mimeType?.substringBefore(';')?.trim()?.lowercase() ?: return null
        return mimeToExtension[clean]
    }

    fun deriveFilename(resource: WebResource): String {
        val fromUrl = if (resource.url.startsWith("http", ignoreCase = true)) {
            extractSegmentFromHttpUrl(resource.url)
        } else {
            null
        }

        val rawCandidate = when {
            !fromUrl.isNullOrBlank() -> fromUrl
            resource.displayName.isNotBlank() -> resource.displayName
            else -> defaultBaseName(resource.type)
        }

        val sanitized = sanitizeFilename(rawCandidate)
        val expectedExt = extensionForMime(resource.mimeType) ?: resource.type.defaultExtension
        val dotIdx = sanitized.lastIndexOf('.')

        return if (dotIdx in 1 until sanitized.length - 1) {
            val ext = sanitized.substring(dotIdx + 1).lowercase()
            if (ext in knownExtensions || ext.length in 2..5) {
                sanitized
            } else {
                appendExtension(sanitized, expectedExt)
            }
        } else {
            appendExtension(sanitized.trimEnd('.'), expectedExt)
        }
    }

    fun sanitizeFilename(raw: String, maxLength: Int = 120): String {
        val cleaned = raw
            .trim()
            .replace(illegalCharsRegex, "_")
            .replace(multiUnderscoreRegex, "_")
            .trim('.', '_', ' ')

        if (cleaned.isEmpty()) return "file"

        if (cleaned.length <= maxLength) return cleaned

        val dotIdx = cleaned.lastIndexOf('.')
        return if (dotIdx in 1 until cleaned.length - 1) {
            val ext = cleaned.substring(dotIdx)
            val baseLimit = (maxLength - ext.length).coerceAtLeast(8)
            cleaned.substring(0, dotIdx.coerceAtMost(baseLimit)) + ext
        } else {
            cleaned.substring(0, maxLength)
        }
    }

    private fun extractSegmentFromHttpUrl(url: String): String? {
        val parsed = url.toHttpUrlOrNull() ?: return null
        val segment = parsed.pathSegments.lastOrNull { it.isNotBlank() } ?: return null
        return segment
    }

    private fun defaultBaseName(type: ResourceType): String = when (type) {
        ResourceType.FAVICON -> "favicon.ico"
        ResourceType.IMAGE -> "image.png"
        ResourceType.VIDEO -> "video.mp4"
        ResourceType.AUDIO -> "audio.mp3"
        ResourceType.JAVASCRIPT -> "script.js"
        ResourceType.HTML -> "index.html"
    }

    private fun appendExtension(base: String, ext: String): String {
        val safeBase = base.ifBlank { "file" }
        val maxBaseLen = (120 - ext.length - 1).coerceAtLeast(8)
        val trimmedBase = if (safeBase.length > maxBaseLen) safeBase.substring(0, maxBaseLen) else safeBase
        return "$trimmedBase.$ext"
    }

    class UniqueNameGenerator {
        private val usedLowercase = mutableSetOf<String>()

        @Synchronized
        fun nextUnique(desiredFilename: String): String {
            val sanitized = sanitizeFilename(desiredFilename)
            if (usedLowercase.add(sanitized.lowercase())) {
                return sanitized
            }

            val dotIdx = sanitized.lastIndexOf('.')
            val (base, ext) = if (dotIdx in 1 until sanitized.length - 1) {
                sanitized.substring(0, dotIdx) to sanitized.substring(dotIdx)
            } else {
                sanitized to ""
            }

            var index = 1
            while (true) {
                val suffix = "_$index"
                val maxBase = (120 - ext.length - suffix.length).coerceAtLeast(4)
                val trimmedBase = if (base.length > maxBase) base.substring(0, maxBase) else base
                val candidate = "$trimmedBase$suffix$ext"
                if (usedLowercase.add(candidate.lowercase())) {
                    return candidate
                }
                index++
            }
        }
    }
}
