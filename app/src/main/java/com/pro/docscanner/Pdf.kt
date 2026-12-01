package com.pro.docscanner
import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import java.util.Locale
import kotlin.math.min

class Img(val jpeg: ByteArray, val w: Int, val h: Int)

object Pdf {
    fun jpeg(b: Bitmap, maxSide: Int, q: Int): Img {
        val k = min(1f, maxSide.toFloat() / maxOf(b.width, b.height))
        val s = if (k < 1f) Bitmap.createScaledBitmap(b, (b.width * k).toInt(), (b.height * k).toInt(), true) else b
        val o = ByteArrayOutputStream(); s.compress(Bitmap.CompressFormat.JPEG, q, o)
        return Img(o.toByteArray(), s.width, s.height)
    }

    /** يبني PDF؛ وإذا حددت سقفاً (cap) يخفض الجودة ثم الدقة تلقائياً حتى يدخل تحته */
    fun build(pages: List<Bitmap>, per: Int, pw: Int, ph: Int, side0: Int, q0: Int, cap: Long, num: Boolean): ByteArray {
        var side = side0; var q = q0
        while (true) {
            val imgs = pages.map { jpeg(it, side, q) }
            val est = imgs.sumOf { it.jpeg.size.toLong() } + 1500L * imgs.size
            if (cap <= 0 || est <= cap || (side <= 500 && q <= 25)) return write(imgs.chunked(per), per, pw, ph, num)
            if (q > 45) q -= 12 else side = (side * 0.8).toInt()
        }
    }

    private fun cell(k: Int, n: Int, pw: Int, ph: Int, im: Img): FloatArray {
        val cols = if (n == 4) 2 else 1; val rows = n / cols; val m = if (n == 1) 0f else 36f
        val cw = (pw - 2 * m) / cols; val chh = (ph - 2 * m) / rows
        val s = min(cw / im.w, chh / im.h); val w = im.w * s; val h = im.h * s
        return floatArrayOf(m + (k % cols) * cw + (cw - w) / 2, ph - m - (k / cols + 1) * chh + (chh - h) / 2, w, h)
    }

    private fun write(pages: List<List<Img>>, per: Int, pw: Int, ph: Int, num: Boolean): ByteArray {
        val bo = ByteArrayOutputStream(); val off = HashMap<Int, Int>(); var id = 3
        fun s(t: String) = bo.write(t.toByteArray(Charsets.ISO_8859_1))
        fun begin(n: Int) { off[n] = bo.size(); s("$n 0 obj\n") }
        s("%PDF-1.4\n")
        begin(1); s("<</Type/Catalog/Pages 2 0 R>>\nendobj\n")
        begin(3); s("<</Type/Font/Subtype/Type1/BaseFont/Helvetica>>\nendobj\n")
        val kids = StringBuilder()
        pages.forEachIndexed { pi, imgs ->
            val xo = StringBuilder(); val cs = StringBuilder()
            imgs.forEachIndexed { k, im ->
                val n = ++id; begin(n)
                s("<</Type/XObject/Subtype/Image/Width ${im.w}/Height ${im.h}/ColorSpace/DeviceRGB/BitsPerComponent 8/Filter/DCTDecode/Length ${im.jpeg.size}>>\nstream\n")
                bo.write(im.jpeg); s("\nendstream\nendobj\n")
                val r = cell(k, per, pw, ph, im)
                xo.append("/I$k $n 0 R "); cs.append("q ${r[2]} 0 0 ${r[3]} ${r[0]} ${r[1]} cm /I$k Do Q\n")
            }
            if (num) cs.append("BT /F1 9 Tf ${pw / 2 - 3} 18 Td (${pi + 1}) Tj ET\n")
            val c = ++id; begin(c); s("<</Length ${cs.length}>>\nstream\n$cs\nendstream\nendobj\n")
            val pg = ++id; begin(pg)
            s("<</Type/Page/Parent 2 0 R/MediaBox[0 0 $pw $ph]/Resources<</XObject<<$xo>>/Font<</F1 3 0 R>>>>/Contents $c 0 R>>\nendobj\n")
            kids.append("$pg 0 R ")
        }
        begin(2); s("<</Type/Pages/Kids[$kids]/Count ${pages.size}>>\nendobj\n")
        val xr = bo.size()
        s("xref\n0 ${id + 1}\n0000000000 65535 f \n")
        for (i in 1..id) s(String.format(Locale.US, "%010d 00000 n \n", off[i]!!))
        s("trailer\n<</Size ${id + 1}/Root 1 0 R>>\nstartxref\n$xr\n%%EOF")
        return bo.toByteArray()
    }
}
