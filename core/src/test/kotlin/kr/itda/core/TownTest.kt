package kr.itda.core

import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** 앱에 든 동네 목록에서 찾기 */
class TownTest {
    private val all = readTowns(File("../app/src/main/res/raw/dongs.txt").readText())
    private fun first(w: String) = all.find(w).first().full
    @Test fun `목록이 온전하다`() { assertEquals(3559, all.count { it.name.isNotEmpty() }); assertEquals(256, all.count { it.name.isEmpty() }); assertTrue(all.all { it.lat in 33.0..38.7 && it.lon in 124.5..132.0 }); assertTrue(all.none { "특별" in it.full || "광역" in it.full }) }
    @Test fun `물금읍`() { val p = all.find("물금읍").single(); assertEquals("경남 양산시 물금읍", p.full); assertEquals("양산시 물금읍", p.short); assertTrue(apart(p.lat, p.lon, 35.31, 129.0) < 3)
        for (w in listOf("물금", "양산 물금", "경상남도 양산시 물금읍", " 양산시  물금읍 ")) assertEquals(p, all.find(w).single(), w) }
    @Test fun `시군구와 번호 붙은 동`() { assertEquals("경남 양산시", first("양산")); assertEquals("부산 해운대구", first("해운대구")); assertTrue(all.find("우동").any { it.full == "부산 해운대구 우1동" }); assertTrue(all.find("부산").take(16).all { it.name.isEmpty() }); assertEquals("세종", first("세종"))
        assertTrue(all.find("광주 동구").any { it.full == "전남광주 동구" }); assertTrue(all.find("부산시 중구").any { it.full == "부산 중구" }); assertTrue(all.find("영도").first().full == "부산 영도구"); assertTrue(all.find("없는곳").isEmpty() && all.find(" ").isEmpty()) }
}
