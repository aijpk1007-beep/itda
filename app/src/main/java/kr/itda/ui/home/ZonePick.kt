package kr.itda.ui.home

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.itda.core.CITIES
import kr.itda.core.DOS
import kr.itda.core.JOINED
import kr.itda.core.Scene
import kr.itda.core.apart
import kr.itda.core.rezone
import kr.itda.core.town
import kr.itda.core.townWord
import kr.itda.core.within
import kr.itda.core.plain
import kr.itda.core.zone
import kr.itda.data.Sights
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.cal.CalState
import kr.itda.ui.ieum.Find
import kr.itda.ui.settings.Flip
import kr.itda.ui.tap

internal const val OWN = "내 명소"
/** 지금 있는 곳에서 가까운 명소들 */
internal const val NEAR = "이 근처"
/** 지도에서 목록으로 왔을 때 */ internal const val SEEN = "지도에 보이는 곳"
/** `이 근처`로 볼 거리(km) */
internal const val AROUND = 30.0

internal fun away(km: Double) = if (km < 1) "${(km * 100).toInt().coerceAtLeast(1) * 10}m" else if (km < 10) "%.1fkm".format(km) else "${km.toInt()}km"
internal fun Scene.away(at: Pair<Double, Double>?): Double? = if (at == null || lat == null || lon == null) null else apart(at.first, at.second, lat!!, lon!!)

/** 지금 있는 자리. 이 앱을 켠 동안만 알고, 적거나 보내지 않는다 */
@Composable
internal fun hereNow(): Pair<Double, Double>? = LocalWeather.current?.exact ?: LocalSights.current?.me
/** 자리를 재는 일. 이미 알면 바로 [done]을 부르고, 모르면 허락을 받아 한 번 잰다 */
@Composable
internal fun rememberHere(say: (String) -> Unit): (() -> Unit) -> Unit { val w = LocalWeather.current; val v = LocalSights.current; val now = hereNow(); var then by remember { mutableStateOf<(() -> Unit)?>(null) }
    fun find() { val x = w ?: return say("있는 곳을 알 수 없어요"); say("있는 곳을 찾는 중"); x.whereabouts({ at, _ -> v?.me = at; say(""); then?.invoke(); then = null }) { say("있는 곳을 찾지 못했어요. 위치가 켜져 있는지 봐 주세요."); then = null } }
    val ask = rememberLauncherForActivityResult(RequestMultiplePermissions()) { if (w?.allowed() == true) find() else { say("위치를 허용하지 않았어요"); then = null } }
    return { done -> if (now != null) done() else { then = done; if (w?.allowed() == true) find() else ask.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) } } }

@Composable
internal fun Bar(part: Float, back: androidx.compose.ui.graphics.Color, on: androidx.compose.ui.graphics.Color, high: Dp, modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().height(high).clip(CircleShape).background(back)) { if (part > 0) Box(Modifier.fillMaxWidth(part.coerceAtMost(1f)).fillMaxHeight().clip(CircleShape).background(on)) }

/** 고르기 칸 하나: 이름, 가본 수, 채운 만큼의 줄 */
@Composable
private fun Cell(name: String, got: Int, sum: Int, on: Boolean, tall: Boolean, modifier: Modifier, tap: () -> Unit) { val p = LocalPalette.current; val ink = if (on) p.bg else p.ink; val mut = if (on) p.bg.copy(alpha = .85f) else p.mut
    Column(modifier.heightIn(min = 62.dp).clip(RoundedCornerShape(15.dp)).background(if (on) p.cal else p.s2).tap(onClick = tap).semantics(mergeDescendants = true) { selected = on; contentDescription = "$name ${sum}곳 가운데 ${got}곳 가봄" }.padding(start = 11.dp, end = 11.dp, top = 8.dp, bottom = 9.dp), Arrangement.SpaceBetween) {
        if (tall) { T(name, 15.5.sp, color = ink, weight = FontWeight.Bold, lines = 1); T("$got/$sum", 13.sp, color = mut, lines = 1) } else Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) { T(name, 16.sp, Modifier.weight(1f), ink, FontWeight.Bold, 1); T("$got/$sum", 13.sp, color = mut, lines = 1) }
        Bar(if (sum == 0) 0f else got / sum.toFloat(), if (on) p.bg.copy(alpha = .3f) else p.ln, if (on) p.bg else p.cal, 4.dp, Modifier.padding(top = 6.dp)) } }
