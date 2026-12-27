package kr.itda.ui.ieum

import android.content.Context
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import java.io.File
import java.time.LocalDate
import java.util.UUID
import kr.itda.core.Ieum
import kr.itda.core.IeumDesk
import kr.itda.core.Memo
import kr.itda.core.MemoText
import kr.itda.core.MindMap
import kr.itda.core.Pan
import kr.itda.core.Pt
import kr.itda.core.Room
import kr.itda.core.Sizes
import kr.itda.core.Thing
import kr.itda.core.ThingKind
import kr.itda.core.Tie
import kr.itda.core.Todo
import kr.itda.core.Twig
import kr.itda.core.clock
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Notice
import kr.itda.ui.cal.Target

enum class Hand(val label: String) { MOVE("옮기기"), LINK("잇기"), PEN("펜"), ERASE("지우개") }
/** 가져올 곳 */
enum class Source(val label: String) { CAL("Calendar"), NOTE("Note"), VIEW("Viewer"), PHOTO("사진"), NET("인터넷"), WRITE("쓰기"), BOX("모은 것") }

/** 판을 보는 자리. 화면의 점 = 판의 점 x [unit] + ([x], [y]) */
@Stable
class Camera {
    var zoom by mutableFloatStateOf(1f); private set
    var x by mutableFloatStateOf(0f); private set
    var y by mutableFloatStateOf(0f); private set
    var size by mutableStateOf(IntSize.Zero)
    var density = 1f
    /** 아래에서 올라온 창이 가린 높이 */
    var cover by mutableFloatStateOf(0f)
    var fresh = true
    val unit get() = zoom * density
    fun at(o: Offset) = Pt((o.x - x) / unit, (o.y - y) / unit)
    fun on(p: Pt) = Offset(p.x * unit + x, p.y * unit + y)
    /** 전체를 보고 있다. 창이 올라오면 남은 자리에 다시 맞춘다 */
    var whole = false
    fun move(d: Offset) { whole = false; x += d.x; y += d.y }
    fun zoom(k: Float, mid: Offset) { whole = false; val was = at(mid); zoom = (zoom * k).coerceIn(.2f, 3f); x = mid.x - was.x * unit; y = mid.y - was.y * unit }
    /** 지금 보이는 곳 */
    fun view(): Room { val a = at(Offset.Zero); return Room(a.x, a.y, size.width / unit, maxOf(80f, (size.height - cover) / unit)) }
    fun fit(r: Room?, top: Float = 0f, bottom: Float = 0f, most: Float = 1.3f) {
        if (r == null || size.width == 0) return
        val h = (size.height - cover - (top + bottom) * density).coerceAtLeast(80f); val z = minOf(size.width / density / (r.w + 48), h / density / (r.h + 48), most).coerceIn(.2f, 3f)
        whole = true; zoom = z; x = size.width / 2f - r.mid.x * unit; y = top * density + h / 2 - r.mid.y * unit
    }
    fun home() { zoom = 1f; x = 0f; y = 0f }
    /** 이 자리가 보이게 옮긴다 */
    fun show(r: Room) { val v = view(); if (r.x < v.x || r.right > v.right || r.y < v.y || r.bottom > v.bottom) { x = size.width / 2f - r.mid.x * unit; y = (size.height - cover) / 2f - r.mid.y * unit } }
}

/** 다른 탭에서 보는 이음. [near]는 바로 이은 것, [all]은 건너 이은 것까지다 */
class Linked(val ieum: Ieum, val near: List<Thing>, val all: List<Thing>, val ids: Set<String> = emptySet())
/** 만들기 전에 보여 주는 마인드맵 */
class Preview(val map: MindMap, val things: Map<String, Thing>)

/** 이음 탭의 자료와 보고 있는 화면. 일정, 할 일, 메모는 [s]의 것을 그대로 보인다 */
@Stable
class IeumState(val s: CalState, private val save: (List<Ieum>, List<String>) -> Unit = { _, _ -> }) {
    var all by mutableStateOf(emptyList<Ieum>())
    var box by mutableStateOf(Ieum(Ieum.BOX, "모은 것"))
    /** 저장된 것을 읽었는지 */
    var ready by mutableStateOf(false)
    /** 다 읽기 전에 열어 달라고 한 이음 */
    private var want: String? = null
    /** 웹 화면의 뒤로. 갈 곳이 없으면 false */
    var webBack: (() -> Boolean)? = null
    fun show(l: List<Ieum>) { box = l.firstOrNull { it.id == Ieum.BOX } ?: Ieum(Ieum.BOX, "모은 것"); all = l.filter { it.id != Ieum.BOX }; ready = true; if (id != null && now == null) close(); want?.let { want = null; reopen(it) } }
    val live: List<Ieum> get() = all.filter { it.trashed == null }.sortedWith(compareByDescending<Ieum> { it.pinned }.thenByDescending { it.touched })
    val gone: List<Ieum> get() = all.filter { it.trashed != null }.sortedByDescending { it.trashed }

