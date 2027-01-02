package kr.itda.ui.home

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kr.itda.core.Scene
import kr.itda.core.heavens
import kr.itda.core.here
import kr.itda.core.rezone
import kr.itda.core.town
import kr.itda.core.townWord
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import kr.itda.core.plain
import kr.itda.core.within
import kr.itda.core.zone
import kr.itda.core.sunTimes
import kr.itda.data.SightRow
import kr.itda.data.Sights
import kr.itda.data.Scenery
import kr.itda.data.sightDir
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.IconTap
import kr.itda.ui.LocalPalette
import kr.itda.ui.Segments
import kr.itda.ui.T
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Notice
import kr.itda.ui.cal.Sheet
import kr.itda.ui.ieum.openTrip
import kr.itda.ui.cal.Wide
import kr.itda.ui.ieum.Find
import kr.itda.ui.settings.Flip
import kr.itda.ui.tap
import kr.ocrnote.ui.note.rememberPhotoPick
import kr.ocrnote.ui.note.savePhoto

val LocalSights = staticCompositionLocalOf<Sights?> { null }
val LocalFinder = staticCompositionLocalOf<kr.itda.data.Finder?> { null }
/** 명소에 사진을 손으로 넣는다 */
val LocalSightPhotos = androidx.compose.runtime.compositionLocalOf<((Scene) -> Unit)?> { null }

private val faces = object : LruCache<String, ImageBitmap>(24 * 1024) { override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4 / 1024 }
/** 그림 없는 곳에 다녀왔으면 거기서 찍은 내 사진이 그림이 된다. 사진이 이 기기에 있을 때만이다 */
@Composable
internal fun mine(x: Scene): kr.ocrnote.ui.photo.ShelfPhoto? { if (!x.plain || x.file != null) return null; val v = LocalSights.current ?: return null; return LocalFinder.current?.front(x.key)?.takeIf { v[x.key].been && !v.pictured(x) } }
/** 명소의 낮 그림. 목록에는 작게 읽어 둔 것을 쓴다 */
@Composable
internal fun SightFace(sight: Scene, modifier: Modifier, faint: Boolean = false, /** 대표 그림이 아니라 이 그림 */ just: Boolean = false) { val x = if (just) sight else LocalSights.current?.front(sight) ?: sight; val c = LocalContext.current; val own = mine(x); val f = LocalFinder.current; val key = own?.let { "my ${it.id}" } ?: x.file ?: "${x.key} ${Scenery.turn}"
    val b by produceState(faces[key], key) { if (value == null) value = if (own != null) f?.shelf?.full(own, 720)?.asImageBitmap() else withContext(Dispatchers.IO) { runCatching { val o = BitmapFactory.Options().apply { inSampleSize = 2 }
        (if (x.file != null) BitmapFactory.decodeFile(kr.itda.data.sightPic(c, x.file!!).path, o) else Scenery.open(c, "${x.key}.webp").use { BitmapFactory.decodeStream(it, null, o) })!!.asImageBitmap() }.getOrNull() }?.also { faces.put(key, it) } }
    // 주인공은 오른쪽에 있다. 가본 곳이 되면 색이 천천히 돌아온다
    val full by androidx.compose.animation.core.animateFloatAsState(if (faint) 0f else 1f, androidx.compose.animation.core.tween(800), label = "color")
    b?.let { androidx.compose.foundation.Image(it, null, modifier.graphicsLayer { alpha = .5f + .5f * full }, BiasAlignment(1f, 0f), ContentScale.Crop, colorFilter = if (full < 1f) ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(.15f + .85f * full) }) else null) } ?: Box(modifier.background(LocalPalette.current.s2)) }

