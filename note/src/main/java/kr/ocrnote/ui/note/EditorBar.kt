package kr.ocrnote.ui.note

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import kr.itda.ui.LocalBarBack
import kr.itda.ui.BackTile
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.LocalBarOpen
import kr.itda.ui.LocalBarRoom
import kr.itda.ui.LocalPalette
import kr.itda.ui.Pill
import kr.itda.ui.Segments
import kr.itda.ui.T
import kr.itda.ui.tap
import kr.ocrnote.Recorder
import kr.ocrnote.core.note.Dock
import kr.ocrnote.core.note.SetKind
import kr.ocrnote.core.note.ShapeKind
import kr.ocrnote.data.Document
import kr.ocrnote.data.InkTool
import kr.ocrnote.data.Paper
import kr.ocrnote.data.tapes
import kr.ocrnote.ui.Muted
import kr.ocrnote.ui.popupGuard
import kr.ocrnote.ui.softCard

/** 편집 화면의 단추. 끄면 흐려지고, 고르면 바탕이 찬다 */
@Composable
internal fun BarTap(icon: Glyph, label: String, modifier: Modifier = Modifier, on: Boolean = false, enabled: Boolean = true, box: Dp = 44.dp, tint: Color? = null, fill: Color? = null, action: () -> Unit) {
    val p = LocalPalette.current
    Box(modifier.size(box, 48.dp).clip(RoundedCornerShape(14.dp)).background(fill ?: if (on) p.noteB else Color.Transparent)
        .clickable(enabled = enabled, role = Role.Button, onClick = action).semantics { contentDescription = label }.alpha(if (enabled) 1f else .35f), Alignment.Center) {
        Icon(icon, 22.dp, tint ?: if (on) p.note else p.ink)
    }
}

/** 눌린 자리를 기억해 그 아래에 창을 연다 */
@Composable
private fun Modifier.anchors(set: (Rect) -> Unit): Modifier = onGloballyPositioned { set(it.boundsInRoot()) }

/** 나란히 볼 때 지금 쓰는 칸에 넣는 쪽 넘김 막대 */
internal val LocalPagePill = compositionLocalOf<(@Composable BoxScope.() -> Unit)?> { null }

private enum class Side { BOOK, BOTH, NOTE }

/**
 * 도구 줄이 보는 노트. 획을 긋거나 지울 때마다 도구 줄 전체를 다시 짜면 펜을 뗄 때 멈칫한다.
 * 제목, 쪽, 글, 층, 가리개가 그대로면 앞의 것을 그대로 준다. 획이 필요한 창은 [NotesModel.document]를 본다
 */
internal class Frame {
    private var last: Document? = null
    fun of(doc: Document): Document {
        val was = last
        if (was != null && was !== doc && was.same(doc)) return was
        last = doc
        return doc
    }
    private fun Document.same(o: Document) = sheets.size == o.sheets.size && note.copy(updatedAt = o.note.updatedAt) == o.note && dayOf(note.updatedAt) == dayOf(o.note.updatedAt) &&
        sheets.indices.all { i -> val a = sheets[i]; val b = o.sheets[i]
            a === b || a.page == b.page && a.activeId == b.activeId && a.layers == b.layers && a.elements == b.elements && a.marks == b.marks && a.shortcuts == b.shortcuts && a.tapes().map { it.id } == b.tapes().map { it.id } }
}

/** 쪽 번호와 저장 중 표시. 획마다 바뀌므로 이 글만 따로 다시 짠다 */
@Composable
private fun PageCount(model: NotesModel, all: Int) = T((if (model.isSaved) "" else "저장 중, ") + "${model.current + 1}쪽, 모두 ${all}쪽", 12.sp, color = LocalPalette.current.mut, lines = 1)

