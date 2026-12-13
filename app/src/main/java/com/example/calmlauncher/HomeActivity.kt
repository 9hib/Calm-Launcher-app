package com.example.calmlauncher

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextClock
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs

data class AppEntry(val label: String, val pkg: String)

class HomeActivity : Activity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var hijriView: TextView
    private lateinit var gregView: TextView
    private lateinit var prayerNow: TextView
    private lateinit var prayerNext: TextView
    private lateinit var bar: ThinBar
    private lateinit var favBox: LinearLayout
    private lateinit var hint: TextView
    private lateinit var panel: LinearLayout
    private lateinit var search: EditText
    private lateinit var listView: ListView

    private val shownPrayers = listOf(Prayer.FAJR, Prayer.DHUHR, Prayer.ASR, Prayer.MAGHRIB, Prayer.ISHA)
    private val colName = HashMap<Prayer, TextView>()
    private val colTime = HashMap<Prayer, TextView>()

    private var allApps: List<AppEntry> = emptyList()
    private var filtered: List<AppEntry> = emptyList()
    private val handler = Handler(Looper.getMainLooper())

    // نبض كل ثانية متزامن مع حدود الثانية الحقيقية ليكون العدّاد دقيقاً
    private val ticker = object : Runnable {
        override fun run() {
            tick()
            handler.postDelayed(this, 1005 - System.currentTimeMillis() % 1000)
        }
    }

    private val detector by lazy {
        GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                if (panel.visibility != View.VISIBLE && vy < -900 && abs(vy) > abs(vx)) {
                    openPanel()
                    return true
                }
                return false
            }
        })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs.get(this)
        buildUi()
    }

    override fun onResume() {
        super.onResume()
        LocationHelper.autoRefresh(this)
        loadApps()
        renderFavs()
        handler.removeCallbacks(ticker)
        handler.post(ticker)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (panel.visibility == View.VISIBLE) closePanel()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (panel.visibility == View.VISIBLE) closePanel()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        detector.onTouchEvent(ev)
        return super.dispatchTouchEvent(ev)
    }

    // ---------------------------------------------------------------- UI

    private fun buildUi() {
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }

        val home = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(28), dp(36), dp(28), dp(32))
            setOnLongClickListener {
                startActivity(Intent(this@HomeActivity, SettingsActivity::class.java))
                true
            }
        }

        val clock = TextClock(this).apply {
            format12Hour = "h:mm"
            format24Hour = "HH:mm"
            textSize = 68f
            setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif-thin", Typeface.NORMAL)
        }
        hijriView = TextView(this).apply {
            textSize = 20f
            setTextColor(Color.parseColor("#EEEEEE"))
        }
        gregView = TextView(this).apply {
            textSize = 16f
            setTextColor(Color.parseColor("#9E9E9E"))
            setPadding(0, dp(4), 0, 0)
        }

        // بطاقة الصلاة
        prayerNow = TextView(this).apply {
            textSize = 14f
            setTextColor(Color.parseColor("#9E9E9E"))
            setPadding(0, dp(22), 0, 0)
        }
        prayerNext = TextView(this).apply {
            textSize = 24f
            setTextColor(Color.WHITE)
            fontFeatureSettings = "tnum"
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setPadding(0, dp(2), 0, dp(10))
        }
        bar = ThinBar(this)
        val times = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(14), 0, 0)
        }
        shownPrayers.forEach { p ->
            val n = TextView(this).apply {
                text = p.ar; textSize = 12f; gravity = Gravity.CENTER
                setTextColor(Color.parseColor("#777777"))
            }
            val t = TextView(this).apply {
                text = "--:--"; textSize = 13f; gravity = Gravity.CENTER
                setTextColor(Color.parseColor("#777777"))
                fontFeatureSettings = "tnum"
            }
            colName[p] = n; colTime[p] = t
            times.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                addView(n); addView(t)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(prayerNow)
            addView(prayerNext)
            addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3)))
            addView(times)
            setOnClickListener {
                if (PrayerEngine.config(this@HomeActivity) == null)
                    startActivity(Intent(this@HomeActivity, SettingsActivity::class.java))
            }
            setOnLongClickListener {
                startActivity(Intent(this@HomeActivity, SettingsActivity::class.java)); true
            }
        }

        val spacer = View(this)
        favBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        hint = TextView(this).apply {
            text = "اسحب لأعلى لعرض كل التطبيقات\nواضغط مطولاً على أي تطبيق لإضافته هنا"
            textSize = 14f
            setTextColor(Color.parseColor("#777777"))
        }

        home.addView(clock)
        home.addView(hijriView)
        home.addView(gregView)
        home.addView(card)
        home.addView(spacer, LinearLayout.LayoutParams(1, 0, 1f))
        home.addView(favBox)
        home.addView(hint)

        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(dp(24), dp(40), dp(24), dp(16))
            visibility = View.GONE
        }
        search = EditText(this).apply {
            hint = "ابحث عن تطبيق"
            setHintTextColor(Color.parseColor("#777777"))
            setTextColor(Color.WHITE)
            textSize = 18f
            isSingleLine = true
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
                override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) = refreshList()
            })
        }
        listView = ListView(this).apply {
            divider = null
            setOnItemClickListener { _, _, pos, _ -> filtered.getOrNull(pos)?.let { launch(it.pkg) } }
            setOnItemLongClickListener { _, _, pos, _ ->
                filtered.getOrNull(pos)?.let { appOptions(it) }
                true
            }
        }
        panel.addView(search)
        panel.addView(listView, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        root.addView(home, FrameLayout.LayoutParams(-1, -1))
        root.addView(panel, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
    }

    // ---------------------------------------------------------------- Tick

    private fun tick() {
        val now = System.currentTimeMillis()
        val cfg = PrayerEngine.config(this)
        val st = cfg?.let { PrayerEngine.state(now, it) }

        hijriView.text = DateUtil.hijri(PrayerEngine.hijriOffsetFor(this, st))
        gregView.text = DateUtil.gregorian()

        if (st == null || cfg == null) {
            prayerNow.text = "مواقيت الصلاة"
            prayerNext.text = "اضغط هنا لتحديد موقعك"
            prayerNext.textSize = 18f
            bar.progress = 0f
            return
        }
        prayerNext.textSize = 24f
        prayerNow.text = if (st.current.prayer == Prayer.SUNRISE) "بعد الشروق"
        else "${PrayerFmt.name(st.current.prayer, st.current.time, cfg)} الآن"
        val nextName = PrayerFmt.name(st.next.prayer, st.next.time, cfg)
        prayerNext.text = "$nextName بعد ${PrayerFmt.countdown(st.next.time - now)}"
        bar.progress = st.progress

        val highlight = if (st.next.prayer == Prayer.SUNRISE) Prayer.DHUHR else st.next.prayer
        shownPrayers.forEach { p ->
            val t = st.todayTimes[p.ordinal]
            colName[p]?.text = PrayerFmt.name(p, t, cfg)
            colTime[p]?.text = PrayerFmt.time(t, cfg)
            val color = if (p == highlight) Color.WHITE else Color.parseColor("#777777")
            colName[p]?.setTextColor(color)
            colTime[p]?.setTextColor(color)
        }
    }

    // ---------------------------------------------------------------- Apps

    private fun loadApps() {
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        allApps = packageManager.queryIntentActivities(i, 0)
            .map { AppEntry(it.loadLabel(packageManager).toString(), it.activityInfo.packageName) }
            .distinctBy { it.pkg }
            .sortedBy { it.label.lowercase() }
        refreshList()
    }

    private fun refreshList() {
        val q = if (::search.isInitialized) search.text.toString().trim().lowercase() else ""
        filtered = if (q.isEmpty()) allApps else allApps.filter { it.label.lowercase().contains(q) }
        listView.adapter = object : ArrayAdapter<String>(
            this, android.R.layout.simple_list_item_1, filtered.map { it.label }
        ) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                return (super.getView(position, convertView, parent) as TextView).apply {
                    setTextColor(Color.WHITE)
                    textSize = 20f
                    setPadding(dp(4), dp(14), dp(4), dp(14))
                }
            }
        }
    }

    private fun launch(pkg: String) {
        val intent = packageManager.getLaunchIntentForPackage(pkg)
        if (intent != null) {
            closePanel()
            startActivity(intent)
        } else {
            Toast.makeText(this, "تعذر فتح التطبيق", Toast.LENGTH_SHORT).show()
        }
    }

    private fun appOptions(app: AppEntry) {
        AlertDialog.Builder(this)
            .setTitle(app.label)
            .setItems(arrayOf("إضافة إلى المفضلة", "معلومات التطبيق")) { _, which ->
                if (which == 0) addFav(app.pkg) else {
                    startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:${app.pkg}"))
                    )
                }
            }
            .show()
    }

    // ---------------------------------------------------------------- Favorites

    private fun getFavs(): MutableList<String> =
        (prefs.getString(Prefs.KEY_FAVS, "") ?: "").split("\n").filter { it.isNotBlank() }.toMutableList()

    private fun saveFavs(list: List<String>) =
        prefs.edit().putString(Prefs.KEY_FAVS, list.joinToString("\n")).apply()

    private fun addFav(pkg: String) {
        val favs = getFavs()
        when {
            favs.contains(pkg) -> Toast.makeText(this, "موجود بالفعل", Toast.LENGTH_SHORT).show()
            favs.size >= 6 -> Toast.makeText(this, "الحد الأقصى 6 تطبيقات", Toast.LENGTH_SHORT).show()
            else -> {
                favs.add(pkg)
                saveFavs(favs)
                renderFavs()
                closePanel()
            }
        }
    }

    private fun renderFavs() {
        favBox.removeAllViews()
        var shown = 0
        getFavs().forEach { pkg ->
            val app = allApps.find { it.pkg == pkg } ?: return@forEach
            shown++
            favBox.addView(TextView(this).apply {
                text = app.label
                textSize = 26f
                setTextColor(Color.WHITE)
                gravity = Gravity.START
                setPadding(0, dp(8), 0, dp(8))
                setOnClickListener { launch(pkg) }
                setOnLongClickListener {
                    AlertDialog.Builder(this@HomeActivity)
                        .setTitle(app.label)
                        .setItems(arrayOf("إزالة من المفضلة")) { _, _ ->
                            val l = getFavs(); l.remove(pkg); saveFavs(l); renderFavs()
                        }.show()
                    true
                }
            })
        }
        hint.visibility = if (shown == 0) View.VISIBLE else View.GONE
    }

    // ---------------------------------------------------------------- Panel

    private fun openPanel() {
        search.setText("")
        panel.alpha = 0f
        panel.visibility = View.VISIBLE
        panel.animate().alpha(1f).setDuration(150).start()
    }

    private fun closePanel() {
        if (panel.visibility != View.VISIBLE) return
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(search.windowToken, 0)
        search.clearFocus()
        panel.visibility = View.GONE
    }
}
