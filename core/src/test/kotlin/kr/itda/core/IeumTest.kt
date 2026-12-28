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

    @Test fun `크기와 펜 획과 책상도 적었다가 읽으면 그대로다`() {
        val i = Ieum("a", "소방기사", listOf(Thing.day("2026-08-25"), Thing("m", ThingKind.MEMO, "이 판에만\t있는 메모"), Thing("w", ThingKind.INK, ink = listOf(listOf(0f, 0f, 5f, 6f)), lines = listOf(InkLine("s1", 1.5f, 2f, "PEN|abc=="), InkLine("s2", 3f, 4f, "x")))).associateBy { it.id },
            listOf(Pan("판 1", mapOf("m" to Pt(1f, 2f), "w" to Pt(3f, 4f), "date:2026-08-25" to Pt(9f, 9f)), dims = mapOf("m" to Dim(300f, 200f, 1.5f)))),
            desk = DeskOf(listOf(DeskFolder("f", "1과목"), DeskFolder("g", "안", "f")), listOf(DeskItem("n", false, "정리", "g", 5), DeskItem("d", true, "교재")), listOf(Did(7, "정리에서 썼어요", "n", "p1")), mapOf("m" to "f"), true, "d", "n"))
        assertEquals(i, Ieum.read("a", "소방기사", i.body()))
        assertTrue(i["m"]!!.own); assertFalse(i["m"]!!.live)
    }
    @Test fun `모르는 줄이 있어도 읽는다`() {
        val i = Ieum.read("a", "b", "v\t9\nt\tx\tNEWKIND\tz\nt\ty\tTEXT\t글\nQQ\t1\np\t판\ns\ty\t1\t2\nz\ty\tNaN\t3\t1\nk\t없음\ts\t1\t2\tq\nF\tf\t폴더\t없는폴더\nI\tn\t0\t노트\t없는폴더\t1")
        assertEquals(setOf("y"), i.things.keys); assertTrue(i.pans[0].dims.isEmpty()); assertEquals(null, i.desk.folders[0].parent); assertEquals(null, i.desk.items[0].folder)
    }
    @Test fun `폴더를 없애면 안의 것은 한 칸 위로 간다`() {
        val d = DeskOf(listOf(DeskFolder("a", "A"), DeskFolder("b", "B", "a"), DeskFolder("c", "C", "b")), listOf(DeskItem("n", false, "노트", "b")), put = mapOf("m" to "b"))
        assertEquals(setOf("a", "b", "c"), d.under("a")); assertEquals(d, d.move("a", "c"))
        val e = d.dropFolder("b"); assertEquals("a", e.items[0].folder); assertEquals("a", e.put["m"]); assertEquals("a", e.folders.last().parent)
        assertEquals(null, e.dropFolder("a").items[0].folder)
    }
    @Test fun `같은 일을 이어서 하면 한 줄이다`() {
        val d = DeskOf().did(Did(0, "썼어요", "n")).did(Did(60_000, "썼어요", "n")); assertEquals(1, d.log.size); assertEquals(60_000L, d.log[0].at)
        assertEquals(2, d.did(Did(60_000 + 31 * 60_000, "썼어요", "n")).log.size); assertEquals(DeskOf.MAX_LOG, (0..900).fold(d) { a, k -> a.did(Did(k.toLong(), "$k")) }.log.size)
    }
    @Test fun `바꾼 크기는 자리 셈과 가지런히에 쓰인다`() {
        val t = listOf("a", "b", "c").associateWith { Thing(it, ThingKind.TEXT, it) }; val p = Pan("", mapOf("a" to Pt(0f, 0f), "b" to Pt(5f, 5f), "c" to Pt(9f, 9f)), listOf("a" to "b", "a" to "c"), dims = mapOf("b" to Dim(400f, 300f)))
        val d = IeumDesk(t) { 100f to 40f }; assertEquals(400f, d.room(p, "b")!!.w); assertEquals("b", d.hit(p.copy(spots = p.spots - "c"), Pt(350f, 250f)))
        val q = d.tidy(p); assertEquals(p.dims, q.dims); val r = listOf("a", "b", "c").map { d.room(q, it)!! }; for (i in 0..2) for (j in 0 until i) assertFalse(r[i].near(r[j], 0f))
        assertTrue(p.without("b").dims.isEmpty()); assertEquals(setOf("z"), p.renamed("b", "z").dims.keys)
    }

    @Test fun `모서리는 같은 비율로, 옆은 한쪽으로만 늘고 묶음은 함께 커진다`() {
        val things = listOf("a", "b", "c").associateWith { Thing(it, ThingKind.PHOTO) } + ("g" to Thing("g", ThingKind.GROUP)); val d = IeumDesk(things) { 100f to 50f }
        val p = Pan("판", mapOf("a" to Pt(0f, 0f), "b" to Pt(200f, 0f), "c" to Pt(0f, 300f)), groups = mapOf("g" to listOf("a", "b")))
        assertEquals(Dim(200f, 100f, 2f), d.resized(p, "a", 200f, 70f, true).dims["a"]); assertEquals(Dim(200f, 50f, 1f), d.resized(p, "a", 200f, 50f, false).dims["a"])
        val g = d.grown(p, "g", 2f); assertEquals(Pt(400f, 0f), g.spots["b"]); assertEquals(Pt(0f, 300f), g.spots["c"]); assertEquals(Dim(200f, 100f, 2f), g.dims["b"]); assertEquals(null, g.dims["c"])
        val s = d.snap(p, setOf("c"), 197f, 0f, 6f); assertEquals(200f, s.dx); assertEquals(200f, s.x); assertEquals(null, s.y)
    }
    @Test fun `폭을 줄이면 글이 다 보이게 높이가 늘어난다`() {
        val z = object : (Thing) -> Pair<Float, Float>, Folds { override fun invoke(t: Thing) = 200f to 50f; override fun tall(t: Thing, w: Float) = 10000f / w }
        val d = IeumDesk(mapOf("a" to Thing("a", ThingKind.MEMO, "글")), z); val p = d.resized(Pan("판", mapOf("a" to Pt(0f, 0f))), "a", 100f, 50f, false); assertEquals(100f to 100f, d.size(p, "a"))
        val q = d.resized(p, "a", 200f, 200f, true); assertEquals(200f to 200f, d.size(q, "a")); assertEquals(2f, q.dims["a"]!!.k)
    }

    // ---- 여러 개 고르기와 그룹
    private fun at(p: Pan, id: String) = desk.room(p, id)!!
    private fun apart(p: Pan, l: List<String>) { for (i in l.indices) for (j in 0 until i) assertTrue(!at(p, l[i]).near(at(p, l[j]), 0f), "${l[i]} ${l[j]}") }
    @Test fun `선의 모습과 접은 그룹과 펼친 자리를 적었다가 읽는다`() {
        val p = pan.copy(looks = mapOf(("e" to "p") to Look(7, 3, true, true, "원인\t하나")), shut = setOf("g"), rows = setOf("g"), home = mapOf("x" to Pt(1f, 2.5f), "g" to Pt(0f, 0f))); val i = Ieum("i", "점검", all, listOf(p))
        assertEquals(i, Ieum.read("i", "점검", i.body()))
        // 0.1.38까지 적은 것에는 이런 줄이 없다. 그대로 읽히고 처음 모습이다
        val old = Ieum("i", "점검", all, listOf(pan)); assertTrue(old.body().lines().none { it.take(2) in listOf("y\t", "h\t", "w\t", "o\t") }); Ieum.read("i", "점검", old.body()).pans[0].let { assertEquals(pan, it); assertEquals(Look(), it.look("e" to "p")) }
        // 선과 그룹이 없어지면 함께 치운다
        assertTrue(p.line("p", "e").tidy().looks.isEmpty()); p.without("g").let { assertTrue(it.shut.isEmpty() && it.rows.isEmpty()) }; assertEquals(7, p.renamed("p", "z").look("e" to "z").color)
    }
    @Test fun `여러 개를 정렬한다`() {
        val l = desk.clumps(pan, listOf("p", "d", "x")); assertEquals(3, l.size)
        desk.lined(pan, l, Tidy.LEFT).let { q -> assertEquals(setOf(300f), setOf(at(q, "p").x, at(q, "d").x, at(q, "x").x)); apart(q, listOf("p", "d", "x")); assertEquals(pan.spots["e"], q.spots["e"]) }
        desk.lined(pan, l, Tidy.TOP).let { q -> assertEquals(setOf(0f), setOf(at(q, "p").y, at(q, "d").y, at(q, "x").y)); apart(q, listOf("p", "d", "x")) }
        desk.lined(pan, l, Tidy.GAP_X).let { q -> val r = listOf("p", "d", "x").map { at(q, it) }.sortedBy { it.x }; assertEquals(r[1].x - r[0].right, r[2].x - r[1].right, .1f); assertEquals(at(pan, "x").y, at(q, "x").y) }
        desk.lined(pan, l, Tidy.NEAT).let { q -> assertEquals(at(q, "p").x, at(q, "d").x); assertEquals(14f, at(q, "d").y - at(q, "p").bottom, .1f); assertEquals(at(q, "p").y, at(q, "x").y); apart(q, listOf("p", "d", "x")) }
        // 그룹은 한 덩어리로 움직이고, 그룹만 골랐으면 든 카드를 맞춘다
        val both = desk.clumps(pan, listOf("a", "b", "c", "x")); assertEquals(listOf("g", "x"), both.map { it.id }); desk.lined(pan, both, Tidy.TOP).let { q -> assertEquals(100f, q.spots.getValue("b").y - q.spots.getValue("a").y) }; assertEquals(listOf("a", "b", "c"), desk.clumps(pan, listOf("a", "b", "c")).map { it.id })
    }
    @Test fun `줄 맞춤 여덟 가지와 세우는 모양`() {
        val ids = listOf("p", "d", "x"); val l = desk.clumps(pan, ids)
        desk.lined(pan, l, Tidy.RIGHT).let { q -> assertEquals(1, ids.map { at(q, it).right }.distinct().size); apart(q, ids) }
        desk.lined(pan, l, Tidy.BOTTOM).let { q -> assertEquals(1, ids.map { at(q, it).bottom }.distinct().size); apart(q, ids) }
        desk.lined(pan, l, Tidy.MIDDLE).let { q -> assertEquals(1, ids.map { at(q, it).mid.y }.distinct().size); apart(q, ids) }
        desk.lined(pan, l, Tidy.GAP_Y).let { q -> val r = ids.map { at(q, it) }.sortedBy { it.y }; assertEquals(r[1].y - r[0].bottom, r[2].y - r[1].bottom, .1f) }
        // 판 전체를 세워도 겹치지 않고, 그룹 안의 자리는 그대로이고, 선도 그대로다
        val whole = desk.clumps(pan); val left = desk.whole(pan)!!
        for (s in Shape.entries) for (o in Order.entries) desk.arranged(pan, whole, s, o, 3).let { q -> apart(q, whole.map { it.id }); assertEquals(100f, q.spots.getValue("b").y - q.spots.getValue("a").y, .01f); assertEquals(pan.lines, q.lines); assertEquals(left.x, desk.whole(q)!!.x, .5f); assertEquals(left.y, desk.whole(q)!!.y, .5f) }
        // 한 줄이면 순서대로 놓이고, 날짜를 모르는 것은 뒤로 간다
        val k = Known(day = { mapOf("x" to 1L, "d" to 2L)[it] }); assertEquals(listOf("x", "d", "p"), desk.ordered(pan, l, Order.DATE, k).map { it.id })
        desk.arranged(pan, l, Shape.ROW, Order.DATE, k = k).let { q -> assertTrue(at(q, "x").right < at(q, "d").x && at(q, "d").right < at(q, "p").x); assertEquals(at(q, "x").y, at(q, "p").y) }
        desk.arranged(pan, l, Shape.GRID, Order.DATE, 2, k = k).let { q -> assertEquals(at(q, "x").x, at(q, "p").x); assertEquals(at(q, "x").y, at(q, "d").y); assertTrue(at(q, "p").y > at(q, "x").bottom) }
        // 둥글게는 고른 카드가 가운데다. 이어진 순서는 선을 따라간다
        desk.arranged(pan, l, Shape.RING, mid = "d").let { q -> val m = at(q, "d").mid; assertTrue(at(q, "p").mid.y < m.y || at(q, "x").mid.y < m.y) }
        val line = Pan("판", mapOf("p" to Pt(0f, 0f), "d" to Pt(0f, 900f), "x" to Pt(0f, 400f)), listOf("p" to "d", "d" to "x")); assertEquals("d", desk.ordered(line, desk.clumps(line), Order.LINK).first().id)
        // 하나뿐이면 그대로다
        assertEquals(pan, desk.arranged(pan, l.take(1), Shape.GRID))
    }
    @Test fun `폭을 맞추고 처음 크기로 되돌린다`() {
        val d = IeumDesk(all) { t -> when (t.id) { "p" -> 150f to 100f; "d" -> 260f to 50f; else -> 205f to 58f } }; val q = d.evened(pan, listOf("p", "d", "x"), false)
        assertEquals(setOf(260f), listOf("p", "d", "x").map { d.size(q, it).first }.toSet()); assertEquals(100f * 260 / 150, d.size(q, "p").second, .1f); assertTrue(!d.room(q, "p")!!.near(d.room(q, "d")!!, 0f))
        d.evened(pan, listOf("d", "x"), true).let { r -> assertEquals(d.size(r, "d").second, d.size(r, "x").second) }; assertTrue(d.plain(q, listOf("p", "d", "x")).dims.isEmpty())
    }
    @Test fun `하나에 모두, 차례대로, 그룹끼리 잇는다`() {
        val p = pan.copy(lines = emptyList()); val l = desk.clumps(p, listOf("e", "p", "x")); assertEquals(setOf("e" to "p", "e" to "x"), desk.starred(p, l, "e").lines.toSet()); assertEquals(2, desk.starred(desk.starred(p, l, "e"), l, "e").lines.size)
        desk.chained(p, l).let { q -> assertEquals(listOf("e" to "p", "p" to "x"), q.lines); assertTrue(q.look("e" to "p").arrow) }
        val two = p.copy(groups = p.groups + ("h" to listOf("p", "d"))); val w = IeumDesk(all + ("h" to t("h", ThingKind.GROUP)), size); assertEquals(listOf("g" to "h"), w.bridged(two, w.clumps(two, listOf("a", "b", "c", "p", "d"))).lines)
        assertEquals(3, pan.kin("e" to "p").size); assertEquals("g", pan.hueOf("e" to "g")); assertEquals("g", pan.hueOf("b" to "p")); assertNull(pan.hueOf("e" to "p"))
        assertEquals(listOf("e" to "p"), desk.wires(pan, listOf("e", "p"), true)); assertEquals(4, desk.wires(pan, listOf("e", "a", "b", "c"), false).size)
    }
    @Test fun `접은 그룹은 이름만 남고 선은 그룹에서 나간다`() {
        val q = pan.copy(shut = setOf("g")); assertEquals(listOf("e", "p", "d", "x"), q.seen); assertTrue(at(q, "g").h <= 50f); assertNotEquals("b", desk.hit(q, at(pan, "b").mid)); assertEquals("g", desk.hit(q, at(q, "g").mid))
        val w = desk.wires(q); assertEquals(4, w.size); val b = w.first { it.first == "b" to "p" }.second; assertTrue(at(q, "g").has(b.from, 1f)); assertEquals(4, desk.wires(pan).size)
        // 그룹 안에서만 이은 선은 숨는다
        assertEquals(4, desk.wires(q.copy(lines = q.lines + ("a" to "c"))).size)
    }
    @Test fun `알아서 줄 서는 그룹은 넣고 빼도 줄이 맞는다`() {
        val p = desk.ranked(pan.copy(rows = setOf("g")), pan); assertEquals(listOf(300f, 370f, 440f), listOf("a", "b", "c").map { p.spots.getValue(it).y })
        val more = p.copy(spots = p.spots + ("x" to Pt(80f, 350f)), groups = mapOf("g" to listOf("a", "b", "c", "x"))); desk.ranked(more, p).let { q -> assertEquals(listOf("a", "x", "b", "c"), q.groups.getValue("g").sortedBy { q.spots.getValue(it).y }); assertEquals(1, q.groups.getValue("g").map { q.spots.getValue(it).x }.toSet().size); assertEquals(Pt(0f, 300f), q.spots["a"]); assertEquals(q, desk.ranked(q, q)) }
        // 그룹을 통째로 옮기면 옮긴 자리에 선다
        val gone = p.copy(spots = p.spots.mapValues { (k, v) -> if (k in "abc") Pt(v.x + 50, v.y + 9) else v }); assertEquals(gone, desk.ranked(gone, p))
    }
    @Test fun `펼치면 겹치지 않고 모으면 그룹끼리 모인다`() {
        val l = listOf("e", "p", "d", "a", "b", "c", "x"); val pile = Pan("판 1", l.mapIndexed { n, k -> k to Pt(n * 30f, n * 24f % 90) }.toMap()); val o = desk.opened(pile, 1.2f); apart(o, l); assertEquals(pile.spots, o.home); assertEquals(o, desk.opened(o, 1.2f))
        val g = o.copy(groups = mapOf("g" to listOf("a", "c"))); val q = desk.gathered(g, 1.2f); assertTrue(q.home.isEmpty()); apart(q, listOf("e", "p", "d", "b", "x", "g")); assertEquals(q.spots.getValue("a").x, q.spots.getValue("c").x)
        assertTrue(desk.whole(q)!!.let { it.w * it.h } < desk.whole(o)!!.let { it.w * it.h }); assertEquals(q, desk.gathered(q, 1.2f))
        // 자리가 똑같이 겹쳐도 떨어진다
        val same = Pan("판 1", l.associateWith { Pt(5f, 5f) }); apart(desk.opened(same, 2.6f), l)
    }
}
