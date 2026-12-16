package com.tangkinhcac.app.library

import android.graphics.Bitmap
import android.graphics.Color
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import com.tangkinhcac.app.feature.library.IsbnLookupViewModel
import com.tangkinhcac.app.feature.library.IsbnScannerDialog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

class IsbnBarcodeReaderTest {
    @Test fun bundledDetectorReadsEan13WithRotationAndRejectsQr() {
        val detector = IsbnScannerDialog.createDetector()
        try {
            val isbn = "9780306406157"
            val barcode = image(isbn, BarcodeFormat.EAN_13)
            try {
                listOf(0, 90, 180, 270).forEach { rotation ->
                    val result =
                        Tasks.await(
                            detector.process(InputImage.fromBitmap(barcode, rotation)),
                            20,
                            TimeUnit.SECONDS,
                        )
                    assertEquals(isbn, result.single().rawValue)
                    assertEquals(isbn, IsbnLookupViewModel.normalizeIsbn(result.single().rawValue.orEmpty()))
                }
            } finally {
                barcode.recycle()
            }
            val qr = image("9780306406157", BarcodeFormat.QR_CODE)
            try {
                assertTrue(Tasks.await(detector.process(InputImage.fromBitmap(qr, 0)), 20, TimeUnit.SECONDS).isEmpty())
            } finally {
                qr.recycle()
            }
        } finally {
            detector.close()
        }
    }

    private fun image(
        payload: String,
        format: BarcodeFormat,
    ): Bitmap {
        val bits = MultiFormatWriter().encode(payload, format, 640, 320)
        val pixels =
            IntArray(bits.width * bits.height) { index ->
                if (bits[index % bits.width, index / bits.width]) Color.BLACK else Color.WHITE
            }
        return Bitmap.createBitmap(pixels, bits.width, bits.height, Bitmap.Config.ARGB_8888)
    }
}
