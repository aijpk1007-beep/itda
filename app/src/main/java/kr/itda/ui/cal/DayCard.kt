package kr.itda.ui.cal

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kr.itda.core.Badge
import kr.itda.core.DayWork
import kr.itda.core.Event
import kr.itda.core.EventColor
import kr.itda.core.Tints
import kr.itda.core.Todo
import kr.itda.core.TodoGuess
import kr.itda.core.badge
import kr.itda.core.clock
import kr.itda.core.line
import kr.itda.core.nearDay
import kr.itda.data.ViewPrefs
import kr.itda.ui.Ease
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.hold
import kr.itda.ui.tap

/** 하루 카드에 보이는 것. 앱은 화면의 자료로, 위젯에서 뜬 창은 읽어 온 자료로 만든다 */
@Immutable
class DayFace(val day: LocalDate, val work: DayWork?, val events: List<Event>, val todos: List<Todo>, val almanac: List<String>, /** 적어 둔 할 순서 */ val steps: Int, val ties: Int, val memos: Int) {
    val more: String get() = listOfNotNull(memos.takeIf { it > 0 }?.let { "메모 ${it}개" }, steps.takeIf { it > 0 }?.let { "할 순서 ${it}개" }, ties.takeIf { it > 0 }?.let { "이음 ${it}개" }).joinToString(", ")
}

/** 하루 카드가 바깥에 시키는 것 */
@Immutable
class DayHand(val turn: (LocalDate) -> Unit, val close: () -> Unit, /** 오른쪽 위 단추와 맨 아래 줄 */ val more: (LocalDate) -> Unit, val finish: (Todo) -> Unit, val put: (Todo) -> Unit, val event: (Event) -> Unit, val todo: (Todo) -> Unit)

/** 날짜 하나를 가볍게 보는 카드. 바깥을 누르거나 뒤로 가면 한 번에 닫힌다. [dim]은 뒤를 직접 어둡게 할지다 */
@Composable
fun DayCard(d: LocalDate, today: LocalDate, now: java.time.LocalDateTime, prefs: ViewPrefs, face: (LocalDate) -> DayFace?, word: String, hand: DayHand, read: (String, Boolean?) -> TodoGuess, dim: Boolean, modifier: Modifier = Modifier) {
    val p = LocalPalette.current; val rise = remember { Animatable(0f) }; val density = LocalDensity.current
    LaunchedEffect(Unit) { rise.animateTo(1f, tween(240, easing = Ease)) }
    BackHandler { hand.close() }
    Box(modifier.fillMaxSize().drawBehind { if (dim) drawRect(Color(0xFF23262E), alpha = .35f * rise.value) }.tap("닫기") { hand.close() })
    BoxWithConstraints(modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing), Alignment.Center) {
        // 날마다 크기가 달라지면 넘길 때 출렁인다. 높이를 정해 둔다
        val high = minOf(maxHeight - 24.dp, 562.dp)
        var pulled by remember { mutableFloatStateOf(0f) }; val far = with(density) { 60.dp.toPx() }
        Column(
            Modifier.padding(horizontal = 21.dp).widthIn(max = 400.dp).fillMaxWidth().height(high).graphicsLayer { val v = rise.value; alpha = v; scaleX = .94f + .06f * v; scaleY = scaleX; translationY = (1 - v) * 14.dp.toPx() }
                .shadow(14.dp, RoundedCornerShape(28.dp)).background(p.bg).hold().semantics { paneTitle = "${dateText(d)} 하루 카드" }
                .draggable(rememberDraggableState { pulled += it }, Orientation.Horizontal, onDragStarted = { pulled = 0f }, onDragStopped = { v -> if (pulled < -far || pulled < 0 && v < -900) hand.turn(d.plusDays(1)) else if (pulled > far || pulled > 0 && v > 900) hand.turn(d.minusDays(1)) }),
        ) {
            Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 10.dp, top = 12.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                T(if (d.month == today.month && d.year == today.year) "${d.dayOfMonth}" else "${d.monthValue}/${d.dayOfMonth}", 26.sp, color = p.dateColor(d), weight = FontWeight.Bold, lines = 1)
                T("${nameOf(d)}요일" + if (d == today) " · 오늘" else "", 15.sp, Modifier.padding(start = 8.dp).weight(1f), p.dateColor(d), FontWeight.Medium, 1)
                Box(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp)).tap { hand.more(d) }.padding(horizontal = 12.dp), Alignment.Center) { T(word, 14.sp, color = p.cal, weight = FontWeight.Bold, lines = 1) }
            }
            AnimatedContent(d, Modifier.weight(1f).fillMaxWidth(), { val way = if (targetState > initialState) 1 else -1; (slideInHorizontally(tween(240, easing = Ease)) { it / 3 * way } + fadeIn(tween(180))) togetherWith (slideOutHorizontally(tween(200, easing = Ease)) { -it / 3 * way } + fadeOut(tween(120))) }, label = "하루") { x -> face(x)?.let { Body(it, today, now, prefs, hand) } ?: Box(Modifier.fillMaxSize()) }
            Writer(d, today, read, hand.put)
        }
    }
}

