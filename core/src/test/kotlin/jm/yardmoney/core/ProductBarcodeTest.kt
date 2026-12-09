package jm.yardmoney.core

import org.junit.Assert.*
import org.junit.Test

class ProductBarcodeTest {
    @Test
    fun aSessionDeliversOneProductAcrossRepeatedFrames() {
        val session = ProductScanSession()
        assertEquals("3017620422003", session.accept(listOf("3017620422003", "3017620422003")))
        assertTrue(session.complete)
        assertNull(session.accept(listOf("3017620422003")))
        assertNull(session.accept(listOf("96385074")))
        assertEquals("96385074", ProductScanSession().accept(listOf("96385074")))
    }

    @Test
    fun emptyInvalidAndAmbiguousFramesDoNotConsumeTheSession() {
        val session = ProductScanSession()
        assertNull(session.accept(emptyList()))
        assertNull(session.accept(listOf("https://example.org", "3017620422004")))
        assertNull(session.accept(listOf("3017620422003", "96385074")))
        assertFalse(session.complete)
        assertEquals("3017620422003", session.accept(listOf("3017620422003")))
    }

    @Test
    fun validatesProductNumbersAndIgnoresOtherScanPayloads() {
        assertEquals("3017620422003", productBarcodeFromScan("3017620422003"))
        assertEquals("96385074", productBarcodeFromScan("96385074"))
        assertEquals("012345678905", productBarcodeFromScan("012345678905"))
        assertNull(productBarcodeFromScan("https://example.com"))
        assertNull(productBarcodeFromScan("3017620422004"))
        assertNull(productBarcodeFromScan(null))
    }

    @Test
    fun expandsCompressedUpcBeforeCheckingItsDigit() {
        assertEquals("042100005264", productBarcodeFromScan("04252614", upcE = true))
        assertEquals("012000003455", productBarcodeFromScan("01234505", upcE = true))
        assertEquals("012300000451", productBarcodeFromScan("01234531", upcE = true))
        assertEquals("012340000053", productBarcodeFromScan("01234543", upcE = true))
        assertEquals("012345000065", productBarcodeFromScan("01234565", upcE = true))
        assertNull(productBarcodeFromScan("04252615", upcE = true))
        assertNull(productBarcodeFromScan("24252614", upcE = true))
        assertNull(productBarcodeFromScan("short", upcE = true))
    }
}