@Composable
private fun Cells(l: List<Triple<String, Int, Int>>, now: String?, n: Int, tall: Boolean, tap: (String) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { l.chunked(n).forEach { r -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { r.forEach { (k, got, sum) -> Cell(k.ifEmpty { "모두" }, got, sum, k == now, tall, Modifier.weight(1f)) { tap(k) } }; repeat(n - r.size) { Spacer(Modifier.weight(1f)) } } } }

/** 특별시·광역시와 도. 여행 계획과 명소 넣기도 이 창으로 고른다 */
@Composable
internal fun ZoneGrid(s: CalState, v: Sights, now: String?, pick: (String) -> Unit) { val one = s.prefs.joined; val all = v.all; val by = remember(all, v.went, one) { all.filter { it.file == null }.groupBy { it.zone(one) }.mapValues { (_, l) -> l.count { v.counts(it.key) } to l.count { !v[it.key].quiet } } }
    val cities = CITIES.map { if (one && it == "광주") JOINED else it }; val dos = if (one) DOS - "전남" else DOS; val rest = by.keys.filter { it.isNotEmpty() && it !in cities && it !in dos }
    fun row(l: List<String>) = l.mapNotNull { k -> by[k]?.let { Triple(k, it.first, it.second) } }
    BoxWithConstraints(Modifier.fillMaxWidth()) { val n = if (maxWidth < 300.dp) 2 else 4; val tall = n == 4 && maxWidth < 440.dp
        Column { Sub("특별시·광역시"); Cells(row(cities), now, n, tall, pick); Sub("도"); Cells(row(dos + rest), now, n, tall, pick)
            Box(Modifier.padding(top = 10.dp)) { Flip("전남광주통합특별시로 묶기", one, if (one) "광주와 전남을 하나로 보고 있어요" else "광주와 전남을 따로 보고 있어요") { s.set(s.prefs.copy(joined = it)) } } } } }

/** 시군구 고르기 */
@Composable
internal fun TownGrid(v: Sights, zone: String, now: String, pick: (String) -> Unit) { val l = v.all.filter { it.file == null && it.within(zone) }
    BoxWithConstraints(Modifier.fillMaxWidth()) { Cells(listOf(Triple("", l.count { v.counts(it.key) }, l.count { !v[it.key].quiet })) + l.groupBy { it.town }.filterKeys { it.isNotEmpty() }.toSortedMap().map { (k, x) -> Triple(k, x.count { v.counts(it.key) }, x.count { !v[it.key].quiet }) }, now, if (maxWidth < 440.dp) 3 else 4, maxWidth < 440.dp, pick) } }

/** 시도 고르기: 이름으로 찾거나, 바로 가거나, 시도를 누른다. 태블릿에서는 풍경첩의 왼쪽에 늘 있다 */
@Composable
internal fun ZonePick(s: CalState, v: Sights, now: String, zone: (String) -> Unit, near: () -> Unit, /** 지도에서 열었을 때의 전국 보기 */ nation: (() -> Unit)? = null, open: (Scene) -> Unit) { val p = LocalPalette.current; var q by remember { mutableStateOf("") }; val at = hereNow(); val one = s.prefs.joined
    Find(q, "명소나 지역 찾기") { q = it.take(30) }
    if (q.isNotBlank()) { val l = remember(q, v.all, v.rest) { v.all.filter { kr.itda.core.Find.hits(q, it.name, it.area, it.zone(false), v[it.key].memo.orEmpty()) }.sortedBy { !kr.itda.core.Find.hits(q, it.name) } + v.rest.filter { kr.itda.core.Find.hits(q, it.scene.name) }.map { it.scene } }
        T(if (l.isEmpty()) "찾지 못했어요. 이름을 짧게 적어 보세요." else "${l.size}곳을 찾았어요" + if (l.size > 40) ". 먼저 40곳을 보여 드려요" else "", 14.sp, Modifier.padding(vertical = 8.dp), p.mut)
        l.take(40).forEach { x -> androidx.compose.runtime.key(x.key) { SightLine(v, x) { open(x) } } }; return }
    val here = (at?.let { (a, b) -> v.all.filter { it.file == null && it.lat != null }.minByOrNull { apart(a, b, it.lat!!, it.lon!!) }?.zone(one) } ?: LocalWeather.current?.spot?.name?.let { n -> v.all.firstOrNull { it.area.isNotEmpty() && it.file == null && n.startsWith(it.area) }?.zone(one) }); val lately = v.lately.map { rezone(it, one) }.firstOrNull { it != here && it != now && it != OWN && it != NEAR && it != SEEN }
    Sub("바로 가기"); val quick = listOfNotNull(nation?.let { Triple("전국", "가본 곳 ${v.all.count { x -> v.counts(x.key) }} / ${v.all.size}", it) }, here?.let { Triple("지금 있는 곳", it) { zone(it) } }, lately?.let { Triple("최근 본 곳", it) { zone(it) } }, Triple(NEAR + " 명소", at?.let { a -> "${v.all.count { x -> x.away(a).let { it != null && it <= AROUND } }}곳" } ?: "가까운 순서") { near() }, Triple(OWN, "${v.all.count(v::own)}곳") { zone(OWN) })
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { quick.chunked(2).forEach { r -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { r.forEach { (t, d, go) -> val on = t == now || t == "$NEAR 명소" && now == NEAR
        Column(Modifier.weight(1f).heightIn(min = 58.dp).clip(RoundedCornerShape(15.dp)).background(if (on) p.cal else p.calB).tap(onClick = go).semantics(mergeDescendants = true) { selected = on }.padding(12.dp, 8.dp)) { T(t, 14.5.sp, color = if (on) p.bg else p.cal, weight = FontWeight.Bold, lines = 1); T(d, 13.sp, color = if (on) p.bg else p.cal, lines = 1) } }; repeat(2 - r.size) { Spacer(Modifier.weight(1f)) } } } }
    ZoneGrid(s, v, now, zone) }

/** 작은 그림. 그림 없는 곳은 갈래를 적는다 */
@Composable
internal fun Framed(v: Sights, x: Scene, modifier: Modifier, faint: Boolean) { val p = LocalPalette.current; if (v.pictured(x) || !x.plain || mine(x) != null) SightFace(x, modifier, faint) else Box(modifier.background(if (faint) p.s2 else p.calB).padding(horizontal = 5.dp), Alignment.Center) { T(v.kind(x) ?: "명소", 13.sp, color = if (faint) p.mut else p.cal, weight = FontWeight.SemiBold, lines = 1) } }

/** 명소 한 줄: 작은 그림, 이름, 동네 */
@Composable
internal fun SightLine(v: Sights, x: Scene, end: @Composable () -> Unit = {}, label: String = "자세히", go: () -> Unit) { val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).tap(label, onClick = go).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Framed(v, x, Modifier.size(80.dp, 48.dp).clip(RoundedCornerShape(11.dp)), !v[x.key].been && !v[x.key].quiet)
        Column(Modifier.weight(1f)) { T(x.name, 15.5.sp, weight = FontWeight.SemiBold, lines = 1); T(x.area.ifEmpty { "자리 없음" }, 13.5.sp, color = p.mut, lines = 1) }; end() } }

/** 시도와 시군구를 여는 단추 */
@Composable
internal fun PickTile(t: String, on: Boolean, modifier: Modifier, tap: () -> Unit) { val p = LocalPalette.current; Row(modifier.heightIn(min = 50.dp).clip(RoundedCornerShape(15.dp)).background(if (on) p.cal else p.calB).tap(onClick = tap).semantics(mergeDescendants = true) {}.padding(horizontal = 14.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { T(t, 16.sp, Modifier.weight(1f), if (on) p.bg else p.cal, FontWeight.Bold, 1); Icon(Glyph.DOWN, 14.dp, if (on) p.bg else p.cal) } }
internal fun allOf(zone: String) = "모든 " + townWord(zone)