@Composable
private fun Body(f: DayFace, today: LocalDate, now: java.time.LocalDateTime, prefs: ViewPrefs, hand: DayHand) = Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp)) {
    val p = LocalPalette.current; val b = f.work?.badge(prefs.tints)
    if (b != null && prefs.show != kr.itda.core.Show.EVENTS) Banner((if (prefs.pictures) b.picture + " " else "") + (f.work.main?.takeIf { f.work.away == null && f.work.records.isEmpty() }?.let { it.title + if (f.work.duty) " · 당번" else "" } ?: b.text), workHours(f.work), b.color)
    f.almanac.forEach { Banner(it, "", EventColor.YELLOW) }
    f.events.filter { it.allDay }.forEach { e -> Banner(e.name, if (e.holiday) "공휴일" else "하루 종일", if (e.holiday) Tints.of(Tints.RED, prefs.tints) else e.color, if (e.holiday) null else ({ hand.event(e) })) }
    f.work?.records.orEmpty().filter { it.line && it.title != b?.key }.forEach { Banner(it.title, "", Tints.of(if (it.kind == kr.itda.core.RecordKind.TRIP) Tints.TRIP else Tints.TRAINING, prefs.tints)) }
    val rows: List<Pair<Int, Any>> = f.events.filter { !it.allDay }.map { it.start to it } + f.todos.map { (it.time ?: 3000) to it }
    rows.sortedBy { it.first }.forEach { (_, x) -> androidx.compose.runtime.key(if (x is Event) "e${x.id}" else "t${(x as Todo).id}") {
        Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).drawBehind { drawLine(p.ln, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) }, verticalAlignment = Alignment.CenterVertically) {
            val t = x as? Todo; val done = t?.done != null; val at = if (x is Event) x.start else t?.time
            T(at?.let(::clock).orEmpty(), 14.sp, Modifier.width(48.dp), if (done) p.mut else if (t?.late(now) == true) p.sun else p.ink, FontWeight.Medium, 1, TextAlign.End)
            if (t != null) Box(Modifier.padding(start = 10.dp)) { Circle(t) { hand.finish(t) } } else Box(Modifier.size(50.dp, 28.dp), Alignment.Center) { Box(Modifier.size(6.dp, 28.dp).clip(RoundedCornerShape(3.dp)).background(Color(0xFF000000 or (x as Event).color.mid))) }
            Box(Modifier.weight(1f).heightIn(min = 48.dp).tap { if (t != null) hand.todo(t) else hand.event(x as Event) }, Alignment.CenterStart) { T(if (t != null) t.name else (x as Event).name, 16.sp, color = if (done) p.mut else p.ink, lines = 2, strike = done) }
        }
    } }
    if (rows.isEmpty() && f.events.none { it.allDay }) T("적어 둔 것이 없어요", 15.sp, Modifier.fillMaxWidth().padding(vertical = 26.dp), p.mut, align = TextAlign.Center)
    f.more.takeIf { it.isNotEmpty() }?.let { Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).tap { hand.more(f.day) }.padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) { T(it, 14.sp, color = p.tie, weight = FontWeight.Medium); Icon(Glyph.RIGHT, 14.dp, p.tie) } }
}

