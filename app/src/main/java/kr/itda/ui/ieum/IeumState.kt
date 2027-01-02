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
import kr.itda.ui.cal.picture
import kr.ocrnote.ui.note.copyPicture
import kr.itda.core.Tidy
import kr.itda.core.Known
import kr.itda.core.Order
import kr.itda.core.Shape
import kr.itda.core.arranged
import kr.itda.core.Look
import kr.itda.core.bridged
import kr.itda.core.chained
import kr.itda.core.clumps
import kr.itda.core.evened
import kr.itda.core.gathered
import kr.itda.core.kin
import kr.itda.core.lined
import kr.itda.core.opened
import kr.itda.core.plain
import kr.itda.core.pushed
import kr.itda.core.ranked
import kr.itda.core.stacked
import kr.itda.core.tall
import kr.itda.core.starred
import kr.itda.core.wires
import kr.itda.core.DeskItem
import kr.itda.core.DeskOf
import kr.itda.core.Did
import kr.itda.core.Dim
import kr.itda.core.Ieum
import kr.itda.core.IeumDesk
import kr.itda.core.InkLine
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
import kr.itda.ui.cal.todo
import kr.itda.core.Twig
import kr.itda.core.clock
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Notice
import kr.itda.ui.cal.Sheet
import kr.itda.ui.cal.Target
import kr.ocrnote.ui.note.BoardPen

