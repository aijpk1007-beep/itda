package kr.ocrnote.ui.note

import kr.ocrnote.core.note.encodeCut
import kr.ocrnote.data.unit
import kr.ocrnote.data.FLAT_MARK
import kr.ocrnote.data.Stroke
import kr.ocrnote.data.InkTool
import kr.ocrnote.core.note.Nib
import kr.ocrnote.core.note.InkPoints
import kr.ocrnote.core.note.InkPoint
import kotlinx.coroutines.launch
import androidx.lifecycle.viewModelScope
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.core.content.edit
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kr.ocrnote.core.note.MarkerReach
import kr.ocrnote.core.note.PaperBox
import kr.ocrnote.core.note.Point
import kr.ocrnote.core.note.ReadText
import kr.ocrnote.core.note.Region
import kr.ocrnote.core.note.Spot
import kr.ocrnote.core.note.TextPick
import kr.ocrnote.core.note.around
import kr.ocrnote.core.note.decodeArea
import kr.ocrnote.core.note.encodeArea
import kr.ocrnote.core.note.lineHeight
import kr.ocrnote.core.note.readingParts
import kr.ocrnote.data.Highlight
import kr.ocrnote.data.MarkStyle
import kr.ocrnote.data.Strength
import kr.ocrnote.data.Tint
import kr.ocrnote.data.Note
import kr.ocrnote.data.Document
import kr.ocrnote.data.color
import kr.ocrnote.data.Page
import kr.ocrnote.data.Sheet
import kr.ocrnote.pdf.cacheText
import kr.ocrnote.pdf.pageRows
import kr.ocrnote.pdf.cachedRows

internal enum class ReadTool(val label: String) { HAND("이동"), PEN("펜"), HIGHLIGHT("형광펜"), ERASER("지우개"), CLIP("발췌") }
internal enum class ReadLayout(val label: String) { SCROLL("이어서"), PAGE("밀어서"), SPREAD("책처럼") }
internal enum class Tone(val label: String) { LIGHT("밝게"), SEPIA("미색"), DARK("어둡게") }
internal enum class ReadTab(val label: String) { INDEX("목차"), PAGES("쪽"), MARKS("표시") }
/** 형광펜으로 칠하는 방식 */
internal enum class MarkWay(val label: String) { FIT("줄 맞춤"), FREE("자유롭게"), LINE("곧은 선"), UNDER("밑줄") }
internal enum class MarkFilter(val label: String) { ALL("전체"), INK("형광펜"), MEMO("스티커메모"), CLIP("발췌") }
enum class ReadMode { BOOK, BOTH }

/** 고른 자리. [mark]가 있으면 이미 있는 표시를 고른 것이다. [seed]는 처음 누른 글자다 */
internal data class Pick(val pageId: String, val boxes: List<PaperBox>, val text: String = "", val mark: String? = null, val from: Spot? = null, val to: Spot? = null, val box: Boolean = false, val seed: Spot? = null,
    /** 올가미로 둘렀으면 그 둘레 */ val loop: List<InkPoint> = emptyList(), /** 쪽을 통째로 골랐다 */ val whole: Boolean = false)

/** 아래에서 올라오는 창 */
internal sealed interface ReadSheet {
    data object Contents : ReadSheet
    data object More : ReadSheet
    data object Books : ReadSheet
    /** 붙일 공책 고르기 */
    data class Notes(val open: Boolean, val chosen: (String?) -> Unit) : ReadSheet
    data class Memo(val pick: Pick) : ReadSheet
    /** 어느 일정용으로 쓸지 */
    data object Uses : ReadSheet
    /** 이 양식으로 쓴 것 */
    data object Written : ReadSheet
}

/** 교재 여기에서 가져간 조각. 공책에 붙은 것이라 공책에서 떼면 사라진다 */
internal class Clip(val id: String, val noteId: String, val noteTitle: String, val destination: String, val pageId: String, val region: Region) {
    fun box(page: Page) = PaperBox(region.left * page.width, region.top * page.height, (region.right - region.left) * page.width, (region.bottom - region.top) * page.height)
}

/** 공책 창 위에 끌어다 놓을 자리를 찾는다 */
internal class DropPages {
    val pages = HashMap<String, LayoutCoordinates>()
    fun at(root: Offset): DropTarget? = pages.entries.firstNotNullOfOrNull { (id, c) ->
        if (!c.isAttached) return@firstNotNullOfOrNull null
        val p = c.localPositionOf(c.root(), root)
        if (p.x < 0 || p.y < 0 || p.x > c.size.width || p.y > c.size.height) null else DropTarget(id, Point(p.x / c.size.width, p.y / c.size.height))
    }
    private fun LayoutCoordinates.root(): LayoutCoordinates { var c = this; while (true) c = c.parentLayoutCoordinates ?: return c }
}
internal val LocalDropPages = androidx.compose.runtime.staticCompositionLocalOf<DropPages?> { null }

/**
 * Viewer의 상태. 교재는 [book]이 따로 열어서 Note에서 보던 공책과 섞이지 않는다.
 * 표시와 필기는 교재에, 발췌는 공책에 저장한다.
 */
@Stable
class Reader internal constructor(internal val root: NotesModel, internal val book: NotesModel) {
    private val app: Context = root.getApplication()
    private val prefs = app.getSharedPreferences("reader", 0)

