package kr.busalarm

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class Fav(val name: String, val watch: Watch)

// 설정·진행 상태 저장 (SharedPreferences). 화면과 서비스가 같이 읽고 쓴다.
class Store(ctx: Context) {
    private val p = ctx.applicationContext.getSharedPreferences("busalarm", Context.MODE_PRIVATE)

    var key: String
        get() = p.getString("key", "") ?: ""
        set(v) = p.edit().putString("key", v.trim()).apply()

    var cityCode: String
        get() = p.getString("cityCode", "22") ?: "22"
        set(v) = p.edit().putString("cityCode", v).apply()

    var cityName: String
        get() = p.getString("cityName", "대구") ?: "대구"
        set(v) = p.edit().putString("cityName", v).apply()

    var cities: List<Tago.City>
        get() {
            val a = JSONArray(p.getString("cities", "[]"))
            return (0 until a.length()).map { a.getJSONObject(it) }.map { Tago.City(it.getString("c"), it.getString("n")) }
        }
        set(v) {
            val a = JSONArray()
            v.forEach { a.put(JSONObject().put("c", it.code).put("n", it.name)) }
            p.edit().putString("cities", a.toString()).apply()
        }

    fun loadWatch(): Watch? = p.getString("watch", null)?.let { watchFromJson(JSONObject(it)) }

    fun saveWatch(w: Watch?) {
        // 서비스와 화면이 곧바로 읽으므로 commit(동기 저장)
        if (w == null) p.edit().remove("watch").commit() else p.edit().putString("watch", watchToJson(w).toString()).commit()
    }

    fun loadStatus(): Status? = p.getString("status", null)?.let {
        val o = JSONObject(it)
        Status(
            phase = o.optString("phase"),
            remaining = if (o.has("remaining")) o.getInt("remaining") else null,
            vehicle = o.optStringOrNull("vehicle"),
            at = o.optStringOrNull("at"),
            message = o.optStringOrNull("message"),
            updatedAt = o.optLong("updatedAt"),
        )
    }

    fun saveStatus(s: Status) {
        val o = JSONObject().put("phase", s.phase).put("updatedAt", s.updatedAt)
        s.remaining?.let { o.put("remaining", it) }
        s.vehicle?.let { o.put("vehicle", it) }
        s.at?.let { o.put("at", it) }
        s.message?.let { o.put("message", it) }
        p.edit().putString("status", o.toString()).commit()
    }

    var favs: List<Fav>
        get() {
            val a = JSONArray(p.getString("favs", "[]"))
            return (0 until a.length()).map { a.getJSONObject(it) }
                .map { Fav(it.getString("name"), watchFromJson(it.getJSONObject("watch"))) }
        }
        set(v) {
            val a = JSONArray()
            v.forEach { a.put(JSONObject().put("name", it.name).put("watch", watchToJson(it.watch))) }
            p.edit().putString("favs", a.toString()).apply()
        }

    companion object {
        private fun JSONObject.optStringOrNull(k: String): String? = if (has(k) && !isNull(k)) getString(k) else null

        fun watchToJson(w: Watch): JSONObject = JSONObject()
            .put("cityCode", w.cityCode).put("routeId", w.routeId).put("routeNo", w.routeNo)
            .put("boardOrd", w.boardOrd).put("boardName", w.boardName)
            .put("alightOrd", w.alightOrd).put("alightName", w.alightName)
            .put("nBoard", w.nBoard).put("nAlight", w.nAlight)
            .put("phase", w.phase).put("vehicle", w.vehicle ?: JSONObject.NULL)
            .put("boardNotified", w.boardNotified).put("alightNotified", w.alightNotified)
            .put("finalNotified", w.finalNotified).put("candidate", w.candidate ?: JSONObject.NULL)
            .put("misses", w.misses).put("startedAt", w.startedAt)

        fun watchFromJson(o: JSONObject) = Watch(
            cityCode = o.getString("cityCode"), routeId = o.getString("routeId"), routeNo = o.getString("routeNo"),
            boardOrd = o.getInt("boardOrd"), boardName = o.getString("boardName"),
            alightOrd = o.getInt("alightOrd"), alightName = o.getString("alightName"),
            nBoard = o.getInt("nBoard"), nAlight = o.getInt("nAlight"),
            phase = o.optString("phase", Watch.PHASE_WAIT), vehicle = o.optStringOrNull("vehicle"),
            boardNotified = o.optBoolean("boardNotified"), alightNotified = o.optBoolean("alightNotified"),
            finalNotified = o.optBoolean("finalNotified"), candidate = o.optStringOrNull("candidate"),
            misses = o.optInt("misses"), startedAt = o.optLong("startedAt"),
        )
    }
}
