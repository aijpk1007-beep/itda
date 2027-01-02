package kr.itda.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kr.itda.core.Find
import kr.itda.core.FindKind
import kr.itda.core.Found
import kr.itda.ui.cal.Books
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Mode
import kr.itda.ui.cal.Sheet
import kr.ocrnote.core.note.findMatch
import kr.ocrnote.core.note.snippetOf
import kr.ocrnote.data.SearchHit
import kr.ocrnote.data.SearchKind
import kr.ocrnote.ui.note.HandHint
import kr.ocrnote.ui.note.HitCrop
import kr.ocrnote.ui.note.NoteFace

/** 찾던 말과 결과. 찾은 것을 열었다가 돌아와도 그대로 남아 있게 화면 밖에 둔다 */
class Finding {
    var word by mutableStateOf("")
    var kind by mutableStateOf<FindKind?>(null)
    /** 묶은 것을 펼쳤는지 */
    var opened by mutableStateOf(emptySet<String>())
    /** [rows]를 찾은 말. 아직 찾는 중이면 [word]와 다르다 */
    var asked by mutableStateOf(""); var rows by mutableStateOf(emptyList<Found>()); var hits = emptyMap<Long, SearchHit>()
    val list = LazyListState()
    fun clear() { word = ""; kind = null; opened = emptySet(); asked = ""; rows = emptyList(); hits = emptyMap() }
}

/** 어느 탭에서 열었는지에 따라 그 탭 것이 먼저 나온다 */
private fun order(tab: Int) = when (tab) {
    1 -> listOf(FindKind.EVENT, FindKind.TODO, FindKind.WORK, FindKind.MEMO, FindKind.NOTE, FindKind.DOC, FindKind.LINK, FindKind.SIGHT)
    2 -> listOf(FindKind.NOTE, FindKind.DOC, FindKind.MEMO, FindKind.EVENT, FindKind.TODO, FindKind.WORK, FindKind.LINK, FindKind.SIGHT)
    3 -> listOf(FindKind.DOC, FindKind.NOTE, FindKind.EVENT, FindKind.TODO, FindKind.WORK, FindKind.MEMO, FindKind.LINK, FindKind.SIGHT)
    4 -> listOf(FindKind.LINK) + (FindKind.entries - FindKind.LINK)
    else -> FindKind.entries.toList()
}

private fun day(at: Long) = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()

/** 모아 둔 링크. 제목, 주소, 이름표에서 찾는다 */
private fun links(word: String, l: List<kr.itda.core.Link>): List<Found> = kr.itda.core.Links.sorted(l).filter { Find.hits(word, it.name, it.url, it.tag) }.map { Found(FindKind.LINK, it.id, null, it.name, listOf(it.tag, if (Find.hits(word, it.host) || !Find.hits(word, it.url)) it.host else it.url.substringAfter("://")).filter { x -> x.isNotEmpty() }.joinToString(", ")) }

/** 명소. 이름과 메모에서 찾은 것이 먼저이고 동네에서 찾은 것이 뒤다 */
private fun sights(word: String, v: kr.itda.data.Sights): List<Found> = v.all.mapNotNull { x -> val r = v[x.key]; val at = if (Find.hits(word, x.name)) 0 else if (r.memo != null && Find.hits(word, r.memo)) 1 else if (Find.hits(word, x.name, x.area)) 2 else return@mapNotNull null; at to x }.plus(v.rest.filter { Find.hits(word, it.scene.name) }.map { 3 to it.scene }).sortedBy { it.first }.take(30).map { (_, x) -> val r = v[x.key]; val n = v.visits(x.key).size
    Found(FindKind.SIGHT, x.key, null, x.name, listOfNotNull(x.area.ifEmpty { null }, v.kind(x), if (n > 0) "${n}번 다녀옴" else if (r.been) "가본 곳" else if (r.want) "가고 싶은 곳" else null).joinToString(", ") + (r.memo?.let { ". $it" } ?: "")) }

