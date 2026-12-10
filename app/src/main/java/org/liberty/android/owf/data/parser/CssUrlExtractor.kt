package org.liberty.android.owf.data.parser

import org.liberty.android.owf.domain.model.ResourceType
import org.liberty.android.owf.domain.model.SourceOrigin
import org.liberty.android.owf.domain.model.WebResource
import org.liberty.android.owf.domain.util.DataUriParser
import org.liberty.android.owf.domain.util.FilenameSanitizer
import org.liberty.android.owf.domain.util.UrlNormalizer
import java.util.UUID

object CssUrlExtractor {

    private val urlRegex = Regex("""url\(\s*(?:"([^"]+)"|'([^']+)'|([^)"'\s]+))\s*\)""", RegexOption.IGNORE_CASE)

    private val fontExtensions = setOf("woff", "woff2", "ttf", "otf", "eot")
    private val imageExtensions = setOf("png", "jpg", "jpeg", "webp", "gif", "svg", "ico", "avif", "bmp", "tiff")

    fun extractImageResources(
        cssText: String,
        cssBaseUrl: String,
        referrerUrl: String,
        origin: SourceOrigin = SourceOrigin.CSS_RULE
    ): List<WebResource> {
        if (cssText.isBlank()) return emptyList()
        val results = mutableListOf<WebResource>()
        urlRegex.findAll(cssText).forEach { match ->
            val rawUrl = (match.groupValues[1].ifEmpty {
                match.groupValues[2].ifEmpty { match.groupValues[3] }
            }).trim()
            if (rawUrl.isEmpty()) return@forEach

            if (rawUrl.startsWith("data:", ignoreCase = true)) {
                val mime = DataUriParser.inferMimeType(rawUrl)
                if (mime != null && mime.startsWith("image/")) {
                    val ext = FilenameSanitizer.extensionForMime(mime) ?: "png"
                    results += WebResource(
                        id = UUID.randomUUID().toString(),
                        url = rawUrl,
                        type = ResourceType.IMAGE,
                        displayName = "css-inline-image.$ext",
                        sourceOrigin = origin,
                        mimeType = mime,
                        referrerUrl = referrerUrl
                    )
                }
                return@forEach
            }

            val resolved = UrlNormalizer.resolveUrl(cssBaseUrl, rawUrl) ?: return@forEach
            val pathNoQuery = resolved.substringBefore('?').substringBefore('#').lowercase()
            val ext = pathNoQuery.substringAfterLast('.', "")
            if (ext in fontExtensions) return@forEach
            if (ext == "css" || ext == "js" || ext == "html" || ext == "htm") return@forEach

            val looksLikeImage = ext in imageExtensions || ext.isEmpty()
            if (looksLikeImage) {
                val name = resolved.substringBefore('?').substringAfterLast('/').ifBlank { "css-asset" }
                results += WebResource(
                    id = UUID.randomUUID().toString(),
                    url = resolved,
                    type = ResourceType.IMAGE,
                    displayName = name,
                    sourceOrigin = origin,
                    mimeType = ext.takeIf { it in imageExtensions }?.let { mimeFromExt(it) },
                    referrerUrl = referrerUrl
                )
            }
        }
        return results
    }

    private fun mimeFromExt(ext: String): String? = when (ext) {
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "svg" -> "image/svg+xml"
        "ico" -> "image/x-icon"
        "avif" -> "image/avif"
        "bmp" -> "image/bmp"
        else -> null
    }
}
