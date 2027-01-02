package kr.itda.ui.ieum

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kr.itda.core.Ieum
import kr.itda.core.InkLine
import kr.itda.core.MemoText
import kr.itda.core.Place
import kr.itda.core.Pt
import kr.itda.core.Thing
import kr.itda.core.ThingKind
import kr.itda.core.clock
import kr.itda.core.nearDay
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.IconTap
import kr.itda.ui.Light
import kr.itda.ui.LinkWindow
import kr.itda.ui.LocalPalette
import kr.itda.ui.linkTaps
import kr.itda.ui.rememberLinkTap
import kr.itda.ui.withLinks
import kr.itda.ui.T
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Notice
import kr.itda.ui.cal.Sheet
import kr.itda.ui.hauls
import kr.itda.ui.hold
import kr.itda.ui.tap
import kr.ocrnote.ui.note.BoardPen
import kr.ocrnote.ui.note.NotesModel
import kr.ocrnote.ui.theme.OcrNoteTheme

/** 낙서장에서 보내는 중의 물음 */
sealed interface Sending { data object Where : Sending; data object Event : Sending; class Done(val say: String, /** 손글씨는 가지 않았다 */ val left: Boolean = false) : Sending }

/**
 * 어느 탭에서나 떠 있는 낙서장. 글과 손글씨를 한 장에 적는다.
 * 적은 것은 이음과 같은 곳에 한 줄로 저장해서 백업에도 함께 들어간다. 창의 자리와 크기는 이 기기에만 둔다.
 */
@Stable
class Scratch(private val i: IeumState, private val save: (Ieum) -> Unit) {
    private var row by mutableStateOf(blank)
    /** 글이 밖에서 바뀔 때마다 는다. 쓰는 자리를 새로 읽는다 */
    var turn by mutableIntStateOf(0); private set
    val text: String get() = row[TEXT]?.text.orEmpty()
    /** 종이의 왼쪽 위가 (0, 0)이다 */
    val lines: List<BoardPen.Line> get() = row[INK]?.let(::linesOf).orEmpty()
    /** 마지막에 적은 때 */ val last: Long get() = row.touched
    val empty: Boolean get() = text.isBlank() && row[INK] == null
    fun show(x: Ieum?) { val n = x ?: blank; if (late || n.things == row.things) return; val was = text; row = n; if (text != was) turn++ }
    private fun keep(x: Ieum) { late = false; row = x.copy(touched = System.currentTimeMillis()); save(row) }
    /** 친 글이 아직 저장되지 않았다. 글자마다 저장하지 않고 잠깐 멈추거나 창과 앱을 닫을 때 저장한다 */
    private var late = false
    fun write(t: String) { if (t != text) { row = row.with(Thing(TEXT, ThingKind.TEXT, t)); late = true } }
    fun flush() { if (late) keep(row) }

    private val past = ArrayDeque<Thing?>(); private val ahead = ArrayDeque<Thing?>(); private var steps by mutableIntStateOf(0)
    fun can(undo: Boolean): Boolean { steps; return (if (undo) past else ahead).isNotEmpty() }
    private fun ink(t: Thing?) = keep(if (t == null) row.copy(things = row.things - INK) else row.with(t))
    fun wrote(gone: Set<String>, added: List<BoardPen.Line>) {
        past += row[INK]; if (past.size > 60) past.removeFirst(); ahead.clear(); steps++
        val new = added.associateBy { it.id }; val had = lines.filter { it.id !in gone }; val ids = had.mapTo(HashSet()) { it.id }
        val l = had.map { new[it.id] ?: it } + added.filter { it.id !in ids }
        ink(if (l.isEmpty()) null else thing(INK, l, 0f, 0f))
    }
    fun step(undo: Boolean) { val from = if (undo) past else ahead; if (from.isEmpty()) return; (if (undo) ahead else past) += row[INK]; val t = from.removeLast(); steps++; ink(t) }
    /** 비운다. [ink]가 아니면 글만 비운다 */
    fun clear(ink: Boolean = true) { val was = row; past.clear(); ahead.clear(); steps++; keep(if (ink) blank else row.copy(things = row.things - TEXT)); turn++; i.s.notice = Notice("낙서장을 비웠어요") { keep(was); turn++ } }

