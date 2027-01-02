package kr.itda.ui.home

import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.roundToInt
import kr.itda.core.Event
import kr.itda.core.Flow
import kr.itda.core.MAX_FLOWS
import kr.itda.core.MAX_STEPS
import kr.itda.core.MAX_STEP_TEXT
import kr.itda.core.Memo
import kr.itda.core.Tie
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.semantics.selected
import kr.itda.core.Tied
import kr.itda.core.MemoGuess
import kr.itda.core.MemoText
import kr.itda.core.Step
import kr.itda.core.StepKind
import kr.itda.core.clock
import kr.itda.core.monthWeeks
import kr.itda.core.nearDay
import kr.itda.core.nextToday
import kr.itda.ui.Glyph
import kr.itda.ui.Hand
import kr.itda.ui.Icon
import kr.itda.ui.IconTap
import kr.itda.ui.LinkWindow
import kr.itda.ui.LocalPalette
import kr.itda.ui.linkTaps
import kr.itda.ui.rememberLinkTap
import kr.itda.ui.withLinks
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import kr.itda.ui.Segments
import kr.itda.ui.T
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.PhoneCalSheet
import kr.itda.ui.ieum.*
import kr.itda.ui.cal.EventBody
import kr.itda.ui.cal.NoteLine
import kr.itda.ui.cal.Notice
import kr.itda.ui.cal.Sheet
import kr.itda.ui.cal.LocalBooks
import kr.itda.ui.cal.TieCard
import kr.itda.ui.cal.tie
import kr.itda.ui.cal.tiedTitle
import kr.ocrnote.ui.note.material
import androidx.compose.runtime.produceState
import kr.itda.ui.cal.Target
import kr.itda.ui.cal.Wide
import kr.itda.ui.cal.dateColor
import kr.itda.ui.cal.dateText
import kr.itda.ui.cal.nameOf
import kr.itda.ui.settings.ResetSheet
import kr.itda.ui.settings.SyncSheet
import kr.itda.ui.settings.WeatherSheet
import kr.itda.ui.tap

