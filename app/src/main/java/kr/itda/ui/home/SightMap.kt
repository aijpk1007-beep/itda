package kr.itda.ui.home

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.util.LruCache
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.UUID
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kr.itda.core.Area
import kr.itda.core.Bounds
import kr.itda.core.Flock
import kr.itda.core.JOINED
import kr.itda.core.Land
import kr.itda.core.MapAt
import kr.itda.core.PinAsk
import kr.itda.core.Rest
import kr.itda.core.Scene
import kr.itda.core.Trip
import kr.itda.core.flocks
import kr.itda.core.pinned
import kr.itda.core.plain
import kr.itda.core.readBounds
import kr.itda.core.rests
import kr.itda.core.spread
import kr.itda.core.strayed
import kr.itda.core.thin
import kr.itda.core.town
import kr.itda.core.zone
import kr.itda.data.Scenery
import kr.itda.data.Sights
import kr.itda.data.sightDir
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.IconTap
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.dateText
import kr.itda.ui.cal.nameOf
import kr.itda.ui.hold
import kr.itda.ui.ieum.LocalIeum
import kr.itda.ui.ieum.landOf
import kr.itda.ui.ieum.newTrip
import kr.itda.ui.tap

private const val GREEN = 0xFF2E6D53.toInt(); private const val CORAL = 0xFFD8604F.toInt(); private const val PAPER = 0xFFFFFEF9.toInt(); private const val INK = 0xFF292E36.toInt(); private const val SEA = 0xFFCFE6EE.toInt(); private const val FAINT = 0xFF8B98A3.toInt()

/** 지도에 보일 명소 하나와 그 표시 */
internal class Spotted(val x: Scene, val been: Boolean, val want: Boolean, val counts: Boolean, val pic: Scene?, val order: Int, /** 그림 없는 곳이고 아직 아무것도 적지 않았다 */ val bare: Boolean = false) { val at = x.lat!! to x.lon!!; val px = MapAt.wide(x.lon!!); val py = -x.lat!!; val key get() = x.key }
/** 멀리서 볼 때의 시도 하나 */
private class ZoneDot(val zone: String, val got: Int, val n: Int, val all: Int, val px: Double, val py: Double)
/** 지금의 지도에서 그림으로 놓을 것과 점으로 놓을 것 */
private class Laid(val at: MapAt, val zones: List<ZoneDot>, val pins: List<Spotted>, val dots: List<Spotted>, val named: Boolean, val fresh: Set<String>, /** 핀에 가리지 않는 구역 이름 */ val places: List<Area> = emptyList(), /** 그림 없는 곳의 점 */ val more: List<Spotted> = emptyList(), /** 그 가운데 이름을 적을 자리가 있는 곳 */ val told: Set<String> = emptySet())
/** 미리 그려 둔 땅. 화면보다 넉넉하다 */
private class Base(val img: ImageBitmap, val at: MapAt, val w: Float, val h: Float) { fun covers(a: MapAt, w: Float, h: Float): Boolean { val k = a.s / at.s; return k in .6..1.9 && (a.x - at.x).let { kotlin.math.abs(it) } * a.s + w / 2 <= this.w / 2 * k && (a.y - at.y).let { kotlin.math.abs(it) } * a.s + h / 2 <= this.h / 2 * k } }

/** 명소 지도가 보고 있는 것. 풍경첩 안에서 다른 곳에 다녀와도 그대로다 */
@Stable
internal class Charted {
    var at by mutableStateOf<MapAt?>(null); /** 고른 명소 */ var sel by mutableStateOf<String?>(null)
    /** 쉬는 날에 갈 곳을 보는 중 */ var rest by mutableStateOf(false); var off by mutableStateOf<LocalDate?>(null); var flock by mutableStateOf<String?>(null)
    /** 화면에 보이는 명소들 */ var seen by mutableStateOf<List<String>>(emptyList())
    /** 가야 할 곳. 지도의 폭과 높이(dp)를 받아 자리를 준다 */ var wish by mutableStateOf<((Float, Float) -> MapAt?)?>(null)
    fun show(l: List<Scene>, low: Float = 0f) { val p = l.filter { it.lat != null && it.lon != null }.let { a -> a.filter { it.lon!! < 130.5 }.ifEmpty { a } }.map { it.lat!! to it.lon!! }; if (p.isNotEmpty()) wish = { w, h -> MapAt.fit(p, w, h, low)?.let { /* 시도 동그라미가 아니라 명소가 보일 만큼은 다가간다 */ it.copy(s = max(it.s, 200.0)) } } }
    fun nation() { sel = null; flock = null; wish = { w, h -> MapAt.nation(w, h) } }
    fun calm() { rest = false; flock = null }
    private val busy = Mutex(); internal var base by mutableStateOf<Any?>(null); internal var whole by mutableStateOf<Any?>(null); internal var laid by mutableStateOf<Any?>(null); internal var beat by mutableIntStateOf(0); internal var fade by mutableFloatStateOf(1f)
    internal suspend fun <X> one(f: suspend () -> X) = busy.withLock { f() } }

/** 겹쳐 보이는 시도의 동그라미를 조금씩 비킨다. 경도, 위도 */
private val NUDGE = mapOf("서울" to (-.08 to .1), "인천" to (-.35 to -.05), "경기" to (.36 to -.3), "대전" to (.14 to -.14), "세종" to (-.08 to .2), "충남" to (-.3 to -.05), "충북" to (.25 to .1), "광주" to (-.05 to .05), "전남" to (.05 to -.22), "울산" to (.17 to .05), "부산" to (.08 to -.12), "경남" to (-.25 to .02), "경북" to (.15 to .15))