    // ---- 창
    var open by mutableStateOf(false)
    /** 작은 단추로 접어 두었다 */
    var mini by mutableStateOf(false)
    var writing by mutableStateOf(false)
    var ask by mutableStateOf<Sending?>(null)
    /** 창의 자리와 크기(dp). 크기가 0이면 아직 연 적이 없다 */
    var at by mutableStateOf(Offset.Zero); var wide by mutableStateOf(0f); var high by mutableStateOf(0f)
    fun toggle() { if (open) shut() else { open = true; mini = false } }
    fun shut() { flush(); ask = null; open = false; if (!empty) i.s.notice = Notice("적은 것은 낙서장에 남아 있어요") }
    fun fold() { flush(); ask = null; open = false; mini = true }

    // ---- 보내기
    /** 판에 놓을 카드. 글은 이 판의 메모, 손글씨는 손글씨 카드가 된다 */
    fun cards(): List<Thing> { val l = lines; return listOfNotNull(text.takeIf { it.isNotBlank() }?.let { Thing(i.newId(), ThingKind.MEMO, MemoText.toScreen(it.trim())) },
        l.takeIf { it.isNotEmpty() }?.let { x -> thing(i.newId(), x.map { BoardPen.Line(UUID.randomUUID().toString(), it.x, it.y, it.data, it.box, it.path, it.color) }, x.minOf { q -> q.path.filterIndexed { k, _ -> k % 2 == 0 }.min() }, x.minOf { q -> q.path.filterIndexed { k, _ -> k % 2 == 1 }.min() }) }) }
    val name: String get() = MemoText.lines(text).firstOrNull { it.text.isNotBlank() }?.text?.trim()?.take(30) ?: "낙서장 ${i.s.today.monthValue}월 ${i.s.today.dayOfMonth}일"
    /** 지금 판을 보고 있다. 메모와 노트를 만들면 판에도 놓는다 */
    val onBoard get() = i.s.tab == 4 && i.now != null && !i.deskOn && !i.mapOn

    companion object {
        private const val TEXT = "text"; private const val INK = "ink"
        private val blank = Ieum(Ieum.SCRATCH, "낙서장")
        private fun linesOf(t: Thing) = if (t.lines.size != t.ink.size) emptyList() else t.lines.mapIndexed { n, l -> BoardPen.Line(l.id, l.dx, l.dy, l.data, FloatArray(0), t.ink[n], t.color) }
        private fun thing(id: String, l: List<BoardPen.Line>, x: Float, y: Float) = Thing(id, ThingKind.INK, color = l[0].color, ink = l.map { m -> m.path.mapIndexed { k, v -> v - if (k % 2 == 0) x else y } }, lines = l.map { InkLine(it.id, it.x - x, it.y - y, it.data) })
    }
}

private const val LEAST_W = 268f
private const val LEAST_H = 210f