@Composable
fun ColumnScope.SheetBody(s: CalState, x: Sheet) = if (x == Sheet.PhoneCal) PhoneCalSheet(s) else if (x is Sheet.Album) Album(s, x) else if (x is Sheet.Photos) PhotoBig(s, x) else Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()).padding(bottom = 18.dp)) {
    when (x) {
        is Sheet.Card -> s.event(x.eventId)?.let { Card(s, it) }
        is Sheet.FlowEdit -> FlowEditor(s, x.eventId)
        is Sheet.MemoEdit -> s.memo(x.id)?.let { MemoEditor(s, it, x.more, x.write) }
        is Sheet.Place -> s.memo(x.memoId)?.let { Place(s, it, x.more) }
        is Sheet.PlaceBook -> TieSteps(s, x)
        is Sheet.Knot -> KnotSheet(s, x)
        is Sheet.Knots -> KnotList(s, x)
        is Sheet.Quit -> { Title("그만 쓸까요?"); Help("적은 것은 저장되지 않아요."); Next("계속 쓰기", Glyph.PEN) { s.sheet = null }; Next("그만 쓰기", Glyph.TRASH) { s.sheet = null; s.dropDraft() } }
        is Sheet.Add -> {
            val p = LocalPalette.current; val doors = LocalDoors.current
            Title(if (x.day == s.today) "새로 넣기" else "${nearDay(x.day, s.today)}에 넣기")
            listOfNotNull(Triple("일정", Glyph.CALENDAR) { s.sheet = null; s.create(x.day) }, Triple("할 일", Glyph.CHECKS) { s.newTodo(x.day) }, Triple("복무", Glyph.CASE) { s.openWork(x.day) },
                Triple("메모", Glyph.MEMO) { s.sheet = Sheet.MemoEdit(s.addMemo("").id, write = true) }, doors?.let { Triple("새 노트", Glyph.NOTE) { s.sheet = null; it.create() } }, Triple("자료", Glyph.TIE) { s.sheet = Sheet.Attach(Target(day = x.day)) }).chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), Arrangement.spacedBy(8.dp)) { row.forEach { (t, g, go) -> Column(Modifier.weight(1f).heightIn(min = 76.dp).clip(RoundedCornerShape(16.dp)).background(p.sf).tap(onClick = go).semantics(mergeDescendants = true) {}.padding(vertical = 12.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) { Icon(g, 22.dp, p.home); T(t, 15.sp, weight = FontWeight.Medium, lines = 1) } } }
            }
        }
        is Sheet.Where -> { Title("이어진 곳"); x.ties.forEach { t -> val g = t.to?.let(::On) ?: At(Target(t.eventId, t.day)); Pick(s.placeName(t), "", { GoalPicture(s, g, Modifier.size(66.dp, 50.dp)) }) { s.goTo(t) } } }
        is Sheet.FlowInto -> kr.itda.ui.cal.FlowInto(s, x)
        is Sheet.Lines -> s.page?.let { kr.itda.ui.cal.LinesSheet(s, it) }
        is Sheet.Attach -> Attach(s, x.to)
        is Sheet.Ties -> Ties(s, x.of)
        is Sheet.BoardAdd -> { Title("판에 넣기"); Next("메모 쓰기", Glyph.PEN) { s.memoOnBoard(x.eventId) }; Next("노트나 문서 잇기", Glyph.TIE) { s.sheet = Sheet.Attach(s.boardTarget(x.eventId)) }; Photos(s.boardTarget(x.eventId)) }
        is Sheet.TodoEdit -> s.todo(x.id)?.let { kr.itda.ui.cal.TodoEditor(s, it) }
        Sheet.TodoSettings -> kr.itda.ui.cal.TodoSettings(s)
        Sheet.Cuts -> kr.itda.ui.cal.CutsSheet(s)
        Sheet.PhoneCal, is Sheet.Album, is Sheet.Photos -> {}
        Sheet.Sync -> SyncSheet(s)
        is Sheet.Reset -> ResetSheet(s, x.backup)
        Sheet.Weather -> WeatherDetail(s)
        Sheet.WeatherSet -> WeatherSheet(s)
        Sheet.Colors -> kr.itda.ui.cal.ColorSheet(s)
        is Sheet.Work -> kr.itda.ui.cal.WorkSheet(s, x)
        is Sheet.TripEnd -> kr.itda.ui.cal.TripEnd(s, x.id)
        is Sheet.Into -> LocalIeum.current?.let { IntoSheet(it, x.things) }
        is Sheet.DeskAdd -> LocalIeum.current?.let { DeskAddSheet(it, x.folder) }
        is Sheet.DeskRow -> LocalIeum.current?.let { DeskRowSheet(it, x.ref) }
        is Sheet.DeskFolderMenu -> LocalIeum.current?.let { DeskFolderSheet(it, x.id) }
        is Sheet.DeskName -> LocalIeum.current?.let { DeskNameSheet(it, x.ref, x.folder, x.into) }
        is Sheet.DeskPick -> LocalIeum.current?.let { DeskPickSheet(it, x.doc) }
        is Sheet.IeumMenu -> LocalIeum.current?.let { IeumMenuSheet(it, x.id) }
        is Sheet.IeumName -> LocalIeum.current?.let { IeumNameSheet(it, x.id) }
        Sheet.IeumTrash -> LocalIeum.current?.let { IeumTrashSheet(it) }
        is Sheet.TieLook -> LocalIeum.current?.let { TieWaySheet(it, x.at) }
        is Sheet.TieSee -> LocalIeum.current?.let { TieSeeSheet(it, x) }
        is Sheet.TripEdit -> LocalIeum.current?.let { TripEditSheet(it, x) }
        is Sheet.SightTime -> LocalIeum.current?.let { SightTimeSheet(it, x.thing) }
        is Sheet.Share -> ShareSheet(s, x.photos)
        is Sheet.LinkKept -> s.url(x.id)?.let { LinkKept(s, it, x) }
        is Sheet.LinkMenu -> s.url(x.id)?.let { LinkMenu(s, it, x) }
        is Sheet.LinkName -> s.url(x.id)?.let { LinkName(s, it) }
        is Sheet.LinkTags -> LinkTags(s, x)
        Sheet.LinkNew -> LinkNew(s)
        is Sheet.Photo -> {
            Title(x.tie.title); kr.itda.ui.cal.PhotoCard(x.tie, Modifier.fillMaxWidth().height(420.dp), large = true)
            CopyInGallery(x.tie.noteId) { go -> Next("갤러리에서 보기", Glyph.PICTURE, go) }
            Next("사진 빼기", Glyph.TRASH) { s.sheet = null; s.untie(x.tie) }
        }
        is Sheet.Kept -> { Title(tiedTitle(x.tie)); TieCard(x.tie, Modifier.fillMaxWidth().height(260.dp)); Help("원본은 없지만 이은 부분의 그림은 남아 있어요."); Next("이음 풀기", Glyph.TRASH) { s.sheet = null; s.untie(x.tie) } }
    }
}

