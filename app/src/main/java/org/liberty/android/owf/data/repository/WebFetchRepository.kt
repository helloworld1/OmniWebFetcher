package org.liberty.android.owf.data.repository

import android.content.Context
import org.liberty.android.owf.data.parser.ResourceMerger
import org.liberty.android.owf.data.parser.StaticHtmlExtractor
import org.liberty.android.owf.data.parser.WebViewCaptureEngine
import org.liberty.android.owf.domain.model.FetchResult

class WebFetchRepository(
    appContext: Context,
    private val staticHtmlExtractor: StaticHtmlExtractor = StaticHtmlExtractor()
) {
    private val webViewCaptureEngine = WebViewCaptureEngine(
        appContext = appContext.applicationContext,
        staticHtmlExtractor = staticHtmlExtractor
    )

    suspend fun fetchResources(
        normalizedUrl: String,
        renderJs: Boolean,
        onStatusUpdate: (String) -> Unit
    ): FetchResult {
        return if (!renderJs) {
            onStatusUpdate("Fetching page & parsing HTML/CSS…")
            staticHtmlExtractor.fetchAndExtract(normalizedUrl)
        } else {
            val jsResult = webViewCaptureEngine.capture(normalizedUrl, onStatusUpdate)
            // Also merge lightweight static extraction for meta tags/manifests/favicon fallback
            val staticResult = runCatching {
                staticHtmlExtractor.fetchAndExtract(jsResult.finalUrl)
            }.getOrNull()

            if (staticResult == null) {
                jsResult
            } else {
                jsResult.copy(
                    resources = ResourceMerger.merge(jsResult.resources, staticResult.resources),
                    pageTitle = jsResult.pageTitle ?: staticResult.pageTitle
                )
            }
        }
    }

    fun finishJsCaptureEarly() {
        webViewCaptureEngine.finishCaptureEarly()
    }
}
