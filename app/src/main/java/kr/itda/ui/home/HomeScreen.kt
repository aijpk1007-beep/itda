package kr.itda.ui.home

import kr.itda.ui.cal.TodoBlock
import kr.itda.ui.cal.tone
import java.time.YearMonth
import kr.itda.core.Shift
import kotlinx.coroutines.flow.drop
import android.view.HapticFeedbackConstants
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.snapshotFlow
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.math.abs
import kotlinx.coroutines.launch
import kr.itda.core.Flow
import kr.itda.core.Memo
import kr.itda.core.MemoGuess
import kr.itda.core.MemoText
import kr.itda.core.clock
import kr.itda.core.ddays
import kr.itda.core.howFar
import kr.itda.core.nearDay
import kr.itda.core.sayToday
import kr.itda.core.upcoming
import kr.itda.ui.Ease
import kr.itda.ui.Glyph
import kr.itda.ui.Hand
import kr.itda.ui.HandText
import kr.itda.ui.Icon
import kr.itda.ui.LocalPalette
import kr.itda.ui.Pill
import kr.itda.ui.T
import kr.itda.data.HomePart
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.LocalBooks
import kr.itda.ui.cal.tie
import kr.ocrnote.ui.note.lastStudy
import kr.ocrnote.ui.note.recentTurn
import kr.itda.ui.cal.DayRows
import kr.itda.ui.cal.Sheet
import kr.itda.ui.cal.Target
import kr.itda.ui.cal.dateColor
import kr.itda.ui.cal.dateText
import kr.itda.ui.cal.nameOf
import kr.itda.ui.keepSide
import kr.itda.ui.tap
import kr.ocrnote.ui.note.HomeNotes
import kr.ocrnote.ui.note.Need
import kr.ocrnote.ui.note.NotesModel

/** 노트 쪽에서 갈 수 있는 곳 */
class NoteDoors(val open: (String) -> Unit, val openFor: (String, String) -> Unit, val quick: () -> Unit, val create: () -> Unit, val library: () -> Unit)

/** Home은 오늘, 노트, 이음 세 쪽이다. 가로 태블릿은 오늘을 늘 왼쪽에 편다 */
@Composable
fun HomeScreen(s: CalState, notes: NotesModel, doors: NoteDoors) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val p = LocalPalette.current; val list = s.homeList
    val needs = remember(s.events, s.links, s.now) { s.on(s.today).filter { !it.holiday && !s.past(it) }.map { Need(it.id, it.name, if (it.allDay) "종일" else clock(it.start), s.links.filter { t -> t.eventId == it.id }.mapTo(HashSet()) { t -> t.noteId }) } }
    @Composable fun books() = HomeNotes(notes, needs, s.today, list, doors.open, { n, b -> doors.openFor(n.id, b) }, doors.quick, doors.create, doors.library)
    if (maxWidth >= 840.dp && maxWidth > maxHeight) Row(Modifier.fillMaxSize()) {
        Box(Modifier.weight(.337f).fillMaxHeight()) { TodaySide(s, true, doors.quick) }
        Box(Modifier.width(1.dp).fillMaxHeight().background(p.ln))
        Column(Modifier.weight(.663f).fillMaxHeight()) {
            val pager = homePager(if (s.prefs.homeTies) 1 else 0, 2) { s.set(s.prefs.copy(homeTies = it == 1)) }
            Words(listOf("노트", "이음"), pager, Modifier.padding(horizontal = 18.dp)) { s.set(s.prefs.copy(homeTies = it == 1)) }
            HomePages(pager) { if (it == 1) HomeTies(s, true) else books() }
        }
    } else Column(Modifier.fillMaxSize()) {
        fun turn(i: Int) = s.set(s.prefs.copy(homeNotes = i == 1, homeTies = i == 2))
        val pager = homePager(if (s.prefs.homeTies) 2 else if (s.prefs.homeNotes) 1 else 0, 3, ::turn)
        Words(listOf("오늘", "노트", "이음"), pager, Modifier.padding(horizontal = 18.dp), ::turn)
        Spacer(Modifier.height(8.dp))
        HomePages(pager) { when (it) { 0 -> TodaySide(s, false, doors.quick); 1 -> books(); else -> HomeTies(s, false) } }
    }
}