/** 풍경 넣기: 저장해 둔 풍경 묶음을 골라 이 기기에 넣는다 */
@Composable
internal fun SceneryRow() { val p = LocalPalette.current; val c = LocalContext.current; val v = LocalSights.current; val ask = v?.all?.any(v::lacks) != false; val pick = rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments()) { Scenery.add(c, it) }
    DisposableEffect(Unit) { onDispose { if (!Scenery.busy) Scenery.hush() } }; val say = Scenery.said
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(RoundedCornerShape(18.dp)).background(p.calB).padding(16.dp, 12.dp)) {
        T(if (Scenery.busy) "풍경을 넣고 있어요 ${(Scenery.done * 100).toInt()}%" else if (ask) "아직 그림이 없는 곳이 있어요" else "풍경 묶음", 16.sp, weight = FontWeight.Bold)
        T(say.ifEmpty { if (ask) "풍경 묶음 파일을 고르면 그림이 이 기기에 들어와요. 한 번만 넣으면 앱을 새로 받아도 남아요." else "새 지역의 묶음 파일을 받으면 여기에서 넣어요." }, 14.sp, Modifier.padding(top = 3.dp), if (say.isEmpty()) p.mut else p.ink)
        if (Scenery.busy) Bar(Scenery.done, p.bg, p.cal, 7.dp, Modifier.padding(top = 10.dp))
        else Row(Modifier.padding(top = 10.dp)) { Big("풍경 넣기", Glyph.PICTURE, ask) { pick.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) } } } }

/** Home이 명소 가까이에서 열렸을 때 한 번만 묻는다. 알림은 보내지 않는다 */
@Composable
internal fun Arrived(s: CalState, modifier: Modifier = Modifier) { val v = LocalSights.current ?: return; val w = LocalWeather.current ?: return; val p = LocalPalette.current
    DisposableEffect(Unit) { onDispose { v.added = null } }
    val done = v.added?.let { id -> v.all.firstOrNull { it.key == id } }; val at = w.exact.takeIf { w.on && w.spot?.here == true && w.nest == null && w.sharp() && v.ready }
    val x = done ?: at?.let { (a, b) -> v.all.here(a, b, v.known) } ?: return
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(p.calB).padding(16.dp, 13.dp)) {
        T(if (done == null) "${x.name}에 왔어요" else "${x.name}, 풍경첩에 넣었어요", 17.sp, weight = FontWeight.Bold); if (done == null) T("가본 곳에 넣을까요? 명소 이름과 날짜만 남겨요.", 14.sp, Modifier.padding(top = 2.dp), p.mut)
        Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(8.dp)) {
            if (done == null) { Big("넣기", null, true) { v.visit(x.key, s.today); v.added = x.key }; Big("안 넣기", null, false, p.bg) { v.set(v[x.key].copy(asked = true)) } }
            else { Big("되돌리기", null, false, p.bg) { v.set(v[x.key].copy(been = false, day = null, asked = true)); v.added = null }; Big("풍경첩 보기", null, true) { v.added = null; s.sheet = Sheet.Album(open = x.key) } } } } }

@Composable
internal fun RowScope.Big(t: String, g: Glyph?, on: Boolean, soft: Color = LocalPalette.current.calB, onClick: () -> Unit) { val p = LocalPalette.current; val c = if (on) p.bg else p.cal
    Row(Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(15.dp)).background(if (on) p.cal else soft).tap(onClick = onClick).semantics(mergeDescendants = true) { selected = on }.padding(horizontal = 8.dp), Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) { if (g != null) Icon(g, 18.dp, c); T(t, 15.sp, Modifier.weight(1f, false), c, FontWeight.Bold, 1) } }

internal enum class Sift(val label: String) { ALL("모두"), BEEN("가본 곳"), WANT("가고 싶은 곳") }
/** 풍경첩 안에서 여는 것 */
private enum class Step { BOOK, ZONE, TOWN, ADD, KEEP, FIND, TIDY, NEST }
/** 태블릿처럼 넓어서 시도를 왼쪽에 늘 둔다 */
@Composable
fun sided() = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 900

/** 보고 있는 동네의 시도. 모르면 null */
internal fun hereZone(v: Sights, w: kr.itda.data.Weather?, at: Pair<Double, Double>?, one: Boolean): String? { val l = v.all.filter { it.file == null && it.lat != null }; val name = w?.spot?.name.orEmpty(); val base = at ?: w?.spot?.let { it.lat to it.lon } ?: return null
    return (l.filter { it.region == name.substringBefore(' ') }.ifEmpty { l }).minByOrNull { it.away(base)!! }?.zone(one) }

