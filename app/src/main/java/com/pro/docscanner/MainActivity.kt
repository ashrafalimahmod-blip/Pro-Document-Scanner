package com.pro.docscanner
import android.content.Intent
import android.graphics.*
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import kotlin.math.max

class Page(var orig: Bitmap) {
    var filter = 0; var rot = 0
    private fun rotated(b: Bitmap) = if (rot == 0) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(rot.toFloat()) }, true)
    fun out() = Scan.filter(rotated(orig), filter)
    fun thumb(): Bitmap { val k = 320f / max(orig.width, orig.height); return Scan.filter(rotated(Bitmap.createScaledBitmap(orig, max(1, (orig.width * k).toInt()), max(1, (orig.height * k).toInt()), true)), filter) }
}
object Store { val pages = ArrayList<Page>(); var sel = 0 }

class MainActivity : ComponentActivity() {
    private lateinit var strip: LinearLayout; private lateinit var root: LinearLayout
    private lateinit var sF: Spinner; private lateinit var sQ: Spinner; private lateinit var sCap: Spinner
    private lateinit var sL: Spinner; private lateinit var sS: Spinner; private lateinit var cbN: CheckBox
    private var camView: ScanCam? = null

    private val pick = registerForActivityResult(ActivityResultContracts.GetMultipleContents()) { addUris(it) }
    private val perm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) openCam() else toast("يلزم إذن الكاميرا") }
    private val save = registerForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { it?.let(::export) }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun btn(t: String, f: () -> Unit) = Button(this).apply { text = t; setOnClickListener { f() } }
    private fun spin(l: String, vararg items: String): Spinner {
        val s = Spinner(this); s.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, items)
        root.addView(LinearLayout(this).apply { addView(TextView(context).apply { text = l; width = dp(110) }); addView(s) }); return s
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(24), dp(14), dp(14)); layoutDirection = View.LAYOUT_DIRECTION_RTL }
        root.addView(TextView(this).apply { text = "Pro Document Scanner"; textSize = 22f; setTextColor(Color.rgb(8, 120, 90)) })
        root.addView(TextView(this).apply { text = "مجاني 100% • بدون إعلانات • أوفلاين • بلا علامة مائية" })
        root.addView(LinearLayout(this).apply { addView(btn("📷 مسح") { perm.launch(android.Manifest.permission.CAMERA) }); addView(btn("🖼 استيراد صور") { pick.launch("image/*") }) })
        strip = LinearLayout(this); root.addView(HorizontalScrollView(this).apply { addView(strip) }, LinearLayout.LayoutParams(-1, dp(150)))
        root.addView(LinearLayout(this).apply {
            addView(btn("✂ قص تلقائي") { cur()?.let { p -> p.orig = Scan.autoCrop(p.orig); refresh() } })
            addView(btn("⟳ تدوير") { cur()?.let { p -> p.rot = (p.rot + 90) % 360; refresh() } })
            addView(btn("🗑 حذف") { cur()?.let { Store.pages.remove(it); Store.sel = 0; refresh() } })
        })
        sF = spin("فلتر الصفحة", "أصلي", "ناصع البياض", "إزالة الظلال", "أبيض وأسود حاد", "وضوح المخططات")
        sF.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, i: Int, id: Long) { cur()?.let { if (it.filter != i) { it.filter = i; refresh() } } }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        sQ = spin("الجودة", "2K", "Full HD", "خفيف")
        sCap = spin("سقف الحجم", "بدون", "500KB", "1MB", "2MB")
        sL = spin("التخطيط", "صفحة لكل صورة", "وجه وظهر بطاقة (A4)", "4 صور في الصفحة")
        sS = spin("المقاس", "A4", "A3")
        cbN = CheckBox(this).apply { text = "ترقيم تلقائي"; isChecked = true }; root.addView(cbN)
        root.addView(btn("💾 حفظ PDF ومشاركة") { if (Store.pages.isEmpty()) toast("أضف صفحات أولاً") else save.launch("Scan_${System.currentTimeMillis() / 1000}.pdf") })
        setContentView(ScrollView(this).apply { addView(root) })
        handle(intent); refresh()
    }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); handle(i) }

    @Suppress("DEPRECATION")
    private fun handle(i: Intent) {
        val l = ArrayList<Uri>()
        when (i.action) {
            Intent.ACTION_SEND -> i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)?.let { l.add(it) }
            Intent.ACTION_SEND_MULTIPLE -> i.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)?.let { l.addAll(it) }
        }
        if (l.isNotEmpty()) addUris(l)
    }

    private fun addUris(l: List<Uri>) {
        Thread {
            for (u in l) try {
                val bm = ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, u)) { d, info, _ ->
                    d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    d.setTargetSampleSize(max(1, max(info.size.width, info.size.height) / 2600))
                }
                Store.pages.add(Page(bm))
            } catch (e: Exception) { }
            runOnUiThread { refresh() }
        }.start()
    }

    private fun cur() = Store.pages.getOrNull(Store.sel)

    private fun refresh() {
        strip.removeAllViews()
        Store.pages.forEachIndexed { i, p ->
            strip.addView(ImageView(this).apply {
                setImageBitmap(p.thumb()); setPadding(dp(3), dp(3), dp(3), dp(3))
                setBackgroundColor(if (i == Store.sel) Color.rgb(0, 200, 120) else Color.LTGRAY)
                setOnClickListener { Store.sel = i; sF.setSelection(p.filter); refresh() }
            }, LinearLayout.LayoutParams(dp(110), -1).apply { setMargins(dp(3), 0, dp(3), 0) })
        }
    }

    private fun openCam() {
        val c = ScanCam(this) { (camView?.parent as? android.view.ViewGroup)?.removeView(camView); camView = null; refresh() }
        camView = c; addContentView(c, android.view.ViewGroup.LayoutParams(-1, -1))
    }

    private fun export(uri: Uri) {
        val per = intArrayOf(1, 2, 4)[sL.selectedItemPosition]
        val side = intArrayOf(2048, 1920, 1280)[sQ.selectedItemPosition]
        val q = intArrayOf(85, 80, 65)[sQ.selectedItemPosition]
        val cap = longArrayOf(0, 500_000, 1_000_000, 2_000_000)[sCap.selectedItemPosition]
        val a3 = sS.selectedItemPosition == 1; val num = cbN.isChecked
        toast("جارٍ إنشاء الملف…")
        Thread {
            try {
                val bytes = Pdf.build(Store.pages.map { it.out() }, per, if (a3) 842 else 595, if (a3) 1191 else 842, side, q, cap, num)
                contentResolver.openOutputStream(uri)!!.use { it.write(bytes) }
                runOnUiThread {
                    toast("تم الحفظ (${bytes.size / 1024} KB)")
                    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "مشاركة"))
                }
            } catch (e: Exception) { runOnUiThread { toast("خطأ: ${e.message}") } }
        }.start()
    }
}