@Composable
private fun TodaySide(s: CalState, one: Boolean, pen: () -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val p = LocalPalette.current; val scroll = s.homeScroll; val scope = rememberCoroutineScope()
    fun top() { scope.launch { scroll.animateScrollTo(0, tween(300, easing = Ease)) } }
    if (!one && maxWidth >= 600.dp) Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1.3f).fillMaxHeight().verticalScroll(scroll).padding(bottom = 40.dp)) { Today(s, pen) }
        Box(Modifier.width(1.dp).fillMaxHeight().background(p.ln))
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(top = 14.dp, bottom = 40.dp)) { Beside(s) { top() } }
    } else Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(bottom = 40.dp)) {
        Today(s, pen); Spacer(Modifier.height(12.dp)); Beside(s) { top() }
    }
}

@Composable
private fun Today(s: CalState, pen: () -> Unit) {
    val p = LocalPalette.current; val d = s.home; val off = s.prefs.homeOff
    Column(Modifier.fillMaxWidth()) {
        Head(s, d)
        AnimatedContent(d, Modifier.fillMaxWidth(), {
            val k = if (targetState > initialState) 1 else -1
            (slideInHorizontally(tween(280, easing = Ease)) { it / 2 * k } + fadeIn(tween(220))) togetherWith (slideOutHorizontally(tween(200)) { -it / 3 * k } + fadeOut(tween(140)))
        }, label = "home day") { day ->
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp)) {
                if (day == s.today) {
                    Text(buildAnnotatedString { sayToday(s.events, s.book, s.today, s.minute).forEach { x -> if (x.strong) withStyle(SpanStyle(p.ink, fontWeight = FontWeight.ExtraBold)) { append(kr.itda.ui.keepWords(x.text)) } else append(x.text) } },
                        Modifier.padding(start = 2.dp, top = 10.dp), p.ink, 20.sp, fontWeight = FontWeight.Medium, lineHeight = 1.45.em, style = TextStyle(lineBreak = LineBreak.Paragraph))
                }
                if (HomePart.MEMO !in off) Memos(s, day, pen)
                if (day == s.today) {
                    val near = ddays(s.events, s.today).take(3)
                    if (near.isNotEmpty() && HomePart.DDAY !in off) Dday(s, near)
                    if (HomePart.STUDY !in off) LastStudy(s)
                    if (HomePart.IEUM !in off) kr.itda.ui.ieum.LastIeum(s)
                }
                Spacer(Modifier.height(14.dp))
                DayRows(s, day, s.on(day), s.book.spans(day), p.home, said = day == s.today, home = true)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Dday(s: CalState, near: List<kr.itda.core.Event>) {
    val p = LocalPalette.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        near.forEach { e -> Row(Modifier.height(44.dp).tap { s.edit(e) }.padding(start = 2.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { T(e.ddayLabel(s.today).orEmpty(), 14.sp, color = p.home, weight = FontWeight.Bold, lines = 1); T(e.name, 14.sp, Modifier.widthIn(max = 170.dp), lines = 1) } }
    }
}

/** 마지막에 보던 문서와 쓰던 노트. 누르면 보던 쪽으로 바로 간다 */
@Composable
private fun LastStudy(s: CalState) {
    val p = LocalPalette.current; val books = LocalBooks.current ?: return; val all = books.all ?: return
    val l by androidx.compose.runtime.produceState(emptyList<kr.ocrnote.ui.note.Material>(), all, books.texts, s.tab, books.model.editingBook, books.model.recentTurn()) { value = books.model.lastStudy(all.values.filter { !it.trashed && it.formId == null }.map { it.id }, books.texts) }
    if (l.isEmpty()) return
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), Arrangement.spacedBy(8.dp)) {
        l.forEach { m -> androidx.compose.runtime.key(m.noteId) {
            val c = p.tabs[if (m.textbook) 3 else 2]
            Row(Modifier.weight(1f).heightIn(min = 66.dp).clip(RoundedCornerShape(16.dp)).background(p.tabsB[if (m.textbook) 3 else 2]).tap(if (m.textbook) "보던 문서 열기" else "쓰던 노트 열기") { books.open(m.tie()) }.padding(horizontal = 10.dp, vertical = 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                kr.itda.ui.cal.TieCard(m.tie(), Modifier.size(38.dp, 50.dp))
                Column(Modifier.weight(1f)) { T(all[m.noteId]?.let(books::name) ?: m.title, 15.sp, weight = FontWeight.Bold, lines = 1); T("${if (m.textbook) "문서" else "노트"} ${m.page + 1}쪽", 12.sp, color = c, lines = 1) }
            }
        } }
    }
}

/** 크게 찍힌 날짜와 그 주의 일곱 날 */
@Composable
private fun Head(s: CalState, d: LocalDate) {
    val p = LocalPalette.current; val scope = rememberCoroutineScope(); val pull = remember { Animatable(0f) }
    Row(Modifier.fillMaxWidth().pointerInput(Unit) {
        // 이 줄을 옆으로 밀면 어제와 내일. 다른 곳은 Home의 쪽이 넘어간다
        var sum = 0f; val most = 40.dp.toPx()
        fun back() { scope.launch { pull.animateTo(0f, tween(220, easing = Ease)) } }
        detectHorizontalDragGestures({ sum = 0f }, { back(); if (abs(sum) > 45.dp.toPx()) s.select(s.home.plusDays(if (sum < 0) 1 else -1)) }, ::back) { c, x ->
            c.consume(); sum += x; val to = (sum / 2).coerceIn(-most, most); scope.launch { pull.snapTo(to) }
        }
    }.heightIn(min = 72.dp).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        T("${d.dayOfMonth}", 64.sp, Modifier.graphicsLayer { translationX = pull.value }, color = if (p.dateColor(d) == p.sun) p.sun else p.ink, weight = FontWeight.Bold, lines = 1, height = 1.05.em, tight = true)
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            T("${d.monthValue}월 ${nameOf(d)}요일", 15.sp, color = p.mut, lines = 1)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (s.book.used) kr.itda.ui.cal.WorkTap(s, d, Modifier.padding(end = 8.dp).weight(1f, false), brief = s.work(d)?.records.isNullOrEmpty())
                if (d != s.today) Box(Modifier.tap { s.select(s.today) }.padding(vertical = 4.dp)) { T("오늘로", 13.sp, color = p.home, weight = FontWeight.Bold, lines = 1) }
            }
        }
    }
    WeekStrip(s, d)
}

