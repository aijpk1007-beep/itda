package kr.itda.ui.home

import kr.itda.ui.cal.TodoBlock
import kr.itda.ui.cal.tone
import java.time.YearMonth
import kotlin.math.roundToInt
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
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.offset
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
import kr.itda.core.nearDay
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
import kr.ocrnote.ui.note.recentTurn
import kr.ocrnote.ui.note.HomeStars
import kr.ocrnote.ui.note.LastFace
import kr.ocrnote.ui.note.lastPageOf
import kr.ocrnote.ui.note.openedAt
import kr.itda.ui.cal.TieSpot
import kr.itda.ui.ieum.desk
import kr.itda.ui.ieum.holds
import kr.ocrnote.ui.note.displayTitle
import kr.itda.ui.ownSide
import androidx.compose.ui.semantics.stateDescription
import kr.itda.ui.cal.Sheet
import kr.itda.ui.cal.Target
import kr.itda.ui.cal.dateColor
import kr.itda.ui.cal.dateText
import kr.itda.ui.cal.nameOf
import kr.itda.ui.keepSide
import kr.itda.ui.tap
import kr.ocrnote.ui.note.NotesModel

/** Home에서 갈 수 있는 곳 */
class NoteDoors(val open: (String) -> Unit, val openFor: (String, String) -> Unit, val quick: () -> Unit, val create: () -> Unit, val folder: (viewer: Boolean, id: String) -> Unit)
val LocalDoors = androidx.compose.runtime.compositionLocalOf<NoteDoors?> { null }

