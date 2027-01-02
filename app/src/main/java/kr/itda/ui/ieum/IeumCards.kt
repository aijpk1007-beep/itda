package kr.itda.ui.ieum

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kr.itda.core.EventColor
import kr.itda.core.Folds
import kr.itda.core.IeumDesk
import kr.itda.core.Thing
import kr.itda.core.ThingKind
import kr.itda.ui.Glyph
import kr.itda.ui.Hand as Pen
import kr.itda.ui.HandText
import kr.itda.ui.Icon
import kr.itda.ui.LocalPalette
import kr.itda.ui.Palette
import kr.itda.ui.T
import kr.itda.ui.cal.LocalBooks
import kr.itda.ui.cal.TieCard
import kr.ocrnote.ui.note.areaRatio

/** 묶음과 가지의 색. 앞의 다섯은 처음부터 있던 색이고 나머지는 앱의 파스텔 열두 색이다 */
fun Palette.hue(i: Int): Color { val k = Math.floorMod(i, IeumDesk.HUES); return if (k < IeumDesk.FIRST) listOf(tabs[4], home, view, note, sun)[k] else deep(EventColor.entries[k - IeumDesk.FIRST]) }
fun Palette.hueSoft(i: Int): Color { val k = Math.floorMod(i, IeumDesk.HUES); return if (k < IeumDesk.FIRST) listOf(tabsB[4], homeB, viewB, noteB, sunB)[k] else soft(EventColor.entries[k - IeumDesk.FIRST]) }
/** 판의 바탕. 노트의 종이처럼 어두운 화면에서도 밝다. 까만 펜으로 쓴 것이 보여야 한다 */
val Palette.desk: Color get() = Color(0xFFEEF1F1)

private val memoStyle = TextStyle(fontFamily = Pen, fontSize = 25.sp, lineHeight = 1.15.em, letterSpacing = .5.sp)
private val quoteStyle = TextStyle(fontSize = 14.sp, lineHeight = 1.5.em, letterSpacing = 0.sp)
/** 돌리지 않은 그림의 처음 크기. 그림이 아니면 null이다 */
fun flat(t: Thing): Pair<Float, Float>? = when (t.kind) {
    ThingKind.PAGE -> 200f to (areaRatio(t.area)?.let { 200 / it } ?: 144f).coerceIn(60f, 420f)
    ThingKind.PHOTO -> 180f to (180 / t.ratio.coerceAtLeast(.1f)).coerceIn(40f, 400f)
    ThingKind.CLIP -> 230f to (230 / t.ratio.coerceAtLeast(.1f)).coerceIn(50f, 520f)
    else -> null
}
/** 그림 아래 이름 줄의 높이 */
fun foot(t: Thing) = if (t.kind == ThingKind.PHOTO && t.text.isBlank()) 0f else 36f
/** 돌린 모습으로 놓는다. 자리는 그대로이고 안의 그림만 돈다 */
fun Modifier.spun(s: kr.ocrnote.core.note.Spin, ratio: Float): Modifier = if (s.plain) this else layout { m, l ->
    val w = l.maxWidth; val h = l.maxHeight; val (a, b) = s.inner(w.toFloat(), h.toFloat(), ratio.coerceIn(.05f, 20f)); val p = m.measure(Constraints.fixed(a.toInt().coerceAtLeast(1), b.toInt().coerceAtLeast(1)))
    layout(w, h) { p.placeWithLayer((w - p.width) / 2, (h - p.height) / 2) { rotationZ = s.angle; scaleX = if (s.flip) -1f else 1f } }
}
private val titleStyle = TextStyle(fontSize = 17.sp, lineHeight = 1.35.em, letterSpacing = .5.sp, fontWeight = FontWeight.Bold)

