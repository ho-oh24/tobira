package io.github.hooh24.tobira.pdf

import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.Process
import android.util.Log

/**
 * Draws PDF pages (#116) in an isolated process: the files come from the web, and a malicious or
 * broken one must reach neither tobira's data nor take the browser down with it.
 */
class PdfRenderService : Service() {

    private val binder = object : IPdfRenderService.Stub() {
        override fun open(file: ParcelFileDescriptor, status: IntArray): IPdfDocument? {
            status[0] = STATUS_BROKEN
            return try {
                val renderer = PdfRenderer(file)
                if (renderer.pageCount > 0) {
                    status[0] = STATUS_OK
                    Document(renderer)
                } else {
                    renderer.close()
                    null
                }
            } catch (_: SecurityException) {
                file.close()
                status[0] = STATUS_PASSWORD
                null
            } catch (e: Exception) {
                Log.i(TAG, "cannot open", e)
                runCatching { file.close() }
                null
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onDestroy() {
        super.onDestroy()
        // A page that takes forever cannot be interrupted in any other way.
        Process.killProcess(Process.myPid())
    }

    /** PdfRenderer allows one page at a time, hence the lock. It throws once closed. */
    private class Document(private val renderer: PdfRenderer) : IPdfDocument.Stub() {
        private var closed = false

        @Synchronized
        override fun pageCount(): Int = if (closed) 0 else renderer.pageCount

        @Synchronized
        override fun pageSizes(first: Int, count: Int): IntArray {
            val sizes = IntArray(count * 2)
            if (closed) return sizes
            for (i in 0 until count) {
                runCatching {
                    renderer.openPage(first + i).use { page ->
                        sizes[i * 2] = page.width
                        sizes[i * 2 + 1] = page.height
                    }
                }
            }
            return sizes
        }

        @Synchronized
        override fun render(
            page: Int,
            pageWidth: Int,
            pageHeight: Int,
            left: Int,
            top: Int,
            width: Int,
            height: Int,
        ): Bitmap? = if (closed) null else try {
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            // Pages have no background of their own.
            bitmap.eraseColor(Color.WHITE)
            renderer.openPage(page).use {
                val transform = Matrix().apply {
                    setScale(pageWidth.toFloat() / it.width, pageHeight.toFloat() / it.height)
                    postTranslate(-left.toFloat(), -top.toFloat())
                }
                it.render(bitmap, null, transform, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            }
            bitmap
        } catch (e: Exception) {
            Log.i(TAG, "cannot draw page $page", e)
            null
        } catch (e: OutOfMemoryError) {
            Log.w(TAG, "no memory for page $page", e)
            null
        }

        @Synchronized
        override fun close() {
            if (closed) return
            closed = true
            renderer.close()
        }
    }

    companion object {
        const val STATUS_OK = 0
        const val STATUS_PASSWORD = 1
        const val STATUS_BROKEN = 2
        private const val TAG = "PdfRenderService"
    }
}
