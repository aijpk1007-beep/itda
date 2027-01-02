package kr.itda.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.YearMonth
import kr.itda.core.Event
import kr.itda.core.MemoGuess
import kr.itda.core.Place
import kr.itda.core.Tie
import kr.itda.core.clock
import kr.itda.core.nearDay
import kr.itda.core.nextToday
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.LocalPalette
import kr.itda.ui.Segments
import kr.itda.ui.T
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.LocalBooks
import kr.itda.ui.cal.Sheet
import kr.itda.ui.cal.Target
import kr.itda.ui.cal.TieCard
import kr.itda.ui.cal.Wide
import kr.itda.ui.cal.tie
import kr.itda.ui.cal.tiedTitle
import kr.itda.ui.tap
import kr.ocrnote.data.Note
import kr.ocrnote.ui.note.NoteFace
import kr.ocrnote.ui.note.Material
import kr.ocrnote.ui.note.displayTitle
import kr.ocrnote.ui.note.material
import kr.ocrnote.ui.note.pages

/** 이을 곳. 일정이나 날이거나, 문서나 노트의 자리다 */
internal sealed interface Goal
internal data class At(val t: Target) : Goal
internal data class On(val p: Place) : Goal

private enum class Tab(val label: String) { EVENT("일정"), DAY("날짜"), BOOK("문서, 노트") }

/** 무엇을, 어디에, 확인. 마지막에 눌러야 이어진다 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TieSteps(s: CalState, x: Sheet.PlaceBook) {
    val p = LocalPalette.current
    val move = x.options.singleOrNull()?.takeIf { o -> s.links.any { it.id == o.id } }
    var what by remember { mutableStateOf(x.options.singleOrNull()?.takeIf { x.cut == null || x.to != null } ?: x.options.firstOrNull().takeIf { x.to != null }) }
    var where by remember { mutableStateOf<Goal?>(x.to?.let(::At)) }
    var step by remember { mutableIntStateOf(if (what == null) 1 else if (where == null) 2 else 3) }
    var tab by remember { mutableStateOf(if (what?.memoId != null || move?.to != null) Tab.BOOK else if (move?.day != null) Tab.DAY else Tab.EVENT) }
    fun goal(g: Goal) { where = g; step = 3 }

    Steps(listOf("무엇을" to what?.let { what(it) }, "어디에" to where?.let { goalName(s, it) }, "확인" to null), step) { step = it }
    when (step) {
        1 -> {
            Title("무엇을 이을까요")
            x.options.forEach { o -> Pick(what(o), if (o.pageId == null) "노트 한 권" else tiedTitle(o), { TieCard(o, Modifier.size(74.dp, 58.dp)) }) { what = o; step = if (where == null) 2 else 3 } }
            x.cut?.let { cut -> Pick("한 부분 고르기", "쪽에서 이을 부분을 둘러요", { Box(Modifier.size(74.dp, 58.dp).border(2.dp, p.cal, RoundedCornerShape(8.dp)), Alignment.Center) { Icon(Glyph.CUT, 22.dp, p.cal) } }) { s.sheet = null; cut() } }
            Together(s, x.options)
        }
        2 -> what?.let { m ->
            Title(if (move != null) "어디로 옮길까요" else "어디에 이을까요")
            Segments((if (m.memoId != null) listOf(Tab.BOOK) else if (m.linkId != null) listOf(Tab.EVENT, Tab.DAY) else Tab.entries).map { it to it.label }, tab, Modifier.fillMaxWidth(), true) { tab = it }
            when (tab) {
                Tab.EVENT -> Events(s, m) { goal(At(Target(it.id))) }
                Tab.DAY -> Days(s, m) { goal(At(Target(day = it))) }
                Tab.BOOK -> Shelf(except = m.noteId.takeIf { m.pageId == null }) { goal(On(it.tie().place)) }
            }
            if (move == null) Together(s, listOf(m))
        }
        else -> { val m = what ?: return; val g = where ?: return
            Title(if (move != null) "이리로 옮길까요" else "이렇게 이을까요")
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Side(Modifier.weight(1f), what(m), tiedTitle(m)) { TieCard(m, Modifier.fillMaxWidth().aspectRatio(1.15f)) }
                Box(Modifier.size(40.dp), Alignment.Center) { Icon(Glyph.TIE, 26.dp, p.cal) }
                Side(Modifier.weight(1f), goalName(s, g), goalMore(s, g)) { GoalPicture(s, g, Modifier.fillMaxWidth().aspectRatio(1.15f)) }
            }
            Wide(if (move != null) "옮기기" else "잇기", Glyph.TIE, true, Modifier.padding(top = 6.dp), true) { when (g) { is At -> if (move != null) s.shift(m, g.t) else s.tie(m, g.t); is On -> if (move != null) s.shift(m, g.p) else s.tie(m, g.p) } }
        }
    }
}

/** 이음판으로 가는 길 */
@Composable
private fun Together(s: CalState, l: List<Tie>) { if (kr.itda.ui.ieum.LocalIeum.current != null && l.none { it.photo || it.linkId != null }) Next("이음판에 놓기", Glyph.BRANCH) { s.sheet = Sheet.Into(l.take(1).map { m -> m.memoId?.let { kr.itda.core.Thing.of(kr.itda.core.ThingKind.MEMO, it, m.name) } ?: kr.itda.core.Thing.page(m.place) }) } }

