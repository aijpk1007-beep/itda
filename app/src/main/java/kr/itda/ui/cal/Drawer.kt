package kr.itda.ui.cal

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.UUID
import kotlin.math.abs
import kotlinx.coroutines.delay
import kr.itda.core.Board
import kr.itda.core.Spot
import kr.itda.core.Tie
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.IconTap
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.home.Choice
import kr.itda.ui.home.PagePick
import kr.itda.ui.home.Pick
import kr.itda.ui.tap
import kr.ocrnote.core.note.PaperBox
import kr.ocrnote.core.note.encodeArea
import kr.ocrnote.data.Note
import kr.ocrnote.ui.note.NoteFace
import kr.ocrnote.ui.note.Material
import kr.ocrnote.ui.note.displayTitle
import kr.ocrnote.ui.note.findPages
import kr.ocrnote.ui.note.paperSize
import kr.ocrnote.ui.note.recentPages

/** 판 옆에 여는 자료 서랍의 상태. 끄는 자료가 판의 어디에 놓이는지도 안다 */
internal class Drawer {
    var on by mutableStateOf(false)
    /** 크게 보는 자료 */
    var view by mutableStateOf<Tie?>(null)
    var word by mutableStateOf("")
    var book by mutableStateOf<Note?>(null)
    var all by mutableStateOf(false)
    /** 끄는 자료와 손의 자리 */
    var held by mutableStateOf<Pair<Tie, Offset>?>(null)
    var root = Offset.Zero
    /** 단추로 놓을 때 쓸 빈자리 */
    var free: () -> Spot? = { null }
    private var seen = Rect.Zero; private var from = Offset.Zero; private var k = 1f
    fun view(r: Rect) { seen = r }
    /** 판의 왼쪽 위와 한 단위의 크기 */
    fun paper(at: Offset, unit: Float) { from = at; k = unit }
    /** 판 안에서 손을 뗐으면 카드의 자리. 카드의 가운데가 손 밑에 온다 */
    fun spot(at: Offset): Spot? = if (!seen.contains(at)) null else ((at - from) / k).let { Spot((it.x - WIDE / 2).coerceIn(6f, Board.WIDTH - WIDE - 6), maxOf(6f, it.y - 70), WIDE) }
}
private const val WIDE = 230f

