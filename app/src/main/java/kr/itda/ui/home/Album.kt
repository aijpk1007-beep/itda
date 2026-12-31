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
/** 명소의 낮 그림. 목록에는 작게 읽어 둔 것을 쓴다 */
@Composable
internal fun SightFace(x: Scene, modifier: Modifier, faint: Boolean = false) { val c = LocalContext.current; val key = x.file ?: "${x.key} ${Scenery.turn}"
    val b by produceState(faces[key], key) { if (value == null) value = withContext(Dispatchers.IO) { runCatching { val o = BitmapFactory.Options().apply { inSampleSize = 2 }
        (if (x.file != null) BitmapFactory.decodeFile(File(sightDir(c), x.file!!).path, o) else Scenery.open(c, "${x.key}.webp").use { BitmapFactory.decodeStream(it, null, o) })!!.asImageBitmap() }.getOrNull() }?.also { faces.put(key, it) } }
    // 주인공은 오른쪽에 있다. 가본 곳이 되면 색이 천천히 돌아온다
    val full by androidx.compose.animation.core.animateFloatAsState(if (faint) 0f else 1f, androidx.compose.animation.core.tween(800), label = "color")
    b?.let { androidx.compose.foundation.Image(it, null, modifier.graphicsLayer { alpha = .5f + .5f * full }, BiasAlignment(1f, 0f), ContentScale.Crop, colorFilter = if (full < 1f) ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(.15f + .85f * full) }) else null) } ?: Box(modifier.background(LocalPalette.current.s2)) }

/** 날씨 창의 풍경 바로 아래 한 줄. 누르면 풍경첩 */
@Composable
internal fun AlbumRow(s: CalState) { val v = LocalSights.current ?: return; val p = LocalPalette.current; val got = v.all.filter { v.counts(it.key) }; val sum = v.all.count { !v[it.key].quiet }; val show = got.sortedByDescending { v[it.key].day ?: 0 }.ifEmpty { v.all }.take(4)
    Row(Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(min = 56.dp).tap("풍경첩 열기") { s.sheet = Sheet.Album(back = true) }.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
        T("풍경첩", 17.sp, weight = FontWeight.Bold, lines = 1); T("${got.size}/$sum", 15.sp, Modifier.padding(start = 8.dp).weight(1f), p.mut, lines = 1)
        show.forEachIndexed { i, x -> Box(Modifier.offset(x = (14 * (show.lastIndex - i)).dp).size(46.dp, 34.dp).clip(RoundedCornerShape(10.dp)).background(p.bg).padding(2.dp)) { SightFace(x, Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp))) } }
        Spacer(Modifier.size(10.dp)); Icon(Glyph.RIGHT, 18.dp, p.mut) } }

/** 풍경 넣기: 저장해 둔 풍경 묶음을 골라 이 기기에 넣는다. [ask]면 아직 없는 그림이 있다고 알린다 */
@Composable
internal fun SceneryRow(ask: Boolean) { val p = LocalPalette.current; val c = LocalContext.current; val pick = rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments()) { Scenery.add(c, it) }
    DisposableEffect(Unit) { onDispose { if (!Scenery.busy) Scenery.hush() } }; val say = Scenery.said
    Column(Modifier.fillMaxWidth().padding(top = if (ask) 10.dp else 22.dp, bottom = if (ask) 12.dp else 0.dp).clip(RoundedCornerShape(18.dp)).background(p.calB).padding(16.dp, 12.dp)) {
        T(if (Scenery.busy) "풍경을 넣고 있어요 ${(Scenery.done * 100).toInt()}%" else if (ask) "아직 그림이 없는 곳이 있어요" else "풍경 묶음", 16.sp, weight = FontWeight.Bold)
        T(say.ifEmpty { if (ask) "풍경 묶음 파일을 고르면 그림이 이 기기에 들어와요. 한 번만 넣으면 앱을 새로 받아도 남아요." else "새 지역의 묶음 파일을 받으면 여기에서 넣어요." }, 14.sp, Modifier.padding(top = 3.dp), if (say.isEmpty()) p.mut else p.ink)
        if (Scenery.busy) Box(Modifier.fillMaxWidth().padding(top = 10.dp).height(7.dp).clip(CircleShape).background(p.bg)) { Box(Modifier.fillMaxWidth(Scenery.done.coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(p.cal)) }
        else Row(Modifier.padding(top = 10.dp)) { Big("풍경 넣기", Glyph.PICTURE, ask) { pick.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) } } } }