    // ---- 보고 있는 화면
    var id by mutableStateOf<String?>(null); private set
    val now: Ieum? get() = all.firstOrNull { it.id == id }
    var page by mutableIntStateOf(0); private set
    val pan: Pan get() = now?.let { it.pans.getOrElse(page) { _ -> it.pans.first() } } ?: Pan("판 1")
    var mapOn by mutableStateOf(false)
    var hand by mutableStateOf(Hand.MOVE)
    var sel by mutableStateOf<String?>(null)
    /** 잇기에서 먼저 고른 카드 */
    var from by mutableStateOf<String?>(null)
    /** 단추를 모두 숨기고 보기만 한다 */
    var quiet by mutableStateOf(false)
    var panel by mutableStateOf<Source?>(null)
    /** 휴대폰에서 가져오기를 크게 편다 */
    var tall by mutableStateOf(false)
    var pick by mutableStateOf(emptyList<Thing>())
    var flash by mutableStateOf(emptySet<String>())
    /** 끌고 있는 것과 손끝의 자리(화면 전체 기준) */
    var held by mutableStateOf<Pair<List<Thing>, Offset>?>(null)
    var over by mutableStateOf<String?>(null)
    var desk = Rect.Zero
    var pre by mutableStateOf<Preview?>(null)
    /** 마인드맵을 목록으로 본다 */
    var list by mutableStateOf(false)
    /** 가리고 볼 때 열어 본 가지. null이면 가리지 않는다 */
    var shown by mutableStateOf<Set<String>?>(null)
    var onlyUnsure by mutableStateOf(false)
    /** 펼칠 가지를 고르는 창 */
    var spreading by mutableStateOf<String?>(null)
    /** 이름을 고치는 것 */
    var naming by mutableStateOf<String?>(null)
    var day: LocalDate by mutableStateOf(s.today)
    /** 카드의 크기. 글의 높이를 재는 것은 화면이 맡는다 */
    var sizes: Sizes = { 205f to 58f }
    private val cams = HashMap<String, Camera>()
    fun camera(): Camera = cams.getOrPut("$id|${if (mapOn) "map" else page}") { Camera() }
    private val past = HashMap<String, ArrayDeque<Ieum>>()
    private var steps by mutableIntStateOf(0)
    val canUndo: Boolean get() { steps; return past[id]?.isNotEmpty() == true }

    fun open(i: String, flash: Set<String> = emptySet()) {
        val x = all.firstOrNull { it.id == i } ?: return
        if (id != i) { id = i; page = 0; cams.keys.removeAll { it.startsWith("$i|") } }
        if (flash.isNotEmpty()) x.pans.indexOfFirst { p -> flash.any { it in p } }.let { if (it >= 0) page = it }
        calm(); panel = null; mapOn = flash.isEmpty() && s.prefs.ties.mapFirst && x.map != null; this.flash = flash
    }
    private fun calm() { sel = null; from = null; hand = Hand.MOVE; pick = emptyList(); quiet = false; pre = null; spreading = null; naming = null; tall = false; shown = null; onlyUnsure = false }
    fun close() { id = null; panel = null; calm() }
    fun turn(p: Int) { page = p; calm() }
    fun look(map: Boolean) { mapOn = map; calm(); if (map) panel = null }
    /** 뒤로. 열린 것이 있으면 그것부터 닫는다 */
    fun back(): Boolean {
        when {
            photo != null -> photo = null
            naming != null -> naming = null
            pre != null -> pre = null
            spreading != null -> spreading = null
            quiet -> quiet = false
            pick.isNotEmpty() -> pick = emptyList()
            panel == Source.NET && webBack?.invoke() == true -> {}
            panel != null -> { panel = null; tall = false }
            sel != null -> sel = null
            from != null || hand != Hand.MOVE -> { from = null; hand = Hand.MOVE }
            shown != null -> { shown = null; onlyUnsure = false }
            id != null -> close()
            else -> return false
        }
        return true
    }

    /** 이음에서 나가기 전에 닫을 것이 열려 있다 */
    val layered: Boolean get() = photo != null || naming != null || pre != null || spreading != null || quiet || pick.isNotEmpty() || panel != null || sel != null || from != null || hand != Hand.MOVE || shown != null

