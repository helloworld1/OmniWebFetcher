package org.liberty.android.owf.data.image

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class IcoDecoderTest {

    @Test
    fun parseEntriesAndExtractBestImagePayload_picksLargestEmbeddedPng() {
        val smallPng = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x01)
        val largePng = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x02, 0x03)

        val headerSize = 6 + 2 * 16
        val offset1 = headerSize
        val offset2 = headerSize + smallPng.size

        val out = ByteArrayOutputStream()
        // ICONDIR
        out.write(byteArrayOf(0x00, 0x00, 0x01, 0x00))
        out.write(shortLe(2))
        // Entry 1: 16x16
        out.write(iconDirEntry(16, 16, 32, smallPng.size, offset1))
        // Entry 2: 64x64
        out.write(iconDirEntry(64, 64, 32, largePng.size, offset2))
        out.write(smallPng)
        out.write(largePng)

        val icoBytes = out.toByteArray()
        assertTrue(IcoParser.isIcoHeader(icoBytes))
        assertFalse(IcoParser.isIcoHeader(smallPng))

        val entries = IcoParser.parseEntries(icoBytes)
        assertEquals(2, entries.size)
        assertEquals(64, entries[1].width)

        val extracted = IcoParser.extractBestImagePayload(icoBytes)
        assertNotNull(extracted)
        assertArrayEquals(largePng, extracted)
    }

    private fun shortLe(value: Int): ByteArray =
        ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN).putShort(value.toShort()).array()

    private fun intLe(value: Int): ByteArray =
        ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(value).array()

    private fun iconDirEntry(w: Int, h: Int, bpp: Int, size: Int, offset: Int): ByteArray {
        val buf = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
        buf.put(w.toByte())
        buf.put(h.toByte())
        buf.put(0)
        buf.put(0)
        buf.putShort(1)
        buf.putShort(bpp.toShort())
        buf.putInt(size)
        buf.putInt(offset)
        return buf.array()
    }
}