/** Home 풍경의 높이 */
private val SCENE = 92.dp
/** 날씨를 켠 휴대폰에서 날짜와 근무가 놓이는 높이. 풍경은 이보다 [DROP]만큼 위에서 끝난다 */
private val HEAD = 122.dp; private val DROP = 12.dp
/** Home은 한 화면이다. 맨 위의 날짜와 날씨, 한 주, `곧`은 늘 같은 자리이고, 그 아래의 칸은 사람마다 고르고 옮긴다. 넓으면 두 줄로 나눈다 */
@Composable
fun HomeScreen(s: CalState, notes: NotesModel, doors: NoteDoors) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val p = LocalPalette.current; val scope = rememberCoroutineScope(); val texts = LocalBooks.current?.texts.orEmpty()
    val room = maxWidth; val land = room >= 840.dp && room > maxHeight
    fun top() { scope.launch { s.homeScroll.animateScrollTo(0, tween(300, easing = Ease)) } }
    val wx = homeWx(s); val tab = room >= 600.dp; val lay = if (tab) s.prefs.homeWide else s.prefs.homePhone
    val due = kr.ocrnote.ui.note.dueCount(notes); fun study() { s.tab = 2; notes.reviewing = true }
    /** 늘 맨 위에 있는 것 */ @Composable fun day() = Column(Modifier.fillMaxWidth()) { Head(s, s.home, wx.takeIf { !tab }, tab); if (s.home == s.today) SoonCard(s, due, wx?.scene, Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp), ::study) }
    // 넓은 화면은 풍경을 스미게 하지 않고 오른쪽 칸 맨 위에 날씨 카드로 둔다. 날씨를 받는 동안에도 자리를 비워 아래가 밀리지 않는다
    val w = LocalWeather.current
    @Composable fun card(side: androidx.compose.ui.unit.Dp) { val m = Modifier.padding(start = side, end = side, top = 10.dp); if (wx != null) Box { WxStrip(wx.now, w?.spot?.name.orEmpty(), wx.scene, wx.clock, m.tap("날씨 자세히") { s.sheet = Sheet.Weather }, 150.dp); if (wx.scene != null) Box(m.stripSize(150.dp)) { SceneTag(s, wx, Modifier.align(Alignment.BottomEnd).padding(end = 10.dp, bottom = 2.dp)) } } else if (w?.on == true && w.spot != null && w.trouble == null) Spacer(m.stripSize(150.dp)) }
    /** 칸 하나. [roomy]는 태블릿 가로의 넓은 오른쪽 줄이다 */
    @Composable fun part(x: HomePart, big: Boolean, roomy: Boolean, side: androidx.compose.ui.unit.Dp) { val pad = Modifier.padding(horizontal = side); when (x) {
        HomePart.MEMO -> DayTurn(s.home, pad) { Memos(s, it, big, doors.quick) }
        HomePart.PLAN -> DayTurn(s.home, pad) { Plan(s, it, big) }
        HomePart.TODO -> Column(pad) { Spacer(Modifier.height(14.dp)); TodoBlock(s); Left(s) { top() } }
        HomePart.WAYS -> Ways(s, due, side, roomy, ::study)
        HomePart.STUDY -> GoOn(s, false, big, roomy, side)
        HomePart.READ -> GoOn(s, true, big, roomy, side)
        HomePart.TIES -> TiedToday(s, s.home, roomy, side, doors)
        HomePart.NEXT -> Coming(s, pad)
        HomePart.STAR -> HomeStars(notes, texts, roomy, side, { Box(Modifier.padding(top = 14.dp)) { Heading("즐겨찾기") } }, doors.open, doors.folder)
        HomePart.WANT -> Wants(s, big, side)
        HomePart.MAP -> LittleMap(s, big, side)
        HomePart.LINK -> kr.itda.ui.ieum.HomeLinks(s, side, roomy) } }
    val low = HEAD - DROP - SCENE; val rise = 32.dp + low; @Composable fun scene(m: Modifier) { if (wx?.scene != null) HomeScene(wx, SCENE, m.offset(room - SCENE * 3, low - rise), rise) }
    if (s.homeEdit) { HomeEdit(s, tab, land, { i -> if (tab && i == 1) card(if (land) 24.dp else 18.dp) else { if (!tab && s.home == s.today) scene(Modifier); day() } }) { x, big, i -> part(x, big, land && i == 1, 0.dp) }; return@BoxWithConstraints }
    // 휴대폰의 풍경은 맨 아래에 깐다. 하늘이 메인탭 줄까지 번지고, 쪽을 올리면 따라 올라가며 사라진다
    if (!tab && s.home == s.today) scene(Modifier.graphicsLayer { translationY = -s.homeScroll.value.toFloat(); alpha = (1 - s.homeScroll.value / SCENE.toPx()).coerceIn(0f, 1f) })
    /** 놓은 차례대로. 메모와 이은 것은 길게 누르는 일이 따로 있어 비켜 둔다 */
    @Composable fun line(i: Int, side: androidx.compose.ui.unit.Dp) { lay.cols[i].forEach { x -> androidx.compose.runtime.key(x) { Box(if (x == HomePart.MEMO || x == HomePart.TIES) Modifier else Modifier.longer { s.homeEdit = true }) { part(x, x in lay.big, land && i == 1, side) } } } }
    /** 다른 날을 골랐는데 일정 칸을 빼 두었으면 그날의 일정을 맨 위에 보인다 */ @Composable fun lost() { if (s.home != s.today && HomePart.PLAN !in lay.all) DayTurn(s.home, Modifier.padding(horizontal = 16.dp)) { Plan(s, it, true) } }
    @Composable fun dress() = Box(Modifier.fillMaxWidth().padding(top = 26.dp), Alignment.Center) { Box(Modifier.heightIn(min = 46.dp).clip(CircleShape).background(p.s2).tap { s.homeEdit = true }.padding(horizontal = 20.dp), Alignment.Center) { T("Home 꾸미기", 15.sp, color = p.mut, weight = FontWeight.SemiBold, lines = 1) } }
    if (tab) Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(if (land) .337f else .46f).fillMaxHeight().verticalScroll(s.homeScroll).padding(bottom = 40.dp)) { day(); lost(); line(0, 16.dp) }
        Box(Modifier.width(1.dp).fillMaxHeight().background(p.ln))
        Column(Modifier.weight(if (land) .663f else .54f).fillMaxHeight().verticalScroll(s.homeSide).padding(bottom = 40.dp)) { val side = if (land) 24.dp else 18.dp; card(side); line(1, side); dress() }
    } else Column(Modifier.fillMaxSize().verticalScroll(s.homeScroll).padding(bottom = 40.dp)) { day(); lost(); line(0, 16.dp); dress() }
}

/** 날을 옮기면 그날의 것이 옆에서 들어온다 */
@Composable
private fun DayTurn(d: LocalDate, modifier: Modifier, body: @Composable (LocalDate) -> Unit) = AnimatedContent(d, modifier.fillMaxWidth(), {
    val k = if (targetState > initialState) 1 else -1
    (slideInHorizontally(tween(280, easing = Ease)) { it / 2 * k } + fadeIn(tween(220))) togetherWith (slideOutHorizontally(tween(200)) { -it / 3 * k } + fadeOut(tween(140)))
}, label = "home day") { day -> Column(Modifier.fillMaxWidth()) { body(day) } }

