package com.example.calmlauncher

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField
import java.util.Locale
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.tan

enum class Prayer(val ar: String) {
    FAJR("الفجر"), SUNRISE("الشروق"), DHUHR("الظهر"),
    ASR("العصر"), MAGHRIB("المغرب"), ISHA("العشاء")
}

class Method(
    val id: String, val nameAr: String,
    val fajrAngle: Double, val ishaAngle: Double,
    val ishaMinutes: Int = 0, val ishaRamadanMinutes: Int = 0
)

object Methods {
    val all = listOf(
        Method("egypt", "الهيئة المصرية العامة للمساحة", 19.5, 17.5),
        Method("makkah", "أم القرى (مكة المكرمة)", 18.5, 0.0, 90, 120),
        Method("mwl", "رابطة العالم الإسلامي", 18.0, 17.0),
        Method("karachi", "جامعة العلوم الإسلامية - كراتشي", 18.0, 18.0),
        Method("isna", "أمريكا الشمالية (ISNA)", 15.0, 15.0),
        Method("kuwait", "الكويت", 18.0, 17.5),
        Method("qatar", "قطر", 18.0, 0.0, 90, 90),
        Method("gulf", "الخليج / دبي", 18.2, 18.2),
        Method("turkey", "تركيا (ديانت)", 18.0, 17.0)
    )
    fun byId(id: String?): Method = all.firstOrNull { it.id == id } ?: all[0]
}

class PrayerConfig(
    val lat: Double, val lon: Double, val method: Method, val hanafi: Boolean,
    val adjust: IntArray, val zone: ZoneId, val h24: Boolean, val hijriAtMaghrib: Boolean
)

class PrayerEvent(val prayer: Prayer, val time: Long)

class PrayerState(
    val current: PrayerEvent, val next: PrayerEvent, val progress: Float,
    val todayTimes: LongArray, val afterMaghrib: Boolean, val cfg: PrayerConfig
)

private fun rad(d: Double) = Math.toRadians(d)
private fun deg(r: Double) = Math.toDegrees(r)

object PrayerCalculator {

    private class Sun(val declDeg: Double, val eqtMin: Double)

    /** معادلات NOAA الفلكية: ميل الشمس ومعادلة الزمن */
    private fun sun(jd: Double): Sun {
        val t = (jd - 2451545.0) / 36525.0
        val l0 = (280.46646 + t * (36000.76983 + t * 0.0003032)).mod(360.0)
        val m = 357.52911 + t * (35999.05029 - 0.0001537 * t)
        val e = 0.016708634 - t * (0.000042037 + 0.0000001267 * t)
        val mr = rad(m)
        val c = sin(mr) * (1.914602 - t * (0.004817 + 0.000014 * t)) +
                sin(2 * mr) * (0.019993 - 0.000101 * t) + sin(3 * mr) * 0.000289
        val trueLong = l0 + c
        val omega = 125.04 - 1934.136 * t
        val lambda = trueLong - 0.00569 - 0.00478 * sin(rad(omega))
        val eps0 = 23.0 + (26.0 + (21.448 - t * (46.815 + t * (0.00059 - t * 0.001813))) / 60.0) / 60.0
        val eps = eps0 + 0.00256 * cos(rad(omega))
        val decl = deg(asin(sin(rad(eps)) * sin(rad(lambda))))
        val y = tan(rad(eps) / 2).pow(2)
        val l0r = rad(l0)
        val eqt = 4.0 * deg(
            y * sin(2 * l0r) - 2 * e * sin(mr) + 4 * e * y * sin(mr) * cos(2 * l0r) -
                    0.5 * y * y * sin(4 * l0r) - 1.25 * e * e * sin(2 * mr)
        )
        return Sun(decl, eqt)
    }

    private fun hourAngle(altDeg: Double, lat: Double, decl: Double): Double {
        val v = (sin(rad(altDeg)) - sin(rad(lat)) * sin(rad(decl))) / (cos(rad(lat)) * cos(rad(decl)))
        return if (v < -1.0 || v > 1.0) Double.NaN else deg(acos(v))
    }

    /** أوقات يوم محلي كامل (بالمللي ثانية) مرتبة حسب Prayer.ordinal */
    fun timesFor(date: LocalDate, c: PrayerConfig): LongArray {
        var d = date
        repeat(3) {
            val t = compute(d, c)
            val local = Instant.ofEpochMilli(t[Prayer.DHUHR.ordinal]).atZone(c.zone).toLocalDate()
            if (local == date) return t
            d = if (local.isAfter(date)) d.minusDays(1) else d.plusDays(1)
        }
        return compute(d, c)
    }

