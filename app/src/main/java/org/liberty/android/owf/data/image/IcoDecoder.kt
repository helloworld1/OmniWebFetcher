package org.liberty.android.owf.data.image

import android.graphics.BitmapFactory
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DecodeResult
import coil3.decode.Decoder
import coil3.decode.ImageSource
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class IcoEntry(
    val width: Int,
    val height: Int,
    val bitCount: Int,
    val bytesInRes: Int,
    val imageOffset: Int
)

object IcoParser {

    private val icoMagic = byteArrayOf(0x00, 0x00, 0x01, 0x00)
    private val pngSignature = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    )

    fun isIcoHeader(header: ByteArray): Boolean {
        return header.size >= 4 &&
            header[0] == icoMagic[0] &&
            header[1] == icoMagic[1] &&
            header[2] == icoMagic[2] &&
            header[3] == icoMagic[3]
    }

    fun parseEntries(bytes: ByteArray): List<IcoEntry> {
        if (bytes.size < 6 || !isIcoHeader(bytes)) return emptyList()
        val count = ByteBuffer.wrap(bytes, 4, 2)
            .order(ByteOrder.LITTLE_ENDIAN)
            .short.toInt() and 0xFFFF
        if (count == 0) return emptyList()

        val entries = mutableListOf<IcoEntry>()
        for (i in 0 until count) {
            val offset = 6 + i * 16
            if (offset + 16 > bytes.size) break
            val w = (bytes[offset].toInt() and 0xFF).let { if (it == 0) 256 else it }
            val h = (bytes[offset + 1].toInt() and 0xFF).let { if (it == 0) 256 else it }
            val bitCount = ByteBuffer.wrap(bytes, offset + 6, 2)
                .order(ByteOrder.LITTLE_ENDIAN)
                .short.toInt() and 0xFFFF
            val bytesInRes = ByteBuffer.wrap(bytes, offset + 8, 4)
                .order(ByteOrder.LITTLE_ENDIAN)
                .int
            val imageOffset = ByteBuffer.wrap(bytes, offset + 12, 4)
                .order(ByteOrder.LITTLE_ENDIAN)
                .int
            if (bytesInRes > 0 && imageOffset >= 6 && imageOffset.toLong() + bytesInRes.toLong() <= bytes.size) {
                entries += IcoEntry(w, h, bitCount, bytesInRes, imageOffset)
            }
        }
        return entries
    }

    /**
     * Picks the highest-resolution entry in the ICO file. If the entry wraps a PNG payload,
     * returns the extracted PNG slice directly; otherwise returns the original ICO bytes so
     * platform decoders can decode BMP/DIB ICO frames when supported.
     */
    fun extractBestImagePayload(bytes: ByteArray): ByteArray? {
        if (!isIcoHeader(bytes)) return null
        val entries = parseEntries(bytes)
        if (entries.isEmpty()) return bytes

        val bestPngEntry = entries
            .filter { entry -> hasPngSignature(bytes, entry.imageOffset, entry.bytesInRes) }
            .maxByOrNull { it.width * it.height * maxOf(1, it.bitCount) }

        if (bestPngEntry != null) {
            return bytes.copyOfRange(
                bestPngEntry.imageOffset,
                bestPngEntry.imageOffset + bestPngEntry.bytesInRes
            )
        }
        return bytes
    }

    private fun hasPngSignature(bytes: ByteArray, offset: Int, length: Int): Boolean {
        if (length < pngSignature.size || offset + pngSignature.size > bytes.size) return false
        for (i in pngSignature.indices) {
            if (bytes[offset + i] != pngSignature[i]) return false
        }
        return true
    }
}

class IcoDecoder(
    private val source: ImageSource
) : Decoder {

    override suspend fun decode(): DecodeResult? {
        val bytes = source.source().use { it.readByteArray() }
        val payload = IcoParser.extractBestImagePayload(bytes) ?: bytes
        val bitmap = BitmapFactory.decodeByteArray(payload, 0, payload.size)
            ?: BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            ?: return null
        return DecodeResult(
            image = bitmap.asImage(),
            isSampled = false
        )
    }

    class Factory : Decoder.Factory {
        private val icoMimes = setOf(
            "image/x-icon",
            "image/vnd.microsoft.icon",
            "image/ico"
        )

        override fun create(
            result: SourceFetchResult,
            options: Options,
            imageLoader: ImageLoader
        ): Decoder? {
            val mimeMatch = result.mimeType?.substringBefore(';')?.trim()?.lowercase() in icoMimes
            val magicMatch = try {
                val peek = result.source.source().peek()
                if (peek.request(4)) {
                    val header = ByteArray(4)
                    peek.read(header)
                    IcoParser.isIcoHeader(header)
                } else {
                    false
                }
            } catch (_: Exception) {
                false
            }

            return if (mimeMatch || magicMatch) IcoDecoder(result.source) else null
        }
    }
}
