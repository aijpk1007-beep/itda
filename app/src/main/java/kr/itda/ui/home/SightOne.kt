package kr.itda.ui.home

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kr.itda.core.Scene
import kr.itda.core.Trip
import kr.itda.core.plain
import kr.itda.core.zone
import kr.itda.data.Sights
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.LocalPalette
import kr.itda.ui.Segments
import kr.itda.ui.T
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Notice
import kr.itda.ui.cal.Sheet
import kr.itda.ui.cal.Wide
import kr.itda.ui.ieum.Find
import kr.itda.ui.ieum.into
import kr.itda.ui.settings.Flip
import kr.itda.ui.tap
import kr.ocrnote.ui.note.rememberPhotoPick
import kr.ocrnote.ui.note.savePhoto

/** 내 그림을 골라 가로 3, 세로 1로 담는다. 고른 것의 이름과 땅의 줄을 준다 */
@Composable
private fun rememberPicture(v: Sights, say: (String) -> Unit, got: (String, Double?) -> Unit): () -> Unit { val c = LocalContext.current; val scope = rememberCoroutineScope()
    val pick = rememberPhotoPick(say) { u -> scope.launch { say("그림을 담는 중"); val f = File(c.cacheDir, "sight-pick.jpg")
        val r = if (savePhoto(c, u.first(), f)) withContext(Dispatchers.IO) { runCatching { BitmapFactory.decodeFile(f.path).also { f.delete() }?.let { v.store(it, .5f) } }.getOrNull() } else null
        if (r == null) say("그림을 읽지 못했어요") else { say(""); got(r.first, r.second) } } }
    return { pick.gallery() } }

/** 명소의 그림들. 손가락을 따라 옆으로 넘기고, 끝에서 처음으로 이어진다. 때(낮, 노을, 밤)는 넘겨도 그대로다 */
@Composable
private fun Looks(s: CalState, v: Sights, x: Scene, hour: Hour) { val p = LocalPalette.current; val day = s.today; val now = v.looks(x); val first = v[x.key].face; var seen by remember(x.key) { mutableStateOf<String?>(null) }; var say by remember { mutableStateOf("") }
    // 대표를 바꿔도 보고 있는 동안에는 순서를 그대로 둔다
    val l = remember(x.key, now.map { it.key }.toSet()) { now }.map { k -> now.first { it.key == k.key } }; if (l.size == 1) { Look(l[0], day, hour, Modifier); return }
    val swap = rememberPicture(v, { say = it }) { f, line -> val was = seen ?: l[0].key; val undo = v.swap(x, was, f, line); seen = f; s.notice = Notice("그림을 바꿨어요", undo = undo) }
    key(l.map { it.key }) { val n = l.size; val pager = rememberPagerState(n * 1000 + l.indexOfFirst { it.key == seen }.coerceAtLeast(0)) { n * 2000 }; val at = pager.currentPage % n; val one = l[at]; val mark = one.key == first; LaunchedEffect(one.key) { seen = one.key }
        HorizontalPager(pager, Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).semantics { stateDescription = "그림 ${n}장 가운데 ${at + 1}번째" }, beyondViewportPageCount = 1, pageSpacing = 10.dp) { i -> Look(l[i % n], day, hour, Modifier, i == pager.currentPage) }
        Row(Modifier.fillMaxWidth().height(28.dp), Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) { l.indices.forEach { i -> Box(Modifier.size(if (i == at) 9.dp else 7.dp).clip(CircleShape).background(if (i == at) p.cal else p.mut.copy(alpha = .35f))) } }
        Row(Modifier.padding(bottom = 2.dp), Arrangement.spacedBy(8.dp)) { Big(if (mark) "대표" else "대표로", if (mark) Glyph.OK else null, mark) { v.face(x.key, if (mark) null else one.key) }
            val before = v.before(x, one.key); Big(if (before != null) "원래 그림으로" else "바꾸기", null, false) { if (before != null) { val undo = v.unswap(x, one.key); seen = before; s.notice = Notice("원래 그림으로 돌렸어요", undo = undo) } else { seen = one.key; swap() } }
            Big("빼기", null, false) { val undo = v.hide(x, listOf(one.key)); if (undo != null) { seen = l[(at + 1) % n].key; s.notice = Notice("그림을 뺐어요. 그림 정리에서 다시 넣을 수 있어요", undo = undo) } } }
        if (say.isNotEmpty()) T(say, 14.sp, Modifier.padding(top = 6.dp), p.cal, FontWeight.Bold) } }

