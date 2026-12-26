package kr.ocrnote.ui.note

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kr.itda.ui.Glyph
import kr.itda.ui.IconTap
import kr.itda.ui.LocalPalette
import kr.ocrnote.ui.softCard
import kr.ocrnote.core.note.*
import kr.ocrnote.data.InkTool
import kr.ocrnote.data.Page
import kr.ocrnote.data.Stroke

/** 글로 쓸 때 S펜으로 쓴 것을 글자로 넣는다. 쓰는 동안에만 획이 보이고, 잠깐 멈추면 커서 자리에 글자가 들어간다 */
@Stable
internal class PenWords(private val model: NotesModel) {
    var on by mutableStateOf(model.views.getBoolean("hand.type", false)); private set
    fun use(value: Boolean) { on = value; drop(); model.views.edit().putBoolean("hand.type", value).apply() }
    val works get() = on && model.hand.pack == HandWork.Pack.READY
    /** 자료를 받을지 묻는 창 */
    var asking by mutableStateOf(false)

    var pageId by mutableStateOf<String?>(null); private set
    var strokes by mutableStateOf(emptyList<List<InkPoint>>()); private set
    var live by mutableStateOf(emptyList<InkPoint>()); private set
    val empty get() = strokes.isEmpty()
    private var last = 0L; private var job: Job? = null
    /** 방금 넣은 말. 다르게 읽은 것으로 바꿀 수 있다 */
    class Put(val id: String, val at: Int, val text: String, val all: List<String>, val page: String, val box: PaperBox, val size: Float)
    var put by mutableStateOf<Put?>(null)

    fun down(page: Page, p: InkPoint, time: Long) {
        job?.cancel()
        if (pageId != page.id) { strokes = emptyList(); pageId = page.id }
        live = listOf(p); last = time
    }
    fun move(x: Float, y: Float, time: Long) { if (live.isEmpty()) return; live = live + InkPoint(x, y, dt = (time - last).toInt().coerceAtLeast(0)); last = time }
    /** 톡 찍은 것이면 획으로 치지 않는다 */
    fun cancel() { live = emptyList(); if (strokes.isNotEmpty()) rest() }
    fun up() { if (live.isNotEmpty()) strokes = strokes + listOf(live); live = emptyList(); rest() }
    fun drop() { job?.cancel(); live = emptyList(); strokes = emptyList(); put = null }
    private fun rest() { job = model.scope.launch { delay(PAUSE); type() } }

    private suspend fun type() {
        val sheet = model.document?.sheets?.find { it.page.id == pageId } ?: return drop(); val ink = strokes
        val lines = ink.mapIndexed { i, l -> Stroke(id = "$i", layerId = "", z = i, tool = InkTool.PEN, color = 0, width = 1f, points = InkPoints(l)) }
        val heard = try { model.hand.read(lines, sheet.page) } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() }
        strokes = emptyList()
        if (heard.isEmpty()) { model.say("글씨를 읽지 못했어요. 다시 써 주세요."); return }
        val row = heard.first().row; val end = heard.last().row
        val before = put?.takeIf { it.page == sheet.page.id }
        if (model.editing == null) model.write(sheet.page.id)
        val id = model.editing?.id ?: return
        val e = model.document?.sheets?.firstNotNullOfOrNull { s -> s.elements.find { it.id == id } } ?: return
        val field = model.editing?.value; val from = (field?.selection?.min ?: e.text.length).coerceIn(0, e.text.length); val to = (field?.selection?.max ?: from).coerceIn(from, e.text.length)
        // 바로 이어 쓴 글씨는 벌어진 만큼만 띄운다. 그 밖에는 앞말과 띄운다
        val near = before != null && before.id == id && before.at + before.text.length == from && kotlin.math.abs(before.box.y + before.box.h / 2 - row.box.y - row.box.h / 2) < before.size * .8f &&
            row.box.x - before.box.x - before.box.w < before.size * .55f && row.box.x > before.box.x
        val space = if (from > 0 && !e.text[from - 1].isWhitespace() && !near) " " else ""
        val all = if (heard.size == 1) heard[0].all.map { it.trim() }.distinct() else listOf(joined(heard.map { it.row to it.all[0] }))
        insert(id, from, to, space + all[0], space.length, all, sheet.page.id, end.box, end.size)
    }
    private fun insert(id: String, from: Int, to: Int, text: String, lead: Int, all: List<String>, page: String, box: PaperBox, size: Float) {
        val e = model.document?.sheets?.firstNotNullOfOrNull { s -> s.elements.find { it.id == id } } ?: return
        val now = e.text.replaceRange(from, to, text); val f = Formatting.read(e.formatting, e.text.length)
        val style = model.editing?.typing ?: f.at(if (from > 0 && e.text[from - 1] != '\n') from - 1 else from)
        model.type(id, Typed(now, f.replace(from, to, text.length, style), from + text.length, null))
        put = Put(id, from + lead, text.drop(lead), all, page, box, size)
    }
    /** 방금 넣은 말을 [text]로 바꾼다 */
    fun change(text: String) { val p = put ?: return; if (fresh()) insert(p.id, p.at, p.at + p.text.length, text, 0, p.all, p.page, p.box, p.size) }
    /** 넣은 말이 그 자리에 그대로 있는지 */
    fun fresh(): Boolean { val p = put ?: return false
        val e = model.document?.sheets?.firstNotNullOfOrNull { s -> s.elements.find { it.id == p.id } } ?: return false
        return e.text.startsWith(p.text, p.at) && model.editing?.id == p.id && model.editing?.value?.selection?.let { it == TextRange(p.at + p.text.length) } == true }
}
/** 손을 멈추고 글자가 되기까지 */
private const val PAUSE = 750L

/** 아직 글자가 되지 않은 획 */
@Composable
internal fun BoxScope.PenWordsInk(words: PenWords, pageId: String, scale: PageScale) {
    if (words.pageId != pageId || words.empty && words.live.isEmpty()) return
    val color = LocalPalette.current.note
    Canvas(Modifier.matchParentSize()) {
        val pen = androidx.compose.ui.graphics.drawscope.Stroke(2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        for (l in words.strokes + listOf(words.live)) if (l.isNotEmpty()) drawPath(Path().apply {
            moveTo(scale.screen(l[0].x), scale.screen(l[0].y)); if (l.size == 1) lineTo(scale.screen(l[0].x) + .1f, scale.screen(l[0].y)); for (i in 1 until l.size) lineTo(scale.screen(l[i].x), scale.screen(l[i].y))
        }, color, style = pen)
    }
}

/** 방금 넣은 말을 다르게 읽은 것들. 이어 쓰거나 커서를 옮기면 사라진다 */
@Composable
internal fun PenWordsChoices(words: PenWords, modifier: Modifier) {
    val put = words.put ?: return; val p = LocalPalette.current
    if (put.all.size < 2 || words.live.isNotEmpty() || !words.empty || !words.fresh()) return
    Row(modifier.softCard(16.dp).clip(RoundedCornerShape(16.dp)).background(p.sf).padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Choices(put.all, put.text, Modifier.weight(1f, false).padding(vertical = 6.dp)) { words.change(it) }
        IconTap(Glyph.CLOSE, "후보 닫기", size = 16.dp, color = p.mut) { words.put = null }
    }
}
