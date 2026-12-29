package kr.itda.core

import java.time.LocalDate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** 특보와 중기예보 읽기 */
class AlertTest {
    private val day = LocalDate.of(2026, 12, 29); private val now = day.atTime(14, 0)
    private fun row(up: String, zone: String, kind: String, level: String, cmd: String = "발표", from: String = "202612290600", id: String = "L1080500") = "L1080000, $up      , $id, $zone     , 202612281600, $from, $kind  , $level    , $cmd  , "
    private val text = "#START7777\n# REG_UP, REG_UP_KO, REG_ID, REG_KO, TM_FC, TM_EF, WRN, LVL, CMD, ED_TM\n" + listOf(row("경상남도", "양산", "한파", "주의"), row("경상남도", "양산", "건조", "경보"), row("경상남도", "창원", "강풍", "주의"), row("경상남도", "양산", "강풍", "예비", from = "202612302359"), row("경상남도", "양산", "대설", "주의", "해제"),
        row("부산광역시", "부산동부", "강풍", "주의", from = "202612292100"), row("부산광역시", "부산서부", "강풍", "주의", from = "202612292100"), row("강원도", "고성평지", "대설", "경보"), row("경상남도", "남해동부먼바다", "풍랑", "주의", id = "S1320000"), row("경기도", "광주", "한파", "경보")).joinToString("\n") + "\n#7777END"
    private fun at(a: String) = Kma.alerts(text).at(a)
    @Test fun `우리 동네 특보만 센 것부터`() { val l = at("경남 양산시"); assertEquals(listOf("건조경보", "한파주의보", "강풍 예비특보"), l.map { it.title }); assertTrue(l.all { it.zone.isEmpty() }); assertNull(l[0].since(now)); assertEquals("내일 밤", l[2].since(now)) }
    @Test fun `나뉜 곳은 구역 이름을 적는다`() { val a = at("부산 해운대구").single(); assertEquals("부산동부, 부산서부", a.zone); assertEquals("오늘 21:00부터", a.since(now)) }
    @Test fun `이름이 같은 다른 곳과 섞이지 않는다`() { assertTrue(at("경남 고성군").isEmpty()); assertEquals("고성평지", at("강원 고성군").single().zone); assertTrue(at("전남광주 동구").isEmpty()); assertEquals("한파경보", at("경기 광주시").single().title); assertTrue(at("울산 남구").isEmpty()) }
    @Test fun `빈칸으로 나뉘어 와도 숫자로 와도 읽는다`() { val l = Kma.alerts(" L1080000 경상남도 L1080500 양산 202612281600 202612290600 C 2 1").at("경남 양산시"); assertEquals("한파주의보", l.single().title); assertTrue(Kma.alerts("#START7777\n#7777END").isEmpty()) }

    @Test fun `중기예보를 날마다 묶는다`() { val b = day.atTime(6, 0)
        val h = """{"response":{"body":{"items":{"item":[{"regId":"11H20102","taMin4":-3,"taMin4Low":1,"taMax4":7,"taMax4High":2,"taMin5":-1,"taMax5":9,"taMin10":0,"taMax10":8}]}}}}"""
        val s = """{"item":[{"regId":"11H20000","rnSt4Am":10,"rnSt4Pm":60,"wf4Am":"맑음","wf4Pm":"흐리고 비","rnSt5Am":0,"rnSt5Pm":20,"wf5Am":"맑음","wf5Pm":"구름많음","rnSt10":30,"wf10":"흐리고 비/눈"}]}"""
        val l = Kma.far(h, s, b)!!; assertEquals(listOf(4L, 5L, 10L).map { day.plusDays(it) }, l.map { it.day }); assertEquals(-3.0, l[0].low); assertEquals(7.0, l[0].high); assertEquals(1, l[0].sky!!.fall); assertEquals(60, l[0].sky!!.chance); assertEquals(3, l[1].sky!!.sky); assertEquals(2, l[2].sky!!.fall)
        assertEquals(l, unpackFar(l.packFar())); assertNull(Kma.far("""{"resultCode":"03"}""", null, b)); assertNull(Kma.far(h, null, b)!![0].sky) }
    @Test fun `발표 시각과 넓은 구역`() { assertEquals(day.atTime(6, 0), Kma.farBase(now)); assertEquals(day.minusDays(1).atTime(18, 0), Kma.farBase(day.atTime(6, 20))); assertEquals(day.atTime(18, 0), Kma.farBase(day.atTime(18, 45)))
        assertEquals("11H20000", Kma.farLand("11H20102")); assertEquals("11B00000", Kma.farLand("11B10101")); assertEquals("11D20000", Kma.farLand("11D20501")); assertEquals("11F10000", Kma.farLand("21F10501")); assertNull(Kma.farLand("")) }
    @Test fun `지점 정보에서 예보구역을 읽는다`() { assertEquals("11H20201", Kma.stations(" 159 129.03 35.10 26110124 69.60 70.60 1.60 17.80 0.70 159 부산 Busan 11H20201 2611010100 2301 부산광역시 중구 대청동1가").single().zone) }
}