    // ---- 고치기와 되돌리기
    private fun put(l: List<Ieum>, gone: List<String> = emptyList()) { val ids = l.mapTo(HashSet()) { it.id } + gone; if (Ieum.BOX in ids) box = l.first { it.id == Ieum.BOX }; all = all.filter { it.id !in ids } + l.filter { it.id != Ieum.BOX }; save(l, gone) }
    private fun stamp() = System.currentTimeMillis()
    fun edit(say: String? = null, f: (Ieum) -> Ieum) {
        val was = now ?: return; val new = f(was).swept(); if (new == was) return
        past.getOrPut(was.id) { ArrayDeque() }.let { it += was; if (it.size > 60) it.removeFirst() }; steps++
        put(listOf(new.copy(touched = stamp())))
        if (say != null) s.notice = Notice(say) { undo() }
    }
    fun undo() { val l = past[id]; val was = l?.removeLastOrNull(); steps++; if (was == null) { s.notice = Notice("되돌릴 것이 없어요"); return }; sel = null; put(listOf(was.copy(touched = stamp()))); if (page > was.pans.lastIndex) page = 0; if (was.map == null) { list = false; shown = null } }
    private fun editPan(say: String? = null, f: (Pan, IeumDesk) -> Pan) = edit(say) { i -> i.pan(page) { f(it, IeumDesk(i.things, sizes)) } }
    fun newId() = UUID.randomUUID().toString().take(12)

    // ---- 이음 목록
    fun make(name: String? = null): Ieum {
        val used = all.mapTo(HashSet()) { it.name }; val base = name ?: "새 이음"
        val called = if (base !in used) base else generateSequence(2) { it + 1 }.map { "$base $it" }.first { it !in used }
        val t = stamp(); return Ieum(UUID.randomUUID().toString(), called, made = t).also { put(listOf(it)) }
    }
    /** 새 판을 연다. [src]가 있으면 그곳부터 펴 준다 */
    fun start(src: Source? = null) { val x = make(); open(x.id); mapOn = false; panel = src ?: Source.CAL.takeIf { s.prefs.ties.panel }; if (panel == Source.CAL) day = s.today }
    /** 일정과 거기에 이은 것으로 새 이음을 만든다 */
    fun fromEvent(id: String, name: String) { val x = make(name.ifBlank { null }); open(x.id); mapOn = false; place(listOf(Thing.of(ThingKind.EVENT, id, name)), ties = true) }
    fun rename(i: String, name: String) { val x = all.firstOrNull { it.id == i } ?: return; if (name.isNotBlank() && name != x.name) put(listOf(x.copy(name = name.trim()))) }
    fun pin(i: String) { all.firstOrNull { it.id == i }?.let { put(listOf(it.copy(pinned = !it.pinned))) } }
    fun copy(i: String) { val x = all.firstOrNull { it.id == i } ?: return; val t = stamp(); put(listOf(x.copy(id = UUID.randomUUID().toString(), name = "${x.name} 복사본", pinned = false, made = t, touched = t))); s.notice = Notice("복제했어요") }
    fun trash(i: String) { val x = all.firstOrNull { it.id == i } ?: return; put(listOf(x.copy(trashed = stamp()))); if (id == i) close(); s.notice = Notice("휴지통으로 옮겼어요. 일정과 자료는 그대로 있어요") { restore(i) } }
    fun restore(i: String) { all.firstOrNull { it.id == i }?.let { put(listOf(it.copy(trashed = null))) } }
    fun erase(i: String) { all.firstOrNull { it.id == i }?.let { x -> put(emptyList(), listOf(i)); past.remove(i); s.notice = Notice("완전히 지웠어요") { put(listOf(x)) } } }
    fun addPan() { edit { it.copy(pans = it.pans + Pan("판 ${it.pans.size + 1}")) }; now?.let { turn(it.pans.lastIndex) } }
    fun dropPan() { val i = now ?: return; if (i.pans.size < 2) return; val at = page; page = 0; edit("${i.pans[at].name}을 지웠어요") { it.copy(pans = it.pans.filterIndexed { k, _ -> k != at }) } }

    // ---- 모은 것
    val waiting: List<Thing> get() = box.things.values.filter { t -> live.none { it.holds(t.id) } }.reversed()
    fun gather(l: List<Thing>, say: Boolean = true) { put(listOf(l.fold(box) { b, t -> b.with(t) })); if (say) s.notice = Notice("모은 것에 넣었어요. 이음에서 판에 놓을 수 있어요") }
    fun forget(l: List<Thing>) { val was = box; put(listOf(box.copy(things = box.things - l.mapTo(HashSet()) { it.id }))); s.notice = Notice("모은 것에서 뺐어요") { put(listOf(was)) } }