/** 풍경첩: 명소의 목록, 시도 고르기, 명소 하나, 사진에서 찾기, 추가가 한 창 안에서 오간다. 여행은 이음의 여행판에 있다. [inn]이면 창이 아니라 이음의 `여행` 안이다 */
@Composable
fun ColumnScope.Album(s: CalState, x: Sheet.Album, inn: Boolean = false, head: @Composable () -> Unit = {}) { val i = kr.itda.ui.ieum.LocalIeum.current; val v = LocalSights.current ?: return; val f = LocalFinder.current; val one = s.prefs.joined; val side = sided()
    var at by remember { mutableStateOf(x.open) }; var form by remember { mutableStateOf<String?>(null) }; val scroll = rememberScrollState(); var step by remember { mutableStateOf(if (x.find && f != null) Step.FIND else if (x.nest != null) Step.NEST else Step.BOOK) }; var nest by remember { mutableStateOf(x.nest.orEmpty()) }
    var tab by remember { mutableStateOf(x.open?.let { id -> v.find(id)?.let { if (it.file != null) OWN else it.zone(one) } }) }; var town by remember { mutableStateOf("") }; var sift by remember { mutableStateOf(Sift.ALL) }; var broad by remember { mutableStateOf(false) }; var near by remember { mutableStateOf(false) }
    var pale by remember { mutableStateOf<List<String>>(emptyList()) }; var say by remember { mutableStateOf("") }; val measure = rememberHere { say = it }; val now = hereNow()
    val sight = at?.let(v::find); val zone = tab?.let { if (it == OWN || it == NEAR || it == SEEN) it else rezone(it, one) } ?: hereZone(v, LocalWeather.current, now, one) ?: v.all.firstOrNull { it.file == null }?.zone(one) ?: OWN
    fun tour(id: String) { val t = v.trips.firstOrNull { it.id == id } ?: return; s.sheet = null; s.tab = 4; i?.openTrip(t) }
    val map = s.prefs.charted; val chart = remember { Charted().also { h -> x.open?.let(v::find)?.takeIf { it.lat != null }?.let { o -> h.wish = { _, _ -> kr.itda.core.MapAt.of(o.lat!!, o.lon!!, 1100.0) } } } }
    /** 지도를 이 지역으로 옮긴다 */ fun aim(z: String) { chart.sel = null; chart.calm(); if (z != NEAR) chart.show(v.all.filter { if (z == OWN) v.own(it) else it.file == null && it.within(z) }) else now?.let { (a, b) -> chart.wish = { _, _ -> kr.itda.core.MapAt.of(a, b, 1200.0) } } }
    /** 목록과 지도를 오간다. 지도에서 오면 보이던 곳을, 목록에서 가면 보던 지역을 보인다 */ fun turn(to: Boolean) { if (to == map) return; if (to) { if (zone != SEEN) aim(zone) } else if (chart.seen.size in 1..100) { tab = SEEN; town = "" } else if (tab == SEEN) tab = null; s.set(s.prefs.copy(charted = to)) }
    val turner: @Composable () -> Unit = { Segments(listOf(false to "목록", true to "지도"), map, Modifier.width(132.dp), true) { turn(it) } }
    fun go(z: String) { if (z != zone) v.lately = (listOf(zone) + v.lately).filter { it != z }.distinct().take(5); tab = z; town = ""; sift = Sift.ALL; at = null; step = Step.BOOK; if (map) aim(z) }
    fun nearby() = measure { near = false; go(NEAR) }
    LaunchedEffect(Unit) { v.loadPlain() }; LaunchedEffect(f, v.ready) { if (v.ready) f?.peek(v.all, v) }
    LaunchedEffect(zone, town, sift) { scroll.scrollTo(0) }
    // 방금 채운 곳은 잠깐 흐리게 두었다가 하나씩 색이 돌아온다
    LaunchedEffect(pale) { if (pale.isNotEmpty()) { kotlinx.coroutines.delay(if (pale.size > 12) 60 else 220); pale = pale.drop(1) } }
    fun back() { when { form != null -> form = null; step == Step.FIND -> { if (f?.busy != null) f.stop(); if (x.find) s.sheet = null else step = Step.BOOK }; step == Step.KEEP -> step = Step.ADD; step == Step.NEST && x.nest != null -> s.sheet = null; step != Step.BOOK -> step = Step.BOOK; sight != null -> at = null; map && chart.rest -> chart.calm(); map && chart.sel != null -> chart.sel = null; else -> s.sheet = null } }
    BackHandler(!inn || step != Step.BOOK || form != null || sight != null || map && (chart.rest || chart.sel != null)) { back() }
    val whole = step == Step.FIND || form != null || step == Step.ADD || step == Step.KEEP || step == Step.NEST || map && step == Step.ZONE; val spread = map && step == Step.BOOK && sight == null && form == null
    @Composable fun ColumnScope.page() { when {
        form != null -> SightForm(s, v, form!!, { back() }) { id -> form = null; step = Step.BOOK; at = id; tab = OWN; town = ""; sift = Sift.ALL }
        step == Step.FIND && f != null -> FindPhotos(s, v, f, { back() }, { tour(it) }) { g -> step = Step.BOOK; at = null; sift = Sift.BEEN; town = ""; val keys = g.sights.toSet(); val l = v.all.filter { it.key in keys }; tab = l.groupingBy { if (it.file != null) OWN else it.zone(one) }.eachCount().maxByOrNull { it.value }?.key ?: tab; pale = l.map { it.key } }
        step == Step.ADD -> AddPage({ back() }, { form = "" }) { step = Step.KEEP }
        step == Step.KEEP -> KeepPage(s, v, zone) { back() }
        step == Step.NEST -> NestPage(s, v, nest) { back() }
        step == Step.TIDY && sight != null -> Tidy(s, v, sight) { back() }
        step == Step.ZONE && (!side || map) -> { Top("어디를 볼까요", { back() }); Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) { if (say.isNotEmpty()) T(say, 14.sp, color = LocalPalette.current.cal, weight = FontWeight.Bold); ZonePick(s, v, zone, { go(it) }, { nearby() }, if (map) ({ at = null; step = Step.BOOK; chart.calm(); chart.nation() }) else null) { y -> go(if (y.file != null) OWN else y.zone(one)); at = y.key } } }
        step == Step.TOWN -> { Top("${townWord(zone)} 고르기", { back() }); Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) { Sub("${zone}의 ${townWord(zone)}"); TownGrid(v, zone, town) { town = it; step = Step.BOOK } } }
        sight != null -> SightOne(s, v, sight, { back() }, { step = Step.TIDY }, { tour(it) }) { form = it }
        spread -> { if (inn) head(); MapBook(s, v, chart, sift, { sift = it }, zone, { step = Step.ZONE }, { step = Step.ADD }, turner, side) { at = it } }
        else -> { if (inn) head(); Book(s, v, scroll, turner, chart.seen, zone, town, { step = Step.ZONE }, { step = Step.TOWN }, sift, { sift = it }, broad, { broad = it }, near, { if (near) near = false else measure { near = true } }, now, say, { step = Step.ADD }, { NestRow { nest = it; step = Step.NEST }; if (f != null) FindRow(v, f) { step = Step.FIND } }, pale.toSet(), side) { at = it } } } }
    if (spread) page() else if (side && !whole) Row(Modifier.weight(1f, inn).fillMaxWidth(), Arrangement.spacedBy(20.dp)) { Column(Modifier.width(290.dp).verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) { if (say.isNotEmpty()) T(say, 14.sp, color = LocalPalette.current.cal, weight = FontWeight.Bold); ZonePick(s, v, zone, { go(it) }, { nearby() }, if (map) ({ at = null; step = Step.BOOK; chart.calm(); chart.nation() }) else null) { y -> go(if (y.file != null) OWN else y.zone(one)); at = y.key } }
        Column(Modifier.weight(1f)) { page() } }
    else if (side) Column(Modifier.weight(1f, false).align(Alignment.CenterHorizontally).widthIn(max = 600.dp)) { page() } else page()
}
@Composable
internal fun Top(t: String, back: (() -> Unit)?, end: @Composable RowScope.() -> Unit = {}) = Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
    if (back != null) IconTap(Glyph.LEFT, "뒤로", Modifier.offset(x = (-12).dp), 20.dp, 44.dp, onClick = back); T(t, 21.sp, Modifier.weight(1f).offset(x = if (back != null) (-8).dp else 0.dp), weight = FontWeight.Bold, lines = 1); end() }
