package kr.itda.ui.ieum

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kr.itda.core.Trip
import kr.itda.core.clock
import kr.itda.core.tour
import kr.itda.ui.cal.dateText
import kr.itda.ui.cal.nameOf
import kr.itda.ui.home.tripSpan

private const val WIDE = 1080f
private const val SIDE = 54f

/** 여행을 그림 한 장으로 그린다: 이름, 지도, 날마다 들른 곳과 사진. 위치 숫자는 들어가지 않는다 */
internal suspend fun tripPicture(c: Context, i: IeumState, t: Trip): ImageBitmap? { val land = landOf(c) ?: return null; val zones = kr.itda.ui.home.boundsOf(c); val v = i.sights ?: return null; val f = i.finder; val days = tour(v.went, t).filter { it.stops.isNotEmpty() }; if (days.isEmpty()) return null
    val shots = HashMap<String, List<ImageBitmap>>(); for (d in days) for ((x, _) in d.stops) f?.faces(x.key, d.day)?.mapNotNull { id -> f.photos[id]?.let { f.shelf.full(it, 640) }?.let { b -> (if (b.config == Bitmap.Config.HARDWARE) b.copy(Bitmap.Config.ARGB_8888, false) else b).asImageBitmap() } }?.let { shots["${x.key} ${d.day}"] = it }
    return withContext(Dispatchers.Default) { val one = Density(1f, 1f); val m = TextMeasurer(createFontFamilyResolver(c), one, LayoutDirection.Ltr, 0); val all = tour(v.went, t)
        fun words(s: String, size: Float, col: Color = Color(0xFF23272F), w: FontWeight = FontWeight.Bold, wide: Float = WIDE - SIDE * 2) = m.measure(s, TextStyle(fontSize = size.sp, fontWeight = w, color = col), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, constraints = Constraints(maxWidth = wide.toInt()))
        val rows = days.map { d -> d to d.stops.map { (x, y) -> Triple(x, y, shots["${x.key} ${d.day}"].orEmpty()) } }; val mapHigh = 620f
        val high = 190f + mapHigh + 30f + rows.sumOf { (_, l) -> 96.0 + l.sumOf { (if (it.third.isEmpty()) 62.0 else 330.0) } }.toFloat() + 70f
        val out = ImageBitmap(WIDE.toInt(), high.toInt().coerceAtMost(12000)); CanvasDrawScope().draw(one, LayoutDirection.Ltr, Canvas(out), Size(WIDE, out.height.toFloat())) {
            drawRect(Color(0xFFFFFEF9)); drawText(words(t.name, 66f), topLeft = Offset(SIDE, 44f)); drawText(words(tripSpan(t), 30f, Color(0xFF5B6470), FontWeight.Medium), topLeft = Offset(SIDE, 128f))
            val view = TripView(all.map { d -> d.stops.map { it.first } }); val w = WIDE - SIDE * 2; ground(land, zones, i.s.prefs.joined, view, w, mapHigh, 84f, 2.3f)?.let { g -> translate(SIDE, 190f) { rounded(Size(w, mapHigh), 34f) { in1(Size(w, mapHigh)) { tripMap(g, view, m, 2.3f, false) } } } }
            drawText(words("해안선 © OpenStreetMap 기여자", 19f, Color(0xFF5B7480), FontWeight.Normal), topLeft = Offset(SIDE + 14, 190f + mapHigh - 34))
            var y = 190f + mapHigh + 30f
            for ((d, l) in rows) { val k = (d.day - t.day).toInt(); val day = LocalDate.ofEpochDay(d.day); drawRoundRect(tripInk(k), Offset(SIDE, y + 22), Size(12f, 42f), CornerRadius(6f)); drawText(words("${k + 1}일째 · ${dateText(day)} ${nameOf(day)}", 36f), topLeft = Offset(SIDE + 30, y + 18)); y += 96f
                for ((x, at, pics) in l) { val a = words(x.name, 32f, wide = 620f); drawText(a, topLeft = Offset(SIDE, y)); val say = listOfNotNull(at.from?.let(::clock), if (at.count > 0) "사진 ${at.count}장" else null).joinToString(" · "); if (say.isNotEmpty()) drawText(words(say, 26f, Color(0xFF5B6470), FontWeight.Medium, 320f), topLeft = Offset(SIDE + a.size.width + 18, y + 5)); y += 52f
                    if (pics.isNotEmpty()) { val gap = 10f; val big = pics.size > 1; val first = if (big) (w - gap) * .62f else w; var px = SIDE; pics.forEachIndexed { n, b -> val pw = if (n == 0) first else (w - first - gap * (pics.size - 1)) / (pics.size - 1); translate(px, y) { rounded(Size(pw, 250f), 20f) { val r = maxOf(pw / b.width, 250f / b.height); val sw = (pw / r).toInt(); val sh = (250 / r).toInt(); drawImage(b, IntOffset((b.width - sw) / 2, (b.height - sh) / 2), IntSize(sw, sh), dstSize = IntSize(pw.toInt() + 1, 250)) } }; px += pw + gap }; y += 278f } else y += 10f } } }
        out } }
private fun DrawScope.rounded(z: Size, r: Float, body: DrawScope.() -> Unit) = clipPath(Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, z.width, z.height, CornerRadius(r))) }) { body() }
/** 안쪽 그림이 이 크기를 제 크기로 알게 한다 */
private fun DrawScope.in1(z: Size, body: DrawScope.() -> Unit) { val was = drawContext.size; drawContext.size = z; body(); drawContext.size = was }

/** 그림 한 장을 만들어 고른 앱으로 건넨다. 파일 이름에 여행 이름을 넣지 않고, 하루 뒤에 지운다 */
internal suspend fun sendTrip(c: Context, i: IeumState, t: Trip): Boolean = try { val b = tripPicture(c, i, t)
    if (b == null) false else { val uri = withContext(Dispatchers.IO) { val root = File(c.cacheDir, "backup-share").apply { mkdirs() }; root.listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - 86400000 }?.forEach { it.deleteRecursively() }; val dir = File.createTempFile("send", "", root).apply { delete(); mkdirs() }; val file = File(dir, "trip.jpg"); file.outputStream().use { check(b.asAndroidBitmap().compress(Bitmap.CompressFormat.JPEG, 92, it)) }; FileProvider.getUriForFile(c, c.packageName + ".backup", file) }
        c.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply { type = "image/jpeg"; putExtra(Intent.EXTRA_STREAM, uri); clipData = ClipData.newRawUri("그림", uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }, "보내기")); true }
} catch (e: CancellationException) { throw e } catch (_: Exception) { false } catch (_: OutOfMemoryError) { false }
