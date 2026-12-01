package com.pro.docscanner
import android.content.Context
import android.graphics.*
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.camera.core.*
import androidx.camera.core.Camera
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.max

class ScanCam(val a: ComponentActivity, val onDone: () -> Unit) : FrameLayout(a) {
    private val pv = PreviewView(a)
    private var quad: FloatArray? = null
    private var prev: FloatArray? = null
    private var stable = 0; private var last = 0L; private var busy = false; private var multi = true
    private var cam: Camera? = null; private var ic: ImageCapture? = null
    private var provider: ProcessCameraProvider? = null
    private val ex = Executors.newSingleThreadExecutor()
    private val done = Button(a)

    private val ov = object : View(a) {
        val p = Paint().apply { color = Color.rgb(0, 230, 100); style = Paint.Style.STROKE; strokeWidth = 8f }
        val f = Paint().apply { color = Color.argb(50, 0, 230, 100) }
        override fun onDraw(c: Canvas) {
            val q = quad ?: return
            val ar = 0.75f; val wd = max(width.toFloat(), height * ar); val hd = wd / ar
            val x0 = (width - wd) / 2; val y0 = (height - hd) / 2
            val path = Path(); for (i in 0..3) { val x = x0 + q[2 * i] * wd; val y = y0 + q[2 * i + 1] * hd; if (i == 0) path.moveTo(x, y) else path.lineTo(x, y) }
            path.close(); c.drawPath(path, f); c.drawPath(path, p)
        }
    }

    init {
        setBackgroundColor(Color.BLACK)
        addView(pv, LayoutParams(-1, -1)); addView(ov, LayoutParams(-1, -1))
        val bar = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        val r1 = LinearLayout(a); val r2 = LinearLayout(a)
        fun b(t: String, f: () -> Unit, to: LinearLayout) = Button(a).apply { text = t; setOnClickListener { f() } }.also { to.addView(it) }
        b("1x", { cam?.cameraControl?.setZoomRatio(1f) }, r1); b("1.5x", { cam?.cameraControl?.setZoomRatio(1.5f) }, r1); b("2x", { cam?.cameraControl?.setZoomRatio(2f) }, r1)
        var torch = false
        b("🔦", { torch = !torch; cam?.cameraControl?.enableTorch(torch) }, r1)
        val mb = b("صفحات متعددة", {}, r1); mb.setOnClickListener { multi = !multi; mb.text = if (multi) "صفحات متعددة" else "صفحة واحدة" }
        b("📸 التقاط", { shoot() }, r2)
        done.setOnClickListener { stop(); onDone() }; r2.addView(done); upd()
        bar.addView(r1); bar.addView(r2)
        addView(bar, LayoutParams(-1, -2, Gravity.BOTTOM))
        start()
    }

    private fun upd() { done.text = "تم (${Store.pages.size})" }

    private fun start() {
        val f = ProcessCameraProvider.getInstance(a)
        f.addListener({
            val pr = f.get(); provider = pr
            val prev = Preview.Builder().build().also { it.setSurfaceProvider(pv.surfaceProvider) }
            ic = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).build()
            val ia = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
            ia.setAnalyzer(ex) { p -> try { analyze(p) } finally { p.close() } }
            pr.unbindAll()
            cam = pr.bindToLifecycle(a, CameraSelector.DEFAULT_BACK_CAMERA, prev, ic, ia)
        }, a.mainExecutor)
    }

    fun stop() { provider?.unbindAll() }

    private fun analyze(p: ImageProxy) {
        val y = p.planes[0]; val buf = y.buffer; val rs = y.rowStride; val W = p.width; val H = p.height
        val rot = p.imageInfo.rotationDegrees; val port = rot % 180 != 0
        val gw = if (port) 72 else 96; val gh = if (port) 96 else 72
        val dw = if (port) H else W; val dh = if (port) W else H
        val g = IntArray(gw * gh)
        for (oy in 0 until gh) for (ox in 0 until gw) {
            val u = ox * dw / gw; val v = oy * dh / gh
            val sx: Int; val sy: Int
            when (rot) { 90 -> { sx = v; sy = H - 1 - u }; 180 -> { sx = W - 1 - u; sy = H - 1 - v }; 270 -> { sx = W - 1 - v; sy = u }; else -> { sx = u; sy = v } }
            g[oy * gw + ox] = buf.get(sy * rs + sx).toInt() and 0xFF
        }
        val q = Scan.detect(g, gw, gh)
        val pq = prev
        stable = if (q != null && pq != null && (0..7).all { abs(q[it] - pq[it]) < 0.03f }) stable + 1 else 0
        prev = q
        post {
            quad = q; ov.invalidate()
            if (stable >= 10 && !busy && System.currentTimeMillis() - last > 2500) shoot()
        }
    }

    private fun shoot() {
        if (busy) return; busy = true; stable = 0
        ic?.takePicture(ex, object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(img: ImageProxy) {
                var bm = img.toBitmap(); val r = img.imageInfo.rotationDegrees; img.close()
                if (r != 0) bm = Bitmap.createBitmap(bm, 0, 0, bm.width, bm.height, Matrix().apply { postRotate(r.toFloat()) }, true)
                val k = 2600f / max(bm.width, bm.height)
                if (k < 1f) bm = Bitmap.createScaledBitmap(bm, (bm.width * k).toInt(), (bm.height * k).toInt(), true)
                val out = Scan.autoCrop(bm)
                post { Store.pages.add(Page(out)); upd(); busy = false; last = System.currentTimeMillis(); if (!multi) { stop(); onDone() } }
            }
            override fun onError(e: ImageCaptureException) { busy = false }
        })
    }
}
