package jm.yardmoney.receipts

import android.graphics.Bitmap
import android.graphics.Color
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

class ProductBarcodeScannerTest {
    @Test
    fun bundledDecoderReadsEan13WithoutAProductNetworkRequest() {
        val bitmap = ean13Fixture()
        val scanner = createProductBarcodeScanner()
        try {
            val barcodes =
                Tasks.await(scanner.process(InputImage.fromBitmap(bitmap, 0)), 30, TimeUnit.SECONDS)
            assertEquals(listOf("3017620422003"), productCodes(barcodes))
        } finally {
            scanner.close()
            bitmap.recycle()
        }
    }

    @Test
    fun rotatedProductIsReadableAndEmptyFramesHaveNoProduct() {
        val bitmap = ean13Fixture()
        val blank =
            Bitmap.createBitmap(500, 250, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val scanner = createProductBarcodeScanner()
        try {
            val rotated =
                Tasks.await(
                    scanner.process(InputImage.fromBitmap(bitmap, 90)),
                    30,
                    TimeUnit.SECONDS,
                )
            assertEquals(listOf("3017620422003"), productCodes(rotated))
            val empty =
                Tasks.await(scanner.process(InputImage.fromBitmap(blank, 0)), 30, TimeUnit.SECONDS)
            assertTrue(productCodes(empty).isEmpty())
        } finally {
            scanner.close()
            bitmap.recycle()
            blank.recycle()
        }
    }

    // Independent EAN-13 symbol fixture for 3017620422003, with quiet zones and 4px modules.
    private fun ean13Fixture(): Bitmap {
        val left =
            listOf(
                "0001101",
                "0011001",
                "0010011",
                "0111101",
                "0100011",
                "0110001",
                "0101111",
                "0111011",
                "0110111",
                "0001011",
            )
        val even =
            listOf(
                "0100111",
                "0110011",
                "0011011",
                "0100001",
                "0011101",
                "0111001",
                "0000101",
                "0010001",
                "0001001",
                "0010111",
            )
        val parity = "LLGGGL" // First digit is 3.
        val first =
            "017620"
                .mapIndexed { i, digit ->
                    (if (parity[i] == 'L') left else even)[digit.digitToInt()]
                }
                .joinToString("")
        val last =
            "422003"
                .map { digit ->
                    left[digit.digitToInt()].map { if (it == '0') '1' else '0' }.joinToString("")
                }
                .joinToString("")
        val pattern = "000000000000101" + first + "01010" + last + "101000000000000"
        return Bitmap.createBitmap(pattern.length * 4, 240, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.WHITE)
            pattern.forEachIndexed { index, bit ->
                if (bit == '1')
                    for (x in index * 4 until index * 4 + 4) for (y in 20 until 220) setPixel(
                        x,
                        y,
                        Color.BLACK,
                    )
            }
        }
    }
}