@Composable
internal fun EditorTools(doc: Document, model: NotesModel, root: NotesModel, input: PanelInput, menu: () -> Unit, pages: @Composable () -> Unit) {
    val p = LocalPalette.current
    val ink = model.ink
    val phone = LocalConfiguration.current.screenWidthDp < 600
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val enabled = !model.busy
    val sheet = doc.at(model.current)
    var more by remember { mutableStateOf(false) }
    var layers by remember { mutableStateOf(false) }
    var browse by remember { mutableStateOf(false) }
    var textbook by remember { mutableStateOf(false) }
    var rename by rememberSaveable { mutableStateOf(false) }
    var letters by remember { mutableStateOf(false) }
    val drawer = kr.ocrnote.ui.photo.LocalPhotoDrawer.current
    val system = rememberLauncherForActivityResult(PickVisualMedia()) { uri -> uri?.let(model::photo) }
    val photo = { if (drawer != null) drawer.toggle(kr.ocrnote.ui.photo.notePlace(root, drawer)) else system.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
    var practice by remember(sheet.page.id) { mutableStateOf("") }
    val settings = BackupMenu(root, listOf(doc.note), editing = true)
    val drawing = !ink.text && model.selected == null && !ink.erasing && !ink.shapes && !ink.lasso && model.editing == null
    val taping = drawing && !ink.laser && ink.brush.tool == InkTool.TAPE

    LaunchedEffect(doc.note.id, Recorder.version) { model.player.load(doc.note.id) }
    LaunchedEffect(Recorder.failed) { if (Recorder.failed) model.recordingError = "녹음을 시작하지 못했습니다." }
    LaunchedEffect(root.openId) { root.openId?.let { if (it !in root.opened) root.keepOpen(root.opened + it) } }
    BackHandler(model.full) { model.full = false }
    BackHandler(ink.panel || ink.shapePanel || ink.shapeMenu || ink.popup != null || ink.selectionOption != null) { ink.closePanel() }
    if (layers) LayerPanel((model.document ?: doc).at(model.current), model, input) { layers = false }
    if (browse) PageBrowser(model.document ?: doc, model) { browse = false }
    if (rename) NameDialog("이름 바꾸기", doc.note.title, { rename = false }, model::title)
    if (textbook) TextbookPicker(root) { textbook = false }

    /** 하던 것을 접고 다른 도구로 넘어간다 */
    fun leave() { focus.clearFocus(); model.clearSelection(); ink.exitSpecial(); model.picked = null }
    fun openLayers() { leave(); layers = true }

    // 교재, 나란히, 공책
    val tabs = root.links.tabs
    val id = root.openId
    val bookOf = tabs.firstOrNull { it.member.noteId == id }?.member?.bookId
    val isBook = root.isBook
    val side = when { root.paired -> Side.BOTH; isBook -> Side.BOOK; else -> Side.NOTE }
    fun show(to: Side) {
        if (id == null || to == side || root.busy) return
        ink.closePanel()
        when (to) {
            Side.BOOK -> when {
                root.paired -> root.links.toggle(root)
                bookOf != null -> { root.views.edit().putBoolean("$bookOf.paired", false).apply(); root.switchTo(bookOf) }
                else -> textbook = true
            }
            Side.BOTH -> when {
                isBook -> if (root.links.members.isEmpty()) menu() else root.links.toggle(root)
                bookOf != null -> { root.views.edit().putString("$bookOf.member", id).putBoolean("$bookOf.paired", true).apply(); root.switchTo(bookOf) }
                else -> textbook = true
            }
            Side.NOTE -> {
                val note = root.partner.document?.note?.id?.takeIf { root.paired } ?: root.views.getString("$id.member", null)?.takeIf { m -> root.links.members.any { it.member.noteId == m } } ?: root.links.members.firstOrNull()?.member?.noteId
                if (note == null) menu() else root.alone(note)
            }
        }
    }
    val sides: @Composable (Modifier) -> Unit = { m ->
        kr.itda.ui.Pair2(if (phone) listOf(Side.BOOK to "문서", Side.NOTE to "노트") else listOf(Side.BOOK to "문서", Side.BOTH to "나란히", Side.NOTE to "노트"),
            side, p.note, m, fill = phone) { show(it) }
    }

    @Composable
    fun history() {
        BarTap(Glyph.UNDO, "되돌리기", enabled = enabled && model.history.canUndo) { model.replay(true) }
        BarTap(Glyph.REDO, "다시 하기", enabled = enabled && model.history.canRedo) { model.replay(false) }
    }

    val outside = LocalOutside.current
    val r = root.reader
    val inPane = LocalPane.current != null
    var pieces by remember { mutableStateOf(false) }
    val besides = r.beside && roomyBook(phone, isBook, root.paired, inPane)
    if (pieces) PiecePicker(root) { b -> pieces = false; if (b != null) { r.useNote(doc.note.id, b); outside?.read?.invoke(b, null, null) } }
    if (root.ink.arranging) ToolsSheet(root.ink) { root.ink.arranging = false }
    val drops = remember { DropPages() }
    // 옆줄: 그날 일정과 함께 볼 공책
    val screen = LocalConfiguration.current.screenWidthDp
    val roomy = screen >= 840
    val pageText = PageText(Material(doc.note.id, null, 0, doc.note.displayTitle, false), sheet.page.id,
        sheet.elements.filter { it.type == kr.ocrnote.data.BlockType.TEXT }.sortedBy { it.y }.joinToString("\n") { it.text }, dayOf(doc.note.updatedAt))
    // 직접 접거나 편 적이 있으면 그대로 두고, 없으면 일정이 있는 날에만 편 채로 연다
    var rail by remember(doc.note.id) { mutableStateOf(if (root.views.contains("rail")) root.views.getBoolean("rail", false) else screen >= 1000 && outside?.hint?.invoke(pageText)?.empty == false) }
    fun rail(on: Boolean) { rail = on; root.views.edit().putBoolean("rail", on).apply() }
    var railRoom by remember { mutableFloatStateOf(root.views.getFloat("rail.w", 288f)) }
    // 짝지은 문서가 없으면 '문서 / 노트'를 숨기고, 날짜와 잇기를 제목 줄로 올린다
    val single = !isBook && bookOf == null && !root.paired
    /** 이 노트의 날짜. 누르면 달력에서 노트를 찾는다 */
    @Composable
    fun dayText() {
        val d = outside?.day(doc.note.id, dayOf(doc.note.updatedAt)) ?: return
        Row(Modifier.heightIn(min = 32.dp).tap { focus.clearFocus(); ink.closePanel(); outside.calendar(d) }.semantics(mergeDescendants = true) { contentDescription = "${d.monthValue}월 ${d.dayOfMonth}일, 달력에서 노트 찾기" }, Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
            T(if (phone && single && d.month == LocalDate.now().month) "${d.dayOfMonth}일" else "${d.monthValue}월 ${d.dayOfMonth}일", 12.sp, color = p.note, weight = FontWeight.Medium, lines = 1); Icon(Glyph.DOWN, 11.dp, p.note)
        }
    }
    @Composable
    fun tieLabel(modifier: Modifier = Modifier, low: Boolean = false) {
        if (outside == null) return
        val quick = outside.quick(model.materials())
        TieLabel(outside.tied(doc.note.id, sheet.page.id), modifier, if (low) 32.dp else 44.dp, quick?.first) { if (enabled) { ink.closePanel(); if (quick != null) quick.second() else outside.tie(root.materials(), root.cutting()) } }
    }

    val pane = LocalPane.current; val desk = LocalDesk.current
    val header: @Composable () -> Unit = if (pane != null) ({
        Row(Modifier.fillMaxWidth().height(48.dp).background(if (p.dark) Color(0xff343b46) else Color(0xffe4e8ef)).then(pane.drag).padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).height(48.dp).tap("다른 노트 고르기", onClick = pane.choose), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                T(doc.note.displayTitle, 15.sp, Modifier.weight(1f, false), weight = FontWeight.Bold, lines = 1); Icon(Glyph.DOWN, 13.dp, p.mut)
            }
            history()
            pane.expand?.let { BarTap(Glyph.FULL, "나란히 보기", action = it) }
            BarTap(Glyph.CLOSE, "노트 닫기", action = pane.close)
        }
    }) else ({
        val room = LocalBarRoom.current
        Row(Modifier.fillMaxWidth().height(64.dp).padding(start = room, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            // 휴대폰에서 메인탭을 펼치면 그 자리를 비운다
            if (LocalBarOpen.current) return@Row
            if (desk != null) desk.lead() else if (LocalBarBack.current) Spacer(Modifier.width(4.dp)) else BackTile("뒤로", p.note, p.noteB, enabled = enabled, onClick = root::close)
            if (desk != null && phone) { desk.views(); Spacer(Modifier.weight(1f)) } else Column(Modifier.weight(1f).clickable(enabled, "이름 바꾸기") { model.selected = null; rename = true }.padding(vertical = if (phone && single) 0.dp else 4.dp)) {
                T(doc.note.displayTitle, 16.sp, weight = FontWeight.Bold, lines = 1)
                val low = phone && single && outside != null
                Row(Modifier.padding(top = if (low) 2.dp else 0.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    if (!isBook && outside != null) dayText() else T(dayName(dayOf(doc.note.updatedAt), LocalDate.now()), 12.sp, color = p.mut, lines = 1)
                    if (low) tieLabel(Modifier.weight(1f, false), true) else PageCount(model, doc.sheets.size)
                }
            }
            RecordingBadge()
            if (phone) history() else { if (desk != null) desk.views() else if (!single) sides(Modifier.padding(horizontal = 6.dp)) else Spacer(Modifier.width(6.dp)); tieLabel(Modifier.widthIn(max = 220.dp)); if (roomy && !isBook && !root.paired && outside != null) BarTap(Glyph.SIDE, "옆줄", on = rail) { rail(!rail) } }
            BarTap(Glyph.MORE, "더보기") { ink.closePanel(); more = true }
        }
        if (phone && desk == null && !(single && outside != null)) Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { sides(Modifier.weight(1f)); tieLabel(Modifier.widthIn(max = 150.dp)) }
        if (!phone && root.opened.size > 1) BookTabs(root)
    })

    // 도구 줄
    var addAt by remember { mutableStateOf(Rect.Zero) }
    @Composable
    fun addTap() {
        BarTap(Glyph.ADD, "넣기", Modifier.padding(start = 2.dp).anchors { addAt = it }, enabled = enabled, box = 42.dp, tint = p.note, fill = p.noteB) {
            val open = ink.popup != Popup.ADD
            ink.closePanel(); ink.anchor = addAt; ink.popup = if (open) Popup.ADD else null
        }
    }
    var eraserAt by remember { mutableStateOf(Rect.Zero) }
    val case: @Composable () -> Unit = {
        CaseTap(ink, phone, enabled)
    }
    @Composable
    fun tool(t: BarTool) {
            val on = when (t) { BarTool.SHAPE -> ink.shapes; BarTool.PIECE -> r.beside; BarTool.TABLE -> ink.popup == Popup.TABLE; BarTool.LAYER -> layers; else -> null }
            val ready = when (t) {
                BarTool.LAYER -> sheet.page.retryFrom == null
                BarTool.PIECE -> !isBook && !root.paired && !inPane
                else -> true
            }
            StripTap(t.icon, t.label, on = on, enabled = enabled && ready) { at -> when (t) {
                BarTool.LAYER -> openLayers()
                BarTool.SHAPE -> { val open = ink.shapePanel; focus.clearFocus(); model.clearSelection(); model.picked = null; ink.drawShapes(); ink.anchor = at; ink.shapePanel = !open }
                BarTool.PICTURE -> { leave(); if (model.writable()) photo() }
                BarTool.PIECE -> { ink.closePanel(); if (phone) pieces = true else if (r.beside) r.beside = false else r.showBeside() }
                BarTool.PAGE -> { leave(); model.addPage() }
                BarTool.PAGES -> { ink.closePanel(); browse = true }
                BarTool.TABLE -> { val open = ink.popup != Popup.TABLE; leave(); ink.anchor = at; ink.popup = if (open) Popup.TABLE else null }
                BarTool.COVERS -> {
                    val tapes = sheet.tapes(); val open = tapes.any { model.openedTapes[it.id] != true }
                    for (x in tapes) if (open) model.openedTapes[x.id] = true else model.openedTapes.remove(x.id)
                    outside?.say?.invoke(if (tapes.isEmpty()) "이 쪽에는 가리개가 없어요" else if (open) "가리개를 모두 걷었어요" else "가리개로 모두 가렸어요", null, null)
                }
            } }
    }
    @Composable
    fun eraser() {
        BarTap(Glyph.ERASER, "지우개", Modifier.anchors { eraserAt = it }, ink.erasing && model.selected == null, enabled, if (phone) 40.dp else 44.dp) {
            val again = ink.erasing && model.selected == null
            val open = ink.panel
            leave()
            ink.anchor = eraserAt
            ink.erasing = true
            ink.panel = again && !open
        }
    }
    val dock = root.ink.bar.dock
    /** 접힌 펜 줄: 지금 펜, 지금 색, 바로 전 펜. 펜을 누르면 펼쳐진다 */
    @Composable
    fun few(vertical: Boolean) {
        val pen = ink.pen ?: MyPen(ink.brush)
        @Composable
        fun one(it: MyPen, modifier: Modifier) = Box(modifier.size(if (vertical) 48.dp else 38.dp, if (vertical) 42.dp else 48.dp).clipToBounds(), Alignment.TopCenter) { Box(Modifier.padding(top = 7.dp)) { PenPicture(it, it.tint(ink)) } }
        val body = @Composable {
            one(pen, Modifier.semantics(mergeDescendants = true) { contentDescription = "펜 줄 펼치기, 지금은 ${pen.label}" }.tap { focus.clearFocus(); ink.fold(false) })
            var at by remember { mutableStateOf(Rect.Zero) }
            Box(Modifier.anchors { at = it }.size(if (vertical) 48.dp else 38.dp, if (vertical) 38.dp else 48.dp).semantics { contentDescription = "지금 펜 고치기" }.tap { val open = ink.panel; ink.closePanel(); ink.anchor = at; ink.erasing = false; ink.panel = !open }, Alignment.Center) {
                Box(Modifier.size(20.dp).background(pen.tint(ink), CircleShape).border(1.dp, Color.Black.copy(alpha = .12f), CircleShape))
            }
            ink.lastPen?.let { i -> val old = ink.pens[i]; one(old, Modifier.alpha(.62f).semantics(mergeDescendants = true) { contentDescription = "바로 전 펜 ${old.label}" }.tap { focus.clearFocus(); model.clearSelection(); ink.text = false; ink.press(i, false) }) }
        }
        if (vertical) Column(horizontalAlignment = Alignment.CenterHorizontally) { body() } else Row(verticalAlignment = Alignment.CenterVertically) { body() }
    }
    @Composable
    fun foldTap(vertical: Boolean) = BarTap(if (vertical) Glyph.UP else Glyph.LEFT, "펜 줄 접기", box = if (vertical) 48.dp else 34.dp, tint = p.mut) { ink.fold(true) }
    val strip = rememberStrip()
    fun openAt(what: Popup, at: Rect) { val open = ink.popup != what; ink.closePanel(); ink.anchor = at; ink.popup = if (open) what else null }
    val hand = ink.hand
    @Composable
    fun part(k: StripPart) { when (k) {
        StripPart.PENS -> { case(); Pens(model, enabled, drawing, false) }
        StripPart.INK -> { QuickColors(ink, enabled); if (!ink.laser) QuickWidths(ink, enabled) }
        StripPart.EDIT -> {
            StripTap(Glyph.LASSO, "올가미", on = ink.lasso, enabled = enabled) { val on = ink.lasso; leave(); ink.erasing = false; ink.lasso = !on }
            tool(BarTool.TABLE); tool(BarTool.SHAPE)
        }
        StripPart.HELP -> {
            val more = { at: Rect -> openAt(Popup.HAND, at) }
            StripTap(Glyph.SMART, "스마트선", on = hand.guide, long = more) { hand.set(guide = !hand.guide) }
            StripTap(Glyph.LINE_UP, "줄 맞춤", on = hand.align, long = more) { hand.set(align = !hand.align) }
            StripTap(Glyph.EVEN, "크기 고르게", on = hand.even != Even.OFF, long = more) { hand.flipEven() }
        }
        StripPart.PAGE -> {
            tool(BarTool.LAYER)
            StripTap(Glyph.LOCK, "필기 잠금") { ink.closePanel(); leave(); model.lock(true) }
            StripTap(Glyph.FIND, "찾기", name = "노트에서 찾기", on = model.finder.open) { ink.closePanel(); model.finder.open = !model.finder.open }
            for (t in ink.tools) tool(t)
            StripTap(Glyph.ORDER, "순서 바꾸기", on = ink.popup == Popup.ORDER) { openAt(Popup.ORDER, it) }
        }
    } }
    // 쥔 펜이 바뀌면 그 펜이 보이는 자리로 민다. 다른 묶음을 보고 있을 때는 건드리지 않는다
    val penStep = with(androidx.compose.ui.platform.LocalDensity.current) { (if (phone) 37.dp else 44.dp).roundToPx() }
    LaunchedEffect(ink.penAt, ink.caseAt) {
        val from = strip.spots[StripPart.PENS]?.first ?: return@LaunchedEffect; val s = strip.scroll
        if (strip.at(ink.strip) != StripPart.PENS || ink.penAt < 0) return@LaunchedEffect
        val left = from + penStep * (ink.penAt + 1)
        if (left < s.value) s.animateScrollTo(maxOf(0, left - penStep)) else if (left + penStep * 2 > s.value + s.viewportSize) s.animateScrollTo(minOf(s.maxValue, left + penStep * 5 / 2 - s.viewportSize))
    }
    val tables = model.tables
    val tabling = tables.on != null && !tables.inked && !model.locked && !ink.lasso && !ink.shapes && tables.find() != null
    val low = LocalConfiguration.current.screenHeightDp < 480
    // 키보드가 올라와 좁으면 글 도구 한 줄만 남긴다. 되돌리기와 다 썼어요는 그 줄에 있다
    val folded = kr.itda.ui.LocalSpace.current.fold && (model.editing != null || model.tables.typing != null)
    val toolRow: @Composable () -> Unit = {
        val whole = dock == Dock.TOP && !ink.folded
        val parts = ink.strip.filter { whole || it != StripPart.PENS && it != StripPart.INK }
        val named = whole && !low && !folded && !ink.text && !model.locked && !tabling
        val groups = parts.map { k -> (k as Any) to @Composable { part(k) } }
        val done: @Composable () -> Unit = { BarTap(Glyph.OK, "키보드 내리기", Modifier.padding(start = 4.dp), box = 46.dp, tint = p.onAccent, fill = p.note) { focus.clearFocus(); model.clearSelection() } }
        val write: @Composable () -> Unit = {
            WriteMode(ink.text || model.editing != null, enabled) { text ->
                if (!text) { leave(); ink.text = false; ink.erasing = false }
                else if (model.editing == null) { leave(); ink.erasing = false; if (sheet.page.pdfId != null) model.addText() else { ink.text = true; model.write() } }
            }
        }
        if (tabling) TableStrip(model, p.note, p.noteB, Modifier.fillMaxWidth().padding(horizontal = 4.dp))
        else if (named && phone) Column {
            // 휴대폰: 위에는 늘 쓰는 것과 묶음 이름, 아래에는 줄 전체
            Row(Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                write(); StripJumps(strip, parts.map { it to it.label }, Modifier.padding(start = 6.dp).weight(1f)); eraser(); addTap(); foldTap(false)
            }
            Row(Modifier.fillMaxWidth().padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) { BarGrip(root.ink, false); Strip(strip, groups, Modifier.weight(1f)) }
        }
        else BoxWithConstraints(Modifier.fillMaxWidth().height(if (folded) 50.dp else if (ink.text || model.locked) 54.dp else 60.dp)) {
            if (model.locked) Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
                Icon(Glyph.LOCK, 20.dp, p.note); T("필기 잠금 중이에요", 15.sp, Modifier.weight(1f), weight = FontWeight.Medium, lines = 1)
                Box(Modifier.height(40.dp).clip(RoundedCornerShape(12.dp)).background(p.noteB).tap("필기 잠금 풀기") { model.lock(false) }.padding(horizontal = 14.dp), Alignment.Center) { T("풀기", 14.sp, color = p.note, weight = FontWeight.Bold) }
            } else Row(Modifier.fillMaxSize().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!folded || !ink.text) write()
                if (ink.text) {
                    WriteTools(model, letters, { letters = !letters }, Modifier.weight(1f), if (phone) 35.dp else 44.dp)
                    addTap()
                    if (outside != null) {
                        val ready = model.listToSend().isNotEmpty()
                        Box(Modifier.padding(start = 4.dp).height(44.dp).clip(RoundedCornerShape(12.dp)).background(if (ready) p.calB else Color.Transparent).tap {
                            outside.flow(model.listToSend(), root.materials().last { !it.textbook }) }.padding(horizontal = if (phone) 9.dp else 12.dp), Alignment.Center) { T("flow로", 14.sp, color = if (ready) p.cal else p.mut, weight = FontWeight.Bold, lines = 1) }
                    }
                    if (folded) { BarTap(Glyph.UNDO, "되돌리기", enabled = enabled && model.history.canUndo, box = 42.dp) { model.replay(true) }; if (!phone) BarTap(Glyph.REDO, "다시 하기", enabled = enabled && model.history.canRedo, box = 42.dp) { model.replay(false) }; done() }
                    else if (!phone && LocalPane.current == null) history()
                    return@Row
                }
                // 지우개와 넣기와 되돌리기는 오른쪽 끝에 늘 있고, 펜 줄은 남는 자리를 다 쓴다
                if (dock == Dock.TOP) { BarGrip(root.ink, false); if (ink.folded) few(false) }
                Strip(strip, groups, Modifier.weight(1f))
                if (whole) foldTap(false)
                eraser(); addTap()
                if (!phone && LocalPane.current == null) history()
            }
        }
        if (named && !phone) StripJumps(strip, parts.map { it to it.label }, Modifier.fillMaxWidth().padding(start = 108.dp, bottom = 4.dp), 28.dp)
        Box(Modifier.fillMaxWidth().height(1.dp).background(p.ln))
    }

    val pill: @Composable BoxScope.() -> Unit = {
        // 휴대폰에서는 시간을 쓴 줄을 아래 단추로 일정에 넣는다
        val lines = if (ink.text && !(rail && roomy)) outside?.lines?.invoke(pageText) ?: 0 else 0
        if (lines > 0 && !folded) Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(48.dp).background(p.noteB).tap { focus.clearFocus(); outside?.addLines?.invoke(pageText) }.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Icon(Glyph.CALENDAR, 19.dp, p.note); T("시간을 쓴 줄 ${lines}개", 14.sp, Modifier.weight(1f), p.note); T("일정으로", 14.sp, color = p.note, weight = FontWeight.Bold)
        } else PagePill(model, doc, { browse = true }, Modifier.align(if (besides) Alignment.BottomStart else Alignment.BottomCenter).padding(start = if (besides) 14.dp else 0.dp))
    }
    DockLayout(root.ink, model, root, header = {
        if (!folded && !(kr.itda.ui.LocalSpace.current.fold && model.finder.open)) header()
        toolRow()
        PracticeTools(model, sheet, taping, practice) { practice = it }
        if (!ink.text || letters) model.editing?.takeIf { it.id == model.selected }?.let { request ->
            doc.sheets.firstNotNullOfOrNull { page -> page.elements.find { it.id == request.id } }?.let { FormatBar(model, request, it) }
        }
        model.recordingError?.let { Muted(it) }
        if (model.player.open) PlaybackBar(model)
        if (model.finder.open) NoteFindBar(model, doc.note.id)
    }, horizontal = {
        val float = dock == Dock.FLOAT
        // 휴대폰에서 띄워 두면 색은 아래 줄에 놓는다
        Column {
            Row(Modifier.height(54.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                BarGrip(root.ink, false)
                if (ink.folded) few(false) else { case(); PenRow(model, enabled, drawing, false, Modifier.weight(1f, false)); if (!phone) QuickColors(ink, enabled); foldTap(false) }
            }
            if (phone && float) Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), Arrangement.Center) { QuickColors(ink, enabled) }
        }
    }, few = phone, small = {
        Row(Modifier.height(48.dp).padding(end = 6.dp), verticalAlignment = Alignment.CenterVertically) { BarGrip(root.ink, false); few(false) }
    }, verticalTools = {
        BarGrip(root.ink, true)
        if (ink.folded) few(true) else {
        case()
        PenRow(model, enabled, drawing, true, Modifier.weight(1f, false).heightIn(max = 224.dp))
        Box(Modifier.padding(vertical = 4.dp).size(28.dp, 1.dp).background(p.ln))
        Column(Modifier.weight(.8f, false).verticalScroll(rememberScrollState()).padding(bottom = 6.dp)) { QuickColors(ink, enabled, vertical = true) }
        foldTap(true)
        }
    }, side = { body ->
        if (outside == null || isBook || root.paired) body()
        else SideDock(rail, sideWidth(railRoom, screen), screen, ::rail, { railRoom = it; root.views.edit().putFloat("rail.w", it).apply() }, Modifier.fillMaxSize(), roomy && !model.full, outside.hint(pageText),
            Modifier.padding(end = if (root.ink.bar.dock == Dock.RIGHT) 54.dp else 0.dp), panel = { outside.side(pageText) }, content = body)
    }, pill = {
        // 나란히 볼 때는 지금 쓰는 칸 안에 둔다
        if (!root.paired) pill()
        // 낮은 화면에서 글을 치는 동안에는 띄운 문서를 잠깐 치운다. 닫지는 않는다
        if (besides && !model.full) Box(if (folded && low) Modifier.layout { m, c -> m.measure(c); layout(0, 0) { } } else Modifier) { BesideBook(r, drops) } }, pages = { CompositionLocalProvider(LocalDropPages provides if (besides) drops else LocalDropPages.current, LocalPagePill provides pill) { pages() } })

    if (more) MoreSheet(model.document ?: doc, model, root, { more = false }, layers = ::openLayers, browse = { browse = true }, side = { show(Side.BOTH) }, rename = { rename = true },
        bundle = menu, settings = { root.prepareBackup(settings) }, arrange = { root.ink.arranging = true }, practice = { practice = it })
}

