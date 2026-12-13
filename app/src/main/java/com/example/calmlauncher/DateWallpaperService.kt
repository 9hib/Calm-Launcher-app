package com.example.calmlauncher

import android.graphics.Color
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder

class DateWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = DateEngine()

    inner class DateEngine : Engine() {
        private val handler = Handler(Looper.getMainLooper())
        private fun paint(c: Int, bold: Boolean = false) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = c
            textAlign = Paint.Align.CENTER
            fontFeatureSettings = "tnum"
            isFakeBoldText = bold
        }
        private val hijriPaint = paint(Color.WHITE)
        private val gregPaint = paint(Color.parseColor("#B0B0B0"))
        private val smallPaint = paint(Color.parseColor("#9E9E9E"))
        private val countPaint = paint(Color.WHITE, true)

        private val tick = object : Runnable {
            override fun run() {
                draw()
                handler.postDelayed(this, 1005 - System.currentTimeMillis() % 1000)
            }
        }

        override fun onVisibilityChanged(visible: Boolean) {
            handler.removeCallbacks(tick)
            if (visible) { LocationHelper.autoRefresh(this@DateWallpaperService); handler.post(tick) }
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            draw()
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            handler.removeCallbacks(tick)
            super.onSurfaceDestroyed(holder)
        }

        private fun draw() {
            val holder = surfaceHolder ?: return
            val canvas = holder.lockCanvas() ?: return
            try {
                val ctx = this@DateWallpaperService
                val prefs = Prefs.get(ctx)
                val yPct = prefs.getInt(Prefs.KEY_DATE_Y, Prefs.DEFAULT_Y)
                val w = canvas.width.toFloat()
                val h = canvas.height.toFloat()
                val now = System.currentTimeMillis()
                val cfg = PrayerEngine.config(ctx)
                val st = cfg?.let { PrayerEngine.state(now, it) }

                canvas.drawColor(Color.BLACK)
                hijriPaint.textSize = w * 0.062f
                gregPaint.textSize = w * 0.046f
                smallPaint.textSize = w * 0.04f
                countPaint.textSize = w * 0.085f

                var y = h * yPct / 100f
                canvas.drawText(DateUtil.hijri(PrayerEngine.hijriOffsetFor(ctx, st)), w / 2f, y, hijriPaint)
                y += hijriPaint.textSize * 1.5f
                canvas.drawText(DateUtil.gregorian(), w / 2f, y, gregPaint)

                if (st != null && cfg != null) {
                    y += gregPaint.textSize * 2.4f
                    val curTxt = if (st.current.prayer == Prayer.SUNRISE) "بعد الشروق"
                    else "${PrayerFmt.name(st.current.prayer, st.current.time, cfg)} الآن"
                    canvas.drawText(curTxt, w / 2f, y, smallPaint)
                    y += countPaint.textSize * 1.15f
                    canvas.drawText(PrayerFmt.countdown(st.next.time - now), w / 2f, y, countPaint)
                    y += smallPaint.textSize * 1.6f
                    val nextName = PrayerFmt.name(st.next.prayer, st.next.time, cfg)
                    canvas.drawText("حتى $nextName ‏${PrayerFmt.time(st.next.time, cfg)}", w / 2f, y, smallPaint)
                }
            } finally {
                holder.unlockCanvasAndPost(canvas)
            }
        }
    }
}
