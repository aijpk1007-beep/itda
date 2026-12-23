package kr.ocrnote.ui.note

import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import kr.ocrnote.core.note.InkPoint
import kr.ocrnote.core.note.InkPoints
import kr.ocrnote.data.Stroke
import kr.ocrnote.outlines
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.scale
import kr.ocrnote.core.note.LineStyle
import kr.ocrnote.core.note.Nib
import kr.ocrnote.core.note.PenButtonMode
import kr.ocrnote.core.note.MarkerMode

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import kr.ocrnote.core.note.moveBlock
import kr.ocrnote.data.InkTool
import kr.ocrnote.data.Layer
import kr.ocrnote.data.Sheet
import kr.ocrnote.ui.*
import kotlin.math.roundToInt

@Composable
internal fun Sample(brush: Brush) {
    val ink = Color(brush.color)
    val paper = if (ink.luminance() > .4f) PaperColors.ink else PaperColors.sheet
    Box(Modifier.size(34.dp)
        .background(paper, MaterialTheme.shapes.small), contentAlignment = Alignment.Center) {
        Box(Modifier.width(27.dp).height(brush.width.dp).background(ink, CircleShape))
    }
}

@Composable
internal fun Colors(settings: InkSettings, colors: List<Int>, selected: Int? = settings.brush.color,
    choose: (Int) -> Unit = { settings.applyBrush(settings.brush.copy(color = it)) }) {
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        colors.forEach { color ->
            val name = listOf("먹색", "파랑", "빨강", "초록", "보라", "주황", "분홍", "노랑").getOrNull(PaperColors.palette.indexOf(color))
                ?: listOf("살구", "연두", "하늘", "연노랑", "연보라", "모래").getOrNull(PaperColors.tape.indexOf(color)) ?: "사용자 색"
            SampleChoice(name, color == selected, { choose(color) }) {
                Box(Modifier.size(24.dp).background(Color(color), CircleShape)
                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LayerPanel(sheet: Sheet, model: NotesModel, input: PanelInput, close: () -> Unit) {
    val layers = sheet.layers
    val current = sheet.layer
    var rename by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf(false) }
    if (rename) NameDialog("층 이름 바꾸기", current.name, { rename = false }) { name ->
        if (name.isNotBlank()) model.layers(sheet.copy(layers = layers.map {
            if (it == current) it.copy(name = name) else it
        }))
    }
    if (delete) ConfirmDelete("이 층과 내용을 삭제할까요?", { delete = false }) {
        delete = false
        model.layers(sheet.removeLayer(current.id, merge = false))
    }
    ModalBottomSheet(onDismissRequest = close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        val guard = popupGuard(close, input.takeUnless { model.ink.finger }, sheet = true)
        Column(Modifier.fillMaxWidth().then(guard).padding(horizontal = 16.dp).padding(bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { SectionTitle("${sheet.page.position + 1}쪽의 층") }
                IconAction(Icons.Default.Add, "층 추가") {
                    val next = Layer(pageId = sheet.page.id, position = layers.size, name = "층 ${layers.size + 1}")
                    model.layers(sheet.copy(layers = layers + next, activeId = next.id))
                }
                IconAction(Icons.Default.Close, "층 닫기", action = close)
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                for (layer in layers.asReversed()) {
                    val selected = layer.id == current.id
                    val i = layer.position
                    Row(Modifier.fillMaxWidth().background(if (selected) MaterialTheme.colorScheme.primaryContainer
                        else Color.Transparent, MaterialTheme.shapes.small), verticalAlignment = Alignment.CenterVertically) {
                        IconAction(if (layer.visible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                            layer.name + if (layer.visible) " 숨기기" else " 보이기") {
                            model.layers(sheet.copy(layers = layers.map { if (it == layer) it.copy(visible = !it.visible) else it }))
                        }
                        Column(Modifier.weight(1f).clickable { model.layers(sheet.copy(activeId = layer.id)) }
                            .padding(vertical = 12.dp)) {
                            SectionTitle(layer.name, 1)
                            if (selected) Muted(if (layer.visible) "현재 층" else "현재 층 · 숨김")
                            else if (!layer.visible) Muted("숨김")
                        }
                        IconAction(Icons.Default.ArrowUpward, "${layer.name} 위로", i < layers.lastIndex) {
                            model.layers(sheet.reindex(layers.moveBlock(i, 1)))
                        }
                        IconAction(Icons.Default.ArrowDownward, "${layer.name} 아래로", i > 0) {
                            model.layers(sheet.reindex(layers.moveBlock(i, -1)))
                        }
                    }
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                SmallAction("이름 바꾸기") { rename = true }
                SmallAction("아래 층과 합치기", current.position > 0) {
                    model.layers(sheet.removeLayer(current.id, merge = true))
                }
                SmallAction("삭제", layers.size > 1) { delete = true }
            }
        }
    }
}

@Composable
internal fun StyleChoices(settings: InkSettings) {
    ChoiceRow(LineStyle.entries, settings.brush.style, true, {
        when (it) {
            LineStyle.SOLID -> "실선"
            LineStyle.DOT -> "점선"
            LineStyle.DASH -> "파선"
            LineStyle.WAVE -> "물결"
            LineStyle.DOUBLE -> "이중선"
        }
    }, compact = true) { settings.applyBrush(settings.brush.copy(style = it)) }
}