/** 글과 펜 */
@Composable
private fun WriteMode(text: Boolean, enabled: Boolean, pick: (Boolean) -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.height(44.dp).clip(CircleShape).background(p.s2).padding(3.dp)) {
        for ((k, t) in listOf(true to "글", false to "펜")) Box(Modifier.size(41.dp, 38.dp).clip(CircleShape).background(if (k == text) p.sf else Color.Transparent)
            .selectable(k == text, enabled, Role.RadioButton) { pick(k) }.semantics { contentDescription = if (k) "글로 쓰기" else "펜으로 쓰기" }, Alignment.Center) {
            T(t, 14.sp, color = if (k == text) p.note else p.ink, weight = if (k == text) FontWeight.Bold else FontWeight.Normal)
        }
    }
}

/** 필통에서 솟은 내 펜. 쥔 펜은 올라오고, 한 번 더 누르면 고치는 창이 열린다 */
@Composable
private fun PenRow(model: NotesModel, enabled: Boolean, drawing: Boolean, vertical: Boolean, modifier: Modifier) {
    val ink = model.ink
    val width = if (LocalConfiguration.current.screenWidthDp < 600) 37.dp else 44.dp
    val scroll = rememberScrollState()
    val step = with(androidx.compose.ui.platform.LocalDensity.current) { (if (vertical) 40.dp else width).roundToPx() }
    // 쥔 펜이 가려져 있으면 보이는 자리로 민다
    LaunchedEffect(ink.penAt, ink.caseAt, scroll.viewportSize, scroll.maxValue) {
        if (scroll.viewportSize == 0 || scroll.maxValue == Int.MAX_VALUE) return@LaunchedEffect
        if (ink.penAt < 0) { scroll.animateScrollTo(0); return@LaunchedEffect }
        val left = ink.penAt * step
        if (left < scroll.value) scroll.animateScrollTo(maxOf(0, left - step / 2))
        else if (left + step > scroll.value + scroll.viewportSize) scroll.animateScrollTo(left + step * 3 / 2 - scroll.viewportSize)
    }
    // 더 있는 쪽 끝을 흐리게 해서 밀 수 있다는 것을 알린다
    val row = modifier.graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        val fade = 20.dp.toPx()
        val end = if (vertical) size.height else size.width
        fun edge(from: Color, to: Color, a: Float, b: Float) = drawRect(if (vertical) androidx.compose.ui.graphics.Brush.verticalGradient(listOf(from, to), a, b) else androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(from, to), a, b), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
        if (scroll.canScrollBackward) edge(Color.Transparent, Color.Black, 0f, fade)
        if (scroll.canScrollForward) edge(Color.Black, Color.Transparent, end - fade, end)
    }
    if (vertical) Column(row.verticalScroll(scroll)) { Pens(model, enabled, drawing, true) }
    else Row(row.horizontalScroll(scroll), verticalAlignment = Alignment.CenterVertically) { Pens(model, enabled, drawing, false) }
}