/** 그림 정리: 나란히 놓고 겹치는 구도를 골라 빼고, 뺀 그림은 아래에 남는다 */
@Composable
internal fun ColumnScope.Tidy(s: CalState, v: Sights, x: Scene, back: () -> Unit) { val p = LocalPalette.current; val l = v.looks(x); val face = v[x.key].face; val gone = v.gone(x); var on by remember { mutableStateOf<Set<String>>(emptySet()) }; var say by remember { mutableStateOf("") }; var into by remember { mutableStateOf<String?>(null) }; val picked = on.intersect(l.mapTo(HashSet()) { it.key })
    val pick = rememberPicture(v, { say = it }) { f, line -> val t = into; val undo = if (t == null) v.addPic(x, f, line) else v.swap(x, t, f, line); on = emptySet(); s.notice = Notice(if (t == null) "내 그림을 더했어요" else "그림을 바꿨어요", undo = undo) }
    Top("그림 정리", back); Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) { T("${x.name}. 뺄 그림을 골라 한 번에 빼요.", 14.5.sp, Modifier.padding(bottom = 10.dp), p.mut)
        BoxWithConstraints(Modifier.fillMaxWidth()) { val n = if (maxWidth < 300.dp) 1 else if (maxWidth < 560.dp) 2 else 3; Column(verticalArrangement = Arrangement.spacedBy(9.dp)) { l.chunked(n).forEach { r -> Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) { r.forEach { k -> key(k.key) { val yes = k.key in picked
            Box(Modifier.weight(1f).aspectRatio(1.9f).clip(RoundedCornerShape(14.dp)).then(if (yes) Modifier.border(3.dp, p.cal, RoundedCornerShape(14.dp)) else Modifier).background(p.s2).tap { on = if (yes) on - k.key else on + k.key }.semantics(mergeDescendants = true) { selected = yes; contentDescription = "${x.name} 그림 ${l.indexOf(k) + 1}" }) { SightFace(k, Modifier.fillMaxSize(), just = true)
                if (k.key == face) T("대표", 12.5.sp, Modifier.align(Alignment.TopStart).padding(7.dp).clip(RoundedCornerShape(9.dp)).background(p.cal).padding(8.dp, 3.dp), p.bg, FontWeight.Bold, 1)
                Box(Modifier.align(Alignment.TopEnd).padding(7.dp).size(25.dp).clip(CircleShape).background(if (yes) p.cal else Color(0x66FFFFFF)).border(2.dp, Color.White, CircleShape), Alignment.Center) { if (yes) Icon(Glyph.OK, 14.dp, p.bg) }
                if (yes) Box(Modifier.fillMaxSize().border(3.dp, p.cal, RoundedCornerShape(14.dp))) } } }; repeat(n - r.size) { Spacer(Modifier.weight(1f)) } } } } }
        Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(8.dp)) { if (picked.size == 1) Big("바꾸기", Glyph.PICTURE, false) { into = picked.first(); pick() }
            Big(if (picked.isEmpty()) "뺄 그림을 골라 주세요" else "${picked.size}장 빼기", if (picked.isEmpty()) null else Glyph.TRASH, picked.isNotEmpty()) { if (picked.isNotEmpty()) { val undo = v.hide(x, picked); if (undo == null) say = "한 장은 남겨야 해요" else { say = ""; on = emptySet(); s.notice = Notice("그림 ${picked.size}장을 뺐어요", undo = undo) } } } }
        if (say.isNotEmpty()) T(say, 14.sp, Modifier.padding(top = 8.dp), p.cal, FontWeight.Bold)
        if (gone.isNotEmpty()) { Sub("뺀 그림 ${gone.size}"); gone.forEach { k -> key(k.key) { Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { SightFace(k, Modifier.size(92.dp, 48.dp).clip(RoundedCornerShape(11.dp)), true, just = true); Spacer(Modifier.weight(1f)); Act("되돌리기") { v.unhide(x, k.key) } } } } }
        if (v[x.key].pics.orEmpty().lines().count { it.isNotBlank() } < 8) Next("내 그림 더하기", Glyph.ADD) { into = null; pick() }
        if (v.touched(x)) Next("처음 그림으로", Glyph.LOOP) { val undo = v.fresh(x); on = emptySet(); say = ""; s.notice = Notice("처음 그림으로 돌렸어요", undo = undo) }
        Help("뺀 그림은 지우지 않고 감춰 두어서 언제든 되돌릴 수 있어요. 가본 날과 사진은 그대로예요.") } }

