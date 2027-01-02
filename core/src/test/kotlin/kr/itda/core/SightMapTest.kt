package kr.itda.core

import java.time.LocalDate
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class SightMapTest {
    private fun x(k: String, area: String, lat: Double, lon: Double) = Scene(k, area, .6f, false, emptyList(), lat, lon, name = k)
    private val busan = 35.163 to 129.16
    private val want = listOf(x("이기대", "부산 남구", 35.13, 129.12), x("새별오름", "제주 제주시", 33.366, 126.357), x("협재", "제주 제주시", 33.394, 126.24), x("주상절리", "제주 서귀포시", 33.238, 126.425), x("외도", "경남 거제시", 34.77, 128.71), x("바람의언덕", "경남 거제시", 34.744, 128.663), x("황리단길", "경북 경주시", 35.837, 129.21))

    @Test fun `벌려도 손가락 아래의 땅은 그대로다`() { val a = MapAt.of(35.2, 129.1, 1000.0); val b = a.zoomed(2.0, 100.0, -50.0); assertEquals(a.x + 100 / a.s, b.x + 100 / b.s, 1e-9); assertEquals(a.y - 50 / a.s, b.y - 50 / b.s, 1e-9); assertEquals(2000.0, b.s, 1e-9); assertEquals(MapAt.MOST, a.zoomed(99.0, 0.0, 0.0).s)
        val c = a.moved(1e7, 0.0); assertEquals(MapAt.wide(124.5), c.x, 1e-9) }
    @Test fun `가는 길의 끝은 목적지다`() { val a = MapAt.nation(390f, 600f); val b = MapAt.of(33.4, 126.5, 900.0); assertEquals(b, a.toward(b, 1.0)); val m = a.toward(b, .5); assertTrue(m.s > a.s && m.s < b.s); assertTrue(m.y > minOf(a.y, b.y) && m.y < maxOf(a.y, b.y)) }
    @Test fun `모두 보이게 맞춘다`() { val l = want.map { it.lat!! to it.lon!! }; val m = MapAt.fit(l, 390f, 600f, 300f)!!; for ((la, lo) in l) { val px = (MapAt.wide(lo) - m.x) * m.s + 195; val py = (-la - m.y) * m.s + 300; assertTrue(px in 0.0..390.0, "$px"); assertTrue(py in 40.0..300.0, "$py") }; assertNull(MapAt.fit(emptyList(), 390f, 600f)) }
    @Test fun `겹치는 핀은 점이 되고 고른 것은 늘 핀이다`() { val (p, d) = pinned(listOf(PinAsk("가", 100f, 100f, 1f, true), PinAsk("나", 110f, 105f, 0f, true), PinAsk("다", 300f, 100f, 2f, true), PinAsk("라", 300f, 300f, 0f, false), PinAsk("마", 104f, 100f, -9f, true, true)), 57f, 13f); assertEquals(listOf("마", "다"), p); assertEquals(setOf("가", "나", "라"), d.toSet()) }
    @Test fun `쉬는 날을 이어서 센다`() { val a = LocalDate.of(2026, 12, 21); val off = setOf(24, 27, 28).map { LocalDate.of(2026, 12, it) }.toSet() + (1..3).map { LocalDate.of(2027, 1, it) }; val l = rests(a) { it in off }; assertEquals(listOf("하루", "이틀", "사흘"), l.map { it.word }); assertEquals(listOf(80.0, 200.0, null), l.map { it.reach }); assertEquals(2, rests(a, most = 2) { it in off }.size); assertEquals(1, rests(a, 5) { true }.size); assertEquals("19일", rests(a, 5) { true }[0].word) }
    @Test fun `날수에 맞는 곳만 가까운 것끼리 묶는다`() { val d = LocalDate.of(2027, 1, 1); val one = flocks(want, busan, Rest(d, d)); assertEquals(listOf("거제", "부산", "경주"), one.map { it.name }); val two = flocks(want, busan, Rest(d, d.plusDays(1))); assertEquals(listOf("거제", "경주"), two.map { it.name }, "이틀이면 집 앞은 뺀다"); val three = flocks(want, busan, Rest(d, d.plusDays(2))); assertEquals("제주", three[0].name); assertEquals(3, three[0].sights.size); assertEquals(3, flocks(want, null, Rest(d, d.plusDays(1))).size) }
    @Test fun `날마다 고르게 나눈다`() { val j = want.filter { it.region == "제주" }; val l = j.spread(2, busan); assertEquals(2, l.size); assertEquals(3, l.sumOf { it.size }); assertEquals(listOf(1, 1, 1), j.spread(5, null).map { it.size }); assertEquals(emptyList<List<Scene>>(), emptyList<Scene>().spread(2, null)) }
    @Test fun `조금 움직이면 그대로 두고 멎으면 다시 정한다`() { val a = MapAt.of(35.2, 129.1, 1000.0); assertFalse(a.moved(40.0, 0.0).strayed(a, false)); assertTrue(a.moved(40.0, 0.0).strayed(a, true)); assertTrue(a.zoomed(1.3, 0.0, 0.0).strayed(a, false)) }
}