/** 누르면 [tap], 끌면 판으로 나른다. 서랍이 옆이면 옆으로 밀 때, 아래면 꾹 누른 뒤에 끈다 */
private fun Modifier.carry(key: Any, drawer: Drawer, side: Boolean, tie: () -> Tie?, tap: () -> Unit, drop: (Tie, Offset) -> Unit): Modifier {
    var here: LayoutCoordinates? = null
    return onGloballyPositioned { here = it }.pointerInput(key, side) {
        awaitEachGesture {
            val down = awaitFirstDown(); var last = down.position; val slop = viewConfiguration.touchSlop
            var go = false
            try {
                withTimeout(viewConfiguration.longPressTimeoutMillis) {
                    while (true) {
                        val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: return@withTimeout
                        if (!c.pressed) { if (!c.isConsumed) { c.consume(); tap() }; return@withTimeout }
                        if (c.isConsumed) return@withTimeout
                        val d = c.position - down.position; last = c.position
                        if (side && abs(d.x) > slop && abs(d.x) > abs(d.y)) { c.consume(); go = true; return@withTimeout }
                        if (d.getDistance() > slop * 1.5f) return@withTimeout
                    }
                }
            } catch (_: PointerEventTimeoutCancellationException) { go = true }
            val x = if (go) tie() else null
            if (x == null) return@awaitEachGesture
            fun at(o: Offset) = here?.takeIf { it.isAttached }?.localToRoot(o) ?: o
            drawer.held = x to at(last)
            try {
                while (true) {
                    val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    last = c.position; c.consume()
                    if (!c.pressed) { drop(x, at(last)); break }
                    drawer.held = x to at(last)
                }
            } finally { drawer.held = null }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DrawerView(s: CalState, t: Target, drawer: Drawer, side: Boolean, modifier: Modifier) {
    val p = LocalPalette.current; val books = LocalBooks.current ?: return; val photos = LocalPhotos.current
    fun put(x: Tie, at: Offset?) { val spot = if (at != null) drawer.spot(at) else drawer.free(); if (at == null || spot != null) s.drop(x.copy(id = UUID.randomUUID().toString(), order = System.currentTimeMillis()), t, spot) }
    Column(modifier.background(p.bg).drawBehind { drawLine(p.ln, Offset.Zero, if (side) Offset(0f, size.height) else Offset(size.width, 0f), 1.dp.toPx()) }) {
        val big = drawer.view
        if (big != null) return@Column Big(s, t, big, drawer, side, ::put)
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 10.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            Row(Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(14.dp)).background(p.sf).border(1.dp, p.ln, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Icon(Glyph.FIND, 18.dp, p.mut)
                BasicTextField(drawer.word, { drawer.word = it.take(60); drawer.book = null }, Modifier.weight(1f).semantics { contentDescription = "자료 찾기" }, textStyle = TextStyle(p.ink, 16.sp), singleLine = true, cursorBrush = SolidColor(p.cal)) { inner -> Box { if (drawer.word.isEmpty()) T("문서와 노트에서 찾기", 15.sp, color = p.mut, lines = 1); inner() } }
                if (drawer.word.isNotEmpty()) Box(Modifier.size(30.dp).tap { drawer.word = "" }.semantics { contentDescription = "찾을 말 지우기" }, Alignment.Center) { Icon(Glyph.CLOSE, 16.dp, p.mut) }
            }
            IconTap(Glyph.CLOSE, "서랍 접기") { drawer.on = false }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 28.dp)) {
            @Composable
            fun grid(l: List<Material>, n: Int = if (side) 2 else 4) = l.chunked(n).forEach { row -> Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), Arrangement.spacedBy(10.dp)) {
                row.forEach { m -> val x = remember(m) { m.tie() }; val name = "${m.title} ${m.page + 1}쪽"
                    Column(Modifier.weight(1f).carry(x.id, drawer, side, { x }, { drawer.view = x }) { y, at -> put(y, at) }.semantics(mergeDescendants = true) { contentDescription = "$name 자료" }) {
                        Box { TieCard(x, Modifier.fillMaxWidth().aspectRatio(1.05f)); if (s.tied(x, t)) T("놓음", 12.sp, Modifier.align(Alignment.TopEnd).padding(6.dp).clip(RoundedCornerShape(7.dp)).background(p.cal).padding(horizontal = 7.dp, vertical = 2.dp), p.onAccent, FontWeight.Bold) }
                        T(name, 12.5.sp, Modifier.padding(top = 4.dp), lines = 1)
                    }
                }
                repeat(n - row.size) { Box(Modifier.weight(1f)) }
            } }
            val word = drawer.word.trim()
            if (word.isNotEmpty()) {
                val hits by produceState<List<Material>?>(null, word) { delay(250); value = books.model.findPages(word, books.texts).filter { m -> books.all?.get(m.noteId)?.trashed == false } }
                val names = books.live.filter { b -> books.name(b).filterNot { it.isWhitespace() }.contains(word.filterNot { it.isWhitespace() }, true) }
                if (names.isNotEmpty()) { Label("이름"); names.take(5).forEach { Book(it, books) { drawer.word = ""; drawer.all = true; drawer.book = it } } }
                hits?.let { l -> if (l.isNotEmpty()) { Label("찾은 쪽 ${l.size}"); grid(l) } else if (names.isEmpty()) T("찾은 곳이 없어요. 글자를 읽어 두지 않은 스캔 문서와 손글씨는 이름으로만 찾아요.", 14.sp, Modifier.padding(top = 18.dp), p.mut) }
                return@Column
            }
            drawer.book?.let { b -> return@Column PagePick(b, true, { drawer.book = null }, { m -> val x = remember(m) { m.tie() }; Modifier.carry(x.id, drawer, side, { x }, { drawer.view = x }) { y, at -> put(y, at) } }) { m -> if (m.pageId == null) put(m.tie(), null) else drawer.view = m.tie() } }
            if (drawer.all) {
                Row(Modifier.fillMaxWidth().height(50.dp).tap { drawer.all = false }, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { Icon(Glyph.LEFT, 17.dp, p.mut); T("모든 노트와 문서", 15.sp, weight = FontWeight.Bold) }
                books.live.forEach { Book(it, books) { drawer.book = it } }
                return@Column
            }
            val recent by produceState(emptyList<Material>(), books) { value = books.model.recentPages(books.live.map { it.id to it.updatedAt }, books.texts, if (side) 6 else 8) }
            if (recent.isNotEmpty()) { Label("최근에 본 쪽"); grid(recent) }
            val near = remember(s.links, books, t, recent) { nearby(s, books, t).filter { m -> recent.none { it.noteId == m.noteId && it.pageId == m.pageId } }.take(if (side) 6 else 8) }
            if (near.isNotEmpty()) { Label(if (t.eventId != null) "이 일정과 가까운 자료" else "이 날과 가까운 자료"); grid(near) }
            Label("그 밖에")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Choice("모든 노트와 문서", Glyph.BOOK) { drawer.all = true }
                Choice("메모 쓰기", Glyph.PEN) { s.memoOnBoard(s.boardId(t)) }
                if (photos != null) { Choice("사진 고르기", Glyph.PICTURE) { photos(t, false) }; Choice("카메라로 찍기", Glyph.CAMERA) { photos(t, true) } }
                s.memos.filter { s.free(it) && it.day == null }.sortedByDescending { it.order }.take(6).forEach { m -> Choice(m.title.take(14), Glyph.ADD) { s.tie(m, t) } }
            }
        }
    }
}