/** 떠 있는 낙서장. 접으면 작은 단추만 남는다. 탭을 바꿔도 그대로 있다 */
@Composable
fun ScratchWindow(i: IeumState, notes: NotesModel) {
    val k = i.pad; if (!k.open && !k.mini) return
    val kept = LocalContext.current.getSharedPreferences("screen", Context.MODE_PRIVATE); val density = LocalDensity.current.density; val p = LocalPalette.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = maxWidth.value; val h = maxHeight.value; val big = w >= 600
        if (k.wide == 0f) SideEffect {
            val z = kept.getString("scratch", null)?.split(' ')?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.size == 4 && it[2] >= LEAST_W && it[3] >= LEAST_H }
            if (z != null) { k.at = Offset(z[0], z[1]); k.wide = z[2]; k.high = z[3] } else { k.wide = if (big) 380f else minOf(330f, w - 24); k.high = if (big) 400f else 340f; k.at = if (big) Offset(w - k.wide - 30, 150f) else Offset((w - k.wide) / 2, 150f) }
        }
        fun store() = kept.edit().putString("scratch", "${k.at.x} ${k.at.y} ${k.wide} ${k.high}").apply()
        // 키보드가 올라오거나 화면이 돌아 좁아지면 그 안에 들어오게만 하고, 정한 자리와 크기는 그대로 둔다
        val ww = k.wide.coerceIn(minOf(LEAST_W, w - 8), w - 8); val hh = k.high.coerceIn(minOf(LEAST_H, h - 8), h - 8)
        val x = k.at.x.coerceIn(4f, maxOf(4f, w - ww - 4)); val y = k.at.y.coerceIn(4f, maxOf(4f, h - hh - 4))
        if (k.wide == 0f) return@BoxWithConstraints
        if (k.mini) {
            var room by remember { mutableIntStateOf(0) }; val mx = (x + ww - room / density).coerceIn(4f, maxOf(4f, w - room / density - 4)); val my = k.at.y.coerceIn(4f, maxOf(4f, h - 56))
            Row(Modifier.offset { IntOffset((mx * density).roundToInt(), (my * density).roundToInt()) }.onSizeChanged { room = it.width }.height(48.dp).shadow(8.dp, RoundedCornerShape(24.dp)).background(p.tabs[4]).hauls({ k.at = Offset(mx + room / density - ww, my) }, ::store) { d -> k.at = Offset((k.at.x + d.x / density).coerceIn(4 + room / density - ww, w - 4 - ww), (k.at.y + d.y / density).coerceIn(4f, maxOf(4f, h - 56))) }
                .tap("낙서장 펴기") { k.mini = false; k.open = true }.semantics(mergeDescendants = true) {}.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Icon(Glyph.PAD, 20.dp, p.onAccent); T("낙서장", 15.sp, color = p.onAccent, weight = FontWeight.Bold, lines = 1) }
            return@BoxWithConstraints
        }
        val pen = notes.scratchPen
        Column(Modifier.offset { IntOffset((x * density).roundToInt(), (y * density).roundToInt()) }.size(ww.dp, hh.dp).shadow(16.dp, RoundedCornerShape(16.dp)).background(p.bg).border(1.dp, p.ln, RoundedCornerShape(16.dp)).hold().semantics { contentDescription = "낙서장" }) {
            Row(Modifier.fillMaxWidth().height(46.dp).background(p.tabsB[4]).hauls({ k.at = Offset(x, y) }, ::store) { d -> k.at = Offset((k.at.x + d.x / density).coerceIn(4f, maxOf(4f, w - ww - 4)), (k.at.y + d.y / density).coerceIn(4f, maxOf(4f, h - hh - 4))) }.padding(start = 14.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                T("낙서장", 16.sp, Modifier.weight(1f), p.tabs[4], FontWeight.Bold, 1)
                if (k.writing) { IconTap(Glyph.UNDO, "낙서장 되돌리기", size = 18.dp, box = 42.dp, color = if (k.can(true)) p.tabs[4] else p.mut.copy(alpha = .4f)) { k.step(true) } }
                IconTap(Glyph.FOLD, "낙서장 작게 접기", size = 20.dp, box = 42.dp, color = p.tabs[4]) { k.fold() }; IconTap(Glyph.CLOSE, "낙서장 닫기", size = 18.dp, box = 42.dp, color = p.tabs[4]) { k.shut() }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Body(i, k, pen, ww, density)
                k.ask?.let { Send(i, k, notes, it) }
            }
        }
        // 크기를 바꾸는 모서리
        Box(Modifier.offset { IntOffset(((x + ww - 34) * density).roundToInt(), ((y + hh - 34) * density).roundToInt()) }.size(34.dp).hauls({ k.at = Offset(x, y); k.wide = ww; k.high = hh }, ::store) { d -> k.wide = (k.wide + d.x / density).coerceIn(minOf(LEAST_W, w - 8), maxOf(LEAST_W.coerceAtMost(w - 8), w - k.at.x - 4)); k.high = (k.high + d.y / density).coerceIn(minOf(LEAST_H, h - 8), maxOf(LEAST_H.coerceAtMost(h - 8), h - k.at.y - 4)) }
            .semantics { contentDescription = "낙서장 크기 바꾸기" }.drawBehind { val c = p.mut; for (n in listOf(9f, 15f)) drawLine(c, Offset(size.width - n.dp.toPx(), size.height - 6.dp.toPx()), Offset(size.width - 6.dp.toPx(), size.height - n.dp.toPx()), 1.8.dp.toPx()) })
        if (k.writing) OcrNoteTheme(p.dark) { pen.Panels() }
    }
}