@Composable
private fun TopTap(t: String, label: String, c: Color, bold: Boolean, tap: () -> Unit) = Box(Modifier.heightIn(min = 44.dp).tap(label, onClick = tap).padding(start = 10.dp), Alignment.Center) { T(t, if (bold) 15.sp else 14.sp, color = c, weight = if (bold) FontWeight.Bold else FontWeight.Normal, lines = 1) }

@Composable
private fun ColumnScope.Book(s: CalState, v: Sights, scroll: androidx.compose.foundation.ScrollState, turn: @Composable () -> Unit, seen: List<String>, now: String, town: String, onZone: () -> Unit, onTown: () -> Unit, sift: Sift, onSift: (Sift) -> Unit, broad: Boolean, onBroad: (Boolean) -> Unit, near: Boolean, onNear: () -> Unit, at: Pair<Double, Double>?, say: String, add: () -> Unit, head: @Composable () -> Unit, pale: Set<String>, side: Boolean, open: (String) -> Unit) {
    val p = LocalPalette.current; val zoned = now != OWN && now != NEAR && now != SEEN
    val all = remember(v.all, v.went, now, town, at, seen) { when (now) { SEEN -> seen.toSet().let { k -> v.all.filter { it.key in k } }; OWN -> v.all.filter(v::own); NEAR -> v.all.filter { x -> x.away(at).let { it != null && it <= AROUND } }; else -> v.all.filter { it.file == null && it.within(now) && (town.isEmpty() || it.town == town) } } }; val got = all.count { v.counts(it.key) }; val sum = all.count { !v[it.key].quiet }; val close = (near || now == NEAR) && at != null
    val list = all.filter { when (sift) { Sift.ALL -> true; Sift.BEEN -> v.counts(it.key); Sift.WANT -> v[it.key].want } }.let { l -> if (close) l.sortedBy { it.away(at) ?: 1e9 } else l }
    val more = remember(v.rest, s.prefs.bare, sift, now, town, at, seen, close) { if (!s.prefs.bare || sift != Sift.ALL || now == OWN) return@remember emptyList(); val k = if (now == SEEN) seen.toSet() else emptySet(); v.rest.map { it.scene }.filter { x -> when (now) { SEEN -> x.key in k; NEAR -> x.away(at).let { it != null && it <= AROUND }; else -> x.within(now) && (town.isEmpty() || x.town == town) } }.let { l -> if (close) l.sortedBy { it.away(at) ?: 1e9 } else l.sortedBy { it.name } } }; var low by remember { mutableStateOf(0) }; val go = androidx.compose.runtime.rememberCoroutineScope()
    Top("풍경첩", null) { TopTap(if (broad) "작게" else "넓게", "그림 크기 바꾸기", p.mut, false) { onBroad(!broad) }; Spacer(Modifier.width(8.dp)); turn(); TopTap("+ 추가", "추가", p.cal, true, add) }
    Column(Modifier.weight(1f, false).verticalScroll(scroll).padding(bottom = 20.dp)) {
        head()
        Row(Modifier.padding(bottom = 10.dp), Arrangement.spacedBy(8.dp)) { if (!side) PickTile(now, false, Modifier.weight(1f)) { onZone() } else if (!zoned) T(now, 18.sp, Modifier.weight(1f).padding(vertical = 10.dp), weight = FontWeight.Bold); if (zoned && all.any { it.town.isNotEmpty() }) PickTile(town.ifEmpty { allOf(now) }, false, Modifier.weight(1f)) { onTown() } }
        if (all.any(v::lacks)) SceneryRow()
        Row(Modifier.fillMaxWidth()) { T("가본 곳 $got", 14.sp, Modifier.weight(1f), weight = FontWeight.Bold, lines = 1); T("모두 $sum", 14.sp, color = p.mut, lines = 1) }
        Bar(if (sum == 0) 0f else got / sum.toFloat(), p.calB, p.cal, 7.dp, Modifier.padding(top = 7.dp, bottom = 12.dp))
        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class) androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { Sift.entries.forEach { Chip(it.label, it == sift) { onSift(it) } }; if (now != NEAR) Chip("가까운 순서", close, Glyph.PIN, onNear); if (now != OWN) Chip("그림 없는 곳도", s.prefs.bare) { s.set(s.prefs.copy(bare = !s.prefs.bare)) } }
        if (say.isNotEmpty()) T(say, 14.sp, Modifier.padding(top = 8.dp), p.cal, FontWeight.Bold)
        if (more.isNotEmpty() && list.isNotEmpty()) Row(Modifier.padding(top = 6.dp).heightIn(min = 44.dp).tap("아래로 내려가기") { go.launch { scroll.animateScrollTo(low) } }.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(5.dp), Alignment.CenterVertically) { T("아래에 그림 없는 곳 ${more.size}", 14.sp, color = p.cal, weight = FontWeight.Bold, lines = 1); Icon(Glyph.DOWN, 13.dp, p.cal) }
        if (list.isEmpty()) T(if (now == OWN && sift == Sift.ALL) "아직 없어요. + 추가를 눌러 새로 만들거나, 명소를 열어 내 명소에 담아 보세요." else if (now == NEAR && sift == Sift.ALL) "${AROUND.toInt()}km 안에 명소가 없어요" else "아직 없어요", 15.sp, Modifier.padding(vertical = 26.dp), p.mut)
        BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 14.dp)) { val n = ((maxWidth / 170.dp).toInt().coerceAtLeast(2)).let { if (broad) (it / 2).coerceAtLeast(1) else it }; val wide = (maxWidth - 10.dp * (n - 1)) / n
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) { list.chunked(n).forEach { r -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { r.forEach { x -> androidx.compose.runtime.key(x.key) { val k = v[x.key]
                Column(Modifier.weight(1f).tap("자세히") { open(x.key) }.semantics(mergeDescendants = true) { stateDescription = if (k.quiet) "묻지 않는 곳" else if (k.been) "가본 곳" else if (k.want) "가고 싶은 곳" else "아직 안 가본 곳" }) {
                    Box(Modifier.fillMaxWidth().height(if (broad) wide / 3 else (wide * .6f)).clip(RoundedCornerShape(16.dp)).background(p.s2)) { if (v.pictured(x) || x.plain) Framed(v, x, Modifier.fillMaxSize(), !k.been && !k.quiet || x.key in pale) else T("묶음을 넣으면 보여요", 13.sp, Modifier.align(Alignment.Center), p.mut, lines = 1)
                        if (v.counts(x.key)) Mark(Glyph.OK, p.cal, Color.White) else if (k.want) Mark(Glyph.STAR, Color.White, Color(0xFFC98A12)) }
                    T(x.name, 15.sp, Modifier.padding(top = 6.dp), weight = FontWeight.SemiBold, lines = 1); T(listOfNotNull(x.away(at)?.takeIf { close }?.let(::away), if (x.file != null || !zoned) x.area.ifEmpty { "자리 없음" } else x.town.ifEmpty { x.region }).joinToString(" · "), 13.sp, color = p.mut, lines = 1) } } }
                repeat(n - r.size) { Spacer(Modifier.weight(1f)) } } } } }
        // 그림 없는 곳: 아직 아무것도 적지 않은 것만 아래에 줄로 잇는다
        if (more.isNotEmpty()) { var most by remember(now, town, close) { mutableStateOf(40) }; T("그림 없는 곳 ${more.size}", 17.sp, Modifier.onPlaced { low = it.positionInParent().y.toInt() }.padding(top = 24.dp, bottom = 4.dp), weight = FontWeight.Bold); more.take(most).forEach { x -> androidx.compose.runtime.key(x.key) { SightLine(v, x, { x.away(at)?.takeIf { close }?.let { T(away(it), 13.sp, color = p.mut, lines = 1) } }) { open(x.key) } } }
                if (more.size > most) Wide("${minOf(40, more.size - most)}곳 더 보기", Glyph.DOWN, false) { most += 40 }; T("이름과 자리: 한국관광공사", 12.5.sp, Modifier.padding(top = 10.dp), p.mut) }
    } }