    val isOpen get() = book.document != null
    val bookId get() = book.document?.note?.id
    val busy get() = book.busy
    /** 지금 보는 쪽 */
    val here get() = book.here
    internal val shelf = androidx.compose.foundation.lazy.grid.LazyGridState()
    /** 첫 화면에서 들어가 있는 폴더 */
    var folder by mutableStateOf<String?>(null)
    /** 첫 화면을 보고 있다. 앱을 켜면 첫 화면부터고, 다른 탭에 다녀오면 보던 쪽 그대로다 */
    var home by mutableStateOf(true)
        private set
    /** 첫 화면에서 막 열었다. 다 열릴 때까지 앞서 보던 문서를 비추지 않는다 */
    var coming by mutableStateOf<String?>(null)
        private set
    private var importing = false
    fun toHome() { if (fromList) stopFinding(); finish { book.settle() }; home = true; full = false; pick = null; panel = false; sheet = null; mode = ReadMode.BOOK; window = false; coming = null; look.leave() }

    /** 도구와 메인탭을 숨기고 쪽만 본다 */
    var full by mutableStateOf(false)
    var mode by mutableStateOf(ReadMode.BOOK)
    /** 태블릿의 공책 작은 창 */
    var window by mutableStateOf(false)
    /** Note에서 공책 위에 띄운 교재 작은 창 */
    var beside by mutableStateOf(false)
        internal set
    val showsNote get() = mode == ReadMode.BOTH || window || beside
    internal fun showBeside() { look.leave(); mode = ReadMode.BOOK; window = false; full = false; pick = null; sheet = null; take(ReadTool.HAND); beside = true }

