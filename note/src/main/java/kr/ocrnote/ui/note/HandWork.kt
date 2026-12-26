package kr.ocrnote.ui.note

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.tap
import kr.ocrnote.core.note.*
import kr.ocrnote.data.HeardRow
import kr.ocrnote.data.InkTool
import kr.ocrnote.data.Page
import kr.ocrnote.data.Sheet
import kr.ocrnote.data.Stroke
import kr.ocrnote.scan.HandEar
import kr.ocrnote.scan.MlKitEar

/** 읽은 한 줄. [all]의 맨 앞이 가장 그럴듯하다 */
internal class HeardInk(val row: InkRow, val all: List<String>)

internal fun Stroke.inkBox(): InkBox { var l = Float.MAX_VALUE; var t = Float.MAX_VALUE; var r = -Float.MAX_VALUE; var b = -Float.MAX_VALUE
    for (p in points.samples) { l = minOf(l, p.x); t = minOf(t, p.y); r = maxOf(r, p.x); b = maxOf(b, p.y) }
    return InkBox(id, l, t, r, b) }
/** 종이의 가로줄. 문서에는 없다 */
internal fun Page.ruleLines() = if (pdfId == null) Handwriting.rules(Stationery.valueOf(paper.name), width, height, gapOf(paperData) ?: LINE) else emptyList()
/** 글씨로 볼 획. 표의 칸이 다르면 이어 읽지 않는다 */
internal fun List<Stroke>.written(page: Page): List<InkRow> { val rules = page.ruleLines()
    return filter { it.tool == InkTool.PEN && it.points.samples.isNotEmpty() && it.points.figure == null }.groupBy { it.layerId to it.cell }.values.flatMap { l -> Handwriting.rows(l.sortedBy { it.z }.map { it.inkBox() }, rules) } }

/**
 * 손글씨를 읽는 일. 한국어 자료는 사용자가 좋다고 한 뒤에만 받고, 읽기는 기기 안에서만 한다.
 * 쓰고 나면 뒤에서 한 쪽씩 읽어 두고, 전에 쓴 노트도 차례로 읽는다.
 */
class HandWork internal constructor(private val root: NotesModel) {
    enum class Pack { ASK, GETTING, FAILED, READY }
    @androidx.annotation.VisibleForTesting var ear: HandEar = MlKitEar()
    private val prefs = root.views
    private val agreed get() = prefs.getBoolean("hand.pack", false)
    var pack by mutableStateOf(if (agreed) Pack.GETTING else Pack.ASK); private set
    /** 아직 읽지 않은 쪽 */
    var left by mutableIntStateOf(0); private set
    /** 읽은 쪽이 늘 때마다 바뀐다 */
    var turn by mutableIntStateOf(0); private set
    /** 찾는 화면에서 나중에 하겠다고 했다 */
    var later by mutableStateOf(prefs.getBoolean("hand.later", false)); private set
    private var job: Job? = null
    private val heard = android.util.LruCache<String, List<String>>(500)

    fun putOff() { later = true; prefs.edit().putBoolean("hand.later", true).apply() }
    /** 자료를 받아도 좋다고 했다 */
    fun agree() { prefs.edit().putBoolean("hand.pack", true).apply(); prepare() }
    internal fun start() { if (agreed) prepare() }
    private fun prepare() {
        pack = Pack.GETTING
        root.viewModelScope.launch {
            try { if (!ear.have()) ear.fetch(); pack = Pack.READY; wake(1500) }
            catch (e: CancellationException) { throw e } catch (_: Exception) { pack = Pack.FAILED }
        }
    }

