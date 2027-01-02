package kr.itda.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kotlinx.coroutines.launch
import kr.itda.core.Scene
import kr.itda.core.daily
import kr.itda.core.months
import kr.itda.data.Finder
import kr.itda.data.Sights
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.cal.Wide
import kr.itda.ui.cal.dateText
import kr.itda.ui.tap
import kr.ocrnote.ui.photo.ShelfPhoto

/** 그림 없는 곳에서 고른 것. 처음에는 아무것도 고르지 않는다 */
internal class PlainPick { var on by mutableStateOf<Set<String>>(emptySet()); var open by mutableStateOf(false); var often by mutableStateOf(false); var most by mutableIntStateOf(30); var big by mutableStateOf<Pair<Finder.Bared, String>?>(null)
    fun flip(k: String) { on = if (k in on) on - k else on + k } }

/** 접힌 카드. 펼쳐야 보이고, 고른 곳만 풍경첩에 적는다. 여러 달에 걸쳐 거듭 간 곳은 맨 아래에 따로 접어 둔다 */
@Composable
internal fun PlainFound(v: Sights, f: Finder, l: List<Finder.Bared>, asked: Map<Set<String>, List<ShelfPhoto>>, x: PlainPick, today: LocalDate, scroll: ScrollState) { val p = LocalPalette.current; if (l.isEmpty()) return; val scope = rememberCoroutineScope(); var top by remember { mutableIntStateOf(0) }
    val (often, rows) = remember(l) { l.partition { it.guess.daily() } }; val picked = rows.count { it.guess.sight in x.on }; val turn by animateFloatAsState(if (x.open) 180f else 0f, label = "turn"); val off = often.mapTo(HashSet()) { it.guess.sight }
    Column(Modifier.fillMaxWidth().onPlaced { top = it.positionInParent().y.toInt() }.padding(vertical = 12.dp).clip(RoundedCornerShape(18.dp)).background(p.calB)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 68.dp).tap(if (x.open) "접기" else "펼치기") { x.open = !x.open; if (x.open) scope.launch { kotlinx.coroutines.delay(180); scroll.animateScrollTo(top) } }.semantics(mergeDescendants = true) { stateDescription = if (x.open) "펼침" else "접힘" }.padding(12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(p.cal), Alignment.Center) { Icon(Glyph.PIN, 22.dp, p.bg) }
            Column(Modifier.weight(1f)) { T("그림 없는 곳에서도 찾았어요", 15.5.sp, weight = FontWeight.Bold, lines = 1); T(if (rows.isEmpty()) "자주 가는 곳 ${often.size}곳" else if (picked > 0) "${rows.size}곳 가운데 ${picked}곳을 골랐어요" else "관광 명소 ${rows.size}곳 · 사진 ${rows.sumOf { it.guess.photos }}장", 13.5.sp, color = p.mut, lines = 1) }; Box(Modifier.rotate(turn)) { Icon(Glyph.DOWN, 18.dp, p.mut) } }
        AnimatedVisibility(x.open) { Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 8.dp)) {
            if (rows.isNotEmpty()) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { T("다녀온 곳만 골라 주세요", 14.sp, Modifier.weight(1f), p.mut, lines = 1); val all = rows.mapTo(HashSet()) { it.guess.sight }; val full = picked == rows.size; Act(if (full) "모두 끄기" else "모두 고르기") { x.on = if (full) x.on - all else x.on + all } }
            asked.forEach { (pair, l) -> val a = v.find(pair.first()); val b = v.find(pair.last()); if (a != null && b != null && pair.none { it in off }) key(pair) { Ask(f, a, b, l) } }
            rows.take(x.most).forEach { g -> v.find(g.guess.sight)?.let { s -> key(s.key) { PlainRow(v, f, g, s, s.key in x.on, today, { x.big = g to s.name }) { x.flip(s.key) } } } }
            if (rows.size > x.most) Wide("${minOf(30, rows.size - x.most)}곳 더 보기", Glyph.DOWN, false) { x.most += 30 }
            if (often.isNotEmpty()) { Spacer(Modifier.padding(top = 6.dp).fillMaxWidth().height(1.dp).background(p.ln)); val t by animateFloatAsState(if (x.often) 180f else 0f, label = "turn")
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).tap(if (x.often) "접기" else "펼치기") { x.often = !x.often }.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) { T("자주 가는 곳이라 뺐어요 ${often.size}곳", 14.sp, Modifier.weight(1f), p.mut, lines = 1); Box(Modifier.rotate(t)) { Icon(Glyph.DOWN, 15.dp, p.mut) } }
                AnimatedVisibility(x.often) { Column { T("여러 달에 걸쳐 거듭 간 곳이에요. 명소로 남기고 싶으면 넣어 주세요.", 13.5.sp, color = p.mut)
                    often.forEach { g -> v.find(g.guess.sight)?.let { s -> key(s.key) { Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Column(Modifier.weight(1f)) { T(s.name, 15.sp, lines = 1, weight = FontWeight.SemiBold); T("${g.guess.months()}달 동안 ${g.guess.visits.size}번", 13.sp, color = p.mut, lines = 1) }; Act(if (s.key in x.on) "빼기" else "넣기") { x.flip(s.key) } } } } } } } }
            T("이름과 자리: 한국관광공사", 12.5.sp, Modifier.padding(vertical = 6.dp), p.mut) } } } }

