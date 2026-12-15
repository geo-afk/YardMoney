package jm.yardmoney.receipts

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import jm.yardmoney.YardMoneyApplication
import jm.yardmoney.core.StatementScan
import jm.yardmoney.core.StatementTextParser

/**
 * A statement read off a page rather than a file: a PDF rendered and recognised, or a photograph of
 * one. The text goes to [StatementTextParser], which hands back the same document a CSV produces,
 * so the ordinary import path runs over it unchanged. Nothing is posted here, and no page is kept.
 */
class StatementReader(private val app: YardMoneyApplication) {
    /** Reads a statement from a PDF or an image, deciding which from what the file says it is. */
    suspend fun read(
        uri: Uri,
        dayFirst: Boolean,
        fallbackYear: Int,
        progress: (String) -> Unit = {},
    ): StatementScan {
        val type = app.contentResolver.getType(uri).orEmpty()
        val text =
            if (type.contains("pdf", true) || uri.toString().endsWith(".pdf", true))
                readPdf(uri, progress)
            else readImage(uri, progress)
        progress("Matching statement rows…")
        return StatementTextParser.read(text, dayFirst, fallbackYear)
    }

    /**
     * Reads photographed pages in the order they were taken. As with a PDF, the pages are joined
     * into one ledger so the running balance carries from one page to the next.
     */
    suspend fun readPages(
        uris: List<Uri>,
        dayFirst: Boolean,
        fallbackYear: Int,
        progress: (String) -> Unit = {},
    ): StatementScan {
        require(uris.size in 1..MAX_PAGES) { "Photograph 1 to $MAX_PAGES pages." }
        val text =
            uris
                .mapIndexed { index, uri ->
                    readImage(uri) {
                        progress(
                            if (uris.size == 1) it
                            else
                                "Page ${index + 1} of ${uris.size}: ${it.replaceFirstChar(Char::lowercase)}"
                        )
                    }
                }
                .joinToString("\n")
        progress("Matching statement rows…")
        return StatementTextParser.read(text, dayFirst, fallbackYear)
    }

    private suspend fun readImage(uri: Uri, progress: (String) -> Unit): String {
        progress("Reading the page…")
        val bytes = ReceiptImages.read(app, uri)
        return try {
            val bitmap = ReceiptImages.decode(bytes)
            try {
                ReceiptRecognizer().recognize(bitmap, progress)
            } finally {
                bitmap.recycle()
            }
        } finally {
            bytes.fill(0)
        }
    }

    /**
     * Each page rendered on a white background and recognised in turn. Statements are often several
     * pages and the running balance carries across them, so the pages are joined into one ledger
     * rather than read as separate tables.
     */
    private suspend fun readPdf(uri: Uri, progress: (String) -> Unit): String {
        progress("Opening the statement…")
        val descriptor: ParcelFileDescriptor =
            app.contentResolver.openFileDescriptor(uri, "r") ?: error("Could not open this file.")
        return descriptor.use { handle ->
            PdfRenderer(handle).use { renderer ->
                require(renderer.pageCount in 1..MAX_PAGES) {
                    "Choose a statement of 1 to $MAX_PAGES pages."
                }
                val recognizer = ReceiptRecognizer()
                val pages = mutableListOf<String>()
                for (index in 0 until renderer.pageCount) {
                    progress("Reading page ${index + 1} of ${renderer.pageCount}…")
                    renderer.openPage(index).use { page ->
                        // Rendered well above the page's own size, because statement type is small
                        // and recognition falls away quickly below about 200 dots an inch.
                        val scale =
                            minOf(
                                    RENDER_SCALE,
                                    MAX_PIXELS.toDouble() / (page.width.toDouble() * page.height),
                                )
                                .coerceAtLeast(1.0)
                        val width = (page.width * scale).toInt().coerceAtLeast(1)
                        val height = (page.height * scale).toInt().coerceAtLeast(1)
                        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        try {
                            // A transparent background recognises as black on black; paint it.
                            Canvas(bitmap).drawColor(Color.WHITE)
                            page.render(
                                bitmap,
                                null,
                                null,
                                PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY,
                            )
                            pages += recognizer.recognize(bitmap) { progress(it) }
                        } finally {
                            bitmap.recycle()
                        }
                    }
                }
                pages.joinToString("\n")
            }
        }
    }

    companion object {
        /** Beyond this a statement is longer than the pilot reads in one go. */
        const val MAX_PAGES = 40

        /** How much larger than its own size a page is rendered, for readable type. */
        const val RENDER_SCALE = 2.6

        /** A ceiling on one rendered page, so a large sheet cannot exhaust the heap. */
        const val MAX_PIXELS = 12_000_000L
    }
}