/** 그날의 일정을 한 줄씩. 누른 일정만 그 자리에서 펼쳐진다. 없는 날에는 나오지 않는다 */
@Composable
private fun Plan(s: CalState, d: LocalDate, /** 모두 펼쳐 둔다 */ big: Boolean) {
    val p = LocalPalette.current; val list = s.on(d)
    if (list.isEmpty()) { if (d != s.today) T("적어 둔 일정이 없어요", 14.sp, Modifier.padding(vertical = 18.dp), p.mut); return }
    val next = if (d == s.today) kr.itda.core.nextToday(s.events, d, s.minute) else null
    Column(Modifier.fillMaxWidth().padding(top = 14.dp)) {
        Heading(if (d == s.today) "오늘 일정" else "${d.dayOfMonth}일 일정", list.size, "하루 시간표") { s.openTimeline(d) }
        // 다섯 개부터는 세 개만 보인다. 다음 일정이 늘 그 안에 있다
        var all by rememberSaveable(d) { mutableStateOf(false) }; val few = !big && !all && list.size > 4; val from = if (few) list.indexOfFirst { it.id == next?.id }.let { if (it < 3) 0 else it.coerceAtMost(list.size - 3) } else 0
        (if (few) list.subList(from, from + 3) else list).forEach { e -> androidx.compose.runtime.key(e.id) { PlanRow(s, d, e, next?.id == e.id) } }
        if (few || all && !big && list.size > 4) Box(Modifier.fillMaxWidth().heightIn(min = 44.dp).tap { all = !all }, Alignment.Center) { T(if (few) "${list.size - 3}개 더" else "접기", 14.sp, color = p.home, weight = FontWeight.Medium, lines = 1) }
    }
}

@Composable
private fun PlanRow(s: CalState, d: LocalDate, e: kr.itda.core.Event, next: Boolean) {
    val p = LocalPalette.current; val open = !e.holiday && s.opened(d) == e.id; val gone = s.past(e) && s.prefs.past != kr.itda.core.Past.KEEP
    Column(Modifier.fillMaxWidth().topLine()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).tap(if (open) "접기" else "펼치기") { if (e.holiday) s.edit(e) else s.fold(d, e.id) }.semantics(mergeDescendants = true) { if (!e.holiday) stateDescription = if (open) "펼침" else "접힘" }.graphicsLayer { alpha = if (gone && !open) .6f else 1f }, verticalAlignment = Alignment.CenterVertically) {
            T(if (e.allDay) "종일" else clock(e.start), 15.sp, Modifier.width(52.dp), if (e.holiday) p.sun else p.ink, FontWeight.Medium, 1, tight = true)
            Box(Modifier.padding(end = 13.dp).size(5.dp, 28.dp).clip(RoundedCornerShape(3.dp)).background(if (e.holiday) p.sun else Color(0xFF000000 or e.color.mid)))
            T(e.name, if (open) 18.sp else 16.sp, Modifier.weight(1f), if (e.holiday) p.sun else p.ink, if (open) FontWeight.Bold else FontWeight.SemiBold, if (open) 3 else 1)
            val live = next && s.minute >= e.start
            if (next) ((if (live) e.end else e.start) - s.minute).let { n -> T(kr.itda.core.duration(n) + if (live) " 남음" else " 뒤", 13.sp, Modifier.padding(start = 8.dp), if (n <= 60) p.sun else p.mut, FontWeight.Bold, 1) }
            e.ddayLabel(s.today)?.let { T(it, 13.sp, Modifier.padding(start = 8.dp), p.home, FontWeight.Bold, 1) }
            if (e.steps.isNotEmpty() && !open) T("${e.steps.count { it.done }}/${e.steps.size}", 13.sp, Modifier.padding(start = 8.dp), p.mut, lines = 1)
            if (!e.holiday) { val turn by androidx.compose.animation.core.animateFloatAsState(if (open) 180f else 0f, tween(160), label = "펼침"); Box(Modifier.padding(start = 8.dp).graphicsLayer { rotationZ = turn }) { Icon(Glyph.DOWN, 15.dp, p.mut) } }
        }
        // 이은 링크는 접혀 있든 펼쳤든 일정 바로 밑에서 누른다
        kr.itda.ui.ieum.EventLinks(s, e)
        androidx.compose.animation.AnimatedVisibility(open, enter = androidx.compose.animation.expandVertically(tween(220, easing = Ease)) + fadeIn(tween(180)), exit = androidx.compose.animation.shrinkVertically(tween(180, easing = Ease)) + fadeOut(tween(120))) {
            Column(Modifier.fillMaxWidth().padding(start = 70.dp)) { kr.itda.ui.cal.NoteLine(s, e, Modifier.fillMaxWidth(), 4); kr.itda.ui.cal.EventBody(s, e) }
        }
    }
}

/** 이어 하던 것 하나. 노트, 문서, 이음판이 한 줄에 섞인다 */
private class Doing(val at: Long, val note: kr.ocrnote.data.Note? = null, val ieum: kr.itda.core.Ieum? = null)

