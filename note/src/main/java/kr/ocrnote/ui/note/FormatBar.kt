package kr.ocrnote.ui.note

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import kr.itda.ui.Glyph
import kr.itda.ui.LocalPalette
import kr.itda.ui.tap
import kr.ocrnote.core.note.*
import kr.ocrnote.data.Element
import kr.ocrnote.ui.*

internal fun Element.withFormatting(value: String, format: Formatting) =
    copy(text = value, formatting = format.encode(), h = format.height(value, w / textScale) * textScale)

@Composable
internal fun formattedText(text: String, format: Formatting, scale: Float): AnnotatedString {
    val assets = LocalContext.current.assets
    val fonts = remember(assets) { mutableMapOf<Face, FontFamily>() }
    fun family(face: Face) = fonts.getOrPut(face) { FontFamily(Font(face.asset, assets)) }
    return remember(text, format, scale, assets) {
        if (format.runs.isEmpty()) return@remember AnnotatedString(text)
        buildAnnotatedString {
            // ParagraphStyle already starts a new line. Retain UTF-16 offsets for the IME.
            text.forEachIndexed { i, c -> append(if (c == '\n' && i < text.lastIndex) '\u200b' else c) }
            addStyle(SpanStyle(fontFamily = family(Face.GOTHIC)), 0, text.length)
            for ((a, b, s) in format.runs) {
                val decorations = listOfNotNull(TextDecoration.Underline.takeIf { s.underline },
                    TextDecoration.LineThrough.takeIf { s.strike })
                addStyle(SpanStyle(
                    fontSize = (s.size * scale).sp,
                    fontFamily = family(s.face),
                    color = s.ink?.let { Color(it) } ?: Color.Unspecified,
                    background = s.highlight?.let { Color(it) } ?: Color.Unspecified,
                    fontWeight = if (s.bold) FontWeight.Bold else FontWeight.Normal,
                    fontStyle = if (s.italic) FontStyle.Italic else FontStyle.Normal,
                    textDecoration = TextDecoration.combine(decorations)
                ), a, b)
            }
            format.paragraphs(text) { a, b, style, height ->
                addStyle(ParagraphStyle(textAlign = listOf(TextAlign.Left, TextAlign.Center, TextAlign.Right)[style.align],
                    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
                    textIndent = if (style.indent == 0) null else (style.indent * INDENT * scale).sp.let { TextIndent(it, it) },
                    lineHeight = (height * scale).sp), a, b)
            }
        }
    }
}

