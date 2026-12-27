package kr.itda.ui.ieum

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.itda.core.Thing
import kr.itda.core.ThingKind
import kr.itda.data.TiePrefs
import kr.itda.data.TieWay
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.IconTap
import kr.itda.ui.LocalPalette
import kr.itda.ui.Segments
import kr.itda.ui.T
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Sheet
import kr.itda.ui.home.Help
import kr.itda.ui.home.Next
import kr.itda.ui.home.Sub
import kr.itda.ui.home.Title
import kr.itda.ui.tap

/** 이음을 보이는 탭 */
enum class TieAt(val label: String, val body: String) { CAL("Calendar", "일정 아래"), NOTE("Note", "본문 위"), VIEW("Viewer", "쪽 위") }
fun TiePrefs.way(at: TieAt) = when (at) { TieAt.CAL -> cal; TieAt.NOTE -> note; TieAt.VIEW -> view }
fun TiePrefs.whole(at: TieAt) = when (at) { TieAt.CAL -> calAll; TieAt.NOTE -> noteAll; TieAt.VIEW -> viewAll }
fun TiePrefs.with(at: TieAt, way: TieWay = way(at), all: Boolean = whole(at)) = when (at) { TieAt.CAL -> copy(cal = way, calAll = all); TieAt.NOTE -> copy(note = way, noteAll = all); TieAt.VIEW -> copy(view = way, viewAll = all) }

/** 고르는 창과 설정이 함께 쓴다 */
@Composable
fun ColumnScope.TieChoice(i: IeumState, at: TieAt) {
    val s = i.s; val o = s.prefs.ties; fun set(t: TiePrefs) = s.set(s.prefs.copy(ties = t))
    Segments(listOf(TieWay.MARK to "표시만", TieWay.BODY to at.body, TieWay.SIDE to "옆에", TieWay.OFF to "숨기기"), o.way(at), Modifier.fillMaxWidth(), true) { set(o.with(at, way = it)) }
    Sub("보일 것")
    Segments(if (at == TieAt.CAL) listOf(false to "할 일만", true to "이은 것 모두") else listOf(false to "바로 이은 것", true to "이은 것 모두"), o.whole(at), Modifier.fillMaxWidth(), true) { set(o.with(at, all = it)) }
}
@Composable
fun ColumnScope.TieWaySheet(i: IeumState, at: TieAt) { Title("이음을 어떻게 볼까요"); TieChoice(i, at); Help(when (at) { TieAt.CAL -> "이음판이나 마인드맵에서 일정에 이은 것이 보여요. 옆에는 하루 칸에 모아 보여요."; else -> "보고 있는 쪽을 이음판에 놓았거나 글을 가져갔을 때 보여요. 옆에는 태블릿에서 보여요." }) }

/** 이은 것을 줄로 보인다. 할 일은 여기서 바로 끝낸다 */
@Composable
fun TieBox(i: IeumState, l: Linked, at: TieAt, modifier: Modifier = Modifier, whole: Boolean = false) {
    val p = LocalPalette.current; val s = i.s; val all = whole || s.prefs.ties.whole(at)
    val rows = (if (all) l.all else if (at == TieAt.CAL) l.all.filter { it.kind == ThingKind.TODO } else l.near).filter { it.kind != ThingKind.GROUP && it.kind != ThingKind.INK && !i.lost(it) }; val shape = RoundedCornerShape(14.dp)
    Column(modifier.fillMaxWidth().clip(shape).background(p.sf).border(1.dp, p.tabs[4].copy(alpha = .35f), shape).padding(start = 12.dp, end = 4.dp, bottom = 6.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) { Icon(Glyph.BRANCH, 17.dp, p.tabs[4]); T(l.ieum.name, 14.sp, Modifier.weight(1f).tap("이음 열기") { i.jump(l) }.padding(vertical = 10.dp), p.tabs[4], FontWeight.Bold, 1); IconTap(Glyph.MORE, "이음 보기 고르기", size = 17.dp, box = 40.dp) { s.sheet = Sheet.TieLook(at) } }
        rows.take(8).forEach { TieRow(i, it) }
        if (rows.isEmpty()) T(if (at == TieAt.CAL && !all) "이은 할 일이 없어요" else "아직 이은 것이 없어요", 13.sp, Modifier.padding(bottom = 6.dp), p.mut)
        if (rows.size > 8) T("${rows.size - 8}개 더 있어요", 12.sp, color = p.mut)
        T("이음 열기", 13.sp, Modifier.heightIn(min = 40.dp).tap { i.jump(l) }.padding(vertical = 10.dp), p.tabs[4], FontWeight.Medium)
    }
}
fun IeumState.jump(l: Linked) { s.sheet = null; s.tab = 4; open(l.ieum.id, l.ids) }