// ---- 한 번 그려 두고 옮겨 쓰는 조각들
private val bits = object : LruCache<String, Bitmap>(28 * 1024) { override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024 }
private fun bit(key: String, w: Float, h: Float, d: Float, f: android.graphics.Canvas.() -> Unit): Bitmap = bits[key] ?: Bitmap.createBitmap((w * d).toInt() + 1, (h * d).toInt() + 1, Bitmap.Config.ARGB_8888).also { b -> android.graphics.Canvas(b).apply { scale(d, d); f() }; bits.put(key, b) }
private fun fill(c: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c }
private fun line(c: Int, w: Float) = fill(c).apply { style = Paint.Style.STROKE; strokeWidth = w; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
private fun words(size: Float, c: Int, bold: Boolean) = fill(c).apply { textSize = size; typeface = if (bold) Typeface.DEFAULT_BOLD else medium; textAlign = Paint.Align.CENTER }
/** 바탕이 비치지 않게 둘레를 두른 이름 */
private fun label(t: String, size: Float, c: Int, bold: Boolean, d: Float, halo: Int = PAPER): Bitmap { val key = "t $t $size $c $d"; bits[key]?.let { return it }; val q = words(size, c, bold); val w = q.measureText(t) + 8; return bit(key, w, size * 1.7f, d) { val o = Paint(q).apply { style = Paint.Style.STROKE; strokeWidth = 3.4f; strokeJoin = Paint.Join.ROUND; color = halo }; drawText(t, w / 2, size * 1.2f, o); drawText(t, w / 2, size * 1.2f, q) } }
private fun dot(s: Spotted, d: Float) = bit("d ${s.been} ${s.want} ${s.bare} $d", 14f, 14f, d) { if (s.bare) { drawCircle(7f, 7f, 4.6f, fill(PAPER)); drawCircle(7f, 7f, 3.6f, line(0xFF6FA58A.toInt(), 1.7f)); return@bit }; drawCircle(7f, 7f, 5.4f, fill(PAPER)); drawCircle(7f, 7f, 4f, fill(if (s.want) CORAL else if (s.been) GREEN else FAINT)) }
private fun pinKey(s: Spotted, w: Float, on: Boolean, d: Float) = "p ${s.pic?.file ?: s.pic?.key} ${s.been} ${s.counts} ${s.want} $on $w $d ${Scenery.turn}"
/** 명소 그림 핀. 파일을 읽으므로 화면 밖에서 부른다. 안 가본 곳은 흐리고, 가고 싶은 곳은 산호색 테두리다 */
private fun pin(c: Context, s: Spotted, w: Float, on: Boolean, d: Float): Bitmap? { val x = s.pic ?: return null; val o = BitmapFactory.Options().apply { inSampleSize = 4 }; val pic = runCatching { if (x.file != null) BitmapFactory.decodeFile(File(sightDir(c), x.file!!).path, o) else Scenery.open(c, "${x.key}.webp").use { BitmapFactory.decodeStream(it, null, o) } }.getOrNull() ?: return null
    val h = w * 2 / 3; return bit(pinKey(s, w, on, d), w + 28, h + 34, d) { val l = 14f; val t = 14f; val mid = l + w / 2; val e = if (on) 3.5f else 2.5f; val edge = fill(if (s.want) CORAL else if (on) GREEN else PAPER)
        drawRoundRect(l - e, t - e, l + w + e, t + h + e, 12f, 12f, Paint(edge).apply { setShadowLayer(5f, 0f, 1.5f, 0x591D4A5A) }); drawPath(Path().apply { moveTo(mid - 6, t + h + e - 1); lineTo(mid, t + h + 9); lineTo(mid + 6, t + h + e - 1); close() }, edge)
        val box = RectF(l, t, l + w, t + h); val cut = min(pic.width, pic.height * 3 / 2); val face = fill(-1).apply { isFilterBitmap = true; if (!s.been) colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(.1f) }) }
        save(); clipPath(Path().apply { addRoundRect(box, 9.5f, 9.5f, Path.Direction.CW) }); drawBitmap(pic, Rect(pic.width - cut, 0, pic.width, pic.height), box, face); if (!s.been) drawRect(box, fill(0x8CF1F6F9.toInt())); restore()
        if (s.counts) { drawCircle(l + w - 3, t + 3, 8f, fill(GREEN)); drawCircle(l + w - 3, t + 3, 8f, line(PAPER, 1.6f)); drawPath(Path().apply { moveTo(l + w - 6.5f, t + 3); lineTo(l + w - 4, t + 5.5f); lineTo(l + w + .5f, t + .5f) }, line(PAPER, 2f)) }; pic.recycle() } }
private fun bubble(z: ZoneDot, sift: Sift, r: Float, d: Float) = bit("z ${z.zone} ${z.got} ${z.n} $sift $r $d", 2 * r + 16, 2 * r + 16, d) { val m = r + 8; val big = r > 25
    drawCircle(m, m, r, fill(PAPER).apply { setShadowLayer(5f, 0f, 1f, 0x401D4A5A) }); drawCircle(m, m, r - 3, line(if (sift == Sift.WANT) 0xFFF3CFC7.toInt() else 0xFFD5E8DC.toInt(), 4f)); if (sift != Sift.WANT && z.got > 0) drawArc(RectF(m - r + 3, m - r + 3, m + r - 3, m + r - 3), -90f, max(20f, 360f * z.got / z.all), false, line(GREEN, 4f))
    val long = z.zone.length > 2; drawText(z.zone, m, m + if (big) 0f else -1f, words(if (long) 9.5f else if (big) 14f else 12f, INK, true)); drawText(if (sift == Sift.ALL) "${z.got}/${z.all}" else "${z.n}", m, m + if (big) 15f else 11f, words(if (big) 12.5f else 10.5f, 0xFF4F5A66.toInt(), false)) }

