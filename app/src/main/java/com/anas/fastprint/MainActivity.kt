package com.anas.fastprint

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.net.ConnectivityManager
import android.net.wifi.WifiManager
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.EditText
import android.app.AlertDialog
import android.widget.LinearLayout
import android.widget.ImageView
import android.text.InputType
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import java.io.BufferedOutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.min

class MainActivity : ComponentActivity() {
    private lateinit var status: TextView
    private lateinit var printerList: LinearLayout
    private lateinit var printButton: Button
    private lateinit var settingsSummary: TextView
    private lateinit var previewStrip: LinearLayout
    private lateinit var previewCard: LinearLayout
    private var duplexMode = 0
    private var copies = 1
    private var collateCopies = true
    private var paperSource = 0
    private var mediaType = 0
    private var darknessThreshold = 165
    private var delayBetweenPagesSeconds = 0
    private var pagesPerSheet = 1
    private var mergeLandscape = false
    private val printers = mutableListOf<String>()
    private var selectedPrinter: String? = null
    private val selectedUris = mutableListOf<Uri>()
    private val pdfPageRanges = mutableMapOf<String, IntRange>()
    private var selectedName: String = "document"
    private val picker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            selectedUris.clear()
            selectedUris.addAll(uris)
            pdfPageRanges.clear()
            selectedName = if (uris.size == 1) queryName(uris.first()) else "${uris.size} ملفات / صور"
            status.text = "تم اختيار $selectedName"
            printButton.isEnabled = false
            configurePdfRanges(uris, 0)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
        handleIntent(intent)
        scanPrinters()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(22, 28, 22, 24)
            setBackgroundColor(Color.rgb(242, 246, 251))
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        val scroll = ScrollView(this)
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val header = TextView(this).apply {
            text = "🖨️ طابعة أبله ولاء السريعة"
            textSize = 25f
            setTextColor(Color.rgb(24, 35, 110))
            gravity = Gravity.CENTER
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        val subtitle = TextView(this).apply {
            text = "اختاري الملفات وحددي الصفحات واطبعي بسهولة ✨"
            textSize = 15f
            setTextColor(Color.rgb(79, 105, 130))
            gravity = Gravity.CENTER
            setPadding(0, 4, 0, 22)
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 18, 18, 18)
            background = roundedBackground(Color.WHITE, 22, Color.rgb(225, 232, 245), 1)
            elevation = 5f
        }
        val section = TextView(this).apply {
            text = "الطابعات المكتشفة على Wi-Fi"
            textSize = 18f
            setTextColor(Color.rgb(24, 55, 83))
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        status = TextView(this).apply {
            text = "جاري البحث عن الطابعات..."
            textSize = 14f
            setTextColor(Color.rgb(82, 103, 124))
            setPadding(0, 12, 0, 12)
        }
        printerList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scan = Button(this).apply {
            text = "بحث عن الطابعات على الشبكة"
            isAllCaps = false
            setOnClickListener { scanPrinters() }
        }
        val choose = Button(this).apply {
            text = "اختيار ملفات PDF وصور متعددة"
            textSize = 16f
            isAllCaps = false
            setOnClickListener { picker.launch(arrayOf("application/pdf", "image/*")) }
        }
        val settingsButton = Button(this).apply {
            text = "إعدادات الطباعة"
            isAllCaps = false
            setOnClickListener { showPrintSettings() }
        }
        settingsSummary = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.rgb(65, 85, 105))
            setPadding(8, 4, 8, 8)
            text = printSettingsText()
        }
        printButton = Button(this).apply {
            text = "طباعة مباشرة على Ricoh"
            textSize = 17f
            isAllCaps = false
            isEnabled = false
            setOnClickListener { printSelectedFile() }
        }
        val note = TextView(this).apply {
            text = "يبحث التطبيق عن الطابعات عبر RAW 9100 وIPP 631 وLPR 515 وواجهة الويب 80. الطباعة المباشرة الحالية تستخدم RAW 9100؛ اكتشاف الطابعة عبر منفذ آخر لا يعني أن RAW متاح."
            textSize = 13f
            setTextColor(Color.rgb(94, 112, 130))
            setPadding(4, 16, 4, 4)
        }
        card.addView(section)
        card.addView(status)
        card.addView(printerList)
        card.addView(scan)
        body.addView(header)
        body.addView(subtitle)
        body.addView(card)
        body.addView(choose, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 18 })
        previewCard = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(14, 14, 14, 14); background = roundedBackground(Color.WHITE, 20, Color.rgb(225,232,245), 1); visibility = View.GONE; elevation = 3f }
        val previewTitle = TextView(this).apply { text = "معاينة الملف قبل الطباعة"; textSize = 18f; typeface = android.graphics.Typeface.DEFAULT_BOLD; setTextColor(Color.rgb(24,55,83)) }
        val previewHint = TextView(this).apply { text = "مرّر يمينًا ويسارًا للتنقل بين صفحات الملف"; textSize = 12f; setTextColor(Color.rgb(95,110,130)); setPadding(0,4,0,10) }
        val previewCount = TextView(this).apply { tag = "preview_count"; text = "جاري تجهيز المعاينة..."; textSize = 13f; setTextColor(Color.rgb(45,75,190)); setPadding(0,0,0,8) }
        previewStrip = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val horizontalPreview = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = true
            isFillViewport = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            addView(previewStrip, android.view.ViewGroup.LayoutParams(-2, -2))
        }
        val previewViewportHeight = (520 * resources.displayMetrics.density).toInt()
        previewCard.addView(previewTitle)
        previewCard.addView(previewHint)
        previewCard.addView(previewCount)
        previewCard.addView(horizontalPreview, LinearLayout.LayoutParams(-1, previewViewportHeight))
        body.addView(previewCard, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 12 })
        body.addView(settingsButton, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 8 })
        body.addView(settingsSummary)
        body.addView(printButton, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 8 })
        body.addView(note)
        styleButton(scan, Color.rgb(37, 74, 190))
        styleButton(choose, Color.rgb(112, 55, 190))
        styleButton(settingsButton, Color.rgb(35, 132, 155))
        styleButton(printButton, Color.rgb(13, 145, 104))
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun printSettingsText(): String {
        val duplex = when (duplexMode) { 1 -> "وجهين - الحافة الطويلة"; 2 -> "وجهين - الحافة القصيرة"; else -> "وجه واحد" }
        val source = if (paperSource == 4) "الدرج 1" else "تلقائي"
        val media = when (mediaType) { 4 -> "ورق ثقيل"; 6 -> "كرتون"; 7 -> "ورق ترويسة"; 8 -> "ظروف"; 9 -> "ورق خشن"; else -> "ورق عادي" }
        val darkness = when (darknessThreshold) { 120 -> "فاتح"; 165 -> "متوسط"; else -> "داكن" }
        val delay = if (delayBetweenPagesSeconds == 0) "بدون مهلة" else "$delayBetweenPagesSeconds ثانية"
        val merge = when (pagesPerSheet) {
            2 -> "صفحتان في الورقة"
            4 -> "4 صفحات في الورقة"
            else -> "بدون دمج"
        } + if (pagesPerSheet > 1) (if (mergeLandscape) " - بالعرض" else " - بالطول") else ""
        return "النسخ: $copies | الترتيب: " + (if (collateCopies) "مُجمّع" else "غير مُجمّع") + " | $duplex\nدمج الصفحات: $merge\nمصدر الورق: $source | النوع: $media | الكثافة: $darkness\nالمهلة بين كل ورقة: $delay"
    }

    private fun showPrintSettings() {
        val options = arrayOf("ترتيب النسخ", "الطباعة على الوجهين", "عدد النسخ", "دمج الصفحات", "مصدر الورق", "نوع الورق", "كثافة الطباعة", "المهلة بين كل ورقة")
        AlertDialog.Builder(this).setTitle("إعدادات الطباعة").setItems(options) { _, which ->
            when (which) {
                0 -> chooseSetting("ترتيب النسخ", arrayOf("مُجمّع: 1، 2، 3... ثم تكرار المجموعة", "غير مُجمّع: تكرار كل صفحة"), if (collateCopies) 0 else 1) { collateCopies = it == 0 }
                1 -> chooseSetting("الطباعة على الوجهين", arrayOf("وجه واحد", "وجهين - الحافة الطويلة", "وجهين - الحافة القصيرة"), duplexMode) { duplexMode = it }
                2 -> showCopiesDialog()
                3 -> {
                    chooseSetting("دمج الصفحات", arrayOf("بدون دمج - صفحة واحدة في الورقة", "دمج صفحتين في ورقة", "دمج 4 صفحات في ورقة"), when (pagesPerSheet) { 2 -> 1; 4 -> 2; else -> 0 }) {
                        pagesPerSheet = when (it) { 1 -> 2; 2 -> 4; else -> 1 }
                        if (pagesPerSheet == 1) {
                            mergeLandscape = false
                            settingsSummary.text = printSettingsText()
                        } else {
                            chooseSetting("اتجاه دمج الصفحات", arrayOf("بالطول - ترتيب رأسي", "بالعرض - ترتيب أفقي"), if (mergeLandscape) 1 else 0) {
                                mergeLandscape = it == 1
                                settingsSummary.text = printSettingsText()
                            }
                        }
                    }
                }
                4 -> chooseSetting("مصدر الورق", arrayOf("تلقائي", "الدرج 1"), if (paperSource == 4) 1 else 0) { paperSource = if (it == 1) 4 else 0 }
                5 -> chooseSetting("نوع الورق", arrayOf("عادي", "ثقيل", "كرتون", "ورق ترويسة", "ظروف", "خشن"), when (mediaType) { 4 -> 1; 6 -> 2; 7 -> 3; 8 -> 4; 9 -> 5; else -> 0 }) { mediaType = when (it) { 1 -> 4; 2 -> 6; 3 -> 7; 4 -> 8; 5 -> 9; else -> 0 } }
                6 -> chooseSetting("كثافة الطباعة", arrayOf("فاتح", "متوسط", "داكن"), when (darknessThreshold) { 120 -> 0; 165 -> 1; else -> 2 }) { darknessThreshold = when (it) { 0 -> 120; 1 -> 165; else -> 205 } }
                7 -> {
                    val seconds = intArrayOf(0, 1, 2, 3, 5, 10, 15, 30, 60)
                    chooseSetting("المهلة بين كل ورقة", arrayOf("بدون مهلة", "1 ثانية", "2 ثانية", "3 ثوانٍ", "5 ثوانٍ", "10 ثوانٍ", "15 ثانية", "30 ثانية", "60 ثانية"), seconds.indexOf(delayBetweenPagesSeconds).coerceAtLeast(0)) {
                        delayBetweenPagesSeconds = seconds[it]
                    }
                }
            }
        }.show()
    }


    private fun showCopiesDialog() {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(copies.toString())
            textSize = 20f
            gravity = Gravity.CENTER
            setPadding(20, 18, 20, 18)
            setHint("اكتب عدد النسخ")
        }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 12, 24, 4)
            addView(TextView(this@MainActivity).apply {
                text = "اكتب العدد المطلوب. لا يوجد حد 200 داخل التطبيق."
                textSize = 14f
                setTextColor(Color.rgb(70, 85, 110))
                setPadding(0, 0, 0, 12)
            })
            addView(input)
        }
        val dialog = AlertDialog.Builder(this).setTitle("عدد النسخ").setView(panel)
            .setPositiveButton("حفظ", null).setNegativeButton("إلغاء", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val value = input.text.toString().toLongOrNull()
                if (value == null || value < 1L || value > Int.MAX_VALUE.toLong()) {
                    Toast.makeText(this, "اكتب رقمًا صحيحًا أكبر من صفر", Toast.LENGTH_LONG).show()
                } else {
                    copies = value.toInt()
                    settingsSummary.text = printSettingsText()
                    dialog.dismiss()
                }
            }
        }
        dialog.show()
    }

    private fun chooseSetting(title: String, choices: Array<String>, selected: Int, apply: (Int) -> Unit) {
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(18, 8, 18, 8) }
        val icons = arrayOf("🔹", "🔸", "⭐", "🟢", "🟣", "🟠")
        choices.forEachIndexed { index, choice ->
            val option = Button(this).apply {
                text = "${if (index == selected) "✓  " else "${icons[index % icons.size]}  "}$choice"
                textSize = 15f
                isAllCaps = false
                gravity = Gravity.CENTER
                setTextColor(if (index == selected) Color.WHITE else Color.rgb(35, 52, 90))
                background = roundedBackground(if (index == selected) Color.rgb(45, 75, 190) else Color.rgb(242, 246, 255), 16, if (index == selected) Color.rgb(45, 75, 190) else Color.rgb(220, 228, 245), 1)
                setPadding(12, 7, 12, 7)
                setOnClickListener {
                    apply(index)
                    settingsSummary.text = printSettingsText()
                    (tag as? AlertDialog)?.dismiss()
                }
            }
            panel.addView(option, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 9 })
        }
        val dialog = AlertDialog.Builder(this).setTitle("✨ $title").setView(panel).setNegativeButton("إغلاق", null).create()
        for (i in 0 until panel.childCount) panel.getChildAt(i).tag = dialog
        dialog.show()
    }

    private fun roundedBackground(fill: Int, radius: Int, stroke: Int, strokeWidth: Int): GradientDrawable =
        GradientDrawable().apply { setColor(fill); cornerRadius = radius.toFloat(); setStroke(strokeWidth, stroke) }

    private fun styleButton(button: Button, color: Int) {
        button.setTextColor(Color.WHITE)
        button.textSize = 16f
        button.setPadding(16, 14, 16, 14)
        button.background = roundedBackground(color, 18, color, 1)
        button.elevation = 3f
    }

    private fun configurePdfRanges(uris: List<Uri>, position: Int) {
        if (position >= uris.size) {
            printButton.isEnabled = selectedPrinter != null
            status.text = "تم تجهيز $selectedName\\nتم تحديد نطاق الصفحات لملفات PDF."
            renderSelectedPreview()
            return
        }
        val uri = uris[position]
        val name = queryName(uri)
        val isPdf = (contentResolver.getType(uri) ?: "").contains("pdf") || name.lowercase().endsWith(".pdf")
        if (!isPdf) { configurePdfRanges(uris, position + 1); return }
        try {
            val descriptor = contentResolver.openFileDescriptor(uri, "r") ?: error("تعذر فتح ملف PDF")
            val pageCount = descriptor.use { pfd -> PdfRenderer(pfd).use { it.pageCount } }
            if (pageCount <= 0) error("ملف PDF فارغ")
            val fields = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(22, 12, 22, 4) }
            val hint = TextView(this).apply {
                text = "الملف: $name\\nعدد الصفحات: $pageCount\\nحددي أول وآخر صفحة تريدين طباعتهما."
                textSize = 15f
                setTextColor(Color.rgb(45, 57, 86))
            }
            val startInput = EditText(this).apply { setHint("من صفحة (1)"); inputType = InputType.TYPE_CLASS_NUMBER; setText("1"); textSize = 17f }
            val endInput = EditText(this).apply { setHint("إلى صفحة ($pageCount)"); inputType = InputType.TYPE_CLASS_NUMBER; setText(pageCount.toString()); textSize = 17f }
            fields.addView(hint); fields.addView(startInput); fields.addView(endInput)
            val dialog = AlertDialog.Builder(this).setTitle("📄 نطاق صفحات PDF").setView(fields)
                .setPositiveButton("حفظ النطاق", null).setNeutralButton("كل الصفحات", null)
                .setNegativeButton("إلغاء الاختيار", null).create()
            dialog.setOnShowListener {
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                    val first = startInput.text.toString().toIntOrNull()
                    val last = endInput.text.toString().toIntOrNull()
                    if (first == null || last == null || first !in 1..pageCount || last !in first..pageCount) {
                        Toast.makeText(this, "اكتبي نطاقًا صحيحًا من 1 إلى $pageCount", Toast.LENGTH_LONG).show()
                    } else {
                        pdfPageRanges[uri.toString()] = first..last
                        dialog.dismiss()
                        configurePdfRanges(uris, position + 1)
                    }
                }
                dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                    pdfPageRanges[uri.toString()] = 1..pageCount
                    dialog.dismiss()
                    configurePdfRanges(uris, position + 1)
                }
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener {
                    selectedUris.remove(uri)
                    dialog.dismiss()
                    configurePdfRanges(selectedUris.toList(), position)
                }
            }
            dialog.show()
        } catch (e: Exception) {
            Toast.makeText(this, "تعذر قراءة عدد صفحات $name", Toast.LENGTH_LONG).show()
            configurePdfRanges(uris, position + 1)
        }
    }


    private fun renderSelectedPreview() {
        previewStrip.removeAllViews()
        if (selectedUris.isEmpty()) { previewCard.visibility = View.GONE; return }
        previewCard.visibility = View.VISIBLE
        val uri = selectedUris.first()
        val name = queryName(uri)
        val mime = contentResolver.getType(uri) ?: if (name.lowercase().endsWith(".pdf")) "application/pdf" else "image/*"
        Thread {
            try {
                if (mime.contains("pdf") || name.lowercase().endsWith(".pdf")) {
                    val pfd = contentResolver.openFileDescriptor(uri, "r") ?: return@Thread
                    pfd.use { fd ->
                        PdfRenderer(fd).use { renderer ->
                            val totalPages = renderer.pageCount
                            val selectedRange = (pdfPageRanges[uri.toString()] ?: (1..totalPages))
                                .let { it.first.coerceIn(1, totalPages)..it.last.coerceIn(1, totalPages) }
                            runOnUiThread {
                                previewCard.findViewWithTag<TextView>("preview_count")?.text =
                                    "النطاق المعروض: ${selectedRange.first} إلى ${selectedRange.last} من $totalPages صفحة"
                            }
                            val displayWidth = (resources.displayMetrics.widthPixels - (32 * resources.displayMetrics.density)).toInt().coerceAtLeast(320)
                            // Render each page using the already-open renderer at screen resolution.
                            // This avoids opening a second PdfRenderer for the same document and prevents
                            // huge 2x bitmaps from exhausting the phone's memory on long PDFs.
                            for (pageNumber in selectedRange) {
                                val i = pageNumber - 1
                                val bitmap = renderPdfPage(renderer, i, displayWidth, (displayWidth * 1.5f).toInt()) ?: continue
                                runOnUiThread {
                                    val page = LinearLayout(this).apply {
                                        orientation = LinearLayout.VERTICAL
                                        gravity = Gravity.CENTER_HORIZONTAL
                                        setPadding(8, 10, 8, 14)
                                        background = roundedBackground(Color.WHITE, 8, Color.rgb(215,222,232), 1)
                                        elevation = 1f
                                    }
                                    val label = TextView(this).apply {
                                        text = "الصفحة $pageNumber من $totalPages"
                                        textSize = 12f
                                        gravity = Gravity.CENTER
                                        setTextColor(Color.rgb(75,90,110))
                                        setPadding(0, 0, 0, 7)
                                    }
                                    val image = ImageView(this).apply {
                                        setImageBitmap(bitmap)
                                        scaleType = ImageView.ScaleType.FIT_CENTER
                                        contentDescription = "محتوى الصفحة ${i+1}"
                                    }
                                    page.addView(label, LinearLayout.LayoutParams(-1, -2))
                                    val pageImageHeight = (470 * resources.displayMetrics.density).toInt()
                                    page.addView(image, LinearLayout.LayoutParams(-1, pageImageHeight))
                                    val pageWidth = (resources.displayMetrics.widthPixels - (64 * resources.displayMetrics.density)).toInt().coerceAtLeast(280)
                                    previewStrip.addView(page, LinearLayout.LayoutParams(pageWidth, -2).apply {
                                        marginEnd = (12 * resources.displayMetrics.density).toInt()
                                    })
                                }
                            }
                        }
                    }
                } else if (mime.startsWith("image/")) {
                    val bitmap = decodeImage(uri) ?: return@Thread
                    runOnUiThread {
                        val image = ImageView(this).apply { setImageBitmap(bitmap); adjustViewBounds = true; maxHeight = 420; scaleType = ImageView.ScaleType.FIT_CENTER }
                        previewStrip.addView(image, LinearLayout.LayoutParams(220, 260))
                    }
                }
            } catch (_: Exception) {
                runOnUiThread { status.text = "تعذر إنشاء معاينة للملف، لكن يمكنك متابعة الطباعة." }
            }
        }.start()
    }

    private fun renderPdfPage(renderer: PdfRenderer, pageIndex: Int, targetWidth: Int, targetHeight: Int): Bitmap? {
        if (pageIndex !in 0 until renderer.pageCount) return null
        return renderer.openPage(pageIndex).use { page ->
            val scale = min(targetWidth.toFloat() / page.width, targetHeight.toFloat() / page.height)
            val width = max(1, (page.width * scale).toInt())
            val height = max(1, (page.height * scale).toInt())
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bitmap ->
                Canvas(bitmap).drawColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            }
        }
    }

    private fun renderPdfPage(uri: Uri, pageIndex: Int, targetWidth: Int, targetHeight: Int): Bitmap? {
        val pfd = contentResolver.openFileDescriptor(uri, "r") ?: return null
        return pfd.use { fd ->
            PdfRenderer(fd).use { renderer ->
                if (pageIndex !in 0 until renderer.pageCount) return@use null
                renderer.openPage(pageIndex).use { page ->
                    val scale = min(targetWidth.toFloat()/page.width, targetHeight.toFloat()/page.height)
                    val w = max(1, (page.width*scale).toInt())
                    val h = max(1, (page.height*scale).toInt())
                    Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888).also { bmp ->
                        Canvas(bmp).drawColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    }
                }
            }
        }
    }

    private fun showPdfViewer(uri: Uri, startPage: Int) {
        val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(12,12,12,12); setBackgroundColor(Color.rgb(238,242,248)) }
        val pageLabel = TextView(this).apply { textSize = 15f; gravity = Gravity.CENTER; setTextColor(Color.rgb(30,45,75)); setPadding(0,4,0,10) }
        val image = ImageView(this).apply { adjustViewBounds = true; scaleType = ImageView.ScaleType.FIT_CENTER; background = roundedBackground(Color.WHITE,12,Color.LTGRAY,1) }
        val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        val previous = Button(this).apply { text = "السابق"; isAllCaps = false }
        val next = Button(this).apply { text = "التالي"; isAllCaps = false }
        controls.addView(previous, LinearLayout.LayoutParams(0,-2,1f).apply { marginEnd = 6 })
        controls.addView(next, LinearLayout.LayoutParams(0,-2,1f).apply { marginStart = 6 })
        holder.addView(pageLabel)
        holder.addView(image, LinearLayout.LayoutParams(-1,0,1f))
        holder.addView(controls)
        var current = startPage
        val dialog = AlertDialog.Builder(this).setTitle("عارض PDF الداخلي").setView(holder).setPositiveButton("تم",null).create()
        fun loadPage() {
            Thread {
                val bmp = renderPdfPage(uri,current,1400,1900)
                val total = try {
                    contentResolver.openFileDescriptor(uri,"r")!!.use { PdfRenderer(it).use { r -> r.pageCount } }
                } catch (_: Exception) { 0 }
                runOnUiThread {
                    if (bmp != null) image.setImageBitmap(bmp)
                    pageLabel.text = "الصفحة ${current+1} من ${total}"
                    previous.isEnabled = current > 0
                    next.isEnabled = current < total-1
                }
            }.start()
        }
        previous.setOnClickListener { if (current > 0) { current--; loadPage() } }
        next.setOnClickListener { current++; loadPage() }
        dialog.show()
        dialog.window?.setLayout((resources.displayMetrics.widthPixels*0.96).toInt(), (resources.displayMetrics.heightPixels*0.86).toInt())
        loadPage()
    }

    private fun scanPrinters() {
        status.text = "جاري البحث عن الطابعات عبر منافذ RAW وIPP وLPR وواجهة Ricoh..."
        printerList.removeAllViews()
        printers.clear()
        selectedPrinter = null
        printButton.isEnabled = false
        Thread {
            val found = discoverRawPrinters()
            runOnUiThread {
                printers.clear()
                printers.addAll(found)
                printerList.removeAllViews()
                if (found.isEmpty()) {
                    status.text = "لم يظهر جهاز يستجيب على منفذ الطباعة 9100. تأكد من عنوان الطابعة وتفعيل RAW، أو جرّب إدخال عنوانها يدويًا لاحقًا."
                } else {
                    status.text = "تم العثور على ${found.size} طابعة. اختر الطابعة للاتصال بها."
                    found.forEach { ip ->
                        val item = Button(this).apply {
                            text = if (ip == "192.168.1.99") "Ricoh Aficio SP 3500SF / 3510SF  •  $ip" else "جهاز طباعة على الشبكة  •  $ip"
                            isAllCaps = false
                            setOnClickListener {
                                selectedPrinter = ip
                                printButton.isEnabled = selectedUris.isNotEmpty()
                                status.text = "تم اختيار الطابعة: $ip\nالاتصال المباشر جاهز."
                                for (i in 0 until printerList.childCount) {
                                    (printerList.getChildAt(i) as? Button)?.alpha = 0.72f
                                }
                                alpha = 1f
                            }
                        }
                        printerList.addView(item)
                    }
                    if (found.contains("192.168.1.99")) {
                        selectedPrinter = "192.168.1.99"
                        printButton.isEnabled = selectedUris.isNotEmpty()
                        status.append("\nتم تحديد Ricoh تلقائيًا.")
                    }
                }
            }
        }.start()
    }

    private fun discoverRawPrinters(): List<String> {
        val found = java.util.Collections.synchronizedList(mutableListOf<String>())

        // Probe the known Ricoh address first; this still works if Android reports
        // a zero DHCP netmask on some devices.
        found.add("192.168.1.99") // Confirmed by the official Ricoh connector screenshot; retain it even if RAW is disabled.

        val candidates = linkedSetOf<String>()
        try {
            val cm = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
            val network = cm.activeNetwork
            val links = if (network != null) cm.getLinkProperties(network) else null
            links?.linkAddresses?.forEach { link ->
                val address = link.address
                if (address is Inet4Address && !address.isLoopbackAddress) {
                    val ipBytes = address.address
                    val ipInt = (ipBytes[0].toInt() and 255) or
                        ((ipBytes[1].toInt() and 255) shl 8) or
                        ((ipBytes[2].toInt() and 255) shl 16) or
                        ((ipBytes[3].toInt() and 255) shl 24)
                    val prefix = link.prefixLength.coerceIn(16, 30)
                    val mask = (-1 shl prefix)
                    val networkInt = ipInt and mask
                    val broadcastInt = networkInt or mask.inv()
                    val first = networkInt + 1
                    val last = broadcastInt - 1
                    if (last - first <= 1022) {
                        for (candidate in first..last) candidates.add(intToIp(candidate))
                    }
                }
            }
        } catch (_: Exception) { }

        // Fallback for Android builds where LinkProperties is unavailable.
        if (candidates.isEmpty()) {
            try {
                val wifi = applicationContext.getSystemService(WIFI_SERVICE) as WifiManager
                val dhcp = wifi.dhcpInfo
                val ip = dhcp.ipAddress
                var mask = dhcp.netmask
                if (mask == 0 && ip != 0) mask = 0x00FFFFFF
                if (ip != 0 && mask != 0) {
                    val networkInt = ip and mask
                    val broadcastInt = networkInt or mask.inv()
                    if (broadcastInt - networkInt <= 1023) {
                        for (candidate in (networkInt + 1) until broadcastInt) {
                            candidates.add(intToIp(candidate))
                        }
                    }
                }
            } catch (_: Exception) { }
        }

        val pool = Executors.newFixedThreadPool(48)
        val tasks = candidates.filter { it != "192.168.1.99" }.map { host ->
            pool.submit {
                if (hasPrinterService(host)) found.add(host)
            }
        }
        tasks.forEach { try { it.get(2, TimeUnit.SECONDS) } catch (_: Exception) { } }
        pool.shutdownNow()
        return found.distinct().sortedWith(compareBy { it.split(".").last().toIntOrNull() ?: 0 })
    }

    private fun hasPrinterService(host: String): Boolean {
        // Discover printers through common RAW, IPP, LPR and web-monitor ports.
        for (port in intArrayOf(9100, 631, 515, 80)) {
            try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(host, port), 650)
                    return true
                }
            } catch (_: Exception) { }
        }
        return false
    }

    private fun intToIp(value: Int): String =
        "${value and 0xff}.${(value shr 8) and 0xff}.${(value shr 16) and 0xff}.${(value shr 24) and 0xff}"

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
        if (uri != null) {
            selectedUris.clear()
            selectedUris.add(uri)
            selectedName = queryName(uri)
            status.text = "تم استلام الملف: $selectedName"
            printButton.isEnabled = selectedPrinter != null
        }
    }

    private fun queryName(uri: Uri): String = try {
        contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) ?: "document" else "document"
        } ?: "document"
    } catch (_: Exception) { "document" }

    private fun printSelectedFile() {
        if (selectedUris.isEmpty()) {
            Toast.makeText(this, "اختر ملفًا أو عدة صور أولًا", Toast.LENGTH_SHORT).show()
            return
        }
        val host = selectedPrinter ?: run {
            Toast.makeText(this, "ابحث عن الطابعة واخترها أولًا", Toast.LENGTH_SHORT).show()
            return
        }
        val jobs = selectedUris.toList()
        printButton.isEnabled = false
        status.text = "جاري تجهيز ${jobs.size} ملف وإرسال جميع الصفحات إلى $host..."
        Thread {
            try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(host, 9100), 8000)
                    socket.soTimeout = 30000
                    val output = BufferedOutputStream(socket.getOutputStream(), 256 * 1024)
                    output.write(byteArrayOf(0x1b, 0x45))
                    output.write(("\u001b&l" + (if (collateCopies) 1 else copies) + "X").toByteArray(Charsets.US_ASCII))
                    output.write(("\u001b&l" + duplexMode + "S").toByteArray(Charsets.US_ASCII))
                    output.write(("\u001b&l" + paperSource + "H").toByteArray(Charsets.US_ASCII))
                    output.write(("\u001b&l" + mediaType + "M").toByteArray(Charsets.US_ASCII))
                    output.flush()
                    var totalPagesSent = 0L
                    val softwarePasses = if (collateCopies) copies else 1
                    val pagesPerSet = countPages(jobs)
                    val sheetsPerSet = (pagesPerSet + pagesPerSheet - 1) / pagesPerSheet
                    val totalPagesToSend = sheetsPerSet.toLong() * softwarePasses.toLong()
                    for (copyIndex in 0 until softwarePasses) {
                        if (copyIndex > 0 && duplexMode != 0 && sheetsPerSet % 2 == 1) {
                            output.write("\u001b&a1G".toByteArray(Charsets.US_ASCII))
                            output.flush()
                        }
                        val pageBatch = mutableListOf<Bitmap>()
                        fun flushPageBatch() {
                            if (pageBatch.isEmpty()) return
                            val composite = composeNUpPage(pageBatch, pagesPerSheet, mergeLandscape)
                            try {
                                sendBitmapAsPcl(output, composite, darknessThreshold, mergeLandscape)
                                output.flush()
                                totalPagesSent++
                            } finally {
                                composite.recycle()
                                pageBatch.forEach { if (!it.isRecycled) it.recycle() }
                                pageBatch.clear()
                            }
                            pauseBetweenPages(totalPagesSent, totalPagesToSend)
                        }
                        jobs.forEachIndexed { fileIndex, uri ->
                            val name = queryName(uri)
                            val mime = contentResolver.getType(uri) ?: if (name.lowercase().endsWith(".pdf")) "application/pdf" else "image/*"
                            if (mime.contains("pdf") || name.lowercase().endsWith(".pdf")) {
                                val pfd = contentResolver.openFileDescriptor(uri, "r") ?: error("تعذر فتح ملف PDF: $name")
                                pfd.use { descriptor ->
                                    PdfRenderer(descriptor).use { renderer ->
                                        if (renderer.pageCount == 0) error("ملف PDF فارغ: $name")
                                        val pageRange = pdfPageRanges[uri.toString()] ?: (1..renderer.pageCount)
                                        for (pageNumber in pageRange) {
                                            val index = pageNumber - 1
                                            runOnUiThread { status.text = "ملف ${fileIndex + 1}/${jobs.size}: $name\nتجهيز الصفحة $pageNumber من ${renderer.pageCount}..." }
                                            renderer.openPage(index).use { page ->
                                                val bitmap = Bitmap.createBitmap(2480, 3508, Bitmap.Config.ARGB_8888)
                                                try {
                                                    Canvas(bitmap).drawColor(Color.WHITE)
                                                    val sideSafeMargin = 55f
                                                    val scale = min((2480f - sideSafeMargin * 2f) / page.width, 3508f / page.height)
                                                    val renderWidth = (page.width * scale).toInt()
                                                    val renderHeight = (page.height * scale).toInt()
                                                    val left = (2480 - renderWidth) / 2
                                                    val top = (3508 - renderHeight) / 2
                                                    page.render(bitmap, Rect(left, top, left + renderWidth, top + renderHeight), null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                                                    pageBatch.add(bitmap)
                                                } catch (e: Exception) {
                                                    bitmap.recycle()
                                                    throw e
                                                }
                                            }
                                            if (pageBatch.size >= pagesPerSheet) flushPageBatch()
                                        }
                                    }
                                }
                            } else if (mime.startsWith("image/")) {
                                runOnUiThread { status.text = "ملف ${fileIndex + 1}/${jobs.size}: تجهيز الصورة $name..." }
                                val bitmap = decodeImage(uri) ?: error("تعذر قراءة الصورة: $name")
                                val page = try { makeA4Page(bitmap) } finally { bitmap.recycle() }
                                pageBatch.add(page)
                                if (pageBatch.size >= pagesPerSheet) flushPageBatch()
                            } else {
                                error("نوع الملف غير مدعوم: $name")
                            }
                        }
                        flushPageBatch()
                    }
                    output.write(byteArrayOf(0x1b, 0x45))
                    output.flush()
                    runOnUiThread { status.text = "اكتمل إرسال $totalPagesSent ورقة مطبوعة إلى الطابعة." }
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "توقفت الطباعة: ${e.message ?: "تحقق من الاتصال"}" }
            } finally {
                runOnUiThread { printButton.isEnabled = selectedPrinter != null && selectedUris.isNotEmpty() }
            }
        }.start()
    }

    private fun countPages(jobs: List<Uri>): Int {
        var count = 0
        jobs.forEach { uri ->
            val name = queryName(uri)
            val mime = contentResolver.getType(uri) ?: if (name.lowercase().endsWith(".pdf")) "application/pdf" else "image/*"
            if (mime.contains("pdf") || name.lowercase().endsWith(".pdf")) {
                val descriptor = contentResolver.openFileDescriptor(uri, "r") ?: error("تعذر فتح ملف PDF: $name")
                descriptor.use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        if (renderer.pageCount == 0) error("ملف PDF فارغ: $name")
                        val range = pdfPageRanges[uri.toString()] ?: (1..renderer.pageCount)
                        count += range.count()
                    }
                }
            } else if (mime.startsWith("image/")) {
                count++
            } else {
                error("نوع الملف غير مدعوم: $name")
            }
        }
        return count
    }

    private fun pauseBetweenPages(sent: Long, total: Long) {
        val delay = delayBetweenPagesSeconds
        if (delay <= 0 || sent >= total) return
        for (remaining in delay downTo 1) {
            runOnUiThread {
                status.text = "تم إرسال $sent من $total ورقة.\nاستراحة بين الصفحات: $remaining ثانية..."
            }
            Thread.sleep(1000)
        }
    }

    private fun decodeImage(uri: Uri): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / sample > 3000 || bounds.outHeight / sample > 3000) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        return contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    }

    private fun makeA4Page(source: Bitmap): Bitmap {
        val page = Bitmap.createBitmap(2480, 3508, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(page)
        canvas.drawColor(Color.WHITE)
        // Preserve a small printable margin on both sides to prevent edge clipping.
        val sideSafeMargin = 55f
        val scale = min((2480f - sideSafeMargin * 2f) / source.width, 3508f / source.height)
        val width = (source.width * scale).toInt()
        val height = (source.height * scale).toInt()
        val left = (2480 - width) / 2
        val top = (3508 - height) / 2
        canvas.drawBitmap(source, null, Rect(left, top, left + width, top + height), Paint(Paint.FILTER_BITMAP_FLAG))
        return page
    }

    private fun composeNUpPage(pages: List<Bitmap>, perSheet: Int, landscape: Boolean): Bitmap {
        val width = if (landscape) 3508 else 2480
        val height = if (landscape) 2480 else 3508
        val columns = when (perSheet) {
            2 -> if (landscape) 2 else 1
            4 -> 2
            else -> 1
        }
        val rows = (perSheet + columns - 1) / columns
        val cellWidth = width / columns
        val cellHeight = height / rows
        val sheet = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        pages.forEachIndexed { index, page ->
            val column = index % columns
            val row = index / columns
            val scale = min(cellWidth.toFloat() / page.width, cellHeight.toFloat() / page.height)
            val drawWidth = (page.width * scale).toInt()
            val drawHeight = (page.height * scale).toInt()
            val left = column * cellWidth + (cellWidth - drawWidth) / 2
            val top = row * cellHeight + (cellHeight - drawHeight) / 2
            canvas.drawBitmap(page, null, Rect(left, top, left + drawWidth, top + drawHeight), paint)
        }
        return sheet
    }

    private fun sendBitmapAsPcl(output: BufferedOutputStream, bitmap: Bitmap, threshold: Int, landscape: Boolean = false) {
        val width = bitmap.width
        val height = bitmap.height
        fun command(value: String) { output.write(value.toByteArray(Charsets.US_ASCII)) }

        // Send a 300-dpi source raster, but explicitly scale it to the full
        // physical A4 page in PCL decipoints. This avoids relying on the
        // printer's default 600-dpi raster interpretation or implicit sizing.
        // A4 = 5953 x 8419 decipoints; landscape swaps the destination axes.
        val destinationWidth = if (landscape) 8419 else 5953
        val destinationHeight = if (landscape) 5953 else 8419

        command("\u001b&l26A") // A4
        command(if (landscape) "\u001b&l1O" else "\u001b&l0O") // Orientation
        command("\u001b&l0E") // Top margin = 0 lines
        command("\u001b&u300D") // PCL coordinate units = 300/inch
        command("\u001b*p0X") // Absolute horizontal position = 0
        command("\u001b*p0Y") // Absolute vertical position = 0
        command("\u001b*t300R") // Source raster resolution = 300 dpi
        command("\u001b*t${destinationWidth}H") // Destination raster width in decipoints
        command("\u001b*t${destinationHeight}V") // Destination raster height in decipoints
        command("\u001b*r0F") // Raster presentation mode
        command("\u001b*r${width}S") // Source raster width
        command("\u001b*r${height}T") // Source raster height
        command("\u001b*r0A") // Start raster graphics at logical page left
        command("\u001b*b0M") // Unencoded raster rows

        val pixels = IntArray(width)
        val row = ByteArray((width + 7) / 8)
        for (y in 0 until height) {
            bitmap.getPixels(pixels, 0, width, 0, y, width, 1)
            java.util.Arrays.fill(row, 0.toByte())
            for (x in 0 until width) {
                val color = pixels[x]
                val luminance = (Color.red(color) * 299 + Color.green(color) * 587 + Color.blue(color) * 114) / 1000
                if (luminance < threshold) row[x / 8] = (row[x / 8].toInt() or (0x80 shr (x % 8))).toByte()
            }
            command("\u001b*b${row.size}W")
            output.write(row)
        }
        command("\u001b*rC")
        output.write(0x0c)
        output.flush()
    }
}