    internal var tool by mutableStateOf(ReadTool.HAND)
        private set
    /** 지금 보는 쪽 */
    @get:androidx.annotation.VisibleForTesting val shownSheet: kr.ocrnote.data.Sheet? get() = book.document?.sheets?.getOrNull(book.current)
    /** 표를 고르는 창 */
    internal var tabling by mutableStateOf(false)
    /** 지금 쪽에서 화면 가운데에 보이는 높이. 쪽 좌표다 */
    internal fun middle(): Float? { val page = book.document?.sheets?.getOrNull(book.current)?.page ?: return null; val c = frames[page.id]?.takeIf { it.isAttached } ?: return null
        var top = c
        while (true) top = top.parentLayoutCoordinates ?: break
        return (c.localPositionOf(top, Offset(top.size.width / 2f, top.size.height / 2f)).y * page.width / c.size.width).coerceIn(0f, page.height) }
    internal var panel by mutableStateOf(false)
    internal var tint by mutableIntStateOf(prefs.getInt("tint", 0).let { if (it > 7) 0 else it })
        private set
    internal var strength by mutableStateOf(Strength.entries.getOrElse(prefs.getInt("strength", 0)) { Strength.LIGHT })
        private set
    internal var way by mutableStateOf(MarkWay.entries.getOrElse(prefs.getInt("way", 0)) { MarkWay.FIT })
        private set
    /** 처음 여는 문서를 넘기는 방식 */
    internal var usual by mutableStateOf(ReadLayout.entries.getOrElse(prefs.getInt("layout", 0)) { ReadLayout.SCROLL })
        private set
    internal fun usual(value: ReadLayout) { usual = value; prefs.edit { putInt("layout", value.ordinal) }; if (bookId?.let { prefs.contains("$it.layout") } == false) { layout = value; goal = Goal(book.current) } }
    /** 손가락으로 칠할 때 낱말이 아니라 글자까지 맞춘다 */
    internal var letters by mutableStateOf(prefs.getBoolean("letters", false))
        private set
    internal fun byLetter(value: Boolean) { letters = value; prefs.edit { putBoolean("letters", value) } }
    internal var glass by mutableStateOf(prefs.getBoolean("glass", true))
        private set
    internal fun useGlass(value: Boolean) { glass = value; prefs.edit { putBoolean("glass", value) } }
    internal var ribbon by mutableStateOf(prefs.getBoolean("ribbon", true))
        private set
    internal fun useRibbon(value: Boolean) { ribbon = value; prefs.edit { putBoolean("ribbon", value) } }
    /** 직접 만든 형광펜 색. 최근 것이 앞이다 */
    internal var ownTints by mutableStateOf(prefs.getString("ownTints", "").orEmpty().split(',').mapNotNull { it.toIntOrNull() })
        private set
    internal val shade get() = Tint.of(tint, strength)
    internal fun thicken(value: Strength) { strength = value; prefs.edit { putInt("strength", value.ordinal) } }
    internal fun sweep(value: MarkWay) { way = value; prefs.edit { putInt("way", value.ordinal) } }
    /** 자유롭게와 곧은 선의 두께를 글자 크기에 맞춘다. Note의 형광펜과 같다 */
    internal var sized by mutableStateOf(prefs.getBoolean("sized", false))
        private set
    internal fun size(on: Boolean) { sized = on; prefs.edit { putBoolean("sized", on) } }
    internal var cover by mutableStateOf(MarkerReach.entries.getOrElse(prefs.getInt("cover", 0)) { MarkerReach.FULL })
        private set
    internal fun reach(value: MarkerReach) { cover = value; prefs.edit { putInt("cover", value.ordinal) } }
    internal fun ownTint(color: Int) { ownTints = (listOf(color) + ownTints.filter { it != color }).take(4); prefs.edit { putString("ownTints", ownTints.joinToString(",")) }; paint(color) }
    /** 칠하는 법은 처음 한 번만 알려 준다 */
    internal val markHint: Boolean get() = !prefs.getBoolean("markHint", false)
    internal fun hinted() = prefs.edit { putBoolean("markHint", true) }
    /** 넘기는 방법. 문서마다 따로 기억한다 */
    internal var layout by mutableStateOf(ReadLayout.SCROLL)
        private set
    /** 휴대폰에서 두 단짜리 쪽을 한 단씩 이어 본다. 문서마다 기억한다 */
    internal var columns by mutableStateOf(false)
        private set
    internal fun follow(value: Boolean) { columns = value; bookId?.let { prefs.edit { putBoolean("$it.columns", value) } }; goal = Goal(book.current) }
    internal var tone by mutableStateOf(Tone.entries.getOrElse(prefs.getInt("tone", 0)) { Tone.LIGHT })
        private set
    /** 옆줄. 정하지 않았으면 넓은 화면에서만 연다 */
    internal var side by mutableStateOf(if (prefs.contains("side")) prefs.getBoolean("side", false) else null)
        private set
    internal var turn by mutableIntStateOf(0)
        private set
    internal var tab by mutableStateOf(ReadTab.INDEX)
    internal var filter by mutableStateOf(MarkFilter.ALL)
    internal var query by mutableStateOf("")
    /** 제목 줄의 찾기 칸 */
    internal var finding by mutableStateOf(false)
    /** 지금 비추는 찾은 곳의 번호 */
    internal var hit by mutableIntStateOf(-1)
    internal val scan = ScanReader(root, book)
    internal fun stopFinding() { finding = false; fromList = false; query = ""; hit = -1 }
    /** 다른 문서까지 찾다가 고른 자리를 연다 */
    internal fun openFound(id: String, page: String, area: String?, word: String) { open(id, page, area); query = word; hit = -1; finding = true; fromList = true }
    /** 찾기 목록에서 왔으면 뒤로는 찾기 칸을 닫지 않고 바로 목록으로 간다 */
    internal var fromList by mutableStateOf(false)
    internal fun learned(page: Page, rows: List<List<kr.ocrnote.core.note.PdfBox>>) { texts[page.id] = ReadText(rows).byColumns(page.width, page.height); split.remove(page.id) }
    internal fun show(h: Hit, i: Int) {
        val page = book.document?.sheets?.getOrNull(h.index)?.page ?: return
        sheet = null; pick = null; hit = i; finding = true
        val b = h.boxes.takeIf { it.isNotEmpty() }?.around()
        go(h.index, b?.let { it.y / page.height - .3f }, (b?.x ?: 0f) / page.width)
        flash = b?.let { Flash(page.id, it.x, it.y, it.w, it.h) }
    }
    internal var sheet by mutableStateOf<ReadSheet?>(null)
    internal var pick by mutableStateOf<Pick?>(null)
    /** 긋거나 끄는 중에는 창을 띄우지 않는다 */
    internal var picking by mutableStateOf(false)
    /** 형광펜으로 줄을 따라 칠하는 중인 표시. 떼면 저장한다 */
    internal var brushing by mutableStateOf<Highlight?>(null)
    internal var goal by mutableStateOf<Goal?>(null)
    /** 칠한 곳만 보기와 가리고 보기 */
    internal val look = MarkLook()
    internal var flash by mutableStateOf<Flash?>(null)
    internal var ghost by mutableStateOf<Offset?>(null)
    internal var opened by mutableStateOf(prefs.getString("opened", "").orEmpty().split(',').filter { it.isNotEmpty() })
        private set
    /** 발췌를 처음 쓸 때 한 번만 알려 준다 */
    internal fun firstClip(): Boolean = !prefs.getBoolean("clipped", false).also { prefs.edit { putBoolean("clipped", true) } }
    /** 작은 창의 자리와 크기(dp) */
    internal var windowBox by mutableStateOf<Rect?>(null)

    /** 갈 쪽과 그 안의 자리. 자리는 쪽 높이와 너비에 대한 비율이다 */
    internal class Goal(val index: Int, val at: Float? = null, val x: Float = 0f)

    /** 한 장씩 넘기는 화면이 채운다. 이어서 볼 때는 없다 */
    internal var stepper: ((Int) -> Unit)? = null
    internal fun step(by: Int) {
        pick = null; stepper?.let { it(by); return }
        // 노트처럼 단추로 떠난 쪽은 보던 높이로 돌아간다
        val l = book.document?.sheets ?: return; val to = book.current + by
        spot?.takeIf { it.first == book.current }?.let { s -> l.getOrNull(s.first)?.let { book.spots[it.page.id] = s.second } }
        go(to, l.getOrNull(to)?.let { book.spots[it.page.id] })
    }
    /** 이어서 볼 때 지금 쪽과 그 안의 높이 */
    internal var spot: Pair<Int, Float>? = null
    /** 사라진 메뉴를 다시 부르는 법은 처음 두 번만 알려 준다 */
    internal fun menuHint(): Boolean = prefs.getInt("menuHint", 0).let { n -> if (n < 2) prefs.edit { putInt("menuHint", n + 1) }; n < 2 }

