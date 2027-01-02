package kr.itda.ui.ieum

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import kr.itda.core.Flow
import kr.itda.core.StepKind
import kr.itda.core.Thing
import kr.itda.core.ThingKind
import kr.itda.core.clock
import kr.itda.ui.Glyph
import kr.itda.ui.HandText
import kr.itda.ui.Icon
import kr.itda.ui.IconTap
import kr.itda.ui.LocalPalette
import kr.itda.ui.LocalSpace
import kr.itda.ui.T
import kr.itda.ui.cal.LocalBooks
import kr.itda.ui.cal.TieCard
import kr.itda.ui.cal.dateText
import kr.itda.ui.hold
import kr.itda.ui.reducedMotion
import kr.itda.ui.tap
import kr.ocrnote.core.note.around
import kr.ocrnote.core.note.decodeArea
import kr.ocrnote.ui.note.paperSize

private val pictures = setOf(ThingKind.PHOTO, ThingKind.CLIP, ThingKind.PAGE, ThingKind.INK)

/** 판의 카드를 크게 본다. 누른 자리에서 커지고, 닫으면 그 자리로 돌아간다. 보기만 하는 창이라 고치려면 글이나 `고치기`를 한 번 더 누른다 */
@Composable
fun IeumLook(i: IeumState) {
    val open = i.big; var last by remember { mutableStateOf<Thing?>(null) }; val go = remember { Animatable(0f) }; val still = reducedMotion()
    LaunchedEffect(open?.id) { if (open != null) { last = open; go.snapTo(if (still) 1f else 0f); go.animateTo(1f, tween(240, easing = FastOutSlowInEasing)) } else { if (!still) go.animateTo(0f, tween(160)); last = null } }
    val seen = open ?: last ?: return; val t = i.now?.get(seen.id) ?: seen; val p = LocalPalette.current; val low = LocalSpace.current.low
    val shut = { i.big = null }; var room by remember { mutableStateOf<Rect?>(null) }
    // 배경은 따로 둔다. 카드를 품으면 화면 읽기가 카드까지 한 덩어리로 읽는다
    Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = .6f * go.value) }.then(if (open == null) Modifier else Modifier.tap("닫기", onClick = shut)))
    BoxWithConstraints(Modifier.fillMaxSize().padding(if (low) 8.dp else if (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600) 28.dp else 14.dp), Alignment.Center) {
        val wide = maxWidth; val high = maxHeight; val rest = if (low) 58.dp else 114.dp; val picture = t.kind in pictures; val ratio = if (picture) i.shape(t) else 1f
        // 그림은 화면에 다 들어오는 만큼 크게, 글은 한 줄이 너무 길지 않게
        val w: Dp = if (picture) minOf(wide, (high - rest) * ratio).coerceAtLeast(minOf(wide, 320.dp)) else minOf(wide, 560.dp)
        Column(Modifier.onGloballyPositioned { room = it.boundsInRoot() }.graphicsLayer {
            val b = room; val f = i.bigFrom; val g = go.value; alpha = (g * 2.5f).coerceAtMost(1f)
            if (b != null && f != null && b.width > 0) { val k = f.width / b.width; scaleX = k + (1 - k) * g; scaleY = scaleX; translationX = (f.center.x - b.center.x) * (1 - g); translationY = (f.center.y - b.center.y) * (1 - g) } else { scaleX = .94f + .06f * g; scaleY = scaleX }
        }.width(w).shadow(16.dp, RoundedCornerShape(20.dp)).clip(RoundedCornerShape(20.dp)).background(if (t.kind == ThingKind.MEMO) p.slip else p.bg).hold().semantics { contentDescription = "크게 보기" }) {
            val from: @Composable (Modifier) -> Unit = { m -> Row(m, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { val books = LocalBooks.current
                glyph(t, i.done(t))?.let { Icon(it, 17.dp, tint(t)) }; T(i.whence(t) ?: t.place?.let { x -> books?.title(x.tie()) } ?: i.title(t), 14.sp, Modifier.weight(1f), p.mut, FontWeight.Medium, 1) } }
            if (!low) Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 4.dp, top = 2.dp), verticalAlignment = Alignment.CenterVertically) { from(Modifier.weight(1f)); IconTap(Glyph.CLOSE, "크게 보기 닫기", size = 18.dp, onClick = shut) }
            if (picture) key(t.id) { Zoom(Modifier.size(w, minOf(high - rest, w / ratio))) { Picture(i, t) } }
            else Column(Modifier.weight(1f, false).fillMaxWidth().verticalScroll(rememberScrollState()).then(if (i.canAmend(t)) Modifier.tap("고치기") { i.amend(t) } else Modifier).padding(horizontal = 22.dp).padding(top = if (low) 14.dp else 4.dp, bottom = 10.dp), Arrangement.spacedBy(8.dp)) { Words(i, t) }
            Row(Modifier.fillMaxWidth().padding(start = if (low) 18.dp else 10.dp, end = 10.dp, top = 5.dp, bottom = if (low) 5.dp else 10.dp), Arrangement.spacedBy(4.dp, Alignment.End), Alignment.CenterVertically) {
                if (low) from(Modifier.weight(1f)); Acts(i, t); if (low) IconTap(Glyph.CLOSE, "크게 보기 닫기", size = 18.dp, onClick = shut)
            }
        }
    }
}

