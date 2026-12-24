
package com.propdf.reader

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.Closeable
import kotlin.math.max

class PdfDocumentManager : Closeable {

    private var fileDescriptor: ParcelFileDescriptor? = null

    @Volatile
    private var renderer: PdfRenderer? = null

    val pageCount: Int
        get() = renderer?.pageCount ?: 0

    val isOpen: Boolean
        get() = renderer != null

    @Synchronized
    fun open(
        resolver: ContentResolver,
        uri: Uri
    ) {
        close()

        val descriptor = resolver.openFileDescriptor(uri, "r")
            ?: throw IllegalStateException("Cannot open PDF file")

        try {
            val pdf = PdfRenderer(descriptor)

            fileDescriptor = descriptor
            renderer = pdf

        } catch (e: Exception) {
            descriptor.close()
            throw e
        }
    }

    @Synchronized
    fun getPageAspectRatio(pageIndex: Int): Float {
        val pdf = renderer
            ?: throw IllegalStateException("No PDF is open")

        require(pageIndex in 0 until pdf.pageCount)

        val page = pdf.openPage(pageIndex)

        return try {
            page.width.toFloat() / page.height.toFloat()
        } finally {
            page.close()
        }
    }

    @Synchronized
    fun renderPage(
        pageIndex: Int,
        requestedWidth: Int
    ): Bitmap {
        val pdf = renderer
            ?: throw IllegalStateException("No PDF is open")

        require(pageIndex in 0 until pdf.pageCount)

        val page = pdf.openPage(pageIndex)

        try {
            val width = max(1, requestedWidth.coerceAtMost(4096))

            val aspectRatio =
                page.height.toFloat() / page.width.toFloat()

            val height = max(
                1,
                (width * aspectRatio).toInt()
            ).coerceAtMost(8192)

            val safeWidth = minOf(
                width,
                (20_000_000L / height).toInt().coerceAtLeast(1)
            )

            val safeHeight = max(
                1,
                (safeWidth * aspectRatio).toInt()
            )

            val bitmap = Bitmap.createBitmap(
                safeWidth,
                safeHeight,
                Bitmap.Config.ARGB_8888
            )

            bitmap.eraseColor(Color.WHITE)

            page.render(
                bitmap,
                null,
                null,
                PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY
            )

            return bitmap

        } finally {
            page.close()
        }
    }

    @Synchronized
    override fun close() {
        renderer?.close()
        renderer = null

        fileDescriptor?.close()
        fileDescriptor = null
    }
}
