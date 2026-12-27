package kr.itda.core

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class IeumTest {
    private val size: Sizes = { t -> if (t.kind == ThingKind.GROUP) 90f to 24f else 205f to 58f }
    private fun t(id: String, k: ThingKind = ThingKind.TEXT) = Thing(id, k, "글 $id")
    private val view = Room(0f, 0f, 1000f, 700f)
    private fun things(vararg l: Thing) = l.associateBy { it.id }

    /** 일정 하나에 문서와 할 일, 묶음에는 메모 셋 */
    private val all = things(t("e", ThingKind.EVENT), t("p", ThingKind.PAGE), t("d", ThingKind.TODO), t("g", ThingKind.GROUP), t("a", ThingKind.MEMO), t("b", ThingKind.MEMO), t("c", ThingKind.MEMO), t("x"))
    private val pan = Pan("판 1", mapOf("e" to Pt(0f, 0f), "p" to Pt(300f, 0f), "d" to Pt(300f, 100f), "a" to Pt(0f, 300f), "b" to Pt(0f, 400f), "c" to Pt(0f, 500f), "x" to Pt(700f, 500f)), listOf("e" to "p", "e" to "d", "e" to "g", "b" to "p"), mapOf("g" to listOf("a", "b", "c")))
    private val desk = IeumDesk(all, size)

    @Test fun `적었다가 읽으면 그대로다`() {
        val k = desk.sketch(pan)!!
        val i = Ieum("i", "점검", all + ("ink" to Thing("ink", ThingKind.INK, ink = listOf(listOf(1f, 2f, 3.5f, 4f)))) + ("w" to Thing("w", ThingKind.WEB, "탭\t과\n줄\\바꿈", "https://example.com/a?b=1", from = "example.com", ratio = 1.5f)),
            listOf(pan.copy(spots = pan.spots + ("ink" to Pt(9f, 9f)) + ("w" to Pt(-20.5f, 7f)), mids = listOf("e")), Pan("판 2")), MindMap(k.tree, k.cross, false, setOf("x"), setOf("g"), setOf("a")), true, 5L, 1L, 2L)
        assertEquals(i, Ieum.read("i", "점검", i.body(), true, 5L, 1L, 2L))
        // 모르는 줄과 망가진 줄이 있어도 나머지는 읽는다
        assertEquals(i, Ieum.read("i", "점검", "zz\t새것\n" + i.body() + "s\te\t없음\t\nt\tq\tNEW\n", true, 5L, 1L, 2L))
        assertEquals(Ieum("i", "빈"), Ieum.read("i", "빈", ""))
    }

    @Test fun `카드 위에 놓으면 이어지고 다시 이으면 풀린다`() {
        val d = IeumDesk(all, size); val one = d.put(Pan("판 1"), listOf("e"), null, view).pan; val at = d.room(one, "e")!!.mid
        val two = d.put(one, listOf("p"), at, view); assertEquals("e", two.tied); assertEquals(listOf("e" to "p"), two.pan.lines); assertTrue(!d.room(two.pan, "p")!!.near(d.room(two.pan, "e")!!, 0f))
        assertEquals(emptyList<Any>(), two.pan.line("p", "e").lines); assertEquals(two.pan, two.pan.line("p", "p"))
        // 이미 있는 것은 또 놓지 않는다
        assertEquals(emptyList<Any>(), d.put(two.pan, listOf("p"), null, view).placed)
        // 빈자리에 놓으면 겹치지 않는다
        var p = two.pan; listOf("d", "a", "b", "c", "x").forEach { p = d.put(p, listOf(it), null, view).pan }; val rooms = p.spots.keys.map { d.room(p, it)!! }
        for (i in rooms.indices) for (j in 0 until i) assertTrue(!rooms[i].near(rooms[j], 0f), "$i $j")
    }

    @Test fun `여러 개를 묶어 놓고 묶음에 넣는다`() {
        val a = desk.put(Pan("판 1"), listOf("a", "b"), null, view, "g").pan; assertEquals(listOf("a", "b"), a.groups["g"])
        val r = desk.room(a, "g")!!; val b = desk.put(a, listOf("c"), Pt(r.right - 6, r.bottom - 4), view).pan; assertEquals(listOf("a", "b", "c"), b.groups["g"])
        assertEquals(emptyMap<Any, Any>(), b.without("a").without("b").without("c").groups)
    }

    @Test fun `판에서 마인드맵을 짓는다`() {
        val k = desk.sketch(pan)!!; val top = k.tree
        assertEquals("e", top.it); assertEquals(setOf("p", "d", "g", Twig.LOOSE), top.kids.map { it.it }.toSet()); assertEquals(listOf("a", "b", "c"), top.find("g")!!.kids.map { it.it })
        // 가지로 나타내지 못한 이음은 점선, 잇지 않은 것은 따로 알려 준다
        assertEquals(setOf("b", "p"), k.cross.single().toList().toSet()); assertEquals(listOf("x"), k.loose); assertNull(desk.sketch(Pan("빈 판")))
        // 한 번씩만 나온다
        assertEquals(top.all().size, top.all().map { it.it }.toSet().size)
    }

    @Test fun `주제가 여럿이면 주제마다 가지가 된다`() {
        val two = things(t("e", ThingKind.EVENT), t("p"), t("f", ThingKind.EVENT), t("q")); val d = IeumDesk(two, size)
        val k = d.sketch(Pan("판 1", mapOf("e" to Pt(0f, 0f), "p" to Pt(300f, 0f), "f" to Pt(0f, 400f), "q" to Pt(300f, 400f)), listOf("e" to "p", "f" to "q")))!!
        val m = MindMap(k.tree, k.cross); assertTrue(m.many); assertEquals(listOf("e", "f"), m.topics.map { it.it })
        val i = Ieum("i", "둘", two, listOf(Pan("판 1", mapOf("e" to Pt(0f, 0f)))), m); assertEquals(m, Ieum.read("i", "둘", i.body()).map)
    }

    @Test fun `새로 넣은 것만 마인드맵에 더한다`() {
        val k = desk.sketch(pan)!!; val m = MindMap(k.tree, k.cross, seen = setOf("x")); assertEquals(emptyList<Any>(), desk.fresh(pan, m))
        val more = IeumDesk(all + ("n" to t("n")), size); val p = pan.copy(spots = pan.spots + ("n" to Pt(600f, 0f)), lines = pan.lines + ("p" to "n"))
        assertEquals(listOf("n"), more.fresh(p, m)); val g = more.grow(p, m); assertEquals("p", g.tree.parentOf("n")?.it); assertEquals(emptyList<Any>(), more.fresh(p, g))
    }

    @Test fun `마인드맵을 판에 펼쳐도 같은 자료를 쓴다`() {
        val k = desk.sketch(pan)!!; val s = desk.spread(Pan("판 2"), k.tree, 40f, 40f, true)
        assertTrue(s.pan.spots.keys.containsAll(listOf("e", "p", "d", "a", "b", "c"))); assertTrue(s.placed.isNotEmpty()); val d = IeumDesk(s.things, size); val r = s.pan.spots.keys.map { d.room(s.pan, it)!! }
        for (i in r.indices) for (j in 0 until i) assertTrue(!r[i].near(r[j], 0f), "$i $j")
        // 이미 있는 것은 다시 놓지 않는다
        assertEquals(emptyList<Any>(), IeumDesk(s.things, size).spread(s.pan, k.tree, 40f, 900f, true).placed)
    }

    @Test fun `가지를 제 아래로는 옮기지 않는다`() {
        val top = desk.sketch(pan)!!.tree; assertEquals(top, top.move("g", "a")); assertEquals(top, top.move("e", "a"))
        assertEquals("d", top.move("a", "d").parentOf("a")?.it); assertEquals(top.ids(), top.move("a", "d").ids())
    }

    @Test fun `이은 것은 묶음까지 찾는다`() {
        val i = Ieum("i", "점검", all, listOf(pan)); val e = i.around("e")!!
        assertEquals(setOf("p", "d", "a", "b", "c"), e.near.toSet()); assertEquals(setOf("e", "p", "d", "b", "c"), i.around("a")!!.all.toSet()); assertTrue("e" in i.around("a")!!.near); assertNull(i.around("x")); assertNull(i.around("없음"))
    }

    @Test fun `판과 마인드맵 어디에도 없으면 치운다`() {
        val i = Ieum("i", "점검", all, listOf(pan.without("x"))); assertNull(i.swept()["x"]); assertNotNull(i.swept()["a"])
        assertNotNull(i.copy(map = MindMap(Twig("x"))).swept()["x"])
    }

    @Test fun `줄을 맞춰도 겹치지 않고 빠지지 않는다`() {
        val p = desk.tidy(pan); assertEquals(pan.spots.keys, p.spots.keys); assertEquals(pan.lines, p.lines); val r = p.spots.keys.map { desk.room(p, it)!! }
        for (i in r.indices) for (j in 0 until i) assertTrue(!r[i].near(r[j], 0f), "$i $j")
    }

    @Test fun `접은 가지는 그리지 않고 수를 알려 준다`() {
        val m = MindMap(desk.sketch(pan)!!.tree); val all = desk.chart(m) { _, _ -> 120f }; assertEquals(m.tree.all().size, all.leaves.size)
        val c = desk.chart(m.copy(folded = setOf("g"))) { _, _ -> 120f }; assertEquals(3, c.at.getValue("g").hidden); assertNull(c.at["a"]); assertTrue(c.h <= all.h)
    }
}