    // ---- 놓기
    /**
     * 판에 놓는다. [at]이 카드 위면 그 카드에 이어진다. 이미 있는 것은 반짝여서 알린다.
     * 빈 판에 일정을 놓으면 그 일정에 이어 둔 것도 함께 온다.
     */
    fun place(l: List<Thing>, at: Pt? = null, group: String? = null, ties: Boolean = pan.empty) {
        val i = now ?: return; if (l.isEmpty()) return
        val new = l.distinctBy { it.id }.filter { it.id !in pan.spots }
        pick = emptyList(); sel = null
        if (new.isEmpty()) { flash = l.mapTo(HashSet()) { it.id }; showFlash(); s.notice = Notice("이미 판에 있어요. 반짝이는 카드예요"); return }
        val view = camera().view(); val g = if (group != null && new.size > 1) Thing(newId(), ThingKind.GROUP, group, color = pan.groups.size % IeumDesk.HUES) else null
        var tied: String? = null; val lit = new.mapTo(LinkedHashSet()) { it.id }
        edit { x0 ->
            var x = new.fold(x0) { a, t -> a.with(t) }; if (g != null) x = x.with(g)
            val put = IeumDesk(x.things, sizes).put(x.pans[page.coerceIn(x.pans.indices)], new.map { it.id }, at, view, g?.id); tied = put.tied
            var p = put.pan
            if (ties) for (t in new.filter { it.kind == ThingKind.EVENT }) for (m in tiedTo(t)) {
                x = x.with(m); val d = IeumDesk(x.things, sizes)
                if (m.id in p) { if (p.lines.none { it == t.id to m.id || it == m.id to t.id }) p = p.line(t.id, m.id) } else { p = d.put(p, listOf(m.id), d.room(p, t.id)!!.mid, view).pan; lit += m.id }
            }
            x.pan(page) { p }
        }
        flash = lit; showFlash()
        val name = tied?.let { i.things[it] ?: now?.things?.get(it) }
        s.notice = Notice(when { name != null -> "‘${brief(title(name))}’에 이어서 놓았어요"; g != null -> "${new.size}개를 묶어서 놓았어요"; lit.size > 1 -> "${lit.size}개를 놓았어요"; else -> "판에 놓았어요" }) { undo() }
    }
    /** 새로 놓은 것이 화면 밖이면 보이게 한다 */
    private fun showFlash() {
        val c = camera(); val d = IeumDesk(now?.things ?: return, sizes); val l = flash.mapNotNull { d.room(pan, it) }; if (l.isEmpty()) return
        val x = l.minOf { it.x }; val y = l.minOf { it.y }; val r = Room(x, y, l.maxOf { it.right } - x, l.maxOf { it.bottom } - y); val v = c.view()
        if (r.w > v.w || r.h > v.h) c.fit(d.whole(pan), 60f, 90f) else c.show(r)
    }
    /** 끌던 것을 놓는다 */
    fun drop() { val (l, at) = held ?: return; held = null; over = null; if (!desk.contains(at)) return; val c = camera(); val o = at - desk.topLeft; if (o.y > c.size.height - c.cover) return; place(l, c.at(o)) }
    fun hover(l: List<Thing>, at: Offset) { held = l to at; val c = camera(); val o = at - desk.topLeft; over = if (!desk.contains(at) || o.y > c.size.height - c.cover) null else now?.let { IeumDesk(it.things, sizes).hit(pan, c.at(o)) } }

    /** 다른 화면에서 고른 이음에 넣는다 */
    fun into(i: String, l: List<Thing>, go: Boolean = false) {
        val x = all.firstOrNull { it.id == i } ?: return; val p = x.pans.first(); val new = l.filter { it.id !in p.spots }
        val y = new.fold(x) { a, t -> a.with(t) }; val d = IeumDesk(y.things, sizes); val r = d.whole(p)
        if (new.isNotEmpty()) {
            past.getOrPut(i) { ArrayDeque() } += x; steps++
            put(listOf(y.pan(0) { d.put(p, new.map { it.id }, null, r?.let { Room(it.x - 20, it.y - 40, maxOf(it.w + 40, 620f), it.h + 400) } ?: Room(0f, 0f, 700f, 900f)).pan }.copy(touched = stamp())))
        }
        val ids = l.mapTo(HashSet()) { it.id }
        fun see() { s.sheet = null; s.tab = 4; open(i, ids) }
        if (go) see() else s.notice = Notice(if (new.isEmpty()) "이미 ‘${x.name}’에 있어요" else "‘${x.name}’에 넣었어요", "판 보기" to { see() })
    }

