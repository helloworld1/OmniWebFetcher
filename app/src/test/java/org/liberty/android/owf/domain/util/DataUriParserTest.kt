package org.liberty.android.owf.domain.util

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets

class DataUriParserTest {

    @Test
    fun parse_decodesBase64AndUtf8DataUris() {
        val base64Uri = "data:image/png;base64,aGVsbG8="
        val parsed = DataUriParser.parse(base64Uri)
        assertNotNull(parsed)
        assertEquals("image/png", parsed!!.mimeType)
        assertTrue(parsed.isBase64)
        assertArrayEquals("hello".toByteArray(StandardCharsets.UTF_8), parsed.bytes)

        val svgUri = "data:image/svg+xml;utf8,%3Csvg%20xmlns%3D%22http%3A%2F%2Fwww.w3.org%2F2000%2Fsvg%22%3E%3C%2Fsvg%3E"
        val svgParsed = DataUriParser.parse(svgUri)
        assertNotNull(svgParsed)
        assertEquals("image/svg+xml", svgParsed!!.mimeType)
        assertEquals(
            "<svg xmlns=\"http://www.w3.org/2000/svg\"></svg>",
            String(svgParsed.bytes, StandardCharsets.UTF_8)
        )
    }

    @Test
    fun parse_returnsNullForInvalidDataUri() {
        assertNull(DataUriParser.parse("https://example.com/a.png"))
        assertNull(DataUriParser.parse("data:invalid_no_comma"))
    }
}
