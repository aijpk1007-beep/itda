package kr.itda.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LinkTest {
    private fun urls(t: String) = Links.find(t).map { it.url }

    @Test fun `글에서 주소만 찾는다`() {
        assertEquals(listOf("https://bus.example.com/route"), urls("시외버스 노선조회\nhttps://bus.example.com/route\n다음 줄"))
        assertEquals(listOf("https://www.example.com"), urls("www.example.com 보기"))
        assertEquals(listOf("http://a.example.com/x?y=1&z=2#k", "https://b.example.com"), urls("둘: http://a.example.com/x?y=1&z=2#k, https://b.example.com."))
        assertEquals(listOf("https://wiki.example.com/w/부산역"), urls("https://wiki.example.com/w/부산역 근처"))
        assertEquals(listOf("https://example.com:8080/a"), urls("HTTPS://example.com:8080/a"))
        assertEquals(emptyList<String>(), urls("주소 없음 3.5mm a.b me@www.example.com https:// https://한글"))
    }

    @Test fun `뒤에 붙은 조사와 문장부호는 주소가 아니다`() {
        assertEquals(listOf("https://example.com"), urls("https://example.com에서 봤다"))
        assertEquals(listOf("https://example.com/abc"), urls("https://example.com/abc로 들어가기"))
        assertEquals(listOf("https://example.com/a"), urls("(https://example.com/a)"))
        assertEquals(listOf("https://example.com/a_(b)"), urls("(https://example.com/a_(b))"))
        assertEquals(listOf("https://example.com/a"), urls("정말 https://example.com/a?!"))
        val t = "가 https://example.com/a. 나"; val s = Links.find(t).single(); assertEquals("https://example.com/a", t.substring(s.from, s.to))
        assertEquals(s, Links.at(t, s.from)); assertEquals(s, Links.at(t, s.to - 1)); assertNull(Links.at(t, s.to)); assertNull(Links.at(t, 0))
    }

    @Test fun `붙인 글을 제목과 주소로 나눈다`() {
        assertEquals("시외버스 노선조회" to "https://bus.example.com/route", Links.split("시외버스 노선조회 - https://bus.example.com/route"))
        assertEquals("시외버스 노선조회" to "https://bus.example.com/route", Links.split("시외버스 노선조회\nhttps://bus.example.com/route"))
        assertEquals("돼지국밥" to "https://m.example.com/x", Links.split("[지도 앱]\n돼지국밥\n부산 어디\nhttps://m.example.com/x"))
        assertEquals("공유한 제목" to "https://a.example.com/x", Links.split("https://a.example.com/x", "공유한 제목"))
        assertEquals("example.com" to "https://www.example.com/x", Links.split("www.example.com/x"))
        assertEquals("표 예매" to "https://rail.example.com/ticket", Links.split("표 예매 rail.example.com/ticket"))
        assertNull(Links.split("그냥 적은 글")); assertNull(Links.split("")); assertNull(Links.split("12.5도"))
    }

    @Test fun `노트에서 담을 때 가까운 글이 제목이다`() {
        fun near(t: String) = Links.near(t, Links.find(t).first())
        assertEquals("시외버스 노선조회", near("표는 미리\n시외버스 노선조회\nhttps://bus.example.com/route"))
        assertEquals("표 예매", near("☐ 표 예매: https://rail.example.com")); assertEquals("표 예매", near("https://rail.example.com 표 예매"))
        assertEquals("rail.example.com", near("https://www.rail.example.com/a"))
        assertEquals("rail.example.com", near("https://b.example.com\nhttps://rail.example.com".let { it.substringAfter('\n') }))
    }

    @Test fun `여는 주소는 웹 주소뿐이고 같은 주소를 알아본다`() {
        assertTrue(Links.allowed("https://example.com")); assertTrue(Links.allowed("http://example.com"))
        listOf("intent://x", "file:///a", "javascript:alert(1)", "content://a", "tel:1", null).forEach { assertFalse(Links.allowed(it)) }
        assertEquals(Links.key("http://www.Example.com/A/"), Links.key("https://example.com/A")); assertTrue(Links.key("https://example.com/a") != Links.key("https://example.com/A"))
        assertEquals("blog.example.com", Links.host("https://m.blog.example.com:80/a?b"))
    }

    @Test fun `즐겨찾기가 먼저이고 새것이 위다`() {
        val l = listOf(Link("a", "ㄱ", "https://a.example.com", made = 1), Link("b", "ㄴ", "https://b.example.com", star = true, made = 2), Link("c", "ㄷ", "https://c.example.com", made = 3))
        assertEquals(listOf("b", "c", "a"), Links.sorted(l).map { it.id })
        val t = Tie.of(l[0]).copy(id = "t"); assertEquals("a", t.linkId); assertNull(t.memoId); assertFalse(t.photo)
    }
}
