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
import androidx.compose.foundation.horizontalScroll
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
import kr.itda.data.Shelf
import kr.itda.data.shelf
import kr.itda.data.shelved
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

val LocalPlaceFind = staticCompositionLocalOf { kr.itda.data.PlaceFind() }

/** GPT에 사진과 함께 주는 말. 앱의 그림체와 같게 그려 준다 */
internal const val ASK_GPT = "이 사진의 장소를 가로 3 세로 1 비율의 풍경 그림으로 그려 줘. 맑은 낮, 밝고 선명한 애니메이션 배경 그림체. 하늘은 구름이 거의 없는 파란색. 주인공은 오른쪽에 크게, 왼쪽은 비워 둬. 글자와 사람은 넣지 마."
/** 낮 그림과 함께 주는 말. 낮과 같은 구도여야 밤에 그대로 이어진다 */
internal const val ASK_NIGHT = "이 그림을 구도와 건물의 자리는 그대로 두고 밤으로 바꿔 줘. 가로 3 세로 1 비율. 하늘은 별도 달도 없는 짙은 남색, 창문과 가로등에는 따뜻한 불빛. 글자와 사람은 넣지 마."
/** 이 명소로 볼 둘레 */
private val ROUNDS = listOf(.1 to "100m", .3 to "300m", .5 to "500m", 1.0 to "1km", 3.0 to "3km")

/** 넣는 중인 그림 한 장. [was]는 이미 저장된 것이고, 새로 고른 것은 [day]와 [night]다 */
private data class Put(val was: Shelf?, val day: Bitmap? = null, val night: Bitmap? = null, val at: Float = .5f, /** 저장된 밤 그림을 뺀다 */ val bare: Boolean = false) {
    val dark: Boolean get() = night != null || was?.dark != null && !bare }