/** 땅을 그린다. 화면 밖에서만 도는 점과 한 점으로 뭉치는 점은 건너뛴다 */
private fun ground(l: Land, z: Bounds, one: Boolean, at: MapAt, w: Float, h: Float, d: Float): Base { val q = min(d, sqrt(5e6f / (w * h))); val b = Bitmap.createBitmap((w * q).toInt().coerceAtLeast(1), (h * q).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888); val c = android.graphics.Canvas(b); c.scale(q, q); c.drawColor(SEA); val ox = w / 2 - at.x * at.s; val oy = h / 2 - at.y * at.s
    fun trace(water: Boolean) = Path().apply { for (r in l.rings) { if (r.water != water) continue; val x0 = MapAt.wide(r.west) * at.s + ox; val x1 = MapAt.wide(r.east) * at.s + ox; val y0 = -r.north * at.s + oy; val y1 = -r.south * at.s + oy; if (x1 < -4 || x0 > w + 4 || y1 < -4 || y0 > h + 4 || max(x1 - x0, y1 - y0) < .8) continue
        val n = r.at.size / 2
        fun x(i: Int) = (MapAt.wide(r.at[i * 2]) * at.s + ox).toFloat()
        fun y(i: Int) = (-r.at[i * 2 + 1] * at.s + oy).toFloat()
        fun side(u: Float, v: Float) = (if (u < -4) 1 else if (u > w + 4) 2 else 0) or (if (v < -4) 4 else if (v > h + 4) 8 else 0)
        var lx = x(0); var ly = y(0); var lc = side(lx, ly); moveTo(lx, ly); var nx = x(1 % n); var ny = y(1 % n); var nc = side(nx, ny)
        for (i in 1 until n) { val cx = nx; val cy = ny; val cc = nc; val j = (i + 1) % n; nx = x(j); ny = y(j); nc = side(nx, ny); if (lc and cc and nc != 0) continue; if (cc == 0 && kotlin.math.abs(cx - lx) + kotlin.math.abs(cy - ly) < .6f) continue; lineTo(cx, cy); lx = cx; ly = cy; lc = cc }; close() } }
    trace(false).let { c.drawPath(it, fill(0xFFF6F3E4.toInt())); c.drawPath(it, line(0xFFA9C9B4.toInt(), 1.4f)) }; c.drawPath(trace(true), fill(SEA))
    // 행정구역: 시도는 늘, 시군구는 다가가면. 얇은 것부터 그린다
    fun edges(wide: Boolean) = Path().apply { for (e in z.edges) { if (e.wide(one) != wide || MapAt.wide(e.east) * at.s + ox < 0 || MapAt.wide(e.west) * at.s + ox > w || -e.south * at.s + oy < 0 || -e.north * at.s + oy > h) continue; var lx = 0f; var ly = 0f
        for (i in e.at.indices step 2) { val x = (MapAt.wide(e.at[i]) * at.s + ox).toFloat(); val y = (-e.at[i + 1] * at.s + oy).toFloat(); if (i == 0) moveTo(x, y) else if (i < e.at.size - 2 && kotlin.math.abs(x - lx) + kotlin.math.abs(y - ly) < .8f) continue else lineTo(x, y); lx = x; ly = y } } }
    if (at.s > 190) c.drawPath(edges(false), line(0xFFD2CAA8.toInt(), .9f)); c.drawPath(edges(true), line(0xFFB0A780.toInt(), 1.5f)); return Base(b.asImageBitmap(), at, w, h) }

private var bounds: Bounds? = null
internal suspend fun boundsOf(c: Context): Bounds? = bounds ?: withContext(Dispatchers.IO) { runCatching { readBounds(c.resources.openRawResource(kr.itda.R.raw.bounds).use { it.readBytes() }) }.getOrNull()?.also { bounds = it } }

/** 쉬는 날인가. 근무표가 있으면 근무표를, 없으면 주말과 공휴일을 본다 */
internal fun CalState.free(d: LocalDate): Boolean = if (book.planOn(d)?.form != null) work(d)?.works == false else d.dayOfWeek == DayOfWeek.SATURDAY || d.dayOfWeek == DayOfWeek.SUNDAY || on(d).any { it.holiday }
private fun Rest.span() = if (from == to) "${dateText(from)} ${nameOf(from)}" else if (from.month == to.month) "${dateText(from)} – ${to.dayOfMonth}일" else "${dateText(from)} – ${dateText(to)}"

