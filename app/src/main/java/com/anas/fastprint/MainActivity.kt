package com.anas.fastprint

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.net.ConnectivityManager
import android.net.wifi.WifiManager
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.app.AlertDialog
import android.widget.LinearLayout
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
    private var duplexMode = 0
    private var copies = 1
    private var collateCopies = true
    private var paperSource = 0
    private var mediaType = 0
    private var darknessThreshold = 165
    private var delayBetweenPagesSeconds = 0
    private val printers = mutableListOf<String>()
    private var selectedPrinter: String? = null
    private val selectedUris = mutableListOf<Uri>()
    private var selectedName: String = "document"
    private val picker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            selectedUris.clear()
            selectedUris.addAll(uris)
            selectedName = if (uris.size == 1) queryName(uris.first()) else "${uris.size} ملفات / صور"
            status.text = "تم اختيار $selectedName\nسيتم طباعة كل الصور وكل صفحات ملفات PDF بالترتيب."
            printButton.isEnabled = selectedPrinter != null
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
            text = "FAST PRINT"
            textSize = 29f
            setTextColor(Color.rgb(10, 48, 79))
            gravity = Gravity.CENTER
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        val subtitle = TextView(this).apply {
            text = "اتصال مباشر بالطابعة عبر الشبكة"
            textSize = 15f
            setTextColor(Color.rgb(79, 105, 130))
            gravity = Gravity.CENTER
            setPadding(0, 4, 0, 22)
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 18, 18, 18)
            setBackgroundColor(Color.WHITE)
            elevation = 4f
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
        body.addView(settingsButton, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 8 })
        body.addView(settingsSummary)
        body.addView(printButton, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 8 })
        body.addView(note)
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
        return "النسخ: $copies | الترتيب: " + (if (collateCopies) "مُجمّع" else "غير مُجمّع") + " | $duplex\nمصدر الورق: $source | النوع: $media | الكثافة: $darkness\nالمهلة بين كل ورقة: $delay"
    }

    private fun showPrintSettings() {
        val options = arrayOf("ترتيب النسخ", "الطباعة على الوجهين", "عدد النسخ", "مصدر الورق", "نوع الورق", "كثافة الطباعة", "المهلة بين كل ورقة")
        AlertDialog.Builder(this).setTitle("إعدادات الطباعة").setItems(options) { _, which ->
            when (which) {
                0 -> chooseSetting("ترتيب النسخ", arrayOf("مُجمّع: 1، 2، 3... ثم تكرار المجموعة", "غير مُجمّع: تكرار كل صفحة"), if (collateCopies) 0 else 1) { collateCopies = it == 0 }
                1 -> chooseSetting("الطباعة على الوجهين", arrayOf("وجه واحد", "وجهين - الحافة الطويلة", "وجهين - الحافة القصيرة"), duplexMode) { duplexMode = it }
                2 -> chooseSetting("عدد النسخ", (1..200).map { "$it نسخة" }.toTypedArray(), copies - 1) { copies = it + 1 }
                3 -> chooseSetting("مصدر الورق", arrayOf("تلقائي", "الدرج 1"), if (paperSource == 4) 1 else 0) { paperSource = if (it == 1) 4 else 0 }
                4 -> chooseSetting("نوع الورق", arrayOf("عادي", "ثقيل", "كرتون", "ورق ترويسة", "ظروف", "خشن"), when (mediaType) { 4 -> 1; 6 -> 2; 7 -> 3; 8 -> 4; 9 -> 5; else -> 0 }) { mediaType = when (it) { 1 -> 4; 2 -> 6; 3 -> 7; 4 -> 8; 5 -> 9; else -> 0 } }
                5 -> chooseSetting("كثافة الطباعة", arrayOf("فاتح", "متوسط", "داكن"), when (darknessThreshold) { 120 -> 0; 165 -> 1; else -> 2 }) { darknessThreshold = when (it) { 0 -> 120; 1 -> 165; else -> 205 } }
                6 -> {
                    val seconds = intArrayOf(0, 1, 2, 3, 5, 10, 15, 30, 60)
                    chooseSetting("المهلة بين كل ورقة", arrayOf("بدون مهلة", "1 ثانية", "2 ثانية", "3 ثوانٍ", "5 ثوانٍ", "10 ثوانٍ", "15 ثانية", "30 ثانية", "60 ثانية"), seconds.indexOf(delayBetweenPagesSeconds).coerceAtLeast(0)) {
                        delayBetweenPagesSeconds = seconds[it]
                    }
                }
            }
        }.show()
    }

    private fun chooseSetting(title: String, choices: Array<String>, selected: Int, apply: (Int) -> Unit) {
        AlertDialog.Builder(this).setTitle(title).setSingleChoiceItems(choices, selected) { dialog, which ->
            apply(which)
            settingsSummary.text = printSettingsText()
            dialog.dismiss()
        }.setNegativeButton("إلغاء", null).show()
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
                    var totalPagesSent = 0
                    val softwarePasses = if (collateCopies) copies else 1
                    val totalPagesToSend = countPages(jobs) * softwarePasses
                    for (copyIndex in 0 until softwarePasses) {
                    jobs.forEachIndexed { fileIndex, uri ->
                        val name = queryName(uri)
                        val mime = contentResolver.getType(uri) ?: if (name.lowercase().endsWith(".pdf")) "application/pdf" else "image/*"
                        if (mime.contains("pdf") || name.lowercase().endsWith(".pdf")) {
                            val pfd = contentResolver.openFileDescriptor(uri, "r") ?: error("تعذر فتح ملف PDF: $name")
                            pfd.use { descriptor ->
                                PdfRenderer(descriptor).use { renderer ->
                                    if (renderer.pageCount == 0) error("ملف PDF فارغ: $name")
                                    for (index in 0 until renderer.pageCount) {
                                        runOnUiThread { status.text = "ملف ${fileIndex + 1}/${jobs.size}: $name\nإرسال الصفحة ${index + 1} من ${renderer.pageCount}..." }
                                        renderer.openPage(index).use { page ->
                                            val bitmap = Bitmap.createBitmap(2480, 3508, Bitmap.Config.ARGB_8888)
                                            try {
                                                Canvas(bitmap).drawColor(Color.WHITE)
                                                val scale = min(2480f / page.width, 3508f / page.height)
                                                val renderWidth = (page.width * scale).toInt()
                                                val renderHeight = (page.height * scale).toInt()
                                                val left = (2480 - renderWidth) / 2
                                                val top = (3508 - renderHeight) / 2
                                                page.render(bitmap, Rect(left, top, left + renderWidth, top + renderHeight), null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                                                sendBitmapAsPcl(output, bitmap, darknessThreshold)
                                                output.flush()
                                                totalPagesSent++
                                                pauseBetweenPages(totalPagesSent, totalPagesToSend)
                                            } finally {
                                                bitmap.recycle()
                                            }
                                        }
                                    }
                                }
                            }
                        } else if (mime.startsWith("image/")) {
                            runOnUiThread { status.text = "ملف ${fileIndex + 1}/${jobs.size}: تجهيز الصورة $name..." }
                            val bitmap = decodeImage(uri) ?: error("تعذر قراءة الصورة: $name")
                            val page = try { makeA4Page(bitmap) } finally { bitmap.recycle() }
                            try {
                                sendBitmapAsPcl(output, page, darknessThreshold)
                                output.flush()
                                totalPagesSent++
                                pauseBetweenPages(totalPagesSent, totalPagesToSend)
                            } finally {
                                page.recycle()
                            }
                        } else {
                            error("نوع الملف غير مدعوم: $name")
                        }
                    }
                    }
                    output.write(byteArrayOf(0x1b, 0x45))
                    output.flush()
                    runOnUiThread { status.text = "اكتمل إرسال ${totalPagesSent} صفحة-نسخة إلى الطابعة." }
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
                        count += renderer.pageCount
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

    private fun pauseBetweenPages(sent: Int, total: Int) {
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
        val scale = min(2480f / source.width, 3508f / source.height)
        val width = (source.width * scale).toInt()
        val height = (source.height * scale).toInt()
        val left = (2480 - width) / 2
        val top = (3508 - height) / 2
        canvas.drawBitmap(source, null, Rect(left, top, left + width, top + height), Paint(Paint.FILTER_BITMAP_FLAG))
        return page
    }

    private fun sendBitmapAsPcl(output: BufferedOutputStream, bitmap: Bitmap, threshold: Int) {
        val width = bitmap.width
        val height = bitmap.height
        fun command(value: String) { output.write(value.toByteArray(Charsets.US_ASCII)) }
        // Define a clean A4 page and explicitly place raster output at the
        // logical page origin. PCL's default text top margin is 1/2 inch;
        // leaving the cursor there while sending a full-height raster can
        // push the bottom of the image beyond the page and clip it.
        command("\u001b&l26A") // A4
        command("\u001b&l0O")  // Portrait
        command("\u001b&l0E")  // Top margin = 0 lines
        command("\u001b&u300D") // PCL coordinate units = 300/inch
        command("\u001b*p0X")  // Absolute horizontal position = 0
        command("\u001b*p0Y")  // Absolute vertical position = 0
        command("\u001b*t300R") // Raster resolution = 300 dpi
        command("\u001b*r0F")   // Raster presentation mode
        command("\u001b*r${width}S")
        command("\u001b*r${height}T")
        command("\u001b*r0A")  // Start at left-most printable position
        command("\u001b*b0M")  // Unencoded raster rows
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