    // ---- 열기

    /** 마지막에 보던 쪽. 첫 화면에서 보인다 */
    internal fun lastPage(id: String) = prefs.getInt("$id.no", 0)
    internal fun lastBook() = prefs.getString("book", null)
    private var arriving: Pair<String, String?>? = null

    /** 교재를 연다. [area]가 있으면 그 자리로 가서 잠깐 비춘다 */
    fun open(id: String, page: String? = null, area: String? = null) {
        full = false; panel = false; sheet = null
        if (home) { home = false; if (bookId != id) coming = id }
        if (mode == ReadMode.BOTH && root.document?.note?.id == id) mode = ReadMode.BOOK
        if (bookId == id && !book.busy) { page?.let { arrive(it, area) }; return }
        leaveBook()
        arriving = page?.let { it to area }
        book.openBook(id, page)
    }

    private fun leaveBook() { look.leave(); leaveStops(false); book.cameFrom = null; book.spots.clear(); spot = null; pick = null; pieces.clear(); query = ""; finding = false; hit = -1; goal = null; flash = null; texts.clear(); split.clear(); frames.clear(); clips.clear() }

    /** 교재가 바뀐 뒤 한 번. 열어 둔 목록과 돌린 방향을 맞춘다 */
    internal fun arrived() {
        val id = bookId ?: return
        coming = null
        if (importing) { importing = false; home = false }
        prefs.edit { putString("book", id) }
        if (id !in opened) keep(opened + id)
        turn = prefs.getInt("$id.turn", 0)
        layout = ReadLayout.entries.getOrElse(prefs.getInt("$id.layout", prefs.getInt("layout", 0))) { ReadLayout.SCROLL }
        columns = prefs.getBoolean("$id.columns", false)
        book.zoom = 1f
        book.scrollTo = null
        val a = arriving; arriving = null
        if (a != null) arrive(a.first, a.second) else if (goal == null) goal = Goal(book.current, prefs.getFloat("$id.at", 0f).takeIf { it > 0f })
    }

    private fun arrive(page: String, area: String?) {
        val doc = book.document ?: return
        val i = doc.sheets.indexOfFirst { it.page.id == page }
        if (i < 0) return
        val box = area?.let(::decodeArea)?.takeIf { it.isNotEmpty() }?.around()
        go(i, box?.let { it.y / doc.sheets[i].page.height - .25f }, (box?.x ?: 0f) / doc.sheets[i].page.width)
        if (box != null) flash = Flash(page, box.x, box.y, box.w, box.h)
    }

    internal fun go(index: Int, at: Float? = null, x: Float = 0f) {
        val last = book.document?.sheets?.lastIndex ?: return
        val i = index.coerceIn(0, last)
        // 멀리 건너뛰면 돌아갈 자리를 남긴다
        if (kotlin.math.abs(i - book.current) > 1) book.cameFrom = book.current
        book.current = i
        goal = Goal(i, at?.takeIf { it > 0f }, x)
    }

    internal fun save(at: Float) {
        val doc = book.document ?: return; val id = doc.note.id
        prefs.edit { putFloat("$id.at", at).putInt("$id.no", book.current) }
        doc.sheets.getOrNull(book.current)?.let { if (book.views.getString("$id.page", null) != it.page.id) book.views.edit { putString("$id.page", it.page.id).putLong("$id.opened", System.currentTimeMillis()) } }
    }
    /** 고른 곳을 공책 위에 놓았을 때 */
    internal var dropped: ((Pick, Offset) -> Unit)? = null
    /** 나란히 편 이음판 */
    internal var board by mutableStateOf<BesideBoard?>(null)
    /** 끌고 있는 조각의 자리. 판 위면 놓일 카드가 드러난다 */
    internal fun carry(at: Offset?) { ghost = at; board?.hover?.invoke(at) }

    private fun keep(ids: List<String>) { opened = ids.takeLast(8); prefs.edit { putString("opened", opened.joinToString(",")) } }
    internal fun shut(id: String) {
        val rest = opened - id
        keep(rest)
        if (id == bookId) rest.lastOrNull()?.let { open(it) }
    }
    internal fun prune(live: Set<String>) { val rest = opened.filter { it in live }; if (rest != opened) keep(rest) }