/** 여행에 넣기: 다가오는 여행의 하루, 새 여행, 일정 */
@Composable
private fun IntoTrip(s: CalState, v: Sights, x: Scene) { val p = LocalPalette.current; val i = kr.itda.ui.ieum.LocalIeum.current; var on by remember(x.key) { mutableStateOf<String?>(null) }; val l = v.trips.filter { it.lastDay >= s.today.toEpochDay() }.sortedBy { it.day }
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(18.dp)).background(p.s2).padding(14.dp, 6.dp)) {
        if (i != null) l.forEach { t -> key(t.id) { val n = (t.lastDay - t.day).toInt() + 1; Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).tap { if (n == 1) i.into(t, x, 0) else on = if (on == t.id) null else t.id }.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { T(t.name, 15.5.sp, weight = FontWeight.SemiBold, lines = 1); T(tripSpan(t), 13.sp, color = p.mut, lines = 1) }; Icon(if (n == 1) Glyph.ADD else Glyph.DOWN, 16.dp, p.mut) }
            if (on == t.id) Column(Modifier.padding(bottom = 8.dp)) { Chips((0 until n).map { it to "${it + 1}일째" }, -1) { k -> i.into(t, x, k); on = null } } } }
        if (i != null) Next("새 여행 만들기", Glyph.ADD) { s.sheet = Sheet.TripEdit(region = x.zone(s.prefs.joined).ifEmpty { null }, sight = x.key) }
        Next("일정으로 적기", Glyph.CALENDAR) { s.sheet = null; s.create(); s.draft = s.draft?.let { val e = it.event.copy(name = x.name); it.copy(event = e, from = e) } } } }

/** 가본 곳으로 적거나 뺀다. 명소 화면과 지도가 함께 쓴다 */
internal fun beenTo(s: CalState, v: Sights, f: kr.itda.data.Finder?, x: Scene) { if (!v[x.key].been) return v.visit(x.key); val went = v.visits(x.key); val undo = v.leave(x.key); went.filter { it.count > 0 }.forEach { f?.refuse(x.key, it.day) }; if (went.isNotEmpty()) s.notice = Notice("다녀온 날 ${went.size}번을 함께 뺐어요", undo = undo) }

