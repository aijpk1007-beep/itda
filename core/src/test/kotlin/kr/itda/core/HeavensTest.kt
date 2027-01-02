package kr.itda.core

import java.time.LocalDate
import kotlin.math.abs
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class HeavensTest {
    private val lat = 35.18; private val lon = 129.07
    @Test fun `이름표는 와 있을 때와 가까이와 지나갈 때가 다르다`() { val x = Scene("g", "부산 수영구", .6f, true, emptyList(), 35.15, 129.12, name = "광안리해수욕장")
        fun at(km: Double) = x.label(35.15 + km / 111.2 to 129.12).toString()
        assertEquals("광안리해수욕장", at(0.0)); assertEquals("광안리해수욕장", at(.28)); assertEquals("광안리해수욕장 600m", at(.6)); assertEquals("광안리해수욕장 1.0km", at(.97)); assertEquals("광안리해수욕장 1.2km", at(1.2)); assertEquals("수영구 명소 · 광안리해수욕장", at(3.0))
        assertEquals("수영구 명소 · 광안리해수욕장", x.label(null).toString()); assertEquals("세종 명소 · 광안리해수욕장", x.copy(area = "세종").label(null).toString()) }
    @Test fun `해는 뜨고 지는 시각에 지평선에 있다`() { for (m in 1..12) { val d = LocalDate.of(2026, m, 15); val (r, s) = sunTimes(d, lat, lon)
        for (t in listOf(r, s)) { val h = heavens(d.atStartOfDay().plusMinutes(t.toLong()), lat, lon); assertTrue(abs(h.sun.alt + .83) < .6, "$d $t ${h.sun}") }
        assertTrue(heavens(d.atStartOfDay().plusMinutes(r.toLong()), lat, lon).sun.x in -.04..0.06); assertTrue(heavens(d.atStartOfDay().plusMinutes(s.toLong()), lat, lon).sun.x in .94..1.04) } }
    @Test fun `달의 모양은 음력과 맞는다`() { for (k in 0..120L) { val d = LocalDate.of(2026, 9, 1).plusDays(k); val day = Lunar.of(d)!!.day; val want = (day - 1) * 360 / 29.53 + 6; val e = heavens(d.atTime(12, 0), lat, lon).phase; val off = abs(((e - want) % 360 + 540) % 360 - 180); assertTrue(off < 22, "$d 음력 $day $e") } }
    @Test fun `보름달은 해가 질 때 뜬다`() { val d = (0..60L).map { LocalDate.of(2026, 11, 1).plusDays(it) }.minBy { abs(heavens(it.atTime(17, 30), lat, lon).phase - 180) }; assertTrue(Lunar.of(d)!!.day in 14..17); val s = sunTimes(d, lat, lon).second; assertTrue(abs(heavens(d.atStartOfDay().plusMinutes(s.toLong()), lat, lon).moon.alt) < 16) }
    @Test fun `동네의 그림은 구 시군 시도 차례로 찾는다`() { val l = readScenes("!설명\nbusan|부산|.64|1|.1,.2,.3,.4,5;.1,.2,.3,.4,6\nhae|부산 해운대구|.68|1\nsuwon|경기 수원시|.7|0|\n")
        assertEquals(listOf("hae", "busan", "suwon", "busan"), listOf("부산 해운대구", "부산 중구", "경기 수원시 장안구", "경기 과천시").map { l.at(it)!!.key }); assertEquals(2, l[0].lights.size); assertTrue(l[1].lights.isEmpty()); assertFalse(l[2].water); assertNull(emptyList<Scene>().at("부산")) }
    @Test fun `명소 가까이에서는 그 그림이 나온다`() { val l = readScenes("busan|부산|.64|1\na|부산 북구|.6|1||35.21,129.0\nb|부산 북구|.6|0||35.21,129.036\nc|부산 남구|.6|1||35.1,129.1,8")
        fun at(area: String, lat: Double, lon: Double, was: String? = null) = l.near(area, lat, lon, was)!!.key
        assertEquals("b", at("부산 북구", 35.212, 129.034)); assertEquals("a", at("부산 북구", 35.212, 129.005)); assertEquals("a", at("부산 북구", 35.26, 129.024)); assertEquals("busan", at("부산 중구", 35.2, 129.2))
        // 옆 구라도 바로 곁이면 나오고, 멀면 안 나온다. 넓게 잡은 명소는 멀리서도 나온다
        assertEquals("b", at("부산 동래구", 35.212, 129.04)); assertEquals("busan", at("부산 동래구", 35.212, 129.055)); assertEquals("c", at("부산 남구", 35.05, 129.1))
        // 두 명소의 가운데에서는 보던 그림을 지킨다
        assertEquals("a", at("부산 북구", 35.21, 129.0195, "a")); assertEquals("b", at("부산 북구", 35.21, 129.0195, "b")); assertEquals("b", at("부산 북구", 35.21, 129.03, "a")) }
    private val lands = readTerrains(java.io.File("../app/src/main/res/raw/ground.bin").readBytes())
    @Test fun `땅 모양을 자리로 찾는다`() { fun at(a: Double, o: Double) = lands.at(a, o)
        assertEquals(Terrain.CITY, at(35.158, 129.059)); assertEquals(Terrain.RIVER, at(35.208, 128.995)); assertEquals(Terrain.MOUNT, at(35.27, 129.05)); assertEquals(Terrain.SEA, at(35.153, 129.119)); assertEquals(Terrain.RIVER, at(37.52, 126.995)); assertEquals(Terrain.FIELD, at(35.80, 126.80)); assertEquals(Terrain.MOUNT, at(33.36, 126.53)); assertNull(at(36.0, 131.9)); assertNull(at(0.0, 0.0)) }
    @Test fun `공용 그림은 땅 모양에 맞고 같은 자리에서는 같다`() {
        fun of(k: String) = Scene(k, "공용", .64f, false, emptyList())
        val l = listOf("busan", "z_city1", "z_city2", "z_city3", "z_river1", "z_field1").map(::of)
        assertEquals("z_river1", l.common(Terrain.RIVER, 35.2, 129.0)!!.key); assertEquals("z_river1", l.common(Terrain.LAKE, 35.2, 129.0)!!.key); assertNull(l.common(Terrain.SEA, 35.2, 129.0)); assertNull(listOf(of("busan")).common(Terrain.CITY, 35.2, 129.0))
        assertEquals(l.common(Terrain.CITY, 35.201, 129.001)!!.key, l.common(Terrain.CITY, 35.209, 129.009)!!.key); assertEquals(3, (0..5).map { l.common(Terrain.CITY, 35.2, 129.01 + it * .02)!!.key }.distinct().size)
        assertEquals("z_city2", l.common(Terrain.CITY, 35.2, 129.0) { it.key == "z_city2" }!!.key); assertEquals("수영구", of("z_city1").copy(area = "부산 수영구").label(35.1 to 129.1).toString()); assertEquals("수영구 광안동", of("z_city1").copy(area = "부산 수영구").label(null, "수영구 광안동").toString())
        // 바다는 그 바다의 그림과 함께 쓰는 바다 그림이 번갈아 나온다. 지역 그림이 없으면 함께 쓰는 것만
        val m = listOf("z_sea1", "z_east1", "z_west1", "z_city1", "z_field1").map(::of)
        fun kinds(k: Terrain) = (0..9).map { m.common(k, 35.2, 129.01 + it * .02)!!.key }.toSet()
        assertEquals(setOf("z_sea1", "z_east1"), kinds(Terrain.EAST)); assertEquals(setOf("z_sea1"), kinds(Terrain.SOUTH)); assertEquals(setOf("z_city1"), kinds(Terrain.METRO)); assertEquals(setOf("z_field1"), kinds(Terrain.JEJU)) }
    @Test fun `번화가와 동네, 세 바다와 제주를 나눈다`() { val t = readTerrains(java.io.File("../app/src/main/res/raw/ground.bin").readBytes()); fun of(la: Double, lo: Double, rural: Boolean = false) = t.look(la, lo, rural)
        for ((a, b) in listOf(37.498 to 127.028, 35.158 to 129.059, 35.169 to 129.130)) assertEquals(Terrain.METRO, of(a, b)); assertEquals(Terrain.METRO, of(35.309, 129.008, true)); assertEquals(Terrain.CITY, of(36.565, 128.731))
        assertEquals(Terrain.EAST, of(35.153, 129.119)); assertEquals(Terrain.EAST, of(38.19, 128.605)); assertEquals(Terrain.WEST, of(36.50, 126.33)); assertEquals(Terrain.SOUTH, of(34.83, 128.43)); assertEquals(Terrain.JEJU, of(33.45, 126.90)); assertEquals(Terrain.RIVER, of(35.208, 128.995)); assertNull(of(0.0, 0.0)) }
    @Test fun `이름표에는 구와 동이 나온다`() { val x = Scene("gwangan", "부산 수영구", .6f, true, emptyList(), 35.1457, 129.1292, name = "광안대교"); assertEquals("수영구 광안동 광안대교", x.label(35.1457 to 129.1292, "수영구 광안동").toString()); assertEquals("수영구 광안동 광안대교 600m", x.label(35.1511 to 129.1292, "수영구 광안동").toString()); assertEquals("수영구 명소 · 광안대교", x.label(null, "수영구 광안동").toString())
        assertEquals("부산진구 부전동", Town("부산 부산진구", "부전2동", 35.1, 129.0).spot); assertEquals("분당구 금곡동", Town("경기 성남시분당구", "금곡동", 37.3, 127.1).spot); assertEquals("양산시 물금읍", Town("경남 양산시", "물금읍", 35.3, 129.0).spot); assertTrue(Town("경남 양산시", "물금읍", 35.3, 129.0).rural) }
    @Test fun `공용 그림이 있으면 명소는 1점2km 안에서만 나온다`() { val l = readScenes("busan|부산|.64|1\na|부산 북구|.6|1||35.21,129.0"); assertEquals("a", l.beside("부산 북구", 35.23, 129.0)!!.key); assertNull(l.beside("부산 북구", 35.23, 129.0, most = 1.2)); assertEquals("a", l.beside("부산 북구", 35.22, 129.0, most = 1.2)!!.key) }
}