/** Home이 명소 가까이에서 열렸을 때 한 번만 묻는다. 알림은 보내지 않는다 */
@Composable
internal fun Arrived(s: CalState, modifier: Modifier = Modifier) { val v = LocalSights.current ?: return; val w = LocalWeather.current ?: return; val p = LocalPalette.current
    DisposableEffect(Unit) { onDispose { v.added = null } }
    val done = v.added?.let { id -> v.all.firstOrNull { it.key == id } }; val at = w.exact.takeIf { w.on && w.spot?.here == true && w.sharp() && v.ready }
    val x = done ?: at?.let { (a, b) -> v.all.here(a, b, v.known) } ?: return
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(p.calB).padding(16.dp, 13.dp)) {
        T(if (done == null) "${x.name}에 왔어요" else "${x.name}, 풍경첩에 넣었어요", 17.sp, weight = FontWeight.Bold); if (done == null) T("가본 곳에 넣을까요? 명소 이름과 날짜만 남겨요.", 14.sp, Modifier.padding(top = 2.dp), p.mut)
        Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(8.dp)) {
            if (done == null) { Big("넣기", null, true) { v.visit(x.key, s.today); v.added = x.key }; Big("안 넣기", null, false, p.bg) { v.set(v[x.key].copy(asked = true)) } }
            else { Big("되돌리기", null, false, p.bg) { v.set(v[x.key].copy(been = false, day = null, asked = true)); v.added = null }; Big("풍경첩 보기", null, true) { v.added = null; s.sheet = Sheet.Album(open = x.key) } } } } }

@Composable
internal fun RowScope.Big(t: String, g: Glyph?, on: Boolean, soft: Color = LocalPalette.current.calB, onClick: () -> Unit) { val p = LocalPalette.current; val c = if (on) p.bg else p.cal
    Row(Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(15.dp)).background(if (on) p.cal else soft).tap(onClick = onClick).semantics(mergeDescendants = true) { selected = on }.padding(horizontal = 8.dp), Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) { if (g != null) Icon(g, 18.dp, c); T(t, 15.sp, Modifier.weight(1f, false), c, FontWeight.Bold, 1) } }

private enum class Sift(val label: String) { ALL("모두"), BEEN("가본 곳"), WANT("가고 싶은 곳") }
private const val OWN = "내 명소"
/** 한 명소를 보는 때 */
private enum class Hour(val label: String) { DAY("낮"), DUSK("노을"), NIGHT("밤") }

