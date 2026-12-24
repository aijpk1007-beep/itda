package kr.ocrnote.core.note

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class CoverShotTest {
    @Test fun `글로 적었다가 그대로 읽는다`() {
        val s = CoverShot("photo:note-images/a", CoverShape.CIRCLE, .25f, .75f, 1.5f, 0xFF8FB0D6.toInt())
        assertEquals("photo:note-images/a|c,0.25,0.75,1.5,ff8fb0d6", s.encode()); assertEquals(s, CoverShot.parse(s.encode())); assertEquals("note-images/a", s.path)
        // 색을 고르지 않은 것과 예전 표지
        assertEquals(CoverShot("photo:a"), CoverShot.parse("photo:a")); assertEquals(CoverShot("photo:a"), CoverShot.parse(CoverShot("photo:a").encode()))
        assertNull(CoverShot.parse("none")); assertNull(CoverShot.parse("plain!"))
        val uri = CoverShot.parse("pending:content://a/b%7C1,2|s,0.5,0.5,1.0,-")!!
        assertEquals("pending:content://a/b%7C1,2", uri.source); assertNull(uri.path)
    }
    @Test fun `틀을 늘 다 덮는다`() {
        val s = CoverShot("photo:a")
        assertEquals(PaperBox(-50f, 0f, 200f, 100f), s.place(100f, 100f, 400f, 200f))
        for (x in listOf(0f, .3f, 1f)) for (z in listOf(1f, 2.4f)) s.copy(x = x, y = x, zoom = z).place(77f, 100f, 400f, 200f).let { b ->
            assertTrue(b.x <= 0 && b.y <= 0 && b.x + b.w >= 76.9f && b.y + b.h >= 99.9f)
        }
    }
    @Test fun `사진은 손을 따라가고 가장자리에서 멈춘다`() {
        val s = CoverShot("photo:a", zoom = 2f); fun at(s: CoverShot) = s.place(100f, 100f, 400f, 200f)
        val a = at(s); val b = at(s.moved(12f, -7f, 1f, 100f, 100f, 400f, 200f))
        assertEquals(a.x + 12, b.x, .05f); assertEquals(a.y - 7, b.y, .05f)
        val far = s.moved(9000f, 0f, 1f, 100f, 100f, 400f, 200f); assertEquals(0f, at(far).x, .01f)
        // 넘어간 만큼이 쌓이지 않는다
        assertEquals(-10f, at(far.moved(-10f, 0f, 1f, 100f, 100f, 400f, 200f)).x, .05f)
        assertEquals(CoverShot.MAX, s.moved(0f, 0f, 99f, 100f, 100f, 400f, 200f).zoom); assertEquals(1f, s.moved(0f, 0f, .01f, 100f, 100f, 400f, 200f).zoom)
    }
    @Test fun `줄 색은 사진에서 온다`() {
        val c = CoverShot.accent(IntArray(100) { if (it < 40) 0xFF2050C0.toInt() else if (it < 50) 0xFFC02020.toInt() else -1 })
        assertTrue((c and 255) > (c shr 16 and 255)); assertEquals(0xFF9AA0AA.toInt(), CoverShot.accent(IntArray(50) { 0xFF777777.toInt() }))
    }
}
