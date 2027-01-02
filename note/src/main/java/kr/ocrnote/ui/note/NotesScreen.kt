package kr.ocrnote.ui.note

import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.text.BasicTextField
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import kr.itda.ui.LinkWindow
import kr.itda.ui.LocalPalette
import kr.itda.ui.linkArea
import kr.itda.ui.linkTaps
import kr.itda.ui.rememberLinkTap
import kr.itda.ui.withLinks
import kr.ocrnote.Recorder
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.ui.layout.layout
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.*
import kr.ocrnote.core.note.*
import kr.ocrnote.data.Element
import kotlin.math.roundToInt
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kr.ocrnote.data.*
import kr.ocrnote.ui.*
import kr.ocrnote.ui.scan.ScanScreen
import java.io.File

@Composable
fun NotesScreen(model: NotesModel = viewModel(), startReview: Boolean = false) {
    var scanning by rememberSaveable { mutableStateOf(false) }
    if (scanning) {
        ScanScreen(onClose = { scanning = false })
        return
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { model.flush() }
    val config = androidx.compose.ui.platform.LocalConfiguration.current
    model.wideScreen = config.smallestScreenWidthDp >= 600 &&
        config.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    SendSheet(model.export, model)
    ImportDialog(model)
    model.excerptTarget?.let {
        TagPicker(model, "발췌 태그", emptySet(), model::cancelExcerpt) { model.makeExcerpt(it.toList()) }
    }
    val doc = model.document
    val pane = LocalPane.current; val outside = LocalOutside.current
    BackHandler(enabled = pane == null && (doc != null || model.busy)) { if (outside != null) outside.leave() else model.close() }
    if (doc != null && model.ink.hideBars) HideSystemBars(true, model.ink.hideStatus)
    Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
        model.error?.let { Muted(it) }
        // Viewer 옆에서는 공책만 보인다
        if (pane != null && (doc == null || doc.sheets.any { it.page.pdfId != null })) PaneEmpty(pane, model.busy)
        else if (doc == null) NoteList(model, startReview) { scanning = true }
        else StudyEditor(doc, model)
    }
}

private val photos = object : android.util.LruCache<String, android.graphics.Bitmap>(48 shl 20) {
    override fun sizeOf(key: String, value: android.graphics.Bitmap) = value.byteCount
}

/** 앱 안의 사진을 [limit] 언저리로 줄여 읽는다 */
internal suspend fun photoBitmap(file: File, limit: Int, linkedPng: Boolean = false): android.graphics.Bitmap? =
    withContext(Dispatchers.IO) {
        try {
            if (!linkedPng && Build.VERSION.SDK_INT >= 28) {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
                    decoder.setTargetSampleSize((maxOf(info.size.width, info.size.height) / limit).coerceAtLeast(1))
                }
            } else {
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.path, options)
                options.inJustDecodeBounds = false
                while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize.coerceAtLeast(1) > (if (limit == 1600) 2048 else limit)) {
                    options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
                }
                BitmapFactory.decodeFile(file.path, options)
            }
        } catch (_: Exception) {
            null
        }
    }

@Composable
internal fun Photo(file: File, limit: Int = 1600, linkedPng: Boolean = false) {
    // 넘겼다가 돌아온 쪽의 사진이 비었다가 나타나지 않게 최근 것을 지닌다
    val key = remember(file, limit) { "${file.path}|${file.lastModified()}|$limit" }
    val bitmap by produceState(photos.get(key), key) { if (value == null || photos.get(key) !== value) value = photos.get(key) ?: photoBitmap(file, limit, linkedPng)?.also { photos.put(key, it) }
        // 다른 기기에서 글이 먼저 오고 그림이 뒤에 올 수 있다. 오면 바로 보인다
        if (value == null && !file.exists()) { while (!file.exists()) kotlinx.coroutines.delay(3000); value = photoBitmap(file, limit, linkedPng)?.also { photos.put(key, it) } }
    }
    val photo = bitmap
    LocalLoads.current?.let { l -> remember(l, file) { l.wait(file) }; LaunchedEffect(l, photo != null) { if (photo != null) l.done(file) } }
    if (photo == null) Muted("사진 미리보기 없음")
    else Image(
        photo.asImageBitmap(), "사진",
        Modifier.fillMaxSize(),
        // 옆으로만 늘린 그림도 칸을 채운다
        contentScale = ContentScale.FillBounds,
    )
}

/** 보는 쪽. 쪽이 줄거나 노트가 바뀌는 사이에도 있는 쪽을 준다 */
internal fun Document.at(i: Int) = sheets[i.coerceIn(sheets.indices)]

/** 커서의 자리(쪽 좌표) */
data class Caret(val pageId: String, val x: Float, val top: Float, val bottom: Float, val at: Int)

/** 옆 패널을 접기 전의 너비를 기억한다 */
private class Stay(var room: androidx.compose.ui.unit.Dp, var width: androidx.compose.ui.unit.Dp, var zoom: Float, var whole: Boolean) { var hold: androidx.compose.ui.unit.Dp? = null }

internal enum class PageView(val label: String) { SINGLE("한 쪽"), DOUBLE("두 쪽"), CONTINUOUS("세로 이어보기") }

