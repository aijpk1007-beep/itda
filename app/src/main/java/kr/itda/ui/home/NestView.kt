package kr.itda.ui.home

import android.Manifest
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kr.itda.core.Scene
import kr.itda.core.common
import kr.itda.data.Nest
import kr.itda.data.Nests
import kr.itda.data.Scenery
import kr.itda.data.Shelf
import kr.itda.data.Sights
import kr.itda.data.nestDir
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Notice
import kr.itda.ui.ieum.Find
import kr.itda.ui.tap
import kr.ocrnote.ui.note.rememberPhotoPick
import kr.ocrnote.ui.note.savePhoto

/** 풍경첩 맨 위의 내 자리. 명소와 따로 센다 */
@Composable
internal fun NestRow(open: (String) -> Unit) { val n = LocalWeather.current?.nests ?: return; val p = LocalPalette.current
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(RoundedCornerShape(18.dp)).background(p.calB).padding(horizontal = 12.dp, vertical = 5.dp)) {
        n.all.forEach { x -> key(x.id) { val sc = remember(x, Scenery.turn) { n.scene(x) }
            Row(Modifier.fillMaxWidth().heightIn(min = 58.dp).tap("자세히") { open(x.id) }.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Box(Modifier.size(80.dp, 44.dp).clip(RoundedCornerShape(11.dp)).background(p.bg), Alignment.Center) { if (sc != null) SightFace(sc, Modifier.fillMaxSize(), just = true) else Icon(Glyph.HOUSE, 20.dp, p.cal) }
                Column(Modifier.weight(1f)) { T(x.name, 15.5.sp, weight = FontWeight.Bold, lines = 1); T(if (x.lat == null) "자리를 아직 정하지 않았어요" else "여기 있으면 Home에 나와요", 13.sp, color = p.mut, lines = 1) }; Icon(Glyph.RIGHT, 15.dp, p.mut) } } }
        Row(Modifier.fillMaxWidth().heightIn(min = 46.dp).tap { open("") }.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(9.dp), Alignment.CenterVertically) { Icon(if (n.all.isEmpty()) Glyph.HOUSE else Glyph.ADD, 19.dp, p.cal); T(if (n.all.isEmpty()) "우리 집 정하기" else "자리 더하기", 15.sp, Modifier.weight(1f), p.cal, FontWeight.Bold, 1) } } }