/** 날짜 줄의 한 쪽은 월요일부터 한 주다 */
internal fun weekPage(d: LocalDate) = ((d.toEpochDay() + 3) / 7).toInt()
internal fun weekMonday(page: Int): LocalDate = LocalDate.ofEpochDay(page * 7L - 3)
/** 넘긴 주에서 고를 날. 이번 주로 돌아오면 오늘, 다른 주는 보던 요일이다 */
internal fun dayOnPage(page: Int, from: LocalDate, today: LocalDate): LocalDate = if (page == weekPage(today)) today else weekMonday(page).plusDays(from.dayOfWeek.value - 1L)

/** 한 주씩 밀리는 날짜 줄. 주가 바뀔 때와 날짜를 누를 때 짧게 울린다 */
@Composable
internal fun WeekStrip(s: CalState, d: LocalDate, pick: (LocalDate) -> Unit = s::select, tint: Color = LocalPalette.current.home, soft: Color = LocalPalette.current.homeB, side: androidx.compose.ui.unit.Dp = 12.dp, /** 날짜 하나를 다루는 법. 없으면 누르기만 한다 */ cell: (@Composable (LocalDate) -> Modifier)? = null) {
    val now by rememberUpdatedState(d); val go by rememberUpdatedState(pick)
    val p = LocalPalette.current; val view = LocalView.current
    // 휴대폰의 터치 진동을 꺼 두면 울리지 않는다
    fun tick() { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
    val pager = rememberPagerState(weekPage(d)) { 7000 }
    val held by pager.interactionSource.collectIsDraggedAsState()
    /** 손으로 민 것만 울린다 */
    var mine by remember { mutableStateOf(false) }
    if (held) mine = true
    LaunchedEffect(d) { if (weekPage(d) != pager.currentPage && !held) { mine = false; pager.animateScrollToPage(weekPage(d)) } }
    LaunchedEffect(pager) { snapshotFlow { pager.currentPage }.drop(1).collect { if (mine) tick() } }
    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.drop(1).collect { if (mine && it != weekPage(now)) go(dayOnPage(it, now, s.today)); mine = false } }
    val used = s.book.used
    HorizontalPager(pager, Modifier.keepSide().fillMaxWidth().height(if (used) 94.dp else 74.dp).semantics { contentDescription = "날짜 줄" }, PaddingValues(horizontal = side), pageSpacing = 12.dp) { page ->
        val monday = weekMonday(page)
        Row(Modifier.fillMaxWidth()) {
            repeat(7) { i ->
                val x = monday.plusDays(i.toLong()); val on = x == d; val c = p.dateColor(x)
                Column(
                    Modifier.weight(1f).height(if (used) 88.dp else 68.dp).padding(horizontal = 2.dp).clip(RoundedCornerShape(14.dp)).then(cell?.invoke(x) ?: Modifier.tap { if (!on) tick(); pick(x) }.semantics(mergeDescendants = true) { contentDescription = "${dateText(x)} 보기" }).semantics { selected = on },
                    Arrangement.Center, Alignment.CenterHorizontally,
                ) {
                    val text = if (c == p.sun) p.sun else if (on) tint else p.mut
                    T(nameOf(x), 12.sp, color = text, weight = if (on) FontWeight.Bold else FontWeight.Normal, lines = 1, tight = true)
                    // 고른 날은 진한 동그라미, 오늘은 옅은 동그라미
                    Box(Modifier.padding(vertical = 1.dp).size(32.dp).clip(CircleShape).background(if (on) tint else if (x == s.today) soft else Color.Transparent), Alignment.Center) {
                        T("${x.dayOfMonth}", 17.sp, color = if (on) p.bg else if (c == p.sun) p.sun else if (x == s.today) tint else p.ink, weight = if (on || x == s.today) FontWeight.Bold else FontWeight.Normal, lines = 1, tight = true)
                    }
                    if (used) { val w = s.work(x); T(w?.let { (if (it.works || it.away != null) it.label.take(1) else "") + if (it.duty) "★" else "" }.orEmpty(), 12.sp, Modifier.height(17.dp), p.tone(w), lines = 1, tight = true) }
                    Row(Modifier.height(5.dp), Arrangement.spacedBy(2.dp)) { s.on(x).map { p.of(it) }.distinct().take(4).forEach { Box(Modifier.size(5.dp).clip(CircleShape).background(it)) } }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Beside(s: CalState, toTop: () -> Unit) {
    val p = LocalPalette.current; val line = Modifier.drawBehind { drawLine(p.ln, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), Arrangement.spacedBy(16.dp)) {
        val off = s.prefs.homeOff
        if (HomePart.TODO !in off) TodoBlock(s)
        val left = Flow.leftovers(s.events, s.today)
        if (left.isNotEmpty() && HomePart.LEFT !in off) Column {
            Heading("못 끝낸 것")
            left.forEach { l ->
                val text = l.event.steps[l.index].text
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).then(line), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(34.dp, 52.dp).tap { s.doneLeft(l) }.semantics { contentDescription = "$text, 했음으로" }, Alignment.CenterStart) { Box(Modifier.size(20.dp).border(1.8.dp, p.mut, RoundedCornerShape(6.dp))) }
                    Column(Modifier.weight(1f)) { T(text, 16.sp, weight = FontWeight.Medium, lines = 2); T("${nearDay(l.event.day, s.today)} ${l.event.name}", 12.sp, color = p.mut, lines = 1) }
                    Box(Modifier.height(48.dp).tap { s.leftToToday(l); toTop() }.padding(start = 14.dp), Alignment.Center) { T("오늘로", 14.sp, color = p.cal, weight = FontWeight.Bold, lines = 1) }
                }
            }
        }
        val next = upcoming(s.events, s.today)
        if (next.isNotEmpty() && HomePart.NEXT !in off) Column {
            Heading("다가오는 일정")
            next.forEach { (e, until) ->
                Row(Modifier.fillMaxWidth().heightIn(min = 62.dp).tap { s.select(e.day); if (!e.holiday) s.open(e); toTop() }, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                    DateMark(e.day, s.today)
                    val more = if (e.holiday) listOfNotNull(howFar(e.day, s.today), until?.let { (if (it.month == e.day.month) "${it.dayOfMonth}일" else "${it.monthValue}월 ${it.dayOfMonth}일") + "까지" })
                        else listOfNotNull(howFar(e.day, s.today), if (e.allDay) "종일" else clock(e.start), s.work(e.day)?.label?.ifEmpty { null }, e.steps.size.takeIf { it > 0 }?.let { "flow $it" }, s.ties(Target(e.id)).size.takeIf { it > 0 }?.let { "이음 $it" })
                    Column(Modifier.weight(1f)) { T(e.name, 16.sp, weight = FontWeight.SemiBold, lines = 1); T(more.joinToString(", "), 13.sp, color = p.mut, lines = 1) }
                }
            }
        }
    }
}

@Composable
fun DateMark(d: LocalDate, today: LocalDate) {
    val p = LocalPalette.current; val c = if (p.dateColor(d) == p.sun) p.sun else null
    Column(Modifier.width(34.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        // 이번 달이 아니면 몇 월인지 적는다
        if (YearMonth.from(d) != YearMonth.from(today)) T("${d.monthValue}월", 12.sp, color = c ?: p.mut, lines = 1, tight = true)
        T("${d.dayOfMonth}", 22.sp, color = c ?: p.ink, weight = FontWeight.Bold, lines = 1, height = 1.15.em, tight = true); T(nameOf(d), 12.sp, color = c ?: p.mut, lines = 1)
    }
}

@Composable
private fun Heading(t: String) = Box(Modifier.height(44.dp), Alignment.CenterStart) { T(t, 17.sp, weight = FontWeight.Bold) }

/** 노란 한 줄 메모와 붙여 둔 것 두 장 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Memos(s: CalState, d: LocalDate, pen: () -> Unit) {
    val p = LocalPalette.current; var hint by remember { mutableStateOf<String?>(null) }; var all by rememberSaveable { mutableStateOf(false) }
    val slips = s.slips(d)
    Column(Modifier.fillMaxWidth().padding(top = 14.dp)) {
        Quick(s, pen) { hint = it.id }
        s.memo(hint)?.takeIf { s.free(it) && it.day == null }?.let { Suggest(s, it, Modifier.padding(top = 10.dp)) }
        @Composable fun slip(m: Memo, modifier: Modifier = Modifier) = Box(modifier.heightIn(min = 44.dp).tap { s.sheet = Sheet.MemoEdit(m.id) }, Alignment.CenterStart) {
            Row(Modifier.clip(RoundedCornerShape(8.dp)).background(p.slip).padding(horizontal = 11.dp, vertical = 5.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
                HandText(MemoText.preview(m.text), 20.sp, Modifier.weight(1f, false), lines = if (all) 3 else 1)
                if (all && m.written != s.today) T(if (m.written.month == s.today.month) "${m.written.dayOfMonth}일" else "${m.written.monthValue}/${m.written.dayOfMonth}", 12.sp, color = p.slipMut, lines = 1)
            }
        }
        @Composable fun more(t: String) = Box(Modifier.height(44.dp).tap { all = !all }.padding(horizontal = 4.dp), Alignment.Center) { T(t, 14.sp, color = p.mut, lines = 1) }
        if (all) FlowRow(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.spacedBy(8.dp)) { slips.forEach { slip(it) }; more("접기") }
        else if (slips.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { slips.take(2).forEach { slip(it, Modifier.weight(1f, false)) }; if (slips.size > 2) more("더 보기") }
    }
}

/** 한 줄 메모. 번호나 점, 네모로 시작하면 여러 줄 창이 열려 이어 쓴다. 오른쪽 펜은 손으로 쓰는 메모다 */
@Composable
private fun Quick(s: CalState, pen: () -> Unit, onAdd: (Memo) -> Unit) {
    val p = LocalPalette.current
    var text by rememberSaveable { mutableStateOf("") }
    fun add() {
        val t = text.trim(); if (t.isEmpty()) return
        text = ""
        val list = MemoText.startList(t)
        val m = s.addMemo(list ?: t)
        if (list != null) s.sheet = Sheet.MemoEdit(m.id, more = true) else onAdd(m)
    }
    Row(Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(14.dp)).background(p.slip), verticalAlignment = Alignment.CenterVertically) {
        BasicTextField(
            text, { text = it.replace("\n", "").take(200) }, Modifier.weight(1f).padding(horizontal = 16.dp).semantics { contentDescription = "메모 적기" },
            textStyle = TextStyle(p.ink, 23.sp, fontFamily = Hand), cursorBrush = SolidColor(p.note), singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions { add() },
        ) { inner -> Box(contentAlignment = Alignment.CenterStart) { if (text.isEmpty()) HandText("메모 적기", 23.sp, color = p.slipMut, lines = 1); inner() } }
        if (text.isNotBlank()) Box(Modifier.height(48.dp).tap { add() }.padding(horizontal = 14.dp), Alignment.Center) { T("붙이기", 14.sp, color = p.note, weight = FontWeight.Bold, lines = 1) }
        else Box(Modifier.size(48.dp).tap(onClick = pen).semantics { contentDescription = "손으로 쓰기" }, Alignment.Center) { Icon(Glyph.PEN, 21.dp, p.slipMut) }
    }
}

/** 메모에 적힌 날짜와 이름으로 이을 곳을 제안한다 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Suggest(s: CalState, m: Memo, modifier: Modifier = Modifier) {
    val p = LocalPalette.current; val g = MemoGuess.of(m.text, s.events, s.today, s.minute)
    val day = g.day?.takeIf { it > s.today }
    if (g.events.isEmpty() && day == null) return
    val flow = MemoText.looksLikeFlow(m.text)
    FlowRow(modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
        g.events.forEach { e -> Choice("${nearDay(e.day, s.today)} ${e.name}" + if (flow) " flow에 넣기" else "에 잇기", Glyph.TIE, p.note) { if (flow) s.intoFlow(m, e) else s.tie(m, Target(e.id)) } }
        if (day != null) Choice("${nearDay(day, s.today)}에 두기") { s.tie(m, Target(day = day)) }
    }
}

/** 고르는 작은 단추 */
@Composable
fun Choice(t: String, g: Glyph? = null, color: Color = LocalPalette.current.ink, on: Boolean = false, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).background(if (on) p.calB else p.sf).border(1.dp, if (on) p.cal else p.ln, RoundedCornerShape(12.dp)).tap(onClick = onClick).semantics { selected = on }.padding(horizontal = 13.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
        g?.let { Icon(it, 17.dp, color) }; T(t, 14.sp, color = if (on) p.cal else color, weight = if (on) FontWeight.Bold else FontWeight.Medium, lines = 1)
    }
}
