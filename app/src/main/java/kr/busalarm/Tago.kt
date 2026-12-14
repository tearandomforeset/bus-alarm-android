package kr.busalarm

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

// 국토교통부 TAGO 공공데이터 API (공공데이터포털)
object Tago {
    private const val BASE = "https://apis.data.go.kr/1613000"

    class TagoException(msg: String) : Exception(msg)

    data class City(val code: String, val name: String)
    data class Route(val id: String, val no: String, val start: String, val end: String, val type: String)
    data class Stop(val ord: Int, val name: String, val no: String)

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    fun get(key: String, service: String, op: String, params: Map<String, String>): List<JSONObject> {
        if (key.isBlank()) throw TagoException("인증키를 먼저 저장하세요")
        // Decoding 키(특수문자 포함)는 인코딩, Encoding 키(% 포함)는 그대로
        val k = if (key.contains('%')) key.trim() else enc(key.trim())
        val all = linkedMapOf("_type" to "json", "numOfRows" to "500", "pageNo" to "1") + params
        val qs = all.entries.joinToString("&") { "${it.key}=${enc(it.value)}" }
        val conn = URL("$BASE/$service/$op?serviceKey=$k&$qs").openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 10_000
        conn.setRequestProperty("Accept", "application/json")
        try {
            val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            return parse(text)
        } finally {
            conn.disconnect()
        }
    }

    fun parse(text: String): List<JSONObject> {
        val json = try {
            JSONObject(text)
        } catch (e: JSONException) {
            // 키 오류 등은 XML로 돌아온다
            val m = Regex("<returnAuthMsg>([^<]+)</returnAuthMsg>|<resultMsg>([^<]+)</resultMsg>").find(text)
            val detail = m?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() } ?: text.take(120)
            throw TagoException("TAGO 응답 오류: $detail")
        }
        val res = json.optJSONObject("response") ?: throw TagoException("알 수 없는 응답 형식")
        val header = res.optJSONObject("header")
        val code = header?.optString("resultCode") ?: ""
        if (code.isNotEmpty() && code != "00" && code != "0") {
            throw TagoException("TAGO 오류 $code: ${header?.optString("resultMsg")}")
        }
        val items = res.optJSONObject("body")?.optJSONObject("items") ?: return emptyList()
        return when (val item = items.opt("item")) {
            is JSONArray -> (0 until item.length()).mapNotNull { item.optJSONObject(it) }
            is JSONObject -> listOf(item)
            else -> emptyList()
        }
    }

    fun cities(key: String): List<City> =
        get(key, "BusRouteInfoInqireService", "getCtyCodeList", emptyMap())
            .map { City(it.optString("citycode"), it.optString("cityname")) }
            .sortedBy { it.name }

    fun routes(key: String, city: String, routeNo: String): List<Route> =
        get(key, "BusRouteInfoInqireService", "getRouteNoList", mapOf("cityCode" to city, "routeNo" to routeNo))
            .map {
                Route(it.optString("routeid"), it.optString("routeno"), it.optString("startnodenm"),
                    it.optString("endnodenm"), it.optString("routetp"))
            }

    fun stops(key: String, city: String, routeId: String): List<Stop> =
        get(key, "BusRouteInfoInqireService", "getRouteAcctoThrghSttnList", mapOf("cityCode" to city, "routeId" to routeId))
            .map { Stop(it.optInt("nodeord"), it.optString("nodenm"), it.optString("nodeno")) }
            .sortedBy { it.ord }

    fun buses(key: String, city: String, routeId: String): List<Bus> =
        get(key, "BusLcInfoInqireService", "getRouteAcctoBusLcList", mapOf("cityCode" to city, "routeId" to routeId))
            .map { Bus(it.optString("vehicleno"), it.optInt("nodeord"), it.optString("nodenm")) }
}