/** 원본으로 가는 일과 고치기. 고치기는 언제나 맨 오른쪽의 채운 단추다 */
@Composable
private fun Acts(i: IeumState, t: Thing) {
    if (i.lost(t)) return
    fun leave(x: Thing = t) { i.big = null; i.goTo(x) }
    if (i.pictured(t)) { val context = androidx.compose.ui.platform.LocalContext.current; val scope = androidx.compose.runtime.rememberCoroutineScope(); val model = kr.itda.ui.cal.LocalBooks.current?.model; Quiet("그림 복사", g = Glyph.COPY) { scope.launch { i.copyPicture(context, model, t) } } }
    if (t.kind == ThingKind.PHOTO) t.ref?.let { r -> kr.itda.ui.home.CopyInGallery(r) { go -> Quiet("갤러리에서 보기", g = Glyph.PICTURE, onClick = go) } }
    when (t.kind) {
        ThingKind.TODO -> Quiet(if (i.done(t)) "다시 하기" else "끝냄", g = Glyph.OK) { i.check(t) }
        ThingKind.EVENT -> Quiet("일정 열기", g = Glyph.GO) { leave() }
        ThingKind.PAGE -> Go(Glyph.GO, if (t.doc) "Viewer에서 열기" else "노트에서 고치기") { leave() }
        ThingKind.QUOTE -> Go(Glyph.GO, "원문 열기") { leave() }
        ThingKind.WEB -> Go(Glyph.GO, "페이지 열기") { leave() }
        ThingKind.CLIP -> if (t.web) Go(Glyph.GO, "페이지 열기") { leave(t.copy(kind = ThingKind.WEB)) }
        ThingKind.DATE -> Go(Glyph.GO, "달력에서 보기") { leave() }
        ThingKind.SIGHT -> Go(Glyph.GO, "풍경첩에서 보기") { leave() }
        else -> {}
    }
    if (i.canAmend(t)) Go(Glyph.PEN, when (t.kind) { ThingKind.PHOTO -> if (t.text.isBlank()) "설명 쓰기" else "설명 고치기"; ThingKind.INK -> "이어 쓰기"; else -> "고치기" }) { i.amend(t) }
}