/** 판에서 쥔 것. S펜도 이것을 따른다 */
enum class Hand(val label: String) { MOVE("손"), LASSO("올가미"), PEN("펜") }
/** 판 위에 뜨는 창: 정렬, 도구 줄 고치기, 카드 찾기 */
enum class Aid { SORT, TOOLS, FIND }
/** 여행판의 세 쪽 */
enum class Tour(val label: String) { PAST("지난 여행 지도"), PLAN("계획판"), MEMORY("추억판") }
/** 가져올 곳 */
enum class Source(val label: String) { CAL("달력"), WRITE("메모"), PHOTO("사진"), NOTE("노트"), VIEW("문서"), NET("인터넷"), SIGHT("명소"), BOX("모은 것") }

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
    /** 손이 아니라 앱이 맞춘 자리다. 배율을 알리지 않는다 */
    var led = false; private set
    fun move(d: Offset) { whole = false; x += d.x; y += d.y }
    fun zoom(k: Float, mid: Offset) { whole = false; led = false; val was = at(mid); zoom = (zoom * k).coerceIn(.2f, 3f); x = mid.x - was.x * unit; y = mid.y - was.y * unit }
    /** 지금 보이는 곳 */
    fun view(): Room { val a = at(Offset.Zero); return Room(a.x, a.y, size.width / unit, maxOf(80f, (size.height - cover) / unit)) }
    fun fit(r: Room?, top: Float = 0f, bottom: Float = 0f, most: Float = 1.3f, /** 오른쪽에 뜬 창이 가린 폭 */ right: Float = 0f) {
        if (r == null || size.width == 0) return
        val h = (size.height - cover - (top + bottom) * density).coerceAtLeast(80f); val z = minOf((size.width / density - right).coerceAtLeast(120f) / (r.w + 48), h / density / (r.h + 48), most).coerceIn(.2f, 3f)
        whole = true; zoom = z; x = (size.width - right * density) / 2f - r.mid.x * unit; y = top * density + h / 2 - r.mid.y * unit
    }
    fun home() { zoom = 1f; x = 0f; y = 0f }
    /** 이 자리가 [all]에서 읽을 수 있는 크기로 다 들어오는지 */
    fun reads(all: Room, top: Float, bottom: Float) = minOf(size.width / density / (all.w + 48), (size.height / density - top - bottom) / (all.h + 48)) >= READ
    /** [r]을 읽을 수 있는 크기로 가운데 둔다. 빈 곳이 많이 보이면 [all] 쪽으로 당긴다 */
    fun read(r: Room, all: Room, top: Float, bottom: Float) {
        val w = size.width / density; val h = size.height / density - top - bottom
        whole = false; led = true; zoom = minOf(1f, w / (r.w + 32), h / (r.h + 32)).coerceAtLeast(READ)
        fun put(mid: Float, a: Float, b: Float, room: Float): Float { val half = room / 2 / zoom; val lo = a - 24 + half; val hi = b + 24 - half; return if (lo > hi) (a + b) / 2 else mid.coerceIn(lo, hi) }
        x = size.width / 2f - put(r.mid.x, all.x, all.right, w) * unit; y = (top + h / 2) * density - put(r.mid.y, all.y, all.bottom, h) * unit
    }
    private companion object { const val READ = .8f }
    fun set(z: Float, a: Float, b: Float) { whole = false; led = true; zoom = z.coerceIn(.2f, 3f); x = a; y = b }
    /** [r]이 위쪽 [free] 높이 안에 보이는 자리: 배율과 x, y */
    fun above(r: Room, free: Float, top: Float = 24f): FloatArray { val z = (free / density - 36) .div(r.h).coerceIn(.5f, .8f); val u = z * density; return floatArrayOf(z, size.width / 2f - r.mid.x * u, minOf(top * density, free - 12 * density - r.h * u) - r.y * u) }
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
    fun show(l: List<Ieum>) { pad.show(l.firstOrNull { it.id == Ieum.SCRATCH }); box = l.firstOrNull { it.id == Ieum.BOX } ?: Ieum(Ieum.BOX, "모은 것"); all = l.filter { it.id != Ieum.BOX && it.id != Ieum.SCRATCH }; ready = true; if (id != null && now == null) close(); want?.let { want = null; reopen(it) } }
    /** 어느 탭에서나 뜨는 낙서장 */
    val pad = Scratch(this) { save(listOf(it), emptyList()) }
    val live: List<Ieum> get() = all.filter { it.trashed == null }.sortedWith(compareByDescending<Ieum> { it.pinned }.thenByDescending { it.touched })
    val gone: List<Ieum> get() = all.filter { it.trashed != null }.sortedByDescending { it.trashed }

    // ---- 보고 있는 화면
    var id by mutableStateOf<String?>(null); private set
    val now: Ieum? get() = all.firstOrNull { it.id == id }
    var page by mutableIntStateOf(0); private set
    val pan: Pan get() = now?.let { it.pans.getOrElse(page) { _ -> it.pans.first() } } ?: Pan("판 1")
    var mapOn by mutableStateOf(false)
    var hand by mutableStateOf(Hand.MOVE)
    private var one by mutableStateOf<String?>(null)
    /** 고른 카드나 그룹 하나. 다시 고르면 함께 고른 것과 열린 메뉴는 풀린다 */
    var sel: String?
        get() = one
        set(x) { one = x; many = emptyList(); menu = ""; firm = false; if (x != null) cords = emptyList() }
    /** 함께 고른 카드. 둘 이상일 때만 쓴다 */
    var many by mutableStateOf(emptyList<String>()); private set
    /** 꾹 눌러 골랐다. 다른 카드를 누르면 크게 보지 않고 더한다 */
    private var firm by mutableStateOf(false)
    /** 여러 개를 고르는 중. 판의 모든 카드에 체크 자리가 보인다 */
    val picking get() = (asking || firm && (many.isNotEmpty() || sel != null)) && !mapOn && !quiet && hand == Hand.MOVE
    /** 도구 줄의 고르기를 눌렀다. 아무것도 안 골라도 체크 자리가 보이고, 끝내기 전에는 이어진다 */
    var asking by mutableStateOf(false)
    /** 판 위에 뜬 창 */
    var aid by mutableStateOf<Aid?>(null)
    /** 그 창이 가린 자리(dp). 아래에 있으면 높이, 옆에 있으면 폭이다 */
    var aidLow by mutableFloatStateOf(0f); var aidSide by mutableFloatStateOf(0f)
    /** 고른 이음 선 */
    var cords by mutableStateOf(emptyList<Pair<String, String>>())
    var cord: Pair<String, String>?
        get() = cords.firstOrNull()
        set(x) { if (x != null || cords.isNotEmpty()) menu = ""; cords = listOfNotNull(x) }
    /** 메뉴 안에서 펼친 것: link, star, tidy, size, color */
    var menu by mutableStateOf("")
    /** 선의 이름을 쓰는 중 */
    var lining by mutableStateOf(false)
    /** 카드가 옮겨 가기 전의 자리. 새 자리로 미끄러지는 동안만 있다 */
    var glide by mutableStateOf<Map<String, Pt>?>(null)
    /** 색을 고르는 카드 */
    var coloring by mutableStateOf<String?>(null)
    /** 묶을 날을 고르는 카드 */
    var tying by mutableStateOf<String?>(null)
    /** 빈 곳을 꾹 누른 자리. 복사해 둔 그림이 있으면 여기에 붙여넣기가 뜬다 */
    var spot by mutableStateOf<Pt?>(null)
    /** 크기를 바꾸는 동안 보이는 모습. 손을 떼면 저장한다 */
    var trial by mutableStateOf<Ieum?>(null)
    /** 책상을 보고 있다. 아니면 판이다 */
    var deskOn by mutableStateOf(false)
    /** 책상에서 노트만 본다. 아니면 문서나 나란히다 */
    var noteOnly by mutableStateOf(false)
    /** PDF를 고르는 창을 연다. 책상이 준다 */
    var importPdf: () -> Unit = {}
    /** 휴대폰에서 파일을 펼쳤다 */
    var files by mutableStateOf(false)
    /** 노트의 펜. 앱이 준다 */
    var pen by mutableStateOf<BoardPen?>(null)
    /** 단추를 모두 숨기고 보기만 한다 */
    var quiet by mutableStateOf(false)
    private var source by mutableStateOf<Source?>(null)
    /** 넣기에서 보고 있는 곳. 닫으면 전체 화면도 풀린다 */
    var panel: Source?
        get() = source
        set(x) { if (x == null) full = false; source = x }
    /** 넣기를 화면 가득 폈다. 무엇을 끌면 비켜나고, 놓으면 원래 크기로 돌아온다 */
    var full by mutableStateOf(false)
    /** 휴대폰에서 가져오기를 크게 편다 */
    var tall by mutableStateOf(false)
    /** 웹을 아래로 읽는 동안 창의 줄들이 비켜난다 */
    var away by mutableStateOf(false)
    /** 비켜난 만큼(0~1)과 비켜나는 줄들의 높이 */
    internal val aside = androidx.compose.animation.core.Animatable(0f); internal val bars = IntArray(3)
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
    private val ahead = HashMap<String, ArrayDeque<Ieum>>()
    private var steps by mutableIntStateOf(0)
    val canUndo: Boolean get() { steps; return past[id]?.isNotEmpty() == true }
    val canRedo: Boolean get() { steps; return ahead[id]?.isNotEmpty() == true }

    // ---- 여행
    /** 풍경첩과 사진. 앱이 준다 */
    var sights: kr.itda.data.Sights? = null; var finder: kr.itda.data.Finder? = null
    /** 여행 목록을 보고 있다 */
    var going by mutableStateOf(false)
    /** 링크 모음을 보고 있다 */
    var linking by mutableStateOf(false)
    /** 목록에서 풍경첩을 보고 있다 */
    var album by mutableStateOf(false)
    /** 펴 둔 판의 여행. 여행판이 아니면 null */
    val trip: kr.itda.core.Trip? get() = id?.takeIf { it.startsWith(TRIP) }?.let { k -> sights?.trips?.firstOrNull { TRIP + it.id == k } }
    var tour by mutableStateOf(Tour.PLAN); private set
    fun turnTour(x: Tour) { tour = x; calm(); panel = null; mapOn = false; if (x != Tour.PAST) page = if (x == Tour.MEMORY) 1 else 0 }
    /** 여행을 열거나 지난 것으로 둔다. 되돌리기에는 넣지 않는다 */
    fun keep(x: Ieum) = put(listOf(x))
    fun drop(x: String) = put(emptyList(), listOf(x))

    fun open(i: String, flash: Set<String> = emptySet()) {
        val x = all.firstOrNull { it.id == i } ?: return
        if (id != i) { unbare(); id = i; page = 0; cams.keys.removeAll { it.startsWith("$i|") } }
        if (flash.isNotEmpty()) x.pans.indexOfFirst { p -> flash.any { it in p } }.let { if (it >= 0) page = it }
        calm(); panel = null; mapOn = flash.isEmpty() && s.prefs.ties.mapFirst && x.map != null; this.flash = flash
        // 책상을 쓴 적이 없고 판에 놓인 것이 있으면 예전 이음판이다. 판부터 보인다
        deskOn = flash.isEmpty() && if (x.desk.empty) x.pans.all { it.empty } && x.map == null else !x.desk.board
        noteOnly = x.desk.doc == null && x.desk.note != null
        trip?.let { t -> deskOn = false; mapOn = false; if (flash.isEmpty()) turnTour(if (t.lastDay < s.today.toEpochDay() || s.today.toEpochDay() in t && page == 1) Tour.MEMORY else Tour.PLAN) else tour = if (page == 1) Tour.MEMORY else Tour.PLAN }
    }
    private fun calm() { asking = false; aid = null; sel = null; cord = null; coloring = null; tying = null; trial = null; hand = Hand.MOVE; pick = emptyList(); quiet = false; pre = null; spreading = null; naming = null; lining = false; glide = null; big = null; files = false; tall = false; shown = null; onlyUnsure = false }
    fun close() { unbare(); id = null; panel = null; calm() }
    fun turn(p: Int) { page = p; calm() }
    fun look(map: Boolean) { mapOn = map; calm(); if (map) panel = null }
    /** 뒤로. 열린 것이 있으면 그것부터 닫는다 */
    fun back(): Boolean {
        when {
            big != null -> big = null
            naming != null -> unname()
            lining -> lining = false
            files -> files = false
            pre != null -> pre = null
            spreading != null -> spreading = null
            quiet -> quiet = false
            pick.isNotEmpty() -> pick = emptyList()
            panel == Source.NET && webBack?.invoke() == true -> {}
            full -> full = false
            panel != null -> { panel = null; tall = false; tying = null }
            coloring != null -> coloring = null
            aid != null -> aid = null
            menu != "" -> menu = ""
            asking -> { asking = false; sel = null }
            sel != null || cord != null || many.isNotEmpty() -> { sel = null; cord = null }
            hand != Hand.MOVE -> hand = Hand.MOVE
            shown != null -> { shown = null; onlyUnsure = false }
            id != null -> close()
            going -> going = false
            linking -> linking = false
            else -> return false
        }
        return true
    }

    /** 이음에서 나가기 전에 닫을 것이 열려 있다 */
    val layered: Boolean get() = big != null || aid != null || asking || naming != null || lining || many.isNotEmpty() || files || pre != null || spreading != null || quiet || pick.isNotEmpty() || panel != null || sel != null || cord != null || hand != Hand.MOVE || shown != null

    // ---- 고치기와 되돌리기
    private fun put(l: List<Ieum>, gone: List<String> = emptyList()) { val ids = l.mapTo(HashSet()) { it.id } + gone; if (Ieum.BOX in ids) box = l.first { it.id == Ieum.BOX }; all = all.filter { it.id !in ids } + l.filter { it.id != Ieum.BOX }; save(l, gone) }
    private fun stamp() = System.currentTimeMillis()
    /** 다른 기기의 것이 섞였다. 되돌리기는 판 전체를 옛 모습으로 바꾸므로 그 이음의 것은 비운다 */
    fun landed(ids: Set<String>) { ids.forEach { past.remove(it); ahead.remove(it) }; steps++ }
    fun edit(say: String? = null, f: (Ieum) -> Ieum) {
        val was = now ?: return; val raw = f(was).swept()
        // 끊어진 선의 모습은 버리고, 알아서 줄 서는 그룹은 다시 세운다
        val new = if (raw.pans === was.pans) raw else raw.copy(pans = raw.pans.mapIndexed { k, p -> val q = if (p.looks.keys.all { it in p.lines }) p else p.tidy(); if (q.rows.isEmpty()) q else IeumDesk(raw.things, sizes).ranked(q, was.pans.getOrNull(k)) }); if (new == was) return
        past.getOrPut(was.id) { ArrayDeque() }.let { it += was; if (it.size > 100) it.removeFirst() }; ahead.remove(was.id); steps++
        put(listOf(new.copy(touched = stamp())))
        if (say != null) s.notice = Notice(say) { undo() }
    }
    fun undo() = step(past, ahead, "되돌릴 것이 없어요")
    fun redo() = step(ahead, past, "다시 할 것이 없어요")
    private fun step(from: HashMap<String, ArrayDeque<Ieum>>, to: HashMap<String, ArrayDeque<Ieum>>, none: String) {
        val cur = now ?: return; val was = from[cur.id]?.removeLastOrNull(); steps++; if (was == null) { s.notice = Notice(none); return }
        to.getOrPut(cur.id) { ArrayDeque() } += cur; sel = null; cord = null; lining = false; glide = null; put(listOf(was.copy(desk = cur.desk, touched = stamp()))); if (page > was.pans.lastIndex) page = 0; if (was.map == null) { list = false; shown = null }
    }
    private fun editPan(say: String? = null, f: (Pan, IeumDesk) -> Pan) = edit(say) { i -> i.pan(page) { f(it, IeumDesk(i.things, sizes)) } }
    /** 책상의 것은 판의 되돌리기에 넣지 않는다. 알림의 되돌리기로 바로 앞만 되돌린다 */
    fun desk(say: String? = null, f: (DeskOf) -> DeskOf) {
        val was = now ?: return; val new = f(was.desk); if (new == was.desk) return
        put(listOf(was.copy(desk = new, touched = stamp())))
        if (say != null) s.notice = Notice(say) { all.firstOrNull { it.id == was.id }?.let { put(listOf(it.copy(desk = was.desk.copy(log = it.desk.log)))) } }
    }
    fun did(text: String, ref: String? = null, page: String? = null, doc: Boolean = false) = desk { it.did(Did(stamp(), text, ref, page, doc)) }
    /** 책상과 판을 오간다. 다음에 열 때도 그대로다 */
    /** 나란히의 오른쪽을 이음판이나 노트로 바꾼다 */
    fun turnBeside(on: Boolean) { if (now?.desk?.beside == on) return; calm(); panel = null; mapOn = false; desk { it.copy(beside = on) } }
    /** 나란히 편 문서에서 온 카드인지 보고, 그렇다면 그 자리로 간다 */
    var tapped: ((Thing) -> Boolean)? = null
    /** 놓인 카드를 찾아가 반짝인다 */
    fun point(x: String) { val at = now?.pans?.indexOfFirst { x in it.spots } ?: -1; if (at < 0) return; if (at != page) turn(at); sel = null; flash = setOf(x); showFlash() }
    fun turnDesk(on: Boolean) { if (deskOn == on) return; deskOn = on; calm(); panel = null; mapOn = false; desk { it.copy(board = !on) } }
    /** 노트나 문서를 이 프로젝트에 담고 편다. 원본은 Note와 Viewer에 그대로 있다 */
    fun take(ref: String, doc: Boolean, name: String) = desk { d ->
        val x = d.with(DeskItem(ref, doc, name, d[ref]?.folder, stamp())); val y = if (doc) x.copy(doc = ref) else x.copy(note = ref)
        if (d[ref] == null) y.did(Did(stamp(), if (doc) "문서를 담음" else "노트를 담음", ref, null, doc)) else y
    }
    fun newId() = UUID.randomUUID().toString().take(12)

    // ---- 이음 목록
    fun make(name: String? = null): Ieum {
        val used = all.mapTo(HashSet()) { it.name }; val base = name ?: "새 이음"
        val called = if (base !in used) base else generateSequence(2) { it + 1 }.map { "$base $it" }.first { it !in used }
        val t = stamp(); return Ieum(UUID.randomUUID().toString(), called, made = t).also { put(listOf(it)) }
    }
    /** 새 판을 연다. [src]가 있으면 그곳부터 펴 준다 */
    fun start(src: Source? = null) { val x = make(); open(x.id); deskOn = false; mapOn = false; desk { it.copy(board = true) }; panel = src; if (panel == Source.CAL) day = s.today; bare = now }
    /** 방금 만든 빈 판. 아무것도 놓지 않고 이름도 그대로면 나갈 때 치운다 */
    private var bare: Ieum? = null
    private fun unbare() { val f = bare ?: return; bare = null; val x = all.firstOrNull { it.id == f.id } ?: return; if (x.copy(touched = f.touched, desk = f.desk) == f && (x.desk == f.desk || x.desk.empty)) { put(emptyList(), listOf(f.id)); past.remove(f.id); ahead.remove(f.id) } }
    /** 빈 프로젝트를 책상에서 시작한다 */
    fun project() { val x = make("새 프로젝트"); open(x.id); deskOn = true; noteOnly = false; s.sheet = Sheet.IeumName(x.id) }
    /** 일정과 거기에 이은 것으로 새 이음을 만든다 */
    fun fromEvent(id: String, name: String) { val x = make(name.ifBlank { null }); open(x.id); deskOn = false; mapOn = false; place(listOf(Thing.of(ThingKind.EVENT, id, name)), ties = true) }
    fun rename(i: String, name: String) { val x = all.firstOrNull { it.id == i } ?: return; if (name.isNotBlank() && name != x.name) { put(listOf(x.copy(name = name.trim()))); sights?.let { v -> v.trips.firstOrNull { TRIP + it.id == i }?.let { v.set(it.copy(name = name.trim())) } } } }
    fun pin(i: String) { all.firstOrNull { it.id == i }?.let { put(listOf(it.copy(pinned = !it.pinned))) } }
    fun copy(i: String) { val x = all.firstOrNull { it.id == i } ?: return; val t = stamp(); put(listOf(x.copy(id = UUID.randomUUID().toString(), name = "${x.name} 복사본", pinned = false, made = t, touched = t))); s.notice = Notice("복제했어요") }
    fun trash(i: String) { val x = all.firstOrNull { it.id == i } ?: return; put(listOf(x.copy(trashed = stamp()))); if (id == i) close(); s.notice = Notice("휴지통으로 옮겼어요. 일정과 자료는 그대로 있어요") { restore(i) } }
    /** 여럿을 한꺼번에. 되돌리면 모두 돌아온다 */
    fun trash(l: List<String>) { val k = all.filter { it.id in l && it.trashed == null }; if (k.isEmpty()) return; val t = stamp(); put(k.map { it.copy(trashed = t) }); s.notice = Notice("${k.size}개를 휴지통으로 옮겼어요") { val ids = k.mapTo(HashSet()) { it.id }; put(all.filter { it.id in ids }.map { it.copy(trashed = null) }) } }
    fun restore(i: String) { all.firstOrNull { it.id == i }?.let { put(listOf(it.copy(trashed = null))) } }
    fun erase(i: String) { all.firstOrNull { it.id == i }?.let { x -> put(emptyList(), listOf(i)); past.remove(i); s.notice = Notice("완전히 지웠어요") { put(listOf(x)) } } }
    fun addPan() { edit { it.copy(pans = it.pans + Pan("판 ${it.pans.size + 1}")) }; now?.let { turn(it.pans.lastIndex) } }
    fun dropPan() { val i = now ?: return; if (i.pans.size < 2) return; val at = page; page = 0; edit("${i.pans[at].name}을 지웠어요") { it.copy(pans = it.pans.filterIndexed { k, _ -> k != at }) } }

    // ---- 모은 것
    val waiting: List<Thing> get() = box.things.values.filter { t -> live.none { it.holds(t.id) } }.reversed()
    fun gather(l: List<Thing>, say: Boolean = true) { put(listOf(l.fold(box) { b, t -> b.with(t) })); if (say) s.notice = Notice("모은 것에 넣었어요. 이음에서 판에 놓을 수 있어요") }
    /** 다른 곳으로 옮겨서 알리지 않고 뺀다 */
    fun unbox(l: List<Thing>) = put(listOf(box.copy(things = box.things - l.mapTo(HashSet()) { it.id })))
    fun forget(l: List<Thing>) { val was = box; put(listOf(box.copy(things = box.things - l.mapTo(HashSet()) { it.id }))); s.notice = Notice("모은 것에서 뺐어요") { put(listOf(was)) } }

    // ---- 놓기
    /**
     * 판에 놓는다. [at]이 카드 위면 그 카드에 이어진다. 이미 있는 것은 반짝여서 알린다.
     * 빈 판에 일정을 놓으면 그 일정에 이어 둔 것도 함께 온다.
     */
    fun place(l: List<Thing>, at: Pt? = null, group: String? = null, ties: Boolean = pan.empty) {
        val i = now ?: return; if (l.isEmpty()) return
        val new = l.distinctBy { it.id }.filter { it.id !in pan.spots }
        // 가져온 뒤에는 언제나 손이다. 바로 옮기고 이을 수 있다
        pick = emptyList(); sel = null; hand = Hand.MOVE
        if (new.isEmpty()) { flash = l.mapTo(HashSet()) { it.id }; showFlash(); s.notice = Notice("이미 판에 있어요. 반짝이는 카드예요"); return }
        val view = camera().view(); val g = if (group != null && new.size > 1) Thing(newId(), ThingKind.GROUP, group, color = pan.groups.size % IeumDesk.FIRST) else null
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
        did(if (lit.size > 1) "판에 ${lit.size}개 놓음" else "판에 ‘${brief(title(l.first()).ifBlank { l.first().from.ifBlank { "카드" } })}’ 놓음")
        val name = tied?.let { i.things[it] ?: now?.things?.get(it) }
        s.notice = Notice(when { name != null -> "‘${brief(title(name))}’에 이어서 놓았어요"; g != null -> "${new.size}개를 그룹으로 놓았어요"; lit.size > 1 -> "${lit.size}개를 놓았어요"; else -> "판에 놓았어요" }, if (full) "판 보기" to { full = false; flash = lit; showFlash() } else null) { undo() }
    }
    /** 새로 놓은 것이 화면 밖이면 보이게 한다 */
    private fun showFlash() {
        val c = camera(); val d = IeumDesk(now?.things ?: return, sizes); val l = flash.mapNotNull { d.room(pan, pan.shown(it)) }; if (l.isEmpty()) return
        val x = l.minOf { it.x }; val y = l.minOf { it.y }; val r = Room(x, y, l.maxOf { it.right } - x, l.maxOf { it.bottom } - y); val v = c.view()
        if (r.w > v.w || r.h > v.h) c.fit(d.whole(pan), 60f, 90f) else c.show(r)
    }
    /** 끌던 것을 놓는다 */
    fun drop() { val (l, at) = held ?: return; held = null; over = null; if (!desk.contains(at)) return; val c = camera(); val o = at - desk.topLeft; if (o.y > c.size.height - c.cover) return; full = false; place(l, c.at(o)) }
    fun hover(l: List<Thing>, at: Offset) { held = l to at; val c = camera(); val o = at - desk.topLeft; over = if (!desk.contains(at) || o.y > c.size.height - c.cover) null else now?.let { IeumDesk(it.things, sizes).hit(pan, c.at(o)) } }

    /** 다른 화면에서 고른 이음에 넣는다 */
    fun into(i: String, l: List<Thing>, go: Boolean = false) {
        val x = all.firstOrNull { it.id == i } ?: return; val p = x.pans.first(); val new = l.filter { it.id !in p.spots }
        val y = new.fold(x) { a, t -> a.with(t) }; val d = IeumDesk(y.things, sizes); val r = d.whole(p)
        if (new.isNotEmpty()) {
            past.getOrPut(i) { ArrayDeque() } += x; ahead.remove(i); steps++
            put(listOf(y.pan(0) { d.put(p, new.map { it.id }, null, r?.let { Room(it.x - 20, it.y - 40, maxOf(it.w + 40, 620f), it.h + 400) } ?: Room(0f, 0f, 700f, 900f)).pan }.copy(touched = stamp())))
        }
        val ids = l.mapTo(HashSet()) { it.id }
        fun see() { s.sheet = null; s.tab = 4; open(i, ids) }
        if (go) see() else s.notice = Notice(if (new.isEmpty()) "이미 ‘${x.name}’에 있어요" else "‘${x.name}’에 넣었어요", "판 보기" to { see() })
    }

    // ---- 판 고치기
    fun move(ids: List<String>, dx: Float, dy: Float) { val old = pan; editPan { p, d ->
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
        // 카드 하나가 그룹에 들거나 나왔으면 알린다
        val x = ids.singleOrNull() ?: return; val a = old.groupOf(x); val b = pan.groupOf(x); if (a != b) s.notice = Notice(if (b == null) "그룹에서 뺐어요" else "‘${now?.get(b)?.let(::title).orEmpty().ifBlank { "이름 없는" }}’ 그룹에 넣었어요") { undo() }
    }

    // ---- 여러 개 고르기
    /** 꾹 누르거나 두른 것을 고른다. 한 그룹에 든 것을 모두 골랐으면 그 그룹을 고른 것이다 */
    fun choose(l: Collection<String>) {
        val lab = pan.groups.keys.mapNotNullTo(HashSet()) { d_label(it) }; val c = l.distinct().filter { it in pan && it !in lab }; val g = pan.groups.entries.firstOrNull { it.value.size > 1 && it.value.toSet() == c.toSet() }?.key
        if (lead !in c) lead = c.lastOrNull(); cord = null; coloring = null; if (c.size < 2 || g != null) sel = g ?: c.firstOrNull() else { sel = null; many = c }; firm = true
    }
    /** 고른 카드들. 그룹을 골랐으면 든 카드다 */
    val chosen: List<String> get() = many.ifEmpty { sel?.let { pan.groups[it] ?: listOf(it) }.orEmpty() }
    private fun toggle(x: String) { if (x !in chosen) lead = x;  val l = pan.groups[x] ?: listOf(x); val had = chosen; choose(if (had.containsAll(l)) had - l.toSet() else had + l) }
    /** 올가미로 두른 카드를 고른다. 두른 것이 없으면 false */
    fun roped(loop: List<Pt>): Boolean {
        val d = IeumDesk(now?.things ?: return false, sizes); val l = pan.seen.filter { d.room(pan, it)!!.mid.within(loop) } + pan.shut.filter { d.room(pan, it)?.mid?.within(loop) == true }.flatMap { pan.groups.getValue(it) }
        if (l.isEmpty()) { s.notice = Notice("둘러진 카드가 없어요"); return false }; hand = Hand.MOVE; s.notice = null; choose(l); return true
    }
    /** 자리가 바뀌는 고치기. 카드가 새 자리로 미끄러진다 */
    private fun slide(say: String? = null, f: (Pan, IeumDesk) -> Pan) { val was = pan.spots; editPan(say, f); if (pan.spots != was) glide = was }
    /** 올가미를 골랐을 때의 말. 겹쳐 있으면 펼치기를 알려 준다 */
    fun ropeHint(): String { val d = IeumDesk(now?.things.orEmpty(), sizes); val r = pan.seen.mapNotNull { d.room(pan, it) }; return if (r.indices.any { a -> (0 until a).any { b -> r[a].near(r[b], 0f) } }) "겹쳐 있어 두르기 어려워요. 펼치기를 눌러 보세요" else "카드를 둥글게 둘러 보세요" }
    private fun wide() = camera().size.let { if (it.width > it.height) 2.6f else 1.2f }
    /** 고른 것을 그룹으로 만들고 이름을 묻는다. 펼쳐 둔 판이면 바로 줄을 세운다 */
    fun bunch() {
        val l = chosen; if (l.size < 2) return; val used = pan.groups.keys.mapNotNull { now?.get(it)?.color }; val g = Thing(newId(), ThingKind.GROUP, color = (0 until IeumDesk.HUES).firstOrNull { it !in used } ?: 0); val was = pan.spots; val k = wide()
        edit { x -> val y = x.with(g); y.pan(page) { p -> val q = p.copy(groups = p.groups.mapValues { (_, m) -> m - l.toSet() } + (g.id to l)).tidy(); if (q.home.isEmpty()) q else IeumDesk(y.things, sizes).let { d -> val s = d.stacked(q, g.id, l.minOf { q.spots.getValue(it).x }, l.minOf { q.spots.getValue(it).y }); d.pushed(s, d.clumps(s), 36f, k) } } }
        if (pan.spots != was) glide = was; sel = g.id; naming = g.id
    }
    /** 펼쳐 둔 판에서 그룹의 이름을 정했으면 이어서 두른다 */
    private fun again(x: String?) { if (pan.home.isNotEmpty() && x in pan.groups && !mapOn) { sel = null; hand = Hand.LASSO; s.notice = Notice("이어서 둘러 보세요. 다 했으면 모으기를 누르세요") } }
    fun line(how: Tidy) { shape = null; val l = chosen; if (few(l)) return; slide { p, d -> d.lined(p, whose(d, p, l), how) }; if (aid == Aid.SORT) fitAll() }
    // ---- 정렬 창
    /** 마지막에 고른 카드. 둥글게 놓을 때 가운데가 된다 */
    private var lead: String? = null
    var order by mutableStateOf(Order.NOW); private set
    /** 방금 세운 모양 */
    var shape by mutableStateOf<Shape?>(null); private set
    var cols by mutableIntStateOf(3); private set
    /** 고른 것이 없으면 판 전체다 */
    private fun whose(d: IeumDesk, p: Pan, l: List<String>) = if (l.isEmpty()) d.clumps(p) else d.clumps(p, l)
    private fun few(l: List<String>): Boolean { val d = IeumDesk(now?.things ?: return true, sizes); if (whose(d, pan, l).size > 1) return false; s.notice = Notice("카드를 둘 이상 골라 주세요"); return true }
    private val known get() = now.let { i -> Known({ x -> i?.get(x)?.let(::dayOf)?.toEpochDay() }, { x -> i?.get(x)?.let { t -> when (t.kind) { ThingKind.EVENT -> s.event(t.ref)?.color?.ordinal; ThingKind.GROUP -> t.color; else -> pan.groupOf(x)?.let { g -> i[g]?.color } } } }) }
    /** 카드의 날짜. 날짜가 없는 것은 날짜 카드에 묶은 날을 따른다 */
    private fun dayOf(t: Thing): LocalDate? = when (t.kind) { ThingKind.SIGHT -> if (t.page != 0) LocalDate.ofEpochDay(t.page.toLong()) else null; ThingKind.EVENT -> s.event(t.ref)?.day; ThingKind.TODO -> s.todo(t.ref)?.day; ThingKind.WORK -> s.records.firstOrNull { it.id == t.ref }?.day; ThingKind.MEMO -> s.memo(t.ref)?.let { it.day ?: it.written }; ThingKind.DATE -> t.ref?.let { runCatching { LocalDate.parse(it) }.getOrNull() }; else -> null }
        ?: pan.lines.firstNotNullOfOrNull { (a, b) -> (if (a == t.id) b else if (b == t.id) a else null)?.let { now?.get(it) }?.takeIf { it.kind == ThingKind.DATE }?.let(::dayOf) }
    fun sorting(on: Boolean) { hush(); if (!on) { aid = null; return }; shape = null; cord = null; menu = ""; if (camera().size.width < 760 * camera().density) panel = null; aid = Aid.SORT }
    fun sort(by: Order) { order = by; shape?.let(::arrange) }
    fun sort(n: Int) { cols = n.coerceIn(2, 8); arrange(Shape.GRID) }
    fun arrange(how: Shape) { val l = chosen; if (few(l)) return; shape = how; val m = lead.takeIf { it in l }; val k = known
        slide { p, d -> if (how == Shape.NEAT && l.isEmpty()) d.tidy(p) else d.arranged(p, whose(d, p, l), how, order, cols, m, k) }; fitAll() }
    /** 정렬 창의 되돌리기. 고른 것은 그대로 둔다 */
    fun unsort() { val l = chosen; val was = pan.spots; shape = null; undo(); if (pan.spots != was) glide = was; if (l.isNotEmpty()) choose(l); fitAll() }
    /** 고르기를 켜고 끈다 */
    fun ask(on: Boolean) { hush(); sel = null; cord = null; asking = on; if (on) { hand = Hand.MOVE; s.notice = Notice(PICK) } }
    /** 고르기를 끝냈거나 다음으로 넘어가면 안내를 거둔다 */
    private fun hush() { if (s.notice?.text == PICK) s.notice = null }
    fun everyone() { val all = pan.seen.filter { it !in pan.groups.keys.mapNotNull(::d_label) }; if (chosen.size >= all.size) { sel = null; if (!asking) firm = false } else choose(all) }
    fun whole() = fitAll()
    /** 이 판에서 [q]가 든 카드들 */
    fun look(q: String): List<Thing> = now?.let { i -> pan.spots.keys.plus(pan.groups.keys).mapNotNull { i[it] }.filter { t -> t.kind != ThingKind.INK && kr.ocrnote.core.note.findMatch(title(t) + " " + sub(t), q) != null } }.orEmpty()
    fun showCard(x: String) { val g = pan.shown(x); val r = IeumDesk(now?.things ?: return, sizes).room(pan, g) ?: return; camera().fit(r, 60f + 0f, aidLow + 90f, 1f, aidSide); flash = setOf(x) }
    fun even(tall: Boolean) { val l = chosen; slide { p, d -> d.evened(p, l, tall) } }
    fun plain() { val l = chosen; slide { p, d -> d.plain(p, l) } }
    /** 가운데로 고른 카드에 나머지를 모두 잇는다 */
    private fun star(x: String) { val l = chosen; val had = pan.lines.size; editPan { p, d -> val c = d.clumps(p, l); d.starred(p, c, c.firstOrNull { x in it.cards }?.id ?: x) }; menu = ""; joined(had) { "‘${brief(now?.get(x)?.let(::title).orEmpty().ifBlank { "카드" })}’에서 ${it}개로 이었어요" } }
    private fun joined(had: Int, say: (Int) -> String) { val n = pan.lines.size - had; s.notice = if (n == 0) Notice("이미 이어져 있어요") else Notice(say(n)) { undo() } }
    fun chain() { val l = chosen; val had = pan.lines.size; var down = false; editPan { p, d -> val c = d.clumps(p, l); down = d.tall(p, c); d.chained(p, c) }; menu = ""; joined(had) { (if (down) "위에서 아래로" else "왼쪽에서 오른쪽으로") + " 차례대로 이었어요" } }
    fun bridge() { val l = chosen; val had = pan.lines.size; var all = 0; editPan { p, d -> val c = d.clumps(p, l).filter { it.id in p.groups }; all = c.zipWithNext().sumOf { (a, b) -> p.groups.getValue(a.id).size * p.groups.getValue(b.id).size }; d.bridged(p, c) }; menu = ""; joined(had) { "선 ${it}개로 이었어요. 카드끼리 다 이으면 ${all}개예요" } }
    fun untie() { val l = chosen; val w = IeumDesk(now?.things ?: return, sizes).wires(pan, l, true).toSet(); editPan("선 ${w.size}개를 풀었어요") { p, _ -> p.copy(lines = p.lines - w) }; menu = "" }
    fun offAll() { val l = chosen; sel = null; editPan("${l.size}개를 판에서 뺐어요. 원래 자료는 그대로예요") { p, _ -> l.fold(p) { q, x -> q.without(x) } } }
    /** 그룹을 접거나 편다 */
    fun fold(g: String) = editPan { p, _ -> p.copy(shut = if (g in p.shut) p.shut - g else p.shut + g) }
    /** 그룹에 넣으면 알아서 줄을 서게 한다 */
    fun rank(g: String) { val on = g !in pan.rows; slide(if (on) "카드를 넣으면 알아서 줄을 서요" else null) { p, _ -> p.copy(rows = if (on) p.rows + g else p.rows - g) } }
    /** 고른 선의 모습을 바꾼다 */
    fun dress(f: (Look) -> Look) = editPan { p, _ -> p.copy(looks = (p.looks + cords.filter { it in p.lines }.associateWith { f(p.look(it)) }).filterValues { it != Look() }) }
    fun cut() { val l = cords.toSet(); cord = null; editPan(if (l.size > 1) "선 ${l.size}개를 풀었어요" else "이은 것을 풀었어요") { p, _ -> p.copy(lines = p.lines - l) } }
    /** 두르기 쉽게 겹친 카드를 떼어 놓는다 */
    fun spreadOut() { val k = wide(); sel = null; cord = null; slide { p, d -> d.opened(p, k) }; hand = Hand.LASSO; s.notice = Notice("겹친 카드를 펼쳤어요. 묶을 것끼리 둘러 보세요"); fitAll() }
    fun gatherUp() { val k = wide(); sel = null; cord = null; slide("그룹끼리 모았어요") { p, d -> d.gathered(p, k) }; hand = Hand.MOVE; fitAll() }
    fun fitAll() { now?.let { camera().fit(IeumDesk(it.things, sizes).whole(pan), if (aid == null) 60f else 20f, if (aid != null && aidLow > 0) aidLow + 10f else if (pan.home.isEmpty()) 90f else 150f, right = if (aid == null) 0f else aidSide) } }

    private fun d_label(g: String) = now?.things?.get(g)?.label
    fun moving(id: String): List<String> = many.takeIf { m -> if (id in pan.groups) m.containsAll(pan.groups.getValue(id)) else id in m }?.let { m -> m + pan.groups.filterValues { m.containsAll(it) }.keys.mapNotNull { d_label(it)?.takeIf { l -> l in pan.spots } } } ?: pan.groups[id]?.let { l -> l + listOfNotNull(d_label(id)?.takeIf { it in pan.spots }) } ?: listOf(id)
    fun link(a: String, b: String) { val was = pan.lines.size; editPan { p, _ -> p.line(a, b) }; cord = null; if (pan.lines.size < was) s.notice = Notice("이은 것을 풀었어요") { undo() } }
    fun off(x: String) { sel = null; if (x in pan.groups) editPan("그룹을 풀었어요. 카드는 그대로 있어요") { p, _ -> p.without(x) } else editPan("판에서만 뺐어요. 원래 자료는 그대로 있어요") { p, _ -> p.without(x) } }
    fun mid(x: String) { sel = null; editPan("이 카드가 이 주제의 가운데가 돼요") { p, _ -> val near = p.reachOf(x); p.copy(mids = p.mids.filter { it !in near } + x) } }
    /** 묶음의 색이나 손글씨의 색을 바꾼다 */
    fun paint(x: String, c: kr.itda.core.EventColor) { coloring = null; edit { i -> val t = i.things.getValue(x); i.with(if (t.kind == ThingKind.GROUP) t.copy(color = IeumDesk.FIRST + c.ordinal) else { val v = (0xFF000000L or c.deep).toInt(); val o = i.pans[page].spots[x] ?: Pt(0f, 0f); strokes(t, o).let { l -> t.copy(color = v, lines = l.map { InkLine(it.id, it.x - o.x, it.y - o.y, BoardPen.painted(it.data, v)) }) } }) } }
    /** 단추를 모두 숨기고 판만 본다 */
    fun watch() { panel = null; asking = false; aid = null; sel = null; hand = Hand.MOVE; quiet = true }
    fun tidy() { sel = null; editPan("이은 것끼리 모아 줄을 맞췄어요") { p, d -> d.tidy(p) }; now?.let { camera().fit(IeumDesk(it.things, sizes).whole(pan), 60f, 90f) } }
    /** 글을 고친다. 메모와 할 일은 원본이 바뀐다 */
    fun name(x: String, text: String) {
        val t = now?.things?.get(x) ?: return; val v = text.trim(); if (v.isEmpty() && t.kind != ThingKind.PHOTO) return unname(); naming = null; again(x)
        // 새 메모를 처음 쓴 것이면 설정대로 Home에도 보인다
        if (t.own && t.text.isBlank() && s.prefs.ties.memoHome) { val m = s.addMemo(MemoText.toStore(v)); edit { i -> i.with(t.copy(text = v)) }; become(x, Thing.of(ThingKind.MEMO, m.id, m.title)); return }
        when (t.kind) { ThingKind.MEMO -> if (!t.own) s.saveMemo(t.ref!!, v); ThingKind.TODO -> s.todo(t.ref)?.let { s.saveTodo(it.copy(name = v)) }; else -> {} }
        edit { i -> i.with(t.copy(text = v, label = null)).let { y -> val l = t.label; if (l == null) y else y.copy(pans = y.pans.map { p -> p.without(l) }) } }
    }
    fun check(t: Thing) { s.todo(t.ref)?.let(s::finish) }
    /** 판 위의 획 하나. 자리는 판의 치수다 */
    private class Mark(val id: String, val x: Float, val y: Float, val data: String, val path: List<Float>, val color: Int)
    private fun strokes(t: Thing, o: Pt): List<Mark> = if (t.lines.size == t.ink.size) t.lines.mapIndexed { n, l -> Mark(l.id, o.x + l.dx, o.y + l.dy, l.data, t.ink[n].mapIndexed { k, v -> v + if (k % 2 == 0) o.x else o.y }, t.color) }
        else t.ink.mapIndexedNotNull { n, l -> BoardPen.old("${t.id}-$n", l.mapIndexed { k, v -> v + if (k % 2 == 0) o.x else o.y }, OLD_INK)?.let { Mark(it.id, it.x, it.y, it.data, it.path, it.color) } }
    /** 판에 쓴 모든 획. 노트의 펜에 넘긴다 */
    fun inkOf(i: Ieum, p: Pan): List<BoardPen.Line> = p.spots.entries.filter { p.shown(it.key) == it.key }.flatMap { (k, o) -> i[k]?.takeIf { it.kind == ThingKind.INK }?.let { strokes(it, o) }.orEmpty() }.map { BoardPen.Line(it.id, it.x, it.y, it.data, FloatArray(0), it.path, it.color) }
    fun strokeIds(x: String): List<String> = now?.get(x)?.let { t -> if (t.kind != ThingKind.INK) emptyList() else if (t.lines.size == t.ink.size) t.lines.map { it.id } else t.ink.indices.map { "$x-$it" } }.orEmpty()
    private fun inked(id: String, was: Thing?, l: List<Mark>): Pair<Thing, Pt> {
        val x = l.minOf { m -> m.path.filterIndexed { k, _ -> k % 2 == 0 }.min() }; val y = l.minOf { m -> m.path.filterIndexed { k, _ -> k % 2 == 1 }.min() }
        return (was ?: Thing(id, ThingKind.INK)).copy(color = l[0].color, ink = l.map { m -> m.path.mapIndexed { k, v -> round(v - if (k % 2 == 0) x else y) } }, lines = l.map { InkLine(it.id, it.x - x, it.y - y, it.data) }) to Pt(x, y)
    }
    private var chunk: String? = null; private var chunkAt = 0L
    /**
     * 노트의 펜으로 쓰거나 지웠다. 잇달아 가까이 쓴 획은 한 덩어리가 되어 함께 움직인다.
     * 카드를 둘 넘게 둘러 그으면 묶음이 되고, 이름 없는 묶음 위쪽에 쓰면 그 이름이 된다.
     */
    fun wrote(gone: Set<String>, added: List<BoardPen.Line>) {
        val i = now ?: return; val d = IeumDesk(i.things, sizes); val home = HashMap<String, String>(); val all = HashMap<String, MutableList<Mark>>()
        pan.spots.forEach { (k, o) -> i[k]?.takeIf { it.kind == ThingKind.INK }?.let { t -> all[k] = strokes(t, o).toMutableList().also { l -> l.forEach { home[it.id] = k } } } }
        val one = added.singleOrNull()?.takeIf { gone.isEmpty() && it.id !in home }
        if (one != null && pen?.shaping != true && surround(one.path.chunked(2).map { Pt(it[0], it[1]) }, d)) return
        val touched = LinkedHashSet<String>(); val from = LinkedHashSet<String>(); var fresh: String? = null
        gone.forEach { g -> home[g]?.let { h -> all.getValue(h).removeAll { it.id == g }; touched += h; from += h } }
        for (a in added) {
            val m = Mark(a.id, a.x, a.y, a.data, a.path, a.color); val h = home[a.id]
            if (h != null) { all.getValue(h).let { l -> l[l.indexOfFirst { it.id == a.id }] = m }; touched += h; continue }
            val b = a.box; fun close(k: String, by: Float) = room(d, k)?.near(Room(b[0], b[1], b[2] - b[0], b[3] - b[1]), by) == true
            // 지우개로 나뉜 조각은 있던 덩어리에 남는다
            val to = from.firstOrNull { close(it, 4f) } ?: from.firstOrNull() ?: chunk?.takeIf { it in all && stamp() - chunkAt < 3500 && close(it, 46f) } ?: fresh ?: newId().also { fresh = it }
            all.getOrPut(to) { mutableListOf() } += m; touched += to; if (from.isEmpty()) { chunk = to; chunkAt = stamp() }
        }
        if (touched.isEmpty()) return
        val named = fresh?.let { _ -> val q = added.first(); pan.groups.keys.firstOrNull { k -> i[k].let { it != null && it.text.isBlank() && it.label == null } && d.room(pan, k)!!.let { r -> q.x in r.x - 10..r.right + 10 && q.y in r.y - 30..r.y + 60 } } }
        edit { x -> var y = x
            for (k in touched) { val l = all[k].orEmpty()
                y = if (l.isEmpty()) y.copy(things = y.things.mapValues { (_, t) -> if (t.label == k) t.copy(label = null) else t }).pan(page) { it.without(k) }
                else { val (t, o) = inked(k, x[k], l); y.with(t).pan(page) { p -> p.copy(spots = p.spots + (k to o)) } } }
            if (named != null) y.with(y.things.getValue(named).copy(label = fresh)) else y }
    }
    private fun room(d: IeumDesk, k: String) = d.room(pan, k)
    /** 카드를 둘 넘게 둘러 그었으면 묶는다 */
    private fun surround(line: List<Pt>, d: IeumDesk): Boolean {
        if (line.size < 2 || !closed(line)) return false; val i = now ?: return false
        val inside = pan.seen.filter { i[it]?.kind != ThingKind.INK && d.room(pan, it)!!.mid.within(line) }; if (inside.size < 2) return false
        val g = Thing(newId(), ThingKind.GROUP, color = pan.groups.size % IeumDesk.FIRST)
        edit { x -> x.with(g).pan(page) { p -> p.copy(groups = p.groups.mapValues { (_, l) -> l - inside.toSet() } + (g.id to inside)).tidy() } }
        s.notice = Notice("${inside.size}개를 그룹으로 만들었어요. 위쪽에 이름을 쓸 수 있어요") { undo() }; return true
    }
    private fun round(v: Float) = (v * 10).toInt() / 10f
    private fun closed(l: List<Pt>): Boolean { var len = 0f; for (k in 1 until l.size) len += dist(l[k - 1], l[k]); return len > 260 && dist(l.first(), l.last()) < len * .22f }
    /** 이 자리에 있는 것. 손글씨의 빈 곳은 뒤의 카드에 양보한다 */
    fun hit(d: IeumDesk, at: Pt): String? {
        val h = d.hit(pan, at) ?: return null; val i = now ?: return h; if (i[h]?.kind != ThingKind.INK) return h; val s0 = pan.spots.getValue(h)
        if (i[h]!!.ink.any { l -> (0 until l.size - 1 step 2).any { dist(Pt(l[it] + s0.x, l[it + 1] + s0.y), at) < 16 } }) return h
        return pan.seen.reversed().firstOrNull { i[it]?.kind != ThingKind.INK && d.room(pan, it)?.has(at) == true } ?: h
    }
    /** 이 자리를 지나는 이음 선 */
    fun cordAt(d: IeumDesk, at: Pt, reach: Float): Pair<String, String>? = d.wires(pan).firstOrNull { (_, w) -> (0..60).any { dist(w.at(it / 60f), at) < reach } }?.first
    /** 지우개가 지나간 자리의 선과 묶음을 지운다. 글씨는 노트의 지우개가 지운다 */
    fun rub(at: Pt) {
        val i = now ?: return; val p = pan; val d = IeumDesk(i.things, sizes)
        if (d.hit(p, at).let { it != null && it in p.spots }) return
        val line = cordAt(d, at, 12f)
        if (line != null) { edit { x -> x.pan(page) { it.copy(lines = it.lines - line) } }; return }
        // 묶음은 테두리를 지우면 풀린다
        p.groups.keys.firstOrNull { g -> d.room(p, g)!!.let { it.has(at, 8f) && !it.has(at, -8f) } }?.let { g -> edit { x -> x.pan(page) { it.without(g) } } }
    }

    // ---- 크기
    /** [side]는 끄는 곳이다. 모서리(C)는 모두 같은 배수로, 옆(L, R, T, B)은 한쪽으로만 바뀐다. 저장하지 않고 모습만 돌려준다 */
    fun sized(i: Ieum, x: String, side: Char, dx: Float, dy: Float): Ieum {
        val p = i.pans[page]; val d = IeumDesk(i.things, sizes); val r = d.room(p, x) ?: return i; val t = i[x] ?: return i
        val k = maxOf((r.w + dx) / r.w, (r.h + dy) / r.h).coerceIn(.2f, 8f)
        if (t.kind == ThingKind.GROUP) { val l = p.groups[x].orEmpty(); val m = k.coerceIn(.35f, 4f); val q = d.grown(p, x, m); var y = i.pan(page) { q }; l.forEach { c -> if (i[c]?.kind == ThingKind.INK) y = y.with(scaled(i[c]!!, p.spots.getValue(c), m)) }; return y }
        if (t.kind == ThingKind.INK) return if (side == 'C') i.with(scaled(t, p.spots.getValue(x), k)) else i
        if (side == 'C') return i.pan(page) { d.resized(p, x, r.w * k, r.h * k, true) }
        val q = when (side) { 'R' -> d.resized(p, x, r.w + dx, r.h, false); 'L' -> d.resized(p, x, r.w - dx, r.h, false); 'B' -> d.resized(p, x, r.w, r.h + dy, false); else -> d.resized(p, x, r.w, r.h - dy, false) }
        val (w, h) = d.size(q, x); val o = p.spots.getValue(x)
        return i.pan(page) { q.copy(spots = q.spots + (x to Pt(if (side == 'L') o.x + r.w - w else o.x, if (side == 'T') o.y + r.h - h else o.y))) }
    }
    private fun scaled(t: Thing, o: Pt, k: Float): Thing {
        val l = strokes(t, o).mapNotNull { m -> BoardPen.resized(m.id, m.x, m.y, m.data, o.x, o.y, k, k)?.let { Mark(m.id, it.x, it.y, it.data, it.path, it.color) } }; if (l.isEmpty()) return t
        return t.copy(ink = l.map { m -> m.path.mapIndexed { n, v -> round(v - if (n % 2 == 0) o.x else o.y) } }, lines = l.map { InkLine(it.id, it.x - o.x, it.y - o.y, it.data) }, color = l[0].color)
    }
    // ---- 돌리기와 뒤집기
    /** 돌릴 수 있는 것. 글이 든 카드는 언제나 바로 서 있다 */
    fun turns(t: Thing?) = t != null && (t.kind == ThingKind.INK || flat(t) != null)
    /** 함께 돌릴 것. 접은 그룹은 돌리지 않는다 */
    val turning: List<String> get() = if (sel?.let { it in pan.shut } == true) emptyList() else chosen.filter { it in pan.spots }
    val turnable: Boolean get() = turning.any { turns(now?.get(it)) }
    /** 하나만 골랐고 그림이면 돌아간 각도. 여러 개거나 손글씨면 null이다 */
    val turned: Float? get() = turning.singleOrNull()?.let { now?.get(it) }?.takeIf { it.kind != ThingKind.INK }?.spin?.angle
    /** 고른 것 전체의 가운데를 축으로 돌린다. 여러 개면 자리도 함께 돌고, 글이 든 카드는 자리만 옮긴다. 저장하지 않고 모습만 돌려준다 */
    private fun spun(i: Ieum, ids: List<String>, s: kr.ocrnote.core.note.Spin): Ieum {
        val p = i.pans[page]; val d = IeumDesk(i.things, sizes); val rooms = ids.mapNotNull { x -> d.room(p, x)?.let { x to it } }.toMap(); if (rooms.isEmpty()) return i
        val cx = (rooms.values.minOf { it.x } + rooms.values.maxOf { it.right }) / 2; val cy = (rooms.values.minOf { it.y } + rooms.values.maxOf { it.bottom }) / 2; var y = i; val spots = HashMap(p.spots); val dims = HashMap(p.dims)
        for ((x, r) in rooms) { val t = i[x] ?: continue
            if (t.kind == ThingKind.INK) { val l = strokes(t, p.spots.getValue(x)).mapNotNull { m -> BoardPen.spun(m.id, m.x, m.y, m.data, cx, cy, s)?.let { Mark(m.id, it.x, it.y, it.data, it.path, it.color) } }; if (l.isEmpty()) continue
                val (n, o) = inked(x, t, l); y = y.with(n); spots[x] = o; continue }
            // 이름 줄은 돌지 않는다. 그림의 가운데를 옮긴다
            val base = flat(t); val k = p.dims[x]?.k ?: 1f; val low = if (base == null) 0f else foot(t) * k; val (mx, my) = s.move(r.x + r.w / 2, r.y + (r.h - low) / 2, cx, if (rooms.size == 1) cy - low / 2 else cy)
            if (base == null) { spots[x] = Pt(mx - r.w / 2, my - r.h / 2); continue }
            val ratio = base.first / base.second; var (w, h) = t.spin.inner(r.w, r.h - low, ratio); val n = t.copy(spin = t.spin.then(s))
            // 비스듬한 그림은 늘어난 채로 둘 수 없다. 넓이를 지키며 제 비율로 돌아간다
            if (!n.spin.square) { val a = kotlin.math.sqrt(w * h); w = a * kotlin.math.sqrt(ratio); h = w / ratio }
            val (bw, bh) = n.spin.around(w, h); y = y.with(n); spots[x] = Pt(mx - bw / 2, my - bh / 2)
            val (nw, nh) = sizes(n); if (k == 1f && kotlin.math.abs(bw - nw) < .5f && kotlin.math.abs(bh + low - nh) < .5f) dims.remove(x) else dims[x] = Dim(bw, bh + low, k)
        }
        return y.pan(page) { it.copy(spots = p.spots.mapValues { (x, o) -> spots[x] ?: o }, dims = dims) }
    }
    fun spin(s: kr.ocrnote.core.note.Spin) { val l = turning; trial = null; edit { spun(it, l, s) } }
    /** 각도 눈금을 끄는 동안에는 모습만 바꾸고, 놓으면 한 번에 저장한다 */
    fun twist(by: Float, done: Boolean) { val i = now ?: return; val x = spun(i, turning, kr.ocrnote.core.note.Spin(angle = kr.ocrnote.core.note.Spin.whole(by))); if (done) settle(if (by == 0f) null else x) else trial = x }
    fun settle(x: Ieum?) { trial = null; if (x != null) edit { x } }
    /** 되돌릴 크기가 있는지. 비율만 다르면 비율을, 비율이 맞으면 크기를 되돌린다 */
    fun natural(x: String): String? { val q = pan.dims[x] ?: return null; val t = now?.get(x) ?: return null; val (w, h) = sizes(t); return if (kotlin.math.abs(q.w / q.h - w / h) > .01f) "원래 비율로" else if (kotlin.math.abs(q.w - w) > .5f) "원래 크기로" else null }
    fun restore1(x: String) { val t = now?.get(x) ?: return; val ratio = natural(x) == "원래 비율로"; val (w, h) = sizes(t); editPan { p, _ -> val q = p.dims[x] ?: return@editPan p; p.copy(dims = if (ratio) p.dims + (x to Dim(q.w, h * q.w / w, q.w / w)) else p.dims - x) } }

    // ---- 날짜와 메모
    /** 카드를 어느 날에 묶는다. 날짜 카드에 이으면 달력의 그날에도 보인다 */
    fun tieDay(x: String, d: LocalDate) {
        val i = now ?: return; val t = Thing.day(d.toString()); if (x !in pan) return; tying = null; panel = null; tall = false; val v = camera().view()
        if (t.id in pan.spots) { if (pan.lines.none { it == x to t.id || it == t.id to x }) link(x, t.id) } else edit { y -> val z = y.with(t); z.pan(page) { p -> val desk = IeumDesk(z.things, sizes); desk.put(p, listOf(t.id), if (x in p.spots) desk.room(p, x)!!.mid else null, v).pan.let { q -> if (x in p.spots) q else q.line(x, t.id) } } }
        if (i !== now) { flash = setOf(t.id); showFlash(); s.notice = Notice("${d.dayOfMonth}일에 묶었어요. 달력에도 보여요") { undo() } }
    }
    /** 날짜 카드에 이은 것 */
    fun ofDate(d: LocalDate) = linked { it.kind == ThingKind.DATE && it.ref == d.toString() }
    /** 새 메모를 놓고 바로 쓰게 한다. 비운 채 닫으면 사라진다 */
    fun newMemo(at: Pt? = null) { val t = Thing(newId(), ThingKind.MEMO); if (camera().size.width == 0) { panel = null }; place(listOf(t), at); s.notice = null; flash = emptySet(); if (t.id in pan.spots) naming = t.id }
    /** 이름을 고치다 닫았다. 아무것도 쓰지 않은 새 메모는 치운다 */
    fun unname() { val x = naming; naming = null; again(x); val t = now?.get(x ?: return) ?: return; if (t.own && t.text.isBlank()) { edit { i -> i.pan(page) { it.without(t.id) } } } }
    /** 이 판의 메모를 Home에도 보이거나, Home의 메모를 이 판에만 둔다 */
    fun memoHome(x: String) {
        val t = now?.get(x) ?: return
        if (t.own) { val m = s.addMemo(MemoText.toStore(t.text)); val n = Thing.of(ThingKind.MEMO, m.id, m.title); become(x, n); s.notice = Notice("Home에도 보여요") { undo(); s.dropMemo(m, "") } }
        else { val m = s.memo(t.ref) ?: return; val n = Thing(newId(), ThingKind.MEMO, title(t)); become(x, n); s.dropMemo(m, "이제 이음판에만 보여요"); val back = s.notice?.undo; s.notice = Notice("이제 이음판에만 보여요") { back?.invoke(); undo() } }
    }
    private fun become(x: String, t: Thing) { sel = null; edit { i -> i.with(t).let { y -> y.copy(pans = y.pans.map { it.renamed(x, t.id) }, map = y.map?.let { m -> m.copy(tree = m.tree.edit(x) { it.copy(it = t.id) }) }) } } }
    /** 다른 곳에 이어 두지 않은 메모만 판으로 옮길 수 있다 */
    fun loose(t: Thing) = t.kind == ThingKind.MEMO && !t.own && s.memo(t.ref)?.let { m -> s.free(m) && m.day == null && s.links.none { it.memoId == m.id } } == true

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
    fun toTodo(x: String) { val t = now?.things?.get(x) ?: return; val made = s.read(brief(title(t), 60)).let { g -> if (g.name.isBlank()) g.copy(name = brief(title(t), 60)) else g }.todo().copy(order = stamp()); s.addTodo(made); swap(x, Thing.of(ThingKind.TODO, made.id, made.name), "할 일을 만들었어요. Home과 Calendar에도 보여요") }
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
    fun lost(t: Thing) = when (t.kind) { ThingKind.EVENT -> s.event(t.ref) == null; ThingKind.TODO -> s.todo(t.ref) == null; ThingKind.MEMO -> !t.own && s.memo(t.ref) == null; ThingKind.WORK -> s.records.none { it.id == t.ref }; else -> false }
    fun done(t: Thing) = t.kind == ThingKind.TODO && s.todo(t.ref)?.done != null
    fun title(t: Thing): String = when (t.kind) {
        ThingKind.EVENT -> s.event(t.ref)?.name; ThingKind.TODO -> s.todo(t.ref)?.name
        ThingKind.MEMO -> s.memo(t.ref)?.let { m -> MemoText.lines(m.text).joinToString("\n") { it.text }.trim() }
        ThingKind.WORK -> s.records.firstOrNull { it.id == t.ref }?.let { r -> r.name.ifBlank { r.kind.label } }
        ThingKind.PAGE -> if (t.pageId == null) t.text.ifBlank { t.from } else "${t.from} ${t.page + 1}쪽"
        ThingKind.SIGHT -> sights?.find(t.ref)?.name; ThingKind.INK -> "손글씨"; ThingKind.DATE -> t.ref?.let { runCatching { LocalDate.parse(it) }.getOrNull() }?.let { (if (it.year == s.today.year) "" else "${it.year}년 ") + "${it.monthValue}월 ${it.dayOfMonth}일" }
        else -> null
    } ?: t.text
    fun sub(t: Thing): String = if (lost(t)) "지운 자료" else when (t.kind) {
        ThingKind.EVENT -> s.event(t.ref)!!.let { e -> short(e.day) + if (e.allDay) "" else " ${clock(e.start)}" }
        ThingKind.TODO -> s.todo(t.ref)!!.day?.let(::short).orEmpty()
        ThingKind.WORK -> s.records.first { it.id == t.ref }.let { r -> short(r.day) + if (r.lastDay != r.day) "부터 ${short(r.lastDay)}" else "" }
        ThingKind.QUOTE -> if (t.web) t.from else "${t.from} ${t.page + 1}쪽"
        ThingKind.SIGHT -> if (t.page != 0) went(t).let { v -> if (v == null) "이번에는 못 갔어요" else listOfNotNull(v.from?.let { "${clock(it)} 도착" }, if (v.count > 0) "사진 ${v.count}장" else null).joinToString(" · ").ifEmpty { "다녀옴" } } else listOfNotNull(t.from.ifEmpty { null }, sights?.find(t.ref)?.area).joinToString(" · ")
        ThingKind.WEB, ThingKind.CLIP -> t.from; ThingKind.DATE -> runCatching { LocalDate.parse(t.ref).let { d -> d.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.KOREAN) + (if (trip != null) s.work(d)?.label?.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty() else "") } }.getOrDefault("")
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
    fun tiedTo(t: Thing): List<Thing> = s.ties(Target(t.ref)).mapNotNull { x -> when { x is Memo -> Thing.of(ThingKind.MEMO, x.id, x.title); x !is Tie -> null; x.memoId != null -> Thing.of(ThingKind.MEMO, x.memoId!!, x.name); x.linkId != null -> s.url(x.linkId)?.let { Thing.web("link:${it.id}", it.url, it.name, it.host) }; x.photo -> Thing("photo:${x.noteId.removePrefix(Tie.PHOTO)}", ThingKind.PHOTO, "", x.noteId, ratio = photoRatio(x)); else -> Thing.page(x.place) } }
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
    /** 크게 보는 카드. 고치는 것은 여기서 한 번 더 눌러야 한다 */
    var big by mutableStateOf<Thing?>(null)
    /** 크게 보기가 커지기 시작하는 자리. 모르면 가운데에서 나온다 */
    var bigFrom: androidx.compose.ui.geometry.Rect? = null
    fun see(t: Thing, from: androidx.compose.ui.geometry.Rect? = null) { bigFrom = from; big = t }
    /** 판의 카드를 눌렀다. 묶음은 고르기만 하고, 나란히 편 문서의 것이면 먼저 그 자리로 간다. 나머지는 고르면서 크게 보인다 */
    fun press(x: String) {
        val i = now ?: return; val t = i[x] ?: return; cord = null; coloring = null
        if (menu == "star") { if (x in chosen || pan.groups[x]?.let { chosen.containsAll(it) } == true) star(x) else s.notice = Notice("고른 카드 가운데서 하나를 누르세요"); return }
        // 꾹 눌러 고르는 중이면 더하거나 뺀다
        if (picking) { toggle(x); return }
        val again = sel == x
        if (t.kind == ThingKind.GROUP) { sel = if (again) null else x; return }
        // 명소는 풍경첩이 크게 보여 준다
        if (t.kind == ThingKind.SIGHT) { sel = x; if (again || s.prefs.ties.big) goTo(t); return }
        sel = x; if (!again && (tapped?.invoke(t) == true || !s.prefs.ties.big)) return
        val c = camera(); see(t, IeumDesk(i.things, sizes).room(pan, x)?.let { r -> androidx.compose.ui.geometry.Rect(c.on(Pt(r.x, r.y)), c.on(Pt(r.right, r.bottom))).translate(desk.topLeft) })
    }
    /** 고칠 것이 있는 카드. 쪽과 옮겨 온 글은 원본에서 고친다 */
    fun canAmend(t: Thing) = !lost(t) && t.kind in listOf(ThingKind.MEMO, ThingKind.TEXT, ThingKind.TODO, ThingKind.EVENT, ThingKind.WORK, ThingKind.PHOTO, ThingKind.INK)
    fun amend(t: Thing) { big = null; when (t.kind) {
        ThingKind.MEMO -> if (t.own) naming = t.id else s.sheet = kr.itda.ui.cal.Sheet.MemoEdit(t.ref!!, write = true)
        ThingKind.TEXT, ThingKind.PHOTO -> naming = t.id
        ThingKind.EVENT -> s.event(t.ref)?.let(s::edit)
        ThingKind.INK -> { sel = null; mapOn = false; panel = null; hand = Hand.PEN }
        else -> goTo(t)
    } }
    /** 보던 웹 주소 */
    var url by mutableStateOf<String?>(null)
    /** 노트와 문서 위의 이음을 접었는지 */
    var folded by mutableStateOf(false)
    /** 온 길로 돌아왔을 때. 보던 판과 자리를 그대로 둔다 */
    fun reopen(i: String) { if (!ready) { want = i; return }; if (all.any { it.id == i && it.trashed == null }) { val was = cams.filterKeys { it.startsWith("$i|") }; open(i); cams.putAll(was) } }
    /** 원본을 여는 곳. 앱이 정한다 */
    var goTo: (Thing) -> Unit = {}
}

