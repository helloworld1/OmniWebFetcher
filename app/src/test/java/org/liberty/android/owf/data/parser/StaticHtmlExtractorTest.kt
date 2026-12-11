package org.liberty.android.owf.data.parser

import kotlinx.coroutines.test.runTest
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.liberty.android.owf.domain.model.ResourceType
import org.liberty.android.owf.domain.model.SourceOrigin

class StaticHtmlExtractorTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.close()
    }

    @Test
    fun fetchAndExtract_discoversAllResourceTypesAndDeduplicates() = runTest {
        val html = """
            <!DOCTYPE html>
            <html>
            <head>
              <title>Sample Test Site</title>
              <link rel="icon" href="/icons/tab.png" sizes="32x32" type="image/png">
              <link rel="manifest" href="/manifest.json">
              <link rel="stylesheet" href="/styles/site.css">
              <link rel="preload" as="audio" href="/audio/theme.m4a" type="audio/mp4">
              <meta property="og:image" content="/img/og-card.jpg">
              <meta property="og:audio" content="/audio/og-theme.mp3">
              <style>
                .hero { background-image: url('/img/inline-bg.webp'); }
              </style>
              <script src="/js/app.js"></script>
              <script type="application/ld+json">{"@type":"WebSite"}</script>
              <script>console.log("hello inline");</script>
            </head>
            <body>
              <img src="/img/logo.png" width="120" height="40">
              <img data-src="/img/lazy.jpg" srcset="/img/logo.png 1x, /img/logo@2x.png 2x">
              <picture>
                <source srcset="/img/picture.avif 1x">
              </picture>
              <img src="data:image/png;base64,iVBORw0KGgo=">
              <svg width="24" height="24"><circle cx="12" cy="12" r="10"/></svg>
              <video poster="/img/poster.jpg" src="/video/clip.mp4">
                <source src="/video/clip.webm" type="video/webm">
              </video>
              <audio src="/audio/podcast.mp3">
                <source src="/audio/podcast.ogg" type="audio/ogg">
              </audio>
              <audio src="data:audio/mpeg;base64,SUQzAw=="></audio>
              <a href="/audio/bonus.wav">Download WAV</a>
              <a href="/video/stream.m3u8">HLS Stream</a>
              <iframe src="/embed/widget.html"></iframe>
              <iframe srcdoc="<p>Inline Frame</p>"></iframe>
            </body>
            </html>
        """.trimIndent()

        val css = """
            body { background: url("../img/css-bg.png"); }
            @font-face { src: url("/fonts/inter.woff2"); }
        """.trimIndent()

        val manifest = """
            {
              "name": "Test App",
              "icons": [
                { "src": "/icons/pwa-192.png", "sizes": "192x192", "type": "image/png" }
              ]
            }
        """.trimIndent()

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return when (request.url.encodedPath) {
                    "/" -> MockResponse.Builder()
                        .code(200)
                        .addHeader("Content-Type", "text/html; charset=utf-8")
                        .body(html)
                        .build()
                    "/styles/site.css" -> MockResponse.Builder()
                        .code(200)
                        .addHeader("Content-Type", "text/css")
                        .body(css)
                        .build()
                    "/manifest.json" -> MockResponse.Builder()
                        .code(200)
                        .addHeader("Content-Type", "application/json")
                        .body(manifest)
                        .build()
                    else -> MockResponse.Builder().code(404).build()
                }
            }
        }

        val extractor = StaticHtmlExtractor(client = OkHttpClient())
        val baseUrl = server.url("/").toString()
        val result = extractor.fetchAndExtract(baseUrl)

        assertEquals("Sample Test Site", result.pageTitle)
        assertFalse(result.usedJsRendering)

        val favicons = result.resources.filter { it.type == ResourceType.FAVICON }
        val images = result.resources.filter { it.type == ResourceType.IMAGE }
        val videos = result.resources.filter { it.type == ResourceType.VIDEO }
        val audios = result.resources.filter { it.type == ResourceType.AUDIO }
        val scripts = result.resources.filter { it.type == ResourceType.JAVASCRIPT }
        val htmls = result.resources.filter { it.type == ResourceType.HTML }

        // Favicons: link[rel=icon] + manifest icon
        assertTrue(favicons.any { it.url.endsWith("/icons/tab.png") })
        assertTrue(favicons.any { it.url.endsWith("/icons/pwa-192.png") && it.sourceOrigin == SourceOrigin.WEB_MANIFEST })

        // Images: logo.png deduplicated across src & srcset, lazy.jpg, logo@2x.png, picture.avif, og-card, inline-bg, css-bg, poster, data URI, inline SVG (fonts excluded)
        assertEquals(1, images.count { it.url.endsWith("/img/logo.png") })
        assertTrue(images.any { it.url.endsWith("/img/lazy.jpg") })
        assertTrue(images.any { it.url.endsWith("/img/logo@2x.png") })
        assertTrue(images.any { it.url.endsWith("/img/picture.avif") })
        assertTrue(images.any { it.url.endsWith("/img/og-card.jpg") })
        assertTrue(images.any { it.url.endsWith("/img/inline-bg.webp") })
        assertTrue(images.any { it.url.endsWith("/img/css-bg.png") })
        assertTrue(images.any { it.url.endsWith("/img/poster.jpg") })
        assertTrue(images.any { it.url.startsWith("data:image/png;base64") })
        assertTrue(images.any { it.sourceOrigin == SourceOrigin.INLINE && it.mimeType == "image/svg+xml" })
        assertFalse(result.resources.any { it.url.endsWith(".woff2") })

        // Videos: mp4, webm, m3u8 stream
        assertTrue(videos.any { it.url.endsWith("/video/clip.mp4") && !it.isStream })
        assertTrue(videos.any { it.url.endsWith("/video/clip.webm") && !it.isStream })
        assertTrue(videos.any { it.url.endsWith("/video/stream.m3u8") && it.isStream })

        // Audio: audio src/source, link preload, og:audio, a[href], data URI
        assertTrue(audios.any { it.url.endsWith("/audio/podcast.mp3") && !it.isStream })
        assertTrue(audios.any { it.url.endsWith("/audio/podcast.ogg") && it.mimeType == "audio/ogg" })
        assertTrue(audios.any { it.url.endsWith("/audio/theme.m4a") && it.mimeType == "audio/mp4" })
        assertTrue(audios.any { it.url.endsWith("/audio/og-theme.mp3") })
        assertTrue(audios.any { it.url.endsWith("/audio/bonus.wav") && it.mimeType == "audio/wav" })
        assertTrue(audios.any { it.url.startsWith("data:audio/mpeg;base64") && it.sourceOrigin == SourceOrigin.INLINE })

        // JavaScript: app.js + inline script (JSON-LD excluded!)
        assertEquals(2, scripts.size)
        assertTrue(scripts.any { it.url.endsWith("/js/app.js") })
        assertTrue(scripts.any { it.isInline && it.inlineContent?.contains("hello inline") == true })

        // HTML: main document, iframe src, iframe srcdoc
        assertEquals(3, htmls.size)
        assertTrue(htmls.any { it.url == baseUrl && it.inlineContent?.contains("Sample Test Site") == true })
        assertTrue(htmls.any { it.url.endsWith("/embed/widget.html") })
        assertTrue(htmls.any { it.isInline && it.inlineContent?.contains("Inline Frame") == true })
    }
}
