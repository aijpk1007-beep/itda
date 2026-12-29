package kr.itda.core

import java.time.LocalDate
import kotlin.math.abs
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class HeavensTest {
    private val lat = 35.18; private val lon = 129.07
    @Test fun `해는 뜨고 지는 시각에 지평선에 있다`() { for (m in 1..12) { val d = LocalDate.of(2026, m, 15); val (r, s) = sunTimes(d, lat, lon)
        for (t in listOf(r, s)) { val h = heavens(d.atStartOfDay().plusMinutes(t.toLong()), lat, lon); assertTrue(abs(h.sun.alt + .83) < .6, "$d $t ${h.sun}") }
        assertTrue(heavens(d.atStartOfDay().plusMinutes(r.toLong()), lat, lon).sun.x in -.04..0.06); assertTrue(heavens(d.atStartOfDay().plusMinutes(s.toLong()), lat, lon).sun.x in .94..1.04) } }
    @Test fun `달의 모양은 음력과 맞는다`() { for (k in 0..120L) { val d = LocalDate.of(2026, 9, 1).plusDays(k); val day = Lunar.of(d)!!.day; val want = (day - 1) * 360 / 29.53 + 6; val e = heavens(d.atTime(12, 0), lat, lon).phase; val off = abs(((e - want) % 360 + 540) % 360 - 180); assertTrue(off < 22, "$d 음력 $day $e") } }
    @Test fun `보름달은 해가 질 때 뜬다`() { val d = (0..60L).map { LocalDate.of(2026, 11, 1).plusDays(it) }.minBy { abs(heavens(it.atTime(17, 30), lat, lon).phase - 180) }; assertTrue(Lunar.of(d)!!.day in 14..17); val s = sunTimes(d, lat, lon).second; assertTrue(abs(heavens(d.atStartOfDay().plusMinutes(s.toLong()), lat, lon).moon.alt) < 16) }
    @Test fun `동네의 그림은 구 시군 시도 차례로 찾는다`() { val l = readScenes("!설명\nbusan|부산|.64|1|.1,.2,.3,.4,5;.1,.2,.3,.4,6\nhae|부산 해운대구|.68|1\nsuwon|경기 수원시|.7|0|\n")
        assertEquals(listOf("hae", "busan", "suwon", "busan"), listOf("부산 해운대구", "부산 중구", "경기 수원시 장안구", "경기 과천시").map { l.at(it)!!.key }); assertEquals(2, l[0].lights.size); assertTrue(l[1].lights.isEmpty()); assertFalse(l[2].water); assertNull(emptyList<Scene>().at("부산")) }
}