/** 내 명소를 넣거나 고친다. [id]가 비면 새로 넣는다 */
@Composable
internal fun ColumnScope.SightForm(s: CalState, v: Sights, id: String, back: () -> Unit, done: (String) -> Unit) { val p = LocalPalette.current; val c = LocalContext.current; val scope = rememberCoroutineScope(); val was = remember(id) { if (id.isEmpty()) SightRow("", near = true, been = true) else v[id] }
    var l by remember { mutableStateOf(was.shelf.map { Put(it) }) }; var on by remember { mutableStateOf(0) }; var dark by remember { mutableStateOf(false) }; var row by remember { mutableStateOf(was) }; var name by remember { mutableStateOf(was.name.orEmpty()) }; var busy by remember { mutableStateOf("") }; var say by remember { mutableStateOf("") }; var word by remember { mutableStateOf<String?>(null) }; var seek by remember { mutableStateOf<String?>(null) }; var found by remember { mutableStateOf<List<kr.itda.data.FoundPlace>?>(null) }
    val w = LocalWeather.current; val finder = LocalPlaceFind.current; var into by remember { mutableStateOf("") }; val one = l.getOrNull(on)
    suspend fun read(u: android.net.Uri): Bitmap? { val f = File(c.cacheDir, "sight-pick.jpg"); return if (savePhoto(c, u, f)) withContext(Dispatchers.IO) { BitmapFactory.decodeFile(f.path).also { f.delete() } } else null }
    val pick = rememberPhotoPick({ say = it }) { u -> scope.launch { busy = "사진을 읽는 중"; say = ""
        when (into) { "more" -> u.take(MOST - l.size).forEach { x -> read(x)?.let { l = l + Put(null, it); on = l.lastIndex } ?: run { say = "읽지 못한 사진이 있어요" } }
            "night" -> read(u.first())?.let { b -> l = l.mapIndexed { i, x -> if (i == on) x.copy(night = b, bare = false) else x } } ?: run { say = "사진을 읽지 못했어요" }
            else -> read(u.first())?.let { b -> l = if (l.isEmpty()) listOf(Put(null, b)) else l.mapIndexed { i, x -> if (i == on) x.copy(day = b, at = .5f) else x } } ?: run { say = "사진을 읽지 못했어요" } }
        busy = "" } }
    fun choose(x: String) { if (busy.isEmpty()) { into = x; pick.gallery() } }
    fun locate() { val x = w ?: return; busy = "있는 곳을 찾는 중"; x.whereabouts({ (a, b), t -> busy = ""; say = ""; word = null; seek = null; row = row.copy(lat = a, lon = b, area = t.area) }) { busy = ""; say = "있는 곳을 찾지 못했어요. 동네를 찾아 골라 주세요." } }
    val ask = rememberLauncherForActivityResult(RequestMultiplePermissions()) { if (w?.allowed() == true) locate() else say = "위치를 허용하지 않았어요. 동네를 찾아 골라 주세요." }
    fun search() { val q = seek.orEmpty(); if (q.isBlank() || busy.isNotEmpty()) return; busy = "자리를 찾는 중"; say = ""; found = null; scope.launch { found = try { finder.find(q) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { say = "찾지 못했어요. 인터넷에 이어졌는지 봐 주세요."; null }; busy = "" } }
    @Composable fun face(x: Put, night: Boolean, m: Modifier) { val b = if (night) x.night else x.day; val file = if (night) x.was?.dark.takeIf { !x.bare } else x.was?.file
        if (b != null) { val img = remember(b) { b.asImageBitmap() }; androidx.compose.foundation.Image(img, null, m, BiasAlignment(1f, x.at * 2 - 1), ContentScale.Crop) } else if (file != null) SightFace(Scene(file, "", .6f, false, emptyList(), file = file), m, just = true) else Box(m.background(p.s2)) }
    Top(if (id.isEmpty()) "내 명소 추가" else "내 명소 고치기", back); Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
        val shape = RoundedCornerShape(20.dp); val frame = Modifier.fillMaxWidth().aspectRatio(3f).clip(shape).background(p.s2)
        if (one == null) Box(frame.tap("사진 고르기") { choose("") }, Alignment.Center) { Column(horizontalAlignment = Alignment.CenterHorizontally) { Icon(Glyph.PICTURE, 24.dp, p.mut); T("그림이나 사진을 골라 주세요", 14.sp, Modifier.padding(top = 5.dp), p.mut) } }
        else { if (dark && !one.dark) Box(frame.tap("밤 그림 고르기") { choose("night") }, Alignment.Center) { Column(horizontalAlignment = Alignment.CenterHorizontally) { Icon(Glyph.PICTURE, 24.dp, p.mut); T("밤 그림을 골라 주세요", 14.sp, Modifier.padding(top = 5.dp), p.mut) } } else Box(frame.semantics { contentDescription = if (dark) "밤 그림" else "넣을 그림" }) { face(one, dark, Modifier.fillMaxSize()) }
            val b = if (dark) one.night else one.day
            if (b != null && b.height * 3 > b.width * 1.05f) { T("위아래 맞추기", 13.sp, Modifier.padding(top = 10.dp), p.mut); Slider(one.at, { a -> l = l.mapIndexed { i, x -> if (i == on) x.copy(at = a) else x } }, Modifier.semantics { contentDescription = "위아래 맞추기" }, colors = SliderDefaults.colors(p.cal, p.cal, inactiveTrackColor = p.calB)) }
            // 그림 여러 장. 누르면 그 그림을 고친다
            Row(Modifier.fillMaxWidth().padding(top = 10.dp).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                l.forEachIndexed { i, x -> Box(Modifier.size(96.dp, 48.dp).clip(RoundedCornerShape(12.dp)).then(if (i == on && l.size > 1) Modifier.border(2.5.dp, p.cal, RoundedCornerShape(12.dp)) else Modifier).tap("${i + 1}번째 그림") { on = i }.semantics { selected = i == on }) { face(x, false, Modifier.fillMaxSize()) } }
                if (l.size < MOST) Row(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).background(p.calB).tap { choose("more") }.padding(horizontal = 13.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) { T("+ 그림 더 넣기", 14.sp, color = p.cal, weight = FontWeight.Bold, lines = 1) } }
            Segments(listOf(false to "낮 그림", true to "밤 그림"), dark, Modifier.fillMaxWidth().padding(top = 10.dp), true) { dark = it } }
        Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(8.dp)) { Big(if (one == null) "사진 고르기" else if (dark) { if (one.dark) "밤 그림 바꾸기" else "밤 그림 고르기" } else "그림 바꾸기", null, false) { choose(if (dark && one != null) "night" else "") }; Big("GPT 부탁말 복사", null, false) { c.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("부탁말", if (dark) ASK_NIGHT else ASK_GPT)); say = if (dark) "복사했어요. GPT에 낮 그림과 함께 붙여 넣으세요." else "복사했어요. GPT에 사진과 함께 붙여 넣으세요." } }
        if (one != null && dark && one.dark) Next("밤 그림 빼기", Glyph.TRASH) { l = l.mapIndexed { i, x -> if (i == on) x.copy(night = null, bare = true) else x } }
        else if (one != null && !dark && l.size > 1) Next("이 그림 빼기", Glyph.TRASH) { l = l.filterIndexed { i, _ -> i != on }; on = on.coerceAtMost(l.lastIndex) }
        Help(if (dark) "밤 그림이 없으면 낮 그림을 어둡게 해서 보여 줘요. 낮과 구도가 같은 그림을 넣으면 밤에 불이 켜진 모습으로 이어져요." else "부탁말을 사진과 함께 GPT에 주면 앱과 같은 그림체로 그려 줘요. 받은 그림을 저장해 여기서 고르면 돼요.")
        Sub("이름"); Find(name, "예: 좋아하는 산책길", slim = true) { name = it.take(30) }
        Sub("자리"); if (!row.area.isNullOrEmpty()) T(row.area!!, 16.sp, Modifier.padding(bottom = 8.dp), weight = FontWeight.SemiBold)
        Row(Modifier, Arrangement.spacedBy(8.dp)) { Big("지금 있는 곳", null, false) { if (busy.isEmpty()) { if (w?.sharp() == true) locate() else ask.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) } }; Big("자리 찾기", null, seek != null) { word = null; found = null; seek = if (seek == null) name else null }; Big("동네 찾기", null, word != null) { seek = null; word = if (word == null) "" else null } }
        seek?.let { q -> Spacer(Modifier.height(8.dp)); Find(q, "찾을 이름 (다대포 해변공원)", slim = true, done = { search() }) { seek = it.take(60); found = null }; Row(Modifier.padding(top = 8.dp)) { Big("이 이름으로 찾기", null, true) { search() } }
            Help("위에 적은 이름만 오픈스트리트맵에 보내 자리를 찾아요. 내 위치나 사진은 보내지 않아요.")
            found?.let { f -> if (f.isEmpty()) T("찾지 못했어요. 이름을 짧게 바꿔 보세요.", 15.sp, Modifier.padding(vertical = 8.dp), p.mut)
                f.forEach { x -> Column(Modifier.fillMaxWidth().heightIn(min = 52.dp).tap("이 자리로 하기") { scope.launch { val a = withContext(Dispatchers.IO) { w?.areaOf(x.lat, x.lon).orEmpty() }; row = row.copy(lat = x.lat, lon = x.lon, area = a.ifEmpty { x.address }); if (name.isBlank()) name = x.name.take(30); seek = null; found = null } }.semantics(mergeDescendants = true) {}.padding(vertical = 7.dp)) { T(x.name, 15.5.sp, weight = FontWeight.SemiBold, lines = 1); T(x.address, 13.sp, color = p.mut, lines = 1) } }
                if (f.isNotEmpty()) T("© OpenStreetMap 기여자", 12.sp, Modifier.padding(top = 4.dp), p.mut) } }
        word?.let { q -> Spacer(Modifier.height(8.dp)); Find(q, "동네 찾기 (물금읍, 해운대구)") { word = it }; remember(q) { w?.places(q).orEmpty().take(8) }.forEach { t -> Next(t.full) { row = row.copy(lat = t.lat, lon = t.lon, area = t.area); word = null } } }
        if (row.lat != null) { Sub("둘레"); Chips(ROUNDS, row.round ?: 1.0) { row = row.copy(round = it) }; Help("이 안에서 찍은 사진을 이 명소로 보고, 이 안에 들어오면 왔는지 물어요. 가게나 공원은 좁게, 산이나 호수는 넓게 두세요.") }
        Flip("근처에 가면 이 그림 보이기", row.near && row.lat != null, if (row.lat == null) "자리를 적으면 켤 수 있어요" else "Home의 풍경이 이 그림으로 바뀌어요") { if (row.lat != null) row = row.copy(near = it) }
        if (id.isEmpty()) Flip("가본 곳에 넣기", row.been) { row = row.copy(been = it) }
        if (say.isNotEmpty() || busy.isNotEmpty()) T(busy.ifEmpty { say }, 14.sp, Modifier.padding(vertical = 8.dp), p.cal, FontWeight.Bold)
        Wide(if (id.isEmpty()) "풍경첩에 넣기" else "고친 대로 두기", Glyph.OK, true, solid = true) { if (busy.isNotEmpty()) return@Wide
            if (l.isEmpty()) { say = "그림이나 사진을 먼저 골라 주세요"; return@Wide }; if (name.isBlank()) { say = "이름을 적어 주세요"; return@Wide }
            busy = "넣는 중"; scope.launch { val got = withContext(Dispatchers.IO) { runCatching { l.map { x -> val a = x.day?.let { v.store(it, x.at) }; val n = x.night?.let { v.store(it, x.at).first } ?: x.was?.dark?.takeIf { !x.bare }; Shelf(a?.first ?: x.was!!.file, if (a != null) a.second else x.was!!.line, n) } }.getOrNull() }; busy = ""
                if (got == null) { say = "그림을 저장하지 못했어요. 저장 공간이 넉넉한지 봐 주세요."; return@launch }
                val new = id.ifEmpty { java.util.UUID.randomUUID().toString() }; v.set(row.copy(id = new, name = name.trim(), near = row.near && row.lat != null, face = row.face?.let { k -> l.indexOfFirst { x -> x.was?.file == (if (k == id) was.file else k) } }?.let { i -> if (i < 0) null else if (i == 0) new else got[i].file }, hid = row.hid?.lines()?.mapNotNull { k -> l.indexOfFirst { x -> x.was?.file == (if (k == id) was.file else k) }.let { i -> if (i < 0) null else if (i == 0) new else got[i].file } }?.joinToString("\n")?.ifEmpty { null }, made = if (id.isEmpty()) System.currentTimeMillis() else row.made).shelved(got)); done(new) } }
        Help("그림과 이름, 자리는 이 기기에만 두고 날씨를 받을 때 보내지 않아요. 동기화를 켰으면 잠가서 내 다른 기기로만 가요.")
    } }
/** 한 명소에 넣는 그림의 수 */
private const val MOST = 8
