package com.tangkinhcac.app.feature.library

import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.ByteBuffer

class IsbnImageDecoderTest {
    @Test fun `cropping before rotation matches full frame rotation with padded camera planes`() {
        val width = 8
        val height = 6
        val pixels = ByteArray(width * height) { it.toByte() }
        for (pixelStride in listOf(1, 2)) {
            val rowStride = width * pixelStride + 4
            val buffer = ByteBuffer.allocate(3 + rowStride * height).apply { position(3) }
            pixels.forEachIndexed { index, pixel ->
                buffer.put(3 + index / width * rowStride + index % width * pixelStride, pixel)
            }
            for (rotation in listOf(0, 90, 180, 270)) {
                val rotated = IsbnImageDecoder.rotate(pixels, width, height, rotation)
                val rotatedWidth = if (rotation % 180 == 0) width else height
                val rotatedHeight = if (rotation % 180 == 0) height else width
                for (inset in listOf(0, 1, 2)) {
                    val right = rotatedWidth - inset
                    val bottom = rotatedHeight - inset
                    val expected =
                        (inset until bottom)
                            .flatMap { row ->
                                (inset until right).map { column -> rotated[row * rotatedWidth + column] }
                            }.toByteArray()
                    assertArrayEquals(
                        expected,
                        IsbnImageDecoder.copyRotatedRegion(
                            buffer,
                            width,
                            height,
                            rowStride,
                            pixelStride,
                            rotation,
                            inset,
                            inset,
                            right,
                            bottom,
                        ),
                    )
                    assertEquals(3, buffer.position())
                }
            }
        }
    }

    @Test fun `luminance extraction respects row padding pixel strides and buffer position`() {
        for (pixelStride in listOf(1, 2)) {
            val buffer = ByteBuffer.allocate(25).apply { position(3) }
            val rowStride = 8
            repeat(2) { row ->
                repeat(3) { column ->
                    buffer.put(3 + row * rowStride + column * pixelStride, (row * 3 + column + 1).toByte())
                }
            }
            assertArrayEquals(
                byteArrayOf(1, 2, 3, 4, 5, 6),
                IsbnImageDecoder.copyLuminance(buffer, 3, 2, rowStride, pixelStride),
            )
            assertEquals(3, buffer.position())
        }
    }

    @Test fun `rotation preserves actual pixel positions`() {
        val pixels = byteArrayOf(1, 2, 3, 4, 5, 6)
        assertArrayEquals(byteArrayOf(5, 3, 1, 6, 4, 2), IsbnImageDecoder.rotate(pixels, 2, 3, 90))
        assertArrayEquals(byteArrayOf(6, 5, 4, 3, 2, 1), IsbnImageDecoder.rotate(pixels, 2, 3, 180))
        assertArrayEquals(byteArrayOf(2, 4, 6, 1, 3, 5), IsbnImageDecoder.rotate(pixels, 2, 3, 270))
    }

    @Test fun `independent decoder reads pixels across rotation shadow and inverted contrast`() {
        val expected = "9786045364673"
        val width = 640
        val height = 240
        val bars = MultiFormatWriter().encode(expected, BarcodeFormat.EAN_13, width, height)
        val pixels =
            ByteArray(width * height) { index ->
                val column = index % width
                (if (bars[column, index / width]) 15 else 85 + column * 160 / width).toByte()
            }
        for (rotation in listOf(0, 90, 180, 270)) {
            val rotated = IsbnImageDecoder.rotate(pixels, width, height, rotation)
            val frameWidth = if (rotation % 180 == 0) width else height
            val frameHeight = if (rotation % 180 == 0) height else width
            assertEquals("rotation=$rotation", expected, IsbnImageDecoder.decode(rotated, frameWidth, frameHeight))
            val inverted = ByteArray(rotated.size) { (255 - (rotated[it].toInt() and 255)).toByte() }
            assertEquals(
                "inverted rotation=$rotation",
                expected,
                IsbnImageDecoder.decode(inverted, frameWidth, frameHeight),
            )
        }
        assertNotEquals("9786045333037", IsbnImageDecoder.decode(pixels, width, height))
        assertNull(IsbnImageDecoder.decode(ByteArray(width * height) { 127 }, width, height))
    }
}
