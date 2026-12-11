package org.liberty.android.owf.data.parser

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import org.liberty.android.owf.data.network.HttpClientProvider
import org.liberty.android.owf.domain.model.FetchResult
import org.liberty.android.owf.domain.model.ResourceType
import org.liberty.android.owf.domain.model.SourceOrigin
import org.liberty.android.owf.domain.model.WebResource
import org.liberty.android.owf.domain.util.UrlNormalizer
import java.nio.charset.StandardCharsets
import java.util.Collections
import java.util.UUID
import kotlin.coroutines.resume

class WebViewCaptureEngine(
    private val appContext: Context,
    private val staticHtmlExtractor: StaticHtmlExtractor
) {

    companion object {
        private const val PAGE_LOAD_TIMEOUT_MS = 20_000L
        private const val SETTLE_DELAY_MS = 2_500L

        private val SNAPSHOT_JS = """
            (function() {
              try {
                var urls = { images: [], videos: [], audios: [], scripts: [], iframes: [], favicons: [] };
                document.querySelectorAll('img').forEach(function(el) {
                  var src = el.currentSrc || el.getAttribute('src') || '';
                  if (src) {
                    var dims = (el.naturalWidth > 0 && el.naturalHeight > 0) ? (el.naturalWidth + 'x' + el.naturalHeight) : null;
                    urls.images.push({ url: src, dimensions: dims });
                  }
                });
                document.querySelectorAll('video').forEach(function(v) {
                  var poster = v.getAttribute('poster') || '';
                  if (poster) urls.images.push({ url: poster, dimensions: null });
                  var src = v.currentSrc || v.getAttribute('src') || '';
                  if (src) urls.videos.push({ url: src, poster: poster || null });
                  v.querySelectorAll('source').forEach(function(s) {
                    if (s.src) urls.videos.push({ url: s.src, poster: poster || null });
                  });
                });
                document.querySelectorAll('audio').forEach(function(a) {
                  var src = a.currentSrc || a.getAttribute('src') || '';
                  if (src) urls.audios.push(src);
                  a.querySelectorAll('source').forEach(function(s) {
                    if (s.src) urls.audios.push(s.src);
                  });
                });
                document.querySelectorAll('script[src]').forEach(function(s) {
                  if (s.src) urls.scripts.push(s.src);
                });
                document.querySelectorAll('iframe[src]').forEach(function(f) {
                  if (f.src) urls.iframes.push(f.src);
                });
                document.querySelectorAll('link[rel*="icon"][href]').forEach(function(l) {
                  if (l.href) urls.favicons.push(l.href);
                });
                // Sample computed background images from visible elements (bounded to avoid huge loops)
                var allEls = document.querySelectorAll('*');
                var limit = Math.min(allEls.length, 400);
                for (var i = 0; i < limit; i++) {
                  var bg = getComputedStyle(allEls[i]).backgroundImage;
                  if (bg && bg !== 'none' && bg.indexOf('url(') !== -1) {
                    var m = bg.match(/url\(["']?([^"')]+)["']?\)/g);
                    if (m) {
                      m.forEach(function(item) {
                        var inner = item.replace(/^url\(["']?/, '').replace(/["']?\)$/, '');
                        if (inner) urls.images.push({ url: inner, dimensions: null });
                      });
                    }
                  }
                }
                return JSON.stringify({
                  finalUrl: window.location.href,
                  title: document.title || '',
                  html: document.documentElement ? document.documentElement.outerHTML : '',
                  assets: urls
                });
              } catch (e) {
                return JSON.stringify({ error: String(e) });
              }
            })();
        """.trimIndent()
    }

    @Volatile
    private var finishEarlyDeferred: CompletableDeferred<Unit>? = null

    fun finishCaptureEarly() {
        finishEarlyDeferred?.complete(Unit)
    }

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun capture(
        requestedUrl: String,
        onStatusUpdate: (String) -> Unit
    ): FetchResult {
        val earlySignal = CompletableDeferred<Unit>()
        finishEarlyDeferred = earlySignal

        val interceptedResources = Collections.synchronizedList(mutableListOf<WebResource>())
        val pageFinishedSignal = CompletableDeferred<Unit>()

        return withContext(Dispatchers.Main) {
            var webView: WebView? = null
            try {
                onStatusUpdate("Starting headless browser…")
                CookieManager.getInstance().setAcceptCookie(true)

                val wv = WebView(appContext).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.mediaPlaybackRequiresUserGesture = true
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    settings.userAgentString = HttpClientProvider.DEFAULT_USER_AGENT
                }
                webView = wv

                wv.webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): WebResourceResponse? {
                        val reqUrl = request?.url?.toString() ?: return null
                        if (reqUrl.startsWith("http", ignoreCase = true)) {
                            classifyInterceptedRequest(reqUrl, request.requestHeaders, requestedUrl)?.let {
                                interceptedResources += it
                            }
                        }
                        return null
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        pageFinishedSignal.complete(Unit)
                    }
                }

                onStatusUpdate("Loading page & executing scripts…")
                wv.loadUrl(requestedUrl)

                // Wait for page load or early finish signal
                withTimeoutOrNull(PAGE_LOAD_TIMEOUT_MS) {
                    select<Unit> {
                        pageFinishedSignal.onAwait {}
                        earlySignal.onAwait {}
                    }
                }

                if (!earlySignal.isCompleted) {
                    onStatusUpdate("Waiting for dynamic assets (tap Finish Capture to proceed now)…")
                    withTimeoutOrNull(SETTLE_DELAY_MS) {
                        earlySignal.await()
                    }
                }

                onStatusUpdate("Inspecting rendered DOM…")
                val rawJson = evaluateSnapshotJs(wv)
                val snapshot = parseSnapshotJson(rawJson, requestedUrl)

                val finalUrl = snapshot?.finalUrl?.takeIf { it.startsWith("http", ignoreCase = true) }
                    ?: wv.url
                    ?: requestedUrl

                // Sync WebView cookies so Coil/OkHttp downloads share the session
                CookieManager.getInstance().flush()

                val domParsedResult = snapshot?.html?.takeIf { it.isNotBlank() }?.let { renderedHtml ->
                    staticHtmlExtractor.extractFromHtml(
                        html = renderedHtml,
                        baseUrl = finalUrl,
                        requestedUrl = requestedUrl,
                        fetchExternalStylesAndManifests = false,
                        checkFallbackFavicon = false
                    )
                }

                val merged = ResourceMerger.merge(
                    domParsedResult?.resources.orEmpty(),
                    snapshot?.extraResources.orEmpty(),
                    interceptedResources.toList()
                )

                FetchResult(
                    requestedUrl = requestedUrl,
                    finalUrl = finalUrl,
                    pageTitle = snapshot?.title?.ifEmpty { null } ?: domParsedResult?.pageTitle,
                    resources = merged,
                    usedJsRendering = true
                )
            } finally {
                finishEarlyDeferred = null
                withContext(NonCancellable + Dispatchers.Main.immediate) {
                    webView?.apply {
                        stopLoading()
                        loadUrl("about:blank")
                        clearHistory()
                        removeAllViews()
                        destroy()
                    }
                }
            }
        }
    }

    private suspend fun evaluateSnapshotJs(webView: WebView): String? =
        withTimeoutOrNull(5_000L) {
            suspendCancellableCoroutine { cont ->
                webView.evaluateJavascript(SNAPSHOT_JS) { result ->
                    if (cont.isActive) cont.resume(result)
                }
            }
        }

    private data class SnapshotParsed(
        val finalUrl: String,
        val title: String,
        val html: String,
        val extraResources: List<WebResource>
    )

    private fun parseSnapshotJson(rawEvalResult: String?, fallbackUrl: String): SnapshotParsed? {
        if (rawEvalResult.isNullOrBlank() || rawEvalResult == "null") return null
        return try {
            // evaluateJavascript returns a JSON-encoded string literal
            val jsonString = if (rawEvalResult.startsWith("\"")) {
                org.json.JSONTokener(rawEvalResult).nextValue() as? String ?: return null
            } else {
                rawEvalResult
            }
            val root = JSONObject(jsonString)
            if (root.has("error")) return null

            val finalUrl = root.optString("finalUrl", fallbackUrl)
            val title = root.optString("title", "")
            val html = root.optString("html", "")
            val assets = root.optJSONObject("assets") ?: JSONObject()
            val extras = mutableListOf<WebResource>()

            assets.optJSONArray("images")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val resolved = UrlNormalizer.resolveUrl(finalUrl, obj.optString("url")) ?: continue
                    val dims = obj.optString("dimensions").takeIf { it.isNotBlank() && it != "null" }
                    extras += WebResource(
                        id = UUID.randomUUID().toString(),
                        url = resolved,
                        type = ResourceType.IMAGE,
                        displayName = resolved.substringBefore('?').substringAfterLast('/').ifBlank { "image.png" },
                        sourceOrigin = SourceOrigin.WEBVIEW_DOM,
                        dimensions = dims,
                        referrerUrl = finalUrl
                    )
                }
            }

            assets.optJSONArray("videos")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val resolved = UrlNormalizer.resolveUrl(finalUrl, obj.optString("url")) ?: continue
                    val poster = UrlNormalizer.resolveUrl(finalUrl, obj.optString("poster"))
                    val ext = resolved.substringBefore('?').substringAfterLast('.', "").lowercase()
                    extras += WebResource(
                        id = UUID.randomUUID().toString(),
                        url = resolved,
                        type = ResourceType.VIDEO,
                        displayName = resolved.substringBefore('?').substringAfterLast('/').ifBlank { "video.mp4" },
                        sourceOrigin = SourceOrigin.WEBVIEW_DOM,
                        posterUrl = poster,
                        isStream = ext == "m3u8" || ext == "mpd",
                        referrerUrl = finalUrl
                    )
                }
            }

            assets.optJSONArray("audios")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val resolved = UrlNormalizer.resolveUrl(finalUrl, arr.optString(i)) ?: continue
                    val ext = resolved.substringBefore('?').substringAfterLast('.', "").lowercase()
                    extras += WebResource(
                        id = UUID.randomUUID().toString(),
                        url = resolved,
                        type = ResourceType.AUDIO,
                        displayName = resolved.substringBefore('?').substringAfterLast('/').ifBlank { "audio.mp3" },
                        sourceOrigin = SourceOrigin.WEBVIEW_DOM,
                        isStream = ext == "m3u8" || ext == "mpd",
                        referrerUrl = finalUrl
                    )
                }
            }

            assets.optJSONArray("scripts")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val resolved = UrlNormalizer.resolveUrl(finalUrl, arr.optString(i)) ?: continue
                    extras += WebResource(
                        id = UUID.randomUUID().toString(),
                        url = resolved,
                        type = ResourceType.JAVASCRIPT,
                        displayName = resolved.substringBefore('?').substringAfterLast('/').ifBlank { "script.js" },
                        sourceOrigin = SourceOrigin.WEBVIEW_DOM,
                        mimeType = "application/javascript",
                        referrerUrl = finalUrl
                    )
                }
            }

            assets.optJSONArray("iframes")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val resolved = UrlNormalizer.resolveUrl(finalUrl, arr.optString(i)) ?: continue
                    extras += WebResource(
                        id = UUID.randomUUID().toString(),
                        url = resolved,
                        type = ResourceType.HTML,
                        displayName = resolved.substringBefore('?').substringAfterLast('/').ifBlank { "frame.html" },
                        sourceOrigin = SourceOrigin.WEBVIEW_DOM,
                        mimeType = "text/html",
                        referrerUrl = finalUrl
                    )
                }
            }

            assets.optJSONArray("favicons")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val resolved = UrlNormalizer.resolveUrl(finalUrl, arr.optString(i)) ?: continue
                    extras += WebResource(
                        id = UUID.randomUUID().toString(),
                        url = resolved,
                        type = ResourceType.FAVICON,
                        displayName = resolved.substringBefore('?').substringAfterLast('/').ifBlank { "favicon.ico" },
                        sourceOrigin = SourceOrigin.WEBVIEW_DOM,
                        referrerUrl = finalUrl
                    )
                }
            }

            SnapshotParsed(finalUrl, title, html, extras)
        } catch (_: Exception) {
            null
        }
    }

    private fun classifyInterceptedRequest(
        url: String,
        headers: Map<String, String>?,
        referrerUrl: String
    ): WebResource? {
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        val ext = path.substringAfterLast('.', "")
        val accept = headers?.entries
            ?.firstOrNull { it.key.equals("Accept", ignoreCase = true) }
            ?.value?.lowercase()
            .orEmpty()

        val type: ResourceType? = when {
            path.endsWith("/favicon.ico") || path.contains("apple-touch-icon") -> ResourceType.FAVICON
            ext in setOf("png", "jpg", "jpeg", "webp", "gif", "svg", "avif", "ico", "bmp") -> ResourceType.IMAGE
            ext in setOf("mp4", "webm", "mov", "m4v", "ogv", "m3u8", "mpd") -> ResourceType.VIDEO
            ext in setOf("mp3", "m4a", "aac", "ogg", "oga", "opus", "wav", "flac", "weba", "mid", "midi") -> ResourceType.AUDIO
            ext in setOf("js", "mjs") -> ResourceType.JAVASCRIPT
            ext in setOf("html", "htm") -> ResourceType.HTML
            accept.startsWith("image/") -> ResourceType.IMAGE
            accept.startsWith("video/") -> ResourceType.VIDEO
            accept.startsWith("audio/") -> ResourceType.AUDIO
            accept.contains("javascript") -> ResourceType.JAVASCRIPT
            else -> null
        }

        if (type == null) return null
        return WebResource(
            id = UUID.randomUUID().toString(),
            url = url,
            type = type,
            displayName = url.substringBefore('?').substringAfterLast('/').ifBlank { "asset.${type.defaultExtension}" },
            sourceOrigin = SourceOrigin.WEBVIEW_NETWORK,
            isStream = ext == "m3u8" || ext == "mpd",
            referrerUrl = referrerUrl
        )
    }
}
