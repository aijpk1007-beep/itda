package kr.ocrnote.core.note

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class LassoLooseTest {
    private val box = Lasso(listOf(InkPoint(0f, 0f), InkPoint(100f, 0f), InkPoint(100f, 100f), InkPoint(0f, 100f)))
    private fun line(vararg x: Float) = InkPoints(x.map { InkPoint(it, 50f) })
    @Test fun `일부만 걸린 획은 켰을 때만 고른다`() {
        val out = line(90f, 200f, 300f); assertFalse(box.selects(out)); assertTrue(box.touches(out))
        // 점은 모두 밖이어도 지나간 줄이 걸린다
        val through = line(-50f, 150f); assertFalse(box.selects(through)); assertTrue(box.touches(through))
        assertFalse(box.touches(line(110f, 200f)))
    }
    @Test fun `일부만 걸린 상자`() {
        assertTrue(box.touches(PaperBox(90f, 90f, 200f, 200f))); assertTrue(box.touches(PaperBox(-50f, 40f, 300f, 10f))); assertTrue(box.touches(PaperBox(-50f, -50f, 300f, 300f)))
        assertFalse(box.touches(PaperBox(101f, 0f, 10f, 10f)))
    }
    @Test fun `들여쓴 문단은 좁게 접히고 다시 읽어도 같다`() {
        val text = "가".repeat(10); val plain = Formatting().apply(0, 10) { it.copy(bold = true) }; val deep = plain.apply(0, 10) { it.copy(indent = 2) }
        assertEquals(28f, plain.height(text, 200f), .1f); assertEquals(56f, deep.height(text, 200f), .1f)
        assertEquals(deep, Formatting.read(deep.encode(), 10)); assertFalse(plain.encode()!!.endsWith(",0"))
    }
}