/** 근무 시각. 바뀐 날은 바뀐 말 그대로 적는다 */
private fun workHours(w: DayWork): String { val s = w.shifts.singleOrNull()?.takeIf { w.records.isEmpty() && it.works } ?: return if (w.records.isEmpty()) "" else w.text; return "${clock(s.start)} – ${clock(s.end % kr.itda.core.DAY_MINUTES)}" }

@Composable
private fun Banner(name: String, side: String, color: EventColor, onClick: (() -> Unit)? = null) {
    val p = LocalPalette.current
    Row(Modifier.padding(bottom = 6.dp).fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).background(p.soft(color)).then(if (onClick != null) Modifier.tap(onClick = onClick) else Modifier).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        T(name, 15.sp, Modifier.weight(1f), weight = FontWeight.Medium, lines = 2); if (side.isNotEmpty()) T(side, 13.sp, Modifier.padding(start = 8.dp).widthIn(max = 170.dp), lines = 2, align = TextAlign.End)
    }
}

/** 카드에서 바로 적는 칸. 시각을 읽고, 오전 오후가 애매하면 고르게 한다. 넣어도 닫히지 않는다 */
@Composable
private fun Writer(d: LocalDate, today: LocalDate, read: (String, Boolean?) -> TodoGuess, put: (Todo) -> Unit) = Column {
    val p = LocalPalette.current; var text by remember { mutableStateOf("") }; var late by remember { mutableStateOf<Boolean?>(null) }
    val g = read(text, late); val day = if (g.dated) g.day ?: d else d
    fun add() { if (g.name.isNotBlank()) { put(g.todo().copy(day = day)); text = ""; late = null } }
    if (g.unsure) Row(Modifier.padding(horizontal = 22.dp), verticalAlignment = Alignment.CenterVertically) { Halves(g.time!!) { late = it } }
    else if (g.time != null || g.dated) T(listOfNotNull(day.takeIf { it != d }?.let { nearDay(it, today) }, g.time?.let(::clock)).joinToString(" ").let { "$it 할 일로 넣어요" }, 13.sp, Modifier.padding(start = 24.dp, top = 6.dp), p.mut)
    Row(Modifier.padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 14.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(p.s2).padding(start = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        BasicTextField(text, { if (read(it, null).time != read(text, null).time) late = null; text = it.replace("\n", "").take(80) }, Modifier.weight(1f).semantics { contentDescription = "${dateText(d)}에 추가" }, textStyle = TextStyle(p.ink, 16.sp), cursorBrush = SolidColor(p.cal), singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions { add() }) { inner -> Box(Modifier.heightIn(min = 48.dp), Alignment.CenterStart) { if (text.isEmpty()) T("${dateText(d)}에 추가", 16.sp, color = p.mut, lines = 1); inner() } }
        Box(Modifier.size(48.dp).tap("넣기") { add() }.semantics { contentDescription = "넣기" }, Alignment.Center) { Icon(Glyph.ADD, 22.dp, p.cal) }
    }
}

/** 앱에서 `하루 보기`를 누르거나 Home에서 날짜를 누르면 뜬다. `자세히`를 누르면 긴 창이 열린다 */
@Composable
fun DayCardHost(s: CalState, modifier: Modifier = Modifier) {
    if (!s.dayCard) return
    val ask = LocalAsk.current
    fun face(d: LocalDate): DayFace { val l = s.shown(d); return DayFace(d, s.work(d), l, s.todosOn(d), s.almanac(d), l.sumOf { it.steps.size }, s.ties(Target(day = d)).count { it is kr.itda.core.Tie } + l.sumOf { e -> s.ties(Target(e.id)).size }, s.memosOn(d).size) }
    DayCard(s.day, s.today, s.now, s.prefs, ::face, "자세히", remember(s) { DayHand({ s.look(it) }, { s.dayCard = false }, { s.dayCard = false; if (s.tab == 0) { s.tab = 1; s.openDay(it, true) } else s.dayOpen = true }, { s.finish(it) }, { s.saveTodo(it); if (it.time != null) ask() }, { s.sheet = Sheet.Card(it.id) }, { s.open(it.id) }) }, s::read, true, modifier)
}
