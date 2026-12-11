package org.liberty.android.owf.data.export

import kotlinx.coroutines.test.runTest
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.liberty.android.owf.data.network.OkHttpResourceFetcher
import org.liberty.android.owf.domain.model.ResourceType
import org.liberty.android.owf.domain.model.SourceOrigin
import org.liberty.android.owf.domain.model.WebResource
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipInputStream

class ZipExporterTest {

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
    fun writeZipToStream_packagesByFolderDeduplicatesAndHandlesPartialFailures() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return when (request.url.encodedPath) {
                    "/a/logo.png" -> MockResponse.Builder()
                        .code(200)
                        .addHeader("Content-Type", "image/png")
                        .body("PNG_A")
                        .build()
                    "/b/logo.png" -> MockResponse.Builder()
                        .code(200)
                        .addHeader("Content-Type", "image/png")
                        .body("PNG_B")
                        .build()
                    "/audio/track.mp3" -> MockResponse.Builder()
                        .code(200)
                        .addHeader("Content-Type", "audio/mpeg")
                        .body("MP3_BYTES")
                        .build()
                    "/broken.mp4" -> MockResponse.Builder()
                        .code(404)
                        .build()
                    else -> MockResponse.Builder().code(404).build()
                }
            }
        }

        val base = server.url("/").toString()
        val resources = listOf(
            WebResource("1", "${base}a/logo.png", ResourceType.IMAGE, "logo.png", SourceOrigin.STATIC_HTML, "image/png", referrerUrl = base),
            WebResource("2", "${base}b/logo.png", ResourceType.IMAGE, "logo.png", SourceOrigin.STATIC_HTML, "image/png", referrerUrl = base),
            WebResource("3", "inline://script-1.js", ResourceType.JAVASCRIPT, "inline-script-1.js", SourceOrigin.INLINE, "application/javascript", inlineContent = "console.log(1);", referrerUrl = base),
            WebResource("4", "${base}broken.mp4", ResourceType.VIDEO, "broken.mp4", SourceOrigin.STATIC_HTML, "video/mp4", referrerUrl = base),
            WebResource("5", "inline://index.html", ResourceType.HTML, "index.html", SourceOrigin.STATIC_HTML, "text/html", inlineContent = "<html></html>", referrerUrl = base),
            WebResource("6", "${base}audio/track.mp3", ResourceType.AUDIO, "track.mp3", SourceOrigin.STATIC_HTML, "audio/mpeg", referrerUrl = base)
        )

        val zipBytesOut = ByteArrayOutputStream()
        val fetcher = OkHttpResourceFetcher(client = OkHttpClient())
        val progress = ZipExportWriter.writeZipToStream(
            resources = resources,
            sourceUrl = base,
            outputStream = zipBytesOut,
            fetcher = fetcher
        )

        assertTrue(progress.isFinished)
        assertEquals(5, progress.succeededCount)
        assertEquals(1, progress.failedItems.size)
        assertEquals("broken.mp4", progress.failedItems.first().displayName)

        val entries = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(zipBytesOut.toByteArray())).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                entries[entry.name] = String(zis.readBytes(), StandardCharsets.UTF_8)
                zis.closeEntry()
            }
        }

        assertEquals("PNG_A", entries["image/logo.png"])
        assertEquals("PNG_B", entries["image/logo_1.png"])
        assertEquals("MP3_BYTES", entries["audio/track.mp3"])
        assertEquals("console.log(1);", entries["javascript/inline-script-1.js"])
        assertEquals("<html></html>", entries["html/index.html"])
        assertFalse(entries.containsKey("video/broken.mp4"))

        val manifest = entries["manifest.txt"]
        assertNotNull(manifest)
        assertTrue(manifest!!.contains("Succeeded: 5"))
        assertTrue(manifest.contains("Failed: 1"))
        assertTrue(manifest.contains("broken.mp4"))
    }
}