@Composable
internal fun Pages(doc: Document, model: NotesModel, shield: @Composable BoxScope.() -> Unit) {
    // 옆에 편 좁은 칸에서는 두 쪽을 나란히 놓지 않는다. 고른 보기는 그대로 남는다
    val mode = model.pageView.let { if (it == PageView.DOUBLE && LocalPane.current != null) PageView.CONTINUOUS else it }
    key(mode) { PageRows(doc, model, mode, shield) }
}

@Composable
private fun PageRows(doc: Document, model: NotesModel, mode: PageView, shield: @Composable BoxScope.() -> Unit) {
    val columns = if (mode == PageView.DOUBLE) 2 else 1
    val id = doc.note.id
    val prefs = model.views
    // A split layout can recreate both panes before the old panes are disposed.
    // Use the live page in that case, applying saved offsets only to their own page.
    val restoreOffset = remember {
        model.scrollTo == null && doc.at(model.current).page.id == prefs.getString("$id.page", null)
    }
    val list = androidx.compose.foundation.lazy.rememberLazyListState(
        model.current / columns, if (restoreOffset) prefs.getInt("$id.y", 0) else 0)
    val horizontal = rememberScrollState(if (restoreOffset) prefs.getInt("$id.x", 0) else 0)
    val zoom by rememberUpdatedState(model.zoom)
    val whole by rememberUpdatedState(model.wholePage)
    val sheets by rememberUpdatedState(doc.sheets)
    fun saveView() {
        val first = list.firstVisibleItemIndex * columns
        val active = model.current.takeIf { it in first until first + columns } ?: first
        val page = sheets.getOrNull(active)?.page ?: return
        // 다른 기기에서도 보던 쪽을 따라오게 쪽이 바뀐 때를 적는다
        if (page.id != prefs.getString("$id.page", null)) prefs.edit().putLong("$id.opened", System.currentTimeMillis()).apply()
        prefs.edit().putString("$id.view", model.pageView.name).putString("$id.page", page.id).putInt("$id.y", list.firstVisibleItemScrollOffset)
            .putInt("$id.x", horizontal.value).putFloat("$id.zoom", zoom).putBoolean("$id.whole", whole).apply()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { saveView() }
    DisposableEffect(id) { onDispose { saveView() } }
    val fit = remember { mutableFloatStateOf(1f) }
    val pull = rememberPullPage()
    val growing = !model.busy && doc.growable() && columns == 1
    SideEffect { pull.on = growing && !model.pinned; pull.atEnd = { !list.canScrollForward }; pull.add = { far ->
        val row = list.firstVisibleItemIndex; val y = list.firstVisibleItemScrollOffset
        if (mode != PageView.CONTINUOUS && model.wholePage) model.addPage()
        // 종이가 올라가 있던 자리 그대로 두고 아래에 새 쪽을 붙인다
        else { model.addPage(stay = true); list.requestScrollToItem(row, y + far.toInt()) }
    } }
    LaunchedEffect(model.scrollTo) {
        model.scrollTo?.let {
            // 한 쪽씩 넘긴 것이 아니면 돌아갈 자리를 남긴다. 방금 만든 쪽으로 가는 것은 넘긴 것으로 친다
            if (kotlin.math.abs(it - model.current) > 1 && it in sheets.indices) model.cameFrom = model.current
            fun row(i: Int) = list.layoutInfo.visibleItemsInfo.firstOrNull { x -> x.index == i / columns }
            val back = model.stepping; model.stepping = false
            // 단추로 떠나는 줄의 높이를 적어 둔다. 두 쪽이면 나란한 쪽도 같은 높이다
            if (back) row(model.current)?.let { x -> for (i in x.index * columns until (x.index + 1) * columns) sheets.getOrNull(i)?.let { s -> model.spots[s.page.id] = -x.offset.toFloat() / x.size.coerceAtLeast(1) } }
            list.scrollToItem(it / columns)
            if (back) model.spots[sheets.getOrNull(it)?.page?.id]?.let { at -> row(it)?.let { x -> list.scrollToItem(x.index, (at * x.size).roundToInt()) } }
            if (columns == 2 && it in sheets.indices) model.current = it
        }
        model.scrollTo = null
    }
    LaunchedEffect(list) {
        snapshotFlow {
            val info = list.layoutInfo
            info.visibleItemsInfo.maxByOrNull {
                minOf(it.offset + it.size, info.viewportEndOffset) - maxOf(it.offset, info.viewportStartOffset)
            }?.index
        }.collect { row ->
            // 자리를 잡는 사이에 다른 노트로 바뀌었으면, 앞 노트의 쪽 번호를 새 노트에 쓰지 않는다
            val now = model.document?.takeIf { it.note.id == id } ?: return@collect
            if (row != null && row * columns in now.sheets.indices && model.current / columns != row)
                model.current = row * columns
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainer).pulls(pull)
        .pointerInput(Unit) {
            val taps = TwoFingerTaps()
            awaitEachGesture {
                val first = awaitFirstDown(false, PointerEventPass.Initial)
                val starts = mutableMapOf(first.id to first.position)
                var fingers = 1
                var moved = first.isPen()
                var last = first.uptimeMillis
                var center = first.position
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    // 손가락을 떼기 전에 이미 소비된 up은 Android의 취소(손바닥 무시 등)다.
                    for (change in event.changes) {
                        val start = starts.getOrPut(change.id) { change.position }
                        if (change.isPen() || (change.changedToUpIgnoreConsumed() && change.isConsumed) ||
                            (change.position - start).getDistance() > viewConfiguration.touchSlop) moved = true
                    }
                    val down = event.changes.count { it.pressed }
                    fingers = maxOf(fingers, down)
                    if (down == 2) center = event.calculateCentroid(useCurrent = true)
                    last = event.changes.maxOf { it.uptimeMillis }
                    if (event.changes.any { it.isPen() }) {
                        event.changes.filterNot { it.isPen() }.forEach { it.consume() }
                    } else if (event.changes.count { it.pressed && it.previousPressed } >= 2 && !model.pinned && !model.twisting) {
                        val old = if (model.wholePage) fit.floatValue else model.zoom
                        model.wholePage = false
                        model.zoom = (old * event.calculateZoom()).coerceIn(if (old < 1f) minOf(old, fit.floatValue) else 1f, 5f)
                        val center = event.calculateCentroid(useCurrent = true)
                        val pan = event.calculatePan()
                        val factor = model.zoom / old - 1
                        horizontal.dispatchRawDelta((horizontal.value + center.x) * factor - pan.x)
                        list.dispatchRawDelta((list.firstVisibleItemScrollOffset + center.y) * factor - pan.y)
                        event.changes.forEach { it.consume() }
                    }
                } while (event.changes.any { it.pressed })
                if (taps.finished(first.uptimeMillis, last, fingers, moved)) {
                    // 두 손가락 두 번 톡: 보던 자리를 가운데 두고 너비 맞춤으로 돌아간다.
                    val old = if (model.wholePage) fit.floatValue else model.zoom
                    model.wholePage = false
                    model.zoom = 1f
                    horizontal.dispatchRawDelta(-horizontal.value.toFloat())
                    list.dispatchRawDelta((list.firstVisibleItemScrollOffset + center.y) * (1f / old - 1))
                }
            }
        }) {
        val page = doc.at(model.current).page
        // 두 쪽 보기에서도 바깥 여백은 양끝에 한 번씩만 둔다.
        // 옆 패널을 접어도 쓰던 글씨가 움직이거나 커지지 않게 접기 전 너비로 놓는다. 쪽을 다시 맞추면 넓어진 자리를 쓴다
        val room = LocalSideRoom.current
        val stay = remember(doc.note.id) { Stay(room, maxWidth, model.zoom, model.wholePage) }
        if (room < stay.room && stay.hold == null) stay.hold = stay.width
        if (stay.hold?.let { maxWidth < it } == true || model.wholePage != stay.whole || model.zoom != stay.zoom && model.zoom == 1f) stay.hold = null
        stay.room = room; stay.width = maxWidth; stay.zoom = model.zoom; stay.whole = model.wholePage
        val area = stay.hold ?: maxWidth
        val large = model.phone && columns == 1 && LocalPane.current == null && !model.paired
        val column = (area.value - 2 * PAGE_GUTTER - 6 * (columns - 1)) / columns + 2 * PAGE_GUTTER
        val layout = pageFit(column, maxHeight.value, page.width, page.height)
        SideEffect { fit.floatValue = layout.wholeZoom }
        val width = layout.width.dp * (if (model.wholePage) layout.wholeZoom else model.zoom)
        val rowWidth = width * columns + 6.dp * (columns - 1)
        val margin = maxOf(PAGE_GUTTER.dp, (area - rowWidth) / 2)
        val density = LocalDensity.current
        val jump = model.jump
        LaunchedEffect(list, horizontal, width, margin, columns) {
            snapshotFlow {
                val info = list.layoutInfo
                val centerY = (info.viewportStartOffset + info.viewportEndOffset) / 2f
                val item = info.visibleItemsInfo.minByOrNull {
                    if (centerY < it.offset) it.offset - centerY else maxOf(0f, centerY - (it.offset + it.size))
                } ?: return@snapshotFlow null
                val widthPx = with(density) { width.toPx() }
                val centerX = horizontal.value + constraints.maxWidth / 2f
                val cell = widthPx + with(density) { 6.dp.toPx() }
                val col = ((centerX - with(density) { margin.toPx() }) / cell).toInt().coerceIn(0, columns - 1)
                val sheet = sheets.getOrNull(item.index * columns + col) ?: return@snapshotFlow null
                val fx = (centerX - with(density) { margin.toPx() } - col * cell) / widthPx
                val fy = (centerY - item.offset) / (widthPx * sheet.page.height / sheet.page.width)
                (item.index * columns + col) to (fx.coerceIn(0f, 1f) to fy.coerceIn(0f, 1f))
            }.collect { model.viewCenter = it }
        }
        LaunchedEffect(jump, model.scrollTo, width) {
            if (jump != null && model.scrollTo == null) {
                val index = doc.sheets.indexOfFirst { it.page.id == jump.destination }
                if (index >= 0) {
                    val factor = with(density) { width.toPx() } / doc.sheets[index].page.width
                    val target = linkScroll(Point(jump.x,jump.y + jump.h),factor,
                        constraints.maxWidth,constraints.maxHeight)
                    list.scrollToItem(index / columns, target.y.toInt())
                    horizontal.scrollTo(target.x.toInt() + with(density) { (width + 6.dp).roundToPx() } * (index % columns))
                    model.jump = null
                }
            }
        }
        val flash = model.flash
        LaunchedEffect(flash, model.scrollTo, width) {
            if (flash != null && model.scrollTo == null && (flash.w > 0f || flash.h > 0f)) {
                val index = doc.sheets.indexOfFirst { it.page.id == flash.pageId }
                if (index >= 0) {
                    val factor = with(density) { width.toPx() } / doc.sheets[index].page.width
                    val target = linkScroll(Point(flash.x, flash.y + flash.h), factor, constraints.maxWidth, constraints.maxHeight)
                    list.scrollToItem(index / columns, target.y.toInt())
                    horizontal.scrollTo(target.x.toInt() + with(density) { (width + 6.dp).roundToPx() } * (index % columns))
                }
            }
        }
        // 커서가 가려지면 보이는 자리로 옮긴다. 글을 치거나 키보드가 올라올 때만이고, 손으로 넘긴 자리는 건드리지 않는다
        val caret = model.caret
        LaunchedEffect(caret, width, constraints.maxHeight) {
            if (caret == null) return@LaunchedEffect
            val index = doc.sheets.indexOfFirst { it.page.id == caret.pageId }; if (index < 0) return@LaunchedEffect
            withFrameNanos { }
            val room = constraints.maxHeight; val factor = with(density) { width.toPx() } / doc.sheets[index].page.width
            val low = minOf(with(density) { 56.dp.toPx() }, room * .3f); val high = minOf(with(density) { 20.dp.toPx() }, room * .12f)
            val item = list.layoutInfo.visibleItemsInfo.find { it.index == index / columns }
            if (item == null) list.scrollToItem(index / columns, maxOf(0, (caret.bottom * factor - room + low).toInt()))
            else {
                val y = item.offset - list.layoutInfo.viewportStartOffset
                val under = y + caret.bottom * factor - (room - low); val over = y + caret.top * factor - high
                if (under > 0) list.dispatchRawDelta(minOf(under, over)) else if (over < 0) list.dispatchRawDelta(over)
            }
            val x = with(density) { (margin + (width + 6.dp) * (index % columns)).toPx() } + caret.x * factor - horizontal.value; val side = with(density) { 32.dp.toPx() }
            if (x > constraints.maxWidth - side) horizontal.dispatchRawDelta(x - constraints.maxWidth + side) else if (x < side / 2) horizontal.dispatchRawDelta(x - side)
        }
        val bring = model.tables.bring
        LaunchedEffect(bring, width) {
            if (bring == null) return@LaunchedEffect
            val index = doc.sheets.indexOfFirst { it.page.id == bring.pageId }
            if (index >= 0) {
                val factor = with(density) { width.toPx() } / doc.sheets[index].page.width
                val item = list.layoutInfo.visibleItemsInfo.find { it.index == index / columns }
                val roof = item?.let { it.offset - list.layoutInfo.viewportStartOffset + bring.y * factor }
                if (roof == null || roof < 40 || roof + bring.h * factor > constraints.maxHeight - with(density) { 150.dp.toPx() }) list.animateScrollToItem(index / columns, (bring.y * factor - with(density) { 90.dp.toPx() }).toInt())
            }
            model.tables.bring = null
        }
        // 쪽 위에 뜨는 메뉴는 펜을 뗀 바로 뒤에도 손가락으로 눌러야 하므로 쪽만 지킨다
        Box(Modifier.palmGuard().horizontalScroll(horizontal, enabled = !model.pinned)) {
            val paged = mode != PageView.CONTINUOUS && model.wholePage
            val viewport = this@BoxWithConstraints.maxHeight - (PAGE_GUTTER * 2).dp
            // 종이가 끝나는 곳이 보이게 오른쪽에 자리를 남긴다
            val spare = if (large && rowWidth > area) (PAPER_END - margin).coerceAtLeast(0.dp) else 0.dp
            // 크게 보고 있어도 새 쪽 단추와 동그라미는 화면 가운데에 있다
            val whole = with(density) { (rowWidth + margin * 2 + spare).toPx() }; val seen = this@BoxWithConstraints.constraints.maxWidth.toFloat()
            val middle = { if (whole <= seen) 0f else horizontal.value + (seen - whole) / 2 }
            WarmPages(model)
            Box(Modifier.width(rowWidth + margin * 2 + spare)) {
            androidx.compose.runtime.CompositionLocalProvider(LocalFlowing provides remember(list) { { list.isScrollInProgress } }) { LazyColumn(Modifier.fillMaxWidth().graphicsLayer { translationY = -pull.far }, state = list, userScrollEnabled = !model.pinned,
                flingBehavior = if (paged) androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior(list)
                    else ScrollableDefaults.flingBehavior(),
                horizontalAlignment = Alignment.CenterHorizontally, contentPadding = PaddingValues(end = spare, top = PAGE_GUTTER.dp, bottom = PAGE_GUTTER.dp + (kr.ocrnote.ui.photo.LocalPhotoDrawer.current?.cover ?: 0.dp)),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items((doc.sheets.size + columns - 1) / columns, key = { doc.sheets[it * columns].page.id }) { row ->
                    // 보는 쪽의 바로 앞뒤는 화면 밖에 나가도 버리지 않는다. 돌아올 때 새로 만들지 않아 끊기지 않는다
                    val beside by remember(row, columns) { derivedStateOf { kotlin.math.abs(model.current / columns - row) <= 1 } }
                    val hold = androidx.compose.ui.layout.LocalPinnableContainer.current
                    if (beside) DisposableEffect(hold) { val h = hold?.pin(); onDispose { h?.release() } }
                    Row(if (paged) Modifier.heightIn(min = viewport.coerceAtLeast(0.dp)) else Modifier,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        repeat(columns) { col ->
                            val sheet = doc.sheets.getOrNull(row * columns + col)
                            if (sheet == null) Spacer(Modifier.width(width))
                            else key(sheet.page.id) {
                                if (columns == 1) PaperSheet(sheet, model, width)
                                else Box(Modifier.pointerInput(row, col) {
                                    awaitEachGesture {
                                        awaitFirstDown(false, PointerEventPass.Initial)
                                        model.current = row * columns + col
                                    }
                                }) { PaperSheet(sheet, model, width) }
                            }
                        }
                    }
                }
                if (growing) item(key = "new-page") { NewPageFoot(model, pull, Modifier.offset { IntOffset(middle().roundToInt(), 0) }) }
            } }
            if (growing && pull.far > 0f) ComingPage(middle, doc, model, pull, width, {
                val info = list.layoutInfo; val foot = info.visibleItemsInfo.find { it.key == "new-page" }
                (foot?.offset ?: info.viewportEndOffset) - info.viewportStartOffset - pull.far
            }, Modifier.matchParentSize())
            }
        }
        if (large) {
            SideEffect { model.phonePaper.pinch = { center, by, pan ->
                val old = if (model.wholePage) fit.floatValue else model.zoom
                model.wholePage = false; model.zoom = (old * by).coerceIn(1f, 5f); val factor = model.zoom / old - 1
                horizontal.dispatchRawDelta((horizontal.value + center.x) * factor - pan.x)
                list.dispatchRawDelta((list.firstVisibleItemScrollOffset + center.y - list.layoutInfo.beforeContentPadding) * factor - pan.y)
            } }
            PhonePaperLayer(model, !model.ink.text && !model.locked, bottom = 60.dp, always = !kr.itda.ui.LocalSpace.current.fold)
        }
        shield()
        BackChip(model.cameFrom, Modifier.align(Alignment.BottomCenter).padding(bottom = 72.dp), gone = { model.cameFrom = null }) { model.scrollTo = it }
        val cover = kr.ocrnote.ui.photo.LocalPhotoDrawer.current?.cover ?: 0.dp
        val lasso = model.ink.lasso
        val selection = model.picked.takeIf { lasso }
        val shapeId = model.ink.shapeId.takeIf { model.ink.shapes && model.ink.shapeMenu && !model.ink.shapePanel }
        if (model.ink.text) PenWordsChoices(model.penWords, Modifier.align(Alignment.BottomCenter).padding(start = 12.dp, end = 12.dp, bottom = 72.dp))
        TableBar(model, Modifier.align(Alignment.BottomCenter).padding(bottom = 72.dp + (if (cover > 0.dp) cover - 40.dp else 0.dp)), LocalPalette.current.note, LocalPalette.current.noteB, model.full)
        val taped = model.tapeMenu
        if (taped != null) LaunchedEffect(taped, doc) { if (doc.sheets.none { s -> s.page.id == taped.first && s.strokes.any { it.id == taped.second } }) model.tapeMenu = null }
        if (lasso && selection == null) {
            // 휴대폰에서는 종이 맨 위에서 시작할 수 있게 쪽 이동 단추 위에 둔다
            SelectionTools(model, (if (model.phone) Modifier.align(Alignment.BottomCenter).padding(bottom = 80.dp) else Modifier.align(Alignment.TopCenter).padding(top = 6.dp)).softCard())
        } else if (taped != null || shapeId != null || selection != null || (!lasso && model.selected != null && !model.ink.shapes && !(model.ink.text && model.editing?.id == model.selected))) {
            val info = list.layoutInfo
            for (item in info.visibleItemsInfo) for (col in 0 until columns) {
                val start = item.index * columns
                if (doc.sheets.getOrNull(start)?.page?.id != item.key) continue
                val sheet = doc.sheets.getOrNull(start + col) ?: continue
                val tape = taped?.takeIf { it.first == sheet.page.id }?.let { (_, id) -> (model.tapeShown?.takeIf { it.id == id } ?: sheet.strokes.find { it.id == id }) }
                if (taped != null && tape == null) continue
                val element = sheet.elements.find { !lasso && it.id == model.selected }
                val shape = shapeId?.let { id -> sheet.strokes.find { it.id == id && it.layerId == sheet.activeId } }
                val bounds = tape?.let { it.points.tapeAround(it.width) } ?: shape?.let { inkBounds(it.points.samples) } ?: element?.frame ?: selection?.takeIf { it.pageId == item.key }?.items?.bounds ?: continue
                val factor = width / sheet.page.width
                val top = with(density) { (item.offset - info.viewportStartOffset).toDp() } + factor * bounds.y
                val bottom = top + factor * bounds.h
                val left = margin + (width + 6.dp) * col + factor * bounds.x - with(density) { horizontal.value.toDp() }
                val right = left + factor * bounds.w
                if (bottom < 0.dp || top > maxHeight || left > maxWidth || right < 0.dp) continue
                if (model.tapeShown == null && (element == null || model.handling != element.id)) key(tape?.id ?: element?.id ?: sheet.page.id) {
                    val bubble = Modifier.layout { measurable, limits ->
                        val menu = measurable.measure(limits.copy(minWidth = 0, minHeight = 0))
                        layout(limits.maxWidth, limits.maxHeight) {
                            val gap = 18.dp.roundToPx()
                            // 도형 위쪽의 회전 손잡이(32dp)를 가리지 않는다.
                            val handle = if (shape != null) 32.dp.roundToPx() else if (element?.type == BlockType.IMAGE) 34.dp.roundToPx() else 0
                            val above = top.roundToPx() - menu.height - gap - handle
                            val floor = limits.maxHeight - cover.roundToPx(); val below = bottom.roundToPx() + gap + if (shape == null) handle else 0
                            // 사진 서랍에 가릴 자리면 위쪽 끝에 둔다
                            val y = if (above >= 0) above else if (cover > 0.dp && below + menu.height > floor) (top.roundToPx() - menu.height - 8.dp.roundToPx()).coerceAtLeast(0) else below
                            val x = (left.roundToPx() + right.roundToPx() - menu.width) / 2
                            menu.place(x.coerceIn(0, limits.maxWidth - menu.width),
                                y.coerceIn(0, limits.maxHeight - menu.height))
                        }
                    }.widthIn(max = 344.dp).softCard()
                    if (tape != null) TapeTools(model, sheet, tape, bubble)
                    else if (shape != null) ShapeMenu(model, sheet, bubble)
                    else if (element != null) ElementTools(model, sheet, element, bubble)
                    else SelectionTools(model, bubble)
                }
            }
        }
    }
}

