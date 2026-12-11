package org.liberty.android.owf.ui.components

import android.content.Context
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import coil3.request.crossfade
import org.liberty.android.owf.data.network.HttpClientProvider
import org.liberty.android.owf.domain.model.ResourceType
import org.liberty.android.owf.domain.model.WebResource
import org.liberty.android.owf.domain.util.DataUriParser
import java.nio.charset.StandardCharsets

object CoilRequestHelper {

    fun buildImageRequest(context: Context, resource: WebResource): ImageRequest? {
        val model: Any? = when {
            resource.type == ResourceType.AUDIO ||
                resource.type == ResourceType.JAVASCRIPT ||
                resource.type == ResourceType.HTML -> null
            resource.inlineContent != null &&
                (resource.effectiveMimeType == "image/svg+xml" || resource.displayName.endsWith(".svg", true)) -> {
                resource.inlineContent.toByteArray(StandardCharsets.UTF_8)
            }
            resource.url.startsWith("data:", ignoreCase = true) -> {
                DataUriParser.parse(resource.url)?.bytes
            }
            resource.type == ResourceType.VIDEO -> {
                when {
                    !resource.posterUrl.isNullOrBlank() -> resource.posterUrl
                    !resource.isStream && resource.url.startsWith("http", ignoreCase = true) -> resource.url
                    else -> null
                }
            }
            resource.url.startsWith("http", ignoreCase = true) -> resource.url
            else -> null
        }

        if (model == null) return null

        val builder = ImageRequest.Builder(context)
            .data(model)

        if (model is String && model.startsWith("http", ignoreCase = true)) {
            val headers = NetworkHeaders.Builder()
                .add("User-Agent", HttpClientProvider.DEFAULT_USER_AGENT)
                .apply {
                    if (resource.referrerUrl.startsWith("http", ignoreCase = true)) {
                        add("Referer", resource.referrerUrl)
                    }
                }
                .build()
            builder.httpHeaders(headers)
        }

        return builder.build()
    }
}