@Composable
internal fun FormatBar(model: NotesModel, request: NotesModel.TextEdit, e: Element) {
    val value = request.value ?: TextFieldValue(e.text, TextRange(e.text.length))
    val a = value.selection.min
    val b = value.selection.max
    if (value.text != e.text) return
    val format = remember(e.formatting, e.text.length) { Formatting.read(e.formatting, e.text.length) }
    val style = request.typing ?: format.at(if (a == b && a > 0 && e.text[a-1] != '\n') a-1 else a)
    var menu by remember(request) { mutableStateOf("") }
    fun save(next: Formatting) = model.edit(e.id) { it.withFormatting(e.text, next) }
    fun apply(paragraph: Boolean = false, change: (Letter) -> Letter) {
        val (start, end) = if (paragraph) paragraphBounds(e.text, a, b) else a to b
        if (start == end || paragraph && request.typing != null) request.typing = change(style)
        if (start < end) save(format.apply(start, end, change))
        menu = ""
    }
    // 손글씨로 쓴 글자를 고치기 쉽게 지우기와 줄바꿈 단추를 둔다.
    fun change(result: TextChange?) {
        if (result == null) return
        val cursor = minOf(a, result.cursor)
        request.value = TextFieldValue(result.text, TextRange(result.cursor))
        model.edit(e.id) {
            it.withFormatting(result.text, Formatting.read(it.formatting, it.text.length)
                .edited(it.text, result.text, cursor, request.typing))
        }
    }
    val p = LocalPalette.current
    val line = paragraphBounds(e.text, a, b).first.let { e.text.substring(it, minOf(it + 16, e.text.length)) }
    @Composable
    fun Gap() = Box(Modifier.padding(horizontal = 4.dp).size(1.dp, 26.dp).background(p.ln))
    // 지금 커서가 있는 글자의 모양이 켜져 보인다
    Row(Modifier.fillMaxWidth().height(50.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        LetterTap("−", "글자 작게", false) { apply { it.copy(size = (it.size - 1).coerceAtLeast(6)) } }
        LetterTap("${style.size}", "글자 크기 ${style.size}", menu == "크기") { menu = "크기" }
        LetterTap("+", "글자 크게", false) { apply { it.copy(size = (it.size + 1).coerceAtMost(144)) } }
        LetterTap(style.face.label, "글꼴 ${style.face.label}", menu == "글꼴", TextStyle(fontSize = 14.sp)) { menu = if (menu == "글꼴") "" else "글꼴" }
        Gap()
        LetterTap("가", "굵게", style.bold, TextStyle(fontWeight = FontWeight.Black)) { apply { it.copy(bold = !style.bold) } }
        LetterTap("가", "기울임", style.italic, TextStyle(fontStyle = FontStyle.Italic)) { apply { it.copy(italic = !style.italic) } }
        LetterTap("가", "밑줄", style.underline, TextStyle(textDecoration = TextDecoration.Underline)) { apply { it.copy(underline = !style.underline) } }
        LetterTap("가", "취소선", style.strike, TextStyle(textDecoration = TextDecoration.LineThrough)) { apply { it.copy(strike = !style.strike) } }
        LetterTap("가", "글자색", menu == "글자색", under = Color(style.ink ?: PaperColors.ink.toArgb())) { menu = if (menu == "글자색") "" else "글자색" }
        LetterTap("가", "형광색", menu == "형광색", TextStyle(background = Color(style.highlight ?: 0xffffe78a.toInt()))) { menu = if (menu == "형광색") "" else "형광색" }
        Gap()
        for (label in listOf("글머리 기호", "번호")) BarTap(if (label == "번호") Glyph.NUMBERS else Glyph.DOTS, label, on = if (label == "번호") Regex("""^\d+\. """).containsMatchIn(line) else line.startsWith("• "), enabled = e.link == null, box = 42.dp) {
            val (text, updated) = listParagraphs(e.text, format, a, b, label == "번호")
            val (start, end) = paragraphBounds(e.text, a, b)
            request.value = TextFieldValue(text, TextRange(start, end + text.length - e.text.length))
            request.typing = null
            model.edit(e.id) { it.withFormatting(text, updated) }
        }
        BarTap(Glyph.OUTDENT, "내어쓰기", enabled = style.indent > 0, box = 42.dp) { apply(true) { it.copy(indent = (it.indent - 1).coerceAtLeast(0)) } }
        BarTap(Glyph.INDENT, "들여쓰기", enabled = style.indent < MAX_INDENT, box = 42.dp) { apply(true) { it.copy(indent = (it.indent + 1).coerceAtMost(MAX_INDENT)) } }
        BarTap(listOf(Glyph.ALIGN_LEFT, Glyph.ALIGN_MID, Glyph.ALIGN_RIGHT)[style.align], "정렬", on = style.align != 0 || menu == "정렬", box = 42.dp) { menu = if (menu == "정렬") "" else "정렬" }
        BarTap(Glyph.SPACING, "줄 간격", on = menu == "줄 간격", box = 42.dp) { menu = if (menu == "줄 간격") "" else "줄 간격" }
        Gap()
        for (label in listOf("상자 배경", "테두리")) { val c = if (label == "테두리") format.border else format.fill
            Box(Modifier.size(42.dp, 48.dp).clip(RoundedCornerShape(14.dp)).background(if (menu == label) p.noteB else Color.Transparent).tap { menu = if (menu == label) "" else label }.semantics { contentDescription = label; selected = c != null }, Alignment.Center) {
                Box(Modifier.size(22.dp).clip(RoundedCornerShape(5.dp)).background(if (label == "테두리") Color.Transparent else c?.let { Color(it) } ?: p.s2).border(if (label == "테두리") 2.5.dp else 1.dp, if (label == "테두리") c?.let { Color(it) } ?: p.ink else p.mut, RoundedCornerShape(5.dp)))
            } }
        Gap()
        BarTap(Glyph.BACKSPACE, "한 글자 지우기", enabled = e.text.isNotEmpty(), box = 42.dp) { change(deleteBackward(e.text, a, b)) }
        BarTap(Glyph.RETURN, "줄바꿈", box = 42.dp) { change(insertLineBreak(e.text, a, b)) }
    }
    if (menu == "크기") {
        var size by remember { mutableStateOf(style.size.toString()) }
        val number = size.toIntOrNull()?.takeIf { it in 6..144 }
        GuardedAlert(onDismissRequest = { menu = "" }, title = { SectionTitle("글자 크기 (6~144 pt)") },
            text = { EditField(size, "크기", true, singleLine = true) { size = it } },
            confirmButton = { SmallAction("적용", number != null) { apply { it.copy(size = number!!) } } },
            dismissButton = { SmallAction("취소") { menu = "" } })
    } else if (menu.isNotEmpty()) {
        Panel {
            when (menu) {
                "글꼴" -> ChoiceRow(Face.entries, style.face, true, { it.label }, true) { face -> apply { it.copy(face = face) } }
                "정렬" -> ChoiceRow(listOf(0,1,2), style.align, true, { listOf("왼쪽","가운데","오른쪽")[it] }, true) {
                    align -> apply(true) { it.copy(align = align) }
                }
                "줄 간격" -> ChoiceRow(listOf(100,120,140,160,180,200), style.spacing, true, { "$it%" }, true) {
                    spacing -> apply(true) { it.copy(spacing = spacing) }
                }
                else -> {
                    var group by remember { mutableStateOf("기본") }
                    fun pick(color: Int?) {
                        when (menu) {
                            "글자색" -> apply { it.copy(ink = color) }
                            "형광색" -> apply { it.copy(highlight = color) }
                            "상자 배경" -> save(format.copy(fill = color))
                            "테두리" -> save(format.copy(border = color))
                        }
                        menu = ""
                    }
                    ChoiceRow(palettes.keys.toList() + "내 색", group, true, { it }, true) { group = it }
                    Colors(model.ink, palettes[group] ?: model.ink.custom, null, ::pick)
                    SmallAction("기본값") { pick(null) }
                }
            }
            SmallAction("닫기") { menu = "" }
        }
    }
}

/** 글자 모양 단추. 켜져 있으면 바탕이 진하다 */
@Composable
private fun LetterTap(text: String, label: String, on: Boolean, style: TextStyle = TextStyle(), under: Color? = null, action: () -> Unit) {
    val p = LocalPalette.current
    Box(Modifier.height(48.dp).widthIn(min = 42.dp).clip(RoundedCornerShape(14.dp)).background(if (on) p.noteB else Color.Transparent).tap(onClick = action).semantics { contentDescription = label; selected = on }.padding(horizontal = 8.dp), Alignment.Center) {
        Text(text, style = TextStyle(color = if (on) p.note else p.ink, fontSize = 17.sp).merge(style), maxLines = 1)
        if (under != null) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp).size(20.dp, 3.dp).background(under))
    }
}
