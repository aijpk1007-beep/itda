package kr.ocrnote.core.note

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BodyTextTest {
    private fun type(start: String, keys: String): Typed = keys.fold(Typed(start, Formatting(), start.length, null)) { s, c ->
        typeBody(s.text, s.format, s.text.substring(0, s.cursor) + c + s.text.substring(s.cursor), s.cursor + 1, s.typing)
    }

    @Test fun `시간을 쓴 줄을 찾는다`() {
        val t = "오늘 할 일\n10:00 - 11:30 배관 점검\n• 14시~15시 30분 회의\n3.5 - 4 무엇\n25:00 - 26:00 안 됨\n9:00 - 8:00 거꾸로"
        val l = timeLines(t)
        assertEquals(listOf(Triple(600, 690, "배관 점검"), Triple(840, 930, "회의")), l.map { Triple(it.start, it.end, it.name) })
        assertEquals("10:00 - 11:30 ", t.substring(l[0].from, l[0].to)); assertEquals("14시~15시 30분 ", t.substring(l[1].from, l[1].to))
    }

    @Test fun `치면서 목록이 되고 엔터로 이어진다`() {
        assertEquals("1. 가\n2. 나\n", type("", "1. 가\n나\n\n").text)
        assertEquals("• 가\n• ", type("", "- 가\n").text); assertEquals("☐ 가", type("", "[]가").text); assertEquals("3.5 볼트", type("", "3.5 볼트").text)
    }

    @Test fun `샵은 제목이 되고 다음 줄은 보통 글이다`() {
        val t = type("", "# 제목\n본문")
        assertEquals("제목\n본문", t.text); assertEquals(TITLE, t.format.at(0)); assertEquals(TITLE, t.format.at(1)); assertEquals(Letter(), t.format.at(3)); assertEquals(Letter(), t.format.at(4))
        val off = markBody(t.text, t.format, 1, "# "); assertEquals(Letter(), off.format.at(0))
        assertEquals("제목\n☐ 본문", markBody(t.text, t.format, 5, "☐ ").text)
    }

    @Test fun `목록이 되어도 앞의 모양은 그대로다`() {
        val f = Formatting().apply(0, 2) { it.copy(bold = true) }
        val t = typeBody("굵게\n-", f, "굵게\n- ", 5, null)
        assertEquals("굵게\n• ", t.text); assertTrue(t.format.at(1).bold); assertTrue(!t.format.at(3).bold)
    }

    @Test fun `넘친 글은 다음 쪽 앞에 붙는다`() {
        val f = Formatting().apply(3, 5) { it.copy(bold = true) }; val g = Formatting().apply(0, 1) { it.copy(italic = true) }
        val s = spillBody("가나\n다라", f, 3, "마", g)
        assertEquals("가나", s.here); assertEquals("다라\n마", s.next); assertTrue(s.nextFormat.at(0).bold); assertTrue(s.nextFormat.at(3).italic); assertTrue(!s.nextFormat.at(2).bold)
    }

    @Test fun `커서가 있는 목록만 고른다`() {
        val t = "1. 가\n2. 나\n글\n☐ 다\n☑ 라"
        assertEquals("1. 가\n2. 나", listAt(t, 2)); assertEquals("[ ] 다\n[x] 라", listAt(t, t.length)); assertEquals("[ ] 다\n[x] 라", listAt(t, 11)); assertEquals("", listAt("글만", 1))
    }
}
