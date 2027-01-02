package kr.ocrnote.ui.note

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.tap
import kr.ocrnote.ui.softCard
import kr.ocrnote.core.note.Formatting
import kr.ocrnote.core.note.PdfBox
import kr.ocrnote.core.note.Typed
import kr.ocrnote.core.note.listAt
import kr.ocrnote.core.note.markBody
import kr.ocrnote.core.note.timeLines
import kr.ocrnote.data.Element
import kr.ocrnote.data.Sheet

private val marks = listOf(Triple(Glyph.HEADING, "제목", "# "), Triple(Glyph.NUMBERS, "번호 목록", "1. "), Triple(Glyph.DOTS, "점 목록", "• "), Triple(Glyph.CHECKS, "체크 목록", "☐ "))

/** 고치고 있는 본문과 커서 */
private fun NotesModel.writingAt(): Pair<Element, Int>? {
    val now = editing ?: return null
    val e = document?.sheets?.firstNotNullOfOrNull { s -> s.elements.find { it.id == now.id } } ?: return null
    return e to (now.value?.selection?.end ?: e.text.length).coerceIn(0, e.text.length)
}
internal fun NotesModel.mark(mark: String) {
    if (editing == null) write()
    val (e, at) = writingAt() ?: return
    type(e.id, markBody(e.text, Formatting.read(e.formatting, e.text.length), at, mark))
}
/** flow로 보낼 목록. 저장하는 꼴의 글이다 */
internal fun NotesModel.listToSend(): String {
    writingAt()?.let { (e, at) -> return listAt(e.text, at) }
    return document?.sheets?.getOrNull(current)?.let(::bodyOf)?.let { listAt(it.text, it.text.length) }.orEmpty()
}

/** 글로 쓸 때의 도구. 나머지 글꼴과 색은 "가"에 있다 */
@Composable
internal fun WriteTools(model: NotesModel, letters: Boolean, onLetters: () -> Unit, modifier: Modifier, box: androidx.compose.ui.unit.Dp = 40.dp) {
    Row(modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
        for ((g, label, mark) in marks) BarTap(g, label, enabled = !model.busy, box = box) { model.mark(mark) }
        val p = LocalPalette.current
        Box(Modifier.width(box).height(48.dp).clip(RoundedCornerShape(14.dp)).background(if (letters) p.noteB else Color.Transparent).tap { if (model.editing == null) model.write(); onLetters() }.semantics { contentDescription = "글꼴과 색" }, Alignment.Center) {
            T("가", 17.sp, color = if (letters) p.note else p.ink, weight = FontWeight.Bold)
        }
        val words = model.penWords
        BarTap(Glyph.PEN, "S펜으로 글자 쓰기", on = words.works, box = box) { if (words.works) words.use(false) else { words.use(true); if (model.hand.pack != HandWork.Pack.READY) words.asking = true else model.say("이제 S펜으로 쓰면 글자로 들어가요.") } }
        if (words.asking) kr.ocrnote.ui.GuardedAlert({ words.asking = false; if (model.hand.pack != HandWork.Pack.READY) words.use(false) }, { kr.ocrnote.ui.SectionTitle("S펜으로 글자 쓰기") }, {
            kr.ocrnote.ui.SmallAction(if (model.hand.pack == HandWork.Pack.READY) "시작" else "닫기") { words.asking = false; if (model.hand.pack == HandWork.Pack.ASK) words.use(false) } }, text = {
            if (model.hand.pack == HandWork.Pack.READY) T("종이 아무 데나 S펜으로 쓰면 커서 자리에 글자로 들어가요.", 15.sp) else HandHint(model.hand, firm = true, why = "S펜으로 쓴 것을 글자로 넣으려면") })
    }
}

/** 시간을 쓴 줄의 시각을 눈에 띄게 한다 */
internal fun AnnotatedString.withTimes(color: Color): AnnotatedString {
    val l = timeLines(text.replace('\u200b', '\n'))
    return if (l.isEmpty()) this else AnnotatedString.Builder(this).apply { l.forEach { addStyle(SpanStyle(color = color, fontWeight = FontWeight.Bold), it.from, it.to) } }.toAnnotatedString()
}

/** 줄에 `/`만 쓰면 뜨는 메뉴 */
@Composable
internal fun SlashMenu(model: NotesModel, e: Element, cursor: Int, at: IntOffset, hour: () -> Int) {
    val p = LocalPalette.current
    val start = cursor - 1
    fun put(text: String) {
        val f = Formatting.read(e.formatting, e.text.length).replace(start, cursor, text.length, kr.ocrnote.core.note.Letter())
        model.type(e.id, Typed(e.text.replaceRange(start, cursor, text), f, start + text.length, null))
    }
    Popup(offset = at, properties = PopupProperties(focusable = false)) {
        Column(Modifier.width(216.dp).softCard(14.dp).clip(RoundedCornerShape(14.dp)).background(p.sf).padding(6.dp)) {
            for ((g, label, mark) in marks) Pick(g, label) { put(""); model.mark(mark) }
            Pick(Glyph.CLOCK, "시간 있는 줄") { val h = hour().coerceIn(0, 22); put("%02d:00 - %02d:00 ".format(h, h + 1)) }
        }
    }
}
@Composable
private fun Pick(g: Glyph, label: String, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(9.dp)).tap(onClick = onClick).padding(horizontal = 11.dp), Arrangement.spacedBy(11.dp), Alignment.CenterVertically) { Icon(g, 20.dp); T(label, 15.sp, lines = 1) }

/** [x], [y]가 체크 네모 위면 체크를 바꾼 글. 손가락이 굵어 조금 넓게 본다 */
internal fun tickAt(text: String, boxes: List<PdfBox>, x: Float, y: Float): String? {
    val n = boxes.filter { it.text == "☐" || it.text == "☑" }.indexOfFirst { x >= it.left - 10 && x <= it.right + 8 && y >= it.top - 2 && y <= it.bottom + 2 }
    if (n < 0) return null
    val at = text.indices.filter { text[it] == '☐' || text[it] == '☑' }.getOrNull(n) ?: return null
    return text.replaceRange(at, at + 1, if (text[at] == '☐') "☑" else "☐")
}

/** [x], [y]에 있는 링크. 빈칸은 [boxes]에 없다 */
internal fun linkAt(text: String, boxes: List<PdfBox>, x: Float, y: Float): kr.itda.core.Links.Spot? {
    if (!kr.itda.core.Links.may(text)) return null
    val n = boxes.indexOfFirst { x >= it.left - 1 && x <= it.right + 1 && y >= it.top && y <= it.bottom }; if (n < 0) return null
    return text.indices.filter { !text[it].isWhitespace() }.getOrNull(n)?.let { kr.itda.core.Links.at(text, it) }
}

internal fun Sheet.isBlank() = strokes.isEmpty() && elements.all { it.text.isEmpty() && it.imagePath == null }