private fun what(m: Tie) = when { m.memoId != null -> "메모"; m.photo -> "사진"; m.linkId != null -> "링크"; m.area != null -> "고른 부분"; m.pageId != null -> "이 쪽"; m.textbook -> "문서 전체"; else -> "노트 전체" }
private fun goalName(s: CalState, g: Goal) = when (g) { is At -> s.event(g.t.eventId)?.name ?: s.nameOf(g.t.eventId) ?: g.t.day?.let { nearDay(it, s.today) }.orEmpty(); is On -> g.p.name }
private fun goalMore(s: CalState, g: Goal) = when (g) {
    is At -> s.event(g.t.eventId)?.let { "${nearDay(it.day, s.today)} ${if (it.allDay) "종일" else clock(it.start)}" } ?: if (g.t.day != null) "날짜에 이음" else ""
    is On -> if (g.p.pageId == null) "노트 전체" else "${g.p.page + 1}쪽"
}

/** 이을 곳의 작은 그림. 일정은 때, 날은 날짜, 문서와 노트는 그 쪽이다 */
@Composable
internal fun GoalPicture(s: CalState, g: Goal, modifier: Modifier) {
    val p = LocalPalette.current
    if (g is On) return TieCard(g.p.tie(), modifier)
    val t = (g as At).t; val e = s.event(t.eventId)
    Box(modifier.clip(RoundedCornerShape(8.dp)).background(p.calB), Alignment.Center) {
        T(e?.let { if (it.allDay) "종일" else clock(it.start) } ?: t.day?.let { "${it.monthValue}/${it.dayOfMonth}" } ?: "할 일", 16.sp, color = p.cal, weight = FontWeight.Bold, lines = 1)
    }
}

@Composable
private fun Side(modifier: Modifier, t: String, more: String, picture: @Composable () -> Unit) {
    val p = LocalPalette.current
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(p.sf).border(1.dp, p.ln, RoundedCornerShape(16.dp)).padding(10.dp)) { picture(); T(t, 15.sp, Modifier.padding(top = 8.dp), weight = FontWeight.Bold, lines = 1); T(more, 12.sp, color = p.mut, lines = 1) }
}

/** 위의 세 칸. 지나온 칸을 누르면 돌아가 고친다 */
@Composable
private fun Steps(l: List<Pair<String, String?>>, now: Int, go: (Int) -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), Arrangement.spacedBy(6.dp)) {
        l.forEachIndexed { i, (t, v) ->
            val on = i + 1 == now; val c = if (on) p.cal else p.s2
            Column(Modifier.weight(1f).heightIn(min = 50.dp).then(if (i + 1 < now) Modifier.tap("$t 고치기") { go(i + 1) } else Modifier).drawBehind { drawLine(c, Offset.Zero, Offset(size.width, 0f), 4.dp.toPx() * 2) }.padding(top = 9.dp).semantics { selected = on }) {
                T(t, 14.sp, color = if (on) p.ink else p.mut, weight = FontWeight.Bold, lines = 1); T(v.orEmpty(), 12.sp, color = p.mut, lines = 1)
            }
        }
    }
}

