package kr.busalarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LogicTest {
    private fun bus(v: String, ord: Int) = Bus(v, ord, "정류장$ord")
    private val base = Watch(
        cityCode = "22", routeId = "R", routeNo = "503",
        boardOrd = 10, boardName = "정류장10", alightOrd = 20, alightName = "정류장20",
        nBoard = 3, nAlight = 2,
    )

    @Test fun nearestSkipsPassedBuses() {
        val n = Logic.nearestBefore(listOf(bus("A", 3), bus("B", 8), bus("C", 12)), 10)!!
        assertEquals("B", n.bus.vehicleno); assertEquals(2, n.remaining)
    }

    @Test fun boardAlertOnceAtN() {
        var r = Logic.step(base, listOf(bus("B", 5)), 0)
        assertEquals(0, r.notices.size); assertEquals(5, r.status.remaining)
        r = Logic.step(r.watch, listOf(bus("B", 7)), 0)
        assertEquals(1, r.notices.size); assertTrue(r.notices[0].title.contains("3정거장 전"))
        assertEquals("B", r.watch.candidate)
        r = Logic.step(r.watch, listOf(bus("B", 8)), 0)
        assertEquals(0, r.notices.size)
    }

    @Test fun rearmWhenMissed() {
        var r = Logic.step(base, listOf(bus("B", 8), bus("D", 1)), 0)
        assertEquals(1, r.notices.size)
        r = Logic.step(r.watch, listOf(bus("B", 12), bus("D", 7)), 0)
        assertEquals(1, r.notices.size); assertEquals("D", r.watch.candidate)
    }

    @Test fun ridingAlertsThenDone() {
        val w = base.copy(phase = Watch.PHASE_RIDING, vehicle = "B")
        var r = Logic.step(w, listOf(bus("B", 15), bus("X", 19)), 0)
        assertEquals(0, r.notices.size); assertEquals(5, r.status.remaining)
        r = Logic.step(r.watch, listOf(bus("B", 18)), 0)
        assertTrue(r.notices[0].title.contains("2정거장 후 하차"))
        r = Logic.step(r.watch, listOf(bus("B", 19)), 0)
        assertTrue(r.notices[0].title.contains("다음 정류장"))
        r = Logic.step(r.watch, listOf(bus("B", 20)), 0)
        assertEquals(Watch.PHASE_DONE, r.watch.phase); assertEquals(0, r.notices.size)
    }

    @Test fun singleAlertWhenNAlightIsOne() {
        var r = Logic.step(base.copy(phase = Watch.PHASE_RIDING, vehicle = "B", nAlight = 1), listOf(bus("B", 19)), 0)
        assertEquals(1, r.notices.size)
        r = Logic.step(r.watch, listOf(bus("B", 19)), 0)
        assertEquals(0, r.notices.size)
    }

    @Test fun missingVehicleWarnsAfterSix() {
        val w = base.copy(phase = Watch.PHASE_RIDING, vehicle = "B")
        var r = Logic.step(w, emptyList(), 0)
        repeat(5) { r = Logic.step(r.watch, emptyList(), 0) }
        assertTrue(r.status.message!!.contains("2분"))
    }

    @Test fun nearbySortedByDistance() {
        val l = Logic.nearby(listOf(bus("A", 9), bus("B", 10), bus("C", 15)), 10)
        assertEquals(listOf("B", "A"), l.map { it.vehicleno })
    }
}