/** 맨 위에 적을 말. 본문에 이미 있는 이름은 되풀이하지 않는다. 쪽의 이름은 서재가 안다 */
private fun IeumState.whence(t: Thing): String? = when (t.kind) {
    ThingKind.MEMO -> if (t.own) "이 이음의 메모" else "메모"; ThingKind.TEXT -> "글"; ThingKind.TODO -> "할 일"; ThingKind.EVENT -> "일정"; ThingKind.WORK -> "복무"; ThingKind.INK -> "손글씨"
    ThingKind.DATE -> "날짜"; ThingKind.SIGHT -> "명소"; ThingKind.WEB, ThingKind.CLIP -> t.from.ifBlank { "인터넷" }; ThingKind.PHOTO -> t.text.ifBlank { "사진" }; ThingKind.QUOTE -> sub(t); else -> null
}

/** 그림의 가로 나누기 세로 */
@Composable
private fun IeumState.shape(t: Thing): Float {
    val books = LocalBooks.current
    if (t.kind == ThingKind.INK) return sizes(t).let { (a, b) -> (a + 40) / (b + 40) }
    fun out(r: Float) = t.spin.around(r, 1f).let { (w, h) -> w / h }.coerceIn(.05f, 20f)
    if (t.kind != ThingKind.PAGE) return out(t.ratio)
    t.area?.let(::decodeArea)?.takeIf { it.isNotEmpty() }?.around()?.let { val pad = it.w * .08f; return out((it.w + pad) / (it.h + pad)) }
    val paper by androidx.compose.runtime.produceState<Pair<Float, Float>?>(null, t.ref, t.pageId) { value = t.pageId?.let { x -> books?.model?.let { m -> m.paperSize(t.ref!!, x) } } }
    return out(paper?.let { it.first / it.second } ?: (1 / 1.414f))
}

@Composable
private fun Picture(i: IeumState, t: Thing) { val p = LocalPalette.current; when (t.kind) {
    ThingKind.PAGE -> t.place?.let { Box(Modifier.fillMaxSize()) { val seen = i.shape(t.copy(spin = kr.ocrnote.core.note.Spin())); TieCard(it.tie(), Modifier.fillMaxSize().spun(t.spin, seen), true) } }
    ThingKind.INK -> Box(Modifier.fillMaxSize().background(p.desk).padding(16.dp)) { InkPicture(t, Color(0xFF1F2530), Modifier.fillMaxSize(), true, false) }
    else -> FilePicture(t, Modifier.fillMaxSize(), big = true)
} }