    // ---- 판 고치기
    fun move(ids: List<String>, dx: Float, dy: Float) = editPan { p, d ->
        var q = p.copy(spots = p.spots.mapValues { (k, v) -> if (k in ids) Pt(v.x + dx, v.y + dy) else v })
        // 카드 하나를 옮겼으면 묶음에 넣거나 뺀다
        val one = ids.singleOrNull()?.takeIf { x -> p.groups.keys.none { d_label(it) == x } }
        if (one != null) {
            val was = p.groupOf(one); val mid = d.room(q, one)!!.mid
            val rest = q.copy(groups = q.groups.mapValues { (_, l) -> l - one }.filterValues { it.isNotEmpty() })
            val into = rest.groups.keys.firstOrNull { g -> d.room(rest, g)?.has(mid) == true }
            if (into != null && into != was) q = q.copy(groups = q.groups.mapValues { (g, l) -> if (g == into) l + one else l - one })
            else if (into == null && was != null && was in rest.groups && d.room(rest, was)?.has(mid, 70f) != true) q = q.copy(groups = q.groups.mapValues { (_, l) -> l - one })
        }
        q.tidy()
    }
    private fun d_label(g: String) = now?.things?.get(g)?.label
    fun moving(id: String): List<String> = pan.groups[id]?.let { l -> l + listOfNotNull(d_label(id)?.takeIf { it in pan.spots }) } ?: listOf(id)
    fun link(a: String, b: String) { val was = pan.lines.size; editPan { p, _ -> p.line(a, b) }; from = null; if (pan.lines.size < was) s.notice = Notice("이은 것을 풀었어요") { undo() } }
    fun off(x: String) { sel = null; if (x in pan.groups) editPan("묶음을 풀었어요. 카드는 그대로 있어요") { p, _ -> p.without(x) } else editPan("판에서만 뺐어요. 원래 자료는 그대로 있어요") { p, _ -> p.without(x) } }
    fun mid(x: String) { sel = null; editPan("이 카드가 이 주제의 가운데가 돼요") { p, _ -> val near = p.reachOf(x); p.copy(mids = p.mids.filter { it !in near } + x) } }
    fun hue(x: String) = edit { i -> i.with(i.things.getValue(x).let { it.copy(color = (it.color + 1) % IeumDesk.HUES) }) }
    fun tidy() { sel = null; editPan("이은 것끼리 모아 줄을 맞췄어요") { p, d -> d.tidy(p) }; now?.let { camera().fit(IeumDesk(it.things, sizes).whole(pan), 60f, 90f) } }
    /** 글을 고친다. 메모와 할 일은 원본이 바뀐다 */
    fun name(x: String, text: String) {
        val t = now?.things?.get(x) ?: return; naming = null; val v = text.trim(); if (v.isEmpty()) return
        when (t.kind) { ThingKind.MEMO -> s.saveMemo(t.ref!!, v); ThingKind.TODO -> s.todo(t.ref)?.let { s.saveTodo(it.copy(name = v)) }; else -> {} }
        edit { i -> i.with(t.copy(text = v, label = null)).let { y -> val l = t.label; if (l == null) y else y.copy(pans = y.pans.map { p -> p.without(l) }) } }
    }
    fun check(t: Thing) { s.todo(t.ref)?.let(s::finish) }
    /** 쓴 글씨. 카드를 둘 넘게 둘러 그으면 묶음이 되고, 이름 없는 묶음 위쪽에 쓰면 그 이름이 된다 */
    fun wrote(line: List<Pt>, together: String?): String? {
        val i = now ?: return null; val d = IeumDesk(i.things, sizes); if (line.size < 2) return null
        val cards = pan.spots.keys.filter { i[it]?.kind != ThingKind.INK }
        val inside = if (closed(line)) cards.filter { d.room(pan, it)!!.mid.within(line) } else emptyList()
        if (inside.size > 1) {
            val g = Thing(newId(), ThingKind.GROUP, color = pan.groups.size % IeumDesk.HUES)
            edit { x -> x.with(g).pan(page) { p -> p.copy(groups = p.groups.mapValues { (_, l) -> l - inside.toSet() } + (g.id to inside)).tidy() } }
            s.notice = Notice("${inside.size}개를 묶었어요. 위쪽에 이름을 쓸 수 있어요") { undo() }; return null
        }
        val old = together?.let { t -> pan.spots[t]?.let { s -> i[t]?.let { s to it } } }
        val lines = (old?.let { (s, t) -> t.ink.map { l -> l.chunked(2).map { Pt(it[0] + s.x, it[1] + s.y) } } } ?: emptyList()) + listOf(line)
        val x = lines.minOf { l -> l.minOf { it.x } }; val y = lines.minOf { l -> l.minOf { it.y } }
        val t = Thing(old?.second?.id ?: newId(), ThingKind.INK, ink = lines.map { l -> l.flatMap { listOf(round(it.x - x), round(it.y - y)) } })
        val g = if (old == null) pan.groups.keys.firstOrNull { k -> i[k].let { it != null && it.text.isBlank() && it.label == null } && d.room(pan, k)!!.let { r -> line.first().let { it.x in r.x - 10..r.right + 10 && it.y in r.y - 30..r.y + 60 } } } else null
        edit { a -> (if (g != null) a.with(a.things.getValue(g).copy(label = t.id)) else a).with(t).pan(page) { p -> p.copy(spots = p.spots + (t.id to Pt(x, y))) } }
        return t.id
    }
    private fun round(v: Float) = (v * 10).toInt() / 10f
    private fun closed(l: List<Pt>): Boolean { var len = 0f; for (k in 1 until l.size) len += dist(l[k - 1], l[k]); return len > 260 && dist(l.first(), l.last()) < len * .22f }
    /** 지우개가 지나간 자리의 글씨와 선을 지운다 */
    fun rub(at: Pt) {
        val i = now ?: return; val p = pan; val d = IeumDesk(i.things, sizes)
        val ink = p.spots.entries.firstOrNull { (k, s) -> i[k]?.takeIf { it.kind == ThingKind.INK }?.ink?.any { l -> var hit = false; for (n in 0 until l.size - 1 step 2) if (dist(Pt(l[n] + s.x, l[n + 1] + s.y), at) < 14) { hit = true; break }; hit } == true }?.key
        if (ink != null) { edit { x -> x.copy(things = x.things.mapValues { (_, t) -> if (t.label == ink) t.copy(label = null) else t }).pan(page) { it.without(ink) } }; return }
        if (d.hit(p, at).let { it != null && it in p.spots }) return
        val line = p.lines.firstOrNull { (a, b) -> val u = d.room(p, a)?.mid; val v = d.room(p, b)?.mid; u != null && v != null && (0..40).any { dist(curve(u, v, it / 40f), at) < 12 } }
        if (line != null) { edit { x -> x.pan(page) { it.copy(lines = it.lines - line) } }; return }
        // 묶음은 테두리를 지우면 풀린다
        p.groups.keys.firstOrNull { g -> d.room(p, g)!!.let { it.has(at, 8f) && !it.has(at, -8f) } }?.let { g -> edit { x -> x.pan(page) { it.without(g) } } }
    }