@Composable
internal fun Title(t: String) = T(t, 20.sp, Modifier.padding(bottom = 8.dp), weight = FontWeight.Bold)
@Composable
internal fun Sub(t: String) = T(t, 13.sp, Modifier.padding(top = 14.dp, bottom = 8.dp), LocalPalette.current.mut, FontWeight.Medium)
@Composable
internal fun Help(t: String) = T(t, 13.sp, Modifier.padding(vertical = 8.dp), LocalPalette.current.mut)
@Composable
private fun Modifier.over(): Modifier { val c = LocalPalette.current.ln; return drawBehind { drawLine(c, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) } }
@Composable
internal fun Next(t: String, g: Glyph = Glyph.RIGHT, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).over().tap(onClick = onClick), verticalAlignment = Alignment.CenterVertically) { T(t, 15.sp, Modifier.weight(1f), lines = 2); Icon(g, 18.dp, LocalPalette.current.mut) }

@Composable
private fun Card(s: CalState, e: Event) {
    val p = LocalPalette.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        T(e.name, 20.sp, Modifier.weight(1f), weight = FontWeight.Bold)
        T(if (e.allDay) (if (e.multiDay) "${dateText(e.lastDay)}까지" else "종일") else "${clock(e.start)} – ${clock(e.end)}", 14.sp, color = p.mut, lines = 1)
    }
    NoteLine(s, e, Modifier.fillMaxWidth(), 4)
    EventBody(s, e)
}

// ---- flow 고치기

private class Row1(val id: Int, step: Step) { var step by mutableStateOf(step) }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowEditor(s: CalState, id: String?) {
    val p = LocalPalette.current
    val event = remember(id) { if (id == null) s.draft?.event else s.event(id) } ?: return
    var count by remember { mutableIntStateOf(0) }
    fun make(x: Step) = Row1(count++, x)
    var rows by remember { mutableStateOf(event.steps.ifEmpty { listOf(Step("")) }.map(::make)) }
    var kind by remember { mutableStateOf(event.steps.firstOrNull()?.kind ?: StepKind.CHECK) }
    var focus by remember { mutableIntStateOf(if (event.steps.isEmpty()) 0 else -1) }
    var held by remember { mutableIntStateOf(-1) }
    var lean by remember { mutableFloatStateOf(0f) }
    fun put(l: List<Step>, ids: List<Row1>) { rows = l.mapIndexed { i, x -> ids[i].also { it.step = x } } }
    fun full() = (rows.size >= MAX_STEPS).also { if (it) s.notice = Notice("한 일정에 여덟 줄까지 넣을 수 있어요") }
    fun add(at: Int, split: Boolean = false) { if (full()) return; val r = make(Step("", kind, split = split)); rows = rows.toMutableList().apply { add(at, r) }; focus = r.id }
    fun drop(i: Int) { val kept = rows.filterIndexed { k, _ -> k != i }; put(Flow.without(rows.map { it.step }, setOf(i)), kept) }

