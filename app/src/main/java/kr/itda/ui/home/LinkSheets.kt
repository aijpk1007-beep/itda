package kr.itda.ui.home

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.UUID
import kr.itda.core.Link
import kr.itda.core.Links
import kr.itda.core.Tie
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.IconTap
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Notice
import kr.itda.ui.cal.Sheet
import kr.itda.ui.cal.Wide
import kr.itda.ui.copyLink
import kr.itda.ui.ieum.Naming
import kr.itda.ui.ieum.tagColors
import kr.itda.ui.openLink
import kr.itda.ui.tap

/** 이름표 고르기. 안 골라도 되고, 고른 것을 다시 누르면 떼어진다 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Tags(s: CalState, x: Link, from: Sheet) = FlowRow(Modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.spacedBy(7.dp), Arrangement.spacedBy(7.dp)) { val p = LocalPalette.current
    s.tags.forEach { t -> val on = x.tag == t; val (b, c) = tagColors(s, t); Box(Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(14.dp)).background(b).border(2.dp, if (on) c else Color.Transparent, RoundedCornerShape(14.dp)).tap { s.setUrl(x.copy(tag = if (on) "" else t)) }.semantics { selected = on }.padding(horizontal = 15.dp), Alignment.Center) { T(t, 15.sp, color = c, weight = if (on) FontWeight.Bold else FontWeight.SemiBold, lines = 1) } }
    Box(Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(14.dp)).border(1.dp, p.ln, RoundedCornerShape(14.dp)).tap { s.sheet = Sheet.LinkTags(from) }.semantics { contentDescription = "이름표 고치기" }.padding(horizontal = 14.dp), Alignment.Center) { Icon(Glyph.PEN, 17.dp, p.mut) } }

@Composable
private fun Line(g: Glyph, t: String, sub: String = "", color: Color = LocalPalette.current.ink, go: () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).tap(onClick = go).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Icon(g, 20.dp, if (color == LocalPalette.current.ink) LocalPalette.current.mut else color); T(t, 16.sp, Modifier.weight(1f), color, FontWeight.Medium, 1); if (sub.isNotEmpty()) T(sub, 13.sp, Modifier.weight(1f, false), LocalPalette.current.mut, lines = 1) }

@Composable
private fun TieLine(s: CalState, x: Link) { val at = s.spotsOf(x); Line(Glyph.CALENDAR, "일정에 잇기", when (at.size) { 0 -> ""; 1 -> s.placeName(at[0]); else -> "${at.size}곳" }) { s.sheet = Sheet.PlaceBook(listOf(Tie.of(x).copy(id = UUID.randomUUID().toString(), order = System.currentTimeMillis()))) } }

/** 방금 담았다 */
@Composable
internal fun LinkKept(s: CalState, x: Link, sheet: Sheet.LinkKept) { val activity = LocalActivity.current
    // 다른 앱에서 공유한 것이면 닫을 때 보던 앱으로 돌아간다. 일정에 잇기로 넘어가면 그대로 있는다
    if (sheet.away) DisposableEffect(Unit) { onDispose { if (s.sheet == null && activity?.isChangingConfigurations == false && !activity.isFinishing) activity.moveTaskToBack(true) } }
    Title("링크에 담았어요"); T(x.name, 15.sp, color = LocalPalette.current.mut, lines = 2)
    Tags(s, x, sheet.copy(away = false)); TieLine(s, x); Wide("닫기", Glyph.OK, true, Modifier.padding(top = 8.dp), true) { s.sheet = null } }

@Composable
internal fun LinkMenu(s: CalState, x: Link, sheet: Sheet) { val p = LocalPalette.current; val c = LocalContext.current
    Title(x.name); T(x.url.substringAfter("://"), 13.5.sp, color = p.mut, lines = 2); Tags(s, x, sheet)
    Line(Glyph.GO, "열기") { s.sheet = null; openLink(c, x.url) }
    Line(Glyph.STAR, if (x.star) "즐겨찾기 풀기" else "즐겨찾기", if (x.star) "" else "Home에도 보여요") { s.setUrl(x.copy(star = !x.star)); s.sheet = null; s.notice = Notice(if (x.star) "즐겨찾기를 풀었어요" else "즐겨찾기에 넣었어요") }
    TieLine(s, x); Line(Glyph.PEN, "제목 고치기") { s.sheet = Sheet.LinkName(x.id) }; Line(Glyph.COPY, "복사") { s.sheet = null; copyLink(c, x.url) }; Line(Glyph.TRASH, "빼기", color = p.sun) { s.dropUrl(x) } }