/** 필통. 다른 필통으로 바꾼다 */
@Composable
internal fun CaseTap(ink: InkSettings, phone: Boolean, enabled: Boolean = true) {
    var at by remember { mutableStateOf(Rect.Zero) }
    BarTap(Glyph.CASE, "필통", Modifier.anchors { at = it }, ink.popup == Popup.CASE, enabled, if (phone) 36.dp else 40.dp) {
        val open = ink.popup != Popup.CASE
        ink.closePanel(); ink.anchor = at; ink.popup = if (open) Popup.CASE else null
    }
}

/** 펜들. 길게 누르면 바로 고치는 창이 열린다 */
@Composable
internal fun Pens(model: NotesModel, enabled: Boolean, drawing: Boolean, vertical: Boolean, /** 이 자리의 펜만 */ only: List<Int>? = null, loose: Boolean = true, before: () -> Unit = {}) {
    val ink = model.ink
    val focus = LocalFocusManager.current
    val width = if (LocalConfiguration.current.screenWidthDp < 600) 37.dp else 44.dp
    @Composable
    fun slot(pen: MyPen, on: Boolean, name: String, index: Int, press: () -> Unit) {
        var at by remember { mutableStateOf(Rect.Zero) }
        val lift by androidx.compose.animation.core.animateDpAsState(if (on) 2.dp else 11.dp, label = "pen")
        Box((if (vertical) Modifier.size(48.dp, 40.dp) else Modifier.size(width, 54.dp)).anchors { at = it }.clipToBounds()
            .combinedClickable(enabled = enabled, role = Role.RadioButton, onLongClickLabel = "펜 고치기", onLongClick = { focus.clearFocus(); model.clearSelection(); ink.text = false; before(); ink.anchor = at; ink.openPen(index) }) {
                focus.clearFocus()
                model.clearSelection()
                ink.text = false
                ink.anchor = at
                before(); press()
            }.semantics { contentDescription = name; this[androidx.compose.ui.semantics.SemanticsProperties.Selected] = on }, Alignment.TopCenter) {
            Box(Modifier.padding(top = if (vertical) lift / 2 else lift + 3.dp)) { PenPicture(pen, pen.tint(ink)) }
        }
    }
    @Composable
    fun pens() {
        // 에어 커맨드에서 고른 펜이 필통에 없으면 쥐고 있는 동안 맨 앞에 보인다
        if (loose && ink.penAt < 0) MyPen(ink.brush).let { now ->
            slot(now, drawing, "지금 펜 ${now.label}", -1) { ink.pressLoose(drawing) }
            Box((if (vertical) Modifier.padding(vertical = 3.dp).size(28.dp, 1.dp) else Modifier.padding(horizontal = 3.dp).size(1.dp, 28.dp)).background(LocalPalette.current.ln))
        }
        ink.pens.forEachIndexed { i, pen -> if (only == null || i in only) key(i) { slot(pen, drawing && i == ink.penAt, "내 펜 ${i + 1} ${pen.label}", i) { ink.press(i, drawing) } } }
    }
    pens()
}