/** 노트와 문서. 한 권을 한 줄로 묶고 나머지 자리는 그 안에 둔다 */
private suspend fun books(word: String, today: LocalDate, books: Books): Pair<List<Found>, Map<Long, SearchHit>> {
    val ask = Find.ask(word, today)?.takeIf { it.word.isNotBlank() }
    val said = books.model.findAll(word)
    val hits = said + if (ask == null) emptyList() else books.model.findAll(ask.word).filter { h -> books.all?.get(h.entry.noteId)?.let { day(it.updatedAt) in ask } == true && said.none { it.entry.id == h.entry.id } }
    val by = hits.groupBy { it.entry.noteId }
    val tagged = books.live.filter { it.id !in by && it.tagNames.isNotBlank() && Find.hits(word, it.tagNames) }
    val rows = (by.keys.mapNotNull { books.all?.get(it) }.filter { !it.trashed } + tagged).map { b ->
        val doc = b.id in books.texts; val kind = if (doc) FindKind.DOC else FindKind.NOTE; val l = by[b.id].orEmpty()
        val d = day(b.updatedAt); val near = if (d == today) "오늘" else if (d.year == today.year) "${d.monthValue}월 ${d.dayOfMonth}일" else "${d.year}년 ${d.monthValue}월 ${d.dayOfMonth}일"
        fun line(h: SearchHit): String { val w = ask?.word ?: word; val t = h.entry.text
            val part = (listOf(w) + w.split(' ')).firstNotNullOfOrNull { findMatch(t, it) }?.let { m -> snippetOf(t, m, 24).let { it.before + it.match + it.after } } ?: t.lines().first().take(60)
            val how = when (h.entry.kind) { SearchKind.HAND, SearchKind.READ -> "손글씨"; SearchKind.OCR -> "사진 속 글"; SearchKind.LINK -> "이음"; else -> null }
            return listOfNotNull(kind.label, h.pageNumber?.let { "${it}쪽" }, how).joinToString(" ") + ": " + part.trim() }
        val inside = l.filter { it.entry.kind != SearchKind.TITLE }.distinctBy { it.entry.pageId to it.entry.text }
        fun found(h: SearchHit) = Found(kind, b.id, null, books.name(b), line(h), page = h.entry.pageId, hit = h.entry.id)
        // 이름에서 찾았으면 이름만으로 충분하다. 안에서도 나왔으면 펼쳐서 본다
        if (l.any { it.entry.kind == SearchKind.TITLE } || l.isEmpty()) Found(kind, b.id, null, books.name(b), if (b.tagNames.isNotBlank() && Find.hits(word, b.tagNames)) "${kind.label}, $near, 태그 ${b.tagNames.replace(",", ", ")}" else "${kind.label}, $near", inside.map(::found))
        else found(inside[0]).copy(more = inside.drop(1).map(::found))
    }
    return rows to hits.associateBy { it.entry.id }
}