@Composable
internal fun LinkName(s: CalState, x: Link) { Title("제목 고치기"); T(x.url.substringAfter("://"), 13.5.sp, Modifier.padding(bottom = 10.dp), LocalPalette.current.mut, lines = 1); Naming(x.name, false) { s.setUrl(x.copy(name = it.trim().take(Links.LONG))); s.sheet = null } }

/** 복사한 글을 붙여 담는다 */
@Composable
internal fun LinkNew(s: CalState) { Title("링크 넣기"); T("복사한 글을 그대로 붙이면 제목과 주소를 나눠요", 13.5.sp, Modifier.padding(bottom = 10.dp), LocalPalette.current.mut)
    var bad by remember { mutableStateOf(false) }
    Naming("", true, hint = "링크 붙이기", ok = "담기") { v -> val l = Links.split(v); if (l == null) bad = true else { val had = s.kept(l.second); val x = s.keepUrl(l.first, l.second); s.sheet = if (had == null) Sheet.LinkKept(x.id) else Sheet.LinkMenu(x.id).also { s.notice = Notice("이미 담은 링크예요") } } }
    if (bad) T("주소가 없어요. https://로 시작하는 주소를 붙여 주세요", 14.sp, Modifier.padding(top = 8.dp), LocalPalette.current.sun, FontWeight.Medium) }

/** 이름표 더하기, 고치기, 지우기 */
@Composable
internal fun LinkTags(s: CalState, x: Sheet.LinkTags) { val p = LocalPalette.current; var new by remember { mutableStateOf("") }; var editing by remember { mutableStateOf<String?>(null) }
    val to = when (val f = x.of) { is Sheet.LinkKept -> f.id; is Sheet.LinkMenu -> f.id; else -> null }
    fun add() { s.addTag(new)?.let { t -> new = ""; s.url(to)?.let { s.setUrl(it.copy(tag = t)); s.sheet = x.of } } }
    Title("이름표")
    s.tags.forEach { t -> val (b, c) = tagColors(s, t); val n = s.urls.count { it.tag == t }
        if (editing == t) Box(Modifier.padding(vertical = 6.dp)) { Field(t, "이름표 이름", "바꾸기") { s.renameTag(t, it); editing = null } }
        else Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Box(Modifier.size(14.dp).clip(CircleShape).background(b).border(3.dp, c, CircleShape)); T(t, 16.sp, Modifier.weight(1f), weight = FontWeight.Medium, lines = 1); if (n > 0) T("$n", 14.sp, color = p.mut)
            IconTap(Glyph.PEN, "$t 이름 바꾸기", size = 18.dp, box = 44.dp, color = p.mut) { editing = t }; IconTap(Glyph.CLOSE, "$t 지우기", size = 16.dp, box = 44.dp, color = p.mut) { s.dropTag(t) } } }
    Box(Modifier.padding(top = 10.dp)) { Field(new, "새 이름표", "더하기", { new = it }) { add() } }
    if (x.of != null) Next("돌아가기", Glyph.BACK) { s.sheet = x.of } }

@Composable
private fun Field(first: String, hint: String, ok: String, change: (String) -> Unit = {}, done: (String) -> Unit) { val p = LocalPalette.current; var v by remember(first.isEmpty()) { mutableStateOf(first) }; val f = remember { FocusRequester() }; val edit = ok == "바꾸기"; if (edit) LaunchedEffect(Unit) { f.requestFocus() }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        BasicTextField(v, { v = it.replace("\n", "").take(10); change(v) }, Modifier.weight(1f).focusRequester(f).semantics { contentDescription = hint }, textStyle = TextStyle(p.ink, 16.sp), singleLine = true, cursorBrush = SolidColor(p.home)) { inner -> Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(13.dp)).background(p.s2).padding(horizontal = 14.dp), Alignment.CenterStart) { if (v.isEmpty()) T(hint, 16.sp, color = p.mut, lines = 1); inner() } }
        Act(ok, if (v.isBlank()) p.mut else p.home) { if (v.isNotBlank()) done(v) } } }
