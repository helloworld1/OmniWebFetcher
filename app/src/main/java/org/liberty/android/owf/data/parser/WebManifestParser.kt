package org.liberty.android.owf.data.parser

import org.json.JSONObject
import org.liberty.android.owf.domain.model.ResourceType
import org.liberty.android.owf.domain.model.SourceOrigin
import org.liberty.android.owf.domain.model.WebResource
import org.liberty.android.owf.domain.util.UrlNormalizer
import java.util.UUID

object WebManifestParser {

    fun parseIcons(
        manifestJson: String,
        manifestUrl: String,
        referrerUrl: String
    ): List<WebResource> {
        if (manifestJson.isBlank()) return emptyList()
        return try {
            val root = JSONObject(manifestJson)
            val icons = root.optJSONArray("icons") ?: return emptyList()
            val results = mutableListOf<WebResource>()
            for (i in 0 until icons.length()) {
                val icon = icons.optJSONObject(i) ?: continue
                val src = icon.optString("src").trim()
                if (src.isEmpty()) continue
                val resolved = UrlNormalizer.resolveUrl(manifestUrl, src) ?: continue
                val mime = icon.optString("type").trim().ifEmpty { null }
                val sizes = icon.optString("sizes").trim().ifEmpty { null }
                val fileName = resolved.substringBefore('?').substringAfterLast('/').ifBlank { "manifest-icon.png" }

                results += WebResource(
                    id = UUID.randomUUID().toString(),
                    url = resolved,
                    type = ResourceType.FAVICON,
                    displayName = fileName,
                    sourceOrigin = SourceOrigin.WEB_MANIFEST,
                    mimeType = mime,
                    dimensions = sizes,
                    referrerUrl = referrerUrl
                )
            }
            results
        } catch (_: Exception) {
            emptyList()
        }
    }
}