@Composable
private fun Body(i: IeumState, k: Scratch, pen: BoardPen, wide: Float, density: Float) = Column(Modifier.fillMaxSize()) {
    val p = LocalPalette.current; val focus = LocalFocusManager.current; val ask = remember { FocusRequester() }; val scroll = rememberScrollState()
    var v by remember(k.turn) { val t = MemoText.toScreen(k.text); mutableStateOf(TextFieldValue(t, TextRange(t.length))) }; var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val link = rememberLinkTap(); val density0 = androidx.compose.ui.platform.LocalDensity.current
    fun put(n: TextFieldValue) { val same = n.text == v.text; v = n; if (!same) k.write(MemoText.toStore(n.text)) }
    val lines = k.lines; LaunchedEffect(k.text) { delay(400); k.flush() }
    SideEffect { pen.wrote = k::wrote; pen.replay = k::step; pen.can = k::can; pen.show(lines) }
    LaunchedEffect(k.writing) { if (k.writing) { focus.clearFocus(); pen.take(); pen.idle = false } else { pen.idle = true; pen.rest() } }
    DisposableEffect(pen) { onDispose { k.flush(); pen.idle = true; pen.rest() } }
    // 종이는 다크에서도 밝다. 펜 색이 이음판이나 노트와 같게 보인다
    CompositionLocalProvider(LocalPalette provides Light) { val q = LocalPalette.current
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(0.dp)).background(q.bg).then(if (k.writing) Modifier.scrollable(scroll, Orientation.Vertical, reverseDirection = true) else Modifier)) {
            val room = maxHeight; val low = lines.maxOfOrNull { l -> l.path.filterIndexed { n, _ -> n % 2 == 1 }.maxOrNull() ?: 0f } ?: 0f
            Box(Modifier.fillMaxSize().verticalScroll(scroll, !k.writing)) {
                BasicTextField(v, { n ->
                    if (n.text == v.text || n.composition != null && !n.text.contains('\n')) return@BasicTextField put(n)
                    val (t, c) = MemoText.typed(v.text, n.text, n.selection.end); put(if (t == n.text) n else TextFieldValue(t, TextRange(c)))
                }, Modifier.fillMaxWidth().heightIn(min = maxOf(room, low.dp + if (k.writing) room * .7f else 24.dp)).focusRequester(ask).semantics { contentDescription = "낙서장에 적기" }.linkTaps(link, { v.text }, { layout }, Offset(with(density0) { 14.dp.toPx() }, with(density0) { 10.dp.toPx() })).pointerInput(Unit) {
                    // 네모를 누르면 체크가 바뀐다
                    awaitPointerEventScope { var hit: String? = null
                        while (true) { val e = awaitPointerEvent(PointerEventPass.Initial); val c = e.changes.first()
                            if (c.changedToDown()) { hit = layout?.takeIf { c.position.x < 40.dp.toPx() }?.let { MemoText.tapped(v.text, it.getOffsetForPosition(c.position - Offset(14.dp.toPx(), 10.dp.toPx()))) }; if (hit != null) c.consume() }
                            else if (hit != null) { if (c.changedToUp()) { put(v.copy(text = hit!!)); hit = null }; c.consume() } } }
                }.padding(horizontal = 14.dp, vertical = 10.dp), enabled = !k.writing, textStyle = TextStyle(q.ink, 16.5.sp, lineHeight = 28.sp), cursorBrush = SolidColor(q.tabs[4]), onTextLayout = { layout = it },
                    visualTransformation = { t -> TransformedText(AnnotatedString(t.text, marks(t.text, q.mut)).withLinks(q.home), OffsetMapping.Identity) }) { inner -> Box { if (v.text.isEmpty() && lines.isEmpty()) T("아무거나 적어 보세요", 16.5.sp, color = q.mut); inner() } }
                LinkWindow(link)
            }
            OcrNoteTheme(false) { val y = -scroll.value.toFloat()
                if (k.writing) Box(pen.input(Modifier.fillMaxSize(), density, 0f, y)) { pen.Strokes(density, 0f, y); pen.Menus(density, 0f, y) } else if (lines.isNotEmpty()) pen.Strokes(density, 0f, y) }
        }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(p.ln))
    Row(Modifier.fillMaxWidth().height(54.dp).padding(start = 5.dp, end = 30.dp), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
        Foot(Glyph.TEXT, "글", !k.writing, !k.writing || wide > 420) { k.writing = false }
        Foot(Glyph.PEN, "손글씨", k.writing, wide > 420) { if (!k.writing) { k.writing = true; i.s.notice = if (pen.finger) null else Notice("S펜으로 써요. 손가락은 종이를 옮겨요", "손가락으로도 쓰기" to { pen.finger = true }) } }
        if (k.writing) OcrNoteTheme(p.dark) { pen.Slim(Modifier.weight(1f)) }
        else { Foot(Glyph.CHECKS, "체크", false, wide > 300) { val (t, c) = MemoText.mark(v.text, v.selection.end, "☐ "); put(TextFieldValue(t, TextRange(c))); ask.requestFocus() }; Box(Modifier.weight(1f)) }
        Foot(Glyph.SEND, "보내기", false, !k.writing || wide > 420, !k.empty, p.tabs[4]) { focus.clearFocus(); k.ask = Sending.Where }
    }
}
/** 끝낸 줄에 줄을 긋는다 */
private fun marks(t: String, c: androidx.compose.ui.graphics.Color): List<AnnotatedString.Range<SpanStyle>> { val out = ArrayList<AnnotatedString.Range<SpanStyle>>(); var at = 0; t.split('\n').forEach { l -> if (l.startsWith("☑ ") && l.length > 2) out += AnnotatedString.Range(SpanStyle(c, textDecoration = TextDecoration.LineThrough), at + 2, at + l.length); at += l.length + 1 }; return out }