    // ---- 마인드맵
    private fun named(i: Ieum, l: Map<String, Thing>) = l + listOf(Twig.TOP to i.name, Twig.LOOSE to "자리 못 정한 것").filter { it.first !in l }.associate { (k, v) -> k to Thing(k, ThingKind.TEXT, v) }
    fun sketch() { val i = now ?: return; sel = null; panel = null; val x = IeumDesk(i.things, sizes).sketch(pan); if (x == null) { s.notice = Notice("판에 자료를 먼저 놓아 주세요"); return }; pre = Preview(MindMap(x.tree, x.cross, s.prefs.ties.apart), named(i, i.things)) }
    fun adopt() { val x = pre ?: return; pre = null; edit { it.copy(things = x.things + it.things, map = x.map) }; look(true); cams.remove("$id|map"); s.notice = Notice("마인드맵을 만들었어요. 판도 그대로 있어요") { undo(); mapOn = false } }
    val fresh: List<String> get() = now?.let { IeumDesk(it.things, sizes).fresh(pan, it.map) }.orEmpty()
    fun grow() { val i = now ?: return; val m = i.map ?: return; val x = named(i, i.things); val n = fresh.size; edit("새로 넣은 ${n}개를 마인드맵에도 넣었어요") { it.copy(things = x, map = IeumDesk(x, sizes).grow(pan, m)) } }
    fun later() = edit { i -> i.copy(map = i.map?.copy(seen = i.map!!.seen + fresh)) }
    fun editMap(say: String? = null, f: (MindMap) -> MindMap) = edit(say) { i -> i.map?.let { i.copy(map = f(it)) } ?: i }
    fun twig(to: String): String { val t = Thing(newId(), ThingKind.TEXT, "새 가지"); edit { i -> i.with(t).let { it.copy(map = it.map?.let { m -> m.copy(tree = m.tree.add(to, Twig(t.id)), folded = m.folded - to) }) } }; return t.id }
    fun cut(x: String) { sel = null; editMap("마인드맵에서만 지웠어요. 판의 카드는 그대로 있어요") { m -> val n = m.tree.find(x) ?: return@editMap m; m.copy(tree = m.tree.without(x), seen = m.seen + n.ids(), cross = m.cross.filter { (a, b) -> n.find(a) == null && n.find(b) == null }) } }
    /** 가지를 판에 펼친다 */
    fun spread(fresh: Boolean) {
        val i = now ?: return; val m = i.map ?: return; val node = m.tree.find(spreading ?: return) ?: return; spreading = null; val whole = node.it == m.tree.it
        val at = if (fresh) i.pans.size else page; var lit = emptySet<String>(); var n = 0
        edit { x -> val y = if (fresh) x.copy(pans = x.pans + Pan("판 ${x.pans.size + 1}")) else x; val p = y.pans[at]; val d = IeumDesk(y.things, sizes); val r = d.spread(p, node, 40f, (d.whole(p)?.bottom ?: 0f) + 46, whole, m.apart); n = r.placed.size; lit = (r.placed.ifEmpty { node.ids().toList() }).toSet(); y.copy(things = r.things).pan(at) { r.pan } }
        look(false); page = at; flash = lit; showFlash()
        s.notice = Notice(if (n > 0) "${n}개를 펼쳤어요" else "모두 이미 판에 있어요. 반짝이는 카드예요", undo = if (n > 0) ({ undo() }) else null)
    }
    /** 가지의 글로 할 일을 만들고 가지도 그 할 일이 된다 */
    fun toTodo(x: String) { val t = now?.things?.get(x) ?: return; val made = Todo(UUID.randomUUID().toString(), brief(title(t), 60), order = stamp()); s.addTodo(made); swap(x, Thing.of(ThingKind.TODO, made.id, made.name), "할 일을 만들었어요. Home과 Calendar에도 보여요") }
    private fun swap(x: String, t: Thing, say: String) {
        val real = now?.things?.get(x)?.kind != ThingKind.TEXT
        // 글로만 적은 가지는 바뀌고, 자료는 그 아래에 새로 달린다
        edit { i -> i.with(t).let { y -> y.copy(map = y.map?.let { m -> m.copy(tree = if (real) m.tree.add(x, Twig(t.id)) else m.tree.edit(x) { it.copy(it = t.id, label = null) }) }, pans = if (real) y.pans else y.pans.map { p -> p.renamed(x, t.id) }) } }
        sel = null; s.notice = Notice(say)
    }
    /** 가지의 글로 일정을 쓴다 */
    fun toEvent(x: String) { val t = now?.things?.get(x) ?: return; s.create(s.today); s.draft?.let { d -> s.draft = d.copy(event = d.event.copy(name = brief(title(t), 60))); fromTwig = Triple(id!!, x, d.event.id) } }
    private var fromTwig: Triple<String, String, String>? = null
    /** 쓰던 일정을 저장했으면 가지에 단다 */
    fun settled() { val (i, x, e) = fromTwig ?: return; if (s.writing) return; fromTwig = null; val ev = s.event(e) ?: return; if (id == i && now?.map?.tree?.find(x) != null) swap(x, Thing.of(ThingKind.EVENT, e, ev.name), "일정을 만들어 가지에 이었어요") }