@Composable
private fun Label(t: String) = T(t, 13.sp, Modifier.padding(top = 16.dp, bottom = 8.dp), LocalPalette.current.mut, FontWeight.Medium)
@Composable
private fun Book(b: Note, books: Books, go: () -> Unit) = Pick(books.name(b), if (b.id in books.texts) "문서" else "노트", { NoteFace(books.model, b, b.id in books.texts, Modifier.size(34.dp, 45.dp)) }, onClick = go)

/** 같은 이름의 다른 일정에 이었던 쪽이 먼저고, 이미 이은 것과 같은 책에서 이은 쪽이 다음이다 */
internal fun nearby(s: CalState, books: Books, t: Target): List<Material> {
    val e = s.event(t.eventId); val here = s.ties(t).filterIsInstance<Tie>().mapTo(HashSet()) { it.noteId }
    val same = s.links.filter { x -> x.eventId != t.eventId && e != null && s.event(x.eventId)?.name == e.name }.sortedByDescending { it.order }
    val more = s.links.filter { it.noteId in here && !(it.eventId == t.eventId && it.day == t.day) }.sortedByDescending { it.order }
    return (same + more).filter { it.pageId != null && !it.photo && it.memoId == null && !books.lost(it) }.distinctBy { it.noteId to it.pageId }.map { Material(it.noteId, it.pageId, it.page, books.all?.get(it.noteId)?.displayTitle ?: it.name, it.textbook) }
}