@Composable
private fun androidx.compose.foundation.layout.BoxScope.Mark(g: Glyph, back: Color, c: Color) = Box(Modifier.align(Alignment.TopEnd).padding(7.dp).size(26.dp).clip(CircleShape).background(back).border(2.dp, Color.White, CircleShape), Alignment.Center) { Icon(g, 14.dp, c) }
@Composable
internal fun Chip(t: String, on: Boolean, g: Glyph? = null, tap: () -> Unit) { val p = LocalPalette.current; Row(Modifier.heightIn(min = 42.dp).clip(RoundedCornerShape(14.dp)).background(if (on) p.cal else p.s2).tap(onClick = tap).semantics(mergeDescendants = true) { selected = on }.padding(horizontal = 13.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) { if (g != null) Icon(g, 14.dp, if (on) p.bg else p.ink); T(t, 14.5.sp, color = if (on) p.bg else p.ink, weight = FontWeight.SemiBold, lines = 1) } }
@Composable
internal fun <X> Chips(l: List<Pair<X, String>>, now: X, pick: (X) -> Unit) { @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { l.forEach { (x, t) -> Chip(t, x == now) { pick(x) } } } }

/** 추가: 내 명소와 풍경 묶음 */
@Composable
private fun ColumnScope.AddPage(back: () -> Unit, new: () -> Unit, keep: () -> Unit) { val p = LocalPalette.current; val c = LocalContext.current
    Top("추가", back); Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
        @Composable fun door(t: String, d: String, g: Glyph, go: () -> Unit) = Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).heightIn(min = 68.dp).clip(RoundedCornerShape(18.dp)).background(p.calB).tap(onClick = go).semantics(mergeDescendants = true) {}.padding(14.dp, 10.dp), Arrangement.spacedBy(13.dp), Alignment.CenterVertically) { Icon(g, 24.dp, p.cal); Column(Modifier.weight(1f)) { T(t, 16.sp, weight = FontWeight.Bold, lines = 1); T(d, 13.5.sp, color = p.mut, lines = 2) }; Icon(Glyph.RIGHT, 17.dp, p.mut) }
        Sub("내 명소"); door("내 명소 새로 만들기", "사진이나 그림으로 없는 곳을 넣어요", Glyph.PICTURE, new); door("있는 명소 담기", "풍경첩에 있는 명소를 내 명소에서도 보아요", Glyph.STAR, keep)
        Sub("풍경 그림"); SceneryRow(); val l = remember(Scenery.turn) { Scenery.packs(c) }; T("넣은 묶음 ${l.count { it.second }} · 아직 안 넣은 묶음 ${l.count { !it.second }}", 14.sp, Modifier.padding(top = 2.dp, bottom = 6.dp), weight = FontWeight.Bold)
        l.forEach { (n, on) -> Row(Modifier.fillMaxWidth().heightIn(min = 42.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Box(Modifier.size(22.dp).clip(CircleShape).background(if (on) p.cal else p.s2), Alignment.Center) { if (on) Icon(Glyph.OK, 13.dp, p.bg) }; T("잇다 풍경 $n", 15.sp, Modifier.weight(1f), if (on) p.ink else p.mut, lines = 1); T(if (on) "넣었어요" else "아직", 13.5.sp, color = if (on) p.cal else p.mut, lines = 1) } } } }

