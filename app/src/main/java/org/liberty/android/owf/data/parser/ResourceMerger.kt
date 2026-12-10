package org.liberty.android.owf.data.parser

import org.liberty.android.owf.domain.model.WebResource
import org.liberty.android.owf.domain.util.UrlNormalizer
import java.security.MessageDigest

object ResourceMerger {

    fun merge(vararg lists: List<WebResource>): List<WebResource> {
        val mergedByKey = LinkedHashMap<String, WebResource>()
        for (list in lists) {
            for (resource in list) {
                val key = dedupKey(resource)
                val existing = mergedByKey[key]
                if (existing == null) {
                    mergedByKey[key] = resource
                } else {
                    mergedByKey[key] = mergeEntry(existing, resource)
                }
            }
        }
        return mergedByKey.values.toList()
    }

    private fun dedupKey(resource: WebResource): String {
        val inline = resource.inlineContent
        if (inline != null && !resource.url.startsWith("http", ignoreCase = true)) {
            return "${resource.type.name}:inline:${sha256(inline)}"
        }
        val canonicalUrl = UrlNormalizer.canonicalizeForDedup(resource.url)
        return "${resource.type.name}:$canonicalUrl"
    }

    private fun mergeEntry(first: WebResource, second: WebResource): WebResource {
        return first.copy(
            mimeType = first.mimeType ?: second.mimeType,
            sizeBytes = first.sizeBytes ?: second.sizeBytes,
            inlineContent = first.inlineContent ?: second.inlineContent,
            posterUrl = first.posterUrl ?: second.posterUrl,
            dimensions = first.dimensions ?: second.dimensions,
            isStream = first.isStream || second.isStream,
            displayName = if (first.displayName.length >= second.displayName.length) {
                first.displayName
            } else {
                second.displayName
            }
        )
    }

    private fun sha256(content: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(content.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }
}