/** 풍경첩의 지도 쪽. 휴대폰은 지도와 아래 카드, 태블릿은 왼쪽 목록과 지도다 */
@Composable
internal fun ColumnScope.MapBook(s: CalState, v: Sights, ch: Charted, sift: Sift, onSift: (Sift) -> Unit, zone: String, onZone: () -> Unit, add: () -> Unit, turn: @Composable () -> Unit, side: Boolean, open: (String) -> Unit) { val p = LocalPalette.current; val w = LocalWeather.current; val i = LocalIeum.current; val f = LocalFinder.current
    val marks by remember(v) { derivedStateOf { Scenery.turn; v.all.filter { it.lat != null && it.lon != null }.mapIndexed { n, x -> val r = v[x.key]; Spotted(x, r.been || r.quiet, r.want, v.counts(x.key), if (v.pictured(x)) v.front(x) else null, n) } } }
    val bares = remember(v.rest, s.prefs.bare) { if (s.prefs.bare) v.rest.map { Spotted(it.scene, false, false, false, null, 9999, true) } else emptyList() }
    val here = hereNow(); val from = here ?: w?.spot?.let { it.lat to it.lon }; var say by remember { mutableStateOf("") }; val measure = rememberHere { say = it }
    val offs = remember(s.today, s.book, s.events) { rests(s.today) { s.free(it) } }; val off = offs.firstOrNull { it.from == ch.off } ?: offs.firstOrNull()
    val want = marks.filter { it.want }; val groups = remember(want.map { it.key }, from, off) { off?.let { flocks(want.map { m -> m.x }, from, it) }.orEmpty() }; val flock = groups.firstOrNull { it.sights[0].key == ch.flock }
    val shown = remember(marks, sift, ch.rest, ch.sel) { marks.filter { it.key == ch.sel || if (ch.rest) it.want else when (sift) { Sift.ALL -> true; Sift.BEEN -> it.counts; Sift.WANT -> it.want } } }
    LaunchedEffect(Unit) { if (ch.at == null && ch.wish == null) { if (v.looked != null) ch.at = v.looked else { snapshotFlow { v.all.isNotEmpty() }.collectLatest { if (it && ch.at == null) ch.show(v.all.filter { x -> x.file == null && x.zone(s.prefs.joined) == zone }.ifEmpty { v.all }) } } } }
    val low = if (side) 0f else 300f
    fun reach() { val l = groups.flatMap { it.sights }; if (l.isEmpty()) return; val p0 = (l.map { it.lat!! to it.lon!! } + listOfNotNull(from)); ch.wish = { a, b -> MapAt.fit(p0, a, b, low) } }
    fun pick(id: String?) { ch.sel = id; if (id != null) { ch.calm(); val m = (marks.firstOrNull { it.key == id } ?: bares.firstOrNull { it.key == id }) ?: return; ch.at?.let { a -> ch.wish = { x, y -> val dx = (m.px - a.x) * a.s; val dy = (m.py - a.y) * a.s; if (a.s > 420 && kotlin.math.abs(dx) < x / 2 - 50 && dy > -y / 2 + 80 && dy < y / 2 - (if (side) 130 else 190)) null else max(a.s, if (m.bare) a.s else 900.0).let { z -> MapAt(m.px, m.py + 40 / z, z) } } } } }
    LaunchedEffect(ch.rest, off) { if (ch.rest) { ch.flock = null; reach() } }
    Top("풍경첩", null) { turn(); Box(Modifier.heightIn(min = 44.dp).tap("추가", onClick = add).padding(start = 12.dp), Alignment.Center) { T("+ 추가", 15.sp, color = p.cal, weight = FontWeight.Bold, lines = 1) } }
    Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 10.dp).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(7.dp)) {
        Row(Modifier.heightIn(min = 42.dp).clip(RoundedCornerShape(14.dp)).background(p.calB).tap(onClick = onZone).semantics(mergeDescendants = true) {}.padding(horizontal = 13.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) { T("지역 고르기", 14.5.sp, color = p.cal, weight = FontWeight.Bold, lines = 1); Icon(Glyph.DOWN, 13.dp, p.cal) }
        Sift.entries.forEach { Chip(it.label, !ch.rest && it == sift) { ch.calm(); ch.sel = null; onSift(it) } }; Chip("그림 없는 곳도", s.prefs.bare) { ch.calm(); s.set(s.prefs.copy(bare = !s.prefs.bare)) } }
    val panel: @Composable () -> Unit = { RestPanel(s, offs, off, groups, flock, from != null, { ch.calm() }, { ch.off = it.from }, { g -> ch.flock = g.sights[0].key; ch.show(g.sights, low + if (side) 0f else 50f) }) { g ->
        val r = off ?: return@RestPanel; val zones = g.sights.map { it.zone(s.prefs.joined) }.distinct(); val t = Trip(UUID.randomUUID().toString(), "${g.name} 여행", r.from.toEpochDay(), r.to.toEpochDay(), g.sights[0].key, System.currentTimeMillis(), zones.singleOrNull()); ch.calm(); s.sheet = null; s.tab = 4; i?.newTrip(t, g.sights.spread(r.days, from)) } }
    Row(Modifier.weight(1f).fillMaxWidth().padding(bottom = 14.dp), Arrangement.spacedBy(16.dp)) {
        if (side) Column(Modifier.width(290.dp).fillMaxHeight()) { if (ch.rest) Column(Modifier.verticalScroll(rememberScrollState())) { panel() } else Seen(v, ch, marks, bares) { pick(it) } }
        Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(22.dp)).background(Color(SEA)).hold()) { MapFace(v, ch, shown, if (sift == Sift.ALL && !ch.rest) bares else emptyList(), marks, sift, s.prefs.joined, here, from, off?.takeIf { ch.rest }?.reach, { z -> ch.show(v.all.filter { it.file == null && it.zone(s.prefs.joined) == z }) }) { pick(it) }
            Column(Modifier.align(Alignment.TopEnd).padding(10.dp), Arrangement.spacedBy(8.dp)) { @Composable fun tile(f: @Composable () -> Unit) = Box(Modifier.shadow(3.dp, RoundedCornerShape(15.dp)).background(p.bg, RoundedCornerShape(15.dp))) { f() }
                tile { IconTap(Glyph.PIN, "지금 있는 곳", size = 21.dp, box = 46.dp) { measure { val a = w?.exact ?: v.me; if (a != null) { ch.sel = null; ch.wish = { _, _ -> MapAt.of(a.first, a.second, max(ch.at?.s ?: 0.0, 1600.0)) } } } } }
                fun zoom(k: Double) { ch.at?.let { a -> ch.wish = { _, _ -> a.zoomed(k, 0.0, 0.0) } } }
                tile { Column { IconTap(Glyph.ADD, "크게", size = 21.dp, box = 46.dp) { zoom(1.9) }; IconTap(Glyph.LESS, "작게", size = 21.dp, box = 46.dp) { zoom(1 / 1.9) } } } }
            T("지도 © OpenStreetMap 기여자, Overture Maps" + if (s.prefs.bare) " · 관광 정보 한국관광공사" else "", 9.5.sp, Modifier.align(Alignment.BottomEnd).padding(8.dp, 3.dp), Color(0xFF4F707C), lines = 1)
            Column(Modifier.align(Alignment.BottomStart).padding(start = 10.dp, end = 10.dp, bottom = 18.dp), Arrangement.spacedBy(8.dp)) { if (say.isNotEmpty()) T(say, 14.sp, Modifier.clip(RoundedCornerShape(12.dp)).background(p.bg).padding(12.dp, 7.dp), p.cal, FontWeight.Bold)
                val m = ch.sel?.let { id -> marks.firstOrNull { it.key == id } ?: bares.firstOrNull { it.key == id } }
                if (ch.rest && !side) Box(Modifier.fillMaxWidth().shadow(6.dp, RoundedCornerShape(22.dp)).background(p.bg, RoundedCornerShape(22.dp)).hold()) { Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) { panel() } }
                else if (m != null) SightCard(s, v, f, m, from, { ch.sel = null }) { open(m.key) }
                else if (!ch.rest) Row(Modifier.shadow(3.dp, RoundedCornerShape(15.dp)).background(p.bg, RoundedCornerShape(15.dp)).heightIn(min = 46.dp).tap { ch.sel = null; ch.rest = true }.semantics(mergeDescendants = true) {}.padding(start = 13.dp, end = 16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Icon(Glyph.CALENDAR, 19.dp, p.cal); T("쉬는 날에 갈 곳", 15.sp, color = p.cal, weight = FontWeight.Bold, lines = 1) } } } } }