@Composable
internal fun Pick(t: String, more: String, picture: @Composable () -> Unit, trail: Glyph = Glyph.RIGHT, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().heightIn(min = 70.dp).topLine().tap(onClick = onClick).padding(vertical = 6.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        picture(); Column(Modifier.weight(1f)) { T(t, 16.sp, weight = FontWeight.Medium, lines = 1); if (more.isNotEmpty()) T(more, 12.sp, color = p.mut, lines = 1) }; Icon(trail, 18.dp, p.mut)
    }
}
@Composable
internal fun Modifier.topLine(): Modifier { val c = LocalPalette.current.ln; return drawBehind { drawLine(c, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) } }

@Composable
private fun Events(s: CalState, m: Tie, pick: (Event) -> Unit) {
    val p = LocalPalette.current; var all by remember { mutableStateOf(false) }
    val guess = remember(m.id) { MemoGuess.of(m.title, s.events, s.today, s.minute) }
    val picks = buildList<Pair<Event, String>> {
        fun put(e: Event?, why: String) { if (e != null && none { it.first.id == e.id }) add(e to why) }
        put(s.event(s.watching?.takeIf { it.second == m.noteId }?.first), "보고 있는 일정")
        s.links.filter { it.eventId != null && it.noteId != m.noteId }.maxByOrNull { it.order }?.let { put(s.event(it.eventId)?.takeIf { e -> e.lastDay >= s.today }, "최근에 이은 곳") }
        nextToday(s.events, s.today, s.minute)?.let { put(it, if (it.start <= s.minute) "지금" else "다음") }
        guess.events.forEach { put(it, if (guess.day != null) "적힌 날짜" else "이름이 비슷함") }
        s.on(s.today).filter { !it.holiday && !s.past(it) }.forEach { put(it, "오늘") }
        s.events.filter { it.day > s.today }.sortedWith(compareBy({ it.day }, { it.start })).take(3).forEach { put(it, "다가오는 일정") }
    }
    val shown = if (all) s.events.filter { it.lastDay >= s.today.minusDays(7) }.sortedWith(compareBy({ it.day }, { it.start })).take(60).map { it to "" } else picks.take(6)
    shown.forEach { (e, why) ->
        Row(Modifier.fillMaxWidth().heightIn(min = 62.dp).topLine().tap { pick(e) }, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            DateMark(e.day, s.today)
            Column(Modifier.weight(1f)) { T(e.name, 16.sp, weight = FontWeight.Medium, lines = 1); T(listOf(if (e.allDay) "종일" else clock(e.start), why).filter { it.isNotEmpty() }.joinToString(", "), 12.sp, color = p.mut, lines = 1) }
            if (s.tied(m, Target(e.id))) T("이어짐", 13.sp, color = p.mut)
        }
    }
    if (!all) Next("다른 일정 모두 보기", Glyph.DOWN) { all = true }
    Next("새 일정 만들어서 잇기", Glyph.ADD) { s.eventFrom(m) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Days(s: CalState, m: Tie, pick: (java.time.LocalDate) -> Unit) {
    var month by remember { mutableStateOf(YearMonth.from(s.today)) }
    FlowRow(Modifier.padding(vertical = 10.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) { listOf(s.today, s.today.plusDays(1)).forEach { d -> Choice(nearDay(d, s.today), on = s.tied(m, Target(day = d))) { pick(d) } } }
    MonthPick(s, month, { month = it }, pick)
}

/** 문서와 노트에서 한 쪽을 고른다 */
@Composable
internal fun Shelf(except: String? = null, whole: Boolean = true, pick: (Material) -> Unit) {
    val p = LocalPalette.current; val books = LocalBooks.current ?: return
    var book by remember { mutableStateOf<Note?>(null) }; var all by remember { mutableStateOf(false) }
    val b = book
    if (b == null) {
        val live = books.live.filter { it.id != except }
        if (live.isEmpty()) return Help("아직 노트나 문서가 없어요.")
        (if (all) live else live.take(8)).forEach { n -> Pick(books.name(n), if (n.id in books.texts) "문서" else "노트", { NoteFace(books.model, n, n.id in books.texts, Modifier.size(38.dp, 50.dp)) }) { book = n } }
        if (!all && live.size > 8) Next("${live.size}권 모두 보기", Glyph.DOWN) { all = true }
        return
    }
    PagePick(b, whole, { book = null }, null, pick)
}

@Composable
internal fun PagePick(b: Note, whole: Boolean, back: () -> Unit, /** 누르는 것 말고 다른 손짓도 받을 때 */ hand: (@Composable (Material) -> Modifier)? = null, pick: (Material) -> Unit) {
    val p = LocalPalette.current; val books = LocalBooks.current ?: return; val text = b.id in books.texts
    val pages by produceState<List<Material>?>(null, b.id) { value = books.model.pages(b.id, text) }
    val seen by produceState<Material?>(null, b.id) { value = books.model.material(b.id, true) }
    var most by remember(b.id) { mutableIntStateOf(12) }
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Box(Modifier.height(44.dp).tap(onClick = back).semantics { contentDescription = "다른 문서나 노트 고르기" }.padding(end = 8.dp), Alignment.Center) { Icon(Glyph.LEFT, 18.dp, p.mut) }
        T(books.name(b), 15.sp, Modifier.weight(1f), weight = FontWeight.Bold, lines = 1)
        if (whole && !text) Choice("노트 전체") { pick(Material(b.id, null, 0, b.displayTitle, false)) }
    }
    val l = pages ?: return
    // 보던 쪽이 먼저 보이게 그 앞쪽부터 편다
    val from = remember(l, seen) { (seen?.page ?: 0).let { if (l.size > 12) (it - 1).coerceIn(0, l.size - 1) else 0 } }
    var start by remember(from) { mutableIntStateOf(from) }
    if (start > 0) Next("앞쪽 ${start}쪽 보기", Glyph.UP) { most += start; start = 0 }
    l.drop(start).take(most).chunked(3).forEach { row ->
        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), Arrangement.spacedBy(10.dp)) {
            row.forEach { m -> Column(Modifier.weight(1f).then(hand?.invoke(m) ?: Modifier.tap("${m.page + 1}쪽 고르기") { pick(m) }).semantics { contentDescription = "${m.page + 1}쪽 고르기" }, horizontalAlignment = Alignment.CenterHorizontally) { TieCard(m.tie(), Modifier.fillMaxWidth().aspectRatio(.86f)); T("${m.page + 1}쪽", 13.sp, color = if (m.page == seen?.page) p.cal else p.mut, weight = if (m.page == seen?.page) FontWeight.Bold else FontWeight.Normal, align = TextAlign.Center) } }
            repeat(3 - row.size) { Box(Modifier.weight(1f)) }
        }
    }
    if (start + most < l.size) Next("뒤쪽 ${l.size - start - most}쪽 더 보기", Glyph.DOWN) { most += 30 }
}