    /** 가져올 폴더를 고르기를 기다리는 PDF */
    @androidx.annotation.VisibleForTesting fun pickedPdfs(l: List<Uri>) { incoming = l }
    internal var incoming by mutableStateOf<List<Uri>>(emptyList())
    /** 고른 PDF를 [folder]에 새 문서로 넣는다. 하나면 바로 연다. 파일은 앱 안에 복사하고 밖으로 보내지 않는다 */
    internal fun import(uris: List<Uri>, folder: String?, say: (String) -> Unit, stay: (() -> Unit)? = null) {
        incoming = emptyList(); if (uris.isEmpty()) return
        fun note(uri: Uri): Note {
            val name = runCatching { app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull()
            return Note(title = kr.ocrnote.pdf.Papers.title(name), cover = "none", shelfId = folder)
        }
        stay?.invoke()
        if (uris.size == 1 && stay == null) { leaveBook(); importing = true; book.bookPdf(uris[0], note(uris[0]), fresh = true) }
        else book.importPdfs(uris.map { it to note(it) }) { n -> if (n > 0) say("문서 ${n}권을 가져왔어요") }
    }

    // ---- 도구

    /** 펜을 쥔 동안 펜 줄을 펴 둔다 */
    internal var strip by mutableStateOf(true)
    /** 휴대폰에서 펜을 쥐고 있다. 지우개를 쥐어도 펜 줄은 그대로다 */
    internal var penned by mutableStateOf(false)
        private set
    internal var narrow by mutableStateOf(false)
    /** 휴대폰에서 펜을 쥔 동안에는 뒤로 자리에 ✓가 있다 */
    val holding get() = penned && narrow && !home
    /** 펜 줄에 다 놓지 못한 펜과 색을 펴 둔다 */
    internal var allPens by mutableStateOf(false)
    internal fun letGo() { root.ink.closePanel(); take(ReadTool.HAND) }
    internal fun take(next: ReadTool, keep: Boolean = false) {
        val held = next == ReadTool.PEN || next == ReadTool.ERASER && penned
        if (held && !penned || !held) allPens = false
        penned = held
        // 펜을 다시 누르면 펜 줄을 접고 편다. 형광펜과 지우개는 설정 창이다
        if (next == ReadTool.PEN) strip = tool != next || !strip
        panel = tool == next && (next == ReadTool.ERASER || next == ReadTool.HIGHLIGHT) && !panel
        if (tool == ReadTool.PEN && next != tool) { if (root.ink.lasso || root.ink.shapes) book.clearSelection(); root.ink.exitSpecial(); root.ink.closePanel() }
        root.ink.viewer = next == ReadTool.PEN
        if (next != tool && !keep) pick = null
        if (next == ReadTool.PEN) { root.ink.exitSpecial(); root.ink.erasing = false; root.ink.text = false; if (root.ink.brush.tool != kr.ocrnote.data.InkTool.PEN) root.ink.choose(kr.ocrnote.data.InkTool.PEN); root.ink.panel = false }
        tool = next
    }
    /** S펜 단추를 누르고 있다 */
    internal var sideButton = false
    /** 발췌를 네모로 할지 올가미로 할지 */
    internal var cutFree by mutableStateOf(prefs.getBoolean("cut.free", false))
        private set
    internal fun cutFree(on: Boolean) { cutFree = on; prefs.edit { putBoolean("cut.free", on) } }
    /** 지금 보는 쪽을 통째로 고른다 */
    internal fun pickPage() {
        val page = book.document?.sheets?.getOrNull(book.current)?.page ?: return; val b = PaperBox(0f, 0f, page.width, page.height)
        take(ReadTool.HAND); pick = Pick(page.id, listOf(b), texts[page.id]?.inside(b).orEmpty(), box = true, whole = true)
    }
    /** 끌던 손이 화면 끝에 닿았을 때 그 쪽이 끝까지 보이도록 옮긴다. 화면이 채운다 */
    internal var glide: ((page: String, from: Offset, now: Offset) -> Boolean)? = null
    internal fun paint(value: Int) { tint = value; prefs.edit { putInt("tint", value) } }
    internal fun arrange(value: ReadLayout) { val at = book.current; layout = value; book.zoom = 1f; bookId?.let { prefs.edit { putInt("$it.layout", value.ordinal) } }; goal = Goal(at) }
    internal fun light(value: Tone) { tone = value; prefs.edit { putInt("tone", value.ordinal) } }
    internal fun rotate() { val id = bookId ?: return; turn = (turn + 90) % 360; prefs.edit { putInt("$id.turn", turn) }; pick = null; goal = Goal(book.current) }
    internal var sideRoom by mutableStateOf(prefs.getFloat("side.w", 332f))
        private set
    internal fun sideRoom(value: Float) { sideRoom = value; prefs.edit { putFloat("side.w", value) } }
    internal fun showSide(value: Boolean) { side = value; prefs.edit { putBoolean("side", value) } }
    internal fun immerse(value: Boolean) { full = value; pick = null; panel = false }

    // ---- 글자

    internal val texts = mutableStateMapOf<String, ReadText>()
    /** 화면에 있는 쪽들의 자리 */
    internal val frames = HashMap<String, LayoutCoordinates>()
    internal var moved by mutableIntStateOf(0)

    internal suspend fun read(page: Page): ReadText {
        texts[page.id]?.let { return it }
        val text = if (page.pdfId == null) ReadText(emptyList()) else withContext(book.renderer.textWorker) {
            ReadText(try { app.pageRows(page) } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() }).byColumns(page.width, page.height)
        }
        return text.also { texts[page.id] = it }
    }

    private val split = HashMap<String, List<PaperBox>>()
    /** 읽는 차례대로 나눈 단. 글자 자리를 아직 모르거나 단이 없으면 한 덩어리다 */
    internal fun parts(page: Page): List<PaperBox> { val t = texts[page.id] ?: return emptyList(); return split.getOrPut(page.id) { readingParts(t.pieces(), page.width, page.height) } }

    // ---- 표시

    private fun sheetOf(pageId: String) = book.document?.sheets?.find { it.page.id == pageId }
    internal fun marked(p: Pick?) = p?.mark?.let { id -> sheetOf(p.pageId)?.marks?.find { it.id == id } }