    private fun compute(d: LocalDate, c: PrayerConfig): LongArray {
        val jd0 = d.toEpochDay() + 2440587.5
        val midnight = d.toEpochDay() * 86_400_000L
        val lat = c.lat
        val lon = c.lon
        val m = c.method

        var noon = 720.0 - 4.0 * lon
        repeat(3) { noon = 720.0 - 4.0 * lon - sun(jd0 + noon / 1440.0).eqtMin }

        // يحل الزمن (بالدقائق UTC) لارتفاع شمس معين مع إعادة حساب الميل عند الحدث نفسه
        fun solve(before: Boolean, alt: (Double) -> Double): Double {
            var t = noon
            repeat(4) {
                val s = sun(jd0 + t / 1440.0)
                val h = hourAngle(alt(s.declDeg), lat, s.declDeg)
                if (h.isNaN()) return Double.NaN
                val n = 720.0 - 4.0 * lon - s.eqtMin
                t = if (before) n - 4.0 * h else n + 4.0 * h
            }
            return t
        }

        val factor = if (c.hanafi) 2.0 else 1.0
        var sunrise = solve(true) { -0.833 }
        var sunset = solve(false) { -0.833 }
        var fajr = solve(true) { -m.fajrAngle }
        var isha = if (m.ishaAngle > 0) solve(false) { -m.ishaAngle } else Double.NaN
        var asr = solve(false) { decl -> deg(atan(1.0 / (factor + tan(rad(abs(lat - decl)))))) }

        if (sunrise.isNaN()) sunrise = noon - 360.0
        if (sunset.isNaN()) sunset = noon + 360.0
        if (asr.isNaN()) asr = noon + (sunset - noon) * 0.6
        val night = 1440.0 - (sunset - sunrise)

        // خطوط العرض العالية: سُبع الليل عند غياب/شذوذ الزوايا
        if (fajr.isNaN() || sunrise - fajr > night * 0.5) fajr = sunrise - night / 7.0
        if (m.ishaAngle > 0) {
            if (isha.isNaN() || isha - sunset > night * 0.5) isha = sunset + night / 7.0
        } else {
            val ramadan = HijrahDate.from(d).get(ChronoField.MONTH_OF_YEAR) == 9
            isha = sunset + (if (ramadan) m.ishaRamadanMinutes else m.ishaMinutes)
        }

        val raw = doubleArrayOf(fajr, sunrise, noon, asr, sunset, isha)
        return LongArray(6) { i ->
            midnight + raw[i].roundToLong() * 60_000L + c.adjust[i] * 60_000L
        }
    }
}

object PrayerEngine {
    private var cacheKey = ""
    private var cacheEvents: List<PrayerEvent> = emptyList()
    private var cacheToday = LongArray(6)

    fun config(ctx: Context): PrayerConfig? {
        val p = Prefs.get(ctx)
        if (!p.getBoolean(Prefs.KEY_LOC_SET, false)) return null
        val lat = p.getString(Prefs.KEY_LAT, null)?.toDoubleOrNull() ?: return null
        val lon = p.getString(Prefs.KEY_LON, null)?.toDoubleOrNull() ?: return null
        return PrayerConfig(
            lat, lon,
            Methods.byId(p.getString(Prefs.KEY_METHOD, "egypt")),
            p.getBoolean(Prefs.KEY_HANAFI, false),
            IntArray(6) { p.getInt("adj_$it", 0) },
            ZoneId.systemDefault(),
            p.getBoolean(Prefs.KEY_H24, false),
            p.getBoolean(Prefs.KEY_HIJRI_MAGHRIB, false)
        )
    }

    @Synchronized
    fun state(now: Long, c: PrayerConfig): PrayerState {
        val today = Instant.ofEpochMilli(now).atZone(c.zone).toLocalDate()
        val key = "$today|${c.lat}|${c.lon}|${c.method.id}|${c.hanafi}|${c.adjust.joinToString(",")}|${c.zone}"
        if (key != cacheKey) {
            val ev = ArrayList<PrayerEvent>()
            for (off in -1..1) {
                val t = PrayerCalculator.timesFor(today.plusDays(off.toLong()), c)
                if (off == 0) cacheToday = t
                Prayer.values().forEach { ev.add(PrayerEvent(it, t[it.ordinal])) }
            }
            ev.sortBy { it.time }
            cacheEvents = ev
            cacheKey = key
        }
        val ev = cacheEvents
        var idx = ev.indexOfLast { it.time <= now }
        if (idx < 0) idx = 0
        val cur = ev[idx]
        val next = ev[min(idx + 1, ev.size - 1)]
        val span = (next.time - cur.time).toFloat()
        val progress = if (span > 0) ((now - cur.time) / span).coerceIn(0f, 1f) else 0f
        return PrayerState(
            cur, next, progress, cacheToday,
            now >= cacheToday[Prayer.MAGHRIB.ordinal], c
        )
    }