/** 최근에 본 노트와 문서와 이음판, 또는 문서만. 누르면 보던 자리에서 열린다 */
@Composable
private fun GoOn(s: CalState, /** 읽던 문서만 */ docs: Boolean, big: Boolean, roomy: Boolean, side: androidx.compose.ui.unit.Dp) {
    val p = LocalPalette.current; val books = LocalBooks.current ?: return; val ie = kr.itda.ui.ieum.LocalIeum.current; val turn = books.model.recentTurn()
    val live = ie?.live.orEmpty()
    val list = remember(books.live, live, turn, s.tab, books.model.editingBook, docs, books.texts) {
        (books.live.filter { it.formId == null && (!docs || it.id in books.texts) }.map { Doing(maxOf(it.updatedAt, books.model.openedAt(it.id)), it) } + live.filter { !docs && it.things.isNotEmpty() }.map { Doing(it.touched, ieum = it) }).sortedByDescending { it.at }.take(8)
    }
    if (list.isEmpty() && !docs) return
    val wide = if (big) 206.dp else if (roomy) 164.dp else 128.dp; val high = if (big) 164.dp else if (roomy) 134.dp else 104.dp
    Column(Modifier.fillMaxWidth().padding(top = 14.dp)) {
        Box(Modifier.padding(horizontal = side)) { Heading(if (docs) "읽던 문서" else "이어 하기") }
        if (list.isEmpty()) T("Viewer에서 연 문서가 여기에 모여요", 14.sp, Modifier.padding(start = side, end = side, bottom = 8.dp), p.mut)
        Row(Modifier.fillMaxWidth().ownSide().padding(horizontal = side, vertical = 2.dp), Arrangement.spacedBy(12.dp)) {
            list.forEach { x -> androidx.compose.runtime.key(x.note?.id ?: x.ieum!!.id) {
                val doc = x.note?.id in books.texts; val k = if (x.ieum != null) 4 else if (doc) 3 else 2; val shape = RoundedCornerShape(14.dp)
                val name = x.note?.let(books::name) ?: x.ieum!!.name
                Column(Modifier.width(wide).tap("이어 하기") { x.note?.let { books.open(kr.itda.core.Tie("", it.id, null, 0, it.displayTitle, doc, 0)) } ?: run { s.tab = 4; ie!!.open(x.ieum!!.id) } }.semantics(mergeDescendants = true) { contentDescription = "$name 이어 하기" }) {
                    Box(Modifier.fillMaxWidth().height(high).clip(shape).border(1.dp, p.ln, shape)) {
                        x.note?.let { LastFace(it, books.model, Modifier.fillMaxSize()) } ?: kr.itda.ui.ieum.Faces(ie!!, x.ieum!!, Modifier.fillMaxSize())
                        T(listOf("노트", "문서", "이음")[k - 2], 12.sp, Modifier.align(Alignment.BottomStart).padding(7.dp).clip(RoundedCornerShape(8.dp)).background(p.tabsB[k]).padding(horizontal = 8.dp, vertical = 2.dp), p.tabs[k], FontWeight.Medium, 1)
                    }
                    T(name, 15.sp, Modifier.padding(top = 8.dp), weight = FontWeight.SemiBold, lines = 1)
                    T(x.note?.let { n -> lastPageOf(books.model, n)?.let { "${it}쪽 ${if (doc) "보는 중" else "쓰는 중"}" }.orEmpty() } ?: ie!!.holds(x.ieum!!), 13.sp, color = p.mut, lines = 1)
                }
            } }
        }
    }
}