/** 있는 명소를 내 명소에 담는다. 같은 명소라서 가본 날과 메모도 함께다 */
@Composable
private fun ColumnScope.KeepPage(s: CalState, v: Sights, from: String, back: () -> Unit) { val p = LocalPalette.current; var q by remember { mutableStateOf("") }; var zone by remember { mutableStateOf(from.takeIf { it != OWN && it != NEAR && it != SEEN } ?: hereZone(v, null, null, s.prefs.joined) ?: v.all.firstOrNull { it.file == null }?.zone(s.prefs.joined).orEmpty()) }; var open by remember { mutableStateOf(false) }; val now = rezone(zone, s.prefs.joined)
    Top("있는 명소 담기", back); Column(Modifier.weight(1f, false)) { Find(q, "명소나 지역 찾기") { q = it.take(30) }; if (q.isBlank()) PickTile(now, open, Modifier.fillMaxWidth()) { open = !open }
        val l = remember(q, v.all, v.rest, now) { v.all.filter { it.file == null && if (q.isBlank()) it.within(now) else kr.itda.core.Find.hits(q, it.name, it.area) } + if (q.isBlank()) emptyList() else v.rest.filter { kr.itda.core.Find.hits(q, it.scene.name) }.map { it.scene } }
        if (open && q.isBlank()) Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) { ZoneGrid(s, v, now) { zone = it; open = false } }
        else { if (l.isEmpty()) T("찾지 못했어요. 이름을 짧게 적어 보세요.", 15.sp, Modifier.padding(vertical = 20.dp), p.mut)
            androidx.compose.foundation.lazy.LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 6.dp, bottom = 20.dp)) { items(l.size, { l[it].key }) { n -> val x = l[n]; val on = v[x.key].kept
                Box(Modifier.semantics { selected = on }) { SightLine(v, x, { Box(Modifier.size(26.dp).border(1.8.dp, if (on) p.cal else p.mut, RoundedCornerShape(8.dp)).background(if (on) p.cal else Color.Transparent, RoundedCornerShape(8.dp)), Alignment.Center) { if (on) Icon(Glyph.OK, 16.dp, p.bg, 2.4f) } }, if (on) "내 명소에서 빼기" else "내 명소에 담기") { v.keep(x.key) } } } } } } }

