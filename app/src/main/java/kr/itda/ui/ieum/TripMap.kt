package kr.itda.ui.ieum

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kr.itda.R
import kr.itda.core.Frame
import kr.itda.core.Bounds
import kr.itda.core.JOINED
import kr.itda.core.Land
import kr.itda.core.Pt
import kr.itda.core.Scene
import kr.itda.core.around
import kr.itda.core.frame
import kr.itda.core.readLand
import kr.itda.core.tags
import kr.itda.ui.T

/** 날마다의 색. 지도와 기둥이 같은 색을 쓴다 */
internal val TripInks = listOf(Color(0xFF2C6E51), Color(0xFFD9622B), Color(0xFF3B5FB5), Color(0xFF8A4FA3), Color(0xFFB5832A), Color(0xFF2B8C99), Color(0xFFB5475F))
internal fun tripInk(k: Int) = TripInks[k % TripInks.size]
private val Ghost = Color(0xFF8B93A0); private val Paper = Color(0xFFFFFEF9); private val MapInk = Color(0xFF23272F); private val Sea = Color(0xFFCFE6EE)

private var held: Land? = null
internal suspend fun landOf(c: Context): Land? = held ?: withContext(Dispatchers.IO) { runCatching { readLand(c.resources.openRawResource(R.raw.land).use { it.readBytes() }) }.getOrNull() }?.also { held = it }

/** 지도에 그릴 것. [days]는 날마다 간(갈) 곳, [ghost]는 견주어 볼 다른 길, [only]가 있으면 그 날만 진하게 본다 */
internal class TripView(val days: List<List<Scene>>, val ghost: List<List<Scene>> = emptyList(), val only: Int? = null, /** 아직 가지 않은 길은 점선이다 */ val dotted: Boolean = false)
private fun Scene.spot() = if (lat != null && lon != null) lat!! to lon!! else null

/** 땅의 테두리와 행정구역, 산을 미리 셈해 둔 것 */
internal class Ground(/** 시도를 나누는 선 */ val zones: Path, /** 시군구를 나누는 선 */ val towns: Path, /** 구역의 이름. 시도인지가 함께 든다 */ val places: List<Triple<String, Pt, Boolean>>, val frame: Frame, val land: List<Path>, val water: List<Path>, val peaks: List<Pair<String, Pt>>)
internal fun ground(l: Land, z: Bounds?, /** 광주와 전남을 묶어 본다 */ one: Boolean, x: TripView, w: Float, h: Float, pad: Float, u: Float): Ground? { val at = (x.days + x.ghost).flatten().mapNotNull { it.spot() }; val f = frame(l.around(at), w, h, pad) ?: return null
    fun path(r: FloatArray) = Path().apply { for (i in r.indices step 2) if (i == 0) moveTo(r[0], r[1]) else lineTo(r[i], r[i + 1]); close() }
    val (wet, dry) = l.rings.filter(f::sees).map { it.water to f.cut(it) }.filter { it.second.size >= 6 }.partition { it.first }
    // 명소 지도와 같은 선과 이름이다. 시군구는 다가갔을 때만 나온다
    val s = f.unit / u; fun edges(wide: Boolean) = Path().apply { z?.edges.orEmpty().forEach { e -> if (e.wide(one) != wide || e.east < f.west || e.west > f.east || e.north < f.south || e.south > f.north) return@forEach; var lx = 0f; var ly = 0f
        for (i in e.at.indices step 2) { val p = f.on(e.at[i + 1], e.at[i]); if (i == 0) moveTo(p.x, p.y) else if (i < e.at.size - 2 && kotlin.math.abs(p.x - lx) + kotlin.math.abs(p.y - ly) < .8f * u) continue else lineTo(p.x, p.y); lx = p.x; ly = p.y } } }
    val names = z?.places.orEmpty().filter { q -> q.zone == s < 330 && q.room * s >= (if (q.zone) 24 else 20) && !(one && q.zone && q.name == "광주") }.map { q -> Triple(if (one && q.zone && q.name == "전남") JOINED else q.name, f.on(q.lat, q.lon), q.zone) }.filter { (_, p) -> p.x in 0f..w && p.y in 0f..h }
    return Ground(edges(true), if (s > 190) edges(false) else Path(), names, f, dry.map { path(it.second) }, wet.map { path(it.second) }, l.peaks.map { it.name to f.on(it.lat, it.lon) }.filter { (_, p) -> p.x in 20f..w - 20 && p.y in 20f..h - 20 }.take(6)) }