/** 그날과 그날 일정에 이은 것, 일정과 이름이 같은 노트. 하나도 없으면 나오지 않는다 */
@Composable
private fun TiedToday(s: CalState, d: LocalDate, big: Boolean, side: androidx.compose.ui.unit.Dp, doors: NoteDoors) {
    val p = LocalPalette.current; val books = LocalBooks.current; val events = s.on(d).filter { !it.holiday }
    val at = (listOf(Target(day = d)) + events.map { Target(it.id) }).map { it to s.ties(it) }.filter { it.second.isNotEmpty() }
    val cards = at.flatMap { it.second }.distinctBy { if (it is kr.itda.core.Tie) Triple(it.noteId, it.pageId, it.area) else it.id }
    val used = cards.mapNotNullTo(HashSet()) { (it as? kr.itda.core.Tie)?.noteId }
    val named = remember(events, books?.live, used) { events.flatMap { e -> val t = kr.itda.core.withoutEmoji(e.name); books?.live.orEmpty().filter { it.formId == null && it.id !in used && t.isNotBlank() && kr.itda.core.withoutEmoji(it.title) == t }.take(2).map { e to it } }.distinctBy { it.second.id } }
    if (cards.isEmpty() && named.isEmpty()) return
    val wide = if (big) 150.dp else 112.dp; val high = if (big) 128.dp else 112.dp
    Column(Modifier.fillMaxWidth().padding(top = 14.dp, start = side, end = side)) {
        Heading(if (d == s.today) "오늘에 이은 것" else "${d.dayOfMonth}일에 이은 것", cards.size + named.size, if (at.isEmpty()) null else "펼쳐 보기") { s.openBoard((at.firstOrNull { it.first.day != null } ?: at.maxBy { it.second.size }).first) }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(if (p.dark) p.s2 else p.desk).ownSide().padding(10.dp), Arrangement.spacedBy(9.dp)) {
            cards.forEach { m -> androidx.compose.runtime.key(m.id) { TieSpot(s, m, Modifier.width(wide)) {
                Column(Modifier.fillMaxWidth().height(high).clip(RoundedCornerShape(13.dp)).background(if (m is Memo) p.slip else p.sf)) {
                    if (m is Memo) HandText(MemoText.preview(m.text), 21.sp, Modifier.padding(10.dp), lines = 4)
                    else { kr.itda.ui.cal.TieCard(m, Modifier.fillMaxWidth().weight(1f)); T(kr.itda.ui.cal.tiedTitle(m), 13.sp, Modifier.padding(horizontal = 10.dp, vertical = 8.dp), weight = FontWeight.Medium, lines = 1) }
                }
            } } }
            named.forEach { (e, n) -> androidx.compose.runtime.key(n.id) { Column(Modifier.width(wide).height(high).clip(RoundedCornerShape(13.dp)).background(p.sf).tap("열기") { doors.openFor(e.id, n.id) }.semantics(mergeDescendants = true) {}) {
                LastFace(n, books!!.model, Modifier.fillMaxWidth().weight(1f)); T(books.name(n), 13.sp, Modifier.padding(horizontal = 10.dp, vertical = 8.dp), weight = FontWeight.Medium, lines = 1)
            } } }
        }
        val from = (at.mapNotNull { s.event(it.first.eventId) } + named.map { it.first }).distinctBy { it.id }.sortedBy { it.start }
        if (from.isNotEmpty()) T(from.joinToString(", ") { (if (it.allDay) "" else clock(it.start) + " ") + it.name }, 13.sp, Modifier.padding(start = 2.dp, top = 7.dp), p.mut, lines = 2)
    }
}

/** 크게 찍힌 날짜와 그 주의 일곱 날 */
@Composable
private fun Head(s: CalState, d: LocalDate, sky: HomeWx?, card: Boolean) {
    val p = LocalPalette.current; val scope = rememberCoroutineScope(); val pull = remember { Animatable(0f) }
    // 다른 날을 골라도 한 주 줄이 오르내리지 않게 높이는 늘 같다
    val wx = sky.takeIf { d == s.today }; val tall = !card && LocalWeather.current.let { it?.on == true && it.spot != null }
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().pointerInput(Unit) {
        // 이 줄을 옆으로 밀면 어제와 내일. 다른 곳은 Home의 쪽이 넘어간다
        var sum = 0f; val most = 40.dp.toPx()
        fun back() { scope.launch { pull.animateTo(0f, tween(220, easing = Ease)) } }
        detectHorizontalDragGestures({ sum = 0f }, { back(); if (abs(sum) > 45.dp.toPx()) s.select(s.home.plusDays(if (sum < 0) 1 else -1)) }, ::back) { c, x ->
            c.consume(); sum += x; val to = (sum / 2).coerceIn(-most, most); scope.launch { pull.snapTo(to) }
        }
    }) { val room = maxWidth
    // 큰 날짜의 오른쪽은 어디를 눌러도 날씨. 근무와 이름표처럼 따로 누르는 것은 이 위에 놓인다
    if (wx?.scene != null) Box(Modifier.align(Alignment.TopEnd).size(room - 97.dp, if (tall) HEAD else SCENE).tap("날씨 자세히") { s.sheet = Sheet.Weather })
    // 근무의 밑선을 풍경의 밑선에 맞춘다. 한 줄이면 남는 높이를 위와 사이에 나누고, 두 줄이면 그만큼 좁힌다
    val foot = tall && s.book.used
    Column(Modifier.fillMaxWidth().height(if (tall) HEAD else if (s.book.used) 106.dp else 72.dp).padding(start = 18.dp, end = 18.dp, top = if (tall && !foot) 12.dp else 0.dp, bottom = if (foot) DROP + 1.dp else 0.dp), if (foot) Arrangement.Top else Arrangement.SpaceEvenly) {
        if (foot) Spacer(Modifier.weight(.6f))
        Row(verticalAlignment = Alignment.CenterVertically) {
            T("${d.dayOfMonth}", 64.sp, Modifier.height(56.dp).wrapContentHeight(unbounded = true).graphicsLayer { translationX = pull.value }, color = if (p.dateColor(d) == p.sun) p.sun else p.ink, weight = FontWeight.Bold, lines = 1, tight = true)
            Column(Modifier.padding(start = 10.dp), Arrangement.spacedBy(5.dp)) { OnScene("${d.monthValue}월", 16.sp, color = p.mut); OnScene("${nameOf(d)}요일", 16.sp, color = p.mut) }
            if (!s.book.used && d != s.today) Today(s, Modifier.padding(start = 14.dp)) }
        if (foot) Spacer(Modifier.weight(.4f))
        if (s.book.used) Row(verticalAlignment = Alignment.CenterVertically) { HomeWork(s, d, Modifier.weight(1f, false).widthIn(max = if (wx?.scene != null) room * .66f else 999.dp)); if (d != s.today) Today(s, Modifier.padding(start = 12.dp)) }
    }
    if (wx != null) SkyLine(s, wx, Modifier.align(Alignment.TopEnd).widthIn(max = room - 18.dp))
    }
    WxAlert(s, Modifier.padding(start = 18.dp, end = 18.dp, bottom = 10.dp))
    if (d == s.today) Arrived(s, Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 10.dp))
    // 다른 날은 그날로 옮겨 가고, 골라진 날을 한 번 더 누르면 하루 카드
    WeekStrip(s, d, { if (it == d) s.card(it) else s.select(it) }, turned = s::select)
}

