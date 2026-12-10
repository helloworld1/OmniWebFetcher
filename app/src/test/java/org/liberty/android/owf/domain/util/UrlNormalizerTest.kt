package org.liberty.android.owf.domain.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UrlNormalizerTest {

    @Test
    fun normalizeUserInput_prependsHttpsWhenMissingScheme() {
        assertEquals("https://example.com/", UrlNormalizer.normalizeUserInput("example.com"))
        assertEquals("https://example.com/path?a=1", UrlNormalizer.normalizeUserInput("  example.com/path?a=1  "))
        assertEquals("http://localhost:8080/test", UrlNormalizer.normalizeUserInput("http://localhost:8080/test"))
    }

    @Test
    fun normalizeUserInput_rejectsInvalidOrUnsupportedSchemes() {
        assertNull(UrlNormalizer.normalizeUserInput(""))
        assertNull(UrlNormalizer.normalizeUserInput("   "))
        assertNull(UrlNormalizer.normalizeUserInput("ftp://example.com"))
        assertNull(UrlNormalizer.normalizeUserInput("javascript:alert(1)"))
    }

    @Test
    fun resolveUrl_handlesRelativeProtocolRelativeDataAndIgnoresFragments() {
        val base = "https://cdn.example.com/blog/post.html"
        assertEquals("https://cdn.example.com/blog/img.png", UrlNormalizer.resolveUrl(base, "img.png"))
        assertEquals("https://cdn.example.com/assets/app.js", UrlNormalizer.resolveUrl(base, "/assets/app.js#top"))
        assertEquals("https://other.com/video.mp4", UrlNormalizer.resolveUrl(base, "//other.com/video.mp4"))
        assertEquals("data:image/png;base64,AAAA", UrlNormalizer.resolveUrl(base, "data:image/png;base64,AAAA"))
        assertNull(UrlNormalizer.resolveUrl(base, "#section-2"))
        assertNull(UrlNormalizer.resolveUrl(base, "mailto:test@example.com"))
        assertNull(UrlNormalizer.resolveUrl(base, "javascript:void(0)"))
    }

    @Test
    fun canonicalizeForDedup_stripsFragments() {
        assertEquals(
            "https://example.com/app.js?v=2",
            UrlNormalizer.canonicalizeForDedup("https://example.com/app.js?v=2#line10")
        )
    }

    @Test
    fun extractOrigin_preservesCustomPorts() {
        assertEquals("https://example.com", UrlNormalizer.extractOrigin("https://example.com/foo/bar"))
        assertEquals("http://localhost:8080", UrlNormalizer.extractOrigin("http://localhost:8080/api"))
    }
}