/** 들른 차례대로 잇는 지도. 길이 아니라 차례이고, 실제 도로는 그리지 않는다. [u]는 이 그림에서의 1dp다 */
internal fun DrawScope.tripMap(g: Ground, x: TripView, m: TextMeasurer, u: Float, big: Boolean) { val d = Density(1f, 1f); val k = if (big) 1.25f else 1f
    drawRect(Sea)
    clipRect { g.land.forEach { drawPath(it, Color(0xFFF6F3E4)); drawPath(it, Color(0xFFA9C9B4), style = Stroke(1.4f * u, join = StrokeJoin.Round)) }; g.water.forEach { drawPath(it, Sea) }; drawPath(g.towns, Color(0xFFD2CAA8), style = Stroke(.9f * u)); drawPath(g.zones, Color(0xFFB0A780), style = Stroke(1.5f * u))
        fun words(t: String, size: Float, c: Color, w: FontWeight = FontWeight.Bold) = m.measure(t, TextStyle(fontSize = (size * k * u).sp, fontWeight = w, color = c), maxLines = 1, softWrap = false, density = d)
        // 번호는 여행 처음부터 이어진다. 같은 곳을 두 번 들렀으면 점은 하나다
        var n = 0; val put = ArrayList<Triple<Scene, Int, Color>>(); x.days.forEachIndexed { i, l -> l.forEach { s -> n++; if (s.spot() != null && (x.only == null || x.only == i) && put.none { it.first.key == s.key }) put += Triple(s, n, tripInk(i)) } }
        val at = put.map { it.first.spot()!! }.map { g.frame.on(it.first, it.second) }; val r = 9.5f * k * u; val t = put.map { words(it.first.name, 12.5f, MapInk) }; val where = tags(at, t.map { it.size.width.toFloat() to it.size.height.toFloat() }, r, size.width, size.height)
        val own = x.days.flatten().mapTo(HashSet()) { it.name }; val hills = g.peaks.filter { it.first !in own }; hills.forEach { (n, p) -> val t = words(n, 10.5f, Color(0xFF5B6470), FontWeight.Medium); drawPath(Path().apply { moveTo(p.x - 15 * u, p.y + 9 * u); lineTo(p.x, p.y - 9 * u); lineTo(p.x + 15 * u, p.y + 9 * u); close() }, Color(0xFFCFE0CD)); drawText(t, topLeft = Offset(p.x - t.size.width / 2, p.y + 9 * u)) }
        // 구역 이름은 점과 명소 이름, 산을 피해 적는다. 자리가 없으면 적지 않는다
        g.places.forEach { (n, p, zone) -> val w = words(n, if (zone) 13f else 11f, Color(0xFF8A8264), if (zone) FontWeight.Bold else FontWeight.Medium); val a = Offset(p.x - w.size.width / 2f, p.y - w.size.height / 2f); val box = androidx.compose.ui.geometry.Rect(a, androidx.compose.ui.geometry.Size(w.size.width.toFloat(), w.size.height.toFloat())).inflate(2 * u)
            if (box.left < 0 || box.top < 0 || box.right > size.width || box.bottom > size.height || at.any { box.inflate(r).contains(Offset(it.x, it.y)) } || where.withIndex().any { (i, q) -> q != null && box.overlaps(androidx.compose.ui.geometry.Rect(q.x, q.y, q.x + t[i].size.width, q.y + t[i].size.height)) } || hills.any { box.overlaps(androidx.compose.ui.geometry.Rect(it.second.x - 20 * u, it.second.y - 10 * u, it.second.x + 20 * u, it.second.y + 24 * u)) }) return@forEach
            drawText(w, Color(0xFFF6F3E4), a, drawStyle = Stroke(3f * k * u, join = StrokeJoin.Round)); drawText(w, Color(0xFF8A8264), a, drawStyle = androidx.compose.ui.graphics.drawscope.Fill) }
        fun way(l: List<Scene>, c: Color, a: Float, dots: Boolean) { val q = l.mapNotNull { it.spot() }.map { g.frame.on(it.first, it.second) }; if (q.size < 2) return
            val path = Path().apply { moveTo(q[0].x, q[0].y); for (i in 1 until q.size) { val s = q[i - 1]; val e = q[i]; quadraticTo((s.x + e.x) / 2 - (e.y - s.y) * .16f, (s.y + e.y) / 2 + (e.x - s.x) * .16f, e.x, e.y) } }
            val wide = (if (dots) 3.6f else 3.2f) * k * u; drawPath(path, c, a, Stroke(wide, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = if (dots) PathEffect.dashPathEffect(floatArrayOf(.5f * u, wide * 2.1f)) else null)) }
        x.ghost.forEach { way(it, Ghost, .5f, false) }; x.ghost.flatten().distinctBy { it.key }.mapNotNull { it.spot() }.forEach { (a, b) -> val p = g.frame.on(a, b); drawCircle(Ghost, 5 * k * u, Offset(p.x, p.y), .65f) }
        x.days.forEachIndexed { i, l -> if (x.only == null || x.only == i) way(l, tripInk(i), 1f, x.dotted) }
        put.forEachIndexed { i, (_, no, c) -> val p = Offset(at[i].x, at[i].y); drawCircle(c, r, p); drawCircle(Paper, r, p, style = Stroke(2.2f * k * u)); val q = words("$no", if (no > 9) 9.5f else 11f, Color.White); drawText(q, topLeft = Offset(p.x - q.size.width / 2f, p.y - q.size.height / 2f)) }
        where.forEachIndexed { i, a -> if (a == null) return@forEachIndexed; val o = Offset(a.x, a.y); drawText(t[i], Paper, o, drawStyle = Stroke(3.6f * k * u, join = StrokeJoin.Round)); drawText(t[i], MapInk, o, drawStyle = androidx.compose.ui.graphics.drawscope.Fill) } } }

