package kr.ocrnote.ui.note

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.sp
import kr.itda.ui.T
import kr.itda.ui.tap
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kr.itda.ui.Segments
import kr.ocrnote.core.note.*
import kr.ocrnote.core.note.encodeArea
import kr.ocrnote.data.InkTool
import kr.ocrnote.data.Element
import kr.ocrnote.data.BlockType
import kr.ocrnote.data.Sheet
import kr.ocrnote.data.with
import kr.ocrnote.data.tilt
import androidx.compose.runtime.getValue
import kr.ocrnote.ui.*

internal fun ShapeKind.label() = when (this) {
    ShapeKind.LINE -> "직선"; ShapeKind.ARROW -> "화살표"; ShapeKind.RECTANGLE -> "사각형"
    ShapeKind.OVAL -> "타원"; ShapeKind.TRIANGLE -> "삼각형"; ShapeKind.STAR -> "별"
    ShapeKind.POLYGON -> "정다각형"; ShapeKind.ROUND -> "둥근 사각형"; ShapeKind.HEART -> "하트"
    ShapeKind.BUBBLE -> "말풍선"; ShapeKind.CLOUD -> "구름"; ShapeKind.CYLINDER -> "원기둥"
    ShapeKind.CUBE -> "정육면체"; ShapeKind.GRID -> "격자"; ShapeKind.CHECK -> "체크"; ShapeKind.CROSS -> "X 표시"
    ShapeKind.WAVE -> "물결선"; ShapeKind.ARC -> "호"; ShapeKind.DOTTED -> "점선"
    ShapeKind.ARROW_CURVE -> "굽은 화살표"; ShapeKind.ARROW_WAVE -> "물결 화살표"; ShapeKind.ARROW_ELBOW -> "꺾인 화살표"
    ShapeKind.AXES2 -> "좌표축 2축"; ShapeKind.AXES3 -> "좌표축 3축"; ShapeKind.ANGLE -> "각도 표시"
    ShapeKind.BRACE -> "중괄호"; ShapeKind.SQUARE -> "정사각형"; ShapeKind.PILL -> "알약"
    ShapeKind.TRAPEZOID -> "사다리꼴"; ShapeKind.PARALLELOGRAM -> "평행사변형"; ShapeKind.DIAMOND -> "마름모"
    ShapeKind.PENTAGON -> "정오각형"; ShapeKind.HEXAGON -> "정육각형"; ShapeKind.OCTAGON -> "정팔각형"
    ShapeKind.RIGHT_TRIANGLE -> "직각삼각형"; ShapeKind.SCALENE -> "일반 삼각형"; ShapeKind.BOX -> "직육면체"
    ShapeKind.CONE -> "원뿔"; ShapeKind.PYRAMID3 -> "삼각뿔"; ShapeKind.PYRAMID4 -> "사각뿔"
    ShapeKind.PRISM -> "각기둥"; ShapeKind.SPHERE -> "구"; ShapeKind.HEMISPHERE -> "반구"; ShapeKind.FRUSTUM -> "원뿔대"
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun ShapeChoice(settings: InkSettings, kind: ShapeKind, tint: androidx.compose.ui.graphics.Color, picked: () -> Unit = {}) {
    val icon = remember(kind) {
        Path().apply {
            shapePoints(kind, InkPoint(2f, 2f), InkPoint(22f, 22f)).contours().forEach { path ->
                moveTo(path.first().x, path.first().y)
                for (i in 1 until path.size) lineTo(path[i].x, path[i].y)
            }
        }
    }
    val favorite = kind in settings.favoriteShapes
    SampleChoice(kind.label() + if (favorite) " (즐겨찾기)" else "", settings.shape == kind, {
        settings.shape = kind
        settings.vertices = 5
        picked()
    }, edit = { settings.toggleFavorite(kind) }) {
        Canvas(Modifier.size(24.dp)) {
            scale(density, pivot = androidx.compose.ui.geometry.Offset.Zero) {
                drawPath(icon, tint, style = Stroke(width = 1.7f))
            }
        }
    }
}

@Composable
internal fun ShapeTools(settings: InkSettings) {
    Column(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 4.dp)) {
            val tint = MaterialTheme.colorScheme.onSurface
            val favorites = settings.favoriteShapes
            Muted("즐겨찾기 · 도형을 길게 누르면 넣고 뺍니다", lines = 1)
            if (favorites.isEmpty()) Muted("아직 없습니다")
            else FlowRow(maxItemsInEachRow = 8) { favorites.forEach { ShapeChoice(settings, it, tint) } }
            ShapeGroup.entries.forEach { group ->
                Muted(group.label)
                FlowRow(maxItemsInEachRow = 8) { group.kinds.forEach { ShapeChoice(settings, it, tint) } }
            }
            if (settings.shape == ShapeKind.STAR || settings.shape == ShapeKind.POLYGON) {
                val star = settings.shape == ShapeKind.STAR
                val range = if (star) 4..12 else 3..8
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ToolIcon(Icons.Default.Remove, "꼭짓점 줄이기", settings.vertices > range.first) { settings.vertices-- }
                    Muted(if (star) "별 ${settings.vertices}개 꼭짓점" else "정${settings.vertices}각형")
                    ToolIcon(Icons.Default.Add, "꼭짓점 늘리기", settings.vertices < range.last) { settings.vertices++ }
                }
            }
            if (settings.shape == ShapeKind.RECTANGLE || settings.shape == ShapeKind.OVAL || settings.shape == ShapeKind.SQUARE) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(settings.fixed, { settings.fixed = it })
                    Muted(if (settings.shape == ShapeKind.OVAL) "비율 고정 · 정원" else "비율 고정 · 정사각형")
                }
            }
            StyleChoices(settings)
        }
    }
}

