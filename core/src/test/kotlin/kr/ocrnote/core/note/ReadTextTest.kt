package kr.ocrnote.core.note

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class ReadTextTest {
    private fun row(text: String, y: Float, x: Float = 10f) = text.mapIndexed { i, c -> PdfBox(c.toString(), x + i * 10, y, x + i * 10 + 10, y + 12) }
    private val page = ReadText(listOf(row("전류는 전압에 비례한다.", 20f), row("저항에 반비례한다.", 40f)))

    @Test fun picksWholeWordsOverLines() {
        val a = page.near(Point(55f, 25f))!! // 전류는 [전]압에
        assertEquals("전압에", page.pick(a, a).text)
        val b = page.near(Point(25f, 45f))!!
        val both = page.pick(b, a)
        assertEquals("전압에 비례한다. 저항에", both.text)
        assertEquals(2, both.boxes.size)
        assertEquals(PaperBox(10f, 40f, 30f, 12f), both.boxes[1])
    }
    @Test fun knowsPictureFromText() { assertTrue(page.on(Point(30f, 26f))); assertFalse(page.on(Point(30f, 200f))); assertNull(ReadText(emptyList()).near(Point(0f, 0f))) }
    @Test fun knowsTheEdgeOfALine() {
        assertFalse(page.on(Point(0f, 26f))); assertTrue(page.beside(Point(0f, 26f))); assertTrue(page.beside(Point(30f, 36f)))
        assertFalse(page.beside(Point(300f, 26f))); assertFalse(page.beside(Point(30f, 200f)))
    }
    @Test fun gapsSplitWordsWithoutSpaces() {
        val t = ReadText(listOf(row("옴의", 0f) + row("법칙", 0f, 40f)))
        assertEquals("옴의", t.pick(Spot(0, 0), Spot(0, 0)).text)
        assertEquals("옴의 법칙", t.pick(Spot(0, 0), Spot(0, 3)).text)
    }
    @Test fun findsIgnoringSpacesAndCase() {
        assertEquals(2, page.find("비례 한다").size)
        assertEquals("전류는 전압에 비례한다.", page.find("전압").single().text)
        assertEquals(1, ReadText(listOf(row("Wh 또는 KWH", 0f))).find("또는 kwh").size)
        assertTrue(page.find("  ").isEmpty())
    }
    @Test fun areaRoundTrip() {
        val l = listOf(PaperBox(1.5f, 2f, 3.25f, 4f), PaperBox(0f, 9f, 1f, 1f))
        assertEquals(l, decodeArea(l.encodeArea())); assertTrue(decodeArea("a,b").isEmpty())
        assertEquals(PaperBox(0f, 2f, 4.75f, 8f), l.around())
    }
    @Test fun picksInsideTheColumnWhereItStarted() {
        val lines = (0..9).map { row("왼쪽 $it 줄", 20f + it * 20) + row("오른쪽 $it 줄", 22f + it * 20, 220f) }
        val t = ReadText(lines).byColumns(400f, 300f)
        assertEquals(20, t.rows.size)
        val a = t.near(Point(12f, 25f))!!
        // 옆 단으로 끌어도 왼쪽 단의 글만 잡힌다
        assertEquals("왼쪽 0 줄 왼쪽 1 줄 왼쪽 2 줄", t.pick(a, t.near(Point(330f, 66f), a)!!).text)
        val b = t.near(Point(222f, 27f))!!
        assertEquals("오른쪽 0 줄 오른쪽 1 줄", t.pick(b, t.near(Point(380f, 47f), b)!!).text)
        assertTrue(t.pick(b, t.near(Point(20f, 47f), b)!!).boxes.all { it.x >= 220f })
        // 단이 없는 쪽은 그대로다
        assertEquals(page.rows, page.byColumns(400f, 300f).rows)
    }
}