@Composable
private fun Today(s: CalState, modifier: Modifier) = Box(modifier.heightIn(min = 34.dp).tap { s.select(s.today) }, Alignment.Center) { T("오늘로", 13.sp, color = LocalPalette.current.home, weight = FontWeight.Bold, lines = 1) }

/** 날짜 아래의 짧은 근무. 반투명한 알약에 적고, 길면 두 줄까지 간다. 누르면 근무를 적는 창 */
@Composable
private fun HomeWork(s: CalState, d: LocalDate, modifier: Modifier) { val p = LocalPalette.current; val w = s.work(d) ?: return; val on = s.duty?.takeIf { d == s.today && it.carried }
    val (name, time) = on?.let { it.shift.title + " 중" to "${clock(it.end)}까지" } ?: kr.itda.ui.cal.workShort(w).let { if (it.first.isEmpty()) "근무 적기" to it.second else it }
    Row(modifier.offset(x = (-4).dp).heightIn(min = 32.dp).clip(RoundedCornerShape(17.dp)).background(p.s2.copy(alpha = .8f)).tap("근무 적기") { s.sheet = Sheet.Work(if (on != null) d.minusDays(1) else d) }.semantics(mergeDescendants = true) {}.padding(start = 13.dp, end = 9.dp, top = 5.dp, bottom = 5.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        // 이름이 길어 시각이 들어갈 자리가 없으면 시각을 아랫줄로 내린다
        if (time.isEmpty()) T(name, 13.5.sp, Modifier.weight(1f, false), weight = FontWeight.SemiBold, lines = 2, height = 1.28.em)
        else @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class) androidx.compose.foundation.layout.FlowRow(Modifier.weight(1f, false), Arrangement.spacedBy(6.dp)) { T(name, 13.5.sp, Modifier.alignByBaseline(), weight = FontWeight.SemiBold, lines = 1, height = 1.28.em); T(time, 13.5.sp, Modifier.alignByBaseline(), color = p.mut, lines = 1, height = 1.28.em) }
        Icon(Glyph.RIGHT, 12.dp, p.mut) } }

/** 날짜 줄의 한 쪽은 월요일부터 한 주다 */
internal fun weekPage(d: LocalDate) = ((d.toEpochDay() + 3) / 7).toInt()
internal fun weekMonday(page: Int): LocalDate = LocalDate.ofEpochDay(page * 7L - 3)
/** 넘긴 주에서 고를 날. 이번 주로 돌아오면 오늘, 다른 주는 보던 요일이다 */
internal fun dayOnPage(page: Int, from: LocalDate, today: LocalDate): LocalDate = if (page == weekPage(today)) today else weekMonday(page).plusDays(from.dayOfWeek.value - 1L)