@Composable
fun TieRow(i: IeumState, t: Thing) {
    val p = LocalPalette.current; val done = i.done(t)
    Row(Modifier.fillMaxWidth().heightIn(min = 42.dp), verticalAlignment = Alignment.CenterVertically) {
        val g = glyph(t, done) ?: Glyph.TEXT
        if (t.kind == ThingKind.TODO) IconTap(g, i.title(t) + if (done) " 완료 취소" else " 완료", size = 20.dp, box = 38.dp, color = if (done) p.cal else p.mut) { i.check(t) } else Box(Modifier.size(38.dp), Alignment.Center) { Icon(g, 17.dp, tint(t)) }
        Column(Modifier.weight(1f).tap { i.goTo(t) }.padding(vertical = 5.dp)) { T(i.title(t).ifBlank { "이름 없음" }, 14.sp, color = if (done) p.mut else p.ink, lines = 2, strike = done); i.sub(t).takeIf { it.isNotEmpty() && t.kind != ThingKind.TODO }?.let { T(it, 12.sp, color = p.mut, lines = 1) } }
    }
}

/** 표시만 할 때의 작은 단추 */
@Composable
fun TieMark(i: IeumState, l: List<Linked>, modifier: Modifier = Modifier, open: () -> Unit) {
    val p = LocalPalette.current; if (l.isEmpty()) return
    Row(modifier.heightIn(min = 36.dp).clip(RoundedCornerShape(11.dp)).background(p.tabsB[4]).tap(onClick = open).semantics(mergeDescendants = true) { contentDescription = "이음 " + l.joinToString(", ") { it.ieum.name } }.padding(horizontal = 10.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) { Icon(Glyph.BRANCH, 16.dp, p.tabs[4]); T(if (l.size == 1) i.brief(l[0].ieum.name, 10) else "${l.size}", 13.sp, color = p.tabs[4], weight = FontWeight.Bold, lines = 1) }
}

/** 노트와 문서 위에 뜨는 이음. 표시만, 쪽 위, 옆에 가운데 고른 대로다 */
@Composable
fun PageTies(i: IeumState, note: String, page: String?, at: TieAt, wide: Boolean, modifier: Modifier = Modifier) {
    val l = i.ofPage(note, page)
    val way = i.s.prefs.ties.way(at); if (l.isEmpty() || way == TieWay.OFF) return; val p = LocalPalette.current
    if (way == TieWay.MARK || i.folded || way == TieWay.SIDE && (!wide || at == TieAt.NOTE)) TieMark(i, l, modifier.shadow(4.dp, RoundedCornerShape(11.dp))) { if (way == TieWay.MARK || !wide || at == TieAt.NOTE) i.s.sheet = Sheet.TieSee(at, note, page) else i.folded = false }
    else Column(modifier.widthIn(max = if (way == TieWay.SIDE) 290.dp else 380.dp).shadow(8.dp, RoundedCornerShape(16.dp)).background(p.bg).padding(6.dp), Arrangement.spacedBy(6.dp)) {
        l.take(if (way == TieWay.SIDE) 3 else 1).forEach { TieBox(i, it, at) }
        Row(Modifier.fillMaxWidth(), Arrangement.End) { Quiet("접기") { i.folded = true } }
    }
}
@Composable
fun ColumnScope.TieSeeSheet(i: IeumState, x: Sheet.TieSee) { Title("이음"); (if (x.at == TieAt.CAL) i.ofEvent(x.id) else i.ofPage(x.id, x.page)).forEach { TieBox(i, it, x.at, Modifier.padding(bottom = 10.dp)) } }

/** 보던 쪽이나 일정을 어느 이음에 넣을지 고른다 */
@Composable
fun ColumnScope.IntoSheet(i: IeumState, l: List<Thing>) {
    val p = LocalPalette.current
    Title("어느 이음에 넣을까요")
    Next("새 이음", Glyph.ADD) { val x = i.make(l.firstOrNull()?.let { t -> i.brief(t.from.ifBlank { i.title(t) }, 20) }?.ifBlank { null }); i.into(x.id, l, true) }
    i.live.forEach { x -> Row(Modifier.fillMaxWidth().heightIn(min = 62.dp).tap { i.s.sheet = null; i.into(x.id, l) }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Thumb(i, x, Modifier.size(64.dp, 46.dp).clip(RoundedCornerShape(9.dp))); Column(Modifier.weight(1f)) { T(x.name, 15.sp, weight = FontWeight.Medium, lines = 1); T(i.when_(x), 12.sp, color = p.mut, lines = 1) }
    } }
    Next("나중에 고르기. 모은 것에 넣기", Glyph.TRAY) { i.s.sheet = null; i.gather(l) }
}

/** 일정 아래의 이음 */
@Composable
fun EventBoxes(s: CalState, event: String) {
    val i = LocalIeum.current ?: return; val way = s.prefs.ties.cal; if (way == TieWay.OFF || way == TieWay.SIDE) return; val l = i.ofEvent(event); if (l.isEmpty()) return
    if (way == TieWay.MARK) TieMark(i, l, Modifier.padding(top = 6.dp)) { s.sheet = Sheet.TieSee(TieAt.CAL, event) } else Column(Modifier.padding(top = 8.dp), Arrangement.spacedBy(8.dp)) { l.forEach { TieBox(i, it, TieAt.CAL) } }
}
/** 하루 칸에 모아 보는 이음 */
@Composable
fun DayBoxes(s: CalState, d: java.time.LocalDate) {
    // 날짜 카드에 이은 것은 언제나, 일정에 이은 것은 옆에 보기일 때 보인다
    val i = LocalIeum.current ?: return; if (s.prefs.ties.cal == TieWay.OFF) return; val days = i.ofDate(d); val l = if (s.prefs.ties.cal == TieWay.SIDE) s.on(d).flatMap { i.ofEvent(it.id) } else emptyList(); if (l.isEmpty() && days.isEmpty()) return
    Column(Modifier.padding(top = 10.dp), Arrangement.spacedBy(8.dp)) { days.forEach { TieBox(i, it, TieAt.CAL, whole = true) }; l.forEach { TieBox(i, it, TieAt.CAL) } }
}
/** Home에서 하던 이음으로 바로 간다 */
@Composable
fun LastIeum(s: CalState) {
    val i = LocalIeum.current ?: return; val x = i.live.maxByOrNull { it.touched } ?: return; val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(min = 60.dp).clip(RoundedCornerShape(16.dp)).background(p.tieB).tap("하던 이음 열기") { s.tab = 4; i.open(x.id) }.padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Thumb(i, x, Modifier.size(62.dp, 44.dp).clip(RoundedCornerShape(9.dp))); Column(Modifier.weight(1f)) { T(x.name, 15.sp, weight = FontWeight.Bold, lines = 1); T(i.when_(x), 12.sp, color = p.mut, lines = 1) }; Icon(Glyph.RIGHT, 16.dp, p.tie)
    }
}

/** 노트 옆줄에 보이는 이음 */
@Composable
fun SideBoxes(s: CalState, note: String, page: String?) {
    val i = LocalIeum.current ?: return; if (s.prefs.ties.note != TieWay.SIDE) return; val l = i.ofPage(note, page); if (l.isEmpty()) return
    Column(Modifier.padding(vertical = 8.dp), Arrangement.spacedBy(8.dp)) { l.take(3).forEach { TieBox(i, it, TieAt.NOTE) } }
}