@Composable
internal fun PaperSheet(sheet: Sheet, model: NotesModel, width: Dp, preview: Boolean = false, review: TapeReview? = null) {
    val page = sheet.page
    val scale = PageScale(with(LocalDensity.current) { width.toPx() } / page.width)
    val ink = remember(page.id) { PageInk() }
    val drops = LocalDropPages.current.takeIf { !preview }
    if (drops != null) DisposableEffect(page.id) { onDispose { drops.pages.remove(page.id) } }
    val drawer = kr.ocrnote.ui.photo.LocalPhotoDrawer.current.takeIf { !preview }
    if (drawer != null) DisposableEffect(page.id) { onDispose { drawer.pages.remove(page.id) } }
    val session = LocalStudy.current
    val source = !preview && session?.root == model && model.paired && page.pdfId != null
    val input = if (preview || source && session?.selecting == true) Modifier else with(ink) { Modifier.inkInput(page.id, scale, model) }
    val phone = model.phone && !preview
    if (phone) DisposableEffect(page.id) { onDispose { model.phonePaper.frames.remove(page.id) } }
    Box(Modifier.testTag(page.id).then(if (phone) Modifier.onGloballyPositioned { val o = it.positionInRoot(); model.phonePaper.frames[page.id] = androidx.compose.ui.geometry.Rect(o, it.size.toSize()) } else Modifier).then(if (drops == null) Modifier else Modifier.onGloballyPositioned { drops.pages[page.id] = it }).then(if (drawer == null) Modifier else Modifier.onGloballyPositioned { drawer.pages[page.id] = it }).width(width).height(width * (page.height / page.width)).shadow(2.dp)
        .background(PaperColors.sheet).clipToBounds()) {
        Box(Modifier.matchParentSize().then(input)) {
            if (page.rightMargin > 0 || page.bottomMargin > 0) Canvas(Modifier.matchParentSize()) {
                val tint = PaperColors.selection.copy(alpha = .055f)
                val dash = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))
                val edge = PaperColors.selection.copy(alpha = .42f)
                val x = scale.screen(page.width - page.rightMargin)
                val y = scale.screen(page.height - page.bottomMargin)
                drawRect(tint, Offset(x, 0f), androidx.compose.ui.geometry.Size(size.width - x, size.height))
                drawRect(tint, Offset(0f, y), androidx.compose.ui.geometry.Size(x, size.height - y))
                if (page.rightMargin > 0) drawLine(edge, Offset(x, 0f), Offset(x, y), 1.dp.toPx(), pathEffect = dash)
                if (page.bottomMargin > 0) drawLine(edge, Offset(0f, y), Offset(x, y), 1.dp.toPx(), pathEffect = dash)
            }
            if (page.pdfId != null) PdfBackground(page, width, preview, model, ink) else Canvas(Modifier.matchParentSize()) {
                drawPaper(page.paper, page.paperColor, page.width, page.height, page.paperData)
            }
            val picked = if (preview) null else model.picked?.takeIf { it.pageId == page.id }?.items
            val single = if (preview || model.ink.lasso || model.ink.shapes || model.selected == null) null else
                sheet.elements.find { it.id == model.selected && (!model.ink.text || it.type == BlockType.IMAGE) }?.let { Picked(elements = listOf(it)) }
            ink.Content(this, model, sheet, scale, picked ?: single, !preview, review) { e ->
                PaperElement(e, page, scale, model, preview, ink)
            }
        }
        if (!preview && session != null) {
            if (session.root == model && page.pdfId != null) {
                DisposableEffect(page.id) { onDispose { session.pages.remove(page.id) } }
                Box(Modifier.matchParentSize().onGloballyPositioned {
                    session.pages[page.id] = androidx.compose.ui.geometry.Rect(it.positionInRoot(),it.size.toSize())
                })
            }
            if (source) RegionOverlay(sheet, session)
            if (session.root != model) DropSurface(page, session)
            LinkChips(sheet, model, session, scale)
        }
        if (!preview) model.tapeMenu?.takeIf { it.first == page.id }?.let { (_, id) -> sheet.strokes.find { it.id == id } }?.let { TapeHandles(model, sheet, it, scale) }
        if (!preview) TableLayer(model, sheet, scale, kr.itda.ui.Light.note, kr.itda.ui.Light.noteB)
        if (!preview) PenWordsInk(model.penWords, page.id, scale)
        if (!preview) FlashMark(model, page.id, scale)
        if (!preview) KnotMarks(model, page, scale)
        if (!preview) ShortcutOutlines(sheet, scale)
        if (!preview) PressMark(model, page.id, scale)
        if (ink.reading.isNotEmpty()) Muted("글자 인식 중", Modifier.align(Alignment.BottomEnd)
            .background(MaterialTheme.colorScheme.surface))
    }
}