    Title("${event.name.ifBlank { "새 일정" }} flow")
    Segments(StepKind.entries.map { it to it.label }, kind, Modifier.fillMaxWidth(), true) { k -> kind = k; rows.forEach { it.step = it.step.copy(kind = k) } }
    Help(when (kind) { StepKind.CHECK -> "할 일로 하나씩 체크합니다."; StepKind.DOT -> "체크 없이 적어 두기만 합니다."; StepKind.NUMBER -> "번호 순서대로 하나씩 체크합니다." } + " 줄 앞의 표시를 누르면 그 줄만 바뀝니다.")
    val steps = rows.map { it.step }
    rows.forEachIndexed { i, r -> key(r.id) {
        val at by rememberUpdatedState(i)
        val ask = remember { FocusRequester() }
        if (Flow.splits(steps, i)) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            T("다른 flow", 13.sp, Modifier.weight(1f), p.mut, FontWeight.Medium)
            Box(Modifier.height(44.dp).tap { r.step = r.step.copy(split = false) }, Alignment.Center) { T("위와 하나로", 13.sp, color = p.cal, weight = FontWeight.Medium) }
        }
        val up = held == r.id
        Row(
            Modifier.zIndex(if (up) 1f else 0f).offset { androidx.compose.ui.unit.IntOffset(0, if (up) lean.roundToInt() else 0) }.padding(bottom = 6.dp).fillMaxWidth()
                .shadow(if (up) 6.dp else 0.dp, RoundedCornerShape(13.dp)).clip(RoundedCornerShape(13.dp)).background(p.sf).border(1.dp, p.ln, RoundedCornerShape(13.dp)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(46.dp, 48.dp).tap { r.step = r.step.copy(kind = StepKind.entries[(r.step.kind.ordinal + 1) % 3]) }.semantics { contentDescription = "${i + 1}번째 줄 모양 ${r.step.kind.label}" }, Alignment.Center) {
                when (r.step.kind) {
                    StepKind.CHECK -> Box(Modifier.size(20.dp).border(1.8.dp, p.mut, RoundedCornerShape(6.dp)))
                    StepKind.DOT -> Box(Modifier.size(8.dp).clip(CircleShape).background(p.ink))
                    StepKind.NUMBER -> Box(Modifier.size(21.dp).border(1.8.dp, p.mut, CircleShape), Alignment.Center) { T("${Flow.number(steps, i)}", 12.sp, weight = FontWeight.Bold) }
                }
            }
            BasicTextField(
                r.step.text, { v ->
                    // 여러 줄을 붙여 넣으면 한 줄씩 나눈다
                    val l = v.split('\n').map { it.replace(Regex("^\\s*([-•☐*]|\\d+[.)])\\s+"), "").trim() }.filter { it.isNotEmpty() }
                    if ('\n' in v && l.size > 1) {
                        val put = l.take(MAX_STEPS - rows.size + 1).mapIndexed { k, t -> make(Step(t.take(MAX_STEP_TEXT), kind, split = k == 0 && r.step.split)) }
                        rows = rows.take(at) + put + rows.drop(at + 1)
                    } else r.step = r.step.copy(text = v.replace("\n", "").take(MAX_STEP_TEXT))
                },
                Modifier.weight(1f).focusRequester(ask).semantics { contentDescription = "${i + 1}번째 줄" }.onPreviewKeyEvent {
                    if (it.type == KeyEventType.KeyDown && it.key == Key.Backspace && r.step.text.isEmpty() && rows.size > 1) { focus = rows[(at - 1).coerceAtLeast(0)].id; drop(at); true } else false
                },
                textStyle = TextStyle(p.ink, 16.sp), cursorBrush = SolidColor(p.home), maxLines = 1,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), keyboardActions = KeyboardActions { if (r.step.text.isNotBlank()) add(at + 1) },
            ) { inner -> Box(Modifier.heightIn(min = 48.dp), Alignment.CenterStart) { if (r.step.text.isEmpty()) T("할 것", 16.sp, color = p.mut); inner() } }
            Box(Modifier.size(40.dp, 48.dp).semantics(mergeDescendants = true) { contentDescription = "${i + 1}번째 줄 옮기기"; role = androidx.compose.ui.semantics.Role.Button }.pointerInput(Unit) {
                detectVerticalDragGestures({ held = r.id; lean = 0f }, { held = -1 }, { held = -1 }) { c, d ->
                    c.consume(); lean += d
                    val h = 56.dp.toPx(); val to = at + if (lean > h * .6f) 1 else if (lean < -h * .6f) -1 else 0
                    if (to != at && to in rows.indices) { lean -= h * (to - at); val from = at; put(Flow.move(rows.map { it.step }, from, to), rows.toMutableList().apply { add(to, removeAt(from)) }) }
                }
            }, Alignment.Center) { Icon(Glyph.GRIP, 18.dp, p.mut) }
            IconTap(Glyph.CLOSE, "${i + 1}번째 줄 지우기", Modifier.width(40.dp), 18.dp, color = p.mut) { if (rows.size > 1) drop(i) else r.step = r.step.copy(text = "") }
        }
        LaunchedEffect(focus) { if (focus == r.id) { ask.requestFocus(); focus = -1 } }
    } }
    FlowRow(Modifier.padding(top = 6.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
        Choice("한 줄", Glyph.ADD) { add(rows.size) }
        Choice("다른 flow", Glyph.ADD) {
            if (Flow.count(steps) >= MAX_FLOWS) s.notice = Notice("한 일정에 flow는 셋까지 넣을 수 있어요")
            else if (steps.last().text.isBlank()) focus = rows.last().id else add(rows.size, true)
        }
    }
    if (steps.all { it.text.isBlank() }) {
        val from = s.events.filter { it.id != id && it.steps.isNotEmpty() }.sortedByDescending { it.day }.distinctBy { it.name }.take(8)
        if (from.isNotEmpty()) {
            Sub("다른 일정에서 가져오기")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { from.forEach { e -> Choice(e.name) { rows = e.steps.map { make(it.copy(done = false)) }; kind = e.steps.first().kind } } }
        }
    }
    Wide("저장", Glyph.OK, false, Modifier.padding(top = 12.dp), true) { s.sheet = null; s.setSteps(id, rows.map { it.step }) }
    if (event.steps.isNotEmpty()) Box(Modifier.fillMaxWidth().height(50.dp).tap { s.sheet = null; s.setSteps(id, emptyList()) }, Alignment.Center) { T("flow 지우기", 15.sp, color = p.sun) }
}