    /** 글자가 없는 곳에 그은 형광펜이나 밑줄. 긋는 동안과 떼고 난 뒤가 같은 획이다 */
    internal fun markStroke(sheet: Sheet, points: List<InkPoint>): Stroke {
        val under = way == MarkWay.UNDER; val u = sheet.page.unit
        val fit = if (sized && (way == MarkWay.FREE || way == MarkWay.LINE)) texts[sheet.page.id]?.pieces()?.let { l -> points.firstNotNullOfOrNull { lineHeight(l, it) } }?.let { it * cover.fraction } else null
        return Stroke(layerId = sheet.activeId, z = sheet.nextZ(), tool = if (under) InkTool.PEN else InkTool.HIGHLIGHTER, color = if (under) Tint.line(shade) else Tint.ink(shade), width = fit ?: ((if (under) 2 else 14) * u),
            points = InkPoints(points, 0, nib = if (under) Nib.BALL else null, smoothing = if (under) 30 else FLAT_MARK))
    }

    internal fun mark(p: Pick, style: MarkStyle, memo: String = ""): Highlight {
        val made = Highlight(pageId = p.pageId, style = style, tint = shade, area = p.boxes.encodeArea(), quote = p.text, memo = memo)
        book.mark(p.pageId) { l -> (if (style == MarkStyle.FILL) l.mapNotNull { it.under(made) } else l) + made }
        return made
    }
    /** 고른 표시의 색이나 모양을 바꾸고, 아니면 새로 남긴다 */
    internal fun colour(value: Int) {
        val p = pick ?: return
        paint(value)
        val old = marked(p)
        if (old != null) change(old) { it.copy(style = MarkStyle.FILL, tint = shade) } else { mark(p, MarkStyle.FILL); pick = null }
    }
    internal fun underline() {
        val p = pick ?: return
        val old = marked(p)
        if (old != null) change(old) { it.copy(style = MarkStyle.LINE) } else { mark(p, MarkStyle.LINE); pick = null }
    }
    private fun change(old: Highlight, edit: (Highlight) -> Highlight) = book.mark(old.pageId) { l -> l.map { if (it.id == old.id) edit(it) else it } }
    internal fun unmark(): Boolean { val old = marked(pick) ?: return false; book.mark(old.pageId) { l -> l.filter { it.id != old.id } }; pick = null; return true }
    internal fun note(p: Pick, value: String) {
        val old = marked(p); val text = value.trim()
        when {
            old == null -> if (text.isNotEmpty()) mark(p, if (p.box) MarkStyle.BOX else MarkStyle.FILL, text)
            // 그림에 붙은 메모는 글이 없으면 남길 것이 없다
            text.isEmpty() && old.style == MarkStyle.BOX -> book.mark(old.pageId) { l -> l.filter { it.id != old.id } }
            else -> change(old) { it.copy(memo = text) }
        }
        pick = null
    }
    /** 칠한 곳을 고른다. 글을 칠한 것이면 양끝 손잡이가 다시 나온다 */
    internal fun choose(m: Highlight) { val e = if (m.style == MarkStyle.BOX) null else texts[m.pageId]?.ends(m.boxes); pick = Pick(m.pageId, m.boxes, m.quote, m.id, e?.first, e?.second, m.style == MarkStyle.BOX) }
    /** 칠한 글의 길이를 고친다 */
    internal fun reshape(old: Highlight, p: Pick) {
        val next = old.copy(area = p.boxes.encodeArea(), quote = p.text)
        book.mark(old.pageId) { l -> l.mapNotNull { if (it.id == old.id) next else if (old.style == MarkStyle.FILL) it.under(next) else it } }
        pick = p.copy(mark = old.id)
    }
    internal enum class Span(val label: String) { WORD("단어"), SENTENCE("문장"), PARAGRAPH("문단") }
    internal fun span(p: Pick, kind: Span): Pick? {
        val t = texts[p.pageId] ?: return null; val a = p.from ?: return null; val b = p.to ?: return null
        val (s, e) = when (kind) { Span.WORD -> t.words(p.seed?.takeIf { it >= minOf(a, b) && it <= maxOf(a, b) } ?: minOf(a, b)); Span.SENTENCE -> t.sentence(a, b); Span.PARAGRAPH -> t.paragraph(a, b) }
        return t.letters(s, e).let { p.copy(boxes = it.boxes, text = it.text, from = s, to = e) }
    }
    internal fun widen(kind: Span) { val p = pick ?: return; val next = span(p, kind) ?: return; val old = marked(p); if (old != null) reshape(old, next) else pick = next }