/** 0.1.27까지 쓴 글씨의 색 */
private const val OLD_INK = 0xFF4964A5.toInt()

val LocalIeum = compositionLocalOf<IeumState?> { null }

/** 이음에 넣은 그림. 사진과 인터넷에서 오린 것이다 */
fun Thing.file(context: Context) = if (ref?.startsWith(Tie.PHOTO) == true) File(context.filesDir, "photos/${ref!!.removePrefix(Tie.PHOTO)}.jpg") else File(context.filesDir, "ieum/${id.substringAfter(':')}.jpg")

fun dist(a: Pt, b: Pt) = kotlin.math.hypot(a.x - b.x, a.y - b.y)
/** 그은 줄 안에 드는지 */
fun Pt.within(l: List<Pt>): Boolean { var c = false; var j = l.lastIndex; for (i in l.indices) { val a = l[i]; val b = l[j]; if ((a.y > y) != (b.y > y) && x < (b.x - a.x) * (y - a.y) / (b.y - a.y) + a.x) c = !c; j = i }; return c }


/** 복사해 둔 그림을 판에 붙인다. 넣은 것은 복사본이고 사진 카드가 된다 */
suspend fun IeumState.stick(context: Context, at: Pt? = null) {
    val id = UUID.randomUUID().toString(); val x = Tie(id, Tie.PHOTO + id, null, 0, "", false, 0); val f = x.picture(context)
    val ok = kr.ocrnote.ui.note.PictureClip.uri(context)?.let { kr.ocrnote.ui.note.savePhoto(context, it, f) } == true
    if (ok) { val r = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { ratioOf(f) }; place(listOf(Thing("photo:$id", ThingKind.PHOTO, "", x.noteId, ratio = r)), at) } else s.notice = Notice("그림을 붙여넣지 못했어요")
}
/** 그림으로 복사할 수 있는 카드 */
fun IeumState.pictured(t: Thing) = !lost(t) && (t.kind == ThingKind.PHOTO || t.kind == ThingKind.CLIP || t.kind == ThingKind.PAGE && t.place?.pageId != null)
/** 사진과 오린 조각은 담아 둔 파일 그대로 건넨다. 다시 줄이지 않으므로 몇 번을 복사해도 나빠지지 않는다. 쪽은 새로 그린다 */
suspend fun IeumState.copyPicture(context: Context, model: kr.ocrnote.ui.note.NotesModel?, t: Thing) {
    val x = t.place
    if (t.kind != ThingKind.PAGE) s.copied(kr.ocrnote.ui.note.PictureClip.put(context, t.file(context)))
    else if (model != null && x?.pageId != null) model.copyPicture(x.noteId, x.pageId!!, x.area) { s.copied(it) }
}
/** 그림으로 복사한 뒤에 알린다 */
fun kr.itda.ui.cal.CalState.copied(ok: Boolean) { notice = Notice(if (ok) kr.ocrnote.ui.note.PictureClip.DONE else kr.ocrnote.ui.note.PictureClip.FAIL) }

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
private const val PICK = "카드를 눌러 고르세요"