    // ---- 보이는 말
    fun lost(t: Thing) = when (t.kind) { ThingKind.EVENT -> s.event(t.ref) == null; ThingKind.TODO -> s.todo(t.ref) == null; ThingKind.MEMO -> s.memo(t.ref) == null; ThingKind.WORK -> s.records.none { it.id == t.ref }; else -> false }
    fun done(t: Thing) = t.kind == ThingKind.TODO && s.todo(t.ref)?.done != null
    fun title(t: Thing): String = when (t.kind) {
        ThingKind.EVENT -> s.event(t.ref)?.name; ThingKind.TODO -> s.todo(t.ref)?.name
        ThingKind.MEMO -> s.memo(t.ref)?.let { m -> MemoText.lines(m.text).joinToString("\n") { it.text }.trim() }
        ThingKind.WORK -> s.records.firstOrNull { it.id == t.ref }?.let { r -> r.name.ifBlank { r.kind.label } }
        ThingKind.PAGE -> if (t.pageId == null) t.text.ifBlank { t.from } else "${t.from} ${t.page + 1}쪽"
        ThingKind.INK -> "손글씨"
        else -> null
    } ?: t.text
    fun sub(t: Thing): String = if (lost(t)) "지운 자료" else when (t.kind) {
        ThingKind.EVENT -> s.event(t.ref)!!.let { e -> short(e.day) + if (e.allDay) "" else " ${clock(e.start)}" }
        ThingKind.TODO -> s.todo(t.ref)!!.day?.let(::short).orEmpty()
        ThingKind.WORK -> s.records.first { it.id == t.ref }.let { r -> short(r.day) + if (r.lastDay != r.day) "부터 ${short(r.lastDay)}" else "" }
        ThingKind.QUOTE -> if (t.web) t.from else "${t.from} ${t.page + 1}쪽"
        ThingKind.WEB, ThingKind.CLIP -> t.from
        else -> ""
    }
    private fun short(d: LocalDate) = if (d == s.today) "오늘" else if (d.year == s.today.year) "${d.monthValue}월 ${d.dayOfMonth}일" else "${d.year}년 ${d.monthValue}월 ${d.dayOfMonth}일"
    fun brief(t: String, n: Int = 16) = t.replace('\n', ' ').let { if (it.length > n) it.take(n - 1) + "…" else it }
    /** 이음 카드에 적을 한 줄. 가장 가까운 일정이다 */
    fun when_(i: Ieum): String {
        val l = i.things.values.filter { it.kind == ThingKind.EVENT }.mapNotNull { s.event(it.ref) }; val e = l.filter { it.lastDay >= s.today }.minByOrNull { it.day } ?: l.maxByOrNull { it.day }
        val n = i.pans.sumOf { it.spots.size }; return listOfNotNull(e?.let { "${short(it.day)} ${it.name}" } ?: if (n == 0) "아직 비어 있어요" else "카드 ${n}개", if (i.map != null) "마인드맵 있음" else null).joinToString(", ")
    }