/** 한 번 밀면 한 주만 간다. 넘어가는 중에 되돌려도 [aim](가려던 주)에서 센다 */
private class OneWeek(val pager: androidx.compose.foundation.pager.PagerState, val base: androidx.compose.foundation.gestures.TargetedFlingBehavior, /** 이보다 빠르면 던진 쪽으로 간다 */ val quick: Float) : androidx.compose.foundation.gestures.TargetedFlingBehavior {
    var aim = pager.currentPage
    /** 넘김이 끝까지 갔을 때. 도중에 다시 잡으면 부르지 않는다 */ var done: () -> Unit = {}
    override suspend fun androidx.compose.foundation.gestures.ScrollScope.performFling(initialVelocity: Float, onRemainingDistanceUpdated: (Float) -> Unit): Float {
        val step = (pager.layoutInfo.pageSize + pager.layoutInfo.pageSpacing).toFloat(); fun at() = pager.currentPage + pager.currentPageOffsetFraction
        val to = at().coerceIn(aim - 1f, aim + 1f)
        if (step <= 0f || to == at()) {
            // 넘어가기 시작하자마자 다시 잡을 수 있어 갈 주를 먼저 적는다
            aim = (if (initialVelocity > quick) kotlin.math.ceil(at()) else if (initialVelocity < -quick) kotlin.math.floor(at()) else at()).roundToInt()
            val rest = with(base) { performFling(initialVelocity) { left -> /* 처음에는 0을 알리고 갈 거리는 그다음에 온다 */ if (step > 0f && left != 0f) aim = (at() + left / step).roundToInt(); onRemainingDistanceUpdated(left) } }
            aim = pager.currentPage; done(); return rest
        }
        aim = to.roundToInt(); val far = (to - at()) * step; onRemainingDistanceUpdated(far); var gone = 0f
        androidx.compose.animation.core.animate(0f, far, animationSpec = androidx.compose.animation.core.spring(stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow)) { v, _ -> gone += scrollBy(v - gone) }
        done(); return 0f
    }
}