internal enum class SelectionOption { COLOR, WIDTH, LAYER, TIDY, TURN }

@Composable
internal fun SelectionTools(model: NotesModel, modifier: Modifier) {
    val outside = LocalOutside.current; val context = androidx.compose.ui.platform.LocalContext.current
    val copied = copiedPicture() && model.board == null
    val selection = model.picked
    val sheet = model.selectionSheet()
    val items = selection?.items
    val ink = items?.strokes.orEmpty()
    var option by model.ink::selectionOption
    // 넓은 화면에서는 한 줄에 놓아 종이를 덜 가린다
    val wide = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 720
    val loosely = @Composable { Toggle("일부만 걸린 것도 고르기", if (model.ink.lassoBox) "모서리에서 모서리로 끌어요. 지금 층에서만 골라요" else "둘러서 골라요. 지금 층에서만 골라요", model.ink.lassoLoose) { model.ink.useLasso(loose = it) } }
    LaunchedEffect(selection?.pageId) { option = null }
    // 묻지 않고 지우고 되돌리기를 보인다. 그림 하나를 지울 때와 같다
    fun throwAway() { model.replaceSelection(Picked()); outside?.say?.invoke("지웠어요", null) { model.replay(true) } }
    fun toggle(value: SelectionOption) { option = if (option == value) null else value }
    var more by remember { mutableStateOf(false) }
    var linking by remember { mutableStateOf(false) }
    if (linking && sheet != null && items != null) ShortcutDialog(model, sheet, items.bounds) { linking = false }
    val written = ink.any { it.tool == InkTool.PEN && it.points.figure == null }
    var reading by remember { mutableStateOf(false) }
    if (reading && sheet != null && items != null) ToTextDialog(model, sheet, items) { reading = false }
    Panel(modifier) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (items != null && sheet != null) {
                    SelectionAction(kr.itda.ui.Glyph.COLOR, "색", ink.isNotEmpty()) { toggle(SelectionOption.COLOR) }
                    SelectionAction(kr.itda.ui.Glyph.WEIGHT, "굵기", ink.any { it.tool != InkTool.TAPE }) { toggle(SelectionOption.WIDTH) }
                    SelectionAction(kr.itda.ui.Glyph.COPY, "복사") { model.copyPicked(false) }
                    SelectionAction(kr.itda.ui.Glyph.CUT, "잘라내기") { model.copyPicked(true) }
                    outside?.let { o -> SelectionAction(kr.itda.ui.Glyph.TIE, "잇기") {
                        val doc = model.document ?: return@SelectionAction; val b = items.bounds
                        val book = sheet.page.pdfId != null
                        o.tie(listOf(Material(doc.note.id, sheet.page.id, sheet.page.position, doc.note.displayTitle, book, listOf(b).encodeArea())), null)
                    } }
                    outside?.board?.invoke()?.let { put -> SelectionAction(kr.itda.ui.Glyph.BRANCH, "판에") {
                        val doc = model.document ?: return@SelectionAction
                        put(Material(doc.note.id, sheet.page.id, sheet.page.position, doc.note.displayTitle, sheet.page.pdfId != null, listOf(items.bounds).encodeArea()), "")
                    } }
                    SelectionAction(kr.itda.ui.Glyph.CLIP, "발췌") { model.startExcerpt(sheet.page.id, items) }
                    SelectionAction(kr.itda.ui.Glyph.TRASH, "지우기") { throwAway() }
                    SelectionAction(kr.itda.ui.Glyph.MORE, "더보기") { more = true }
                    Box {
                        GuardedMenu(more, { more = false }) {
                            DropdownMenuItem({ Text("글자로 바꾸기") }, { more = false; reading = true }, enabled = written)
                            DropdownMenuItem({ Text("글씨 정리") }, { more = false; option = SelectionOption.TIDY }, enabled = written)
                            DropdownMenuItem({ Text("돌리기와 뒤집기") }, { more = false; option = SelectionOption.TURN }, enabled = items.turns)
                            if (model.board == null) DropdownMenuItem({ Text("그림 복사") }, { more = false; model.copyPicture(listOf(sheet.cut(items.bounds))) { ok -> outside?.say?.invoke(if (ok) PictureClip.DONE else PictureClip.FAIL, null, null) } })
                            DropdownMenuItem({ Text("붙여넣기") }, {
                                more = false
                                model.pasteLatest(context)
                            }, enabled = model.clipboard != null || copied)
                            DropdownMenuItem({ Text("다른 층으로 옮기기") }, {
                                more = false
                                toggle(SelectionOption.LAYER)
                            }, enabled = sheet.layers.size > 1)
                            DropdownMenuItem({ Text("바로가기 만들기") }, {
                                more = false
                                linking = true
                            }, enabled = (model.document?.sheets?.size ?: 0) > 1)
                            DropdownMenuItem({ Text("올가미 닫기") }, {
                                more = false
                                model.clearSelection()
                                model.ink.exitSpecial()
                            })
                        }
                    }
                } else {
                    Segments(listOf(false to "자유롭게", true to "네모로"), model.ink.lassoBox, (if (wide) Modifier.width(210.dp) else Modifier.weight(1f)).padding(start = 4.dp), fill = true) { model.ink.useLasso(box = it) }
                    if (wide) Box(Modifier.width(330.dp).padding(horizontal = 10.dp)) { loosely() }
                    if (!wide) { val on = model.ink.lassoLoose; val p = kr.itda.ui.LocalPalette.current
                        Box(Modifier.padding(start = 6.dp).height(44.dp).clip(RoundedCornerShape(12.dp)).background(if (on) p.noteB else Color.Transparent).border(1.dp, if (on) p.note else p.ln, RoundedCornerShape(12.dp)).tap { model.ink.useLasso(loose = !on) }.semantics { contentDescription = "일부만 걸린 것도 고르기"; selected = on }.padding(horizontal = 10.dp), Alignment.Center) { T("걸친 것도", 13.sp, color = if (on) p.note else p.mut, lines = 1) } }
                    SmallAction("붙여넣기", model.clipboard != null || copied) { model.pasteLatest(context) }
                    ToolIcon(Icons.Default.Close, "올가미 닫기") {
                        model.clearSelection()
                        model.ink.exitSpecial()
                    }
                }
            }
            if (items != null && sheet != null) when (option) {
                SelectionOption.COLOR -> {
                    // 가리개와 펜은 쓰는 색이 다르므로 따로 고른다
                    val (tapes, lines) = ink.partition { it.tool == InkTool.TAPE }
                    Column {
                        for (group in listOf(lines, tapes)) if (group.isNotEmpty()) Colors(model.ink, if (group === tapes) PaperColors.tape else PaperColors.palette, group.map { it.color or (255 shl 24) }.distinct().singleOrNull()) { color ->
                            val ids = group.mapTo(hashSetOf()) { it.id }
                            model.replaceSelection(items.copy(strokes = ink.map { if (it.id !in ids) it else if (it.tool == InkTool.HIGHLIGHTER) it.copy(color = (color and 0xffffff) or (it.color and (255 shl 24))) else it.copy(color = color) }))
                        }
                    }
                }
                SelectionOption.WIDTH -> Row(Modifier.horizontalScroll(rememberScrollState())) {
                    repeat(5) { size ->
                        SmallAction("${size + 1}단계") {
                            model.replaceSelection(items.copy(strokes = ink.map {
                                val tool = if (it.tool == InkTool.HIGHLIGHTER) it.tool else InkTool.PEN
                                if (it.tool == InkTool.TAPE) it else it.copy(width = Brush(tool = tool, size = size).width)
                            }))
                        }
                    }
                }
                SelectionOption.TIDY -> Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    for (even in listOf(false, true)) SmallAction(if (even) "크기도 고르게" else "줄만 맞추기", written) { if (!model.tidy(sheet, items, even)) model.say("이미 고르거나, 줄로 볼 글씨가 없어요.") }
                }
                SelectionOption.LAYER -> Row(Modifier.horizontalScroll(rememberScrollState())) {
                    for (layer in sheet.layers.filter { it.id != sheet.activeId }) {
                        SmallAction(layer.name + if (layer.visible) "" else " (숨김)") {
                            model.replaceSelection(items.transfer(sheet, layer.id, false), layer.id)
                        }
                    }
                }
                SelectionOption.TURN -> TurnRow { kr.itda.ui.SpinBar(null, items.ids, Modifier.widthIn(max = 360.dp).padding(horizontal = 8.dp), { model.spin(sheet, items, it) }, if (!items.turns) null else { a, done -> model.twist(sheet, items, a, done) }) }
                null -> Unit
            }
        }
    }
}
@Composable
private fun TurnRow(body: @Composable () -> Unit) = Box(Modifier.fillMaxWidth(), Alignment.Center) { body() }