/** 고른 명소의 작은 카드 */
@Composable
private fun SightCard(s: CalState, v: Sights, f: kr.itda.data.Finder?, m: Spotted, from: Pair<Double, Double>?, shut: () -> Unit, open: () -> Unit) { val p = LocalPalette.current; val x = m.x; val r = v[x.key]
    Column(Modifier.widthIn(max = 430.dp).fillMaxWidth().shadow(6.dp, RoundedCornerShape(22.dp)).background(p.bg, RoundedCornerShape(22.dp)).hold().padding(11.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { if (m.pic != null) SightFace(x, Modifier.size(96.dp, 62.dp).clip(RoundedCornerShape(13.dp)), !m.been) else Box(Modifier.size(96.dp, 62.dp).clip(RoundedCornerShape(13.dp)).background(p.s2), Alignment.Center) { T(v.kind(x) ?: "그림 없음", 13.sp, color = p.mut, lines = 1) }
            Column(Modifier.weight(1f)) { T(x.name, 17.sp, weight = FontWeight.Bold, lines = 1); T(listOfNotNull(x.area.ifEmpty { null }, x.away(from)?.let(::away)).joinToString(" · "), 13.5.sp, color = p.mut, lines = 1) }; IconTap(Glyph.CLOSE, "닫기", size = 17.dp, box = 44.dp, color = p.mut, onClick = shut) }
        Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(7.dp)) { Big("가본 곳", null, r.been) { beenTo(s, v, f, x) }; Big("가고 싶은 곳", null, r.want) { v.want(x.key) }; Big("자세히", null, false, onClick = open) } } }

/** 쉬는 날과 그날 갈 만한 묶음들 */
@Composable
private fun RestPanel(s: CalState, offs: List<Rest>, off: Rest?, l: List<Flock>, now: Flock?, known: Boolean, shut: () -> Unit, day: (Rest) -> Unit, pick: (Flock) -> Unit, make: (Flock) -> Unit) { val p = LocalPalette.current; val v = LocalSights.current ?: return
    Column(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 8.dp)) { Row(Modifier.padding(start = 15.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) { T("쉬는 날에 갈 곳", 17.sp, Modifier.weight(1f), weight = FontWeight.Bold, lines = 1); IconTap(Glyph.CLOSE, "닫기", size = 17.dp, box = 44.dp, color = p.mut, onClick = shut) }
        if (off == null) { T("두 달 안에 쉬는 날이 없어요", 15.sp, Modifier.padding(15.dp, 10.dp), p.mut); return@Column }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 13.dp), Arrangement.spacedBy(7.dp)) { offs.forEach { r -> val on = r == off; val trip = v.trips.firstOrNull { it.day <= r.to.toEpochDay() && it.lastDay >= r.from.toEpochDay() }; val why = trip?.name ?: generateSequence(r.from) { d -> d.plusDays(1).takeIf { it <= r.to } }.firstNotNullOfOrNull { d -> s.on(d).firstOrNull { it.holiday }?.name } ?: if (r.days == 1) s.work(r.from)?.label?.ifBlank { null } else null
            Column(Modifier.heightIn(min = 50.dp).clip(RoundedCornerShape(14.dp)).background(if (on) p.cal else p.s2).tap { day(r) }.semantics(mergeDescendants = true) { selected = on }.padding(13.dp, 7.dp)) { T(r.span(), 14.5.sp, color = if (on) p.bg else p.ink, weight = FontWeight.Bold, lines = 1); T(listOfNotNull(r.word, why).joinToString(", "), 12.5.sp, color = if (on) p.bg else p.mut, lines = 1) } } }
        if (l.isEmpty()) T(if (v.all.none { v[it.key].want }) "명소를 누르고 가고 싶은 곳을 골라 두면, 쉬는 날에 갈 만한 곳을 여기에 묶어 드려요" else "이 날수로 갈 만한 가고 싶은 곳이 없어요", 14.5.sp, Modifier.padding(15.dp, 12.dp), p.mut)
        Column(Modifier.padding(top = 7.dp)) { l.forEach { g -> val on = g === now; Row(Modifier.fillMaxWidth().background(if (on) p.calB else Color.Transparent).tap { pick(g) }.semantics(mergeDescendants = true) { selected = on }.padding(13.dp, 6.dp), Arrangement.spacedBy(11.dp), Alignment.CenterVertically) { SightFace(g.sights[0], Modifier.size(72.dp, 46.dp).clip(RoundedCornerShape(11.dp)), !v[g.sights[0].key].been)
            Column(Modifier.weight(1f)) { T("${g.name} ${g.sights.size}곳", 15.5.sp, weight = FontWeight.Bold, lines = 1); T(g.sights.joinToString(", ") { it.name }, 13.sp, color = p.mut, lines = 1) }; g.km?.let { T(away(it), 13.sp, color = p.mut, lines = 1) } } } }
        if (now != null) Box(Modifier.padding(13.dp, 6.dp).fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp)).background(p.cal).tap { make(now) }, Alignment.Center) { T("${off.span()} 여행으로 만들기", 15.sp, color = p.bg, weight = FontWeight.Bold, lines = 1) }
        else if (l.isNotEmpty()) T(if (!known) "가고 싶은 곳이에요. 날씨의 동네나 지금 있는 곳을 알면 거리도 보아요" else (off.reach?.let { "${it.toInt()}km 안" } ?: "전국") + "의 가고 싶은 곳이에요. 곧은 거리예요", 13.sp, Modifier.padding(15.dp, 6.dp), p.mut) } }

/** 태블릿의 왼쪽: 지도에 보이는 명소 */
@Composable
private fun Seen(v: Sights, ch: Charted, marks: List<Spotted>, bares: List<Spotted>, pick: (String) -> Unit) { val p = LocalPalette.current; val by = remember(marks, bares) { (marks + bares).associateBy { it.key } }; val l = ch.seen.mapNotNull(by::get)
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp)) { T("지도에 보이는 곳 ${l.size}", 14.sp, Modifier.weight(1f), weight = FontWeight.Bold, lines = 1); T("가본 곳 ${l.count { it.counts }}", 14.sp, color = p.mut, lines = 1) }
    LazyVerticalGrid(GridCells.Fixed(2), Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { items(l.size, { l[it].key }) { n -> val m = l[n]
        Column(Modifier.tap("지도에서 보기") { pick(m.key) }.semantics(mergeDescendants = true) { selected = m.key == ch.sel }) { Box(Modifier.fillMaxWidth().height(90.dp).clip(RoundedCornerShape(15.dp)).background(p.s2)) { if (m.pic != null || m.x.plain) Framed(v, m.x, Modifier.fillMaxSize(), !m.been) }; T(m.x.name, 14.5.sp, Modifier.padding(top = 5.dp), weight = FontWeight.SemiBold, lines = 1); T(m.x.area, 13.sp, color = p.mut, lines = 1) } } } }

