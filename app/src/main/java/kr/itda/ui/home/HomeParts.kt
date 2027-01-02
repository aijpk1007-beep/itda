package kr.itda.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kr.itda.core.town
import kr.itda.core.zone
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Sheet
import kr.itda.ui.ieum.LocalIeum
import kr.itda.ui.ieum.TRIP
import kr.itda.ui.ieum.ago
import kr.itda.ui.ieum.blank
import kr.itda.ui.ownSide
import kr.itda.ui.tap

/** 바로 가기 네 개. 이름 아래에 지금 어떤지를 한 마디로 적는다 */
@Composable
internal fun Ways(s: CalState, due: Int, side: Dp, /** 넓은 칸이라 그림과 글을 옆으로 둔다 */ long: Boolean, study: () -> Unit) { val p = LocalPalette.current; val i = LocalIeum.current ?: return; val v = LocalSights.current; val now = s.today.toEpochDay()
    val trips = v?.trips.orEmpty(); val next = trips.filter { it.lastDay >= now }.minByOrNull { it.day }
    val trip = if (next == null) v?.all?.count { v.counts(it.key) }?.takeIf { it > 0 }?.let { "가본 곳 $it" } ?: "둘러보기" else if (next.day > now) "${next.day - now}일 뒤" else "여행 중"
    val work = i.live.count { !it.id.startsWith(TRIP) && !it.blank() }; val pad = i.pad
    class Way(val g: Glyph, val name: String, val say: String, val c: Int, val go: () -> Unit)
    val l = listOf(
        Way(Glyph.PICTURE, "여행·풍경첩", trip, 4) { if (i.id != null) i.close(); i.going = true; i.linking = false; s.tab = 4 }, Way(Glyph.CASE, "프로젝트", if (work > 0) "${work}개" else "시작하기", 4) { if (i.id != null) i.close(); i.going = false; i.linking = false; s.tab = 4 },
        Way(Glyph.PAD, "낙서장", if (pad.empty) "비어 있음" else "${ago(pad.last, s.today)} 적음", 4) { if (!pad.open) pad.toggle() }, Way(Glyph.LOOP, "복습", if (due > 0) "오늘 ${due}개" else "없음", 2, study))
    Row(Modifier.fillMaxWidth().padding(start = side, end = side, top = 14.dp), Arrangement.spacedBy(8.dp)) { l.forEachIndexed { k, w -> val c = p.tabs[w.c]; val m = Modifier.clip(RoundedCornerShape(18.dp)).background(p.tabsB[w.c]).tap("열기", onClick = w.go).semantics(mergeDescendants = true) { }
        if (long) Row(Modifier.weight(1f).then(m).heightIn(min = 62.dp).padding(horizontal = 14.dp), Arrangement.spacedBy(11.dp), Alignment.CenterVertically) { Icon(w.g, 23.dp, c); Column(Modifier.weight(1f)) { T(w.name, 15.sp, weight = FontWeight.SemiBold, lines = 1); T(w.say, 13.sp, color = c, weight = FontWeight.Medium, lines = 1) } }
        else Column(Modifier.weight(if (k == 0) 1.24f else 1f).then(m).padding(horizontal = 3.dp, vertical = 10.dp), Arrangement.spacedBy(2.dp), Alignment.CenterHorizontally) { Icon(w.g, 22.dp, c); T(w.name, 13.sp, Modifier.padding(top = 3.dp), weight = FontWeight.SemiBold, lines = 1, tight = true); T(w.say, 13.sp, color = c, weight = FontWeight.Medium, lines = 1, tight = true) } } } }

/** 가고 싶은 곳으로 담은 명소 */
@Composable
internal fun Wants(s: CalState, big: Boolean, side: Dp) { val p = LocalPalette.current; val v = LocalSights.current ?: return; val l = v.all.filter { v[it.key].want }; val w = if (big) 250.dp else 154.dp
    Column(Modifier.fillMaxWidth().padding(top = 14.dp)) { Box(Modifier.padding(horizontal = side)) { Heading("가고 싶은 곳", l.size.takeIf { it > 0 }, "풍경첩") { s.sheet = Sheet.Album() } }
        if (l.isEmpty()) T("풍경첩에서 가고 싶은 곳을 담으면 여기에 모여요", 14.sp, Modifier.padding(start = side, end = side, bottom = 8.dp), p.mut)
        else Row(Modifier.fillMaxWidth().ownSide().padding(horizontal = side, vertical = 2.dp), Arrangement.spacedBy(12.dp)) { l.take(20).forEach { x -> key(x.key) { Column(Modifier.width(w).tap("자세히") { s.sheet = Sheet.Album(open = x.key) }.semantics(mergeDescendants = true) { }) {
            Box(Modifier.fillMaxWidth().height(w * .57f).clip(RoundedCornerShape(14.dp)).background(p.s2), Alignment.Center) { if (v.pictured(x)) SightFace(x, Modifier.fillMaxWidth().height(w * .57f)) else Icon(Glyph.PIN, 24.dp, p.mut) }
            T(x.name, 15.sp, Modifier.padding(top = 7.dp), weight = FontWeight.SemiBold, lines = 1); T(listOf(x.region, x.town).filter { it.isNotEmpty() }.joinToString(" ").ifEmpty { x.area }, 13.sp, color = p.mut, lines = 1) } } } } } }

/** 보고 있는 동네의 명소 지도. 움직이지 않는 작은 지도이고, 누르면 풍경첩의 지도가 열린다 */
@Composable
internal fun LittleMap(s: CalState, big: Boolean, side: Dp) { val p = LocalPalette.current; val v = LocalSights.current ?: return; val one = s.prefs.joined; val zone = hereZone(v, LocalWeather.current, null, one) ?: v.all.firstOrNull { it.file == null }?.zone(one) ?: return
    val l = remember(v.all, zone, one) { v.all.filter { it.file == null && it.zone(one) == zone } }; fun open() { if (!s.prefs.charted) s.set(s.prefs.copy(charted = true)); s.sheet = Sheet.Album() }
    Column(Modifier.fillMaxWidth().padding(start = side, end = side, top = 14.dp)) { Heading("명소 지도", more = "크게", onMore = ::open)
        Box(Modifier.fillMaxWidth().height(if (big) 270.dp else 150.dp).clip(RoundedCornerShape(20.dp))) { MapPeek(s, v, l); Box(Modifier.matchParentSize().tap("지도 열기", onClick = ::open).semantics { contentDescription = "$zone 명소 지도" })
            T("$zone ${l.count { v.counts(it.key) }}/${l.size}", 14.sp, Modifier.align(Alignment.BottomStart).padding(10.dp).clip(RoundedCornerShape(13.dp)).background(p.bg).padding(horizontal = 13.dp, vertical = 7.dp), weight = FontWeight.SemiBold, lines = 1)
            T("© OpenStreetMap 기여자, Overture Maps", 9.5.sp, Modifier.align(Alignment.TopEnd).padding(8.dp, 5.dp), androidx.compose.ui.graphics.Color(0xFF5B7480), lines = 1) } } }
