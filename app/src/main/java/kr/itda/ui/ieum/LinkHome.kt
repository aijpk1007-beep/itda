package kr.itda.ui.ieum

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.itda.core.Event
import kr.itda.core.Find
import kr.itda.core.Link
import kr.itda.core.Links
import kr.itda.core.Tie
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.IconTap
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Sheet
import kr.itda.ui.cal.Target
import kr.itda.ui.home.Heading
import kr.itda.ui.home.Top
import kr.itda.ui.openLink
import kr.itda.ui.tap

/** 이름표의 바탕색과 글자색. 차례대로 돌아가며 쓴다 */
private val TINTS = listOf(0xFFDFE9FB to 0xFF3059A6, 0xFFFDE6D8 to 0xFFA8481C, 0xFFECE3F8 to 0xFF6A4A96, 0xFFDFF0E4 to 0xFF2C6E51, 0xFFFBECC8 to 0xFF7A5A0C, 0xFFD8EFF1 to 0xFF1E6470, 0xFFFBE0EA to 0xFF9A3459, 0xFFE9EAD2 to 0xFF5D621C)
@Composable
internal fun tagColors(s: CalState, tag: String): Pair<Color, Color> { val p = LocalPalette.current; val n = s.tags.indexOf(tag); val (b, c) = if (tag.isEmpty() || n < 0) 0xFFE6EAEE to 0xFF4A5561 else TINTS[n % TINTS.size]
    return if (p.dark) lerp(p.bg, Color(c), .42f) to Color(b) else Color(b) to Color(c) }

/** 제목의 첫 글자가 적힌 네모 */
@Composable
internal fun LinkTile(s: CalState, x: Link, size: Dp) { val (b, c) = tagColors(s, x.tag); Box(Modifier.size(size).clip(RoundedCornerShape(size * .29f)).background(b), Alignment.Center) { T(x.first, (size.value * .42f).sp, color = c, weight = FontWeight.Bold, lines = 1) } }

/** 링크 한 줄. 누르면 브라우저에서 열린다 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LinkRow(s: CalState, x: Link, modifier: Modifier = Modifier) { val p = LocalPalette.current; val c = LocalContext.current; val day = ago(x.made, s.today); val ink = tagColors(s, x.tag).second
    Row(modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).combinedClickable(remember { MutableInteractionSource() }, null, onClickLabel = "열기", onLongClickLabel = "더 보기", onLongClick = { s.sheet = Sheet.LinkMenu(x.id) }) { openLink(c, x.url) }.semantics(mergeDescendants = true) { contentDescription = listOf(x.name, x.tag, x.host, if (x.star) "즐겨찾기" else "").filter { it.isNotEmpty() }.joinToString(", ") }.padding(vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            LinkTile(s, x, 44.dp); Column(Modifier.weight(1f)) { T(x.name, 15.5.sp, weight = FontWeight.Bold, lines = 1)
                Row(Modifier, Arrangement.spacedBy(5.dp), Alignment.CenterVertically) { if (x.tag.isNotEmpty()) T(x.tag, 13.sp, color = ink, weight = FontWeight.SemiBold, lines = 1); T((if (x.tag.isNotEmpty()) "· " else "") + "${x.host} · $day", 13.sp, Modifier.weight(1f), p.mut, lines = 1) } }
            if (x.star) Icon(Glyph.STAR, 17.dp, p.of()) }
        IconTap(Glyph.MORE, "${x.name} 더 보기", size = 18.dp, box = 44.dp, color = p.mut) { s.sheet = Sheet.LinkMenu(x.id) } } }
private fun kr.itda.ui.Palette.of() = if (dark) Color(0xFFE8B54A) else Color(0xFFC58A16)

/** 이음 첫 화면의 링크. 네 개만 보이고 나머지는 모두 보기에 있다 */
@Composable
internal fun LinksPart(i: IeumState, first: Boolean) { val s = i.s; val l = s.urls; val p = LocalPalette.current
    if (l.isEmpty()) return
    Head("링크", "${l.size}", first) { i.linking = true }
    remember(l) { Links.sorted(l).take(4) }.forEach { x -> key(x.id) { Box(Modifier.fillMaxWidth().height(1.dp).background(p.ln)); LinkRow(s, x) } } }

