package com.pro.docscanner
import android.graphics.*
import kotlin.math.*

object Scan {
    /** يحدد زوايا الورقة (TL,TR,BR,BL) بإحداثيات من 0 إلى 1، أو null */
    fun detect(g: IntArray, w: Int, h: Int): FloatArray? {
        val hist = IntArray(256); for (v in g) hist[v]++
        val tot = g.size; var sum = 0L; for (i in 0..255) sum += i.toLong() * hist[i]
        var sb = 0L; var wb = 0; var best = 0.0; var t = 128
        for (i in 0..255) {
            wb += hist[i]; if (wb == 0) continue
            val wf = tot - wb; if (wf == 0) break
            sb += i.toLong() * hist[i]
            val mb = sb.toDouble() / wb; val mf = (sum - sb).toDouble() / wf
            val v = wb.toDouble() * wf * (mb - mf) * (mb - mf)
            if (v > best) { best = v; t = i }
        }
        val px = FloatArray(8); val sc = doubleArrayOf(1e9, -1e9, -1e9, 1e9, 0.0, 0.0, 0.0, 0.0)
        var cnt = 0
        for (y in 2 until h - 2) for (x in 2 until w - 2) {
            var ok = true
            loop@ for (dy in -2..2) for (dx in -2..2) if (g[(y + dy) * w + x + dx] <= t) { ok = false; break@loop }
            if (!ok) continue
            cnt++
            val a = (x + y).toDouble(); val d = (x - y).toDouble()
            if (a < sc[0]) { sc[0] = a; px[0] = x - 2f; px[1] = y - 2f }
            if (d > sc[1]) { sc[1] = d; px[2] = x + 2f; px[3] = y - 2f }
            if (a > sc[2]) { sc[2] = a; px[4] = x + 2f; px[5] = y + 2f }
            if (d < sc[3]) { sc[3] = d; px[6] = x - 2f; px[7] = y + 2f }
        }
        if (cnt < w * h * 0.12) return null
        var area = 0f
        for (i in 0..3) { val j = (i + 1) % 4; area += px[2 * i] * px[2 * j + 1] - px[2 * j] * px[2 * i + 1] }
        area = abs(area) / 2
        if (area < w * h * 0.15f || area > w * h * 0.97f) return null
        return FloatArray(8) { (px[it] + 0.5f).coerceIn(0f, (if (it % 2 == 0) w else h).toFloat()) / (if (it % 2 == 0) w else h) }
    }

    fun detectBitmap(b: Bitmap): FloatArray? {
        val gw = 96; val gh = max(8, gw * b.height / b.width)
        val s = Bitmap.createScaledBitmap(b, gw, gh, true)
        val p = IntArray(gw * gh); s.getPixels(p, 0, gw, 0, 0, gw, gh)
        return detect(IntArray(p.size) { (Color.red(p[it]) * 3 + Color.green(p[it]) * 6 + Color.blue(p[it])) / 10 }, gw, gh)
    }

    fun autoCrop(b: Bitmap): Bitmap = detectBitmap(b)?.let { warp(b, it) } ?: b

    /** فرد الورقة المائلة (تصحيح المنظور) */
    fun warp(b: Bitmap, q: FloatArray): Bitmap {
        val p = FloatArray(8) { q[it] * (if (it % 2 == 0) b.width else b.height) }
        fun d(a: Int, c: Int) = hypot(p[2 * a] - p[2 * c], p[2 * a + 1] - p[2 * c + 1])
        var ow = max(d(0, 1), d(3, 2)); var oh = max(d(0, 3), d(1, 2))
        val k = min(1f, 2400f / max(ow, oh)); ow = max(50f, ow * k); oh = max(50f, oh * k)
        val m = Matrix(); m.setPolyToPoly(p, 0, floatArrayOf(0f, 0f, ow, 0f, ow, oh, 0f, oh), 0, 4)
        val o = Bitmap.createBitmap(ow.toInt(), oh.toInt(), Bitmap.Config.ARGB_8888)
        Canvas(o).drawBitmap(b, m, Paint(Paint.FILTER_BITMAP_FLAG)); return o
    }

    /** 0 أصلي | 1 ناصع البياض | 2 إزالة الظلال | 3 أبيض وأسود حاد | 4 وضوح المخططات */
    fun filter(src: Bitmap, mode: Int): Bitmap {
        if (mode == 0) return src
        val w = src.width; val h = src.height
        val p = IntArray(w * h); src.getPixels(p, 0, w, 0, 0, w, h)
        val bgBmp = Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(src, max(1, w / 24), max(1, h / 24), true), w, h, true)
        val q = IntArray(w * h); bgBmp.getPixels(q, 0, w, 0, 0, w, h)
        for (i in p.indices) {
            fun n(s: Int) = min(255, Color.valueOf(p[i]).let { c -> (if (s == 0) Color.red(p[i]) else if (s == 1) Color.green(p[i]) else Color.blue(p[i])) } * 245 /
                    ((if (s == 0) Color.red(q[i]) else if (s == 1) Color.green(q[i]) else Color.blue(q[i])) + 20))
            val r = n(0); val g = n(1); val b = n(2); val l = (r * 3 + g * 6 + b) / 10
            p[i] = when (mode) {
                1 -> Color.rgb(c8((r - 40) * 13 / 10), c8((g - 40) * 13 / 10), c8((b - 40) * 13 / 10))
                2 -> Color.rgb(r, g, b)
                3 -> if (l > 175) Color.WHITE else Color.BLACK
                else -> { val v = c8((l - 110) * 25 / 10); Color.rgb(v, v, v) }
            }
        }
        return Bitmap.createBitmap(p, w, h, Bitmap.Config.ARGB_8888)
    }
    private fun c8(v: Int) = v.coerceIn(0, 255)
}