/** 바로 바꾸는 굵기. 길게 누르면 지금 굵기를 담는다 */
@Composable
internal fun QuickWidths(ink: InkSettings, enabled: Boolean) {
    val p = LocalPalette.current; val b = ink.brush; val kind = b.kind
    ink.presets(kind).forEachIndexed { i, mm ->
        val on = kotlin.math.abs(mm - b.mm) < .001f
        Box(Modifier.size(36.dp, 48.dp).clip(RoundedCornerShape(12.dp)).background(if (on) p.noteB else Color.Transparent)
            .combinedClickable(enabled = enabled, onLongClickLabel = "지금 굵기 담기", onLongClick = { ink.savePresetWidth(kind, i, b.mm) }) { ink.erasing = false; ink.applyBrush(b.withMm(mm)) }
            .semantics { contentDescription = "빠른 굵기 ${i + 1}"; this[androidx.compose.ui.semantics.SemanticsProperties.Selected] = on }, Alignment.Center) {
            Box(Modifier.size(mmDp(mm, 3f, 20f)).background(if (on) p.note else p.ink, CircleShape))
        }
    }
}

@Composable
internal fun QuickColors(ink: InkSettings, enabled: Boolean, vertical: Boolean = false) {
    var edit by remember { mutableStateOf<Int?>(null) }
    @Composable
    fun dots() {
        if (ink.laser) for (c in kr.ocrnote.core.note.LaserColor.entries) ColorDot("빠른 레이저 ${c.label}", if (c == kr.ocrnote.core.note.LaserColor.RAINBOW) Color(0xffa03bff) else Color(c.argb), ink.laserColor == c, 20.dp, 32.dp, enabled) { ink.laserColor = c }
        else for (i in 0..5) {
            val c = ink.shortcut(i)
            ColorDot("빠른 색 ${i + 1}", Color(c), ink.brush.color == c, 20.dp, 32.dp, enabled, { edit = i }) { ink.erasing = false; ink.applyBrush(ink.brush.copy(color = c)) }
        }
    }
    if (vertical) Column { dots() } else Row { dots() }
    edit?.let { i ->
        kr.ocrnote.ui.GuardedAlert({ edit = null }, { T("빠른 색 ${i + 1} 고치기", 17.sp, weight = FontWeight.Bold) }, { TextTap("닫기", Modifier.padding(horizontal = 12.dp)) { edit = null } }, text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                for (group in palettes.values + listOf(ink.custom, ink.recent)) Colors(ink, group, ink.shortcut(i)) { ink.editShortcut(i, it); ink.applyBrush(ink.brush.copy(color = it)); edit = null }
            }
        })
    }
}