@Composable
private fun Foot(g: Glyph, t: String, on: Boolean, label: Boolean, able: Boolean = true, color: androidx.compose.ui.graphics.Color = LocalPalette.current.ink, go: () -> Unit) {
    val p = LocalPalette.current; val c = if (on) p.tabs[4] else if (able) color else color.copy(alpha = .35f)
    Row(Modifier.height(44.dp).widthIn(min = 42.dp).clip(RoundedCornerShape(12.dp)).background(if (on) p.tabsB[4] else androidx.compose.ui.graphics.Color.Transparent).then(if (able) Modifier.tap(onClick = go) else Modifier).semantics(mergeDescendants = true) { contentDescription = t; selected = on; if (!able) disabled() }.padding(horizontal = 9.dp), Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) { Icon(g, 20.dp, c); if (label) T(t, 14.sp, color = c, weight = FontWeight.Medium, lines = 1) }
}

/** 어디로 보낼지 묻고, 보낸 뒤에는 비울지 묻는다 */
@Composable
private fun Send(i: IeumState, k: Scratch, notes: NotesModel, at: Sending) {
    val p = LocalPalette.current; val s: CalState = i.s; val pen = notes.scratchPen; val ink = k.lines.isNotEmpty(); val typed = k.text.isNotBlank()
    var heard by remember { mutableStateOf<String?>(null) }; var asked by remember { mutableStateOf(!ink) }
    // 메모와 flow에는 글만 들어간다. 손글씨는 기기 안에서 읽을 수 있을 때만 글로 바꿔 보낸다
    LaunchedEffect(Unit) { if (ink) { heard = pen.heard(); asked = true } }
    val words = listOf(k.text.trim(), heard.orEmpty()).filter { it.isNotBlank() }.joinToString("\n"); val lost = ink && heard == null; val steps = MemoText.steps(words)
    fun page(note: String, page: String) = Thing.page(Place(note, page, 0, k.name, false))
    @Composable fun one(g: Glyph, a: String, b: String, able: Boolean = true, go: () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).clip(RoundedCornerShape(13.dp)).then(if (able) Modifier.tap(onClick = go) else Modifier).semantics(mergeDescendants = true) { if (!able) disabled() }.padding(horizontal = 10.dp, vertical = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { val c = if (able) p.ink else p.ink.copy(alpha = .4f); Icon(g, 23.dp, if (able) p.tabs[4] else c); Column { T(a, 15.5.sp, color = c, weight = FontWeight.Bold, lines = 1); if (b.isNotEmpty()) T(b, 13.sp, color = if (able) p.mut else c, lines = 2) } }
    Column(Modifier.fillMaxSize().background(p.bg).hold().verticalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 8.dp)) {
        T(when (at) { Sending.Where -> "어디로 보낼까요"; Sending.Event -> "어느 일정의 flow로 보낼까요"; is Sending.Done -> at.say }, 15.5.sp, Modifier.padding(horizontal = 10.dp, vertical = 6.dp), weight = FontWeight.Bold)
        when (at) {
            Sending.Where -> {
                val now = i.now
                one(Glyph.BRANCH, "판 카드로", if (now != null) "‘${i.brief(now.name)}’의 판에 카드로 놓아요" else "프로젝트를 골라 카드로 놓아요") { val l = k.cards()
                    if (now != null) { if (i.mapOn) i.look(false); i.place(l, group = if (l.size > 1) "낙서" else null); k.ask = Sending.Done("판에 카드로 놓았어요") } else { s.sheet = Sheet.Into(l); k.ask = null } }
                val how = if (!ink) "" else if (!asked) "손글씨를 읽는 중이에요" else if (lost) "글만 가요. 손글씨는 낙서장에 남아요" else "손글씨는 글로 읽어서 넣어요"
                one(Glyph.MEMO, "메모로", how.ifEmpty { "메모 한 장이 돼요" }, words.isNotBlank()) { val m = s.addMemo(words); if (k.onBoard) i.place(listOf(Thing.of(ThingKind.MEMO, m.id, m.title))); k.ask = Sending.Done(if (k.onBoard) "메모로 만들고 판에도 놓았어요" else "메모로 만들었어요", lost) }
                one(Glyph.FLOW, "flow로", if (steps.isEmpty()) "글이 있어야 보낼 수 있어요" else "글 ${steps.size}줄이 할 순서 ${steps.size}개가 돼요", steps.isNotEmpty()) { k.ask = Sending.Event }
                one(Glyph.NOTE, "노트로", "새 노트의 첫 쪽이 돼요. 손글씨도 같이 가요") { val name = k.name; val board = k.onBoard; notes.noteFrom(name, MemoText.toScreen(k.text.trim()), k.lines) { n, g -> if (board) i.place(listOf(page(n, g))); k.ask = Sending.Done(if (board) "새 노트를 만들고 판에 놓았어요" else "새 노트 ‘${i.brief(name)}’를 만들었어요") } }
                one(Glyph.CLOSE, "그만두기", "") { k.ask = null }
            }
            Sending.Event -> {
                s.events.filter { !it.holiday && it.lastDay >= s.today && !s.past(it) }.sortedWith(compareBy({ it.day }, { it.start })).take(8).forEach { e -> one(Glyph.CALENDAR, e.name, "${nearDay(e.day, s.today)} ${if (e.allDay) "종일" else clock(e.start)}") { if (s.flowInto(steps, null, e) > 0) k.ask = Sending.Done("‘${i.brief(e.name)}’의 flow에 넣었어요", lost) } }
                one(Glyph.ADD, "새 일정 만들어서 넣기", "") { k.ask = null; s.flowNew(steps, null) }
                one(Glyph.LEFT, "뒤로", "") { k.ask = Sending.Where }
            }
            is Sending.Done -> {
                if (at.left) one(Glyph.PAD, "글만 비우기", "손글씨는 남겨 두어요", typed) { k.clear(false); k.ask = null } else one(Glyph.PAD, "낙서장 비우기", "새로 적을 수 있어요") { k.clear(); k.writing = false; k.ask = null }
                one(Glyph.OK, "그대로 두기", "적은 것이 낙서장에도 남아요") { k.ask = null }
            }
        }
    }
}
