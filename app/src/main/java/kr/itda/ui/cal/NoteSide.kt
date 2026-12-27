package kr.itda.ui.cal

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID
import kr.itda.core.Event
import kr.itda.core.Memo
import kr.itda.core.StepKind
import kr.itda.core.clock
import kr.itda.core.lanes
import kr.itda.core.monthWeeks
import kr.itda.core.nearDay
import kr.itda.core.nextToday
import kr.itda.ui.Ease
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.IconTap
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.hold
import kr.itda.ui.tap
import kr.ocrnote.data.Note
import kr.ocrnote.ui.note.NoteFace
import kr.ocrnote.ui.note.PageText
import kr.ocrnote.ui.note.dayOf
import kr.ocrnote.ui.note.openIds

// ---- 옆줄: 공책 옆의 그날 일정

/** 날짜, 앞뒤 넘기기 */
@Composable
private fun DayTitle(s: CalState, x: PageText, d: LocalDate) = Row(verticalAlignment = Alignment.CenterVertically) {
    val p = LocalPalette.current
    val near = nearDay(d, s.today); val date = dateText(d)
    Column(Modifier.weight(1f)) {
        T(near, 20.sp, color = p.dateColor(d), weight = FontWeight.Bold, lines = 1)
        T(listOfNotNull((if (near == date) "" else "$date ") + nameOf(d) + "요일", s.work(d)?.text?.ifEmpty { null }).joinToString(", "), 13.sp, color = p.mut, lines = 1)
    }
    IconTap(Glyph.LEFT, "앞 날", size = 18.dp, box = 44.dp) { s.turn(x, -1) }
    IconTap(Glyph.RIGHT, "다음 날", size = 18.dp, box = 44.dp) { s.turn(x, 1) }
}

/** 이미 있는 일정과, 글로 써 두고 아직 넣지 않은 일정(점선)을 함께 보인다 */
@Composable
private fun SmallGrid(s: CalState, d: LocalDate, new: List<Event>, onEvent: (Event) -> Unit) {
    val p = LocalPalette.current
    val fresh = new.mapTo(HashSet()) { it.id }
    val all = s.on(d).filter { !it.allDay } + new
    if (all.isEmpty()) return T("이 날은 비어 있어요.", 14.sp, Modifier.padding(vertical = 12.dp), p.mut)
    val a = (all.minOf { it.start } / 60 - 1).coerceAtLeast(0); val z = ((all.maxOf { it.end } + 59) / 60 + 1).coerceAtMost(24)
    fun y(m: Int) = ((m / 60f - a) * 48 + 8).dp
    BoxWithConstraints(Modifier.fillMaxWidth().height(((z - a) * 48 + 16).dp)) {
        val w = maxWidth - 32.dp
        for (h in a..z) {
            T("$h", 12.sp, Modifier.width(22.dp).offset(y = y(h * 60) - 8.dp), p.mut, align = TextAlign.End, lines = 1)
            Box(Modifier.padding(start = 30.dp).offset(y = y(h * 60)).fillMaxWidth().height(1.dp).background(p.ln))
        }
        lanes(all).forEach { l ->
            val e = l.event; val isNew = e.id in fresh; val c = if (!isNew) p.of(e) else if (l.count > 1) p.sun else p.note
            val high = ((e.end - e.start) / 60f * 48 - 3).coerceAtLeast(24f).dp
            Column(
                Modifier.offset(32.dp + w / l.count * l.index, y(e.start) + 1.dp).width(w / l.count - 3.dp).height(high).clip(RoundedCornerShape(3.dp)).background(if (isNew) p.bg else p.soft(e))
                    .drawBehind { if (isNew) drawRoundRect(c, cornerRadius = CornerRadius(3.dp.toPx()), style = Stroke(1.5.dp.toPx() * 2, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())))) else drawRect(c, size = size.copy(width = 3.dp.toPx())) }
                    .then(if (isNew) Modifier else Modifier.tap { onEvent(e) }).padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                T(e.name, 13.sp, color = c, weight = FontWeight.Medium, lines = 1)
                if (high > 38.dp) T(if (isNew && l.count > 1) "겹쳐요" else "${clock(e.start)} – ${clock(e.end)}", 12.sp, color = c, lines = 1)
            }
        }
        if (d == s.today && s.minute in a * 60..z * 60) Box(Modifier.padding(start = 30.dp).offset(y = y(s.minute)).fillMaxWidth().height(2.dp).background(p.sun))
    }
}