/** 태블릿에서 펼쳐 둔 공책 */
@Composable
private fun BookTabs(root: NotesModel) {
    val p = LocalPalette.current
    val books by root.books.seen(emptyList())
    val now = root.openId
    val band = if (p.dark) p.s2 else Color(0xffeeece4)
    Row(Modifier.fillMaxWidth().padding(start = 8.dp).height(42.dp).clip(RoundedCornerShape(topStart = 12.dp)).background(band), verticalAlignment = Alignment.Bottom) {
        Row(Modifier.weight(1f, false).horizontalScroll(rememberScrollState())) {
            for (id in root.opened) {
                val title = books.find { it.id == id }?.displayTitle ?: if (id == now) root.document!!.note.displayTitle else continue
                val on = id == now
                Row(Modifier.width(196.dp).height(if (on) 42.dp else 38.dp).clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)).background(if (on) p.bg else Color.Transparent)
                    .selectable(on, !root.busy, Role.Tab) { if (!on) root.alone(id) }.padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    T(title, 13.sp, Modifier.weight(1f), if (on) p.ink else p.mut, if (on) FontWeight.Bold else FontWeight.Normal, 1)
                    BarTap(Glyph.CLOSE, "$title 탭 닫기", box = 40.dp, tint = p.mut) {
                        val at = root.opened.indexOf(id)
                        val rest = root.opened - id
                        root.keepOpen(rest)
                        if (on) rest.getOrNull(at.coerceAtMost(rest.lastIndex))?.let { root.alone(it) } ?: root.close()
                    }
                }
            }
        }
        BarTap(Glyph.ADD, "다른 노트 열기", enabled = !root.busy, action = root::close)
    }
}

/** 아래 가운데의 쪽 단추 */
@Composable
private fun PagePill(model: NotesModel, doc: Document, browse: () -> Unit, modifier: Modifier) {
    val p = LocalPalette.current
    if (WindowInsets.isImeVisible1()) return
    Row(modifier.padding(bottom = 14.dp).softCard(16.dp).clip(RoundedCornerShape(16.dp)).background(p.sf).border(1.dp, p.ln, RoundedCornerShape(16.dp)).height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        BarTap(Glyph.LEFT, "이전 쪽", enabled = model.current > 0) { model.step(-1) }
        Row(Modifier.height(48.dp).tap(onClick = browse).padding(horizontal = 4.dp).semantics { contentDescription = "쪽 보기" }, Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
            T("${model.current + 1}/${doc.sheets.size}쪽", 14.sp, weight = FontWeight.Bold); Icon(Glyph.UP, 14.dp, p.mut)
        }
        BarTap(Glyph.RIGHT, "다음 쪽", enabled = model.current < doc.sheets.lastIndex) { model.step(1) }
        if (model.pinned) BarTap(Glyph.HAND, "쪽 고정 풀기", tint = p.note, fill = p.noteB) { model.pinned = false }
        if (LocalPane.current != null) return@Row
        Box(Modifier.size(1.dp, 24.dp).background(p.ln))
        BarTap(Glyph.FULL, if (model.full) "도구 보이기" else "쪽만 크게 보기", on = model.full) { model.ink.closePanel(); model.full = !model.full }
    }
}

@Composable
private fun WindowInsets.Companion.isImeVisible1() = ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0

