package com.tangkinhcac.app.feature.library

import com.google.zxing.BarcodeFormat
import com.google.zxing.Binarizer
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.BitArray
import com.google.zxing.common.BitMatrix
import com.google.zxing.common.HybridBinarizer
import java.nio.ByteBuffer

internal object IsbnImageDecoder {
    fun copyRotatedRegion(
        buffer: ByteBuffer,
        width: Int,
        height: Int,
        rowStride: Int,
        pixelStride: Int,
        rotation: Int,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
    ): ByteArray {
        val rotatedWidth = if (rotation % 180 == 0) width else height
        val rotatedHeight = if (rotation % 180 == 0) height else width
        require(left in 0 until right && right <= rotatedWidth && top in 0 until bottom && bottom <= rotatedHeight)
        val region =
            when (rotation) {
                0 -> intArrayOf(left, top, right, bottom)
                90 -> intArrayOf(top, height - right, bottom, height - left)
                180 -> intArrayOf(width - right, height - bottom, width - left, height - top)
                270 -> intArrayOf(width - bottom, left, width - top, right)
                else -> error("Unsupported camera rotation")
            }
        val source = buffer.duplicate()
        source.position(source.position() + region[1] * rowStride + region[0] * pixelStride)
        val regionWidth = region[2] - region[0]
        val regionHeight = region[3] - region[1]
        // Copy and rotate only the barcode, not the entire 1080p camera frame.
        return rotate(
            copyLuminance(source, regionWidth, regionHeight, rowStride, pixelStride),
            regionWidth,
            regionHeight,
            rotation,
        )
    }

    fun copyLuminance(
        buffer: ByteBuffer,
        width: Int,
        height: Int,
        rowStride: Int,
        pixelStride: Int,
    ): ByteArray {
        val source = buffer.duplicate()
        val offset = source.position()
        require(width > 0 && height > 0 && pixelStride > 0 && rowStride >= width)
        require((height - 1L) * rowStride + (width - 1L) * pixelStride < source.remaining())
        return ByteArray(width * height).also { pixels ->
            for (row in 0 until height) {
                if (pixelStride == 1) {
                    source.position(offset + row * rowStride)
                    source.get(pixels, row * width, width)
                } else {
                    for (column in 0 until width) {
                        pixels[row * width + column] = source.get(offset + row * rowStride + column * pixelStride)
                    }
                }
            }
        }
    }

    fun rotate(
        pixels: ByteArray,
        width: Int,
        height: Int,
        degrees: Int,
    ): ByteArray {
        require(degrees in setOf(0, 90, 180, 270) && pixels.size == width * height)
        if (degrees == 0) return pixels
        val rotated = ByteArray(pixels.size)
        for (row in 0 until height) {
            for (column in 0 until width) {
                val target =
                    when (degrees) {
                        90 -> column * height + height - 1 - row
                        180 -> (height - 1 - row) * width + width - 1 - column
                        else -> (width - 1 - column) * height + row
                    }
                rotated[target] = pixels[row * width + column]
            }
        }
        return rotated
    }

    fun decode(
        pixels: ByteArray,
        width: Int,
        height: Int,
    ): String? {
        val reader =
            MultiFormatReader().apply {
                setHints(
                    mapOf(
                        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.EAN_13),
                        DecodeHintType.TRY_HARDER to true,
                    ),
                )
            }
        for (rotation in listOf(0, 90)) {
            val rotated = rotate(pixels, width, height, rotation)
            val frameWidth = if (rotation == 0) width else height
            val frameHeight = if (rotation == 0) height else width
            val source =
                PlanarYUVLuminanceSource(rotated, frameWidth, frameHeight, 0, 0, frameWidth, frameHeight, false)
            for (luminance in listOf(source, source.invert())) {
                try {
                    return reader.decodeWithState(BinaryBitmap(AdaptiveBinarizer(luminance))).text
                } catch (_: ReaderException) {
                    // Another orientation or polarity may still decode from the same pixels.
                } finally {
                    reader.reset()
                }
            }
        }
        return null
    }

    // One-dimensional readers otherwise use a globally thresholded row, even with HybridBinarizer.
    private class AdaptiveBinarizer(
        source: LuminanceSource,
    ) : Binarizer(source) {
        private val matrix by lazy { HybridBinarizer(source).blackMatrix }

        override fun getBlackRow(
            y: Int,
            row: BitArray?,
        ): BitArray = matrix.getRow(y, row)

        override fun getBlackMatrix(): BitMatrix = matrix

        override fun createBinarizer(source: LuminanceSource): Binarizer = AdaptiveBinarizer(source)
    }
}
