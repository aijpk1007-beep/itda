package kr.itda.core

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue

class ZonesTest {
    private fun at(area: String) = Scene("x", area, .6f, false, emptyList())
    @Test fun `광주와 전남을 나누고 묶는다`() {
        assertEquals("광주", at("전남광주 북구").zone(false)); assertEquals("전남", at("전남광주 여수시").zone(false)); assertEquals("전남광주", at("전남광주 북구").zone(true)); assertEquals("부산", at("부산 북구").zone(false)); assertEquals("세종", at("세종").zone(false)); assertEquals("", at("세종").town)
        assertTrue(at("전남광주 북구").within("광주")); assertFalse(at("전남광주 북구").within("전남")); assertTrue(at("전남광주 북구").within(JOINED)); assertFalse(at("부산 북구").within("광주")); assertFalse(at("부산 북구").within(null))
        assertEquals(JOINED, rezone("광주", true)); assertEquals("전남", rezone(JOINED, false)); assertEquals("부산", rezone("부산", true)); assertEquals("시·군", townWord("전남")); assertEquals("구·군", townWord("광주")) }
}