// ---- 고리: 한 자료를 여러 곳에

/** 고리를 눌렀을 때. 이은 자료와 그것을 쓰는 곳들이다 */
@Composable
internal fun KnotSheet(s: CalState, x: Sheet.Knot) {
    val p = LocalPalette.current; val books = LocalBooks.current
    val hub = x.hub; val m = s.memo(hub.memoId); val spots = s.spots(hub); val here = spots.firstOrNull { it.id == x.here }
    Title(if (m != null) "이은 메모" else if (hub.photo) "이은 사진" else if (hub.linkId != null) "이은 링크" else "이은 자료")
    if (m != null) MemoBox(s, m)
    else TieCard(hub, Modifier.fillMaxWidth().height(150.dp))
    if (m == null) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        T(tiedTitle(hub), 15.sp, Modifier.weight(1f), weight = FontWeight.Medium, lines = 1)
        if (here != null) Act(if (hub.textbook) "문서에서 열기" else if (hub.photo) "크게 보기" else if (hub.linkId != null) "링크 열기" else "노트에서 고치기") { s.sheet = null; books?.open?.invoke(hub) }
    }
    if (spots.isEmpty()) Help("이은 곳이 없어요.")
    else Sub("${if (m != null) "이 메모를" else "이것을"} 쓰는 곳 ${spots.size}")
    spots.forEach { t ->
        val g = t.to?.let(::On) ?: At(Target(t.eventId, t.day)); val now = t.id == x.here
        Pick(goalName(s, g), if (now) "지금 보는 곳" else goalMore(s, g), { GoalPicture(s, g, Modifier.size(66.dp, 50.dp)) }) { if (now) s.sheet = null else s.goTo(t) }
    }
    Next("한 곳 더 잇기", Glyph.ADD) { s.sheet = if (m != null) Sheet.Place(m.id, true) else Sheet.PlaceBook(listOf(hub.copy(id = java.util.UUID.randomUUID().toString(), eventId = null, day = null, to = null, order = System.currentTimeMillis()))) }
    if (here != null) Next(if (spots.size > 1) "여기서만 이음 풀기" else "이음 풀기", Glyph.CLOSE) { s.sheet = null; s.untieAt(here) }
    if (m != null) Next("메모 지우기", Glyph.TRASH) { s.dropMemo(m) }
    else if (spots.size > 1 || here == null && spots.isNotEmpty()) Next("이음 모두 풀기", Glyph.TRASH) { s.sheet = null; s.untieAll(hub) }
}