/** 카드의 크기를 글에 맞게 잰다. 판의 치수는 글자 크기 설정을 따르지 않고 확대와 축소로 바꾼다 */
class Sizer(private val i: IeumState, private val measure: TextMeasurer) : (Thing) -> Pair<Float, Float>, Folds {
    private val one = Density(1f, 1f); private val kept = HashMap<String, Pair<Float, Float>>()
    private fun text(t: String, s: TextStyle, wide: Int, lines: Int = Int.MAX_VALUE) = kept.getOrPut("${s.fontSize}|$wide|$lines|$t") { measure.measure(t.ifEmpty { " " }, s, maxLines = lines, constraints = Constraints(maxWidth = wide), density = one).size.let { it.width.toFloat() to it.height.toFloat() } }
    override fun tall(t: Thing, w: Float): Float { if (kept.size > 3000) kept.clear(); return when (t.kind) {
        ThingKind.MEMO -> text(i.title(t).take(600), memoStyle, (w - 30).toInt().coerceAtLeast(30), 14).second + 20
        ThingKind.QUOTE -> text(t.text.take(900), quoteStyle, (w - 36).toInt().coerceAtLeast(30)).second + 46
        ThingKind.TEXT -> text(t.text, titleStyle, (w - 28).toInt().coerceAtLeast(30)).second + 26
        ThingKind.PAGE -> 90f; ThingKind.PHOTO -> 30f + if (t.text.isBlank()) 0f else 36f; ThingKind.CLIP -> 66f; ThingKind.INK, ThingKind.GROUP -> 0f
        else -> invoke(t).second } }
    override fun invoke(t: Thing): Pair<Float, Float> = when (t.kind) {
        ThingKind.DATE -> 150f to 64f
        ThingKind.SIGHT -> if (t.page == 0) 236f to 132f else 262f to if ((i.went(t)?.count ?: 0) > 0) 222f else 122f
        ThingKind.EVENT, ThingKind.WORK -> 205f to 58f
        ThingKind.TODO -> 200f to 50f
        ThingKind.MEMO -> text(i.title(t).take(600), memoStyle, 210, 14).let { (w, h) -> (w + 30).coerceAtLeast(110f) to h + 20 }
        ThingKind.QUOTE -> 244f to text(t.text.take(900), quoteStyle, 208).second + 46
        ThingKind.PAGE, ThingKind.PHOTO, ThingKind.CLIP -> flat(t)!!.let { (w, h) -> t.spin.around(w, h) }.let { (w, h) -> w to h + foot(t) }
        ThingKind.WEB -> 236f to 66f
        ThingKind.TEXT -> text(t.text, titleStyle, 240).let { (w, h) -> (w + 28).coerceAtLeast(90f) to h + 26 }
        ThingKind.INK -> { var w = 0f; var h = 0f; t.ink.forEach { l -> for (n in l.indices) if (n % 2 == 0) w = maxOf(w, l[n]) else h = maxOf(h, l[n]) }; w.coerceAtLeast(8f) to h.coerceAtLeast(8f) }
        ThingKind.GROUP -> text(t.text.ifBlank { "이름 쓰기" }, titleStyle, 400, 1).let { (w, h) -> w to h }
    }
    /** 마인드맵 가지의 폭 */
    fun leaf(t: Thing, label: Thing?, top: Boolean): Float = when {
        label != null || t.kind == ThingKind.INK -> { val (w, h) = invoke(label ?: t); (w / h * 30 + 30).coerceIn(60f, 150f) }
        t.kind == ThingKind.MEMO -> text(i.brief(i.title(t), 24), memoStyle.copy(fontSize = 22.sp), 400, 1).first.coerceAtMost(250f) + 32
        else -> text(i.brief(i.title(t).ifBlank { "이름 없음" }, 26), TextStyle(fontSize = if (top) 17.sp else 15.sp, fontWeight = if (top) FontWeight.Bold else FontWeight.Normal, letterSpacing = .5.sp), 400, 1).first.coerceAtMost(260f) + if (glyph(t) == null) 34 else 60
    }
}

fun glyph(t: Thing, done: Boolean = false): Glyph? = when (t.kind) {
    ThingKind.EVENT -> Glyph.CALENDAR; ThingKind.WORK -> Glyph.PEOPLE; ThingKind.TODO -> if (done) Glyph.BOX_DONE else Glyph.BOX
    ThingKind.PAGE -> if (t.doc) Glyph.BOOK else Glyph.PEN; ThingKind.QUOTE -> if (t.web) Glyph.WEB else Glyph.MARKER
    ThingKind.PHOTO -> Glyph.PICTURE; ThingKind.WEB, ThingKind.CLIP -> Glyph.WEB; ThingKind.MEMO -> Glyph.MEMO; ThingKind.DATE -> Glyph.CALENDAR; ThingKind.SIGHT -> Glyph.PIN; else -> null
}
@Composable
fun tint(t: Thing): Color { val p = LocalPalette.current; return when (t.kind) { ThingKind.EVENT, ThingKind.TODO, ThingKind.WORK, ThingKind.DATE -> p.cal; ThingKind.PAGE, ThingKind.QUOTE -> if (t.web) p.tabs[4] else if (t.doc) p.view else p.note; ThingKind.PHOTO -> p.home; ThingKind.WEB, ThingKind.CLIP -> p.tabs[4]; ThingKind.MEMO -> p.slipMut; ThingKind.SIGHT -> p.cal; else -> p.ink } }