/** 풍경첩: 명소와 여행의 목록, 명소 하나, 여행 하나, 사진에서 찾기, 내 명소 넣기가 한 창 안에서 오간다 */
@Composable
fun ColumnScope.Album(s: CalState, x: Sheet.Album) { val v = LocalSights.current ?: return; val f = LocalFinder.current
    var at by remember { mutableStateOf(x.open) }; var form by remember { mutableStateOf<String?>(null) }; val scroll = rememberScrollState()
    var tab by remember { mutableStateOf(x.open?.let { id -> v.all.firstOrNull { it.key == id }?.let { if (it.file != null) OWN else it.region } }) }; var sift by remember { mutableStateOf(Sift.ALL) }; var broad by remember { mutableStateOf(false) }
    var trips by remember { mutableStateOf(x.trip != null) }; var trip by remember { mutableStateOf(x.trip) }; var finding by remember { mutableStateOf(false) }; var big by remember { mutableStateOf<Shown?>(null) }; var pale by remember { mutableStateOf<List<String>>(emptyList()) }
    val one = at?.let { id -> v.all.firstOrNull { it.key == id } }; val tour = trip?.let { id -> v.trips.firstOrNull { it.id == id } }
    LaunchedEffect(f, v.ready) { if (v.ready) f?.peek(v.all) }
    // 방금 채운 곳은 잠깐 흐리게 두었다가 하나씩 색이 돌아온다
    LaunchedEffect(pale) { if (pale.isNotEmpty()) { kotlinx.coroutines.delay(if (pale.size > 12) 60 else 220); pale = pale.drop(1) } }
    fun back() { when { big != null -> big = null; finding -> { if (f?.busy != null) f.stop(); finding = false }; form != null -> form = null; at != null && v.all.any { it.key == at } -> at = null; tour != null -> trip = null; trips && x.trip == null -> trips = false; x.back -> s.sheet = Sheet.Weather; else -> s.sheet = null } }
    BackHandler { back() }
    when {
        big != null && f != null -> PhotoBig(s, v, f, big!!, tour) { back() }
        finding && f != null -> FindPhotos(s, v, f, { back() }) { g -> finding = false; at = null; trip = null; trips = false; sift = Sift.BEEN; val keys = g.sights.toSet(); val l = v.all.filter { it.key in keys }; tab = l.groupingBy { if (it.file != null) OWN else it.region }.eachCount().maxByOrNull { it.value }?.key ?: tab; pale = l.map { it.key } }
        form != null -> SightForm(s, v, form!!, { back() }) { id -> form = null; at = id; tab = OWN; sift = Sift.ALL }
        one != null -> SightOne(s, v, one, { back() }, { l, i -> big = Shown(l, i, one) }, { at = null; trips = true; trip = it }) { form = it }
        tour != null -> TripOne(s, v, f, tour, { back() }, { at = it }) { l, i, k -> big = Shown(l, i, k) }
        else -> { val up: (() -> Unit)? = if (x.back) ({ if (x.back) s.sheet = Sheet.Weather }) else null; val swap: @Composable () -> Unit = { Segments(listOf(false to "명소", true to "여행"), trips, Modifier.fillMaxWidth().padding(bottom = 12.dp), true) { trips = it }; if (f != null) FindRow(v, f) { finding = true } }
            if (trips) TripBook(s, v, f, up, swap) { trip = it } else Book(s, v, up, scroll, tab, { tab = it }, sift, { sift = it }, broad, { broad = it }, { form = "" }, swap, pale.toSet()) { at = it } }
    }
}
@Composable
internal fun Top(t: String, back: (() -> Unit)?, end: @Composable RowScope.() -> Unit = {}) = Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
    if (back != null) IconTap(Glyph.LEFT, "뒤로", Modifier.offset(x = (-12).dp), 20.dp, 44.dp, onClick = back); T(t, 21.sp, Modifier.weight(1f).offset(x = if (back != null) (-8).dp else 0.dp), weight = FontWeight.Bold, lines = 1); end() }