    fun hijriOffsetFor(ctx: Context, st: PrayerState?): Int {
        var o = Prefs.get(ctx).getInt(Prefs.KEY_HIJRI_OFFSET, 0)
        if (st != null && st.cfg.hijriAtMaghrib && st.afterMaghrib) o += 1
        return o
    }
}

object PrayerFmt {
    fun time(ms: Long, c: PrayerConfig): String {
        val t = Instant.ofEpochMilli(ms).atZone(c.zone).toLocalTime()
        val mm = String.format(Locale.US, "%02d", t.minute)
        if (c.h24) return String.format(Locale.US, "%02d:%s", t.hour, mm)
        val h = if (t.hour % 12 == 0) 12 else t.hour % 12
        return "$h:$mm ${if (t.hour < 12) "ص" else "م"}"
    }

    fun countdown(ms: Long): String {
        val s = max(0L, (ms + 999) / 1000)
        return String.format(Locale.US, "%02d:%02d:%02d", s / 3600, s % 3600 / 60, s % 60)
    }

    fun name(p: Prayer, ms: Long, c: PrayerConfig): String =
        if (p == Prayer.DHUHR &&
            Instant.ofEpochMilli(ms).atZone(c.zone).dayOfWeek == DayOfWeek.FRIDAY) "الجمعة" else p.ar
}

object LocationHelper {
    fun hasPermission(ctx: Context): Boolean =
        ctx.checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ctx.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun lastKnown(ctx: Context): Location? {
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        return try {
            lm.getProviders(true).mapNotNull {
                try { lm.getLastKnownLocation(it) } catch (e: Exception) { null }
            }.maxByOrNull { it.time }
        } catch (e: Exception) { null }
    }

    @SuppressLint("MissingPermission")
    fun requestFresh(ctx: Context, cb: (Location) -> Unit) {
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val listeners = ArrayList<LocationListener>()
        var done = false
        listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER).forEach { prov ->
            try {
                if (!lm.isProviderEnabled(prov)) return@forEach
                val l = object : LocationListener {
                    override fun onLocationChanged(loc: Location) {
                        if (!done) { done = true; cb(loc) }
                        listeners.forEach { try { lm.removeUpdates(it) } catch (e: Exception) {} }
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                    override fun onProviderEnabled(provider: String) {}
                    override fun onProviderDisabled(provider: String) {}
                }
                listeners.add(l)
                lm.requestLocationUpdates(prov, 0L, 0f, l, Looper.getMainLooper())
            } catch (e: Exception) { /* مزود غير متاح أو صلاحية ناقصة */ }
        }
    }

    fun save(ctx: Context, lat: Double, lon: Double, auto: Boolean) {
        Prefs.get(ctx).edit()
            .putString(Prefs.KEY_LAT, lat.toString())
            .putString(Prefs.KEY_LON, lon.toString())
            .putBoolean(Prefs.KEY_LOC_SET, true)
            .putBoolean(Prefs.KEY_LOC_AUTO, auto)
            .apply()
    }

    /** تحديث تلقائي هادئ: يحفظ الموقع إذا لم يكن محدداً أو تحرك المستخدم أكثر من 3 كم */
    fun autoRefresh(ctx: Context) {
        val p = Prefs.get(ctx)
        if (!p.getBoolean(Prefs.KEY_LOC_AUTO, true) || !hasPermission(ctx)) return
        val isSet = p.getBoolean(Prefs.KEY_LOC_SET, false)
        val loc = lastKnown(ctx)
        if (loc != null) {
            if (!isSet) { save(ctx, loc.latitude, loc.longitude, true); return }
            val oldLat = p.getString(Prefs.KEY_LAT, null)?.toDoubleOrNull() ?: 0.0
            val oldLon = p.getString(Prefs.KEY_LON, null)?.toDoubleOrNull() ?: 0.0
            val res = FloatArray(1)
            Location.distanceBetween(oldLat, oldLon, loc.latitude, loc.longitude, res)
            if (res[0] > 3000f) save(ctx, loc.latitude, loc.longitude, true)
        } else if (!isSet) {
            requestFresh(ctx) { save(ctx, it.latitude, it.longitude, true) }
        }
    }
}