    /** 표시 띠에서 갈 수 있는 자리: 칠한 곳, 메모, 발췌, 책갈피 */
    internal class Stop(val id: String, val index: Int, val at: Float, val color: Int, val text: String, val box: PaperBox?)
    internal fun stops(doc: Document): List<Stop> = doc.sheets.flatMapIndexed { i, s ->
        val h = s.page.height
        (s.marks.mapNotNull { m -> m.boxes.takeIf { it.isNotEmpty() }?.let { b -> Stop(m.id, i, (b[0].y / h).coerceIn(0f, 1f), m.color, m.quote.ifBlank { m.memo }.ifBlank { "그림에 붙인 메모" }, b.around()) } } +
            clips[s.page.id].orEmpty().map { c -> Stop("clip/${c.destination}/${c.region.left}/${c.region.top}", i, c.region.top.coerceIn(0f, 1f), 0xFF7954A5.toInt(), "발췌", c.box(s.page)) } +
            listOfNotNull(s.page.bookmark?.let { Stop("page/${s.page.id}", i, 0f, 0xFF7954A5.toInt(), it.ifBlank { "책갈피" }, null) })).sortedBy { it.at }
    }
    /** 지금 보고 있는 표시. 있으면 아래에 앞뒤 표시로 가는 단추가 나온다 */
    internal var stopId by mutableStateOf<String?>(null)
    internal fun visit(s: Stop) {
        val page = book.document?.sheets?.getOrNull(s.index)?.page ?: return
        if (stopId == null) bookId?.let { stopFrom = Goal(book.current, prefs.getFloat("$it.at", 0f).takeIf { f -> f > 0f }) }
        pick = null; sheet = null; stopId = s.id
        go(s.index, s.at - .35f, (s.box?.x ?: 0f) / page.width); flash = s.box?.let { Flash(page.id, it.x, it.y, it.w, it.h) }
    }
    /** 표시로 가기 전에 보던 자리 */
    private var stopFrom: Goal? = null
    internal fun leaveStops(back: Boolean) {
        stopId = null; val g = stopFrom; stopFrom = null
        if (back && g != null) { go(g.index, g.at); book.cameFrom = null; flash = null }
    }
    /** 손가락에 가린 글을 크게 보일 자리. 쪽과 그 안의 자리다 */
    internal var lens by mutableStateOf<Pair<String, Offset>?>(null)
    /** 길이를 고치는 중인 표시. 그동안은 [brushing]이 대신 보인다 */
    internal var reshaping by mutableStateOf<String?>(null)

    internal fun bookmark(index: Int) {
        val page = book.document?.sheets?.getOrNull(index)?.page ?: return
        book.bookmark(index, if (page.bookmark != null) null else page.outline?.lines()?.lastOrNull { it.isNotBlank() }?.take(40) ?: "${index + 1}쪽")
    }

    // ---- 발췌

    /** 쪽마다 가져간 조각 */
    internal val clips = mutableStateMapOf<String, List<Clip>>()

    /** 이어 붙이려고 먼저 오려 둔 조각. 다음에 오린 것과 함께 한 장이 된다 */
    internal val pieces = androidx.compose.runtime.mutableStateListOf<Pick>()
    /** 지금 고른 조각을 두고 다음 조각을 오리러 간다. 쪽 아래쪽까지 골랐으면 다음 쪽 처음으로 넘어간다 */
    internal fun hold(p: Pick) {
        pieces += p; pick = null; take(ReadTool.CLIP)
        val i = book.document?.sheets?.indexOfFirst { it.page.id == p.pageId } ?: return; val page = book.document!!.sheets[i].page
        if (p.boxes.around().let { it.y + it.h } > page.height * .6f && i < book.document!!.sheets.lastIndex) go(i + 1, 0f)
    }
    /** 이어 오리기를 그만두고 마지막 조각을 다시 고른 것으로 되돌린다 */
    internal fun unhold() { val p = pieces.removeLastOrNull() ?: return; take(ReadTool.HAND); book.document?.sheets?.indexOfFirst { it.page.id == p.pageId }?.takeIf { it >= 0 && it != book.current }?.let { go(it, p.boxes.around().y / (sheetOf(p.pageId)?.page?.height ?: 1f)) }; pick = p }
    /** 고른 것과 먼저 오려 둔 조각 모두 */
    internal fun materials(p: Pick): List<Material> = (if (p.box) pieces + p else listOf(p)).mapNotNull(::material)
    /** 고른 곳을 보이는 그대로 그림으로 복사한다. 이어 오린 조각은 한 장이 된다 */
    internal fun copyPicture(p: Pick, done: (Boolean) -> Unit) { val l = (if (p.box) pieces + p else listOf(p)).mapNotNull(::part); pick = null; if (p.box) pieces.clear(); book.copyPicture(l, done) }
    private fun part(p: Pick): CutPart? {
        val sheet = sheetOf(p.pageId) ?: return null; val b = area(p) ?: return null; val w = sheet.page.width; val h = sheet.page.height
        return CutPart(sheet, Region.between(Point(b.x / w, b.y / h), Point((b.x + b.w) / w, (b.y + b.h) / h)), p.loop.map { InkPoint((it.x - b.x) / b.w, (it.y - b.y) / b.h) })
    }

    /** 고른 곳을 조금 넉넉하게 잡은 네모 */
    internal fun area(p: Pick): PaperBox? {
        val page = sheetOf(p.pageId)?.page ?: return null
        val b = if (p.box) p.boxes.around() else p.boxes.around(2f * page.width / 360f)
        val x = b.x.coerceIn(0f, page.width); val y = b.y.coerceIn(0f, page.height)
        return PaperBox(x, y, minOf(b.w + b.x - x, page.width - x), minOf(b.h + b.y - y, page.height - y)).takeIf { it.w > 1 && it.h > 1 }
    }
    internal fun material(p: Pick): Material? {
        val doc = book.document ?: return null; val b = area(p) ?: return null
        return Material(doc.note.id, p.pageId, doc.sheets.indexOfFirst { it.page.id == p.pageId }, doc.note.displayTitle, true, if (p.whole) null else encodeCut(b, p.loop))
    }
    fun materials() = book.materials()