/** 한 명소를 보는 때 */
internal enum class Hour(val label: String) { DAY("낮"), DUSK("노을"), NIGHT("밤") }

/** 명소 하나의 풍경. 그날의 낮, 노을, 밤을 앱의 풍경과 똑같이 그린다 */
@Composable
internal fun Look(x: Scene, day: LocalDate, hour: Hour, modifier: Modifier, live: Boolean = true) { val c = LocalContext.current; val clock = wxClock(live)
    BoxWithConstraints(modifier.fillMaxWidth().aspectRatio(3f).clip(RoundedCornerShape(20.dp)).background(LocalPalette.current.s2).semantics { contentDescription = "${x.name} ${hour.label} 풍경" }) { val w = constraints.maxWidth; val h = constraints.maxHeight
        val b by produceState<Baked?>(null, x, day, hour, w, Scenery.turn) { val lat = x.lat ?: 35.18; val lon = x.lon ?: 129.08; val at = when (hour) { Hour.DAY -> day.atTime(12, 30); Hour.DUSK -> day.atStartOfDay().plusMinutes(sunTimes(day, lat, lon).second - 6L); Hour.NIGHT -> LocalDateTime.of(day, java.time.LocalTime.of(20, 40)) }
            value = withContext(Dispatchers.Default) { bake(c, x, heavens(at, lat, lon), Veil.CLEAR, w, h, 1f, false, hour = at.hour) } }
        b?.let { k -> Canvas(Modifier.fillMaxSize().graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)) { drawImage(k.base, dstSize = IntSize(size.width.toInt(), size.height.toInt())); alive(k, clock?.value ?: 0f, true) } } ?: if (!LocalSights.current!!.pictured(x)) T("이 기기에 아직 그림이 없어요", 14.sp, Modifier.align(Alignment.Center), LocalPalette.current.mut) else Unit } }