@Composable
private fun ColumnScope.Book(s: CalState, v: Sights, back: (() -> Unit)?, scroll: androidx.compose.foundation.ScrollState, tab: String?, onTab: (String) -> Unit, sift: Sift, onSift: (Sift) -> Unit, broad: Boolean, onBroad: (Boolean) -> Unit, add: () -> Unit, head: @Composable () -> Unit, pale: Set<String>, open: (String) -> Unit) {
    val p = LocalPalette.current; val here = LocalWeather.current?.spot?.name?.substringBefore(' '); val regions = remember(v.all) { v.all.filter { it.file == null }.map { it.region }.distinct() }
    val now = tab ?: regions.firstOrNull { it == here } ?: regions.firstOrNull() ?: OWN; val all = v.all.filter { if (now == OWN) it.file != null else it.file == null && it.region == now }; val got = all.count { v.counts(it.key) }; val sum = all.count { !v[it.key].quiet }
    val list = all.filter { when (sift) { Sift.ALL -> true; Sift.BEEN -> v.counts(it.key); Sift.WANT -> v[it.key].want } }
    Top("풍경첩", back) { Box(Modifier.heightIn(min = 44.dp).tap { onBroad(!broad) }.padding(horizontal = 8.dp), Alignment.Center) { T(if (broad) "작게" else "넓게", 14.sp, color = p.mut, lines = 1) }; Box(Modifier.heightIn(min = 44.dp).tap("내 명소 추가", onClick = add).padding(start = 8.dp), Alignment.Center) { T("+ 추가", 15.sp, color = p.cal, weight = FontWeight.Bold, lines = 1) } }
    Column(Modifier.weight(1f, false).verticalScroll(scroll).padding(bottom = 20.dp)) {
        head(); val bare = v.all.any { !v.pictured(it) }; if (bare) SceneryRow(true); Chips((regions + OWN).map { it to it }, now) { onTab(it) }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp)) { T("가본 곳 $got", 14.sp, Modifier.weight(1f), weight = FontWeight.Bold, lines = 1); T("모두 $sum", 14.sp, color = p.mut, lines = 1) }
        Box(Modifier.fillMaxWidth().padding(top = 7.dp, bottom = 12.dp).height(7.dp).clip(CircleShape).background(p.calB)) { if (got > 0) Box(Modifier.fillMaxWidth(got / sum.toFloat()).fillMaxHeight().clip(CircleShape).background(p.cal)) }
        Chips(Sift.entries.map { it to it.label }, sift, onSift)
        if (list.isEmpty()) T(if (now == OWN && sift == Sift.ALL) "아직 없어요. + 추가를 눌러 첫 명소를 넣어 보세요." else "아직 없어요", 15.sp, Modifier.padding(vertical = 26.dp), p.mut)
        BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 14.dp)) { val n = ((maxWidth / 170.dp).toInt().coerceAtLeast(2)).let { if (broad) (it / 2).coerceAtLeast(1) else it }; val wide = (maxWidth - 10.dp * (n - 1)) / n
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) { list.chunked(n).forEach { r -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { r.forEach { x -> androidx.compose.runtime.key(x.key) { val k = v[x.key]
                Column(Modifier.weight(1f).tap("자세히") { open(x.key) }.semantics(mergeDescendants = true) { stateDescription = if (k.quiet) "묻지 않는 곳" else if (k.been) "가본 곳" else if (k.want) "가고 싶은 곳" else "아직 안 가본 곳" }) {
                    Box(Modifier.fillMaxWidth().height(if (broad) wide / 3 else (wide * .6f)).clip(RoundedCornerShape(16.dp)).background(p.s2)) { SightFace(x, Modifier.fillMaxSize(), !k.been && !k.quiet || x.key in pale)
                        if (v.counts(x.key)) Mark(Glyph.OK, p.cal, Color.White) else if (k.want) Mark(Glyph.STAR, Color.White, Color(0xFFC98A12)) }
                    T(x.name, 15.sp, Modifier.padding(top = 6.dp), weight = FontWeight.SemiBold, lines = 1); T(if (x.file != null) x.area.ifEmpty { "자리 없음" } else x.area.substringAfter(' '), 13.sp, color = p.mut, lines = 1) } } }
                repeat(n - r.size) { Spacer(Modifier.weight(1f)) } } } } }
        if (!bare) SceneryRow(false)
    } }
@Composable
private fun androidx.compose.foundation.layout.BoxScope.Mark(g: Glyph, back: Color, c: Color) = Box(Modifier.align(Alignment.TopEnd).padding(7.dp).size(26.dp).clip(CircleShape).background(back).border(2.dp, Color.White, CircleShape), Alignment.Center) { Icon(g, 14.dp, c) }
@Composable
internal fun <X> Chips(l: List<Pair<X, String>>, now: X, pick: (X) -> Unit) { val p = LocalPalette.current; @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { l.forEach { (x, t) -> val on = x == now; Box(Modifier.heightIn(min = 42.dp).clip(RoundedCornerShape(14.dp)).background(if (on) p.cal else p.s2).tap { pick(x) }.semantics { selected = on }.padding(horizontal = 13.dp), Alignment.Center) { T(t, 14.5.sp, color = if (on) p.bg else p.ink, weight = FontWeight.SemiBold, lines = 1) } } } }

