package kr.itda.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import kr.itda.core.Tie
import kr.itda.core.Tied
import kr.itda.core.nearDay
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.LocalBooks
import kr.itda.ui.cal.Sheet
import kr.itda.ui.cal.Target
import kr.itda.ui.cal.TieCard
import kr.itda.ui.cal.tieOpener
import kr.itda.ui.cal.tiedTitle
import kr.itda.ui.tap
import kr.ocrnote.ui.note.NoteFace
import kr.ocrnote.ui.note.displayTitle

/** Home의 이음 쪽. 오늘의 판, 최근에 이은 것, 많이 이어진 노트, 안 이은 노트 */
@Composable
internal fun HomeTies(s: CalState, wide: Boolean) {
    val p = LocalPalette.current; val books = LocalBooks.current; val open = tieOpener(s)
    val today = (listOf(Target(day = s.today)) + s.on(s.today).filter { !it.holiday }.map { Target(it.id) }).map { it to s.ties(it) }.filter { it.second.isNotEmpty() }
    val made = s.links.filter { books?.lost(it) != true && (it.memoId == null || s.memo(it.memoId) != null) && (it.eventId == null || s.event(it.eventId) != null) }.sortedByDescending { it.order }
    val counts = made.flatMap { listOfNotNull(it.noteId, it.to?.noteId) }.groupingBy { it }.eachCount()
    val notes = books?.live.orEmpty().filter { it.id !in books!!.texts }
    val loose = notes.filter { it.id !in counts }
    var all by remember { mutableStateOf(false) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        @Composable
        fun board() = Column {
            Head("오늘의 판")
            if (today.isEmpty()) Help("오늘 일정이나 날짜에 이은 것이 여기에 펼쳐져요.")
            else {
                val most = today.maxBy { it.second.size }; val cards = (most.second + today.filter { it !== most }.flatMap { it.second }).distinctBy { it.id }
                Mini(cards) { s.openBoard(most.first) }
                // 판이 여럿이면 어느 판인지 골라 연다
                today.sortedByDescending { it.second.size }.forEach { (t, l) ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).tap("판 펼쳐 보기") { s.openBoard(t) }, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                        T(s.event(t.eventId)?.name ?: "오늘 날짜", 15.sp, Modifier.weight(1f), weight = FontWeight.Medium, lines = 1); T("이음 ${l.size}", 13.sp, color = p.mut); Icon(Glyph.RIGHT, 17.dp, p.mut)
                    }
                }
            }
        }
        @Composable
        fun recent() { if (made.isNotEmpty()) Column {
            Head("최근에 이은 것")
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                made.distinctBy { Triple(it.noteId, it.pageId, it.area) }.take(12).forEach { x ->
                    Column(Modifier.width(118.dp).tap { x.memoId?.let { s.sheet = Sheet.MemoEdit(it) } ?: open(x) }) {
                        TieCard(x, Modifier.fillMaxWidth().aspectRatio(1.3f)); T(tiedTitle(x), 13.sp, Modifier.padding(top = 6.dp), weight = FontWeight.Medium, lines = 1); T("${s.placeName(x)}에 이음", 12.sp, color = p.mut, lines = 1)
                    }
                }
            }
        } }
        @Composable
        fun many() { val l = notes.filter { (counts[it.id] ?: 0) > 0 }.sortedByDescending { counts[it.id] }.take(5); if (l.isNotEmpty()) Column {
            Head("많이 이어진 노트")
            l.forEach { n -> Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).topLine().tap { books?.open?.invoke(Tie("", n.id, null, 0, n.displayTitle, false, 0)) }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                books?.let { NoteFace(it.model, n, n.id in it.texts, Modifier.size(32.dp, 42.dp)) }; T(books?.name(n) ?: n.displayTitle, 16.sp, Modifier.weight(1f), weight = FontWeight.Medium, lines = 1)
                Row(Modifier.heightIn(min = 48.dp).tap { s.sheet = Sheet.Knots(n.id, false) }.semantics(mergeDescendants = true) { contentDescription = "${books?.name(n) ?: n.displayTitle} 이음 ${counts[n.id]}개 보기" }.padding(horizontal = 8.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) { Icon(Glyph.TIE, 16.dp, p.cal); T("${counts[n.id]}", 14.sp, color = p.cal, weight = FontWeight.Bold) }
            } }
        } }
        @Composable
        fun rest() = Column {
            Head("안 이은 노트")
            if (books?.all != null && loose.isEmpty()) Help(if (notes.isEmpty()) "아직 노트가 없어요." else "모두 이었어요.")
            (if (all) loose else loose.take(5)).forEach { n -> Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).topLine(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Row(Modifier.weight(1f).tap { books?.open?.invoke(Tie("", n.id, null, 0, n.displayTitle, false, 0)) }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    books?.let { NoteFace(it.model, n, n.id in it.texts, Modifier.size(32.dp, 42.dp)) }
                    Column { T(books?.name(n) ?: n.displayTitle, 16.sp, weight = FontWeight.Medium, lines = 1); T(nearDay(Instant.ofEpochMilli(n.updatedAt).atZone(ZoneId.systemDefault()).toLocalDate(), s.today), 12.sp, color = p.mut) }
                }
                Row(Modifier.height(44.dp).clip(RoundedCornerShape(12.dp)).background(p.calB).tap { s.sheet = Sheet.PlaceBook(listOf(Tie(UUID.randomUUID().toString(), n.id, null, 0, n.displayTitle, false, System.currentTimeMillis()))) }.semantics(mergeDescendants = true) { contentDescription = "${books?.name(n) ?: n.displayTitle} 잇기" }.padding(horizontal = 13.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) { Icon(Glyph.TIE, 16.dp, p.cal); T("잇기", 14.sp, color = p.cal, weight = FontWeight.Bold) }
            } }
            if (!all && loose.size > 5) Next("${loose.size}권 모두 보기", Glyph.DOWN) { all = true }
        }
        if (maxWidth >= 700.dp) Row(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 40.dp), Arrangement.spacedBy(28.dp)) {
            Column(Modifier.weight(1.2f)) { board(); recent() }; Column(Modifier.weight(1f)) { many(); rest() }
        } else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 40.dp)) { board(); recent(); many(); rest() }
    }
}

@Composable
private fun Head(t: String) = T(t, 17.sp, Modifier.padding(top = 18.dp, bottom = 10.dp), weight = FontWeight.Bold)

/** 판을 작게 줄인 모습. 누르면 펼친다 */
@Composable
private fun Mini(l: List<Tied>, open: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(p.s2).border(1.dp, p.ln, RoundedCornerShape(18.dp)).tap(onClick = open).semantics(mergeDescendants = true) { contentDescription = "오늘의 판 펼쳐 보기" }.padding(12.dp), Arrangement.spacedBy(10.dp)) {
        repeat(3) { k -> Column(Modifier.weight(1f), Arrangement.spacedBy(10.dp)) { l.take(6).filterIndexed { i, _ -> i % 3 == k }.forEachIndexed { i, x -> TieCard(x, Modifier.fillMaxWidth().aspectRatio(if ((i + k) % 2 == 0) 1.05f else 1.45f)) }; if (l.size <= k) Spacer(Modifier.height(1.dp)) } }
    }
}
