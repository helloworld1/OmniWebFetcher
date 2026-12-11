package org.liberty.android.owf.domain.util

import org.junit.Assert.assertEquals
import org.junit.Test
import org.liberty.android.owf.domain.model.ResourceType
import org.liberty.android.owf.domain.model.SourceOrigin
import org.liberty.android.owf.domain.model.WebResource

class FilenameSanitizerTest {

    @Test
    fun deriveFilename_usesUrlSegmentOrInfersExtensionFromMime() {
        val imageRes = WebResource(
            id = "1",
            url = "https://example.com/media/hero-banner.webp?w=1200",
            type = ResourceType.IMAGE,
            displayName = "hero-banner.webp",
            sourceOrigin = SourceOrigin.STATIC_HTML,
            mimeType = "image/webp",
            referrerUrl = "https://example.com"
        )
        assertEquals("hero-banner.webp", FilenameSanitizer.deriveFilename(imageRes))

        val extensionlessRes = WebResource(
            id = "2",
            url = "https://example.com/avatar?id=42",
            type = ResourceType.IMAGE,
            displayName = "avatar",
            sourceOrigin = SourceOrigin.STATIC_HTML,
            mimeType = "image/svg+xml; charset=utf-8",
            referrerUrl = "https://example.com"
        )
        assertEquals("avatar.svg", FilenameSanitizer.deriveFilename(extensionlessRes))

        val audioUrlRes = WebResource(
            id = "3",
            url = "https://example.com/audio/podcast-ep1.mp3?token=abc",
            type = ResourceType.AUDIO,
            displayName = "podcast-ep1.mp3",
            sourceOrigin = SourceOrigin.STATIC_HTML,
            mimeType = "audio/mpeg",
            referrerUrl = "https://example.com"
        )
        assertEquals("podcast-ep1.mp3", FilenameSanitizer.deriveFilename(audioUrlRes))

        val extensionlessAudioRes = WebResource(
            id = "4",
            url = "https://example.com/listen?track=9",
            type = ResourceType.AUDIO,
            displayName = "listen",
            sourceOrigin = SourceOrigin.STATIC_HTML,
            mimeType = "audio/mp4",
            referrerUrl = "https://example.com"
        )
        assertEquals("listen.m4a", FilenameSanitizer.deriveFilename(extensionlessAudioRes))
    }

    @Test
    fun sanitizeFilename_replacesIllegalCharsAndBoundsLength() {
        val sanitized = FilenameSanitizer.sanitizeFilename("my:file*name?/with\\bad|chars.png")
        assertEquals("my_file_name_with_bad_chars.png", sanitized)

        val longName = "a".repeat(160) + ".javascript"
        val bounded = FilenameSanitizer.sanitizeFilename(longName, maxLength = 120)
        assertEquals(120, bounded.length)
        assert(bounded.endsWith(".javascript"))
    }

    @Test
    fun uniqueNameGenerator_deduplicatesCaseInsensitively() {
        val gen = FilenameSanitizer.UniqueNameGenerator()
        assertEquals("Logo.png", gen.nextUnique("Logo.png"))
        assertEquals("logo_1.png", gen.nextUnique("logo.png"))
        assertEquals("LOGO_2.png", gen.nextUnique("LOGO.png"))
        assertEquals("script.js", gen.nextUnique("script.js"))
    }
}