/** 내 자리 하나: 이름, 자리, 그림. 고치는 대로 저장한다 */
@Composable
internal fun ColumnScope.NestPage(s: CalState, v: Sights, id: String, back: () -> Unit) { val w = LocalWeather.current ?: return; val n = w.nests ?: return; val p = LocalPalette.current; val c = LocalContext.current; val go = rememberCoroutineScope()
    val mine = remember(id) { id.ifEmpty { Nests.id() } }; val x = n.all.firstOrNull { it.id == mine } ?: remember(id) { Nest(mine, Nests.NAMES.firstOrNull { k -> n.all.none { it.name == k } } ?: "내 자리") }
    var say by remember { mutableStateOf("") }; var name by remember(id) { mutableStateOf(x.name) }; var most by remember { mutableStateOf(12) }; val now = n.scene(x)
    fun here() { say = "있는 곳을 찾는 중"; w.whereabouts({ (a, b), _ -> n.set((n.all.firstOrNull { it.id == mine } ?: x).copy(lat = a, lon = b)); say = "여기를 ${toward(name)} 적었어요" }) { say = "있는 곳을 찾지 못했어요. 위치가 켜져 있는지 봐 주세요." } }
    val ask = rememberLauncherForActivityResult(RequestMultiplePermissions()) { if (w.sharp()) here() else say = "정확한 위치를 허용해야 적을 수 있어요" }
    fun pic(k: Shelf?) = n.set(x.copy(pic = k))
    val pick = rememberPhotoPick({ say = it }) { u -> go.launch { say = "그림을 담는 중"; val f = File(c.cacheDir, "sight-pick.jpg"); val r = if (savePhoto(c, u.first(), f)) withContext(Dispatchers.IO) { runCatching { BitmapFactory.decodeFile(f.path).also { f.delete() }?.let { v.store(it, .5f, nestDir(c)) } }.getOrNull() } else null; if (r == null) say = "그림을 읽지 못했어요" else { say = ""; pic(Shelf(r.first, r.second)) } } }
    Top(if (id.isEmpty()) "자리 더하기" else x.name, back); Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(3f).clip(RoundedCornerShape(20.dp)).background(p.s2).semantics { contentDescription = "고른 그림" }, Alignment.Center) { if (now != null) SightFace(now, Modifier.fillMaxSize(), just = true) else T("그림을 고르지 않으면 그 자리에 맞는 풍경이 나와요", 14.sp, Modifier.padding(horizontal = 16.dp), p.mut) }
        Sub("이름"); Chips(Nests.NAMES.map { it to it }, name) { name = it; n.set(x.copy(name = it)) }; androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp)); Find(name, "직접 적기", slim = true) { t -> name = t.replace('\n', ' ').take(12); if (name.isNotBlank()) n.set(x.copy(name = name.trim())) }
        Sub("자리"); Row { Big(if (x.lat == null) "지금 여기를 ${toward(name.ifBlank { x.name })}" else "지금 여기로 다시 정하기", Glyph.PIN, x.lat == null) { if (w.sharp()) here() else ask.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) } }
        if (say.isNotEmpty()) T(say, 14.sp, Modifier.padding(top = 8.dp), p.cal, FontWeight.Bold)
        Help(if (x.lat == null) "거기 있을 때 한 번 눌러 주세요. 자리는 이 기기에만 적고 동기화와 백업, 공유에 넣지 않아요. 그래서 기기마다 한 번씩 정해요." else "자리는 이 기기에만 있어요." + if (w.spot?.here == true) "" else " 날씨의 동네를 '지금 있는 곳'으로 두어야 Home에 나와요.")
        Sub("그림"); val l = remember(v.all, v.mine, Scenery.turn, x.lat) { val shared = Scenery.scenes(c).filter { it.name.isEmpty() && Scenery.has(c, it.key) }; val at = x.lat?.let { a -> x.lon?.let { a to it } } ?: w.exact; val rest = v.all.filter { it.file == null && v.pictured(it) && Scenery.has(c, it.key) }.let { r -> if (at != null) r.sortedBy { it.away(at) ?: 1e9 } else r }; shared.filter { !it.common } + v.mine.filter(v::pictured) + shared.filter { it.common } + rest }
        BoxWithConstraints(Modifier.fillMaxWidth()) { val m = if (maxWidth < 440.dp) 2 else 4; Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { l.take(most).chunked(m).forEach { r -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { r.forEach { k -> key(k.key) { val on = x.pic?.file == (k.file ?: k.key)
            Box(Modifier.weight(1f).aspectRatio(2.1f).clip(RoundedCornerShape(14.dp)).then(if (on) Modifier.border(3.dp, p.cal, RoundedCornerShape(14.dp)) else Modifier).background(p.s2).tap(if (on) "그림 빼기" else "이 그림으로") { if (on) pic(null) else go.launch { val t = withContext(Dispatchers.IO) { runCatching { n.take(k) }.getOrNull() }; if (t == null) say = "그림을 담지 못했어요" else pic(t) } }.semantics { selected = on; contentDescription = k.name.ifEmpty { "풍경 그림" } }) { SightFace(k, Modifier.fillMaxSize(), just = true); if (on) Box(Modifier.fillMaxSize().border(3.dp, p.cal, RoundedCornerShape(14.dp))) } } }; repeat(m - r.size) { Spacer(Modifier.weight(1f)) } } } } }
        if (l.size > most) Next("그림 더 보기", Glyph.DOWN) { most += 24 }
        Next("내 사진이나 그림 고르기", Glyph.PICTURE) { pick.gallery() }
        if (n.all.any { it.id == mine }) Next("이 자리 지우기", Glyph.TRASH) { val undo = n.remove(mine); back(); s.notice = Notice("${x.name} 자리를 지웠어요", undo = undo) }
        Help("명소가 아니라서 왔는지 묻지 않고, 가본 곳과 여행, 사진에서 찾기에도 들지 않아요.") } }