/** 지도 그림과 손짓. 바탕 땅과 핀은 미리 그려 두고, 움직일 때는 옮겨 놓기만 한다 */
/** Home에 두는 작은 지도. 한 지역의 명소를 한눈에 보인다 */
@Composable
internal fun MapPeek(s: CalState, v: Sights, l: List<Scene>) { val ch = remember { Charted() }; val marks by remember(v) { derivedStateOf { Scenery.turn; v.all.filter { it.lat != null && it.lon != null && v[it.key].let { r -> it.file == null || r.near } }.mapIndexed { n, x -> val r = v[x.key]; Spotted(x, r.been || r.quiet, r.want, v.counts(x.key), if (v.pictured(x)) v.front(x) else null, n) } } }
    LaunchedEffect(l) { ch.at = null; ch.show(l) }; Box(Modifier.fillMaxSize().background(Color(SEA))) { MapFace(v, ch, marks, emptyList(), marks, Sift.ALL, s.prefs.joined, null, null, null, { }, true) { } } }

@Composable
private fun MapFace(v: Sights, ch: Charted, shown: List<Spotted>, bares: List<Spotted>, marks: List<Spotted>, sift: Sift, one: Boolean, here: Pair<Double, Double>?, from: Pair<Double, Double>?, reach: Double?, zone: (String) -> Unit, /** Home의 작은 지도다. 풍경첩이 보던 자리를 건드리지 않는다 */ small: Boolean = false, pick: (String?) -> Unit) { val c = LocalContext.current; val dens = LocalDensity.current; val d = dens.density; val scope = rememberCoroutineScope(); var fly by remember { mutableStateOf<Job?>(null) }
    BoxWithConstraints(Modifier.fillMaxSize()) { val w = maxWidth.value; val h = maxHeight.value; val tw = if (w > 500) 66f else 57f; val rest = ch.rest; val edge = if (w > 500) 190.0 else 150.0
        var land by remember { mutableStateOf<Land?>(null) }; var zones by remember { mutableStateOf<Bounds?>(null) }; LaunchedEffect(Unit) { zones = boundsOf(c); land = landOf(c) }
        val wish = ch.wish; LaunchedEffect(wish, w, h) { val go = wish ?: return@LaunchedEffect; if (w <= 0 || h <= 0) return@LaunchedEffect; val to = go(w, h)?.held(); val a = ch.at; fly?.cancel(); ch.wish = null; if (to == null) return@LaunchedEffect; if (a == null) ch.at = to else fly = scope.launch { animate(0f, 1f, animationSpec = tween(620, easing = FastOutSlowInEasing)) { k, _ -> ch.at = a.toward(to, k.toDouble()) } } }
        // 땅: 모자라면 바로, 멎으면 또렷하게 다시 그린다
        LaunchedEffect(land, w, h, one) { val l = land ?: return@LaunchedEffect; val z = zones ?: return@LaunchedEffect; suspend fun make(a: MapAt) { ch.base = withContext(Dispatchers.Default) { ground(l, z, one, a, w * 1.5f, h * 1.5f, d) } }
            if (ch.whole == null) ch.whole = withContext(Dispatchers.Default) { ground(l, z, one, MapAt.nation(w, h).let { it.copy(s = it.s * 1.6) }, w * 2f, h * 2f, d) }
            launch { snapshotFlow { ch.at }.conflate().collect { a -> if (a != null) ch.one { if ((ch.base as Base?)?.covers(a, w, h) != true) make(a) } } }
            launch { snapshotFlow { ch.at }.collectLatest { a -> if (a != null) { delay(90); ch.one { val b = ch.base as Base?; if (b == null || !b.covers(a, w, h) || kotlin.math.abs(a.s / b.at.s - 1) > .004) make(a) } } } } }
        // 핀과 점: 조금 움직인 동안은 그대로 두고, 이미 보이던 그림을 먼저 남긴다
        LaunchedEffect(shown, bares, w, h, ch.sel, ch.flock, rest, one, zones) { var first = true; suspend fun lay(a: MapAt, still: Boolean) { val was = ch.laid as Laid?; if (!first && was != null && !a.strayed(was.at, still)) return; first = false; val sel = ch.sel; val flock = ch.flock
                val new = withContext(Dispatchers.Default) { lay(a, w, h, tw, shown, marks, sift, one, sel, flock != null, rest, edge, was, zones?.places.orEmpty(), bares) }; ch.laid = new; if (new.fresh.isNotEmpty()) scope.launch { ch.fade = 0f; animate(0f, 1f, animationSpec = tween(170)) { k, _ -> ch.fade = k } }
            }
            fun look(a: MapAt) { if (small) return; v.looked = a; val l = (if (bares.isNotEmpty() && a.s > edge) shown + bares else shown).filter { m -> val x = (m.px - a.x) * a.s + w / 2; val y = (m.py - a.y) * a.s + h / 2; x > 0 && x < w && y > 20 && y < h }; ch.seen = l.sortedWith(compareBy({ !it.counts }, { !it.want }, { it.order })).map { it.key } }
            launch { snapshotFlow { ch.at }.conflate().collect { a -> if (a != null) lay(a, false) } }
            launch { snapshotFlow { ch.at }.collectLatest { a -> if (a != null) { delay(120); lay(a, true); look(a) } } } }
        val laid = ch.laid as Laid?; LaunchedEffect(laid, d) { laid?.pins?.asReversed()?.forEach { m -> val on = m.key == ch.sel; val pw = if (on) tw * 1.22f else tw; if (bits[pinKey(m, pw, on, d)] == null) { withContext(Dispatchers.IO) { pin(c, m, pw, on, d) }; ch.beat++ } } }
        fun at(m: Double, n: Double, a: MapAt) = Offset(((m - a.x) * a.s + w / 2).toFloat(), ((n - a.y) * a.s + h / 2).toFloat())
        fun tapped(o: Offset) { val a = ch.at ?: return; val l = ch.laid as Laid? ?: return; if (l.zones.isNotEmpty()) { l.zones.minByOrNull { (at(it.px, it.py, a) - o).getDistance() }?.takeIf { (at(it.px, it.py, a) - o).getDistance() < 30 }?.let { zone(it.zone) }; return }
            val hit = l.pins.asReversed().firstOrNull { m -> val q = at(m.px, m.py, a); val x = if (m.key == ch.sel) 1.22f else 1f; val pw = tw * x; o.x in q.x - pw / 2..q.x + pw / 2 && o.y in q.y - pw * 2 / 3 - 11..q.y + 14 } ?: (l.dots + l.more).minByOrNull { (at(it.px, it.py, a) - o).getDistance() }?.takeIf { (at(it.px, it.py, a) - o).getDistance() < 20 }; pick(hit?.key) }
        val onTap by rememberUpdatedState(::tapped)
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = "명소 지도" }.pointerInput(w, h) { var last = 0L; var spot = Offset.Zero
            awaitEachGesture { val down = awaitFirstDown(requireUnconsumed = false); fly?.cancel(); val speed = VelocityTracker(); speed.addPosition(down.uptimeMillis, down.position); var gone = false; var two = false; var run = 0f; var end = down
                while (true) { val e = awaitPointerEvent(); val fingers = e.changes.count { it.pressed }; if (fingers > 1) two = true; val pan = e.calculatePan(); val k = e.calculateZoom(); run += pan.getDistance(); if (run > viewConfiguration.touchSlop || two) gone = true
                    if (gone) { val mid = e.calculateCentroid(useCurrent = true); ch.at?.let { a -> var b = a.moved(pan.x / d.toDouble(), pan.y / d.toDouble()); if (k != 1f && mid != Offset.Unspecified) b = b.zoomed(k.toDouble(), mid.x / d - w / 2.0, mid.y / d - h / 2.0); ch.at = b }; e.changes.forEach { if (it.positionChanged()) it.consume() } }
                    e.changes.firstOrNull { it.id == down.id }?.let { end = it; if (it.pressed) speed.addPosition(it.uptimeMillis, it.position) }; if (fingers == 0) break }
                if (gone) { val x = speed.calculateVelocity(); if (!two && hypot(x.x, x.y) > 120 * d) fly = scope.launch { var was = Offset.Zero; AnimationState(Offset.VectorConverter, Offset.Zero, Offset(x.x, x.y)).animateDecay(exponentialDecay(1.6f)) { val m = value - was; was = value; ch.at = ch.at?.moved(m.x / d.toDouble(), m.y / d.toDouble()) } } }
                else if (end.uptimeMillis - down.uptimeMillis < 500) { val o = down.position / d; if (down.uptimeMillis - last < 320 && (o - spot).getDistance() < 30 && ch.sel == null) { last = 0; ch.at?.let { a -> ch.wish = { _, _ -> a.zoomed(2.0, o.x - w / 2.0, o.y - h / 2.0) } } } else { last = down.uptimeMillis; spot = o; onTap(o) } } } }) {
            val a = ch.at ?: return@Canvas; ch.beat; val l = ch.laid as Laid?; clipRect { listOfNotNull(ch.whole as Base?, (ch.base as Base?)).forEach { b -> val k = (a.s / b.at.s).toFloat(); val x = ((b.at.x - a.x) * a.s).toFloat() + w / 2 - b.w / 2 * k; val y = ((b.at.y - a.y) * a.s).toFloat() + h / 2 - b.h / 2 * k; val z = b.w * k * d / b.img.width; withTransform({ translate(x * d, y * d); scale(z, z, Offset.Zero) }) { drawImage(b.img) } }
                // 자료가 끊기는 북쪽은 바다로 흐린다
                val n0 = at(0.0, -38.8, a).y * d; val n1 = at(0.0, -38.45, a).y * d; if (n1 > 0) drawRect(Brush.verticalGradient(0f to Color(SEA), .3f to Color(SEA), 1f to Color(SEA).copy(alpha = 0f), startY = n0, endY = n1), size = Size(size.width, n1))
                fun put(b: Bitmap, x: Float, y: Float, alpha: Float = 1f) = drawImage(b.asImageBitmap(), Offset(kotlin.math.round(x * d), kotlin.math.round(y * d)), alpha)
                fun tag(t: String, o: Offset, y: Float, size: Float, ink: Int, bold: Boolean = false, alpha: Float = 1f, halo: Int = PAPER) { val b = label(t, size * dens.fontScale.coerceIn(.9f, 1.25f), ink, bold, d, halo); put(b, o.x - b.width / d / 2, o.y + y, alpha) }
                if (a.s > 140 && l?.zones.isNullOrEmpty()) land?.peaks?.forEach { q -> val o = at(MapAt.wide(q.lon), -q.lat, a); if (o.x > -30 && o.x < w + 30 && o.y > -30 && o.y < h + 30) { put(bit("peak $d", 16f, 14f, d) { drawPath(Path().apply { moveTo(1f, 12f); lineTo(8f, 1f); lineTo(15f, 12f); close() }, fill(0xFF8FB59C.toInt())) }, o.x - 8, o.y - 8); tag(q.name, o, 4f, 11f, 0xFF5B6470.toInt(), halo = 0xFFF6F3E4.toInt()) } }
                // 구역 이름: 그 안에 들어갈 만큼 커졌을 때만. 멀리서는 시도, 다가가면 시군구
                l?.places?.forEach { q -> val name = if (one && q.zone && q.name == "전남") JOINED else q.name; val o = at(MapAt.wide(q.lon), -q.lat, a); if (o.x > -40 && o.x < w + 40 && o.y > -20 && o.y < h + 20) tag(name, o, -9f, if (q.zone) 14f else 11.5f, 0xFF8A8264.toInt(), q.zone, halo = 0xFFF6F3E4.toInt()) }
                if (rest && reach != null && from != null) { val o = at(MapAt.wide(from.second), -from.first, a) * d; val r = (reach / 111.2 * a.s * d).toFloat(); drawCircle(Color(0x142E6D53), r, o); drawCircle(Color(GREEN), r, o, style = Stroke(1.8f * d, pathEffect = PathEffect.dashPathEffect(floatArrayOf(7 * d, 7 * d)))) }
                if (l == null) return@clipRect
                if (l.zones.isNotEmpty()) { val r = if (w > 500) 27f else 21f; l.zones.forEach { z -> val o = at(z.px, z.py, a); put(bubble(z, sift, r, d), o.x - r - 8, o.y - r - 8) }; return@clipRect }
                l.more.forEach { m -> val o = at(m.px, m.py, a); if (o.x < -10 || o.y < -10 || o.x > w + 10 || o.y > h + 10) return@forEach; put(dot(m, d), o.x - 7, o.y - 7); if (m.key in l.told || m.key == ch.sel) tag(m.x.name, o, 4f, if (m.key == ch.sel) 13f else 11f, if (m.key == ch.sel) INK else 0xFF3F6B55.toInt(), m.key == ch.sel) }
                l.dots.forEach { m -> val o = at(m.px, m.py, a); if (o.x > -10 && o.y > -10 && o.x < w + 10 && o.y < h + 10) put(dot(m, d), o.x - 7, o.y - 7) }
                l.pins.forEach { m -> val o = at(m.px, m.py, a); val on = m.key == ch.sel; val pw = if (on) tw * 1.22f else tw; if (o.x < -pw || o.x > w + pw || o.y < -10 || o.y > h + pw) return@forEach; val b = bits[pinKey(m, pw, on, d)]; val alpha = if (m.key in l.fresh) .15f + .85f * ch.fade else 1f
                    if (b == null) put(dot(m, d), o.x - 7, o.y - 7) else put(b, o.x - pw / 2 - 14, o.y - pw * 2 / 3 - 23, alpha); if (l.named || on) tag(m.x.name, o, 0f, if (on) 13f else 11.5f, INK, on, alpha) }
                here?.let { (la, lo) -> val o = at(MapAt.wide(lo), -la, a) * d; drawCircle(Color(0x383F5AA0), 15 * d, o); drawCircle(Color(0xFF3F5AA0), 6.5f * d, o); drawCircle(Color.White, 6.5f * d, o, style = Stroke(2.5f * d)) } } } } }