// ---- 메모

@Composable
private fun MemoEditor(s: CalState, m: Memo, more: Boolean, write: Boolean = false) {
    val p = LocalPalette.current
    var v by remember(m.id) {
        val t = MemoText.toScreen(m.text)
        val (x, c) = if (more) MemoText.typed(t, t + "\n", t.length + 1) else t to t.length
        mutableStateOf(TextFieldValue(x, TextRange(c)))
    }
    val ask = remember { FocusRequester() }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }; val link = rememberLinkTap(); val blue = p.home
    fun store() = s.saveMemo(m.id, MemoText.toStore(v.text))
    fun fresh() = m.copy(text = MemoText.toStore(v.text))
    // 창을 닫으면 저장한다. 뗀 메모는 다시 만들지 않는다
    DisposableEffect(m.id) { onDispose { if (s.memo(m.id) != null) store() } }
    LaunchedEffect(m.id) { if (more || write) ask.requestFocus() }

    Title("메모")
    T("${dateText(m.written)}에 씀" + if (s.free(m)) m.day?.let { ", ${dateText(it)}에 둠" }.orEmpty() else s.nameOf(m.eventId)?.let { ", ${it}에 이어짐" }.orEmpty(), 13.sp, Modifier.padding(bottom = 8.dp), p.mut)
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.slip).padding(horizontal = 14.dp, vertical = 10.dp)) {
        BasicTextField(
            v, { n ->
                if (n.text == v.text || n.composition != null && !n.text.contains('\n')) { v = n; return@BasicTextField }
                val (t, c) = MemoText.typed(v.text, n.text, n.selection.end)
                v = if (t == n.text) n else TextFieldValue(t, TextRange(c))
            },
            Modifier.fillMaxWidth().heightIn(min = 120.dp).focusRequester(ask).semantics { contentDescription = "메모 내용" }.linkTaps(link, { v.text }, { layout }).pointerInput(Unit) {
                // 네모를 누르면 체크가 바뀐다
                awaitPointerEventScope {
                    var hit: String? = null
                    while (true) {
                        val e = awaitPointerEvent(PointerEventPass.Initial); val c = e.changes.first()
                        if (c.changedToDown()) { hit = layout?.takeIf { c.position.x < 26.dp.toPx() }?.let { MemoText.tapped(v.text, it.getOffsetForPosition(c.position)) }; if (hit != null) c.consume() }
                        else if (hit != null) { if (c.changedToUp()) { v = v.copy(text = hit!!); hit = null }; c.consume() }
                    }
                }
            },
            textStyle = TextStyle(p.ink, 23.sp, fontFamily = Hand, lineHeight = 1.35.em), cursorBrush = SolidColor(p.note), onTextLayout = { layout = it }, visualTransformation = { TransformedText(it.withLinks(blue), OffsetMapping.Identity) },
        )
        LinkWindow(link)
    }
    Row(Modifier.padding(vertical = 10.dp), Arrangement.spacedBy(8.dp)) {
        listOf("체크" to "☐ ", "번호" to "1. ", "점" to "• ").forEach { (n, k) -> Choice(n) { val (t, c) = MemoText.mark(v.text, v.selection.end, k); v = TextFieldValue(t, TextRange(c)) } }
    }
    if (s.free(m) && m.day == null) Suggest(s, fresh(), Modifier.padding(bottom = 10.dp))
    val hub = Tie.of(m); val n = s.count(hub)
    if (n > 1) Next("이은 곳 $n", Glyph.TIE) { store(); s.sheet = Sheet.Knot(hub) }
    Next(if (n == 0) "잇기" else "다른 곳에 잇기", if (n > 1) Glyph.ADD else Glyph.TIE) { store(); s.sheet = Sheet.Place(m.id, n > 0) }
    if (n > 0) Next(if (n > 1) "이은 ${n}곳에서 모두 떼기" else "여기서 떼기", Glyph.CLOSE) { store(); s.sheet = null; s.untieAll(hub) }
    Next("새 일정으로 만들기") { store(); s.memo(m.id)?.let { s.eventFrom(it, false) } }
    LocalBooks.current?.let { b -> Next("메모 노트에 옮기기") { store(); s.memo(m.id)?.let { x -> b.model.keepMemo(MemoText.toScreen(x.text)) { undo -> s.moved(x, undo) } } } }
    Wide(if (n > 1) "메모 지우기 (이은 ${n}곳에서도 없어져요)" else "메모 지우기", Glyph.TRASH, false, Modifier.padding(top = 10.dp)) { s.memo(m.id)?.let { s.dropMemo(it) } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Place(s: CalState, m: Memo, more: Boolean) {
    val p = LocalPalette.current
    val lines = MemoText.steps(m.text)
    var flow by remember { mutableStateOf(!more && MemoText.looksLikeFlow(m.text)) }
    var all by remember { mutableStateOf(false) }
    var other by remember { mutableStateOf<YearMonth?>(null) }
    val guess = MemoGuess.of(m.text, s.events, s.today, s.minute)
    fun put(t: Target) = if (more) s.more(m, t) else s.tie(m, t)
    // 이미 이어진 것을 고르면 옮긴다. [more]면 두고 한 곳 더 잇는다
    Title(if (more) "어디에 더 이을까요" else if (!s.free(m)) "어디로 옮길까요" else "어디에 이을까요")
    TieCard(m, Modifier.width(120.dp).height(76.dp))
    if (lines.isNotEmpty() && !more) {
        Spacer(Modifier.height(12.dp))
        Segments(listOf(false to "이음으로", true to "flow로"), flow, Modifier.fillMaxWidth(), true) { flow = it }
        Help(if (flow) "${lines.size}줄이 할 순서로 들어가고, 원래 글은 이음으로 남아요." else "쓴 그대로 일정에 붙어요.")
    }
    if (!flow) {
        Sub("날짜")
        val o = other
        if (o == null) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOfNotNull(s.today, s.today.plusDays(1), guess.day?.takeIf { it > s.today.plusDays(1) }).forEach { d -> Choice(nearDay(d, s.today), on = s.ties(Target(day = d)).any { it.id == m.id }) { put(Target(day = d)) } }
            Choice("다른 날") { other = YearMonth.from(s.today) }
        } else MonthPick(s, o, { other = it }) { put(Target(day = it)) }
    }
    Sub("일정")
    val picks = buildList<Pair<Event, String>> {
        fun put(e: Event?, why: String) { if (e != null && none { it.first.id == e.id }) add(e to why) }
        nextToday(s.events, s.today, s.minute)?.let { put(it, if (it.start <= s.minute) "지금" else "다음") }
        guess.events.forEach { put(it, if (guess.day != null) "적힌 날짜" else "이름이 비슷함") }
        s.events.filter { it.day > s.today }.sortedWith(compareBy({ it.day }, { it.start })).take(3).forEach { put(it, "다가오는 일정") }
    }
    val shown = if (all) s.events.filter { it.lastDay >= s.today.minusDays(7) }.sortedWith(compareBy({ it.day }, { it.start })).take(60).map { it to "" } else picks.take(4)
    shown.forEach { (e, why) ->
        Row(Modifier.fillMaxWidth().heightIn(min = 62.dp).over().tap { if (flow && lines.isNotEmpty()) s.intoFlow(m, e) else put(Target(e.id)) }, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            DateMark(e.day, s.today)
            Column(Modifier.weight(1f)) { T(e.name, 16.sp, weight = FontWeight.Medium, lines = 1); T(listOf(if (e.allDay) "종일" else clock(e.start), why).filter { it.isNotEmpty() }.joinToString(", "), 12.sp, color = p.mut) }
            if (s.ties(Target(e.id)).any { it.id == m.id }) T("이어짐", 13.sp, color = p.mut) else Icon(Glyph.TIE, 19.dp, p.cal)
        }
    }
    if (!all) Next("다른 일정 모두 보기", Glyph.DOWN) { all = true }
    if (LocalBooks.current?.live?.isNotEmpty() == true) Next("문서나 노트에 잇기", Glyph.TIE) { s.sheet = Sheet.PlaceBook(listOf(Tie.of(m))) }
    if (!more) Next("새 일정 만들어서 잇기", Glyph.ADD) { s.eventFrom(m, true, flow && lines.isNotEmpty()) }
}