@Composable
internal fun ElementTools(model: NotesModel, sheet: Sheet, e: Element, modifier: Modifier) {
    val outside = LocalOutside.current
    var layers by remember { mutableStateOf(false) }
    var turning by remember(e.id) { mutableStateOf(false) }
    val text = e.type == BlockType.TEXT
    var more by remember { mutableStateOf(false) }
    Panel(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (text) {
                SelectionAction(kr.itda.ui.Glyph.PEN, "글 수정") { model.editing = NotesModel.TextEdit(e.id) }
                SelectionAction(kr.itda.ui.Glyph.CUT, "잘라내기") { model.replaceElement(sheet.page.id, e, null, cut = true) }
            } else {
                SelectionAction(kr.itda.ui.Glyph.CROP, "자르기") { model.pictureAction(e, false) }
                SelectionAction(kr.itda.ui.Glyph.TURN_RIGHT, "돌리기") { turning = !turning }
                val own by androidx.compose.runtime.produceState<Float?>(null, e.imagePath) { value = e.imagePath?.let { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { kr.ocrnote.data.imageRatio(model.store.image(it)) } } }
                own?.let { r -> if (kotlin.math.abs(e.w / e.h / r - 1) > .03f) SelectionAction(kr.itda.ui.Glyph.RATIO, "원래 비율로") { model.replaceElement(sheet.page.id, e, e.with(e.tilt.natural(r))) } }
                SelectionAction(kr.itda.ui.Glyph.READ, "글자 인식") { model.pictureAction(e, true) }
            }
            SelectionAction(kr.itda.ui.Glyph.COPY, "복사") { model.duplicate(e.id) }
            SelectionAction(kr.itda.ui.Glyph.TRASH, "지우기") { model.replaceElement(sheet.page.id, e, null); outside?.say?.invoke("지웠어요", null) { model.replay(true) } }
            SelectionAction(kr.itda.ui.Glyph.MORE, "더보기") { more = true }
            Box {
                GuardedMenu(more, { more = false }) {
                    DropdownMenuItem({ Text("그림 복사") }, { more = false; model.copyPicture(listOf(sheet.cut(Picked(elements = listOf(e)).bounds))) { ok -> outside?.say?.invoke(if (ok) PictureClip.DONE else PictureClip.FAIL, null, null) } })
                    val c = androidx.compose.ui.platform.LocalContext.current; val seen by androidx.compose.runtime.produceState<Long?>(null, e.imagePath) { value = e.imagePath?.let { kr.ocrnote.ui.photo.galleryId(c, model.origins.of(it)) } }
                    seen?.let { id -> DropdownMenuItem({ Text("갤러리에서 보기") }, { more = false; kr.ocrnote.ui.photo.openGallery(c, id) }) }
                    DropdownMenuItem({ Text("발췌") }, {
                        more = false
                        model.startExcerpt(sheet.page.id, Picked(elements = listOf(e)))
                    })
                    DropdownMenuItem({ Text("앞으로") }, { more = false; model.edit(e.id) { it.copy(z = Int.MAX_VALUE) } })
                    DropdownMenuItem({ Text("뒤로") }, { more = false; model.edit(e.id) { it.copy(z = -1) } })
                    DropdownMenuItem({ Text("다른 층으로 옮기기") }, {
                        more = false
                        layers = !layers
                    }, enabled = sheet.layers.size > 1)
                }
            }
        }
        if (turning && !text) TurnRow { val items = Picked(elements = listOf(e)); kr.itda.ui.SpinBar(e.angle, e.id, Modifier.widthIn(max = 360.dp).padding(horizontal = 8.dp), { model.spin(sheet, items, it) }) { a, done -> model.twist(sheet, items, a, done) } }
        if (layers) Row(Modifier.horizontalScroll(rememberScrollState())) {
            for (layer in sheet.layers.filter { it.id != e.layerId }) {
                SmallAction(layer.name + if (layer.visible) "" else " (숨김)") {
                    model.replaceElement(sheet.page.id, e, e.copy(layerId = layer.id, z = sheet.nextZ(layer.id)))
                }
            }
        }
    }
}