@Composable
private fun PutLines(s: CalState, x: PageText, d: LocalDate) {
    val n = s.newLines(x, d).size
    var link by remember(x.material.noteId) { mutableStateOf(false) }
    if (n > 0) Column {
        Row(Modifier.fillMaxWidth().heightIn(min = 46.dp).tap { link = !link }.semantics(mergeDescendants = true) { selected = link }, Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            val p = LocalPalette.current
            Box(Modifier.size(22.dp).clip(RoundedCornerShape(6.dp)).background(if (link) p.cal else Color.Transparent).border(1.8.dp, if (link) p.cal else p.mut, RoundedCornerShape(6.dp)), Alignment.Center) { if (link) Icon(Glyph.OK, 15.dp, p.onAccent) }
            T("이 노트도 잇기", 15.sp)
        }
        Wide("일정 ${n}개 넣기", Glyph.ADD, true, solid = true) { s.addLines(x, d, link) }
    }
    else T("모두 일정에 있어요", 14.sp, Modifier.fillMaxWidth().padding(vertical = 12.dp), LocalPalette.current.mut, align = TextAlign.Center)
}

@Composable
fun NoteSide(s: CalState, x: PageText) {
    val p = LocalPalette.current; val books = LocalBooks.current ?: return
    val d = s.sideDay(x); val timed = remember(x.text) { kr.ocrnote.core.note.timeLines(x.text).isNotEmpty() }
    val here = x.material.noteId
    fun go(e: Event) { if (!e.holiday) { s.side = null; books.write(e) } }
    Column(Modifier.fillMaxSize().background(p.bg).drawBehind { drawLine(p.ln, Offset.Zero, Offset(0f, size.height), 1.dp.toPx()) }) {
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 10.dp, top = 4.dp, bottom = 24.dp)) {
        DayTitle(s, x, d)
        kr.itda.ui.ieum.SideBoxes(s, here, x.material.pageId)
        if (timed) SmallGrid(s, d, s.newLines(x, d), ::go) else {
            val list = s.on(d); val next = if (d == s.today) nextToday(s.events, s.today, s.minute)?.id else null
            if (list.isEmpty()) T("이 날은 비어 있어요.", 14.sp, Modifier.padding(vertical = 12.dp), p.mut)
            list.forEach { e ->
                if (e.id == next) Row(Modifier.padding(vertical = 2.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { T(clock(s.minute), 12.sp, color = p.sun, weight = FontWeight.Bold); Box(Modifier.weight(1f).height(1.5.dp).background(p.sun)) }
                val on = s.links.any { it.eventId == e.id && it.noteId == here }
                Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).clip(RoundedCornerShape(10.dp)).background(if (on) p.s2 else Color.Transparent).then(if (e.holiday) Modifier else Modifier.tap { go(e) }).semantics { selected = on }.padding(4.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    Column(Modifier.width(42.dp), horizontalAlignment = Alignment.End) { if (e.allDay) T("종일", 13.sp, lines = 1) else { T(clock(e.start), 13.sp, lines = 1); T(clock(e.end), 12.sp, color = p.mut, lines = 1) } }
                    Box(Modifier.size(3.dp, 38.dp).clip(RoundedCornerShape(2.dp)).background(p.of(e)))
                    Column(Modifier.weight(1f)) {
                        T(e.name, 15.sp, color = if (d == s.today && s.past(e)) p.mut else p.ink, weight = if (on) FontWeight.Bold else FontWeight.Normal, lines = 2)
                        val todo = e.steps.filter { it.kind != StepKind.DOT }; val ties = s.ties(Target(e.id)).size
                        listOfNotNull(todo.takeIf { it.isNotEmpty() }?.let { "flow ${it.count { v -> v.done }}/${it.size}" }, ties.takeIf { it > 0 }?.let { "이음 $it" }).takeIf { it.isNotEmpty() }?.let { T(it.joinToString(", "), 12.sp, color = p.mut, lines = 1) }
                    }
                }
            }
            T("글로 10:00 - 11:00 할 일처럼 쓰면 여기에 일정으로 보여요.", 13.sp, Modifier.padding(top = 10.dp, end = 8.dp), p.mut)
        }
        val now = books.all?.get(here)
        val rest = books.live.filter { it.id != here && it.id !in books.texts }
        val near = rest.filter { b -> now != null && (now.folderId != null && b.folderId == now.folderId || tags(b).any { it in tags(now) }) }.take(3)
        @Composable
        fun row(b: Note, why: String) = Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).clip(RoundedCornerShape(10.dp)).tap { s.side = null; books.model.openBook(b.id) }.padding(4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            NoteFace(books.model, b, b.id in books.texts, Modifier.size(24.dp, 31.dp)); Column(Modifier.weight(1f)) { T(books.name(b), 15.sp, lines = 1); T(why, 12.sp, color = p.mut, lines = 1) }
        }
        if (near.isNotEmpty()) { Head("함께 볼 노트"); near.forEach { b -> row(b, tags(b).firstOrNull { now != null && it in tags(now) }?.let { "#$it" } ?: "같은 폴더") } }
        val last = rest.filter { it !in near }.take(3)
        if (last.isNotEmpty()) { Head("최근 고친 노트"); last.forEach { row(it, nearDay(dayOf(it.updatedAt), s.today)) } }
    }
    // 시간표가 길어도 넣기 단추는 늘 보인다
    if (timed) Box(Modifier.padding(start = 14.dp, end = 10.dp, bottom = 10.dp)) { PutLines(s, x, d) }
    }
}
private fun tags(b: Note) = b.tagNames.split('\n', ',').map { it.trim().removePrefix("#") }.filter { it.isNotEmpty() }
@Composable
private fun Head(t: String) = T(t, 14.sp, Modifier.padding(start = 4.dp, top = 20.dp, bottom = 4.dp), LocalPalette.current.mut, FontWeight.Medium)

