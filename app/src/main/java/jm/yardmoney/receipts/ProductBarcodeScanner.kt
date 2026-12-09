package jm.yardmoney.receipts

import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import jm.yardmoney.core.productBarcodeFromScan

internal fun createProductBarcodeScanner(): BarcodeScanner =
    BarcodeScanning.getClient(
        BarcodeScannerOptions.Builder()
            .setBarcodeFormats(
                Barcode.FORMAT_EAN_13,
                Barcode.FORMAT_EAN_8,
                Barcode.FORMAT_UPC_A,
                Barcode.FORMAT_UPC_E,
                Barcode.FORMAT_ITF,
                Barcode.FORMAT_CODE_128,
            )
            .build()
    )

internal fun productCodes(barcodes: List<Barcode>): List<String> =
    barcodes
        .mapNotNull {
            productBarcodeFromScan(it.rawValue, upcE = it.format == Barcode.FORMAT_UPC_E)
        }
        .distinct()
