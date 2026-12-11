package org.liberty.android.owf.data.parser

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.liberty.android.owf.data.network.HttpClientProvider
import org.liberty.android.owf.domain.model.FetchResult
import org.liberty.android.owf.domain.model.ResourceType
import org.liberty.android.owf.domain.model.SourceOrigin
import org.liberty.android.owf.domain.model.WebResource
import org.liberty.android.owf.domain.util.DataUriParser
import org.liberty.android.owf.domain.util.FilenameSanitizer
import org.liberty.android.owf.domain.util.UrlNormalizer
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.UUID

class StaticHtmlExtractor(
    private val client: OkHttpClient = HttpClientProvider.client,
    private val userAgent: String = HttpClientProvider.DEFAULT_USER_AGENT
) {

    companion object {
        private const val MAX_STYLESHEETS = 10
        private const val MAX_TEXT_FETCH_BYTES = 1024 * 1024 // 1 MB
        private const val MAX_MANIFEST_BYTES = 256 * 1024

        private val videoExtensions = setOf("mp4", "webm", "mov", "m4v", "ogv", "m3u8", "mpd")
        private val audioExtensions = setOf("mp3", "m4a", "aac", "ogg", "oga", "opus", "wav", "flac", "weba", "mid", "midi")
        private val streamExtensions = setOf("m3u8", "mpd")
        private val executableScriptTypes = setOf(
            "",
            "text/javascript",
            "application/javascript",
            "application/x-javascript",
            "text/ecmascript",
            "application/ecmascript",
            "module"
        )
        private val faviconRelTokens = setOf(
            "icon",
            "apple-touch-icon",
            "apple-touch-icon-precomposed",
            "mask-icon",
            "fluid-icon"
        )
    }

    suspend fun fetchAndExtract(requestedUrl: String): FetchResult = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(requestedUrl)
            .header("User-Agent", userAgent)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .build()

        val (finalUrl, html, contentType) = client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Server returned HTTP ${response.code} ${response.message}")
            }
            val actualUrl = response.request.url.toString()
            val bodyBytes = response.body.bytes()
            val mime = response.header("Content-Type")?.substringBefore(';')?.trim()
            val decoded = String(bodyBytes, StandardCharsets.UTF_8)
            Triple(actualUrl, decoded, mime)
        }

        extractFromHtml(
            html = html,
            baseUrl = finalUrl,
            requestedUrl = requestedUrl,
            mainMimeType = contentType,
            fetchExternalStylesAndManifests = true,
            checkFallbackFavicon = true
        )
    }

    suspend fun extractFromHtml(
        html: String,
        baseUrl: String,
        requestedUrl: String = baseUrl,
        mainMimeType: String? = "text/html",
        fetchExternalStylesAndManifests: Boolean = true,
        checkFallbackFavicon: Boolean = true
    ): FetchResult = withContext(Dispatchers.IO) {
        val warnings = mutableListOf<String>()
        val doc: Document = Jsoup.parse(html, baseUrl)
        val effectiveBaseUrl = doc.selectFirst("base[href]")
            ?.attr("href")
            ?.let { UrlNormalizer.resolveUrl(baseUrl, it) }
            ?: baseUrl

        val pageTitle = doc.title().trim().ifEmpty { null }
        val collected = mutableListOf<WebResource>()

        // 1. Main HTML document
        val mainDisplayName = UrlNormalizer.extractHost(baseUrl)?.let { host ->
            val seg = baseUrl.substringBefore('?').substringBefore('#').substringAfterLast('/')
            if (seg.contains('.')) seg else "$host.html"
        } ?: "index.html"

        collected += WebResource(
            id = UUID.randomUUID().toString(),
            url = baseUrl,
            type = ResourceType.HTML,
            displayName = mainDisplayName,
            sourceOrigin = SourceOrigin.STATIC_HTML,
            mimeType = mainMimeType ?: "text/html",
            sizeBytes = html.toByteArray(StandardCharsets.UTF_8).size.toLong(),
            inlineContent = html,
            referrerUrl = baseUrl
        )

        // 2. Favicons from <link>
        val manifestUrls = mutableListOf<String>()
        doc.select("link[href]").forEach { link ->
            val relAttr = link.attr("rel").lowercase()
            val relTokens = relAttr.split(Regex("\\s+")).filter { it.isNotEmpty() }.toSet()
            val href = link.attr("href")
            val resolved = UrlNormalizer.resolveUrl(effectiveBaseUrl, href) ?: return@forEach

            if (relTokens.any { it in faviconRelTokens }) {
                val typeAttr = link.attr("type").trim().ifEmpty { null }
                val sizesAttr = link.attr("sizes").trim().ifEmpty { null }
                collected += WebResource(
                    id = UUID.randomUUID().toString(),
                    url = resolved,
                    type = ResourceType.FAVICON,
                    displayName = fileNameFromUrl(resolved, "favicon.ico"),
                    sourceOrigin = SourceOrigin.STATIC_HTML,
                    mimeType = typeAttr ?: inferMimeFromUrl(resolved),
                    dimensions = sizesAttr,
                    referrerUrl = baseUrl
                )
            } else if ("manifest" in relTokens) {
                manifestUrls += resolved
            } else if ("preload" in relTokens && link.attr("as").equals("script", ignoreCase = true)) {
                collected += WebResource(
                    id = UUID.randomUUID().toString(),
                    url = resolved,
                    type = ResourceType.JAVASCRIPT,
                    displayName = fileNameFromUrl(resolved, "script.js"),
                    sourceOrigin = SourceOrigin.STATIC_HTML,
                    mimeType = "application/javascript",
                    referrerUrl = baseUrl
                )
            } else if ("preload" in relTokens && link.attr("as").equals("audio", ignoreCase = true)) {
                createAudioResource(
                    rawUrl = resolved,
                    explicitMime = link.attr("type").trim().ifEmpty { null },
                    effectiveBaseUrl = effectiveBaseUrl,
                    referrerUrl = baseUrl
                )?.let { collected += it }
            } else if ("modulepreload" in relTokens) {
                collected += WebResource(
                    id = UUID.randomUUID().toString(),
                    url = resolved,
                    type = ResourceType.JAVASCRIPT,
                    displayName = fileNameFromUrl(resolved, "module.js"),
                    sourceOrigin = SourceOrigin.STATIC_HTML,
                    mimeType = "application/javascript",
                    referrerUrl = baseUrl
                )
            }
        }

        // 3. Images: <img>, <picture><source>, <video poster>, og/twitter meta
        doc.select("img").forEach { img ->
            val w = img.attr("width").trim().toIntOrNull()
            val h = img.attr("height").trim().toIntOrNull()
            val dims = if (w != null && h != null && w > 0 && h > 0) "${w}x$h" else null

            listOf("src", "data-src", "data-original", "data-lazy-src").forEach { attrName ->
                val raw = img.attr(attrName)
                addImageCandidate(collected, raw, effectiveBaseUrl, baseUrl, dims)
            }
            listOf("srcset", "data-srcset").forEach { attrName ->
                parseSrcset(img.attr(attrName)).forEach { raw ->
                    addImageCandidate(collected, raw, effectiveBaseUrl, baseUrl, dims)
                }
            }
        }

        doc.select("picture source").forEach { source ->
            val rawSrc = source.attr("src")
            if (rawSrc.isNotBlank()) {
                addImageCandidate(collected, rawSrc, effectiveBaseUrl, baseUrl, null)
            }
            parseSrcset(source.attr("srcset")).forEach { raw ->
                addImageCandidate(collected, raw, effectiveBaseUrl, baseUrl, null)
            }
        }

        // 4. Inline <svg> elements
        var svgCounter = 1
        doc.select("svg").forEach { svg ->
            // Skip nested SVGs inside another SVG
            if (svg.parents().any { it.tagName().equals("svg", ignoreCase = true) }) return@forEach
            val svgClone = svg.clone()
            if (!svgClone.hasAttr("xmlns")) {
                svgClone.attr("xmlns", "http://www.w3.org/2000/svg")
            }
            val svgMarkup = svgClone.outerHtml()
            if (svgMarkup.isNotBlank()) {
                val idx = svgCounter++
                collected += WebResource(
                    id = UUID.randomUUID().toString(),
                    url = "inline://svg-$idx.svg",
                    type = ResourceType.IMAGE,
                    displayName = "inline-svg-$idx.svg",
                    sourceOrigin = SourceOrigin.INLINE,
                    mimeType = "image/svg+xml",
                    sizeBytes = svgMarkup.toByteArray(StandardCharsets.UTF_8).size.toLong(),
                    inlineContent = svgMarkup,
                    referrerUrl = baseUrl
                )
            }
        }

        // 5. Inline CSS <style> and style="" attributes
        doc.select("style").forEach { styleEl ->
            collected += CssUrlExtractor.extractImageResources(
                cssText = styleEl.data(),
                cssBaseUrl = effectiveBaseUrl,
                referrerUrl = baseUrl,
                origin = SourceOrigin.CSS_RULE
            )
        }
        doc.select("[style]").forEach { styledEl ->
            val styleAttr = styledEl.attr("style")
            if (styleAttr.contains("url(", ignoreCase = true)) {
                collected += CssUrlExtractor.extractImageResources(
                    cssText = styleAttr,
                    cssBaseUrl = effectiveBaseUrl,
                    referrerUrl = baseUrl,
                    origin = SourceOrigin.CSS_RULE
                )
            }
        }

        // 6. Videos: <video>, <video><source>, poster images, meta tags, video links
        doc.select("video").forEach { video ->
            val rawPoster = video.attr("poster")
            val resolvedPoster = UrlNormalizer.resolveUrl(effectiveBaseUrl, rawPoster)
            if (resolvedPoster != null) {
                addImageCandidate(collected, resolvedPoster, effectiveBaseUrl, baseUrl, null)
            }

            val videoSrc = UrlNormalizer.resolveUrl(effectiveBaseUrl, video.attr("src"))
            if (videoSrc != null) {
                collected += createVideoResource(videoSrc, null, resolvedPoster, baseUrl)
            }

            video.select("source[src]").forEach { source ->
                val src = UrlNormalizer.resolveUrl(effectiveBaseUrl, source.attr("src")) ?: return@forEach
                val type = source.attr("type").trim().ifEmpty { null }
                collected += createVideoResource(src, type, resolvedPoster, baseUrl)
            }
        }

        doc.select("a[href]").forEach { anchor ->
            val resolved = UrlNormalizer.resolveUrl(effectiveBaseUrl, anchor.attr("href")) ?: return@forEach
            val ext = extensionOfUrl(resolved)
            if (ext in videoExtensions) {
                collected += createVideoResource(resolved, inferMimeFromUrl(resolved), null, baseUrl)
            } else if (ext in audioExtensions) {
                createAudioResource(resolved, inferMimeFromUrl(resolved), effectiveBaseUrl, baseUrl)?.let {
                    collected += it
                }
            }
        }

        // 6b. Audio: <audio src>, <audio><source src>, and data:audio/* URIs
        doc.select("audio").forEach { audio ->
            val audioSrc = audio.attr("src").trim()
            if (audioSrc.isNotEmpty()) {
                createAudioResource(audioSrc, null, effectiveBaseUrl, baseUrl)?.let { collected += it }
            }
            audio.select("source[src]").forEach { source ->
                val src = source.attr("src").trim()
                if (src.isNotEmpty()) {
                    val type = source.attr("type").trim().ifEmpty { null }
                    createAudioResource(src, type, effectiveBaseUrl, baseUrl)?.let { collected += it }
                }
            }
        }

        // 7. Meta tags (og:image, twitter:image, og:video, og:audio)
        doc.select("meta[content]").forEach { meta ->
            val key = (meta.attr("property").ifEmpty { meta.attr("name") }).trim().lowercase()
            val content = meta.attr("content").trim()
            if (content.isEmpty()) return@forEach
            when (key) {
                "og:image", "og:image:url", "og:image:secure_url", "twitter:image", "twitter:image:src" -> {
                    addImageCandidate(collected, content, effectiveBaseUrl, baseUrl, null)
                }
                "og:video", "og:video:url", "og:video:secure_url", "twitter:player:stream" -> {
                    val resolved = UrlNormalizer.resolveUrl(effectiveBaseUrl, content)
                    if (resolved != null) {
                        collected += createVideoResource(resolved, inferMimeFromUrl(resolved), null, baseUrl)
                    }
                }
                "og:audio", "og:audio:url", "og:audio:secure_url" -> {
                    createAudioResource(content, inferMimeFromUrl(content), effectiveBaseUrl, baseUrl)?.let {
                        collected += it
                    }
                }
            }
        }

        // 8. Scripts (external & executable inline)
        var inlineScriptCounter = 1
        doc.select("script").forEach { script ->
            val src = script.attr("src").trim()
            if (src.isNotEmpty()) {
                val resolved = UrlNormalizer.resolveUrl(effectiveBaseUrl, src)
                if (resolved != null) {
                    collected += WebResource(
                        id = UUID.randomUUID().toString(),
                        url = resolved,
                        type = ResourceType.JAVASCRIPT,
                        displayName = fileNameFromUrl(resolved, "script.js"),
                        sourceOrigin = SourceOrigin.STATIC_HTML,
                        mimeType = script.attr("type").trim().ifEmpty { "application/javascript" },
                        referrerUrl = baseUrl
                    )
                }
            } else {
                val scriptType = script.attr("type").trim().lowercase()
                if (scriptType in executableScriptTypes) {
                    val code = script.data()
                    if (code.isNotBlank()) {
                        val idx = inlineScriptCounter++
                        collected += WebResource(
                            id = UUID.randomUUID().toString(),
                            url = "inline://script-$idx.js",
                            type = ResourceType.JAVASCRIPT,
                            displayName = "inline-script-$idx.js",
                            sourceOrigin = SourceOrigin.INLINE,
                            mimeType = "application/javascript",
                            sizeBytes = code.toByteArray(StandardCharsets.UTF_8).size.toLong(),
                            inlineContent = code,
                            referrerUrl = baseUrl
                        )
                    }
                }
            }
        }

        // 9. Iframes & Frames (HTML resources)
        var srcdocCounter = 1
        doc.select("iframe, frame").forEach { frame ->
            val srcdoc = frame.attr("srcdoc")
            if (srcdoc.isNotBlank()) {
                val idx = srcdocCounter++
                collected += WebResource(
                    id = UUID.randomUUID().toString(),
                    url = "inline://iframe-srcdoc-$idx.html",
                    type = ResourceType.HTML,
                    displayName = "iframe-srcdoc-$idx.html",
                    sourceOrigin = SourceOrigin.INLINE,
                    mimeType = "text/html",
                    sizeBytes = srcdoc.toByteArray(StandardCharsets.UTF_8).size.toLong(),
                    inlineContent = srcdoc,
                    referrerUrl = baseUrl
                )
            }
            val src = frame.attr("src").trim()
            if (src.isNotEmpty()) {
                val resolved = UrlNormalizer.resolveUrl(effectiveBaseUrl, src)
                if (resolved != null) {
                    collected += WebResource(
                        id = UUID.randomUUID().toString(),
                        url = resolved,
                        type = ResourceType.HTML,
                        displayName = fileNameFromUrl(resolved, "frame.html"),
                        sourceOrigin = SourceOrigin.STATIC_HTML,
                        mimeType = "text/html",
                        referrerUrl = baseUrl
                    )
                }
            }
        }

        // 10. Best-effort external CSS, Web Manifests, and /favicon.ico fallback
        if (fetchExternalStylesAndManifests) {
            val stylesheetUrls = doc.select("link[rel][href]")
                .filter { link ->
                    val tokens = link.attr("rel").lowercase().split(Regex("\\s+"))
                    "stylesheet" in tokens
                }
                .mapNotNull { UrlNormalizer.resolveUrl(effectiveBaseUrl, it.attr("href")) }
                .distinct()
                .take(MAX_STYLESHEETS)

            val semaphore = Semaphore(4)
            coroutineScope {
                val manifestJobs = manifestUrls.distinct().take(3).map { manifestUrl ->
                    async {
                        semaphore.withPermit {
                            fetchTextBestEffort(manifestUrl, baseUrl, MAX_MANIFEST_BYTES)?.let { json ->
                                WebManifestParser.parseIcons(json, manifestUrl, baseUrl)
                            }.orEmpty()
                        }
                    }
                }
                val cssJobs = stylesheetUrls.map { cssUrl ->
                    async {
                        semaphore.withPermit {
                            fetchTextBestEffort(cssUrl, baseUrl, MAX_TEXT_FETCH_BYTES)?.let { cssText ->
                                CssUrlExtractor.extractImageResources(
                                    cssText = cssText,
                                    cssBaseUrl = cssUrl,
                                    referrerUrl = baseUrl,
                                    origin = SourceOrigin.CSS_RULE
                                )
                            }.orEmpty()
                        }
                    }
                }
                manifestJobs.awaitAll().forEach { collected += it }
                cssJobs.awaitAll().forEach { collected += it }
            }
        }

        if (checkFallbackFavicon) {
            val hasFavicon = collected.any { it.type == ResourceType.FAVICON }
            val origin = UrlNormalizer.extractOrigin(baseUrl)
            if (!hasFavicon && origin != null) {
                val fallbackUrl = "$origin/favicon.ico"
                val verifiedMime = probeFaviconExists(fallbackUrl, baseUrl)
                if (verifiedMime != null) {
                    collected += WebResource(
                        id = UUID.randomUUID().toString(),
                        url = fallbackUrl,
                        type = ResourceType.FAVICON,
                        displayName = "favicon.ico",
                        sourceOrigin = SourceOrigin.STATIC_HTML,
                        mimeType = verifiedMime,
                        referrerUrl = baseUrl
                    )
                }
            }
        }

        FetchResult(
            requestedUrl = requestedUrl,
            finalUrl = baseUrl,
            pageTitle = pageTitle,
            resources = ResourceMerger.merge(collected),
            usedJsRendering = false,
            warnings = warnings
        )
    }

    private fun addImageCandidate(
        target: MutableList<WebResource>,
        rawUrl: String,
        effectiveBaseUrl: String,
        referrerUrl: String,
        dimensions: String?
    ) {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return

        if (trimmed.startsWith("data:", ignoreCase = true)) {
            val mime = DataUriParser.inferMimeType(trimmed) ?: "image/png"
            if (mime.startsWith("image/")) {
                val ext = FilenameSanitizer.extensionForMime(mime) ?: "png"
                target += WebResource(
                    id = UUID.randomUUID().toString(),
                    url = trimmed,
                    type = ResourceType.IMAGE,
                    displayName = "embedded-image.$ext",
                    sourceOrigin = SourceOrigin.INLINE,
                    mimeType = mime,
                    dimensions = dimensions,
                    referrerUrl = referrerUrl
                )
            }
            return
        }

        val resolved = UrlNormalizer.resolveUrl(effectiveBaseUrl, trimmed) ?: return
        target += WebResource(
            id = UUID.randomUUID().toString(),
            url = resolved,
            type = ResourceType.IMAGE,
            displayName = fileNameFromUrl(resolved, "image.png"),
            sourceOrigin = SourceOrigin.STATIC_HTML,
            mimeType = inferMimeFromUrl(resolved),
            dimensions = dimensions,
            referrerUrl = referrerUrl
        )
    }

    private fun createVideoResource(
        url: String,
        explicitMime: String?,
        posterUrl: String?,
        referrerUrl: String
    ): WebResource {
        val ext = extensionOfUrl(url)
        val mime = explicitMime ?: inferMimeFromUrl(url)
        val isStream = ext in streamExtensions ||
            mime?.contains("mpegurl", ignoreCase = true) == true ||
            mime?.contains("dash+xml", ignoreCase = true) == true
        return WebResource(
            id = UUID.randomUUID().toString(),
            url = url,
            type = ResourceType.VIDEO,
            displayName = fileNameFromUrl(url, if (isStream) "stream.$ext" else "video.mp4"),
            sourceOrigin = SourceOrigin.STATIC_HTML,
            mimeType = mime,
            posterUrl = posterUrl,
            isStream = isStream,
            referrerUrl = referrerUrl
        )
    }

    private fun createAudioResource(
        rawUrl: String,
        explicitMime: String?,
        effectiveBaseUrl: String,
        referrerUrl: String
    ): WebResource? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return null

        if (trimmed.startsWith("data:", ignoreCase = true)) {
            val mime = explicitMime?.takeIf { it.isNotBlank() }
                ?: DataUriParser.inferMimeType(trimmed)
                ?: "audio/mpeg"
            if (!mime.startsWith("audio/", ignoreCase = true)) return null
            val ext = FilenameSanitizer.extensionForMime(mime) ?: "mp3"
            return WebResource(
                id = UUID.randomUUID().toString(),
                url = trimmed,
                type = ResourceType.AUDIO,
                displayName = "embedded-audio.$ext",
                sourceOrigin = SourceOrigin.INLINE,
                mimeType = mime,
                referrerUrl = referrerUrl
            )
        }

        val resolved = UrlNormalizer.resolveUrl(effectiveBaseUrl, trimmed) ?: return null
        val ext = extensionOfUrl(resolved)
        val mime = explicitMime?.takeIf { it.isNotBlank() } ?: inferMimeFromUrl(resolved)
        val isStream = ext in streamExtensions ||
            mime?.contains("mpegurl", ignoreCase = true) == true ||
            mime?.contains("dash+xml", ignoreCase = true) == true
        val fallbackName = if (isStream) "stream.${ext.ifEmpty { "m3u8" }}" else "audio.mp3"
        return WebResource(
            id = UUID.randomUUID().toString(),
            url = resolved,
            type = ResourceType.AUDIO,
            displayName = fileNameFromUrl(resolved, fallbackName),
            sourceOrigin = SourceOrigin.STATIC_HTML,
            mimeType = mime,
            isStream = isStream,
            referrerUrl = referrerUrl
        )
    }

    internal fun parseSrcset(srcset: String): List<String> {
        val trimmed = srcset.trim()
        if (trimmed.isEmpty()) return emptyList()
        if (trimmed.startsWith("data:", ignoreCase = true) && !trimmed.contains(", data:", ignoreCase = true)) {
            return listOf(trimmed.substringBefore(' ').trim())
        }
        return trimmed.split(',')
            .mapNotNull { candidate ->
                val urlPart = candidate.trim().substringBefore(' ').substringBefore('\t').trim()
                if (urlPart.isEmpty() || urlPart.startsWith("base64,", ignoreCase = true)) null else urlPart
            }
    }

    private fun fetchTextBestEffort(url: String, referrerUrl: String, maxBytes: Int): String? {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                .header("Referer", referrerUrl)
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val stream = resp.body.byteStream()
                val buf = ByteArray(8192)
                val out = java.io.ByteArrayOutputStream()
                var total = 0
                while (total < maxBytes) {
                    val read = stream.read(buf, 0, minOf(buf.size, maxBytes - total))
                    if (read == -1) break
                    out.write(buf, 0, read)
                    total += read
                }
                out.toString(StandardCharsets.UTF_8.name())
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun probeFaviconExists(url: String, referrerUrl: String): String? {
        return try {
            val headReq = Request.Builder()
                .head()
                .url(url)
                .header("User-Agent", userAgent)
                .header("Referer", referrerUrl)
                .build()
            client.newCall(headReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val ct = resp.header("Content-Type")?.substringBefore(';')?.trim()?.lowercase()
                    if (ct == null || !ct.startsWith("text/html")) {
                        return ct ?: "image/x-icon"
                    }
                    return null
                }
                if (resp.code == 405 || resp.code == 501) {
                    // Fallback ranged GET for servers disallowing HEAD
                    val getReq = Request.Builder()
                        .get()
                        .url(url)
                        .header("User-Agent", userAgent)
                        .header("Referer", referrerUrl)
                        .header("Range", "bytes=0-15")
                        .build()
                    client.newCall(getReq).execute().use { getResp ->
                        if (getResp.isSuccessful) {
                            val ct = getResp.header("Content-Type")?.substringBefore(';')?.trim()?.lowercase()
                            if (ct == null || !ct.startsWith("text/html")) {
                                return ct ?: "image/x-icon"
                            }
                        }
                    }
                }
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun extensionOfUrl(url: String): String =
        url.substringBefore('?').substringBefore('#').substringAfterLast('.', "").lowercase()

    private fun fileNameFromUrl(url: String, fallback: String): String {
        val seg = url.substringBefore('?').substringBefore('#').substringAfterLast('/')
        return seg.ifBlank { fallback }
    }

    private fun inferMimeFromUrl(url: String): String? = when (extensionOfUrl(url)) {
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "svg" -> "image/svg+xml"
        "ico" -> "image/x-icon"
        "avif" -> "image/avif"
        "mp4" -> "video/mp4"
        "webm" -> "video/webm"
        "mov" -> "video/quicktime"
        "m4v" -> "video/x-m4v"
        "ogv" -> "video/ogg"
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "aac" -> "audio/aac"
        "ogg", "oga" -> "audio/ogg"
        "opus" -> "audio/opus"
        "wav" -> "audio/wav"
        "flac" -> "audio/flac"
        "weba" -> "audio/webm"
        "mid", "midi" -> "audio/midi"
        "m3u8" -> "application/vnd.apple.mpegurl"
        "mpd" -> "application/dash+xml"
        "js", "mjs" -> "application/javascript"
        "html", "htm" -> "text/html"
        else -> null
    }
}