    // ---- 다른 탭과 잇기
    fun tiedTo(t: Thing): List<Thing> = s.ties(Target(t.ref)).mapNotNull { x -> when { x is Memo -> Thing.of(ThingKind.MEMO, x.id, x.title); x !is Tie -> null; x.memoId != null -> Thing.of(ThingKind.MEMO, x.memoId!!, x.name); x.photo -> Thing("photo:${x.noteId.removePrefix(Tie.PHOTO)}", ThingKind.PHOTO, "", x.noteId, ratio = photoRatio(x)); else -> Thing.page(x.place) } }
    var photoRatio: (Tie) -> Float = { 1f }
    fun ofDay(d: LocalDate): List<Thing> = s.on(d).filter { !it.holiday }.map { Thing.of(ThingKind.EVENT, it.id, it.name) } + s.records.filter { d in it }.map { r -> Thing.of(ThingKind.WORK, r.id, r.name.ifBlank { r.kind.label }) } +
        s.todos.filter { it.day == d && it.from == null }.map { Thing.of(ThingKind.TODO, it.id, it.name) } + s.memosOn(d).map { Thing.of(ThingKind.MEMO, it.id, it.title) }
    /** 그 자료가 놓인 이음과 거기에 이어진 것 */
    fun linked(match: (Thing) -> Boolean): List<Linked> = live.mapNotNull { i ->
        val ids = i.things.values.filter(match).map { it.id }; val a = ids.mapNotNull { i.around(it) }; if (a.isEmpty()) return@mapNotNull null
        fun l(f: (Ieum.Around) -> List<String>) = a.flatMap(f).distinct().filter { it !in ids }.mapNotNull { i[it] }
        Linked(i, l { it.near }, l { it.all }, ids.toSet())
    }
    fun ofEvent(e: String) = linked { it.kind == ThingKind.EVENT && it.ref == e }
    fun ofPage(note: String, page: String?) = linked { (it.kind == ThingKind.PAGE || it.kind == ThingKind.QUOTE) && it.ref == note && (page == null || it.pageId == null || it.pageId == page) }
    /** 크게 보는 사진 */
    var photo by mutableStateOf<Thing?>(null)
    /** 보던 웹 주소 */
    var url: String? = null
    /** 노트와 문서 위의 이음을 접었는지 */
    var folded by mutableStateOf(false)
    /** 온 길로 돌아왔을 때. 보던 판과 자리를 그대로 둔다 */
    fun reopen(i: String) { if (!ready) { want = i; return }; if (all.any { it.id == i && it.trashed == null }) { val was = cams.filterKeys { it.startsWith("$i|") }; open(i); cams.putAll(was) } }
    /** 원본을 여는 곳. 앱이 정한다 */
    var goTo: (Thing) -> Unit = {}
}

val LocalIeum = compositionLocalOf<IeumState?> { null }

/** 이음에 넣은 그림. 사진과 인터넷에서 오린 것이다 */
fun Thing.file(context: Context) = if (ref?.startsWith(Tie.PHOTO) == true) File(context.filesDir, "photos/${ref!!.removePrefix(Tie.PHOTO)}.jpg") else File(context.filesDir, "ieum/${id.substringAfter(':')}.jpg")

fun dist(a: Pt, b: Pt) = kotlin.math.hypot(a.x - b.x, a.y - b.y)
/** 두 카드를 잇는 선 위의 점 */
fun curve(a: Pt, b: Pt, t: Float): Pt { val m = (a.x + b.x) / 2; val s = 1 - t; return Pt(s * s * s * a.x + 3 * s * s * t * m + 3 * s * t * t * m + t * t * t * b.x, s * s * s * a.y + 3 * s * s * t * a.y + 3 * s * t * t * b.y + t * t * t * b.y) }
/** 그은 줄 안에 드는지 */
fun Pt.within(l: List<Pt>): Boolean { var c = false; var j = l.lastIndex; for (i in l.indices) { val a = l[i]; val b = l[j]; if ((a.y > y) != (b.y > y) && x < (b.x - a.x) * (y - a.y) / (b.y - a.y) + a.x) c = !c; j = i }; return c }


/** 이음판에 놓인 사진의 이름. 달력에서 떼어도 지우지 않는다 */
fun usedPhotos(l: List<Ieum>): Set<String> = l.flatMapTo(HashSet()) { i -> i.things.values.filter { it.kind == ThingKind.PHOTO }.mapNotNull { it.ref } }
/** 어느 이음에도 없는 오려 온 조각을 치운다. 되돌릴 수 없게 된 뒤(앱을 새로 열 때)에만 부른다 */
fun sweepClips(c: android.content.Context, l: List<Ieum>, now: Long = System.currentTimeMillis()) {
    val used = l.flatMapTo(HashSet()) { i -> i.things.values.filter { it.kind == ThingKind.CLIP }.map { it.id } }
    java.io.File(c.filesDir, "ieum").listFiles()?.forEach { f -> if (f.name.substringBefore('.') !in used && now - f.lastModified() > 86_400_000) f.delete() }
}
/** 다른 앱에서 공유한 글. 주소가 있으면 웹 카드, 없으면 글 카드다 */
fun shared(text: String?, title: String?, id: String): Thing? {
    val t = text?.trim().orEmpty().take(4000); if (t.isEmpty()) return null
    val url = Regex("https?://\\S+").find(t)?.value ?: return Thing(id, ThingKind.TEXT, t.take(1500))
    val name = title?.trim()?.ifEmpty { null } ?: t.replace(url, "").trim().ifEmpty { null }
    return Thing.web(id, webAddress(url) ?: url, (name ?: webHost(url)).take(200), webHost(url))
}