@Composable
internal fun PaperElement(e: Element, page: Page, scale: PageScale, model: NotesModel, preview: Boolean, ink: PageInk) {
    if (e.type == BlockType.IMAGE) return PaperPicture(e, scale, model, preview, ink)
    if (e.type == BlockType.TABLE) return PaperTable(e, scale, model)
    val readOnly = preview || model.ink.lasso || model.ink.shapes
    val active = !readOnly && model.selected == e.id
    val density = LocalDensity.current
    fun dp(pt: Float) = with(density) { scale.screen(pt).toDp() }
    Box(Modifier.offset { IntOffset(scale.screen(e.x).roundToInt(), scale.screen(e.y).roundToInt()) }
        .width(dp(e.w)).heightIn(min = dp(minOf(e.h, page.height - e.y)), max = dp(page.height - e.y))) {
        if (e.type == BlockType.TEXT) {
            DisposableEffect(ink, e.id) { onDispose { ink.textRows.remove(e.id) } }
            var measured by remember { mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
            fun record(layout: androidx.compose.ui.text.TextLayoutResult) {
                if (!preview) measured = layout
            }
            LaunchedEffect(measured, e.x, e.y, scale) {
                val layout = measured ?: return@LaunchedEffect
                val text = e.text
                if (text.length != layout.layoutInput.text.length) return@LaunchedEffect
                ink.textRows[e.id] = List(layout.lineCount) { line ->
                    (layout.getLineStart(line) until layout.getLineEnd(line)).mapNotNull { i ->
                        if (text[i].isWhitespace()) return@mapNotNull null
                        val r = layout.getBoundingBox(i)
                        PdfBox(text[i].toString(), r.left, r.top, r.right, r.bottom)
                            .place(e.x, e.y, scale.points(1f), scale.points(1f))
                    }
                }
            }
            val format = remember(e.formatting, e.text.length) { Formatting.read(e.formatting, e.text.length) }
            val time = LocalPalette.current.note; val blue = kr.itda.ui.Light.home
            val plain = formattedText(e.text, format, with(density) { dp(e.textScale).toSp().value })
            val content = remember(plain, time, preview) { plain.withLinks(blue).let { if (preview) it else it.withTimes(time) } }
            val writing = !preview && model.ink.text && e.link == null
            // 쪽을 넘친 줄은 다음 쪽으로 보낸다
            LaunchedEffect(measured, e.text, writing) {
                val layout = measured ?: return@LaunchedEffect
                if (!writing || layout.layoutInput.text.length != e.text.length || model.document?.sheets?.find { it.page.id == page.id }?.let(model::bodyOf)?.id != e.id) return@LaunchedEffect
                val room = scale.screen(page.height - e.y - 8f)
                val line = (1 until layout.lineCount).firstOrNull { layout.getLineBottom(it) > room } ?: return@LaunchedEffect
                model.spill(e.id, layout.getLineStart(line))
            }
            val box = Modifier.fillMaxWidth()
                .then(format.fill?.let { Modifier.background(androidx.compose.ui.graphics.Color(it)) } ?: Modifier)
                .then(format.border?.let { Modifier.border(dp(1f), androidx.compose.ui.graphics.Color(it)) } ?: Modifier)
                .heightIn(min = dp(minOf(e.h, page.height - e.y)))
            val style = TextStyle(color = PaperColors.ink,
                fontSize = with(density) { dp(20f * e.textScale).toSp() }, lineHeight = with(density) { dp(LINE * e.textScale).toSp() })
            val request = model.editing
            if (!active || request?.id != e.id) {
                Text(content, style = style, modifier = box, onTextLayout = ::record)
                if (!preview) TextLink(model, e, measured)
                return@Box
            }
            val link = rememberLinkTap(); LinkWindow(link)
            val requester = remember { FocusRequester() }
            val keyboard = LocalSoftwareKeyboardController.current
            val field = request.value ?: TextFieldValue(e.text, TextRange(e.text.length))
            var pending by remember(request) { mutableStateOf(request.position) }
            LaunchedEffect(request) {
                requester.requestFocus()
                keyboard?.show()
            }
            val end = field.selection.end
            val line = measured?.takeIf { it.layoutInput.text.length == field.text.length && pending == null }?.getCursorRect(end.coerceAtMost(field.text.length))
            LaunchedEffect(line, end, field.text, scale, e.x, e.y) { if (line != null) model.caret = Caret(page.id, e.x + scale.points(line.left), e.y + scale.points(line.top), e.y + scale.points(line.bottom), end) }
            DisposableEffect(e.id) { onDispose { if (model.caret?.pageId == page.id) model.caret = null } }
            measured?.takeIf { writing && field.selection.collapsed && end > 0 && end <= it.layoutInput.text.length && field.text[end - 1] == '/' && (end == 1 || field.text[end - 2] == '\n') && (end == field.text.length || field.text[end] == '\n') }?.let {
                val r = it.getCursorRect(end)
                SlashMenu(model, e, end, IntOffset(0, r.bottom.roundToInt() + 6)) { java.time.LocalTime.now().hour + 1 }
            }
            BasicTextField(field, { value ->
                if (writing && value.text != field.text) {
                    val now = Formatting.read(e.formatting, e.text.length)
                    val cursor = value.selection.min
                    // 한글을 조합하는 동안에는 서식을 바꾸지 않는다
                    if (value.composition != null && !(value.text.length > field.text.length && cursor > 0 && value.text[cursor - 1] == '\n')) {
                        val typing = request.typing
                        model.type(e.id, kr.ocrnote.core.note.Typed(value.text, now.edited(e.text, value.text, minOf(field.selection.min, cursor), typing), cursor, typing))
                        request.value = value
                    } else model.type(e.id, kr.ocrnote.core.note.typeBody(e.text, now, value.text, cursor, request.typing))
                    return@BasicTextField
                }
                request.value = value
                if (value.text != field.text) {
                    model.edit(e.id) {
                        val current = Formatting.read(it.formatting, it.text.length)
                        val cursor = minOf(field.selection.min, value.selection.min)
                        it.withFormatting(value.text, current.edited(it.text, value.text, cursor, request.typing))
                    }
                } else if (value.selection != field.selection) request.typing = null
            }, box.focusRequester(requester).linkTaps(link, { field.text }, { measured }), enabled = !model.busy, textStyle = style,
                visualTransformation = { input ->
                    androidx.compose.ui.text.input.TransformedText(
                        if (input.text == e.text) content else input,
                        androidx.compose.ui.text.input.OffsetMapping.Identity)
                },
                onTextLayout = { layout ->
                    record(layout)
                    pending?.let { position ->
                        request.value = field.copy(selection = TextRange(layout.getOffsetForPosition(position)))
                        pending = null
                    }
                })
        }
    }
}

/** 쓰고 있지 않은 글에서 누른 링크의 창. 글자판은 올라오지 않는다 */
@Composable
private fun TextLink(model: NotesModel, e: Element, layout: androidx.compose.ui.text.TextLayoutResult?) { val tap = rememberLinkTap(); val at = model.linkAt?.takeIf { it.first == e.id }?.second
    LaunchedEffect(at, layout) { if (at != null && layout != null && layout.layoutInput.text.length == e.text.length) { tap.show(e.text, at, layout.linkArea(at)); model.linkAt = null } }
    LinkWindow(tap) }

/** 쪽에 놓은 그림. 돌린 것은 쪽 밖으로 나갈 수 있다 */
@Composable
private fun PaperPicture(e: Element, scale: PageScale, model: NotesModel, preview: Boolean, ink: PageInk) {
    val path = e.imagePath ?: return
    val file = model.store.image(path)
    // 돌린 그림의 글자는 줄이 기울어서 형광펜을 글자에 맞추지 않는다
    if (!preview && model.ink.needsRows && e.angle == 0f) ImageRows(model, ink, e.id, path, e.x, e.y, e.w, e.h) {
        withContext(Dispatchers.IO) { readPhoto(file) }
    }
    Box(Modifier.layout { measurable, _ ->
        val it = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(scale.screen(e.w).roundToInt().coerceAtLeast(1), scale.screen(e.h).roundToInt().coerceAtLeast(1)))
        layout(it.width, it.height) { it.place(scale.screen(e.x).roundToInt(), scale.screen(e.y).roundToInt()) }
    }.graphicsLayer { rotationZ = e.angle }) { Photo(file, if (preview) 320 else 1600, linkedPng = e.link != null) }
}