    /** 붙일 공책. 보이는 공책, 이 교재에 정해 둔 공책, 함께 묶은 공책, 가장 최근에 쓴 공책 차례다 */
    internal fun target(books: List<Note>, texts: Set<String>, tabs: List<kr.ocrnote.data.TabInfo>): Note? {
        val live = books.filter { !it.trashed && it.id !in texts }
        if (prefs.getString("$bookId.note", null) == "" && !showsNote) return null
        val now = root.document?.note?.id?.takeIf { showsNote }
        return live.find { it.id == now } ?: live.find { it.id == prefs.getString("$bookId.note", null) }
            ?: tabs.filter { it.member.bookId == bookId }.firstNotNullOfOrNull { t -> live.find { it.id == t.member.noteId } } ?: live.maxByOrNull { it.updatedAt }
    }
    internal fun useNote(id: String, book: String? = bookId) { book?.let { prefs.edit { putString("$it.note", id) } } }

    /** 고른 부분의 그림을 공책에 붙인다. 원본 자리도 함께 저장한다 */
    internal fun clip(p: Pick, note: Note?, at: DropTarget?, done: (noteId: String, title: String, page: String, undo: () -> Unit) -> Unit) {
        val doc = book.document ?: return
        val cuts = (if (p.box) pieces + p else listOf(p)).mapNotNull(::part).ifEmpty { return }
        val label = p.text.replace('\n', ' ').trim().take(18).ifBlank { doc.note.displayTitle.take(18) }
        pick = null; if (p.box) pieces.clear()
        val draft = Note(title = "${doc.note.displayTitle.take(40)} 정리", paper = kr.ocrnote.data.Paper.LINED)
        root.excerpt(book, cuts, label, note?.id, draft, at) { id, title, page, undo -> useNote(id); done(id, title, page, undo) }
    }

    /** 지금 발췌를 붙일 공책. 읽기 화면이 채운다 */
    internal var aim: Note? = null
    /** 스티커메모의 글을 노트 끝에 옮긴다. 원래 자리에는 그 글로 가는 고리가 남는다 */
    internal fun settleMemo(p: Pick, text: String, outside: Outside) {
        val from = material(p) ?: return; val old = marked(p) ?: return; val link = outside.settle ?: return
        pick = null
        root.keepMemo(text.trim(), aim?.id) { to, undo ->
            // 그림에 붙은 메모는 글이 전부다. 형광펜은 남기고 글만 뗀다
            book.mark(old.pageId) { l -> if (old.style == MarkStyle.BOX) l.filter { it.id != old.id } else l.map { if (it.id == old.id) it.copy(memo = "") else it } }
            val unlink = link(from, to)
            outside.say("${to.title}에 옮겼어요", "보기" to { outside.write(to.noteId, to.pageId) }) {
                unlink(); undo(); book.mark(old.pageId) { l -> if (l.any { it.id == old.id }) l.map { if (it.id == old.id) old else it } else l + old }
            }
        }
    }

    // ---- 다른 화면과 맞추기

    /** 다른 화면에서 고쳤을 수 있으니 저장된 것을 다시 읽는다 */
    suspend fun arriveScreen() {
        root.settle()
        if (root.partnerOpen) root.partner.settle()
        // 같은 교재를 두 곳에서 고치면 나중 것이 앞의 것을 덮는다
        if (book.refresh(root.openIds())) { pick = null; book.current = book.current.coerceAtMost(book.document?.sheets?.lastIndex ?: 0) }
    }
    suspend fun leaveScreen() {
        val id = bookId ?: return
        book.settle()
        if (id in root.openIds()) { root.refresh(setOf(id)); if (root.partnerOpen) root.partner.refresh(setOf(id)) }
    }
    /** 작은 창을 닫을 때. 같은 교재를 다른 곳에서 열어 두었으면 고친 것을 보여 준다 */
    internal fun leaveSoon() { root.viewModelScope.launch { leaveScreen() } }
    /** 누른 창이 먼저 닫혀도 끝까지 한다. 창에 딸린 일은 창과 함께 취소된다 */
    internal fun finish(work: suspend () -> Unit) { root.viewModelScope.launch { work() } }
    fun flush() = book.flush()
}

/** 일정용 사본이 쓰일 곳 */
class UseFor(val key: String, val eventId: String?, val day: LocalDate, val name: String, val label: String, val time: String)

/** 새 형광펜이 지나간 자리의 예전 색은 걷어 낸다. 스티커메모가 붙은 것은 남긴다. 다 덮였으면 null */
internal fun Highlight.under(top: Highlight): Highlight? {
    if (style != MarkStyle.FILL || memo.isNotEmpty()) return this
    val left = boxes.flatMap { b ->
        var parts = listOf(b)
        for (t in top.boxes) {
            val tall = minOf(b.y + b.h, t.y + t.h) - maxOf(b.y, t.y)
            if (tall < minOf(b.h, t.h) * .5f) continue
            parts = parts.flatMap { q -> if (t.x >= q.x + q.w || t.x + t.w <= q.x) listOf(q) else listOf(q.copy(w = t.x - q.x), q.copy(x = t.x + t.w, w = q.x + q.w - t.x - t.w)).filter { it.w > 2f } }
        }
        parts
    }
    return if (left == boxes) this else if (left.isEmpty()) null else copy(area = left.encodeArea())
}