/** 명소 하나의 풍경. 그날의 낮, 노을, 밤을 앱의 풍경과 똑같이 그린다 */
@Composable
private fun Look(x: Scene, day: LocalDate, hour: Hour, modifier: Modifier) { val c = LocalContext.current; val clock = wxClock(true)
    BoxWithConstraints(modifier.fillMaxWidth().aspectRatio(3f).clip(RoundedCornerShape(20.dp)).background(LocalPalette.current.s2).semantics { contentDescription = "${x.name} ${hour.label} 풍경" }) { val w = constraints.maxWidth; val h = constraints.maxHeight
        val b by produceState<Baked?>(null, x, day, hour, w, Scenery.turn) { val lat = x.lat ?: 35.18; val lon = x.lon ?: 129.08; val at = when (hour) { Hour.DAY -> day.atTime(12, 30); Hour.DUSK -> day.atStartOfDay().plusMinutes(sunTimes(day, lat, lon).second - 6L); Hour.NIGHT -> LocalDateTime.of(day, java.time.LocalTime.of(20, 40)) }
            value = withContext(Dispatchers.Default) { bake(c, x, heavens(at, lat, lon), Veil.CLEAR, w, h, 1f, false, hour = at.hour) } }
        b?.let { k -> Canvas(Modifier.fillMaxSize().graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)) { drawImage(k.base, dstSize = IntSize(size.width.toInt(), size.height.toInt())); alive(k, clock?.value ?: 0f, true) } } ?: if (!LocalSights.current!!.pictured(x)) T("이 기기에 아직 그림이 없어요", 14.sp, Modifier.align(Alignment.Center), LocalPalette.current.mut) else Unit } }

@Composable
private fun ColumnScope.SightOne(s: CalState, v: Sights, x: Scene, back: () -> Unit, big: (List<Long>, Int) -> Unit, tour: (String) -> Unit, edit: (String) -> Unit) { val f = LocalFinder.current; val put = LocalSightPhotos.current; val went = v.visits(x.key); val p = LocalPalette.current; val r = v[x.key]; val pinned = s.prefs.hung == x.key
    var hour by remember(x.key) { mutableStateOf(Hour.DAY) }; var dating by remember(x.key) { mutableStateOf<YearMonth?>(null) }
    Top(x.name, back); Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
        T(x.area.ifEmpty { "자리는 적지 않았어요" } + if (r.been && went.any { it.count > 0 }) " · ${went.size}번 다녀옴 · 사진 ${went.sumOf { it.count }}장" else "", 15.sp, Modifier.padding(bottom = 10.dp), p.mut); Look(x, s.today, hour, Modifier); Segments(Hour.entries.map { it to it.label }, hour, Modifier.fillMaxWidth().padding(top = 10.dp), true) { hour = it }
        if (!v.pictured(x)) SceneryRow(true)
        Row(Modifier.padding(top = 14.dp), Arrangement.spacedBy(8.dp)) { Big("가본 곳", Glyph.OK, r.been) { dating = null; if (r.been) { val n = went.count { it.count > 0 }; val undo = v.leave(x.key); went.forEach { f?.refuse(x.key, it.day) }; if (n > 0) s.notice = Notice("다녀온 날 ${n}번을 함께 뺐어요", undo = undo) } else v.visit(x.key) }; Big("가고 싶은 곳", Glyph.STAR, r.want) { v.want(x.key) } }
        Row(Modifier.padding(top = 8.dp)) { Big(if (pinned) "Home에서 내리기" else "Home에 걸어 두기", Glyph.HOUSE, pinned) { s.set(s.prefs.copy(hung = if (pinned) "" else x.key)) } }
        if (pinned) Help("Home의 풍경만 이 그림이에요. 온도와 날씨는 보는 동네 그대로예요.")
        if (r.been && f != null && went.any { it.count > 0 }) Visits(s, v, f, x, went, big, tour)
        else if (r.been) { val d = r.day?.let(LocalDate::ofEpochDay); T(d?.let { "${it.year}년 ${it.monthValue}월 ${it.dayOfMonth}일" } ?: "날짜는 적지 않았어요", 17.sp, Modifier.padding(top = 20.dp, bottom = 6.dp), weight = FontWeight.Bold)
            val m = dating; if (m == null) Next(if (d == null) "날짜 적기" else "날짜 바꾸기", Glyph.CALENDAR) { dating = YearMonth.from(d ?: s.today) } else MonthPick(s, m, { dating = it }) { v.visit(x.key, it); dating = null } }
        else if (!r.quiet) { T("아직 안 가봤어요", 17.sp, Modifier.padding(top = 20.dp, bottom = 6.dp), weight = FontWeight.Bold); Next("여행 일정으로 적기", Glyph.CALENDAR) { s.sheet = null; s.create(); s.draft = s.draft?.let { val e = it.event.copy(name = x.name); it.copy(event = e, from = e) } } }
        if (f != null && put != null && !r.quiet) Next("사진 넣기", Glyph.PICTURE) { put(x) }
        Flip("여기는 묻지 않기", r.quiet, "우리 집처럼 늘 있는 곳에 켜세요. 왔는지 묻지 않고, 가본 곳으로 세지 않아요.") { v.quiet(x.key) }
        if (x.file != null) { Next("고치기", Glyph.PEN) { edit(x.key) }; Next("내 명소에서 지우기", Glyph.TRASH) { back(); val undo = v.remove(x.key); if (pinned) s.set(s.prefs.copy(hung = "")); s.notice = Notice("${x.name} 명소를 지웠어요") { undo(); if (pinned) s.set(s.prefs.copy(hung = x.key)) } } }
    } }