/** 휴대폰: 글에서 일정으로 */
@Composable
fun LinesSheet(s: CalState, x: PageText) {
    val d = s.sideDay(x)
    T("글에서 일정으로", 20.sp, Modifier.padding(bottom = 6.dp), weight = FontWeight.Bold)
    DayTitle(s, x, d)
    SmallGrid(s, d, s.newLines(x, d)) { }
    PutLines(s, x, d)
}

/** 목록을 어느 일정의 flow에 넣을지 고른다 */
@Composable
fun FlowInto(s: CalState, x: Sheet.FlowInto) {
    val p = LocalPalette.current
    val lines = remember(x) { kr.itda.core.MemoText.steps(x.text) }
    T("어느 일정의 flow로 보낼까요", 20.sp, Modifier.padding(bottom = 8.dp), weight = FontWeight.Bold)
    lines.take(4).forEach { T("• ${it.text}", 14.sp, color = p.mut, lines = 1) }
    if (lines.size > 4) T("모두 ${lines.size}줄", 14.sp, color = p.mut)
    val picks = listOfNotNull(s.event(s.watching?.takeIf { it.second == x.tie.noteId }?.first)) + s.links.filter { it.noteId == x.tie.noteId }.mapNotNull { s.event(it.eventId) } +
        s.events.filter { !it.holiday && it.lastDay >= s.today && !s.past(it) }.sortedWith(compareBy({ it.day }, { it.start }))
    picks.distinctBy { it.id }.take(8).forEach { e ->
        Row(Modifier.fillMaxWidth().heightIn(min = 58.dp).tap { s.flowInto(lines, x.tie, e) }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Box(Modifier.size(3.dp, 36.dp).clip(RoundedCornerShape(2.dp)).background(p.of(e)))
            Column(Modifier.weight(1f)) { T(e.name, 16.sp, weight = FontWeight.Medium, lines = 1); T("${nearDay(e.day, s.today)} ${if (e.allDay) "종일" else clock(e.start)}", 12.sp, color = p.mut, lines = 1) }
            Icon(Glyph.FLOW, 19.dp, p.cal)
        }
    }
    Wide("새 일정 만들어서 넣기", Glyph.ADD, true, Modifier.padding(top = 6.dp)) { s.flowNew(lines, x.tie) }
}

// ---- 공책 속 달력

/** 그날의 공책이나 메모 */
private class Found(val note: Note?, val memo: Memo?, val why: String)
private fun found(s: CalState, books: Books, d: LocalDate): List<Found> {
    val out = LinkedHashMap<String, Found>()
    fun put(id: String, why: String) { val n = books.all?.get(id) ?: return; if (!n.trashed && id !in books.texts) out.getOrPut(id) { Found(n, null, why) } }
    s.on(d).filter { !it.holiday }.forEach { e -> s.links.filter { it.eventId == e.id }.forEach { put(it.noteId, (if (e.allDay) "" else clock(e.start) + " ") + e.name) } }
    s.links.filter { it.eventId == null && it.day == d }.forEach { put(it.noteId, "이 날에 이음") }
    books.live.forEach { if (dayOf(it.updatedAt) == d || dayOf(it.createdAt) == d) put(it.id, "이 날 씀") }
    s.memosOn(d).forEach { out[it.id] = Found(null, it, "메모") }
    return out.values.toList()
}

