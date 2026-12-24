package kr.ocrnote.ui.note

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.tap
import kr.ocrnote.core.note.CoverShape
import kr.ocrnote.core.note.CoverShot

/** 흰 표지에서 사진이 차지하는 너비 */
private const val INSIDE = .7f

/** 작은 표지는 덜 읽는다. 크게 벌려 잘랐으면 그만큼 더 읽는다 */
private suspend fun Context.shotBitmap(shot: CoverShot, limit: Int): Bitmap? = shot.path?.let { photoBitmap(File(filesDir, it), limit) }
    ?: withContext(Dispatchers.IO) { runCatching { coverBitmap(shot.source) }.getOrNull() }

/** 표지에 놓은 사진. 고른 자리만 보인다 */
@Composable
internal fun BoxScope.CoverPhoto(shot: CoverShot, ready: Bitmap? = null) {
    val context = LocalContext.current; val limit = if (shot.zoom > 1.5f) 1200 else 500
    val read by produceState<Bitmap?>(null, shot.source, limit, ready == null) { if (ready == null) value = context.shotBitmap(shot, limit) }
    val photo = (ready ?: read)?.let { remember(it) { it.asImageBitmap() } }
    val frame = when (shot.shape) {
        CoverShape.FULL -> Modifier.fillMaxSize()
        else -> Modifier.align(Alignment.Center).offset(x = 1.dp).fillMaxWidth(INSIDE).aspectRatio(1f).clip(if (shot.shape == CoverShape.CIRCLE) CircleShape else RoundedCornerShape(8))
    }
    if (photo != null) Canvas(frame.semantics { contentDescription = "사진 표지" }) {
        val b = shot.place(size.width, size.height, photo.width.toFloat(), photo.height.toFloat())
        drawContext.canvas.save(); drawContext.canvas.clipRect(0f, 0f, size.width, size.height)
        drawImage(photo, dstOffset = IntOffset(b.x.roundToInt(), b.y.roundToInt()), dstSize = IntSize(b.w.roundToInt().coerceAtLeast(1), b.h.roundToInt().coerceAtLeast(1)), filterQuality = FilterQuality.Medium)
        drawContext.canvas.restore()
    } else Box(frame.background(LocalPalette.current.ln.copy(alpha = .4f)))
}

/** 사진에서 보일 자리, 모양, 줄 색을 고른다. 틀은 그대로 있고 사진이 움직인다 */
@Composable
internal fun PhotoCover(key: String, other: () -> Unit, close: () -> Unit, done: (String) -> Unit) {
    val p = LocalPalette.current; val context = LocalContext.current
    var now by rememberSaveable(key) { mutableStateOf(key) }
    val shot = remember(now) { CoverShot.parse(now)!! }
    var failed by remember(key) { mutableStateOf(false) }
    val photo by produceState<Bitmap?>(null, shot.source) { value = null; value = context.shotBitmap(shot, 1600); failed = value == null }
    val own = remember(photo) {
        photo?.let { b ->
            val small = Bitmap.createScaledBitmap(if (b.config == Bitmap.Config.ARGB_8888) b else b.copy(Bitmap.Config.ARGB_8888, false), 24, 24, true)
            CoverShot.accent(IntArray(576).also { small.getPixels(it, 0, 24, 0, 0, 24, 24) })
        }
    }
    // 처음 색은 사진에서 가져온다
    LaunchedEffect(own) { if (own != null && shot.line == null) now = CoverShot.parse(now)!!.copy(line = own).encode() }
    androidx.activity.compose.BackHandler(onBack = close)
    Column(Modifier.widthIn(max = 460.dp).padding(top = 6.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(18.dp), Alignment.CenterVertically) {
            BoxWithConstraints(Modifier.weight(1f, false).widthIn(max = 230.dp)) {
                val inside = if (shot.shape == CoverShape.FULL) 1f else INSIDE
                Box(Modifier.semantics { contentDescription = "사진 자리" }.pointerInput(photo, shot.shape) {
                    val b = photo ?: return@pointerInput
                    val w = size.width * inside; val h = if (shot.shape == CoverShape.FULL) size.height.toFloat() else w
                    detectTransformGestures { _, pan, by, _ -> now = CoverShot.parse(now)!!.moved(pan.x, pan.y, by, w, h, b.width.toFloat(), b.height.toFloat()).encode() }
                }) { CoverFrame(shot, photo, Modifier.fillMaxWidth()) }
            }
            Column(Modifier.width(96.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
                CoverFrame(shot, photo, Modifier.width(84.dp)); T("책장에서", 12.sp, color = p.mut)
            }
        }
        T(if (failed) "이 사진을 열 수 없어요. 다른 사진을 골라 주세요" else "사진을 밀고 벌려서 보일 곳을 맞추세요", 13.sp, Modifier.padding(start = 4.dp, top = 12.dp), p.mut)
        Chips("모양") { for (s in CoverShape.entries) Chip(s.label, shot.shape == s) { now = shot.copy(shape = s).encode() } }
        if (shot.shape != CoverShape.FULL) {
            T("줄 색", 13.sp, Modifier.padding(start = 4.dp, top = 14.dp), p.mut, FontWeight.Medium)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                val colors = (listOfNotNull(own) + Cover.turns.map { it.spine.toArgb() }).distinct()
                colors.forEachIndexed { i, c -> ShelfDot(Color(c), shot.line == c, if (i == 0 && own != null) "사진에서 온 색" else "줄 색 ${i + 1}") { now = shot.copy(line = c).encode() } }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), Arrangement.spacedBy(8.dp)) {
            @Composable
            fun act(t: String, lead: Boolean, modifier: Modifier, go: () -> Unit) = Box(modifier.height(52.dp).clip(RoundedCornerShape(14.dp)).background(if (lead) p.note else p.sf).tap(onClick = go), Alignment.Center) { T(t, 16.sp, color = if (lead) p.onAccent else p.ink, weight = FontWeight.Bold, lines = 1) }
            act("취소", false, Modifier.weight(.8f), close)
            act("다른 사진", false, Modifier.weight(1f), other)
            act("이 표지로", true, Modifier.weight(1.4f)) { if (photo != null) done(now) }
        }
    }
}

@Composable
private fun CoverFrame(shot: CoverShot, photo: Bitmap?, modifier: Modifier) {
    val shape = RoundedCornerShape(4.dp, 10.dp, 10.dp, 4.dp); val p = LocalPalette.current
    Box(modifier.aspectRatio(COVER).clip(shape).background(kr.ocrnote.ui.PaperColors.sheet).border(1.dp, p.ln, shape)) {
        CoverPhoto(shot, photo)
        if (shot.shape == CoverShape.FULL) Box(Modifier.fillMaxHeight().fillMaxWidth(.075f).background(kr.ocrnote.ui.PaperColors.ink.copy(.15f))) else CoverLine(shot.line?.let { Color(it) } ?: Cover.SEA.spine)
    }
}