@Composable
private fun ColumnScope.Words(i: IeumState, t: Thing) {
    val p = LocalPalette.current; val title = i.title(t); val big = Modifier.fillMaxWidth()
    if (i.lost(t)) { T(title.ifBlank { "이름 없음" }, 20.sp, big, weight = FontWeight.Bold); T("원본을 지워서 이름만 남아 있어요", 14.sp, color = p.mut); return }
    when (t.kind) {
        ThingKind.MEMO -> kr.itda.ui.LinkT((if (t.own) t.text else i.s.memo(t.ref)?.let { m -> kr.itda.core.MemoText.toScreen(m.text).split('\n').joinToString("\n") { it.removePrefix("# ") } }.orEmpty()).ifBlank { "빈 메모" }, 34.sp, big.heightIn(min = 90.dp), hand = true)
        ThingKind.QUOTE -> Row(Modifier.fillMaxWidth().drawBehind { drawRect(if (t.color != 0) Color(t.color) else p.view, size = androidx.compose.ui.geometry.Size(5.dp.toPx(), size.height)) }.padding(start = 18.dp)) { kr.itda.ui.LinkT(t.text, 19.sp, height = 1.65.em) }
        ThingKind.EVENT -> i.s.event(t.ref)?.let { e ->
            T(e.name, 24.sp, big, weight = FontWeight.Bold); T(dateText(e.day) + (if (e.multiDay) " – ${dateText(e.lastDay)}" else "") + if (e.allDay) ", 종일" else ", ${clock(e.start)} – ${clock(e.end)}", 17.sp, color = p.cal, weight = FontWeight.Medium)
            if (e.note.isNotBlank()) kr.itda.ui.LinkT(e.note, 17.sp, height = 1.5.em)
            e.steps.forEachIndexed { n, x -> Row(Modifier.padding(top = 2.dp), Arrangement.spacedBy(9.dp)) { Box(Modifier.size(22.dp), Alignment.Center) { when (x.kind) { StepKind.CHECK -> Icon(if (x.done) Glyph.BOX_DONE else Glyph.BOX, 20.dp, p.cal); StepKind.DOT -> T("•", 17.sp, color = p.cal, lines = 1); StepKind.NUMBER -> T("${Flow.number(e.steps, n)}.", 17.sp, color = p.cal, lines = 1, tight = true) } }; T(x.text, 17.sp, color = if (x.done) p.mut else p.ink, strike = x.done) } }
        }
        ThingKind.TODO -> i.s.todo(t.ref)?.let { x -> kr.itda.ui.LinkT(x.name, 24.sp, big, if (i.done(t)) p.mut else p.ink, FontWeight.Bold, strike = i.done(t)); T(listOfNotNull(x.day?.let(::dateText) ?: "언제든", x.time?.let(::clock)).joinToString(", "), 17.sp, color = p.cal, weight = FontWeight.Medium) }
        ThingKind.DATE -> { T(title, 24.sp, big, weight = FontWeight.Bold); T(i.sub(t), 17.sp, color = p.cal); runCatching { LocalDate.parse(t.ref) }.getOrNull()?.let { d -> val l = remember(d, i.s.memos, i.s.todos) { i.ofDay(d) }
            if (l.isEmpty()) T("이날에는 아직 아무것도 없어요", 16.sp, color = p.mut) else l.forEach { x -> Row(Modifier.heightIn(min = 30.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) { glyph(x, i.done(x))?.let { Icon(it, 18.dp, tint(x)) }; T(i.title(x), 17.sp) } } } }
        ThingKind.TEXT -> kr.itda.ui.LinkT(title.ifBlank { "이름 없음" }, 24.sp, big, weight = FontWeight.Bold)
        else -> { T(title.ifBlank { "이름 없음" }, 24.sp, big, weight = FontWeight.Bold); if (t.kind == ThingKind.WEB) T(t.ref.orEmpty(), 14.sp, color = p.mut) else i.sub(t).takeIf { it.isNotEmpty() }?.let { T(it, 17.sp, color = p.cal) } }
    }
}

/** 두 손가락이나 두 번 톡톡으로 더 키운다. 키운 뒤에는 한 손가락으로 민다 */
@Composable
private fun Zoom(modifier: Modifier, body: @Composable () -> Unit) {
    var k by remember { mutableFloatStateOf(1f) }; var at by remember { mutableStateOf(Offset.Zero) }
    Box(modifier.clipToBounds().semantics { contentDescription = "큰 그림"; stateDescription = "${(k * 100).roundToInt()}%" }.pointerInput(Unit) {
        // 두 점은 늘 가운데에서 잰다. 그림이 창 밖으로 벗어나지 않게 막는다
        fun set(z: Float, move: Offset, mid: Offset) { val n = z.coerceIn(1f, 5f); val c = mid - Offset(size.width / 2f, size.height / 2f); val o = c - (c - at) * (n / k) + move; val mx = size.width * (n - 1) / 2; val my = size.height * (n - 1) / 2; k = n; at = Offset(o.x.coerceIn(-mx, mx), o.y.coerceIn(-my, my)) }
        detectTransformGestures { mid, pan, by, _ -> set(k * by, pan, mid) }
    }.pointerInput(Unit) {
        detectTapGestures(onDoubleTap = { m -> if (k > 1.05f) { k = 1f; at = Offset.Zero } else { k = 2.5f; val c = m - Offset(size.width / 2f, size.height / 2f); at = c * -1.5f } })
    }, Alignment.Center) { Box(Modifier.fillMaxSize().graphicsLayer { scaleX = k; scaleY = k; translationX = at.x; translationY = at.y }) { body() } }
}