@Composable
internal fun MonthPick(s: CalState, m: YearMonth, onMonth: (YearMonth) -> Unit, onDay: (LocalDate) -> Unit) {
    val p = LocalPalette.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        T("${m.year}년 ${m.monthValue}월", 16.sp, Modifier.weight(1f), weight = FontWeight.Bold)
        IconTap(Glyph.LEFT, "앞 달", size = 18.dp) { onMonth(m.minusMonths(1)) }; IconTap(Glyph.RIGHT, "다음 달", size = 18.dp) { onMonth(m.plusMonths(1)) }
    }
    val weeks = monthWeeks(m, s.prefs.mondayFirst)
    Row { weeks[0].forEach { T(nameOf(it), 12.sp, Modifier.weight(1f), p.mut, align = TextAlign.Center) } }
    weeks.forEach { w -> Row { w.forEach { d ->
        Box(Modifier.weight(1f).height(46.dp).then(if (YearMonth.from(d) == m) Modifier.tap { onDay(d) } else Modifier).semantics { contentDescription = "${dateText(d)}에 두기" }, Alignment.Center) {
            if (YearMonth.from(d) == m) T("${d.dayOfMonth}", 15.sp, color = if (d == s.today) p.cal else p.dateColor(d), weight = if (d == s.today) FontWeight.Bold else FontWeight.Normal)
        }
    } } }
}