/** 날짜로 공책 찾기. 왼쪽에서 나온다. 태블릿에서는 골라도 열린 채로 있다 */
@Composable
fun BoxScope.BookFinder(s: CalState, wide: Boolean, onNew: (LocalDate) -> Unit) {
    val p = LocalPalette.current; val books = LocalBooks.current ?: return
    AnimatedVisibility(s.finder != null, enter = fadeIn(tween(200)), exit = fadeOut(tween(250))) { Box(Modifier.fillMaxSize().background(Color(0x66000000)).tap("닫기") { s.finder = null }) }
    AnimatedVisibility(s.finder != null, Modifier.align(Alignment.CenterStart), slideInHorizontally(tween(280, easing = Ease)) { -it }, slideOutHorizontally(tween(250, easing = Ease)) { -it }) {
        var last by remember { mutableStateOf(s.finder ?: s.today) }
        s.finder?.let { last = it }
        val d = last; val m = YearMonth.from(d)
        Column(Modifier.widthIn(max = 340.dp).fillMaxWidth(.88f).fillMaxHeight().background(p.bg).hold().pointerInput(Unit) {
            var sum = 0f
            detectHorizontalDragGestures({ sum = 0f }) { _, x -> sum += x; if (sum < -60.dp.toPx()) s.finder = null }
        }.verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 20.dp)) {
            fun month(to: YearMonth) { s.finder = if (to == YearMonth.from(s.today)) s.today else to.atDay(1) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                T(if (m.year == s.today.year) "${m.monthValue}월" else "${m.year}년 ${m.monthValue}월", 20.sp, Modifier.weight(1f).padding(start = 6.dp), weight = FontWeight.Bold)
                IconTap(Glyph.LEFT, "앞 달", size = 18.dp) { month(m.minusMonths(1)) }
                Box(Modifier.height(48.dp).tap { s.finder = s.today }.padding(horizontal = 8.dp), Alignment.Center) { T("오늘", 14.sp, color = p.note, weight = FontWeight.Bold) }
                IconTap(Glyph.RIGHT, "다음 달", size = 18.dp) { month(m.plusMonths(1)) }
            }
            val weeks = monthWeeks(m, s.prefs.mondayFirst)
            Row { weeks[0].forEach { T(nameOf(it), 12.sp, Modifier.weight(1f), p.mut, align = TextAlign.Center) } }
            weeks.forEach { w -> Row { w.forEach { x ->
                if (YearMonth.from(x) != m) Box(Modifier.weight(1f)) else {
                    val n = found(s, books, x).size; val on = x == d
                    Column(Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(12.dp)).background(if (on) p.noteB else Color.Transparent).tap { s.finder = x }.semantics(mergeDescendants = true) { contentDescription = dateText(x) + if (n > 0) ", ${n}개" else ""; selected = on }, Arrangement.Center, Alignment.CenterHorizontally) {
                        T("${x.dayOfMonth}", 15.sp, color = if (x == s.today) p.note else p.dateColor(x), weight = if (on || x == s.today) FontWeight.Bold else FontWeight.Normal, lines = 1)
                        Row(Modifier.height(6.dp).padding(top = 1.dp), Arrangement.spacedBy(3.dp)) { repeat(minOf(3, n)) { Box(Modifier.size(5.dp).clip(CircleShape).background(p.note)) } }
                    }
                }
            } } }
            val list = found(s, books, d)
            Row(Modifier.padding(start = 6.dp, end = 6.dp, top = 16.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                T("${dateText(d)} ${nameOf(d)}요일", 16.sp, Modifier.weight(1f), weight = FontWeight.Bold); T(if (list.isEmpty()) "쓴 것이 없어요" else "${list.size}개", 13.sp, color = p.mut)
            }
            val here = books.model.openIds()
            list.forEach { f ->
                val on = f.note?.id in here
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(12.dp)).background(if (on) p.s2 else Color.Transparent).tap {
                    if (f.memo != null) { s.finder = null; s.sheet = Sheet.MemoEdit(f.memo.id) }
                    else { s.side = null; if (!on) { s.written = f.note!!.id to d; books.model.openBook(f.note.id) }; if (!wide) s.finder = null }
                }.padding(6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    if (f.note != null) NoteFace(books.model, f.note, f.note.id in books.texts, Modifier.size(28.dp, 36.dp)) else Box(Modifier.size(28.dp, 36.dp).background(p.slip).border(1.dp, p.ln))
                    Column(Modifier.weight(1f)) { T(f.note?.let(books::name) ?: f.memo!!.title, 15.sp, weight = FontWeight.Medium, lines = 1); T(f.why, 12.sp, color = p.mut, lines = 1) }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp).height(48.dp).clip(RoundedCornerShape(12.dp)).background(p.noteB).tap { onNew(d) }.padding(horizontal = 14.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Icon(Glyph.ADD, 18.dp, p.note); T("이 날 새 노트", 15.sp, color = p.note, weight = FontWeight.Bold) }
        }
    }
}