@Composable
fun FindScreen(s: CalState, books: Books, from: Int, back: () -> Unit, open: (Found, SearchHit?, word: String) -> Unit) {
    val p = LocalPalette.current; val f = s.finding; val word = f.word.trim()
    val prefs = LocalContext.current.getSharedPreferences("find", Context.MODE_PRIVATE)
    var recent by remember { mutableStateOf(prefs.getString("recent", "").orEmpty().split('\n').filter { it.isNotBlank() }) }
    val focus = remember { FocusRequester() }; val focusing = LocalFocusManager.current
    LaunchedEffect(Unit) { if (f.word.isEmpty()) focus.requestFocus() }
    val v = kr.itda.ui.home.LocalSights.current; val went = v?.went
    LaunchedEffect(word, went, v?.all, s.events, s.memos, s.links, s.todos, s.records, s.urls, books, books.model.hand.turn) {
        if (word.isEmpty()) { f.asked = ""; f.rows = emptyList(); return@LaunchedEffect }
        if (word != f.asked) delay(120)
        val (mine, theirs) = withContext(Dispatchers.Default) {
            Find.all(word, s.today, s.events, s.memos, s.links, s.todos, s.records, books::title) to runCatching { books(word, s.today, books) }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it; emptyList<Found>() to emptyMap() }
        }
        if (word != f.asked) { f.opened = emptySet(); f.list.requestScrollToItem(0) }
        val places = withContext(Dispatchers.Default) { v?.also { it.loadPlain() }?.let { sights(word, it) }.orEmpty() }
        f.hits = theirs.second; f.rows = mine + theirs.first + links(word, s.urls) + places; f.asked = word
    }
    fun keep() { if (word.isNotEmpty()) { recent = (listOf(word) + recent.filter { it != word }).take(8); prefs.edit().putString("recent", recent.joinToString("\n")).apply() } }
    Box(Modifier.fillMaxSize().background(p.bg).hold(), Alignment.TopCenter) { Column(Modifier.widthIn(max = 720.dp).fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 14.dp, top = 8.dp, bottom = 4.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            BackTile("뒤로", p.tabs[from], p.tabsB[from]) { focusing.clearFocus(); back() }
            Row(Modifier.weight(1f).height(50.dp).clip(RoundedCornerShape(16.dp)).background(p.sf).padding(start = 14.dp, end = 4.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
                Icon(Glyph.FIND, 19.dp, p.mut)
                BasicTextField(f.word, { f.word = it.replace('\n', ' ').take(60); f.kind = null }, Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = "찾을 말" }, textStyle = TextStyle(p.ink, 17.sp), singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions { keep(); focusing.clearFocus() }, cursorBrush = SolidColor(p.tabs[from])) { inner -> Box { if (f.word.isEmpty()) T("일정, 노트, 문서, 링크 찾기", 17.sp, color = p.mut, lines = 1); inner() } }
                if (f.word.isNotEmpty()) IconTap(Glyph.CLOSE, "찾을 말 지우기", size = 17.dp, box = 44.dp, color = p.mut) { f.clear(); focus.requestFocus() }
            }
        }
        // 이름이나 담은 자료, 판의 글이 맞는 프로젝트
        val ieum = kr.itda.ui.ieum.LocalIeum.current; val key = word.filterNot { it.isWhitespace() }.lowercase()
        val found = remember(key, ieum?.all) { if (key.isEmpty() || ieum == null) emptyList() else ieum.live.filter { x -> (listOf(x.name) + x.desk.items.map { it.name } + x.desk.folders.map { it.name } + x.things.values.map { it.text }).any { key in it.filterNot { c -> c.isWhitespace() }.lowercase() } }.take(4) }
        if (found.isNotEmpty() && ieum != null) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 6.dp), Arrangement.spacedBy(8.dp)) {
            for (x in found) Row(Modifier.height(48.dp).clip(RoundedCornerShape(14.dp)).background(p.tabsB[4]).tap { keep(); focusing.clearFocus(); s.find = null; s.sheet = null; s.tab = 4; ieum.open(x.id) }.semantics(mergeDescendants = true) { contentDescription = "프로젝트 ${x.name}" }.padding(horizontal = 14.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Icon(Glyph.BRANCH, 18.dp, p.tabs[4]); T(x.name, 15.sp, Modifier.widthIn(max = 220.dp), p.tabs[4], FontWeight.Bold, 1) }
        }
        if (word.isEmpty()) Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp)) {
            if (recent.isNotEmpty()) T("최근 찾은 말", 13.sp, Modifier.padding(bottom = 4.dp), p.mut)
            for (x in recent) Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).tap { f.word = x; focusing.clearFocus() }, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Icon(Glyph.CLOCK, 18.dp, p.mut); T(x, 16.sp, Modifier.weight(1f), lines = 1) }
            if (recent.isEmpty()) T("띄어쓰기는 가리지 않고, ㅂㅊ처럼 첫소리로도 찾아요. '작년 12월 점검'처럼 때를 함께 적어도 돼요.", 14.sp, color = p.mut, height = 1.55.em)
        } else if (f.rows.isEmpty()) { if (f.asked == word && found.isEmpty()) Column(Modifier.fillMaxWidth().padding(20.dp, 60.dp, 20.dp, 0.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
            T("$word, 찾은 것이 없어요", 18.sp, weight = FontWeight.Bold, align = TextAlign.Center)
            HandHint(books.model.hand, Modifier.widthIn(max = 420.dp), firm = true)
            T("한 번도 열지 않은 문서는 이름으로만 찾아요.", 14.sp, Modifier.widthIn(max = 320.dp), p.mut, align = TextAlign.Center, height = 1.55.em)
        } } else {
            val groups = order(from).associateWith { k -> f.rows.filter { it.kind == k } }.filterValues { it.isNotEmpty() }
            val kind = f.kind?.takeIf { it in groups }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 11.dp)) {
                for (k in listOf(null) + groups.keys) { val on = k == kind; val n = if (k == null) f.rows.size else groups[k]!!.size; val name = k?.label ?: "전체"
                    Row(Modifier.height(48.dp).tap { f.kind = k; f.list.requestScrollToItem(0) }.semantics(mergeDescendants = true) { contentDescription = "$name ${n}개"; selected = on }.padding(horizontal = 9.dp), Arrangement.spacedBy(3.dp), Alignment.CenterVertically) {
                        T(name, 15.sp, color = if (on) p.ink else p.mut, weight = if (on) FontWeight.Bold else FontWeight.Normal); T("$n", 12.sp, color = if (on) p.ink else p.mut)
                    }
                }
            }
            HandHint(books.model.hand, Modifier.padding(start = 20.dp, end = 10.dp))
            LazyColumn(Modifier.fillMaxSize().imePadding(), f.list, contentPadding = PaddingValues(bottom = 60.dp)) {
                for ((k, l) in groups) if (kind == null || k == kind) {
                    item("k${k.name}", "head") { T(k.label, 13.sp, Modifier.padding(start = 20.dp, top = 16.dp, bottom = 2.dp), p.mut) }
                    for (x in l) { val key = k.name + x.id
                        item(key, "row") { Row1(s, books, x, f.asked, key in f.opened, { f.opened = if (key in f.opened) f.opened - key else f.opened + key }) { keep(); focusing.clearFocus(); open(x, f.hits[x.hit], f.asked) } }
                        if (key in f.opened) items(x.more, { key + (it.hit ?: it.id) }, { "more" }) { y ->
                            if (y.hit == null) Row1(s, books, y, f.asked) { keep(); focusing.clearFocus(); open(y, null, f.asked) }
                            else Column(Modifier.fillMaxWidth().tap { keep(); focusing.clearFocus(); open(y, f.hits[y.hit], f.asked) }.padding(start = 80.dp, end = 20.dp, top = 6.dp, bottom = 6.dp), Arrangement.spacedBy(5.dp)) {
                                Marked(y.sub, f.asked, s.today, 14.sp, p.mut); f.hits[y.hit]?.let { HitCrop(books.model, it, f.asked) }
                            }
                        }
                    }
                }
            }
        }
    } }
}

