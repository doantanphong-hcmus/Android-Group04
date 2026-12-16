@file:androidx.annotation.OptIn(androidx.camera.view.TransformExperimental::class)

package com.tangkinhcac.app.feature.library

import android.graphics.RectF
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.view.transform.ImageProxyTransformFactory
import androidx.camera.view.transform.OutputTransform
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executor
import java.util.concurrent.RejectedExecutionException
import kotlin.math.max

internal class IsbnFrameAnalyzer(
    private val detector: BarcodeScanner,
    private val worker: Executor,
    private val main: Executor,
    private val onFrame: (Frame) -> Unit,
    private val onError: () -> Unit,
) : ImageAnalysis.Analyzer,
    AutoCloseable {
    data class Frame(
        val codes: List<String>,
        val timestampMs: Long,
        val hasDetection: Boolean,
        val corroborated: Boolean = false,
        val bounds: RectF? = null,
        val transform: OutputTransform? = null,
    )

    @Volatile private var closed = false

    @androidx.annotation.OptIn(ExperimentalGetImage::class)
    override fun analyze(image: ImageProxy) {
        val mediaImage = image.image
        if (closed || mediaImage == null) {
            image.close()
            return
        }
        try {
            detector
                .process(InputImage.fromMediaImage(mediaImage, image.imageInfo.rotationDegrees))
                .addOnCompleteListener(main) { task ->
                    if (closed) {
                        image.close()
                    } else {
                        try {
                            worker.execute {
                                try {
                                    if (!closed) {
                                        if (task.isSuccessful) {
                                            val frame = verify(image, task.result)
                                            main.execute { if (!closed) onFrame(frame) }
                                        } else {
                                            main.execute { if (!closed) onError() }
                                        }
                                    }
                                } catch (_: RuntimeException) {
                                    main.execute { if (!closed) onError() }
                                } finally {
                                    image.close()
                                }
                            }
                        } catch (_: RejectedExecutionException) {
                            image.close()
                        }
                    }
                }
        } catch (_: RuntimeException) {
            image.close()
            main.execute { if (!closed) onError() }
        }
    }

    private fun verify(
        image: ImageProxy,
        barcodes: List<Barcode>,
    ): Frame {
        val candidates =
            barcodes
                .filter {
                    it.format == Barcode.FORMAT_EAN_13 && it.rawValue?.let(IsbnLookupViewModel::normalizeIsbn) != null
                }.distinctBy { it.rawValue }
        var independentlyRead: String? = null
        val codes =
            when (candidates.size) {
                0 -> emptyList()
                1 -> {
                    val barcode = candidates.single()
                    val code = barcode.rawValue.orEmpty()
                    independentlyRead = readRegion(image, barcode)?.let(IsbnLookupViewModel::normalizeIsbn)
                    // A missing second decode is not disagreement; a different valid ISBN is.
                    listOfNotNull(code, independentlyRead).distinct()
                }
                else -> candidates.mapNotNull { it.rawValue }
            }
        val candidate = candidates.singleOrNull()
        return Frame(
            codes,
            image.imageInfo.timestamp / 1_000_000,
            candidates.isNotEmpty(),
            corroborated = independentlyRead != null && independentlyRead == candidate?.rawValue,
            bounds = candidate?.boundingBox?.let(::RectF),
            transform =
                if (candidate != null) {
                    ImageProxyTransformFactory().apply { isUsingRotationDegrees = true }.getOutputTransform(image)
                } else {
                    null
                },
        )
    }

    private fun readRegion(
        image: ImageProxy,
        barcode: Barcode,
    ): String? {
        val bounds = barcode.boundingBox ?: return null
        val plane = image.planes.first()
        val rotation = image.imageInfo.rotationDegrees
        val width = if (rotation % 180 == 0) image.width else image.height
        val height = if (rotation % 180 == 0) image.height else image.width
        // Preserve the quiet zone around the bars; tight detector bounds can otherwise prevent independent decoding.
        val padding = max(16, bounds.width() / 6)
        val left = (bounds.left - padding).coerceIn(0, width)
        val top = (bounds.top - padding).coerceIn(0, height)
        val right = (bounds.right + padding).coerceIn(0, width)
        val bottom = (bounds.bottom + padding).coerceIn(0, height)
        if (right <= left || bottom <= top) return null
        val pixels =
            IsbnImageDecoder.copyRotatedRegion(
                plane.buffer,
                image.width,
                image.height,
                plane.rowStride,
                plane.pixelStride,
                rotation,
                left,
                top,
                right,
                bottom,
            )
        return IsbnImageDecoder.decode(pixels, right - left, bottom - top)
    }

    override fun close() {
        closed = true
        detector.close()
    }
}