/** ＋: 쪽에 넣을 것 */
@Composable
internal fun AddPanel(model: NotesModel, root: NotesModel) {
    val p = LocalPalette.current
    val ink = model.ink
    val context = LocalContext.current
    val live = Recorder.live
    val drawer = kr.ocrnote.ui.photo.LocalPhotoDrawer.current; val focus = LocalFocusManager.current
    val system = rememberLauncherForActivityResult(PickVisualMedia()) { uri -> ink.closePanel(); uri?.let(model::photo) }
    val microphone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        ink.closePanel()
        if (ok) { model.recordingError = null; Recorder.start(context, checkNotNull(model.document).note.id) } else model.micDenied = true
    }
    fun go(action: () -> Unit) { model.clearSelection(); ink.exitSpecial(); model.picked = null; action() }
    ToolCard(Modifier.width(300.dp)) {
        Row {
            Tile(Glyph.PICTURE, "사진", Modifier.weight(1f)) {
                if (model.writable()) { if (drawer == null) system.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) else go { ink.closePanel(); focus.clearFocus(); drawer.show(kr.ocrnote.ui.photo.notePlace(root, drawer)) } }
            }
            Tile(Glyph.CAMERA, "스캔", Modifier.weight(1f)) { go { if (model.writable()) model.importing = ImportStep.Sources } }
            Tile(Glyph.TEXT, "글상자", Modifier.weight(1f)) { go { ink.erasing = false; model.addText() } }
            Tile(Glyph.TABLE, "표", Modifier.weight(1f)) { go { ink.popup = Popup.TABLE } }
        }
        Row {
            Tile(Glyph.NEW_PAGE, "새 쪽", Modifier.weight(1f)) { go { model.addPage() } }
            Tile(Glyph.MIC, if (live != null) "녹음 끝내기" else "녹음", Modifier.weight(1f), !model.micDenied && (live == null || live.noteId == model.document?.note?.id)) {
                if (live != null) { Recorder.stop(context); ink.closePanel() }
                else if (androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) go { model.recordingError = null; Recorder.start(context, checkNotNull(model.document).note.id) }
                else microphone.launch(Manifest.permission.RECORD_AUDIO)
            }
            Tile(Glyph.PLAY, "녹음 듣기", Modifier.weight(1f), on = model.player.open) { go { model.player.open = !model.player.open; if (!model.player.open) model.player.release() } }
            Spacer(Modifier.weight(1f))
        }
        if (model.micDenied) T("녹음하려면 휴대폰 설정에서 마이크를 허용해 주세요.", 12.sp, Modifier.padding(6.dp), p.mut)
        Line()
        T("도형", 13.sp, Modifier.padding(4.dp), p.mut)
        fun draw() { model.clearSelection(); ink.drawShapes() }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            for (kind in (ink.favoriteShapes + listOf(ShapeKind.LINE, ShapeKind.ARROW, ShapeKind.RECTANGLE, ShapeKind.OVAL, ShapeKind.TRIANGLE, ShapeKind.STAR)).distinct().take(6)) ShapeChoice(ink, kind, p.ink, ::draw)
        }
        TextTap("도형 모두 보기", Modifier.fillMaxWidth(), Glyph.SHAPE) { draw(); ink.shapePanel = true }
    }
}

@Composable
internal fun Tile(icon: Glyph, label: String, modifier: Modifier = Modifier, enabled: Boolean = true, on: Boolean = false, action: () -> Unit) {
    val p = LocalPalette.current
    Column(modifier.heightIn(min = 72.dp).padding(3.dp).clip(RoundedCornerShape(14.dp)).background(if (on) p.noteB else Color.Transparent)
        .clickable(enabled = enabled, onClickLabel = null, role = Role.Button, onClick = action).alpha(if (enabled) 1f else .38f).padding(vertical = 9.dp, horizontal = 2.dp),
        Arrangement.spacedBy(5.dp), Alignment.CenterHorizontally) {
        Icon(icon, 24.dp, if (on) p.note else p.ink)
        T(label, 12.sp, color = if (on) p.note else p.ink, align = androidx.compose.ui.text.style.TextAlign.Center, height = androidx.compose.ui.unit.TextUnit.Unspecified)
    }
}

private class Doing(val icon: Glyph, val label: String, val enabled: Boolean = true, val on: Boolean = false, val action: () -> Unit)