@Composable
internal fun TripMap(x: TripView, modifier: Modifier = Modifier, high: Dp? = null, say: String = "여행 지도") { val c = LocalContext.current; val land by produceState(held) { if (value == null) value = landOf(c) }; val zones by produceState<Bounds?>(null) { value = kr.itda.ui.home.boundsOf(c) }; val one = LocalIeum.current?.s?.prefs?.joined ?: true; val m = rememberTextMeasurer(64); val u = LocalDensity.current.density
    BoxWithConstraints(modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Sea).semantics { contentDescription = say }) { val big = maxWidth >= 620.dp; val h = high ?: (maxWidth * .68f).coerceIn(220.dp, 560.dp); val w = constraints.maxWidth.toFloat(); val hp = with(LocalDensity.current) { h.toPx() }
        val g = remember(land, zones, one, x.days, x.ghost, w, hp) { land?.let { ground(it, zones, one, x, w, hp, (if (big) 46 else 30) * u, u) } }
        Box(Modifier.fillMaxWidth().height(h)) { if (g != null) Canvas(Modifier.fillMaxSize()) { tripMap(g, x, m, u, big) }; T("지도 © OpenStreetMap 기여자, Overture Maps", 9.5.sp, Modifier.align(Alignment.BottomEnd).padding(7.dp, 4.dp), Color(0xFF5B7480), lines = 1) } } }