    /** 고친 것이 저장됐다. 잠깐 뒤에 바뀐 쪽을 읽는다 */
    internal fun wake(wait: Long = 2500) {
        if (pack != Pack.READY) return
        job?.cancel()
        job = root.viewModelScope.launch {
            try {
                delay(wait)
                while (true) {
                    while (root.penDown) delay(500)
                    val (page, count) = withContext(Dispatchers.IO) { root.store.unreadHand() to root.store.unreadCount() }
                    left = count; if (page == null) break
                    val sheet = withContext(Dispatchers.IO) { root.store.readSheet(page) }
                    val rows = read(sheet.strokes, page).map { HeardRow(it.row.box, it.all) }
                    if (withContext(Dispatchers.IO) { root.store.keepHand(sheet, rows) }) { turn++; delay(60) } else delay(1500)
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { left = 0 /* 다음에 저장할 때 다시 한다. 내용은 기록에 남기지 않는다 */ }
        }
    }

    /** 고른 획을 줄마다 읽는다. 읽지 못한 줄은 빠진다 */
    internal suspend fun read(strokes: List<Stroke>, page: Page): List<HeardInk> {
        val by = strokes.associateBy { it.id }; val rows = withContext(Dispatchers.Default) { strokes.written(page) }
        var failed: Exception? = null
        val out = rows.mapNotNull { r ->
            val ink = r.ids.map { by.getValue(it).points.samples }
            val key = r.ids.joinToString(",") + ":" + ink.hashCode()
            val said = heard.get(key) ?: try { ear.read(ink, page.width, r.box.h.coerceAtLeast(r.size)).also { heard.put(key, it) } } catch (e: CancellationException) { throw e } catch (e: Exception) { failed = e; emptyList() }
            said.filter { it.isNotBlank() }.takeIf { it.isNotEmpty() }?.let { HeardInk(r, it) }
        }
        // 하나도 읽지 못했으면 글씨가 없는 것이 아니라 읽는 것이 고장 난 것이다
        if (out.isEmpty()) failed?.let { throw it }
        return out
    }
}

/** 손글씨를 아직 다 찾을 수 없으면 까닭과 할 일. [firm]이면 나중에 하겠다고 했어도 보인다 */
@Composable
fun HandHint(hand: HandWork, modifier: Modifier = Modifier, firm: Boolean = false, tint: Color = LocalPalette.current.note, why: String = "손글씨도 찾으려면") {
    val p = LocalPalette.current
    val say = when (hand.pack) {
        HandWork.Pack.ASK -> if (firm || !hand.later) "$why 한국어 자료(20MB쯤)를 한 번 받아야 해요. 필기는 이 기기 안에서만 읽어요." else null
        HandWork.Pack.GETTING -> "한국어 자료를 받고 있어요. 인터넷에 연결돼 있으면 곧 끝나요."
        HandWork.Pack.FAILED -> "한국어 자료를 받지 못했어요. 인터넷에 연결한 뒤 다시 해 주세요."
        HandWork.Pack.READY -> if (hand.left > 0) "손글씨를 읽는 중이에요. ${hand.left}쪽 남았어요." else null
    } ?: return
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        T(say, 13.sp, Modifier.weight(1f).padding(vertical = 6.dp), p.mut)
        if (hand.pack == HandWork.Pack.ASK && !firm) T("나중에", 14.sp, Modifier.tap { hand.putOff() }.padding(horizontal = 10.dp, vertical = 14.dp), p.mut, FontWeight.Medium)
        if (hand.pack == HandWork.Pack.ASK || hand.pack == HandWork.Pack.FAILED) T(if (hand.pack == HandWork.Pack.ASK) "받기" else "다시 받기", 14.sp, Modifier.tap { hand.agree() }.padding(horizontal = 10.dp, vertical = 14.dp), tint, FontWeight.Bold)
    }
}

/** 찾은 손글씨가 있는 자리를 그대로 잘라 보인다 */
@Composable
internal fun HandPicture(model: NotesModel, pageId: String?, box: PaperBox, modifier: Modifier = Modifier) = BoxWithConstraints(modifier.fillMaxWidth().height(68.dp).clip(RoundedCornerShape(8.dp)).background(Color.White).border(1.dp, LocalPalette.current.ln, RoundedCornerShape(8.dp))) {
    val sheet by produceState<Sheet?>(null, pageId) { value = pageId?.let { withContext(Dispatchers.IO) { model.store.page(it)?.let(model.store::readSheet) } } }
    val s = sheet ?: return@BoxWithConstraints
    val crop = remember(box, maxWidth, s) { hitCrop(box, s.page.width, s.page.height, maxWidth / maxHeight) }
    val lines = remember(s, crop) { s.strokes.filter { it.tool == InkTool.PEN && it.points.samples.isNotEmpty() && it.inkBox().let { b -> b.right > crop.x && b.left < crop.x + crop.w && b.bottom > crop.y && b.top < crop.y + crop.h } }.map { k ->
        val l = k.points.samples; Triple(Path().apply { moveTo(l[0].x, l[0].y); if (l.size == 1) lineTo(l[0].x + .1f, l[0].y); for (q in l.drop(1)) lineTo(q.x, q.y) }, Color(k.color).copy(alpha = 1f), k.width) } }
    Canvas(Modifier.fillMaxSize()) {
        val k = size.width / crop.w
        drawRoundRect(Color(0x47FF9D2E), Offset((box.x - crop.x) * k - 2.dp.toPx(), (box.y - crop.y) * k - 1.dp.toPx()), Size(box.w * k + 4.dp.toPx(), box.h * k + 2.dp.toPx()), CornerRadius(3.dp.toPx()))
        drawContext.canvas.save(); drawContext.transform.scale(k, k, Offset.Zero); drawContext.transform.translate(-crop.x, -crop.y)
        for ((path, color, width) in lines) drawPath(path, color, style = androidx.compose.ui.graphics.drawscope.Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawContext.canvas.restore()
    }
}