/** 링크 모음 */
@Composable
internal fun LinksScreen(i: IeumState) { val s = i.s; val p = LocalPalette.current; var word by rememberSaveable { mutableStateOf("") }; var tag by rememberSaveable { mutableStateOf<String?>(null) }; val star = "*"
    BackHandler { i.linking = false }
    val tags = s.tags; val now = tag?.takeIf { it == star || it in tags }
    val l = remember(s.urls, word, now) { Links.sorted(s.urls).filter { x -> (now == null || if (now == star) x.star else x.tag == now) && (word.isBlank() || Find.hits(word.trim(), x.name, x.url, x.tag)) } }
    BoxWithConstraints(Modifier.fillMaxSize(), Alignment.TopCenter) { val wide = maxWidth >= 600.dp; Column(Modifier.widthIn(max = 1100.dp).fillMaxSize().padding(horizontal = if (wide) 24.dp else 16.dp)) {
        Top("링크", { i.linking = false }) { IconTap(Glyph.ADD, "링크 넣기", size = 24.dp, box = 46.dp, color = p.tabs[4]) { s.sheet = Sheet.LinkNew } }
        Row(Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(15.dp)).background(p.s2).padding(start = 14.dp, end = 4.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) { Icon(Glyph.FIND, 18.dp, p.mut)
            BasicTextField(word, { word = it.replace("\n", " ").take(60) }, Modifier.weight(1f).semantics { contentDescription = "링크 찾기" }, textStyle = TextStyle(p.ink, 16.sp), singleLine = true, cursorBrush = SolidColor(p.tabs[4])) { inner -> Box { if (word.isEmpty()) T("제목, 주소, 이름표", 16.sp, color = p.mut, lines = 1); inner() } }
            if (word.isNotEmpty()) IconTap(Glyph.CLOSE, "찾을 말 지우기", size = 16.dp, box = 44.dp, color = p.mut) { word = "" } }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 10.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
            (listOf<Pair<String?, String>>(null to "모두", star to "즐겨찾기") + tags.map { it to it }).forEach { (k, t) -> val on = k == now; Box(Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(14.dp)).background(if (on) p.tabs[4] else p.s2).tap { tag = k }.semantics { selected = on }.padding(horizontal = 15.dp), Alignment.Center) { T(t, 15.sp, color = if (on) p.onAccent else p.ink, weight = if (on) FontWeight.Bold else FontWeight.Medium, lines = 1) } }
            IconTap(Glyph.PEN, "이름표 고치기", size = 18.dp, box = 44.dp, color = p.mut) { s.sheet = Sheet.LinkTags() } }
        if (l.isEmpty()) T(if (s.urls.isEmpty()) "브라우저에서 공유를 누르고 it:da를 고르면 여기에 담겨요. 복사한 주소는 위의 +로 넣어요." else "맞는 링크가 없어요", 15.sp, Modifier.padding(top = 20.dp), p.mut)
        else LazyVerticalGrid(GridCells.Fixed(if (wide) 2 else 1), Modifier.weight(1f).fillMaxWidth().imePadding(), contentPadding = PaddingValues(bottom = 96.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) { items(l, { it.id }) { x -> Column { Box(Modifier.fillMaxWidth().height(1.dp).background(p.ln)); LinkRow(s, x) } } }
    } } }

/** Home의 링크 칸. 즐겨찾기한 것을 바로 연다 */
@Composable
internal fun HomeLinks(s: CalState, side: Dp, roomy: Boolean) { val p = LocalPalette.current; val c = LocalContext.current; val i = LocalIeum.current; val n = if (roomy) 6 else 4
    val l = remember(s.urls, n) { Links.sorted(s.urls.filter { it.star }).take(n) }
    Column(Modifier.fillMaxWidth().padding(start = side, end = side, top = 14.dp)) { Heading("링크", more = "모두 보기") { s.openLinks(i) }
        if (l.isEmpty()) T("즐겨찾기한 링크가 여기에 모여요", 14.sp, Modifier.padding(bottom = 8.dp), p.mut)
        else Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { l.forEach { x -> key(x.id) { Column(Modifier.weight(1f).tap("열기") { openLink(c, x.url) }.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) { LinkTile(s, x, 52.dp); T(x.name, 13.sp, Modifier.fillMaxWidth(), lines = 2, align = TextAlign.Center) } } }; repeat(n - l.size) { Box(Modifier.weight(1f)) } } } }

/** 링크 모음을 연다 */
internal fun CalState.openLinks(i: IeumState?) { if (i == null) return; if (i.id != null) i.close(); i.going = false; i.linking = true; find = null; sheet = null; tab = 4 }

/** 일정에 이은 링크. 한 번 누르면 열린다 */
@Composable
internal fun EventLinks(s: CalState, e: Event) { val c = LocalContext.current; val l = s.ties(Target(e.id)).mapNotNull { (it as? Tie)?.let { t -> s.url(t.linkId) } }; if (l.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(start = 70.dp, bottom = 8.dp), Arrangement.spacedBy(6.dp)) { l.forEach { x -> key(x.id) { val (b, ink) = tagColors(s, x.tag); Row(Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(13.dp)).background(b).tap("열기") { openLink(c, x.url) }.semantics(mergeDescendants = true) {}.padding(horizontal = 13.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Icon(Glyph.TIE, 17.dp, ink); T(x.name, 15.sp, Modifier.weight(1f, false), ink, FontWeight.SemiBold, 1) } } } } }
