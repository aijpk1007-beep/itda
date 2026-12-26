package kr.ocrnote.ui.note

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.tap
import kr.ocrnote.core.note.*
import kr.ocrnote.data.BlockType
import kr.ocrnote.data.Element
import kr.ocrnote.data.Sheet
import kr.ocrnote.ui.GuardedAlert
import kr.ocrnote.ui.SectionTitle
import kr.ocrnote.ui.SmallAction

/** 읽은 줄을 이어 붙인다. 나란히 놓인 것은 띄어 쓰고, 줄이 다르면 줄을 바꾼다 */
internal fun joined(rows: List<Pair<InkRow, String>>): String = buildString {
    rows.forEachIndexed { i, (r, text) -> if (i > 0) append(if (rows[i - 1].first.line == r.line) ' ' else '\n'); append(text.trim()) }
}

/** 고른 손글씨를 [text]로 바꾼다. 읽은 획만 빠지고 그림은 남는다. 되돌리기 한 번이면 손글씨로 돌아온다 */
internal fun NotesModel.toText(sheet: Sheet, items: Picked, rows: List<InkRow>, text: String): Boolean {
    if (text.isBlank() || !writable(sheet)) return false
    val ids = rows.flatMapTo(HashSet()) { it.ids }; val ink = items.strokes.filter { it.id in ids }
    val box = boundsOf(rows.map { it.box }); val color = ink.groupingBy { it.color or (255 shl 24) }.eachCount().maxByOrNull { it.value }?.key
    // 글자의 키를 손글씨에 맞춘다
    val tall = rows.map { it.size }.sorted().let { it[it.size / 2] }.coerceIn(9f, 60f); val scale = tall / 20f
    val x = box.x.coerceIn(0f, sheet.page.width - 40f)
    val width = maxOf(box.w * 1.3f, tall * 5).coerceAtMost(sheet.page.width - x - 6)
    val format = if (color == null || color == kr.ocrnote.ui.PaperColors.palette[0]) Formatting() else Formatting().apply(0, text.length) { it.copy(ink = color) }
    val made = Element(layerId = sheet.activeId, z = sheet.nextZ(), type = BlockType.TEXT, x = x, y = box.y.coerceAtLeast(0f), w = width, h = LINE * scale, textScale = scale).withFormatting(text, format)
    val done = swap(sheet.page.id, sheet.activeId, Picked(strokes = ink), Picked(elements = listOf(made.copy(y = made.y.coerceAtMost((sheet.page.height - made.h).coerceAtLeast(0f))))))
    if (done) clearSelection()
    return done
}

/** 써 둔 글씨를 줄에 맞추고, [even]이면 크기도 고르게 한다. 획은 새로 그리지 않는다 */
internal fun NotesModel.tidy(sheet: Sheet, items: Picked, even: Boolean): Boolean {
    val moves = items.strokes.written(sheet.page).mapNotNull { it.row }.flatMap { Handwriting.nudges(it, even = if (even) Even.MIDDLE.power else 0f).entries }.associate { it.key to it.value }
    if (moves.isEmpty()) return false
    replaceSelection(items.copy(strokes = items.strokes.map { k -> moves[k.id]?.let { n -> k.copy(points = k.points.copy(samples = k.points.samples.map(n::move))) } ?: k }))
    return true
}

/** 고른 손글씨를 글자로 바꾸는 창. 틀린 줄은 후보에서 고르거나 직접 고친다 */
@Composable
internal fun ToTextDialog(model: NotesModel, sheet: Sheet, items: Picked, close: () -> Unit) {
    val p = LocalPalette.current; val hand = model.hand; val context = LocalContext.current
    var rows by remember { mutableStateOf<List<HeardInk>?>(null) }; var failed by remember { mutableStateOf(false) }
    val typed = remember { mutableStateMapOf<Int, String>() }
    LaunchedEffect(hand.pack) {
        if (hand.pack != HandWork.Pack.READY || rows != null) return@LaunchedEffect
        try { rows = hand.read(items.strokes, sheet.page).also { l -> l.forEachIndexed { i, h -> typed[i] = h.all[0] } } } catch (e: CancellationException) { throw e } catch (_: Exception) { failed = true }
    }
    val l = rows.orEmpty(); fun text() = joined(l.mapIndexedNotNull { i, h -> typed[i]?.takeIf { it.isNotBlank() }?.let { h.row to it } })
    GuardedAlert(close, { SectionTitle("글자로 바꾸기") }, confirmButton = {
        SmallAction("바꾸기", l.isNotEmpty() && text().isNotBlank()) { if (model.toText(sheet, items, l.map { it.row }, text())) close() }
    }, dismissButton = { Row { SmallAction("복사", l.isNotEmpty()) { context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("노트", text())); close() }; SmallAction("취소", action = close) } }, text = {
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
            when {
                hand.pack != HandWork.Pack.READY -> HandHint(hand, firm = true, why = "손글씨를 읽으려면")
                failed -> T("읽지 못했어요. 잠시 뒤 다시 해 주세요.", 15.sp)
                rows == null -> T("읽는 중", 15.sp, color = p.mut)
                l.isEmpty() -> T("고른 것에서 글씨를 찾지 못했어요.", 15.sp)
                else -> l.forEachIndexed { i, h -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    BasicTextField(typed[i].orEmpty(), { typed[i] = it }, Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.s2).padding(horizontal = 12.dp, vertical = 11.dp).semantics { contentDescription = "${i + 1}번째 줄" }, textStyle = TextStyle(p.ink, 17.sp), cursorBrush = SolidColor(p.note))
                    if (h.all.size > 1) Choices(h.all, typed[i]) { typed[i] = it }
                } }
            }
        }
    })
}

/** 다르게 읽은 후보들 */
@Composable
internal fun Choices(all: List<String>, now: String?, modifier: Modifier = Modifier, pick: (String) -> Unit) {
    val p = LocalPalette.current
    Row(modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) {
        for (c in all) { val on = c == now
            T(c, 14.sp, Modifier.clip(RoundedCornerShape(11.dp)).background(if (on) p.noteB else p.sf).border(1.dp, if (on) p.note else p.ln, RoundedCornerShape(11.dp)).tap { pick(c) }.semantics { contentDescription = "후보 $c" }.padding(horizontal = 12.dp, vertical = 11.dp), if (on) p.note else p.ink, if (on) FontWeight.Bold else FontWeight.Normal, lines = 1) }
    }
}