/** 이 문서나 노트의 이음 목록 */
@Composable
internal fun KnotList(s: CalState, x: Sheet.Knots) {
    val p = LocalPalette.current; var shared by remember { mutableStateOf(false) }
    val all = s.knots(x.noteId); val many = all.filter { it.count > 1 }
    Title("이 ${if (x.textbook) "문서" else "노트"}의 이음")
    if (many.isNotEmpty()) Choice("다른 곳과 같이 쓰는 것만", on = shared) { shared = !shared }
    val l = if (shared) many else all
    if (l.isEmpty()) Help("아직 이은 것이 없어요.")
    Column(Modifier.padding(top = 10.dp)) { l.forEach { k ->
        val from = k.here?.to ?: k.hub.place
        Row(Modifier.fillMaxWidth().heightIn(min = 70.dp).topLine().tap { s.sheet = Sheet.Knot(k.hub, k.here?.id, from) }.padding(vertical = 6.dp).semantics(mergeDescendants = true) { contentDescription = "${k.count}곳에 이음" }, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            TieCard(if (k.here == null) k.hub else k.hub, Modifier.size(74.dp, 56.dp))
            Column(Modifier.weight(1f)) {
                T(if (k.here == null) (if (k.hub.pageId == null) "노트 전체" else "${k.page + 1}쪽" + if (k.area != null) " 일부" else "") else tiedTitle(k.hub), 15.sp, weight = FontWeight.Medium, lines = 1)
                T(if (k.here == null) s.mates(k.hub).joinToString(", ") { s.placeName(it) } else "${k.page + 1}쪽에 이음", 12.sp, color = p.mut, lines = 1)
            }
            Row(Modifier, Arrangement.spacedBy(3.dp), Alignment.CenterVertically) { Icon(Glyph.TIE, 16.dp, p.cal); T("${k.count}", 14.sp, color = p.cal, weight = FontWeight.Bold) }
        }
    } }
}

/** 받침에 맞춰 '로'나 '으로'를 붙인다 */
internal fun toward(t: String): String { val k = t.lastOrNull()?.takeIf { it in '가'..'힣' }?.let { (it - '가') % 28 } ?: 0; return t + if (k == 0 || k == 8) "로" else "으로" }
