package com.example.calmlauncher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

object Prefs {
    const val NAME = "calm_prefs"
    const val KEY_FAVS = "favs"
    const val KEY_DATE_Y = "date_y"
    const val KEY_HIJRI_OFFSET = "hijri_offset"
    const val KEY_HIJRI_MAGHRIB = "hijri_maghrib"
    const val KEY_LAT = "lat"
    const val KEY_LON = "lon"
    const val KEY_LOC_SET = "loc_set"
    const val KEY_LOC_AUTO = "loc_auto"
    const val KEY_METHOD = "method"
    const val KEY_HANAFI = "hanafi"
    const val KEY_H24 = "h24"
    const val DEFAULT_Y = 60

    fun get(c: Context) = c.getSharedPreferences(NAME, Context.MODE_PRIVATE)
}

object DateUtil {
    private val hijriMonths = arrayOf(
        "محرم", "صفر", "ربيع الأول", "ربيع الآخر", "جمادى الأولى", "جمادى الآخرة",
        "رجب", "شعبان", "رمضان", "شوال", "ذو القعدة", "ذو الحجة"
    )
    private val gregMonths = arrayOf(
        "يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
        "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"
    )
    private val days = arrayOf("الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت", "الأحد")

    fun hijri(offsetDays: Int = 0): String {
        val h = HijrahDate.from(LocalDate.now().plusDays(offsetDays.toLong()))
        val d = h.get(ChronoField.DAY_OF_MONTH)
        val m = h.get(ChronoField.MONTH_OF_YEAR)
        val y = h.get(ChronoField.YEAR)
        return "$d ${hijriMonths[m - 1]} $y هـ"
    }

    fun gregorian(): String {
        val t = LocalDate.now()
        val dow: DayOfWeek = t.dayOfWeek
        return "${days[dow.value - 1]}، ${t.dayOfMonth} ${gregMonths[t.monthValue - 1]} ${t.year} م"
    }
}

/** شريط رفيع يوضح نسبة ما مضى من وقت الصلاة الحالية */
class ThinBar(ctx: Context) : View(ctx) {
    var progress: Float = 0f
        set(v) { field = v.coerceIn(0f, 1f); invalidate() }
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#2A2A2A") }
    private val fg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val r = h / 2f
        c.drawRoundRect(RectF(0f, 0f, w, h), r, r, bg)
        val fw = w * progress
        if (fw > 0f) {
            val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
            val rect = if (rtl) RectF(w - fw, 0f, w, h) else RectF(0f, 0f, fw, h)
            c.drawRoundRect(rect, r, r, fg)
        }
    }
}