@Composable
internal fun ColumnScope.SightOne(s: CalState, v: Sights, x: Scene, back: () -> Unit, tidy: () -> Unit, tour: (String) -> Unit, edit: (String) -> Unit) { val c = LocalContext.current; val f = LocalFinder.current; val put = LocalSightPhotos.current; val went = v.visits(x.key); val p = LocalPalette.current; val r = v[x.key]; val pinned = s.prefs.hung == x.key; val own = v.own(x); /** 이름과 자리만 있는 곳 */ val bare = x.plain && !v.pictured(x)
    var big by remember(x.key) { mutableStateOf<Pair<List<Long>, Int>?>(null) }; val b = big; val scroll = rememberScrollState()
    if (b != null && f != null) { BackHandler { big = null }; PhotoBig(s, v, f, b.first, b.second, x.name, x) { big = null }; return }
    var hour by remember(x.key) { mutableStateOf(Hour.DAY) }; var dating by remember(x.key) { mutableStateOf<YearMonth?>(null) }; var trips by remember(x.key) { mutableStateOf(false) }; var more by remember(x.key) { mutableStateOf(false) }
    Top(x.name, back) { if (v.pictured(x)) Box(Modifier.heightIn(min = 44.dp).tap(onClick = tidy).padding(start = 10.dp), Alignment.Center) { T("그림 정리", 15.sp, color = p.cal, weight = FontWeight.Bold, lines = 1) } }; Column(Modifier.weight(1f, false).verticalScroll(scroll).padding(bottom = 20.dp)) {
        T(x.area.ifEmpty { "자리는 적지 않았어요" } + (v.kind(x)?.let { " · $it" } ?: "") + if (r.been && went.any { it.count > 0 }) " · ${went.size}번 다녀옴 · 사진 ${went.sumOf { it.count }}장" else "", 15.sp, Modifier.padding(bottom = 10.dp), p.mut); if (!bare) { Looks(s, v, x, hour); Segments(Hour.entries.map { it to it.label }, hour, Modifier.fillMaxWidth().padding(top = 10.dp), true) { hour = it } }
        if (v.lacks(x)) { Spacer(Modifier.height(12.dp)); SceneryRow() }
        Row(Modifier.padding(top = 14.dp), Arrangement.spacedBy(8.dp)) { Big("가본 곳", null, r.been) { dating = null; beenTo(s, v, f, x) }; Big("가고 싶은 곳", null, r.want) { v.want(x.key) }
            Big("내 명소", null, own) { if (x.file != null) s.notice = Notice("직접 만든 명소예요. 더 보기에서 지울 수 있어요") else v.keep(x.key) } }
        // 한 줄 메모. 적기를 멈추면 저장한다
        var memo by remember(x.key) { mutableStateOf(r.memo.orEmpty()) }; val last by rememberUpdatedState(memo); val keep = { if (v.find(x.key) != null) v.memo(x.key, last) }; LaunchedEffect(memo) { kotlinx.coroutines.delay(700); keep() }; DisposableEffect(x.key) { onDispose { keep() } }
        Spacer(Modifier.height(12.dp)); Find(memo, "한 줄 메모 (주차는 뒤쪽이 편함)", slim = true) { memo = it.replace('\n', ' ').take(80) }
        T(if (went.isNotEmpty()) "다녀온 날" else if (r.been) "날짜는 적지 않았어요" else if (r.quiet) "묻지 않는 곳이에요" else "아직 안 가봤어요", 17.sp, Modifier.padding(top = 20.dp, bottom = 2.dp), weight = FontWeight.Bold)
        if (went.isNotEmpty()) Visits(s, v, f, x, went, { l, n -> big = l to n }, tour)
        val m = dating; if (!r.quiet || r.been) { if (m == null) Next(if (went.isEmpty()) "다녀온 날 적기" else "다녀온 날 더 적기", Glyph.CALENDAR) { dating = YearMonth.from(s.today) } else MonthPick(s, m, { dating = it }) { d -> if (d > s.today) s.notice = Notice("아직 오지 않은 날이에요") else { v.went(x.key, d); dating = null } } }
        Next("여행에 넣기", if (trips) Glyph.UP else Glyph.PIN) { trips = !trips }; if (trips) IntoTrip(s, v, x)
        Next(if (more) "접기" else "더 보기", if (more) Glyph.UP else Glyph.DOWN) { more = !more }
        if (more) { if (x.plain) { val pic = rememberPicture(v, { if (it.isNotEmpty()) s.notice = Notice(it) }) { file, line -> val undo = v.addPic(x, file, line); s.notice = Notice("내 그림을 넣었어요", undo = undo) }; if (bare) Next("내 그림 넣기", Glyph.PICTURE) { pic() } }
            if (!bare) Next(if (pinned) "Home에서 내리기" else "Home에 걸어 두기", Glyph.HOUSE) { s.set(s.prefs.copy(hung = if (pinned) "" else x.key)) }; if (pinned) Help("Home의 풍경만 이 그림이에요. 온도와 날씨는 보는 동네 그대로예요.")
            if (f != null && put != null && !r.quiet) Next("사진 넣기", Glyph.PICTURE) { put(x) }
            if (x.lat != null && x.lon != null) Next("지도 앱으로 열기", Glyph.GO) { val at = "${x.lat},${x.lon}"; if (runCatching { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$at?q=$at(${Uri.encode(x.name)})")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isFailure) s.notice = Notice("지도 앱을 찾지 못했어요") }
            Flip("여기는 묻지 않기", r.quiet, "늘 있는 곳에 켜세요. 왔는지 묻지 않고, 가본 곳으로 세지 않아요.") { v.quiet(x.key) }
            if (x.plain) Help("이름과 자리는 한국관광공사의 관광 정보예요.")
            if (x.file != null) { Next("고치기", Glyph.PEN) { edit(x.key) }; Next("내 명소에서 지우기", Glyph.TRASH) { back(); val undo = v.remove(x.key); if (pinned) s.set(s.prefs.copy(hung = "")); s.notice = Notice("${x.name} 명소를 지웠어요") { undo(); if (pinned) s.set(s.prefs.copy(hung = x.key)) } } } }
    } }