@Composable
private fun PlainRow(v: Sights, f: Finder, g: Finder.Bared, s: Scene, yes: Boolean, today: LocalDate, big: () -> Unit, flip: () -> Unit) { val p = LocalPalette.current; val d = g.guess.visits.last().date; val day = (if (d.year != today.year) "${d.year}년 " else "") + dateText(d); val b by thumb(f, g.pics.firstOrNull() ?: EMPTY)
    Row(Modifier.fillMaxWidth().heightIn(min = 68.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Box(Modifier.size(78.dp, 54.dp).clip(RoundedCornerShape(12.dp)).background(p.s2).tap("사진 크게 보기", onClick = big).semantics { contentDescription = "${s.name} 사진 ${g.guess.photos}장" }) { b?.let { Image(it, null, Modifier.fillMaxSize().alpha(if (yes) 1f else .72f), contentScale = ContentScale.Crop) }
            T("${g.guess.photos}장", 11.5.sp, Modifier.align(Alignment.BottomEnd).padding(4.dp).clip(RoundedCornerShape(7.dp)).background(Color(0x99000000)).padding(5.dp, 1.dp), Color.White, FontWeight.SemiBold, 1) }
        Row(Modifier.weight(1f).tap(if (yes) "끄기" else "고르기", onClick = flip).semantics(mergeDescendants = true) { selected = yes }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { T(s.name, 15.5.sp, weight = FontWeight.SemiBold, lines = 1); T(listOfNotNull(if (g.guess.visits.size > 1) "${g.guess.visits.size}번 다녀옴" else day, g.near?.let { if (it < 10) "바로 그 자리" else "${it}m 거리에서" }).joinToString(" · "), 13.5.sp, color = p.mut, lines = 1); T(listOfNotNull(s.area.ifEmpty { null }, v.kind(s)).joinToString(" · "), 13.sp, color = p.mut, lines = 1) }
            Tick(yes) } } }
private val EMPTY = ShelfPhoto(-1, android.net.Uri.EMPTY, "", 1, 1, "", "")

/** 고름 표시 */
@Composable
internal fun Tick(yes: Boolean) { val p = LocalPalette.current; Box(Modifier.size(26.dp).border(1.8.dp, if (yes) p.cal else p.mut, RoundedCornerShape(8.dp)).background(if (yes) p.cal else Color.Transparent, RoundedCornerShape(8.dp)), Alignment.Center) { if (yes) Icon(Glyph.OK, 16.dp, p.bg, 2.4f) } }