/** 왼쪽은 날짜나 작은 표지, 오른쪽은 이름과 한 줄 설명이다 */
@Composable
private fun Row1(s: CalState, books: Books, x: Found, word: String, opened: Boolean = false, unfold: (() -> Unit)? = null, go: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).tap(onClick = go).padding(start = 14.dp, end = if (x.more.isEmpty()) 20.dp else 6.dp, top = 9.dp, bottom = 9.dp), Arrangement.spacedBy(10.dp)) {
        Column(Modifier.width(56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val note = if (x.kind == FindKind.NOTE || x.kind == FindKind.DOC) books.all?.get(x.id) else null
            when {
                note != null -> NoteFace(books.model, note, x.kind == FindKind.DOC, Modifier.padding(top = 2.dp).width(36.dp))
                x.kind == FindKind.SIGHT -> kr.itda.ui.home.LocalSights.current?.let { v -> v.find(x.id) }?.let { kr.itda.ui.home.SightFace(it, Modifier.padding(top = 2.dp).size(54.dp, 38.dp).clip(RoundedCornerShape(9.dp))) }
                x.kind == FindKind.LINK -> s.url(x.id)?.let { Box(Modifier.padding(top = 2.dp)) { kr.itda.ui.ieum.LinkTile(s, it, 38.dp) } }
                x.kind == FindKind.MEMO -> T("📝", 21.sp, Modifier.padding(top = 2.dp))
                x.day == null -> Box(Modifier.padding(top = 5.dp)) { Icon(Glyph.OK, 20.dp, p.mut) }
                else -> { T("${x.day!!.dayOfMonth}", 21.sp, weight = FontWeight.SemiBold, height = 1.15.em, tight = true); T(Find.under(x.day!!, s.today), 12.sp, color = p.mut, lines = 1) }
            }
        }
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            if (x.kind == FindKind.MEMO) Marked(x.title, word, s.today, 20.sp, p.ink, hand = true) else Marked(x.title, word, s.today, 16.sp, p.ink, FontWeight.SemiBold)
            if (x.sub.isNotEmpty()) Marked(x.sub, word, s.today, 14.sp, p.mut)
        }
        if (x.more.isNotEmpty() && unfold != null) { val what = if (x.kind == FindKind.EVENT) "같은 일정 ${x.more.size}번 더" else "${x.more.size}곳 더"
            Row(Modifier.height(48.dp).tap(onClick = unfold).semantics(mergeDescendants = true) { contentDescription = if (opened) "접기" else "$what 보기" }.padding(horizontal = 8.dp), Arrangement.spacedBy(3.dp), Alignment.CenterVertically) {
                T("+${x.more.size}", 13.sp, color = p.mut); Box(Modifier.rotate(if (opened) 180f else 0f)) { Icon(Glyph.DOWN, 14.dp, p.mut) }
            } }
    }
}