/** 한 주씩 밀리는 날짜 줄. 주가 바뀔 때와 날짜를 누를 때 짧게 울린다 */
@Composable
internal fun WeekStrip(s: CalState, d: LocalDate, pick: (LocalDate) -> Unit = s::select, tint: Color = LocalPalette.current.home, soft: Color = LocalPalette.current.homeB, side: androidx.compose.ui.unit.Dp = 12.dp, /** 주를 넘겼을 때 */ turned: (LocalDate) -> Unit = pick, /** 날짜 하나를 다루는 법. 없으면 누르기만 한다 */ cell: (@Composable (LocalDate) -> Modifier)? = null) {
    val now by rememberUpdatedState(d); val go by rememberUpdatedState(turned)
    val p = LocalPalette.current; val view = LocalView.current
    // 휴대폰의 터치 진동을 꺼 두면 울리지 않는다
    fun tick() { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
    val pager = rememberPagerState(weekPage(d)) { 7000 }
    val base = androidx.compose.foundation.pager.PagerDefaults.flingBehavior(pager); val quick = with(androidx.compose.ui.platform.LocalDensity.current) { 400.dp.toPx() }; val fling = remember(pager, base) { OneWeek(pager, base, quick) }
    val held by pager.interactionSource.collectIsDraggedAsState()
    /** 손으로 민 것만 울린다 */
    var mine by remember { mutableStateOf(false) }
    if (held) mine = true
    LaunchedEffect(d) { if (weekPage(d) != pager.currentPage && !held) { mine = false; fling.aim = weekPage(d); pager.animateScrollToPage(weekPage(d)) } }
    LaunchedEffect(pager) { snapshotFlow { pager.currentPage }.drop(1).collect { if (mine) tick() } }
    fling.done = { val x = pager.currentPage; if (x != weekPage(now)) go(dayOnPage(x, now, s.today)); mine = false }
    val used = s.book.used
    HorizontalPager(pager, Modifier.keepSide().fillMaxWidth().height(if (used) 94.dp else 74.dp).semantics { contentDescription = "날짜 줄" }, PaddingValues(horizontal = side), pageSpacing = 12.dp, flingBehavior = fling) { page ->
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

/** 지난 날에 다 못 한 할 순서. 있을 때만 할 일 아래에 한 줄로 나오고, 누르면 펼쳐진다 */
@Composable
private fun Left(s: CalState, toTop: () -> Unit) {
    val p = LocalPalette.current; val left = Flow.leftovers(s.events, s.today); if (left.isEmpty()) return; var open by rememberSaveable { mutableStateOf(false) }
    Column {
        Row(Modifier.fillMaxWidth().heightIn(min = 46.dp).tap { open = !open }.semantics(mergeDescendants = true) { }, verticalAlignment = Alignment.CenterVertically) { T("못 끝낸 것 ${left.size}개", 14.sp, Modifier.weight(1f), p.mut, lines = 1); T(if (open) "접기" else "펼치기", 14.sp, color = p.home, weight = FontWeight.Bold, lines = 1) }
        if (open) left.forEach { l ->
            val text = l.event.steps[l.index].text
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).topLine(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(34.dp, 52.dp).tap { s.doneLeft(l) }.semantics { contentDescription = "$text, 했음으로" }, Alignment.CenterStart) { Box(Modifier.size(20.dp).border(1.8.dp, p.mut, RoundedCornerShape(6.dp))) }
                Column(Modifier.weight(1f)) { T(text, 16.sp, weight = FontWeight.Medium, lines = 2); T("${nearDay(l.event.day, s.today)} ${l.event.name}", 12.sp, color = p.mut, lines = 1) }
                Box(Modifier.height(48.dp).tap { s.leftToToday(l); toTop() }.padding(start = 14.dp), Alignment.Center) { T("오늘로", 14.sp, color = p.cal, weight = FontWeight.Bold, lines = 1) }
            }
        }
    }
}

/** 다가오는 일정과 D-day를 한 줄씩. 누르면 그날의 하루 카드가 뜬다 */
@Composable
private fun Coming(s: CalState, modifier: Modifier) {
    val p = LocalPalette.current; val near = upcoming(s.events, s.today); val far = ddays(s.events, s.today).filter { d -> d.day > s.today && near.none { it.event.id == d.id } }.take(3)
    val list = (near.map { it.event to it.until } + far.map { it to null }).sortedBy { it.first.day }
    if (list.isEmpty()) return
    fun short(d: LocalDate, from: LocalDate) = if (d.month == from.month) "${d.dayOfMonth}일" else "${d.monthValue}월 ${d.dayOfMonth}일"
    Column(modifier.padding(top = 14.dp)) {
        Heading("다가오는 일정")
        list.forEach { (e, until) -> Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).topLine().tap("하루 카드 보기") { s.card(e.day) }.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            T(e.ddayLabel(s.today) ?: nearDay(e.day, s.today), 15.sp, Modifier.widthIn(min = 46.dp), if (e.holiday) p.sun else p.home, FontWeight.Bold, 1)
            T(e.name, 16.sp, Modifier.weight(1f), weight = FontWeight.SemiBold, lines = 1)
            val end = until ?: e.lastDay.takeIf { it > e.day }
            T(when { end != null -> "${short(e.day, s.today)}부터 ${short(end, e.day)}까지"; e.allDay -> (if (e.ddayLabel(s.today) != null) "${short(e.day, s.today)} " else "") + if (e.holiday) "쉬는 날" else "종일"; else -> (if (e.ddayLabel(s.today) != null) "${short(e.day, s.today)} " else "") + clock(e.start) }, 13.5.sp, color = p.mut, lines = 1)
        } }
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
internal fun Heading(t: String, count: Int? = null, more: String? = null, onMore: () -> Unit = {}) = Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
    val p = LocalPalette.current
    T(t, 18.sp, weight = FontWeight.Bold, lines = 1); T(count?.toString().orEmpty(), 14.sp, Modifier.padding(start = 7.dp).weight(1f), p.mut, FontWeight.Medium, 1)
    if (more != null) Row(Modifier.height(48.dp).tap(onClick = onMore).padding(start = 8.dp), Arrangement.spacedBy(3.dp), Alignment.CenterVertically) { T(more, 14.sp, color = p.home, weight = FontWeight.Bold, lines = 1); Icon(Glyph.RIGHT, 15.dp, p.home) }
}

/** 노란 한 줄 메모와 붙여 둔 것 두 장 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Memos(s: CalState, d: LocalDate, /** 메모를 넉 장까지 넓게 */ big: Boolean, pen: () -> Unit) {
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
        else if (big && slips.isNotEmpty()) Column(Modifier.padding(top = 8.dp), Arrangement.spacedBy(8.dp)) { slips.take(4).chunked(2).forEach { r -> Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { r.forEach { m -> Box(Modifier.weight(1f).height(80.dp).clip(RoundedCornerShape(14.dp)).background(p.slip).tap { s.sheet = Sheet.MemoEdit(m.id) }.padding(13.dp, 10.dp)) { HandText(MemoText.preview(m.text), 21.sp, lines = 2) } }; if (r.size == 1) Spacer(Modifier.weight(1f)) } }; if (slips.size > 4) more("${slips.size - 4}장 더 보기") }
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
