package kr.itda.core

import java.io.File
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class BoundsTest {
    private val b = readBounds(File("../app/src/main/res/raw/bounds.bin").readBytes())
    @Test fun `시도와 시군구의 이름과 자리가 모두 있다`() { assertEquals(setOf("서울", "부산", "대구", "인천", "광주", "대전", "울산", "세종", "경기", "강원", "충북", "충남", "전북", "전남", "경북", "경남", "제주"), b.places.filter { it.zone }.map { it.name }.toSet())
        assertEquals(229, b.places.count { !it.zone }); val hae = b.places.single { it.name == "해운대구" }; assertEquals(35.2, hae.lat, .05); assertEquals(129.15, hae.lon, .05); assertTrue(b.places.all { it.room > 0 }) }
    @Test fun `선은 우리나라 안에 있고 광주의 둘레는 따로 안다`() { assertTrue(b.edges.all { it.west > 124 && it.east < 132 && it.south > 33 && it.north < 38.8 }); val g = b.edges.filter { !it.zone && !it.inner }; assertTrue(g.isNotEmpty() && g.all { it.west > 126.5 && it.east < 127.1 && it.south > 34.9 && it.north < 35.4 }); assertTrue(g[0].wide(false)); assertFalse(g[0].wide(true)) }
}
