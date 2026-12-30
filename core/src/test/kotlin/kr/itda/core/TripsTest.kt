package kr.itda.core

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class TripsTest {
    private fun s(k: String, area: String, lat: Double, lon: Double, reach: Double = 2.5) = Scene(k, area, .6f, false, emptyList(), lat, lon, reach, k)
    private val road = s("황리단길", "경북 경주시", 35.8370, 129.2090); private val tomb = s("대릉원", "경북 경주시", 35.8380, 129.2112); private val temple = s("불국사", "경북 경주시", 35.7900, 129.3320)
    private val peak = s("성산", "제주 서귀포시", 33.458, 126.942); private val cow = s("우도", "제주 제주시", 33.494, 126.965); private val bridge = s("광안", "부산 수영구", 35.147, 129.130); private val all = listOf(road, tomb, temple, peak, cow, bridge)
    private var n = 0; private fun id() = "t${n++}"

    @Test fun `다녀온 날을 적고 그대로 읽는다`() { val l = listOf(Visit(20000, 3, 540, 600), Visit(19000)); assertEquals("19000:0,20000:3:540:600", l.text()); assertEquals(l.sortedBy { it.day }, readVisits(l.text())); assertTrue(readVisits(null).isEmpty()); assertEquals(1, readVisits("x,20000,").size); assertNull(emptyList<Visit>().text())
        assertEquals(listOf(Visit(19000), Visit(20000, 5)), l.with(listOf(Visit(20000, 5)))) }
    @Test fun `가까운 명소를 고르고 비슷하면 둘 다 준다`() { assertEquals(temple to null, all.photoAt(35.7905, 129.3325)); assertEquals(setOf(road, tomb), all.photoAt(35.8375, 129.2101)!!.let { setOf(it.first, it.second) }); assertNull(all.photoAt(36.5, 128.0)); assertNull(all.photoAt(35.7900, 129.3440)) }
    @Test fun `모르는 사진은 그날 분명한 곳을 따르고 아니면 묻는다`() {
        val a = Seen(1, "황리단길", 1, 600, "대릉원"); val b = Seen(2, "대릉원", 1, 610); val c = Seen(3, "황리단길", 2, 600, "대릉원")
        settle(listOf(a, b, c)).let { (l, ask) -> assertEquals(listOf("대릉원", "대릉원", "황리단길"), l.map { it.sight }); assertEquals(mapOf(setOf("황리단길", "대릉원") to 1), ask) }
        settle(listOf(c), mapOf(c.pair to "대릉원")).let { (l, ask) -> assertEquals("대릉원", l.single().sight); assertNull(l.single().rival); assertEquals(1, ask.size) } }
    @Test fun `지나친 곳과 늘 가는 곳을 가린다`() { val g = guesses(listOf(Seen(1, "a", 1, 600), Seen(2, "a", 1, 605), Seen(3, "b", 1, 600), Seen(4, "b", 1, 700)) + (0 until 30).map { Seen(10L + it, "c", it.toLong(), 500) }).associateBy { it.sight }
        assertTrue(g["a"]!!.brief); assertFalse(g["b"]!!.brief); assertEquals(100, g["b"]!!.visits[0].stay); assertTrue(g["c"]!!.often); assertEquals(30, g["c"]!!.photos) }
    @Test fun `먼 곳을 이어서 다녀온 날을 여행으로 묶는다`() { val home = cell(35.15, 129.1); val went = listOf(peak to listOf(Visit(100, 9), Visit(50, 1)), cow to listOf(Visit(101, 3)), bridge to listOf(Visit(100, 5), Visit(200, 5), Visit(201, 5)), road to listOf(Visit(300, 2)), temple to listOf(Visit(300, 7)))
        // 하루에 한 곳뿐인 50일과, 늘 지내는 곳인 200일은 여행이 아니다
        val l = findTrips(went, setOf(50, 100, 101, 200, 201, 300), home, emptyList(), ::id); assertEquals(listOf("제주 여행" to 100L..101L, "경주 여행" to 300L..300L), l.map { it.name to it.day..it.lastDay }); assertEquals(listOf("성산", "불국사"), l.map { it.cover })
        assertTrue(findTrips(went, setOf(200), home, emptyList(), ::id).isEmpty()); assertTrue(findTrips(went, setOf(100, 101), home, l, ::id).isEmpty())
        val more = findTrips(went + (temple.copy(key = "x", area = "제주 제주시", lat = 33.4, lon = 126.5) to listOf(Visit(102))), setOf(102), home, l, ::id).single(); assertEquals(l[0].id, more.id); assertEquals(102, more.lastDay) }
    @Test fun `늘 지내는 곳은 사진이 넉넉할 때만 안다`() { assertNull(usual(emptyMap())); assertNull(usual(mapOf((1 to 1) to (0L..8L).toSet()))); assertEquals(1 to 1, usual(mapOf((1 to 1) to (0L..20L).toSet(), (2 to 2) to (30L..33L).toSet()))) }
    @Test fun `여행의 이름과 들른 차례`() { assertEquals("경주 여행", tripName(listOf(road, temple))); assertEquals("경북 여행", tripName(listOf(road, s("하회", "경북 안동시", 36.5, 128.5)))); assertEquals("포항 여행", tripName(listOf(s("영일대", "경북 포항시북구", 36.0, 129.3)))); assertEquals("부산 여행", tripName(listOf(bridge))); assertEquals("여행", tripName(emptyList()))
        assertEquals(listOf("불국사", "황리단길", "성산"), stops(listOf(peak to listOf(Visit(1)), road to listOf(Visit(1, 1, 700, 700)), temple to listOf(Visit(1, 1, 600, 600)), cow to listOf(Visit(2))), 1).map { it.first.name }) }
}
