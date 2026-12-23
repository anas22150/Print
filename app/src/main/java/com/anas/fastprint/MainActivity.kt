package com.anas.fastprint

import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts

class MainActivity : ComponentActivity() {
    private lateinit var status: TextView
    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { startPrint(it, queryName(it)) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 28, 24, 24)
            setBackgroundColor(0xFFF3F7FC.toInt())
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        val header = TextView(this).apply {
            text = "FAST PRINT"
            textSize = 27f
            setTextColor(0xFF0B3154.toInt())
            gravity = Gravity.CENTER
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        val subtitle = TextView(this).apply {
            text = "مدير الطباعة السريع"
            textSize = 16f
            setTextColor(0xFF55718D.toInt())
            gravity = Gravity.CENTER
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 22, 20, 22)
            setBackgroundColor(0xFFFFFFFF.toInt())
            elevation = 5f
        }
        val printer = TextView(this).apply {
            text = "طابعة الشبكة\nRicoh SP 3510SF\n192.168.1.99"
            textSize = 18f
            setTextColor(0xFF183B5B.toInt())
            gravity = Gravity.CENTER
        }
        status = TextView(this).apply {
            text = "اختر ملف PDF أو صورة لبدء الطباعة"
            textSize = 15f
            setTextColor(0xFF52677D.toInt())
            gravity = Gravity.CENTER
            setPadding(4, 22, 4, 22)
        }
        val choose = Button(this).apply {
            text = "اختيار ملف للطباعة"
            textSize = 17f
            isAllCaps = false
            setOnClickListener { picker.launch(arrayOf("application/pdf", "image/*")) }
        }
        val hint = TextView(this).apply {
            text = "يمكنك أيضًا مشاركة PDF أو صورة من أي تطبيق واختيار FAST PRINT. بعد إرسال المهمة إلى نظام الطباعة في أندرويد، يمكنك تصغير التطبيق واستخدام تطبيقات أخرى."
            textSize = 13f
            setTextColor(0xFF64788C.toInt())
            setPadding(4, 18, 4, 4)
        }
        card.addView(printer)
        card.addView(status)
        root.addView(header, LinearLayout.LayoutParams(-1, -2))
        root.addView(subtitle, LinearLayout.LayoutParams(-1, -2))
        root.addView(card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 28 })
        root.addView(choose, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 22 })
        root.addView(hint, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 12 })
        setContentView(root)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        val uri: Uri? = when (intent.action) {
            Intent.ACTION_SEND -> {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            Intent.ACTION_VIEW -> intent.data
            else -> null
        }
        if (uri != null) startPrint(uri, queryName(uri))
    }

    private fun queryName(uri: Uri): String = try {
        contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) ?: "document" else "document"
        } ?: "document"
    } catch (_: Exception) { "document" }

    private fun startPrint(uri: Uri, name: String) {
        val mime = contentResolver.getType(uri) ?: if (name.lowercase().endsWith(".pdf")) "application/pdf" else "image/*"
        if (!mime.contains("pdf") && !mime.startsWith("image/")) {
            Toast.makeText(this, "الملف غير مدعوم. استخدم PDF أو صورة.", Toast.LENGTH_LONG).show()
            return
        }
        status.text = "تم تجهيز الملف. اختر طابعة Ricoh من نافذة الطباعة."
        val manager = getSystemService(PRINT_SERVICE) as PrintManager
        manager.print(
            "FAST PRINT - $name",
            FastPrintAdapter(uri, name, mime),
            PrintAttributes.Builder()
                .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                .setResolution(PrintAttributes.Resolution("fastprint", "300 dpi", 300, 300))
                .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                .build()
        )
    }

    private inner class FastPrintAdapter(
        private val uri: Uri,
        private val name: String,
        private val mime: String
    ) : PrintDocumentAdapter() {
        private var pageCount = 1

        override fun onLayout(
            oldAttributes: PrintAttributes?,
            newAttributes: PrintAttributes,
            cancellationSignal: android.os.CancellationSignal,
            callback: LayoutResultCallback,
            extras: Bundle?
        ) {
            if (cancellationSignal.isCanceled) {
                callback.onLayoutCancelled()
                return
            }
            if (mime.contains("pdf")) {
                try {
                    contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                        PdfRenderer(pfd).use { renderer -> pageCount = renderer.pageCount.coerceAtLeast(1) }
                    }
                } catch (_: Exception) { pageCount = 1 }
            }
            val info = PrintDocumentInfo.Builder(name)
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                .setPageCount(pageCount)
                .build()
            callback.onLayoutFinished(info, true)
        }

        override fun onWrite(
            pages: Array<out PageRange>,
            destination: ParcelFileDescriptor,
            cancellationSignal: android.os.CancellationSignal,
            callback: WriteResultCallback
        ) {
            try {
                if (mime.contains("pdf")) {
                    val input = contentResolver.openInputStream(uri) ?: throw IllegalArgumentException("تعذر فتح PDF")
                    input.use { source ->
                        ParcelFileDescriptor.AutoCloseOutputStream(destination).use { output -> source.copyTo(output) }
                    }
                } else {
                    val bitmap = contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it) }
                        ?: throw IllegalArgumentException("تعذر قراءة الصورة")
                    val pdf = PdfDocument()
                    val page = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
                    val scale = minOf(595f / bitmap.width, 842f / bitmap.height)
                    val w = (bitmap.width * scale).toInt()
                    val h = (bitmap.height * scale).toInt()
                    val left = (595 - w) / 2
                    val top = (842 - h) / 2
                    page.canvas.drawBitmap(bitmap, null, Rect(left, top, left + w, top + h), Paint(Paint.ANTI_ALIAS_FLAG))
                    pdf.finishPage(page)
                    ParcelFileDescriptor.AutoCloseOutputStream(destination).use { pdf.writeTo(it) }
                    pdf.close()
                    bitmap.recycle()
                }
                callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
            } catch (e: Exception) {
                callback.onWriteFailed(e.message ?: "تعذر تجهيز الملف للطباعة")
            }
        }
    }
}
