package kr.ocrnote.core.note

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import kotlin.math.hypot

class TiltTest {
    @Test fun `옆 막대는 한쪽으로만 바뀌고 맞은편은 그 자리다`() {
        val t = Tilt(PaperBox(50f, 50f, 100f, 60f)); val r = t.stretch(1, 40f, 9f, 500f, 700f); assertEquals(140f, r.box.w, .01f); assertEquals(60f, r.box.h, .01f); assertEquals(50f, r.box.x, .01f)
        assertEquals(450f, t.stretch(1, 9999f, 0f, 500f, 700f).box.w, .01f); assertEquals(12f, t.stretch(3, 9999f, 0f, 500f, 700f).box.w, .01f)
        val a = t.copy(angle = 90f); val b = a.stretch(1, 0f, 40f, 500f, 700f); assertEquals(140f, b.box.w, .01f); assertEquals(a.sides()[3].y, b.sides()[3].y, .01f)
        val n = r.natural(100f / 60f); assertEquals(100f / 60f, n.box.w / n.box.h, .001f); assertEquals(r.center.x, n.center.x, .01f)
    }
    private val box = PaperBox(100f, 200f, 120f, 60f)
    private fun near(a: InkPoint, b: InkPoint) = assertTrue(hypot(a.x - b.x, a.y - b.y) < .1f, "$a $b")

    @Test fun `30도와 45도에서 걸리고 90도에서 더 넓게 걸린다`() {
        assertEquals(Notch(45f, true), notch(43f)); assertEquals(Notch(30f, true), notch(33.4f)); assertEquals(Notch(37f), notch(37.2f))
        assertEquals(Notch(90f, true, true), notch(95.5f)); assertEquals(Notch(0f, true, true), notch(355f)); assertEquals(Notch(0f, true, true), notch(720f)); assertEquals(Notch(180f, true, true), notch(-178f))
        assertEquals(Notch(0f, true, true), notch(359.8f)); assertEquals(Notch(353f), notch(353.2f)); assertEquals(Notch(315f, true), notch(-45f))
    }

    @Test fun `돌려도 가운데는 그대로이고 누른 곳을 가려낸다`() {
        val t = Tilt(box, 90f)
        assertEquals(InkPoint(160f, 230f), t.center); near(InkPoint(190f, 170f), t.corners()[0])
        assertEquals(130f, t.frame.x, .1f); assertEquals(170f, t.frame.y, .1f); assertEquals(60f, t.frame.w, .1f); assertEquals(120f, t.frame.h, .1f)
        assertTrue(t.contains(InkPoint(160f, 175f))); assertFalse(t.contains(InkPoint(105f, 230f))); near(InkPoint(110f, 210f), t.local(t.out(InkPoint(110f, 210f))))
        assertEquals(box, Tilt(box).frame)
    }

    @Test fun `크기를 바꿔도 맞은편 모서리가 움직이지 않는다`() {
        for (angle in listOf(0f, 37f, 90f, 200f)) for (corner in 0..3) {
            val t = Tilt(box, angle); val hold = t.corners()[(corner + 2) % 4]; val at = t.corners()[corner]
            val next = t.resize(corner, (at.x - hold.x) * .5f, (at.y - hold.y) * .5f, 595f, 842f)
            near(hold, next.corners()[(corner + 2) % 4]); assertEquals(180f, next.box.w, .1f); assertEquals(angle, next.angle)
            val huge = t.resize(corner, (at.x - hold.x) * 90, (at.y - hold.y) * 90, 595f, 842f).frame
            assertTrue(huge.x > -1 && huge.y > -1 && huge.x + huge.w < 596 && huge.y + huge.h < 843, "$angle $corner $huge")
        }
    }

    @Test fun `손잡이는 쪽 안에 있다`() {
        val scale = PageScale(1f)
        assertEquals(InkPoint(160f, 294f), Tilt(box).knob(34f, 595f, 842f)); assertEquals(TURN, Tilt(box).grip(InkPoint(160f, 296f), scale, 1f, 595f, 842f))
        val low = Tilt(PaperBox(100f, 770f, 120f, 60f)); assertEquals(736f, low.knob(34f, 595f, 842f).y)
        assertEquals(796f, Tilt(PaperBox(0f, 0f, 595f, 830f)).knob(34f, 595f, 842f).y)
        assertEquals(2, Tilt(box, 90f).grip(InkPoint(128f, 292f), scale, 1f, 595f, 842f)); assertEquals(-1, Tilt(box).grip(InkPoint(160f, 230f), scale, 1f, 595f, 842f)); assertNull(Tilt(box).grip(InkPoint(300f, 230f), scale, 1f, 595f, 842f))
    }

    @Test fun `두 손가락과 자르기`() {
        val t = Tilt(box, 10f).pinch(2f, notch(44f), 5f, -5f, 595f, 842f)
        assertEquals(45f, t.angle); assertEquals(240f, t.box.w, .1f); near(InkPoint(165f, 225f), t.center)
        val cut = Tilt(box, 90f).keep(PaperBox(100f, 200f, 60f, 60f)); near(InkPoint(160f, 200f), cut.center); assertEquals(60f, cut.box.w)
        assertEquals(PaperBox(100f, 200f, 60f, 60f), Tilt(box).keep(PaperBox(100f, 200f, 60f, 60f)).box)
        near(InkPoint(595f, 230f), Tilt(box, 30f).move(900f, 0f, 595f, 842f).center)
    }
}