/** 찾은 말에 노란 칠을 한다 */
@Composable
private fun Marked(text: String, word: String, today: LocalDate, size: TextUnit, color: Color, weight: FontWeight = FontWeight.Normal, hand: Boolean = false) {
    val p = LocalPalette.current
    val said = remember(text, word, today, p.dark) { AnnotatedString(text, Find.marks(text, word, today).map { AnnotatedString.Range(SpanStyle(color = if (hand) p.ink else Color.Unspecified, background = Color(if (p.dark) 0xFF6B5A1E else 0xFFFFE58A)), it.first, it.last + 1) }) }
    Text(said, Modifier, color, size, fontWeight = weight, fontFamily = if (hand) Hand else null, lineHeight = if (hand) 1.15.em else 1.4.em, maxLines = 2, overflow = TextOverflow.Ellipsis,
        style = TextStyle(lineBreak = LineBreak.Paragraph.copy(wordBreak = LineBreak.WordBreak.Phrase)))
}

/** 찾은 일정이 있는 날을 Calendar에서 연다 */
fun CalState.showEvent(id: String) {
    val e = event(id) ?: return
    find = null; sheet = null; timeline = false; workOpen = false; board = null; settingsOpen = false; mode = Mode.MONTH; tab = 1; openDay(if (today in e) today else e.day, false); open(e)
}
fun CalState.showFound(x: Found) { when (x.kind) {
    FindKind.EVENT -> showEvent(x.id); FindKind.TODO -> open(x.id); FindKind.MEMO -> sheet = Sheet.MemoEdit(x.id); FindKind.SIGHT -> sheet = Sheet.Album(open = x.id)
    FindKind.WORK -> records.firstOrNull { it.id == x.id }?.let { openWork(it.day, it.kind, it.id) }
    else -> {}
} }