@Composable
internal fun ShapeMenu(model: NotesModel, sheet: Sheet, modifier: Modifier) {
    val settings = model.ink
    val line = sheet.strokes.find { it.id == settings.shapeId && it.layerId == sheet.activeId } ?: return
    val points = line.points.editable()
    val figure = points.figure ?: return
    var option by remember(line.id) { mutableStateOf("") }
    fun replace(next: kr.ocrnote.data.Stroke) {
        if (next != line) model.commitInk(sheet.page.id,sheet.activeId,listOf(line),listOf(next))
    }
    fun fill(argb: Int) = replace(line.copy(points = points.copy(figure = figure.copy(fill = argb))))
    var more by remember(line.id) { mutableStateOf(false) }
    fun toggle(label: String) { option = if (option == label) "" else label }
    Panel(modifier) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SelectionAction(kr.itda.ui.Glyph.COLOR, "선 색") { toggle("선 색") }
                if (points.closedShape) SelectionAction(kr.itda.ui.Glyph.FILL, "채우기") { toggle("채우기") }
                if (figure.kind == ShapeKind.ARROW) SelectionAction(kr.itda.ui.Glyph.GO, "화살촉") { toggle("화살촉") }
                SelectionAction(kr.itda.ui.Glyph.WEIGHT, "굵기") { toggle("선 굵기") }
                SelectionAction(kr.itda.ui.Glyph.DASHES, "선 모양") { toggle("선 모양") }
                SelectionAction(kr.itda.ui.Glyph.COPY, "복제") {
                    val shift = inkBounds(points.samples).paste(sheet.page.width,sheet.page.height)
                    val copy = line.copy(id = java.util.UUID.randomUUID().toString(),z = sheet.nextZ(),points = shift.apply(points))
                    model.commitInk(sheet.page.id,sheet.activeId,emptyList(),listOf(copy))
                    settings.shapeId = copy.id
                }
                SelectionAction(kr.itda.ui.Glyph.TRASH, "지우기") {
                    model.commitInk(sheet.page.id,sheet.activeId,listOf(line),emptyList())
                    model.clearSelection()
                }
                SelectionAction(kr.itda.ui.Glyph.MORE, "더보기") { more = true }
                Box {
                    GuardedMenu(more, { more = false }) {
                        DropdownMenuItem({ Text("앞으로") }, {
                            more = false
                            replace(line.copy(z = sheet.nextZ()))
                        })
                        DropdownMenuItem({ Text("뒤로") }, {
                            more = false
                            val back = minOf(sheet.strokes.minOf { it.z }, sheet.elements.minOfOrNull { it.z } ?: 0)
                            replace(line.copy(z = back - 1))
                        })
                        DropdownMenuItem({ Text("도형 메뉴 닫기") }, {
                            more = false
                            settings.shapeMenu = false
                        })
                    }
                }
            }
            when (option) {
                "선 색" -> Colors(settings, PaperColors.palette, line.color) { replace(line.copy(color = it)) }
                "채우기" -> {
                    val rgb = (figure.fill.takeUnless { it == 0 } ?: line.color) and 0xffffff
                    ChoiceRow(listOf(0,255,105),figure.fill ushr 24,true,
                        { when (it) { 0 -> "없음"; 255 -> "단색"; else -> "반투명" } },compact = true) {
                        fill(if (it == 0) 0 else (it shl 24) or rgb)
                    }
                    Colors(settings,PaperColors.palette,figure.fill.takeUnless { it == 0 }?.or(0xff000000.toInt())) {
                        fill(if (figure.fill ushr 24 == 105) (it and 0xffffff) or (105 shl 24) else it)
                    }
                }
                "화살촉" -> ChoiceRow(ArrowHead.entries,figure.head,true,
                    { listOf("없음","삼각","열린 삼각","원","양쪽")[it.ordinal] }, compact = true) {
                    replace(line.copy(points = points.changeHead(it)))
                }
                "선 모양" -> ChoiceRow(LineStyle.entries,points.style,true,
                    { listOf("실선","점선","파선","물결","이중선")[it.ordinal] },compact = true) {
                    replace(line.copy(points = points.copy(style = it)))
                }
                "선 굵기" -> Row(Modifier.horizontalScroll(rememberScrollState())) {
                    repeat(7) { size ->
                        SmallAction("${size+1}단계") { replace(line.copy(width = Brush(size = size).width)) }
                    }
                }
            }
        }
    }
}
