package org.liberty.android.owf.data.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.liberty.android.owf.domain.model.WebResource
import org.liberty.android.owf.domain.util.DataUriParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

object HttpClientProvider {
    const val DEFAULT_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 15; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    val cookieJar = WebViewCookieJar()

    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .cookieJar(cookieJar)
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}

data class ResourcePayload(
    val bytes: ByteArray,
    val mimeType: String?,
    val contentLength: Long?
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ResourcePayload) return false
        return mimeType == other.mimeType && contentLength == other.contentLength && bytes.contentEquals(other.bytes)
    }

    override fun hashCode(): Int {
        var result = bytes.contentHashCode()
        result = 31 * result + (mimeType?.hashCode() ?: 0)
        result = 31 * result + (contentLength?.hashCode() ?: 0)
        return result
    }
}

data class TextPreviewResult(
    val text: String,
    val isTruncated: Boolean,
    val totalBytes: Long?
)

interface ResourceFetcher {
    suspend fun fetchBytes(resource: WebResource): ResourcePayload
    suspend fun fetchStream(
        resource: WebResource,
        consumer: suspend (inputStream: InputStream, mimeType: String?, contentLength: Long?) -> Unit
    )
    suspend fun fetchTextPreview(resource: WebResource, maxBytes: Int = 512 * 1024): TextPreviewResult
}

class OkHttpResourceFetcher(
    private val client: OkHttpClient = HttpClientProvider.client,
    private val userAgent: String = HttpClientProvider.DEFAULT_USER_AGENT
) : ResourceFetcher {

    override suspend fun fetchBytes(resource: WebResource): ResourcePayload = withContext(Dispatchers.IO) {
        var outPayload: ResourcePayload? = null
        fetchStream(resource) { input, mime, len ->
            val baos = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                baos.write(buffer, 0, read)
            }
            val bytes = baos.toByteArray()
            outPayload = ResourcePayload(
                bytes = bytes,
                mimeType = mime ?: resource.effectiveMimeType,
                contentLength = len ?: bytes.size.toLong()
            )
        }
        outPayload ?: throw IOException("Empty payload for ${resource.displayName}")
    }

    override suspend fun fetchStream(
        resource: WebResource,
        consumer: suspend (inputStream: InputStream, mimeType: String?, contentLength: Long?) -> Unit
    ) = withContext(Dispatchers.IO) {
        val inline = resource.inlineContent
        if (inline != null && !resource.url.startsWith("http", ignoreCase = true)) {
            val bytes = inline.toByteArray(StandardCharsets.UTF_8)
            ByteArrayInputStream(bytes).use { stream ->
                consumer(stream, resource.effectiveMimeType, bytes.size.toLong())
            }
            return@withContext
        }

        if (resource.url.startsWith("data:", ignoreCase = true)) {
            val parsed = DataUriParser.parse(resource.url)
                ?: throw IOException("Invalid data URI for ${resource.displayName}")
            ByteArrayInputStream(parsed.bytes).use { stream ->
                consumer(stream, parsed.mimeType, parsed.bytes.size.toLong())
            }
            return@withContext
        }

        // For main HTML or inline content where HTTP url exists but we already have cached HTML if network fails?
        // Actually try network first when URL is http(s), fallback to inlineContent if present on network error.
        val requestBuilder = Request.Builder()
            .url(resource.url)
            .header("User-Agent", userAgent)

        if (resource.referrerUrl.startsWith("http", ignoreCase = true) && resource.referrerUrl != resource.url) {
            requestBuilder.header("Referer", resource.referrerUrl)
        }

        val call = client.newCall(requestBuilder.build())
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    if (inline != null) {
                        val bytes = inline.toByteArray(StandardCharsets.UTF_8)
                        ByteArrayInputStream(bytes).use { stream ->
                            consumer(stream, resource.effectiveMimeType, bytes.size.toLong())
                        }
                        return@withContext
                    }
                    throw IOException("HTTP ${response.code} ${response.message}")
                }
                val body = response.body
                val contentType = response.header("Content-Type")?.substringBefore(';')?.trim()
                val contentLength = body.contentLength().takeIf { it >= 0 }
                body.byteStream().use { stream ->
                    consumer(stream, contentType ?: resource.effectiveMimeType, contentLength)
                }
            }
        } catch (e: IOException) {
            if (inline != null) {
                val bytes = inline.toByteArray(StandardCharsets.UTF_8)
                ByteArrayInputStream(bytes).use { stream ->
                    consumer(stream, resource.effectiveMimeType, bytes.size.toLong())
                }
                return@withContext
            }
            throw e
        }
    }

    override suspend fun fetchTextPreview(resource: WebResource, maxBytes: Int): TextPreviewResult =
        withContext(Dispatchers.IO) {
            val inline = resource.inlineContent
            if (inline != null) {
                val bytes = inline.toByteArray(StandardCharsets.UTF_8)
                return@withContext if (bytes.size > maxBytes) {
                    TextPreviewResult(
                        text = String(bytes, 0, maxBytes, StandardCharsets.UTF_8),
                        isTruncated = true,
                        totalBytes = bytes.size.toLong()
                    )
                } else {
                    TextPreviewResult(
                        text = inline,
                        isTruncated = false,
                        totalBytes = bytes.size.toLong()
                    )
                }
            }

            var previewResult: TextPreviewResult? = null
            fetchStream(resource) { stream, _, contentLength ->
                val baos = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var totalRead = 0
                var truncated = false
                while (totalRead < maxBytes) {
                    val toRead = minOf(buffer.size, maxBytes - totalRead)
                    val read = stream.read(buffer, 0, toRead)
                    if (read == -1) break
                    baos.write(buffer, 0, read)
                    totalRead += read
                }
                if (totalRead >= maxBytes && stream.read() != -1) {
                    truncated = true
                }
                previewResult = TextPreviewResult(
                    text = baos.toString(StandardCharsets.UTF_8.name()),
                    isTruncated = truncated,
                    totalBytes = contentLength
                )
            }
            previewResult ?: TextPreviewResult("", false, 0L)
        }
}
