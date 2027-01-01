package kr.itda.core

import java.io.File
import java.time.LocalDate
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class TourTest {
    private val land = readLand(File("../app/src/main/res/raw/land.bin").readBytes())
    private fun s(k: String, lat: Double, lon: Double, area: String = "제주 제주시") = Scene(k, area, .6f, false, emptyList(), lat, lon, name = k)
    private val jeju = listOf(s("용두암", 33.516, 126.512), s("협재", 33.394, 126.239), s("성산", 33.458, 126.942), s("우도", 33.494, 126.955), s("새별", 33.366, 126.357), s("주상", 33.238, 126.425), s("정방", 33.245, 126.572), s("쇠소깍", 33.252, 126.623), s("산방", 33.235, 126.314), s("함덕", 33.543, 126.669))
    private fun t(id: String, a: Long, b: Long, r: String? = "제주") = Trip(id, id, a, b, region = r)

    @Test fun `밑그림을 읽고 그림 안에서만 자른다`() {
        assertTrue(land.rings.size > 300); assertTrue(land.peaks.any { it.name == "한라산" && it.lat in 33.3..33.4 }); val l = jeju.map { it.lat!! to it.lon!! }
        val all = land.around(l); val f = frame(all, 900f, 560f, 50f)!!; val seen = land.rings.filter(f::sees); assertTrue(seen.size in 2..80, "${seen.size}")
        // 섬이 한쪽도 잘리지 않고 눌리지 않는다
        val island = seen.maxBy { it.east - it.west }; val c = f.cut(island); assertTrue(c.filterIndexed { i, _ -> i % 2 == 0 }.let { it.min() > 20 && it.max() < 880 }); val a = f.on(33.4, 126.5); val b = f.on(33.4, 126.6); val d = f.on(33.5, 126.5); assertEquals(Math.cos(Math.toRadians(33.4)), (b.x - a.x) / (a.y - d.y).toDouble(), .01)
        // 부산만 보면 땅이 그림 둘레에서 잘린다
        val g = frame(listOf(35.1 to 129.0, 35.2 to 129.2), 400f, 300f, 30f)!!; val cut = land.rings.filter(g::sees).map { g.cut(it) }.filter { it.isNotEmpty() }; assertTrue(cut.isNotEmpty()); cut.forEach { r -> r.forEachIndexed { i, v -> assertTrue(v in -13f..(if (i % 2 == 0) 413f else 313f)) } }
    }
    @Test fun `이름표는 서로 겹치지 않는다`() {
        val p = listOf(Pt(50f, 50f), Pt(90f, 52f), Pt(200f, 150f), Pt(290f, 150f)); val l = tags(p, List(4) { 60f to 20f }, 10f, 300f, 200f); assertEquals(4, l.filterNotNull().size); val r = l.map { Room(it!!.x, it.y, 60f, 20f) }
        for (i in r.indices) { assertTrue(r[i].x >= 0 && r[i].right <= 300); for (j in 0 until i) assertTrue(!r[i].near(r[j], 0f)) }
        assertTrue(tags(List(12) { Pt(100f + it, 100f) }, List(12) { 80f to 20f }, 10f, 300f, 200f).any { it == null }, "자리가 없으면 뺀다") }
    @Test fun `지난 여행에서 속도와 덜 간 쪽을 안다`() {
        fun v(d: Long, a: Int, b: Int) = listOf(Visit(d, 5, a, b))
        val went = listOf(jeju[0] to v(100, 860, 900), jeju[1] to v(100, 1010, 1110), jeju[2] to v(101, 390, 500), jeju[3] to v(101, 660, 760), jeju[4] to v(102, 610, 700), jeju[9] to v(102, 800, 800))
        val d = tour(went, t("가을", 100, 102)); assertEquals(3, d.size); val f = facts(d)!!; assertEquals(2, f.pace); assertEquals(100, f.stay); assertEquals("성산", f.early!!.first.key); assertEquals("1시간 40분", span(100)); assertEquals("40분", span(40)); assertEquals("2시간", span(120))
        val x = less(jeju, went.mapTo(HashSet()) { it.first.key })!!; assertEquals("남쪽", x.side); assertEquals(0, x.been.size); assertTrue(x.left.map { it.key }.containsAll(listOf("정방", "쇠소깍", "산방")))
        assertNull(less(jeju, jeju.mapTo(HashSet()) { it.key })); assertNull(facts(tour(emptyList(), t("빈", 1, 2)))) }
    @Test fun `같은 지역의 가장 가까운 지난 여행과 견준다`() { val l = listOf(t("a", 10, 12), t("b", 50, 52), t("c", 60, 61, "부산"), t("d", 200, 202)); assertEquals("b", lastTime(l, l[3], 100) { it.region }!!.id); assertEquals("a", lastTime(l, l[1], 100) { it.region }!!.id); assertNull(lastTime(l, l[0], 100) { it.region })
        assertEquals("d" to "3일 전", soon(l, 197)!!.let { it.first.id to it.second }); assertEquals("2일째", soon(l, 201)!!.second); assertNull(soon(l, 150)); assertEquals("100일 남음", left(l[3], 100)) }
    @Test fun `카메라 사진을 시각으로 맞추고 모르는 것만 묻는다`() {
        val day = 1000L * 1440
        fun p(id: Long, m: Int, cam: String, sight: String? = null) = Pic(id, day + m, cam, sight != null, sight)
        val phone = listOf(p(1, 800, "폰", "함덕"), p(2, 815, "폰", "함덕"), p(3, 950, "폰", "김녕")); val cam = listOf(p(11, 806, "a7"), p(12, 818, "a7"), p(13, 955, "a7"), p(21, 1100, "a7"), p(22, 1120, "a7")); val all = phone + cam
        assertEquals(listOf("a7"), cameras(all)); assertEquals(emptyList<String>(), cameras(cam)); val w = twins(phone, cam, 20) { a, b -> if (a.id == 1L && b.id == 11L) .02f else if (a.id == 3L) .1f else .5f }; assertEquals(listOf(6, 5), w.map { it.ahead })
        val s = sortPics(all.set(mapOf("a7" to 6)), setOf("a7")); assertEquals(setOf(1L, 2, 3, 11, 12, 13), s.seen.map { it.id }.toSet()); assertEquals("김녕", s.seen.first { it.id == 13L }.sight); assertEquals(800, s.seen.first { it.id == 11L }.minute)
        val q = s.asks.single(); assertEquals(listOf(21L, 22L), q.pics.map { it.id }); assertEquals(listOf("김녕"), q.beside); assertEquals(8, sortPics(all, setOf("a7"), mapOf(21L to "신창")).seen.size); assertEquals(0, sortPics(all, setOf("a7"), mapOf(21L to "")).asks.size) }
    @Test fun `빛깔이 비슷한 짝을 안다`() { val a = FloatArray(36) { .3f + it % 3 * .2f }; assertEquals(0f, apartness(a, a), .001f); assertTrue(apartness(a, FloatArray(36) { a[it] + .1f }) < .07f); assertTrue(apartness(a, FloatArray(36) { .9f - a[it] }) > .1f) }
    @Test fun `기억나는 것만 눌러 좁힌다`() { val g = s("경포", 37.8, 128.9, "강원 강릉시"); val b = s("광안리", 35.15, 129.1, "부산 수영구"); val now = LocalDate.of(2026, 12, 21)
        fun d(y: Int, m: Int, x: Int) = LocalDate.of(y, m, x).toEpochDay()
        val l = outings(listOf(g to listOf(Visit(d(2024, 12, 7), 42, 600, 700)), b to listOf(Visit(d(2026, 7, 1), 5), Visit(d(2025, 1, 3), 9))), mapOf(d(2024, 12, 7) to 50, d(2023, 1, 9) to 12, d(2023, 2, 1) to 3)); assertEquals(4, l.size)
        fun go(h: Hint) = narrow(l, h, now, { it === g }) { if (it.year == 2024) setOf(Kind.OFF) else setOf(Kind.WORK, Kind.PLAN) }.map { it.date.year }
        assertEquals(listOf(2026, 2025, 2024, 2023), go(Hint())); assertEquals(listOf(2025, 2024, 2023), go(Hint(Season.WINTER))); assertEquals(listOf(2024), go(Hint(Season.WINTER, Ago.BEFORE, Where.FAR, Kind.OFF))); assertEquals(listOf(2026, 2025), go(Hint(where = Where.NEAR))); assertEquals(listOf(2023), go(Hint(ago = Ago.OLD)))
        assertEquals("강릉", l.first { it.date.year == 2024 }.where()); assertEquals(50, l.first { it.date.year == 2024 }.count); assertEquals("부산", l.first { it.date.year == 2026 }.where()); assertNotNull(l.first { it.places.isEmpty() }) }
}
