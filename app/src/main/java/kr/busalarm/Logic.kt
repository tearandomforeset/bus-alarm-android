package kr.busalarm

// 판정 로직 (안드로이드 API를 쓰지 않는 순수 Kotlin → 단위테스트 가능)
// nodeord = 노선 경유 정류장 순번. 위치정보의 nodeord는 버스가 "현재 있거나 막 지난" 정류장 순번.
// 남은 정류장 수 = 목표 순번 - 버스 순번.  1이면 다음 정류장이 목표.

data class Bus(val vehicleno: String, val nodeord: Int, val nodenm: String)

data class Watch(
    val cityCode: String,
    val routeId: String,
    val routeNo: String,
    val boardOrd: Int,
    val boardName: String,
    val alightOrd: Int,
    val alightName: String,
    val nBoard: Int,
    val nAlight: Int,
    val phase: String = PHASE_WAIT,          // waitBoard | riding | done
    val vehicle: String? = null,
    val boardNotified: Boolean = false,
    val alightNotified: Boolean = false,
    val finalNotified: Boolean = false,
    val candidate: String? = null,
    val misses: Int = 0,
    val startedAt: Long = 0L,
) {
    companion object {
        const val PHASE_WAIT = "waitBoard"
        const val PHASE_RIDING = "riding"
        const val PHASE_DONE = "done"
    }
}

data class Notice(val title: String, val body: String)

data class Status(
    val phase: String,
    val remaining: Int? = null,
    val vehicle: String? = null,
    val at: String? = null,
    val message: String? = null,
    val updatedAt: Long = 0L,
)

data class Step(val watch: Watch, val notices: List<Notice>, val status: Status)

data class Nearby(val vehicleno: String, val nodeord: Int, val nodenm: String, val diff: Int)

object Logic {
    data class Nearest(val bus: Bus, val remaining: Int)

    fun nearestBefore(buses: List<Bus>, targetOrd: Int): Nearest? =
        buses.filter { it.nodeord <= targetOrd }
            .minByOrNull { targetOrd - it.nodeord }
            ?.let { Nearest(it, targetOrd - it.nodeord) }

    fun findVehicle(buses: List<Bus>, vehicleno: String?): Bus? =
        if (vehicleno == null) null else buses.firstOrNull { it.vehicleno == vehicleno }

    fun nearby(buses: List<Bus>, ord: Int, before: Int = 3, after: Int = 3): List<Nearby> =
        buses.filter { it.nodeord in (ord - before)..(ord + after) }
            .map { Nearby(it.vehicleno, it.nodeord, it.nodenm, it.nodeord - ord) }
            .sortedBy { kotlin.math.abs(it.diff) }

    fun step(w0: Watch, buses: List<Bus>, now: Long): Step {
        var w = w0
        val notices = mutableListOf<Notice>()
        var status = Status(phase = w.phase, updatedAt = now)

        when (w.phase) {
            Watch.PHASE_WAIT -> {
                // 알림 보낸 버스가 승차 정류장을 2곳 이상 지났는데 탑승 표시가 없으면 다음 버스를 위해 재설정
                if (w.boardNotified && w.candidate != null) {
                    val c = findVehicle(buses, w.candidate)
                    if (c == null || c.nodeord > w.boardOrd + 1) w = w.copy(boardNotified = false, candidate = null)
                }
                val near = nearestBefore(buses, w.boardOrd)
                if (near == null) {
                    status = status.copy(message = "승차 정류장으로 오는 버스가 없습니다")
                } else {
                    status = status.copy(remaining = near.remaining, vehicle = near.bus.vehicleno, at = near.bus.nodenm)
                    if (!w.boardNotified && near.remaining <= w.nBoard) {
                        val whenTxt = if (near.remaining == 0) "정류장 도착" else "${near.remaining}정거장 전"
                        notices += Notice(
                            "🚌 ${w.routeNo}번 $whenTxt",
                            "${w.boardName} 승차 · 차량 ${near.bus.vehicleno} · 현재 ${near.bus.nodenm}",
                        )
                        w = w.copy(boardNotified = true, candidate = near.bus.vehicleno)
                    }
                }
            }

            Watch.PHASE_RIDING -> {
                val bus = findVehicle(buses, w.vehicle)
                if (bus == null) {
                    w = w.copy(misses = w.misses + 1)
                    val msg = if (w.misses >= 6) "차량 위치가 2분 넘게 수신되지 않습니다" else "차량 위치 수신 대기"
                    status = status.copy(vehicle = w.vehicle, message = msg)
                } else {
                    w = w.copy(misses = 0)
                    val remaining = w.alightOrd - bus.nodeord
                    status = status.copy(remaining = remaining, vehicle = w.vehicle, at = bus.nodenm)
                    if (remaining <= 0) {
                        w = w.copy(phase = Watch.PHASE_DONE)
                        status = status.copy(phase = Watch.PHASE_DONE, message = "하차 정류장에 도착했습니다")
                    } else {
                        if (!w.alightNotified && remaining <= w.nAlight) {
                            notices += Notice("🔔 ${remaining}정거장 후 하차", "${w.alightName} · 현재 ${bus.nodenm}")
                            w = w.copy(alightNotified = true, finalNotified = w.finalNotified || remaining == 1)
                        }
                        if (!w.finalNotified && remaining == 1) {
                            notices += Notice("🔔 다음 정류장에서 내리세요", "${w.alightName} · 하차벨을 누르세요")
                            w = w.copy(finalNotified = true)
                        }
                    }
                }
            }
        }
        return Step(w, notices, status)
    }
}