private fun name(s: CalState, t: Target) = s.event(t.eventId)?.name ?: s.nameOf(t.eventId) ?: t.day?.let { nearDay(it, s.today) }.orEmpty()

@OptIn(ExperimentalLayoutApi::class)
/** 사진과 스캔으로 잇기 */
@Composable
private fun Photos(t: Target) {
    val pick = kr.itda.ui.cal.LocalPhotos.current ?: return
    Next("사진 고르기", Glyph.PICTURE) { pick(t, false) }; Next("카메라로 찍기(스캔)", Glyph.CAMERA) { pick(t, true) }
}

@Composable
private fun Attach(s: CalState, t: Target) {
    Title("${name(s, t)}에 자료 잇기")
    // 이어 둔 것. 끄면 풀리고 창을 닫기 전에는 다시 켤 수 있다
    val had = remember(t) { s.ties(t) }
    if (had.isNotEmpty()) {
        Sub("이어 둔 것"); val c = LocalPalette.current
        had.forEach { x ->
            val now = s.ties(t); val on = now.any { it.id == x.id || it is Tie && x is Tie && it.same(x) }
            Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).over().tap { s.toggle(x, t) }.semantics(mergeDescendants = true) { selected = on; contentDescription = "${x.title} " + if (on) "이음 풀기" else "다시 잇기" }, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                TieCard(x, Modifier.size(62.dp, 44.dp).alpha(if (on) 1f else .45f))
                T(tiedTitle(x), 15.sp, Modifier.weight(1f), if (on) c.ink else c.mut, FontWeight.Medium, 1)
                Box(Modifier.size(24.dp).border(1.8.dp, if (on) c.cal else c.mut, RoundedCornerShape(7.dp)).background(if (on) c.cal else androidx.compose.ui.graphics.Color.Transparent, RoundedCornerShape(7.dp)), Alignment.Center) { if (on) Icon(Glyph.OK, 16.dp, c.bg, 2.4f) }
            }
        }
    }
    Photos(t)
    val free = s.memos.filter { m -> s.free(m) && (t.day == null || m.day != t.day) && had.none { it.id == m.id } }.sortedByDescending { it.order }
    if (free.isNotEmpty()) { Sub("메모"); FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { free.take(30).forEach { m -> Choice(m.title.take(24), Glyph.ADD) { s.tie(m, t) } } } }
    val books = LocalBooks.current?.takeIf { it.live.isNotEmpty() }
    if (books == null) { if (free.isEmpty()) Help("아직 이을 자료가 없어요. Home에 메모를 적거나 Note에서 노트를 만들면 여기에 나와요."); return }
    Sub("노트와 문서")
    Shelf { m -> s.sheet = Sheet.PlaceBook(listOf(m.tie()), to = t) }
    Wide("완료", Glyph.OK, false, Modifier.padding(top = 4.dp), true) { s.sheet = null }
}