/** ⋯: 보기, 넣기, 내보내기, 이 쪽 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MoreSheet(doc: Document, model: NotesModel, root: NotesModel, close: () -> Unit, layers: () -> Unit, browse: () -> Unit, side: () -> Unit, rename: () -> Unit, bundle: () -> Unit, settings: () -> Unit, arrange: () -> Unit, practice: (String) -> Unit) {
    val p = LocalPalette.current
    val book = bookPicker(model)
    val enabled = !model.busy
    val sheet = doc.at(model.current)
    val page = sheet.page
    val links = root.links
    val outside = LocalOutside.current
    @Composable
    fun group(title: String, items: List<Doing?>) {
        T(title, 13.sp, Modifier.padding(start = 4.dp, top = 12.dp, bottom = 2.dp), p.mut)
        for (row in items.filterNotNull().chunked(4)) Row {
            for (x in row) Tile(x.icon, x.label, Modifier.weight(1f), x.enabled, x.on) { close(); x.action() }
            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
    ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = p.bg) {
        Column(popupGuard(close, sheet = true).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
            T(doc.note.displayTitle, 19.sp, Modifier.padding(horizontal = 4.dp), weight = FontWeight.Bold, lines = 1)
            group("보기", listOf(
                Doing(Glyph.PAGES, "쪽 보기", action = browse),
                Doing(Glyph.FIND, "찾기") { model.finder.open = true },
                Doing(Glyph.LAYER, "층", enabled && page.retryFrom == null, action = layers),
                Doing(Glyph.SIDE, "나란히", enabled, root.paired) { if (root.paired) links.toggle(root) else side() },
                Doing(Glyph.HAND, if (model.pinned) "쪽 고정 풀기" else "쪽 고정", on = model.pinned) { model.pinned = !model.pinned },
                Doing(Glyph.LOCK, if (model.locked) "필기 잠금 풀기" else "필기 잠금", on = model.locked) { model.lock(!model.locked) },
                outside?.let { o -> Doing(Glyph.TIE, "잇기", enabled) { o.tie(root.materials(), root.cutting()) } },
                outside?.takeIf { it.knots(doc.note.id) > 0 }?.let { o -> Doing(Glyph.DOTS, "이음 ${o.knots(doc.note.id)}개") { o.list(doc.note.id, doc.sheets.any { it.page.pdfId != null }) } }))
            Segments(PageView.entries.map { it to it.label }, model.pageView, Modifier.fillMaxWidth().padding(top = 4.dp), fill = true) {
                model.pageView = it; model.wholePage = it == PageView.SINGLE; model.zoom = 1f; model.scrollTo = model.current
            }
            Segments(listOf(false to "너비 맞춤", true to "쪽 전체 보기"), model.wholePage, Modifier.fillMaxWidth().padding(top = 6.dp), fill = true) { model.wholePage = it; model.zoom = 1f; model.scrollTo = model.current }
            if (root.paired) group("문서와 노트 잇기", listOf(
                Doing(Glyph.TIE, if (links.selecting) "잇기 끝" else "잇기", on = links.selecting) { links.selecting = !links.selecting; links.area = null; links.noteSpot = null; links.relink = null },
                Doing(Glyph.LASSO, if (links.freehand) "올가미로" else "사각형으로", links.selecting) { links.freehand = !links.freehand },
                Doing(Glyph.NUMBERS, "이음 목록") { links.listing = true },
                Doing(Glyph.FLOW, "이음 선 보기", on = links.visible) { links.threads = !links.visible }))
            group("이 쪽", listOf(
                Doing(Glyph.LOOP, "다시 풀기", enabled && page.retryFrom == null) { practice("retry") },
                Doing(Glyph.NEW_PAGE, "빈 쪽 끼우기", enabled) { practice("blank") },
                Doing(Glyph.PDF, "PDF 쪽 넣기", enabled, action = book),
                page.spec?.takeIf { page.paper == Paper.SET }?.let { spec -> Doing(Glyph.COPY, when (spec.kind) {
                    SetKind.CORNELL -> "이 장에 쪽 더하기"; SetKind.LEGAL -> "이 구역에 쪽 더하기"; SetKind.PLANNER -> "같은 모양 쪽 더하기"
                }, enabled) { model.addSetPage(model.current) } },
                if (sheet.shortcuts.isNotEmpty()) Doing(Glyph.GO, "이 쪽의 바로가기", enabled) { practice("shortcuts") } else null,
                if (page.pdfId != null) Doing(Glyph.RIGHT, "오른쪽 여백", enabled && page.rightMargin * 2 < page.width) { model.extend(true) } else null,
                if (page.pdfId != null) Doing(Glyph.DOWN, "아래 여백", enabled && page.bottomMargin * 2 < page.height) { model.extend(false) } else null))
            group("내보내기", listOf(
                Doing(Glyph.PDF, "PDF로", enabled) { model.export.open(doc.note.id, false, doc, model.current) },
                Doing(Glyph.PRINT, PRINT, enabled) { model.export.open(doc.note.id, true, doc, model.current) },
                Doing(Glyph.SHARE, "공유", enabled) { root.prepareBackup { root.shareBook = doc.note.id } },
                Doing(Glyph.SAVE, "백업", enabled) { root.prepareBackup { root.backups.page = BackupPage.MENU } }))
            group("노트", listOf(
                Doing(Glyph.PEN, "이름 바꾸기", enabled, action = rename),
                if (root.isBook) Doing(Glyph.BOOK, if (links.exists) "나란히 볼 노트" else "나란히 볼 노트 정하기", enabled, action = bundle) else null,
                Doing(Glyph.WRENCH, "도구 줄 고치기", action = arrange),
                Doing(Glyph.GEAR, "설정", enabled, action = settings)))
            T("노트를 열면", 13.sp, Modifier.padding(start = 4.dp, top = 12.dp, bottom = 6.dp), p.mut)
            Segments(WriteFirst.entries.map { it to it.label }, model.ink.opening, Modifier.fillMaxWidth(), fill = true) { model.ink.openWith(it) }
        }
    }
}

private fun roomyBook(phone: Boolean, book: Boolean, paired: Boolean, pane: Boolean) = !phone && !book && !paired && !pane

/** 도구 줄에 무엇을 꺼내 둘지 고른다 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ToolsSheet(ink: InkSettings, close: () -> Unit) {
    val p = LocalPalette.current
    val now = ink.tools
    ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = p.bg) {
        Column(popupGuard(close, sheet = true).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 20.dp)) {
            T("도구 줄 고치기", 20.sp, weight = FontWeight.Bold)
            T("고른 도구는 펜 줄의 쪽 묶음에 나와요. 지우개, 올가미, 표, 도형, 층, 넣기는 늘 있어요.", 13.sp, Modifier.padding(top = 6.dp, bottom = 8.dp), p.mut)
            for (t in now + (BarTool.entries - now.toSet() - FIXED_TOOLS)) Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
                val on = t in now; val at = now.indexOf(t)
                Row(Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(14.dp)).background(if (on) p.noteB else p.s2).toggleable(on, role = Role.Checkbox) {
                    ink.putTools(if (on) now - t else now + t)
                }.padding(horizontal = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Icon(t.icon, 21.dp, if (on) p.note else p.ink); T(t.label, 15.sp, Modifier.weight(1f), if (on) p.note else p.ink, if (on) FontWeight.Bold else FontWeight.Normal)
                    if (on) Icon(Glyph.OK, 18.dp, p.note)
                }
                BarTap(Glyph.UP, "${t.label} 앞으로", Modifier.padding(start = 6.dp), enabled = at > 0) { ink.putTools(now.toMutableList().apply { add(at - 1, removeAt(at)) }) }
            }
            T("필통 자리", 13.sp, Modifier.padding(start = 4.dp, top = 14.dp, bottom = 6.dp), p.mut)
            DockChoice(ink) {}
        }
    }
}

/** 휴대폰에서는 교재를 골라 Viewer로 간다. 고른 부분은 지금 공책에 붙는다 */
@Composable
private fun PiecePicker(root: NotesModel, pick: (String?) -> Unit) {
    val p = LocalPalette.current
    val books by root.books.seen(emptyList())
    val pdfs by root.textbooks.seen(null)
    val list = books.filter { it.id in pdfs.orEmpty() && !it.trashed && it.formId == null }
    kr.ocrnote.ui.GuardedAlert({ pick(null) }, { T("어느 문서에서 가져올까요", 18.sp, weight = FontWeight.Bold) }, { TextTap("닫기", Modifier.padding(horizontal = 12.dp)) { pick(null) } }, text = {
        if (list.isEmpty()) T("책장에 PDF 문서가 없어요. Viewer에서 PDF를 먼저 가져와 주세요.", 14.sp, color = p.mut)
        else Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) { for (b in list) BookRow(b, root, false) { pick(b.id) } }
    })
}

/** 이 공책과 함께 볼 교재를 고른다 */
@Composable
private fun TextbookPicker(root: NotesModel, close: () -> Unit) {
    val p = LocalPalette.current
    val books by root.books.seen(emptyList())
    val pdfs by root.textbooks.seen(null)
    val now = root.openId
    kr.ocrnote.ui.GuardedAlert(close, { T("함께 볼 문서", 18.sp, weight = FontWeight.Bold) }, { TextTap("닫기", Modifier.padding(horizontal = 12.dp), action = close) }, text = {
        val list = books.filter { it.id in pdfs.orEmpty() && it.id != now && !it.trashed && it.formId == null }
        if (list.isEmpty()) T("책장에 PDF 문서가 없어요. 책장의 만들기에서 PDF를 먼저 넣어 주세요.", 14.sp, color = p.mut)
        else Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
            for (b in list) Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).tap { close(); root.joinBook(b.id, notebookColors.values.first()) }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Icon(Glyph.BOOK, 22.dp, p.view); T(b.displayTitle, 15.sp, lines = 1)
            }
        }
    })
}
