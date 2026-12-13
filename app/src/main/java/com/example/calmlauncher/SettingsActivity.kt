package com.example.calmlauncher

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class SettingsActivity : Activity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var box: LinearLayout
    private lateinit var preview: TextView
    private lateinit var locText: TextView
    private lateinit var methodBtn: Button
    private lateinit var offsetLabel: TextView
    private lateinit var timesText: TextView
    private lateinit var latEdit: EditText
    private lateinit var lonEdit: EditText
    private val adjViews = arrayOfNulls<TextView>(6)

    private fun text(t: String, size: Float, color: Int = Color.WHITE) = TextView(this).apply {
        text = t; textSize = size; setTextColor(color)
        setPadding(0, dp(6), 0, dp(6))
    }

    private fun section(t: String) {
        box.addView(text(t, 19f).apply { setPadding(0, dp(28), 0, dp(6)); setTypeface(typeface, android.graphics.Typeface.BOLD) })
    }

    private fun toggle(label: String, key: String, def: Boolean) = Switch(this).apply {
        text = label; setTextColor(Color.WHITE); textSize = 15f
        setPadding(0, dp(8), 0, dp(8))
        isChecked = prefs.getBoolean(key, def)
        setOnCheckedChangeListener { _, v -> prefs.edit().putBoolean(key, v).apply(); refresh() }
    }

    private fun seek(max: Int, progress: Int, onChange: (Int) -> Unit) = SeekBar(this).apply {
        this.max = max; this.progress = progress
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) { onChange(p) }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs.get(this)
        box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(36), dp(24), dp(40))
        }

        box.addView(text("هادئ", 32f))
        preview = text("", 18f, Color.parseColor("#CCCCCC"))
        box.addView(preview)

        // ---- الشاشة الرئيسية
        section("الشاشة الرئيسية")
        box.addView(Button(this).apply {
            text = "اجعل هادئ الشاشة الرئيسية"
            setOnClickListener { startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) }
        })

        // ---- شاشة القفل
        section("شاشة القفل")
        box.addView(text("اضغط الزر، ثم في المعاينة اختر «شاشة القفل» ثم تعيين.", 14f, Color.parseColor("#999999")))
        box.addView(Button(this).apply {
            text = "تفعيل التاريخ والمواقيت على شاشة القفل"
            setOnClickListener {
                try {
                    startActivity(
                        Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).putExtra(
                            WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                            ComponentName(this@SettingsActivity, DateWallpaperService::class.java)
                        )
                    )
                } catch (e: Exception) {
                    startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))
                }
            }
        })
        box.addView(text("موضع النص على شاشة القفل", 15f))
        box.addView(seek(70, prefs.getInt(Prefs.KEY_DATE_Y, Prefs.DEFAULT_Y) - 10) {
            prefs.edit().putInt(Prefs.KEY_DATE_Y, it + 10).apply()
        })

        // ---- الموقع
        section("الموقع")
        locText = text("", 15f, Color.parseColor("#CCCCCC"))
        box.addView(locText)
        box.addView(Button(this).apply {
            text = "تحديد موقعي تلقائياً"
            setOnClickListener { autoLocate() }
        })
        box.addView(text("أو أدخل الإحداثيات يدوياً (خط العرض / خط الطول):", 13f, Color.parseColor("#999999")))
        val numType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
        latEdit = EditText(this).apply {
            hint = "خط العرض  مثال 30.5877"; inputType = numType
            setTextColor(Color.WHITE); setHintTextColor(Color.parseColor("#666666"))
        }
        lonEdit = EditText(this).apply {
            hint = "خط الطول  مثال 31.5020"; inputType = numType
            setTextColor(Color.WHITE); setHintTextColor(Color.parseColor("#666666"))
        }
        box.addView(latEdit); box.addView(lonEdit)
        box.addView(Button(this).apply {
            text = "حفظ الإحداثيات يدوياً"
            setOnClickListener {
                val la = latEdit.text.toString().toDoubleOrNull()
                val lo = lonEdit.text.toString().toDoubleOrNull()
                if (la == null || lo == null || la !in -90.0..90.0 || lo !in -180.0..180.0) {
                    Toast.makeText(this@SettingsActivity, "إحداثيات غير صحيحة", Toast.LENGTH_SHORT).show()
                } else {
                    LocationHelper.save(this@SettingsActivity, la, lo, false)
                    refresh()
                }
            }
        })

        // ---- طريقة الحساب
        section("طريقة حساب المواقيت")
        methodBtn = Button(this).apply {
            setOnClickListener {
                val names = Methods.all.map { it.nameAr }.toTypedArray()
                val cur = Methods.all.indexOfFirst { it.id == prefs.getString(Prefs.KEY_METHOD, "egypt") }
                AlertDialog.Builder(this@SettingsActivity)
                    .setTitle("اختر الطريقة")
                    .setSingleChoiceItems(names, cur.coerceAtLeast(0)) { d, which ->
                        prefs.edit().putString(Prefs.KEY_METHOD, Methods.all[which].id).apply()
                        d.dismiss(); refresh()
                    }.show()
            }
        }
        box.addView(methodBtn)
        box.addView(toggle("العصر بالمذهب الحنفي (ظل المثلين)", Prefs.KEY_HANAFI, false))
        box.addView(toggle("نظام 24 ساعة", Prefs.KEY_H24, false))
        box.addView(toggle("تغيير التاريخ الهجري عند المغرب", Prefs.KEY_HIJRI_MAGHRIB, false))
        box.addView(toggle("تحديث الموقع تلقائياً عند السفر", Prefs.KEY_LOC_AUTO, true))

        // ---- ضبط دقيق
        section("ضبط دقيق (بالدقائق)")
        box.addView(text("قارن بالتقويم الرسمي لمدينتك وعدّل كل صلاة عند الحاجة.", 13f, Color.parseColor("#999999")))
        Prayer.values().forEach { p ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            }
            row.addView(text(p.ar, 16f), LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(stepper("−") { adjust(p, -1) })
            val v = text("0", 16f).apply { gravity = Gravity.CENTER; minWidth = dp(56) }
            adjViews[p.ordinal] = v
            row.addView(v)
            row.addView(stepper("+") { adjust(p, +1) })
            box.addView(row)
        }

        // ---- مواقيت اليوم (للمراجعة)
        section("مواقيت اليوم")
        timesText = text("", 16f, Color.parseColor("#DDDDDD"))
        box.addView(timesText)

        // ---- تصحيح الهجري
        section("التاريخ الهجري")
        offsetLabel = text("", 15f)
        box.addView(offsetLabel)
        box.addView(seek(2, prefs.getInt(Prefs.KEY_HIJRI_OFFSET, 0) + 1) {
            prefs.edit().putInt(Prefs.KEY_HIJRI_OFFSET, it - 1).apply(); refresh()
        })
        box.addView(text("اضغط مطولاً على مساحة فارغة في الشاشة الرئيسية لفتح هذه الصفحة.", 13f, Color.parseColor("#777777")))

        setContentView(ScrollView(this).apply { setBackgroundColor(Color.BLACK); addView(box) })
        refresh()
    }

    private fun stepper(label: String, onClick: () -> Unit) = TextView(this).apply {
        text = label; textSize = 26f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
        setPadding(dp(18), dp(6), dp(18), dp(6))
        setBackgroundColor(Color.parseColor("#222222"))
        setOnClickListener { onClick() }
    }

    private fun adjust(p: Prayer, delta: Int) {
        val k = "adj_${p.ordinal}"
        prefs.edit().putInt(k, (prefs.getInt(k, 0) + delta).coerceIn(-30, 30)).apply()
        refresh()
    }

    // ---------------------------------------------------------------- Location

    private fun autoLocate() {
        if (!LocationHelper.hasPermission(this)) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION,
                Manifest.permission.ACCESS_FINE_LOCATION), 7)
            return
        }
        Toast.makeText(this, "جارٍ تحديد الموقع…", Toast.LENGTH_SHORT).show()
        LocationHelper.lastKnown(this)?.let { LocationHelper.save(this, it.latitude, it.longitude, true); refresh() }
        LocationHelper.requestFresh(this) {
            LocationHelper.save(this, it.latitude, it.longitude, true)
            refresh()
        }
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, perms, results)
        if (code == 7 && results.any { it == PackageManager.PERMISSION_GRANTED }) autoLocate()
        else if (code == 7) Toast.makeText(this, "يمكنك إدخال الإحداثيات يدوياً", Toast.LENGTH_LONG).show()
    }

    // ---------------------------------------------------------------- Refresh

    private fun refresh() {
        val cfg = PrayerEngine.config(this)
        val st = cfg?.let { PrayerEngine.state(System.currentTimeMillis(), it) }
        preview.text = DateUtil.hijri(PrayerEngine.hijriOffsetFor(this, st)) + "\n" + DateUtil.gregorian()

        locText.text = if (cfg == null) "الموقع: غير محدد"
        else String.format(java.util.Locale.US, "الموقع: %.4f ، %.4f", cfg.lat, cfg.lon)

        methodBtn.text = "الطريقة: " + Methods.byId(prefs.getString(Prefs.KEY_METHOD, "egypt")).nameAr

        Prayer.values().forEach { p ->
            val v = prefs.getInt("adj_${p.ordinal}", 0)
            adjViews[p.ordinal]?.text = if (v > 0) "+$v" else "$v"
        }

        timesText.text = if (cfg == null || st == null) "حدّد الموقع لعرض المواقيت"
        else Prayer.values().joinToString("\n") { p ->
            val t = st.todayTimes[p.ordinal]
            PrayerFmt.name(p, t, cfg) + "   " + PrayerFmt.time(t, cfg)
        }

        val off = prefs.getInt(Prefs.KEY_HIJRI_OFFSET, 0)
        val sign = when { off > 0 -> "+1 يوم"; off < 0 -> "-1 يوم"; else -> "بدون تعديل" }
        offsetLabel.text = "تصحيح التاريخ الهجري (رؤية الهلال): $sign"
    }
}