/** GPT에 사진과 함께 주는 말. 앱의 그림체와 같게 그려 준다 */
internal const val ASK_GPT = "이 사진의 장소를 가로 3 세로 1 비율의 풍경 그림으로 그려 줘. 맑은 낮, 밝고 선명한 애니메이션 배경 그림체. 하늘은 구름이 거의 없는 파란색. 주인공은 오른쪽에 크게, 왼쪽은 비워 둬. 글자와 사람은 넣지 마."
/** 내 명소를 넣거나 고친다. [id]가 비면 새로 넣는다 */
@Composable
private fun ColumnScope.SightForm(s: CalState, v: Sights, id: String, back: () -> Unit, done: (String) -> Unit) { val p = LocalPalette.current; val c = LocalContext.current; val scope = rememberCoroutineScope(); val was = remember(id) { if (id.isEmpty()) SightRow("", near = true, been = true) else v[id] }
    var pic by remember { mutableStateOf<Bitmap?>(null) }; var at by remember { mutableFloatStateOf(.5f) }; var row by remember { mutableStateOf(was) }; var name by remember { mutableStateOf(was.name.orEmpty()) }; var busy by remember { mutableStateOf("") }; var say by remember { mutableStateOf("") }; var word by remember { mutableStateOf<String?>(null) }; val w = LocalWeather.current
    val pick = rememberPhotoPick({ say = it }) { l -> scope.launch { busy = "사진을 읽는 중"; val f = File(c.cacheDir, "sight-pick.jpg"); pic = if (savePhoto(c, l.first(), f)) withContext(Dispatchers.IO) { BitmapFactory.decodeFile(f.path).also { f.delete() } } else null; say = if (pic == null) "사진을 읽지 못했어요" else ""; at = .5f; busy = "" } }
    fun locate() { val x = w ?: return; busy = "있는 곳을 찾는 중"; x.whereabouts({ (a, b), t -> busy = ""; say = ""; word = null; row = row.copy(lat = a, lon = b, area = t.area) }) { busy = ""; say = "있는 곳을 찾지 못했어요. 동네를 찾아 골라 주세요." } }
    val ask = rememberLauncherForActivityResult(RequestMultiplePermissions()) { if (w?.allowed() == true) locate() else say = "위치를 허용하지 않았어요. 동네를 찾아 골라 주세요." }
    Top(if (id.isEmpty()) "내 명소 추가" else "내 명소 고치기", back); Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
        val b = pic; val shape = RoundedCornerShape(20.dp); val face = Modifier.fillMaxWidth().aspectRatio(3f).clip(shape).background(p.s2)
        if (b != null) { val img = remember(b) { b.asImageBitmap() }; androidx.compose.foundation.Image(img, "넣을 그림", face, BiasAlignment(1f, at * 2 - 1), ContentScale.Crop)
            if (b.height * 3 > b.width * 1.05f) { T("위아래 맞추기", 13.sp, Modifier.padding(top = 10.dp), p.mut); Slider(at, { at = it }, Modifier.semantics { contentDescription = "위아래 맞추기" }, colors = SliderDefaults.colors(p.cal, p.cal, inactiveTrackColor = p.calB)) } }
        else if (id.isNotEmpty()) SightFace(v.all.first { it.key == id }, face) else Box(face.tap("사진 고르기") { pick.gallery() }, Alignment.Center) { Column(horizontalAlignment = Alignment.CenterHorizontally) { Icon(Glyph.PICTURE, 24.dp, p.mut); T("그림이나 사진을 골라 주세요", 14.sp, Modifier.padding(top = 5.dp), p.mut) } }
        Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(8.dp)) { Big("사진 고르기", null, false) { pick.gallery() }; Big("GPT 부탁말 복사", null, false) { c.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("부탁말", ASK_GPT)); say = "복사했어요. GPT에 사진과 함께 붙여 넣으세요." } }
        Help("부탁말을 사진과 함께 GPT에 주면 앱과 같은 그림체로 그려 줘요. 받은 그림을 저장해 여기서 고르면 돼요.")
        Sub("이름"); Find(name, "예: 좋아하는 산책길", slim = true) { name = it.take(30) }
        Sub("자리"); if (!row.area.isNullOrEmpty()) T(row.area!!, 16.sp, Modifier.padding(bottom = 8.dp), weight = FontWeight.SemiBold)
        Row(Modifier, Arrangement.spacedBy(8.dp)) { Big("지금 있는 곳", null, false) { if (busy.isEmpty()) { if (w?.sharp() == true) locate() else ask.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) } }; Big("동네 찾기", null, false) { word = if (word == null) "" else null } }
        word?.let { q -> Find(q, "동네 찾기 (물금읍, 해운대구)") { word = it }; remember(q) { w?.places(q).orEmpty().take(8) }.forEach { t -> Next(t.full) { row = row.copy(lat = t.lat, lon = t.lon, area = t.area); word = null } } }
        Flip("근처에 가면 이 그림 보이기", row.near && row.lat != null, if (row.lat == null) "자리를 적으면 켤 수 있어요" else "Home의 풍경이 이 그림으로 바뀌어요") { if (row.lat != null) row = row.copy(near = it) }
        if (id.isEmpty()) Flip("가본 곳에 넣기", row.been) { row = row.copy(been = it) }
        if (say.isNotEmpty() || busy.isNotEmpty()) T(busy.ifEmpty { say }, 14.sp, Modifier.padding(vertical = 8.dp), p.cal, FontWeight.Bold)
        Wide(if (id.isEmpty()) "풍경첩에 넣기" else "고친 대로 두기", Glyph.OK, true, solid = true) { if (busy.isNotEmpty()) return@Wide
            if (pic == null && id.isEmpty()) { say = "그림이나 사진을 먼저 골라 주세요"; return@Wide }; if (name.isBlank()) { say = "이름을 적어 주세요"; return@Wide }
            busy = "넣는 중"; scope.launch { val got = pic?.let { x -> withContext(Dispatchers.IO) { runCatching { v.store(x, at) }.getOrNull() } }; busy = ""
                if (pic != null && got == null) { say = "그림을 저장하지 못했어요. 저장 공간이 넉넉한지 봐 주세요."; return@launch }
                val new = id.ifEmpty { java.util.UUID.randomUUID().toString() }; v.set(row.copy(id = new, name = name.trim(), near = row.near && row.lat != null, file = got?.first ?: row.file, line = if (got != null) got.second else row.line, made = if (id.isEmpty()) System.currentTimeMillis() else row.made)); done(new) } }
        Help("그림과 이름, 자리는 이 기기에만 두고 날씨를 받을 때 보내지 않아요. 동기화를 켰으면 잠가서 내 다른 기기로만 가요.")
    } }