@Composable
private fun Ties(s: CalState, t: Target) {
    val p = LocalPalette.current; val list = s.ties(t); val e = s.event(t.eventId)
    var moving by remember { mutableStateOf<String?>(null) }
    Title("${name(s, t)} 이음")
    if (list.isEmpty()) Help("이은 자료가 없어요.")
    list.forEach { m ->
        Row(Modifier.fillMaxWidth().over().padding(vertical = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            TieCard(m, Modifier.width(88.dp).height(60.dp))
            Column(Modifier.weight(1f)) {
                T(tiedTitle(m), 15.sp, weight = FontWeight.Medium, lines = 1)
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    if (e != null) Act(if (s.inFlow(m, e)) "flow에서 빼기" else "flow에 넣기") { if (s.inFlow(m, e)) s.outOfFlow(m, e) else s.intoFlow(m, e) }
                    else if (t.day != null) Act("일정으로 옮기기") { moving = if (moving == m.id) null else m.id }
                    Act("이음 풀기", p.mut) { s.untie(m) }
                }
            }
        }
        if (moving == m.id) {
            val on = s.on(t.day!!).filter { !it.holiday }
            if (on.isEmpty()) Help("그날 일정이 없어요.")
            on.forEach { v -> Next("${if (v.allDay) "종일" else clock(v.start)} ${v.name}") { s.tie(m, Target(v.id)) } }
        }
    }
    if (list.isNotEmpty()) Next("펼쳐 보기") { s.openBoard(t) }
    Next("자료 잇기", Glyph.ADD) { s.sheet = Sheet.Attach(t) }
}

@Composable
internal fun Act(t: String, c: androidx.compose.ui.graphics.Color = LocalPalette.current.cal, onClick: () -> Unit) = Box(Modifier.height(44.dp).tap(onClick = onClick), Alignment.Center) { T(t, 14.sp, color = c, weight = FontWeight.Medium, lines = 1) }

/** 고리 창에서 바로 고치는 메모. 창을 닫거나 다른 곳으로 가면 저장한다 */
@Composable
internal fun MemoBox(s: CalState, m: Memo) {
    val p = LocalPalette.current
    var v by remember(m.id) { val t = MemoText.toScreen(m.text); mutableStateOf(TextFieldValue(t, TextRange(t.length))) }
    DisposableEffect(m.id) { onDispose { val t = MemoText.toStore(v.text); if (t.isNotBlank() && s.memo(m.id)?.let { it.text != t } == true) s.saveMemo(m.id, t) } }
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.slip).padding(horizontal = 14.dp, vertical = 10.dp)) {
        var layout by remember { mutableStateOf<TextLayoutResult?>(null) }; val link = rememberLinkTap(); val blue = p.home
        BasicTextField(v, { v = it }, Modifier.fillMaxWidth().heightIn(min = 80.dp).semantics { contentDescription = "메모 내용" }.linkTaps(link, { v.text }, { layout }), textStyle = TextStyle(p.ink, 23.sp, fontFamily = Hand, lineHeight = 1.35.em), cursorBrush = SolidColor(p.note), onTextLayout = { layout = it }, visualTransformation = { TransformedText(it.withLinks(blue), OffsetMapping.Identity) })
        LinkWindow(link)
    }
}
