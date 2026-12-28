package kr.ocrnote.core.note

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class ReadTextTest {
    private fun row(text: String, y: Float, x: Float = 10f) = text.mapIndexed { i, c -> PdfBox(c.toString(), x + i * 10, y, x + i * 10 + 10, y + 12) }
    private val page = ReadText(listOf(row("전류는 전압에 비례한다.", 20f), row("저항에 반비례한다.", 40f)))

    @Test fun `올가미로 두른 자리는 네모와 함께 적히고 예전 자리는 그대로 읽힌다`() {
        val loop = (0..400).map { val t = it / 400f * 6.2832f; InkPoint(50 + 40 * kotlin.math.cos(t), 60 + 30 * kotlin.math.sin(t)) }; val box = inkBounds(loop)
        val area = encodeCut(box, loop); assertEquals(1, decodeArea(area).size); assertEquals(box.w, decodeArea(area)[0].w, .02f)
        val back = decodeLoop(area); assertTrue(back.size in 60..125) { "${back.size}" }; assertTrue(area.length < 1700); assertTrue(Lasso(back).contains(50f, 60f)); assertFalse(Lasso(back).contains(12f, 32f))
        assertEquals("1.0,2.0,3.0,4.0", encodeCut(PaperBox(1f, 2f, 3f, 4f))); assertTrue(decodeLoop("1.0,2.0,3.0,4.0").isEmpty()); assertTrue(decodeLoop("1,2,3,4;~5 x 6").isEmpty())
    }
    @Test fun `올가미 안의 글만 읽는다`() {
        val all = PaperBox(0f, 0f, 300f, 60f); val top = listOf(InkPoint(0f, 0f), InkPoint(300f, 0f), InkPoint(300f, 35f), InkPoint(0f, 35f))
        assertEquals("전류는 전압에 비례한다. 저항에 반비례한다.", page.inside(all)); assertEquals("전류는 전압에 비례한다.", page.inside(all, Lasso(top)))
    }
    @Test fun picksWholeWordsOverLines() {
        val a = page.near(Point(55f, 25f))!! // 전류는 [전]압에
        assertEquals("전압에", page.pick(a, a).text)
        val b = page.near(Point(25f, 45f))!!
        val both = page.pick(b, a)
        assertEquals("전압에 비례한다. 저항에", both.text)
        assertEquals(2, both.boxes.size)
        assertEquals(PaperBox(10f, 40f, 30f, 12f), both.boxes[1])
    }
    private val prose = ReadText(listOf(row("저항은 0.17 옴이다. 전류는", 20f), row("절반이 된다. 끝에 가서는", 36f), row("다시 두 배가 된다.", 52f), row("1. 새 문단은 여기다.", 90f), row("둘째 줄이다.", 106f)))
    private fun ReadText.say(p: Pair<Spot, Spot>) = letters(p.first, p.second).text
    @Test fun `낱말과 문장과 문단을 고른다`() {
        val at = prose.near(Point(175f, 26f))!! // 전류는
        assertEquals("전류는", prose.say(prose.words(at))); assertEquals("전류는 절반이 된다.", prose.say(prose.sentence(at)))
        assertEquals("저항은 0.17 옴이다.", prose.say(prose.sentence(Spot(0, 0)))); assertEquals(Spot(0, 0) to Spot(2, 10), prose.paragraph(at))
        assertEquals("1. 새 문단은 여기다.", prose.say(prose.sentence(Spot(3, 4)))); assertEquals(3, prose.paragraph(Spot(4, 0)).first.row)
    }
    @Test fun `글자 하나씩 고르고 칠한 자리에서 양끝을 다시 찾는다`() {
        val t = prose.letters(Spot(0, 1), Spot(1, 1)); assertEquals("항은 0.17 옴이다. 전류는 절반", t.text)
        assertEquals(Spot(0, 1) to Spot(1, 1), prose.ends(t.boxes)); assertEquals(Spot(0, 1) to Spot(1, 1), prose.ends(decodeArea(t.boxes.encodeArea()))); assertNull(prose.ends(listOf(PaperBox(0f, 400f, 30f, 30f)))); assertNull(prose.ends(emptyList()))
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