/** 한 쪽을 크게 본다. 끌어서 고른 부분은 그 부분만 놓는다 */
@Composable
private fun Big(s: CalState, t: Target, x: Tie, drawer: Drawer, side: Boolean, put: (Tie, Offset?) -> Unit) {
    val p = LocalPalette.current; val books = LocalBooks.current ?: return; val page = x.pageId ?: return
    val paper by produceState<Pair<Float, Float>?>(null, x.noteId, page) { value = books.model.paperSize(x.noteId, page) }
    var sel by remember(x.id) { mutableStateOf(x.area?.let { kr.ocrnote.core.note.decodeArea(it) }?.firstOrNull()) }
    val whole = remember(x) { x.copy(area = null) }
    fun part(): Tie? = sel?.let { x.copy(area = listOf(it).encodeArea()) }
    Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 6.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        IconTap(Glyph.LEFT, "자료로 돌아가기") { drawer.view = null }
        T(books.title(whole), 15.sp, Modifier.weight(1f), weight = FontWeight.Bold, lines = 1)
        Choice("열기", Glyph.GO) { books.open(x.copy(eventId = t.eventId, day = t.day)) }
    }
    val (w, h) = paper ?: return
    @Composable
    fun Modifier.sheet(): Modifier {
        val now by rememberUpdatedState(sel)
        return pointerInput(x.id, w) {
            val k = size.width / w
            awaitEachGesture {
                val down = awaitFirstDown(); val from = down.position / k; val old = now
                val grab = old != null && from.x in old.x..old.x + old.w && from.y in old.y..old.y + old.h
                if (grab) return@awaitEachGesture
                var moved = false
                while (true) {
                    val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    if (!c.pressed) break
                    val d = c.position - down.position
                    if (!moved && d.getDistance() > viewConfiguration.touchSlop) moved = true
                    if (moved) { c.consume(); val to = c.position / k; val x0 = minOf(from.x, to.x).coerceIn(0f, w); val y0 = minOf(from.y, to.y).coerceIn(0f, h)
                        sel = PaperBox(x0, y0, maxOf(from.x, to.x).coerceIn(0f, w) - x0, maxOf(from.y, to.y).coerceIn(0f, h) - y0).takeIf { it.w > 12 && it.h > 12 } }
                }
                if (!moved) sel = null
            }
        }
    }
    val body: @Composable (Modifier) -> Unit = { m ->
        Box(m.aspectRatio(w / h).semantics { contentDescription = "크게 본 쪽" }.sheet().drawWithContent {
            drawContent()
            sel?.let { b -> val k = size.width / w; val o = Offset(b.x * k, b.y * k); val z = androidx.compose.ui.geometry.Size(b.w * k, b.h * k)
                drawRoundRect(p.cal.copy(alpha = .1f), o, z, CornerRadius(5.dp.toPx())); drawRoundRect(p.cal, o, z, CornerRadius(5.dp.toPx()), style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 4.dp.toPx())))) }
        }) {
            TieCard(whole, Modifier.fillMaxSize())
            // 고른 상자는 판으로 끌 수 있다
            sel?.let { b -> androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
                val k = maxWidth / w
                Box(Modifier.padding(start = k * b.x, top = k * b.y).size(k * b.w, k * b.h).carry("sel" + x.id + b, drawer, side, ::part, {}) { y, at -> put(y, at) }.semantics { contentDescription = "고른 부분, 판으로 끌기" })
            } }
        }
    }
    val doing: @Composable () -> Unit = {
        T(if (sel == null) "쪽 위를 끌어 네모로 고르면 그 부분만 놓을 수 있어요" else "고른 상자를 판으로 끌어도 돼요", 13.sp, Modifier.padding(vertical = 8.dp), p.mut)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(14.dp)).background(p.calB).tap { put(whole, null) }, Alignment.Center) { T("쪽 전체 놓기", 15.sp, color = p.cal, weight = FontWeight.Bold) }
            if (sel != null) Box(Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(14.dp)).background(p.cal).tap { part()?.let { put(it, null) } }, Alignment.Center) { T("고른 부분 놓기", 15.sp, color = p.onAccent, weight = FontWeight.Bold) }
        }
    }
    if (side) Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp)) { body(Modifier.fillMaxWidth()); doing() }
    else Row(Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), Arrangement.spacedBy(18.dp)) { body(Modifier); Column(Modifier.weight(1f)) { doing() } }
}