/** 판 위의 카드 */
@Composable
fun ThingCard(i: IeumState, t: Thing, on: Boolean, top: Boolean, modifier: Modifier) {
    val p = LocalPalette.current; val shape = RoundedCornerShape(12.dp); val done = i.done(t); val title = i.title(t)
    // 글씨는 노트의 펜이 그린다
    if (t.kind == ThingKind.INK) { Box(modifier.then(if (on) Modifier.border(1.5.dp, p.tabs[4], RoundedCornerShape(4.dp)) else Modifier)); return }
    val fill = when (t.kind) { ThingKind.EVENT -> i.s.event(t.ref)?.let { p.soft(it) } ?: p.calB; ThingKind.WORK -> p.sunB; ThingKind.MEMO -> p.slip; ThingKind.TEXT -> p.tabsB[4]; ThingKind.DATE -> p.cal; else -> p.sf }
    val edge = when { on -> p.tabs[4]; t.kind == ThingKind.EVENT -> i.s.event(t.ref)?.let { p.of(it) } ?: p.cal; t.kind == ThingKind.WORK -> p.sun; top -> p.tabs[4]; t.kind == ThingKind.SIGHT && i.extra(t) -> Color(0xFFD9622B); else -> Color.Transparent }
    // 비스듬한 그림은 그림만 보이고 네모 바탕이 없다
    val bare = !t.spin.square
    Box((if (bare) modifier else modifier.shadow(if (p.dark) 0.dp else 2.dp, shape).clip(shape).background(fill)).border(if (on) 2.5.dp else 1.6.dp, if (edge == Color.Transparent && p.dark && !bare) p.ln else edge, shape)) {
        when (t.kind) {
            ThingKind.MEMO -> HandText(title.ifBlank { "메모" }, 25.sp, Modifier.padding(horizontal = 14.dp, vertical = 8.dp), lines = 14)
            ThingKind.QUOTE -> Row(Modifier.fillMaxSize()) {
                Box(Modifier.width(5.dp).fillMaxHeight().background(if (t.color != 0) Color(t.color) else p.view))
                Column(Modifier.padding(start = 13.dp, end = 14.dp, top = 11.dp)) { androidx.compose.material3.Text(kr.itda.ui.linked(t.text), style = quoteStyle.copy(color = p.ink), modifier = Modifier.weight(1f)); T(i.sub(t), 12.sp, Modifier.padding(bottom = 7.dp), p.mut, lines = 1) }
            }
            ThingKind.PAGE -> Column(Modifier.fillMaxSize()) { t.place?.let { Box(Modifier.fillMaxWidth().weight(1f)) { TieCard(it.tie(), Modifier.fillMaxSize().spun(t.spin, flat(t)!!.let { (w, h) -> w / h })) } }; Caption(i, t) }
            ThingKind.PHOTO, ThingKind.CLIP -> Column(Modifier.fillMaxSize()) { FilePicture(t, Modifier.fillMaxWidth().weight(1f), true); if (t.kind == ThingKind.CLIP || t.text.isNotBlank()) Caption(i, t) }
            ThingKind.DATE -> Column(Modifier.fillMaxSize().padding(horizontal = 14.dp), Arrangement.Center) { T(title, 18.sp, color = p.onAccent, weight = FontWeight.Bold, lines = 1); T(i.sub(t), 12.5.sp, color = p.onAccent.copy(alpha = .85f), lines = 1) }
            ThingKind.SIGHT -> SightCard(i, t)
            ThingKind.TEXT -> Box(Modifier.fillMaxSize().padding(horizontal = 14.dp), Alignment.CenterStart) { androidx.compose.material3.Text(kr.itda.ui.linked(t.text), style = titleStyle.copy(color = p.ink)) }
            else -> Row(Modifier.fillMaxSize().padding(horizontal = 13.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                glyph(t, done)?.let { Icon(it, 18.dp, tint(t)) }
                Column(Modifier.weight(1f)) {
                    androidx.compose.material3.Text(title, color = if (done) p.mut else p.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, textDecoration = if (done) TextDecoration.LineThrough else null)
                    i.sub(t).takeIf { it.isNotEmpty() }?.let { T(it, 12.sp, color = p.mut, lines = 1) }
                }
            }
        }
    }
}
@Composable
private fun Caption(i: IeumState, t: Thing) = Row(Modifier.fillMaxWidth().height(36.dp).background(LocalPalette.current.sf).padding(horizontal = 11.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
    val books = LocalBooks.current
    glyph(t)?.let { Icon(it, 15.dp, tint(t)) }; T(if (t.kind == ThingKind.PAGE) t.place?.let { books?.title(it.tie()) } ?: i.title(t) else i.title(t).ifBlank { t.from }, 13.sp, Modifier.weight(1f), weight = FontWeight.Medium, lines = 1)
}

/** 손으로 쓴 것. 칸에 맞게 줄여 그린다 */
@Composable
fun InkPicture(t: Thing, color: Color, modifier: Modifier, fit: Boolean = false, /** 고른 색 그대로 그린다 */ keep: Boolean = false) { val p = LocalPalette.current; val paint = Color(t.color).let { if (keep || t.color == 0) color else if (p.dark && it.luminance() < .3f) p.ink else it }; Canvas(modifier) {
    var w = 8f; var h = 8f; t.ink.forEach { l -> for (n in l.indices) if (n % 2 == 0) w = maxOf(w, l[n]) else h = maxOf(h, l[n]) }
    val k = if (fit) minOf(size.width / w, size.height / h, 1.dp.toPx()) else size.width / w; val dx = if (fit) (size.width - w * k) / 2 else 0f; val dy = if (fit) (size.height - h * k) / 2 else 0f
    t.ink.forEach { l -> drawPath(inkPath(l, k, dx, dy), paint, style = Stroke(maxOf(2.6f * k, 1.2.dp.toPx()), cap = StrokeCap.Round, join = StrokeJoin.Round)) }
} }
fun inkPath(l: List<Float>, k: Float = 1f, dx: Float = 0f, dy: Float = 0f) = Path().apply {
    if (l.size < 2) return@apply
    moveTo(l[0] * k + dx, l[1] * k + dy); if (l.size == 2) lineTo(l[0] * k + dx + .1f, l[1] * k + dy)
    var n = 2; while (n + 1 < l.size) { val x = l[n - 2]; val y = l[n - 1]; quadraticTo(x * k + dx, y * k + dy, (x + l[n]) / 2 * k + dx, (y + l[n + 1]) / 2 * k + dy); n += 2 }
    if (l.size >= 4) lineTo(l[l.size - 2] * k + dx, l[l.size - 1] * k + dy)
}

@Composable
fun FilePicture(t: Thing, modifier: Modifier, /** 칸에 맞게 늘인다. 판에서 옆으로 늘린 사진이 잘리지 않는다 */ fill: Boolean = false, /** 크게 볼 때. 자르지 않고 더 또렷하게 읽는다 */ big: Boolean = false) {
    val p = LocalPalette.current; val f = t.file(LocalContext.current); val tilted = !t.spin.square
    val image by produceState<Pair<Boolean, ImageBitmap?>>(false to null, f.path, big) { value = true to withContext(Dispatchers.IO) { runCatching { small(f, if (big) 2400 else 900)?.asImageBitmap() }.getOrNull() } }
    Box(modifier.then(if (tilted) Modifier else Modifier.background(p.s2)), Alignment.Center) { val b = image.second; if (b != null) Image(b, null, Modifier.fillMaxSize().spun(t.spin, if (tilted && !big) flat(t)?.let { (w, h) -> w / h } ?: t.ratio else t.ratio), contentScale = if (big) ContentScale.Fit else if (fill && t.ratio in .45f..4.5f) ContentScale.FillBounds else ContentScale.Crop) else if (image.first) T("그림 없음", 12.sp, color = p.mut) }
}
private fun small(f: File, limit: Int = 900): android.graphics.Bitmap? {
    if (!f.exists()) return null
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f.path, o)
    var k = 1; while (maxOf(o.outWidth, o.outHeight) / (k * 2) >= limit) k *= 2
    return BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = k })
}
/** 그림의 가로 나누기 세로 */
fun ratioOf(f: File): Float { val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f.path, o); return if (o.outHeight > 0) o.outWidth.toFloat() / o.outHeight else 1f }