private fun lay(a: MapAt, w: Float, h: Float, tw: Float, shown: List<Spotted>, marks: List<Spotted>, sift: Sift, one: Boolean, sel: String?, picked: Boolean, rest: Boolean, edge: Double, was: Laid?, areas: List<Area>, bares: List<Spotted>): Laid {
    if (a.s < edge && !rest) return Laid(a, marks.filter { it.x.file == null }.groupBy { it.x.zone(one) }.mapNotNull { (z, l) -> val got = l.count { it.counts }; val n = when (sift) { Sift.ALL -> l.size; Sift.BEEN -> got; Sift.WANT -> l.count { it.want } }; if (n == 0) return@mapNotNull null; val near = l.filter { it.x.lon!! < 130.5 }.ifEmpty { l }; val (dx, dy) = NUDGE[z] ?: (.0 to .0); ZoneDot(z, got, n, l.size, near.sumOf { it.px } / near.size + MapAt.wide(dx), near.sumOf { it.py } / near.size - dy) }, emptyList(), emptyList(), false, emptySet())
    val old = was?.pins.orEmpty().mapTo(HashSet()) { it.key }; val by = shown.associateBy { it.key }
    val asks = shown.mapNotNull { m -> val x = ((m.px - a.x) * a.s + w / 2).toFloat(); val y = ((m.py - a.y) * a.s + h / 2).toFloat(); if (x < -120 || x > w + 120 || y < -90 || y > h + 130) null else PinAsk(m.key, x, y, (if (m.want) -2f else 0f) + (if (m.counts) -2.5f else 0f) + m.order / 1000f - (if (m.key in old) .9f else 0f), m.pic != null, m.key == sel) }
    val named = a.s > 420; val (pins, dots) = pinned(asks, tw, if (named) 13f else 1f); val spots = asks.associateBy { it.key }
    val taken = pins.mapNotNullTo(ArrayList()) { k -> spots[k]?.let { q -> floatArrayOf(q.x - tw / 2 - 2, q.y - tw * 2 / 3 - 12, q.x + tw / 2 + 2, q.y + if (named) 17f else 3f) } }
    val places = areas.filter { q -> if (q.zone != a.s < 330 || q.room * a.s < (if (q.zone) 24 else 20) || one && q.zone && q.name == "광주") return@filter false
        val x = ((MapAt.wide(q.lon) - a.x) * a.s + w / 2).toFloat(); val y = ((-q.lat - a.y) * a.s + h / 2).toFloat(); val half = q.name.length * (if (q.zone) 7f else 6f); if (x < -100 || x > w + 100 || y < -60 || y > h + 60) return@filter false
        if (taken.any { x + half > it[0] && x - half < it[2] && y + 8 > it[1] && y - 8 < it[3] }) false else { taken += floatArrayOf(x - half, y - 8, x + half, y + 8); true } }
    fun sx(m: Spotted) = ((m.px - a.x) * a.s + w / 2).toFloat()
    fun sy(m: Spotted) = ((m.py - a.y) * a.s + h / 2).toFloat()
    // 멀리서는 점을 성기게 두고, 가까이서는 자리가 있으면 이름을 적는다
    val near = bares.filter { sx(it) in -60f..w + 60 && sy(it) in -60f..h + 60 }; val more = thin(near, if (a.s < 420) 17f else if (a.s < 1600) 12f else 0f, { m -> (m.px * a.s).toFloat() }, { m -> (m.py * a.s).toFloat() }).let { l -> if (sel != null && l.none { it.key == sel }) l + near.filter { it.key == sel } else l }; val told = HashSet<String>()
    if (a.s > 1600) for (m in more) { if (told.size >= 60) break; val x = sx(m); val y = sy(m); val half = m.x.name.length * 5.6f + 2; if (taken.any { x + half > it[0] && x - half < it[2] && y + 21 > it[1] && y - 6 < it[3] }) continue; taken += floatArrayOf(x - half, y - 6, x + half, y + 21); told += m.key }
    return Laid(a, emptyList(), pins.mapNotNull(by::get).reversed(), dots.mapNotNull(by::get), named, if (was == null) emptySet() else pins.filterTo(HashSet()) { it !in old }, places, more, told) }
