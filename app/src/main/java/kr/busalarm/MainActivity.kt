package kr.busalarm

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors

class MainActivity : Activity() {

    private lateinit var store: Store
    private val io = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())

    private val GREEN = Color.parseColor("#1F6F5C")
    private val MUTED = Color.parseColor("#66726D")
    private val RED = Color.parseColor("#B3261E")

    // 설정
    private lateinit var settingsHeader: TextView
    private lateinit var settingsBody: LinearLayout
    private lateinit var keyEdit: EditText
    private lateinit var citySpinner: Spinner
    private var cityList: List<Tago.City> = emptyList()

    // 상태
    private lateinit var statusBig: TextView
    private lateinit var statusText: TextView
    private lateinit var boardedBtn: Button
    private lateinit var stopBtn: Button

    // 즐겨찾기
    private lateinit var favBox: LinearLayout

    // 새 알림
    private lateinit var routeEdit: EditText
    private lateinit var routeBox: LinearLayout
    private lateinit var stopArea: LinearLayout
    private lateinit var routeLabel: TextView
    private lateinit var boardFilter: EditText
    private lateinit var boardSpinner: Spinner
    private lateinit var alightFilter: EditText
    private lateinit var alightSpinner: Spinner
    private lateinit var nBoardEdit: EditText
    private lateinit var nAlightEdit: EditText
    private lateinit var formMsg: TextView

    private var route: Tago.Route? = null
    private var routeCity: String = ""
    private var stops: List<Tago.Stop> = emptyList()
    private var boardItems: List<Tago.Stop> = emptyList()
    private var alightItems: List<Tago.Stop> = emptyList()

    private val refresher = object : Runnable {
        override fun run() { renderStatus(); ui.postDelayed(this, 2_000) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        title = "버스 알림"
        setContentView(buildUi())
        loadCityListFromStore()
        renderFavs()
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    override fun onResume() { super.onResume(); ui.post(refresher) }
    override fun onPause() { super.onPause(); ui.removeCallbacks(refresher) }
    override fun onDestroy() { io.shutdownNow(); super.onDestroy() }

    // ───────── 화면 구성 ─────────
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun text(s: String = "", sp: Float = 16f, color: Int = Color.BLACK, bold: Boolean = false) =
        TextView(this).apply {
            text = s; setTextSize(TypedValue.COMPLEX_UNIT_SP, sp); setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(4), 0, dp(4))
        }

    private fun button(s: String, primary: Boolean = false, onClick: () -> Unit) = Button(this).apply {
        text = s; isAllCaps = false; setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        background = GradientDrawable().apply {
            cornerRadius = dp(10).toFloat()
            if (primary) setColor(GREEN) else { setColor(Color.WHITE); setStroke(dp(1), GREEN) }
        }
        setTextColor(if (primary) Color.WHITE else GREEN)
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) }
    }

    private fun edit(hint: String, type: Int = InputType.TYPE_CLASS_TEXT) = EditText(this).apply {
        this.hint = hint; inputType = type; setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f); isSingleLine = true
    }

    private fun card(title: String, parent: LinearLayout): LinearLayout {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(14))
            background = GradientDrawable().apply {
                setColor(Color.WHITE); cornerRadius = dp(14).toFloat(); setStroke(dp(1), Color.parseColor("#D9DFDC"))
            }
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(12) }
        }
        if (title.isNotEmpty()) c.addView(text(title, 14f, MUTED, true))
        parent.addView(c)
        return c
    }

    private fun row(vararg views: View) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        views.forEach { addView(it, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = dp(6) }) }
    }

    private fun buildUi(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(24))
            setBackgroundColor(Color.parseColor("#F4F6F5"))
        }

        // 설정
        val sc = card("", root)
        settingsHeader = text("", 15f, GREEN, true).apply {
            setOnClickListener { settingsBody.visibility = if (settingsBody.visibility == View.VISIBLE) View.GONE else View.VISIBLE }
        }
        sc.addView(settingsHeader)
        settingsBody = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        keyEdit = edit("공공데이터포털 일반 인증키(Decoding)").apply { setText(store.key) }
        citySpinner = Spinner(this)
        settingsBody.addView(text("인증키", 13f, MUTED))
        settingsBody.addView(keyEdit)
        settingsBody.addView(button("인증키 저장 · 도시 목록 불러오기", true) { saveKeyAndLoadCities() })
        settingsBody.addView(text("도시", 13f, MUTED))
        settingsBody.addView(citySpinner)
        settingsBody.addView(button("앱 설정 열기 (알림·배터리)") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        })
        sc.addView(settingsBody)
        settingsBody.visibility = if (store.key.isBlank()) View.VISIBLE else View.GONE
        updateSettingsHeader()

        // 상태
        val st = card("현재 상태", root)
        statusBig = text("", 40f, GREEN, true)
        statusText = text("", 15f)
        boardedBtn = button("탔어요 (하차 알림 시작)", true) { onBoardedClicked() }
        stopBtn = button("알림 중지") { WatchService.stop(this); renderStatus() }.apply { setTextColor(RED) }
        st.addView(statusBig); st.addView(statusText); st.addView(boardedBtn); st.addView(stopBtn)

        // 즐겨찾기
        val fc = card("즐겨찾기", root)
        favBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fc.addView(favBox)

        // 새 알림
        val nc = card("새 알림", root)
        routeEdit = edit("버스 번호 (예: 503, 급행1)")
        nc.addView(row(routeEdit, button("검색") { searchRoute() }.apply { (layoutParams as? LinearLayout.LayoutParams)?.topMargin = 0 }))
        routeBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        nc.addView(routeBox)

        stopArea = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        routeLabel = text("", 15f, GREEN, true)
        boardFilter = edit("타는 정류장 이름으로 걸러내기")
        boardSpinner = Spinner(this)
        alightFilter = edit("내리는 정류장 이름으로 걸러내기")
        alightSpinner = Spinner(this)
        nBoardEdit = edit("3", InputType.TYPE_CLASS_NUMBER).apply { setText("3") }
        nAlightEdit = edit("2", InputType.TYPE_CLASS_NUMBER).apply { setText("2") }
        stopArea.addView(routeLabel)
        stopArea.addView(text("타는 정류장", 13f, MUTED)); stopArea.addView(boardFilter); stopArea.addView(boardSpinner)
        stopArea.addView(text("내리는 정류장", 13f, MUTED)); stopArea.addView(alightFilter); stopArea.addView(alightSpinner)
        stopArea.addView(row(text("승차 알림: 몇 정거장 전", 13f, MUTED), text("하차 알림: 몇 정거장 전", 13f, MUTED)))
        stopArea.addView(row(nBoardEdit, nAlightEdit))
        stopArea.addView(button("승차 알림 시작", true) { formWatch()?.let { startWatch(it) } })
        stopArea.addView(button("이미 탔어요 (하차 알림만)") { formWatch()?.let { chooseVehicle(it, startNew = true) } })
        stopArea.addView(button("즐겨찾기에 저장") { formWatch()?.let { saveFav(it) } })
        nc.addView(stopArea)
        formMsg = text("", 14f, RED)
        nc.addView(formMsg)

        root.addView(text("버스 위치는 20초마다 확인합니다 · 자료: 국토교통부 TAGO", 12f, MUTED).apply { gravity = Gravity.CENTER })

        boardFilter.addTextChangedListener(simpleWatcher { fillBoard() })
        alightFilter.addTextChangedListener(simpleWatcher { fillAlight() })
        boardSpinner.onItemSelectedListener = selected { fillAlight() }
        citySpinner.onItemSelectedListener = selected { pos ->
            cityList.getOrNull(pos)?.let { store.cityCode = it.code; store.cityName = it.name; updateSettingsHeader() }
        }

        return ScrollView(this).apply { addView(root) }
    }

    private fun simpleWatcher(f: () -> Unit) = object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun afterTextChanged(s: Editable?) { f() }
    }

    private fun selected(f: (Int) -> Unit) = object : AdapterView.OnItemSelectedListener {
        override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) { f(pos) }
        override fun onNothingSelected(p: AdapterView<*>?) {}
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun <T> background(work: () -> T, done: (T) -> Unit) {
        io.execute {
            val r = runCatching(work)
            ui.post {
                if (isFinishing) return@post
                r.onSuccess(done).onFailure { toast(it.message ?: "오류") ; formMsg.text = it.message }
            }
        }
    }

    // ───────── 설정 ─────────
    private fun updateSettingsHeader() {
        val keyState = if (store.key.isBlank()) "인증키 없음" else "인증키 저장됨"
        settingsHeader.text = "설정 ▾   도시: ${store.cityName} · $keyState"
    }

    private fun loadCityListFromStore() {
        cityList = store.cities.ifEmpty { listOf(Tago.City(store.cityCode, store.cityName)) }
        citySpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, cityList.map { "${it.name} (${it.code})" })
        val idx = cityList.indexOfFirst { it.code == store.cityCode }
        if (idx >= 0) citySpinner.setSelection(idx)
    }

    private fun saveKeyAndLoadCities() {
        store.key = keyEdit.text.toString()
        updateSettingsHeader()
        formMsg.text = "도시 목록을 불러오는 중…"
        background({ Tago.cities(store.key) }) { list ->
            if (list.isEmpty()) { formMsg.text = "도시 목록이 비어 있습니다"; return@background }
            store.cities = list
            loadCityListFromStore()
            val seoul = list.any { it.name.contains("서울") }
            formMsg.text = ""
            toast("도시 ${list.size}곳을 불러왔습니다" + if (seoul) "" else " (서울은 목록에 없음)")
        }
    }

    // ───────── 노선·정류장 ─────────
    private fun searchRoute() {
        val no = routeEdit.text.toString().trim()
        if (no.isEmpty()) return
        val city = store.cityCode
        routeBox.removeAllViews(); routeBox.addView(text("검색 중…", 14f, MUTED))
        background({ Tago.routes(store.key, city, no) }) { list ->
            routeBox.removeAllViews()
            if (list.isEmpty()) { routeBox.addView(text("결과 없음", 14f, MUTED)); return@background }
            list.forEach { r ->
                routeBox.addView(button("${r.no}  ${r.start} → ${r.end}  ${r.type}") { pickRoute(r, city) })
            }
        }
    }

    private fun pickRoute(r: Tago.Route, city: String) {
        routeBox.removeAllViews(); routeBox.addView(text("정류장 불러오는 중…", 14f, MUTED))
        background({ Tago.stops(store.key, city, r.id) }) { list ->
            routeBox.removeAllViews()
            route = r; routeCity = city; stops = list
            routeLabel.text = "${r.no}번  ${r.start} → ${r.end}"
            boardFilter.setText(""); alightFilter.setText("")
            stopArea.visibility = View.VISIBLE
            fillBoard()
        }
    }

    private fun label(s: Tago.Stop) = "${s.ord}. ${s.name}" + if (s.no.isNotBlank()) " (${s.no})" else ""

    private fun fillBoard() {
        val f = boardFilter.text.toString().trim()
        boardItems = stops.filter { f.isEmpty() || it.name.contains(f) }
        boardSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, boardItems.map { label(it) })
        fillAlight()
    }

    private fun fillAlight() {
        val b = boardItems.getOrNull(boardSpinner.selectedItemPosition)?.ord ?: 0
        val f = alightFilter.text.toString().trim()
        alightItems = stops.filter { it.ord > b && (f.isEmpty() || it.name.contains(f)) }
        alightSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, alightItems.map { label(it) })
    }

    private fun formWatch(): Watch? {
        val r = route
        val b = boardItems.getOrNull(boardSpinner.selectedItemPosition)
        val a = alightItems.getOrNull(alightSpinner.selectedItemPosition)
        if (r == null || b == null || a == null) { formMsg.text = "버스와 정류장을 고르세요"; return null }
        formMsg.text = ""
        return Watch(
            cityCode = routeCity, routeId = r.id, routeNo = r.no,
            boardOrd = b.ord, boardName = b.name, alightOrd = a.ord, alightName = a.name,
            nBoard = nBoardEdit.text.toString().toIntOrNull()?.coerceIn(0, 30) ?: 3,
            nAlight = nAlightEdit.text.toString().toIntOrNull()?.coerceIn(1, 30) ?: 2,
        )
    }

    // ───────── 알림 시작·탑승 ─────────
    private fun startWatch(w: Watch) {
        WatchService.start(this, w.copy(phase = Watch.PHASE_WAIT, vehicle = null))
        toast("승차 알림을 시작했습니다")
        renderStatus()
    }

    private fun onBoardedClicked() {
        val w = store.loadWatch() ?: return
        chooseVehicle(w, startNew = false)
    }

    private fun chooseVehicle(w: Watch, startNew: Boolean) {
        toast("근처 버스를 찾는 중…")
        background({ Logic.nearby(Tago.buses(store.key, w.cityCode, w.routeId), w.boardOrd) }) { list ->
            if (list.isEmpty()) { toast("승차 정류장 근처에 버스가 없습니다. 잠시 후 다시 누르세요."); return@background }
            val labels = list.map {
                val where = when {
                    it.diff < 0 -> "${-it.diff}정거장 전"
                    it.diff == 0 -> "승차 정류장"
                    else -> "${it.diff}정거장 지남"
                }
                (if (it.vehicleno == w.candidate) "★ " else "") + "${it.vehicleno} · $where · ${it.nodenm}"
            }.toTypedArray()
            AlertDialog.Builder(this)
                .setTitle("탄 버스의 차량번호 (번호판)")
                .setItems(labels) { _, i ->
                    val v = list[i].vehicleno
                    if (startNew) WatchService.start(this, w.copy(phase = Watch.PHASE_RIDING, vehicle = v))
                    else WatchService.boarded(this, v)
                    toast("하차 알림을 시작했습니다")
                    renderStatus()
                }
                .setNegativeButton("취소", null)
                .show()
        }
    }

    // ───────── 즐겨찾기 ─────────
    private fun saveFav(w: Watch) {
        val input = edit("이름").apply { setText("${w.routeNo} ${w.boardName}→${w.alightName}") }
        AlertDialog.Builder(this).setTitle("즐겨찾기 이름").setView(input)
            .setPositiveButton("저장") { _, _ ->
                val name = input.text.toString().trim().ifEmpty { w.routeNo }
                store.favs = store.favs + Fav(name, w)
                renderFavs(); toast("저장했습니다")
            }
            .setNegativeButton("취소", null).show()
    }

    private fun renderFavs() {
        favBox.removeAllViews()
        val favs = store.favs
        if (favs.isEmpty()) { favBox.addView(text("저장된 경로가 없습니다", 14f, MUTED)); return }
        favs.forEachIndexed { i, f ->
            favBox.addView(button(f.name) {
                AlertDialog.Builder(this)
                    .setTitle(f.name)
                    .setMessage("${f.watch.routeNo}번 · ${f.watch.boardName} → ${f.watch.alightName}\n승차 ${f.watch.nBoard}정거장 전 / 하차 ${f.watch.nAlight}정거장 전 알림")
                    .setPositiveButton("승차 알림 시작") { _, _ -> startWatch(f.watch) }
                    .setNeutralButton("이미 탔어요") { _, _ -> chooseVehicle(f.watch, startNew = true) }
                    .setNegativeButton("삭제") { _, _ ->
                        store.favs = store.favs.filterIndexed { j, _ -> j != i }
                        renderFavs()
                    }
                    .show()
            })
        }
    }

    // ───────── 상태 표시 ─────────
    private fun ago(ts: Long): String {
        val s = ((System.currentTimeMillis() - ts) / 1000).coerceAtLeast(0)
        return if (s < 60) "${s}초 전" else "${s / 60}분 전"
    }

    private fun renderStatus() {
        val w = store.loadWatch()
        val s = store.loadStatus()
        val lines = mutableListOf<String>()
        when (w?.phase) {
            Watch.PHASE_WAIT -> {
                statusBig.text = s?.remaining?.let { "$it 정거장 전" } ?: "…"
                lines += "${w.routeNo}번 · ${w.boardName} 승차 대기"
                lines += "알림: ${w.nBoard}정거장 전" + if (w.boardNotified) " (보냄)" else ""
                s?.vehicle?.let { lines += "가장 가까운 차량 $it" + (s.at?.let { a -> " · 현재 $a" } ?: "") }
            }
            Watch.PHASE_RIDING -> {
                statusBig.text = s?.remaining?.let { "$it 정거장 남음" } ?: "…"
                lines += "${w.alightName} 하차 · 차량 ${w.vehicle}"
                lines += "알림: ${w.nAlight}정거장 전" + if (w.alightNotified) " (보냄)" else ""
                s?.at?.let { lines += "현재 $it" }
            }
            Watch.PHASE_DONE -> { statusBig.text = "도착"; lines += "하차 정류장에 도착했습니다" }
            else -> { statusBig.text = ""; lines += "진행 중인 알림이 없습니다" }
        }
        if (w != null && w.phase != Watch.PHASE_DONE) {
            s?.message?.let { lines += it }
            s?.updatedAt?.takeIf { it > 0 }?.let { lines += "${ago(it)} 갱신" }
        }
        statusText.text = lines.joinToString("\n")
        boardedBtn.visibility = if (w?.phase == Watch.PHASE_WAIT) View.VISIBLE else View.GONE
        stopBtn.visibility = if (w != null) View.VISIBLE else View.GONE
        stopBtn.text = if (w?.phase == Watch.PHASE_DONE) "닫기" else "알림 중지"
    }
}
