package kr.ocrnote.ui.note

import kr.ocrnote.data.drawMarks
import kr.ocrnote.core.note.PEN_LATE_BUTTON_MS
import kr.ocrnote.core.note.encodeArea
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kr.itda.ui.T
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.magnifier
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke as Outline
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.withSaveLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.motionEventSpy
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.hypot
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kr.itda.ui.Glyph
import kr.itda.ui.LocalPalette
import kr.itda.ui.tap
import kr.ocrnote.core.note.InkPoint
import kr.ocrnote.core.note.thinned
import kr.ocrnote.core.note.inkBounds
import kr.ocrnote.core.note.Lasso
import kr.ocrnote.core.note.PageScale
import kr.ocrnote.core.note.PaperBox
import kr.ocrnote.core.note.Point
import kr.ocrnote.core.note.Spot
import kr.ocrnote.core.note.around
import kr.ocrnote.core.note.decodeArea
import kr.ocrnote.core.note.straightEnd
import kr.ocrnote.data.Document
import kr.ocrnote.data.Highlight
import kr.ocrnote.data.MarkStyle
import kr.ocrnote.data.Page
import kr.ocrnote.data.Sheet
import kr.ocrnote.data.Stroke
import kr.ocrnote.data.color
import kr.ocrnote.data.memoSpot
import kr.ocrnote.data.unit
import kr.ocrnote.ui.PaperColors

private val Clipped = Color(0xFF7954A5)
private val TiedTo = Color(0xFF2F7A5A)
private val Chosen = Color(0xFF4964A5)
internal val Desk = Color(0xFFECE8E0)

/** 쪽을 눌렀을 때 갈 곳 */
internal class PageTaps(val clip: (Clip) -> Unit, val parts: (String) -> List<TiedPart>, val center: (LayoutCoordinates, Offset) -> Boolean) {
    /** 한 장씩 볼 때 양옆. 넘겼으면 참 */
    var edge: (LayoutCoordinates, Offset) -> Boolean = { _, _ -> false }
}

internal const val MAX_READ_ZOOM = 4f

/** 교재 쪽들. 이어서 보거나 한 장씩 넘긴다. [top]은 위쪽 메뉴가 덮는 높이다. 메뉴가 사라져도 글은 제자리에 있다 */
@Composable
internal fun ReadPages(r: Reader, doc: Document, spread: Boolean, phone: Boolean, hits: Map<String, List<PaperBox>>, taps: PageTaps, top: Dp) {
    val book = r.book
    // 칠한 곳만 볼 때는 넘기는 방법과 상관없이 이어서 본다
    val layout = if (r.look.only) ReadLayout.SCROLL else r.layout
    // 필기를 되돌리거나 PDF를 가져오면 그 쪽으로 간다
    LaunchedEffect(book.scrollTo) { book.scrollTo?.let { r.go(it); book.scrollTo = null } }
    var pinch by remember { mutableStateOf<((Offset, Float, Offset) -> Unit)?>(null) }
    val palette = LocalPalette.current; val pinned = book.pinned
    val paged by rememberUpdatedState(layout != ReadLayout.SCROLL)
    var area by remember { mutableStateOf<LayoutCoordinates?>(null) }
    // 한 장씩 볼 때 양옆을 누르면 넘어간다. 쓰는 중에는 하지 않는다
    val near = LocalDensity.current; val roof = with(near) { top.toPx() }; var mover by remember { mutableStateOf<((String, Offset) -> Unit)?>(null) }
    SideEffect { r.glide = { page, from, now -> area?.takeIf { it.isAttached && !pinned }?.let { a -> val t = a.root(); val s = a.localPositionOf(t, from); val o = a.localPositionOf(t, now)
        val by = with(near) { Offset(if (book.zoom > 1f) edgePull(o.x, s.x, 0f, a.size.width.toFloat(), 40.dp.toPx()) else 0f, edgePull(o.y, s.y, roof, a.size.height.toFloat())) }
        if (by == Offset.Zero) false else { mover?.invoke(page, by); true } } == true } }
    DisposableEffect(Unit) { onDispose { r.glide = null } }
    taps.edge = { c, o -> area?.takeIf { it.isAttached && layout != ReadLayout.SCROLL && book.zoom <= 1f && r.tool == ReadTool.HAND && !pinned }?.let { a ->
        val x = a.localPositionOf(c, o).x / a.size.width
        if (x < .17f) { r.step(-1); true } else if (x > .83f) { r.step(1); true } else false } == true }
    BoxWithConstraints(Modifier.fillMaxSize().background(if (palette.dark) palette.s2 else Desk).clipToBounds().onGloballyPositioned { area = it }.palmGuard().pointerInput(Unit) {
        // 두 손가락으로 두 번 톡 치면 너비에 맞춘다. 노트, 이음판과 같다
        val twice = kr.ocrnote.core.note.TwoFingerTaps()
        awaitEachGesture {
            val first = awaitFirstDown(false, PointerEventPass.Initial)
            var far = Offset.Zero; var grown = 1f; val starts = hashMapOf(first.id to first.position); var most = 1; var moved = first.isPen(); var last = first.uptimeMillis
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                for (q in event.changes) if (q.isPen() || (q.position - starts.getOrPut(q.id) { q.position }).getDistance() > viewConfiguration.touchSlop) moved = true
                most = maxOf(most, event.changes.count { it.pressed }); last = event.changes.maxOf { it.uptimeMillis }
                val fingers = event.changes.filter { it.type == PointerType.Touch && it.pressed }
                if (fingers.size >= 2 && event.changes.none { it.isPen() && it.pressed }) {
                    far += event.calculatePan(); grown *= event.calculateZoom()
                    if (!book.pinned) pinch?.invoke(event.calculateCentroid(), event.calculateZoom(), event.calculatePan())
                    event.changes.forEach { it.consume() }
                }
            } while (event.changes.any { it.pressed })
            if (twice.finished(first.uptimeMillis, last, most, moved) && !book.pinned && book.zoom > 1f) pinch?.invoke(starts.values.fold(Offset.Zero) { a, b -> a + b } / starts.size.toFloat(), 1f / book.zoom, Offset.Zero)
            // 손가락으로 쓰는 동안에는 두 손가락으로 넘긴다
            if (paged && !book.pinned && book.zoom <= 1.05f && r.root.ink.finger && r.tool != ReadTool.HAND && abs(grown - 1) < .12f && abs(far.x) > 90.dp.toPx() && abs(far.x) > abs(far.y)) { book.zoom = 1f; r.step(if (far.x < 0) 1 else -1) }
        }
    }.pointerInput(Unit) { detectTapGestures { o -> area?.let { a -> if (!taps.edge(a, o)) { if (r.pick != null) r.pick = null else if (r.full) r.immerse(false) } } } }) {
        val roomW = maxWidth; val roomH = maxHeight
        val turned = r.turn % 180 != 0
        /** 돌린 뒤 보이는 가로 나누기 세로 */
        fun shape(p: Page) = if (turned) p.height / p.width else p.width / p.height
        /** 보이는 폭에서 돌리기 전 쪽 폭 */
        fun raw(p: Page, shown: Dp) = if (turned) shown / shape(p) else shown
        val density = LocalDensity.current
        var seen: () -> Pair<Float, Float> = { book.current.toFloat() / doc.sheets.size to (book.current + 1f) / doc.sheets.size }
        if (r.look.only) key(doc.note.id) { OnlyPages(r, doc, roomW, phone, hits, taps, top, { mover = it }) { pinch = it } }
        else if (layout == ReadLayout.SCROLL) key(doc.note.id) {
            val fit = minOf(roomW - if (phone) 20.dp else 44.dp, 760.dp)
            val list = rememberLazyListState(book.current)
            val across = rememberScrollState()
            val width = fit * book.zoom
            // 두 단을 한 단씩. 글자 자리를 아직 모르는 쪽은 통째로 둔다
            val split = phone && r.columns && !turned
            if (split) LaunchedEffect(book.current / 2) { for (i in listOf(0, 1, 2, 3, -1, -2)) doc.sheets.getOrNull(book.current + i)?.let { r.read(it.page) } }
            fun parts(p: Page): List<PaperBox> = if (!split) emptyList() else r.parts(p)
            fun tall(p: Page): Dp = parts(p).let { l -> if (l.size < 2) width / shape(p) else l.fold(0.dp) { a, b -> a + width * (b.h / b.w) } + 10.dp * (l.size - 1) }
            /** 쪽 안의 자리가 화면에서 얼마나 내려가 있는지 */
            fun down(p: Page, g: Reader.Goal): Dp {
                val l = parts(p); val y = (g.at ?: return 0.dp) * p.height; if (l.size < 2) return width / shape(p) * g.at
                var sum = 0.dp
                for (b in l) { if (y < b.y + b.h && g.x * p.width < b.x + b.w) return sum + width * ((y - b.y).coerceAtLeast(0f) / b.w); sum += width * (b.h / b.w) + 10.dp }
                return sum
            }
            SideEffect {
                r.stepper = null; mover = { page, by -> list.glide(across, page, by) }
                pinch = { center, by, pan ->
                    val old = book.zoom; val next = (old * by).coerceIn(1f, MAX_READ_ZOOM); val k = next / old - 1
                    book.zoom = next
                    across.dispatchRawDelta((across.value + center.x) * k - pan.x)
                    list.dispatchRawDelta((list.firstVisibleItemScrollOffset + maxOf(0f, center.y - list.layoutInfo.beforeContentPadding)) * k - pan.y)
                }
            }
            LaunchedEffect(r.goal) {
                val g = r.goal ?: return@LaunchedEffect
                val page = doc.sheets.getOrNull(g.index)?.page
                if (split && page != null) r.read(page)
                list.scrollToItem(g.index.coerceIn(doc.sheets.indices), if (page == null || g.at == null) 0 else with(density) { down(page, g).toPx() }.toInt())
                r.goal = null
            }
            LaunchedEffect(list, doc.sheets.size) {
                snapshotFlow {
                    val info = list.layoutInfo; val y = (info.viewportEndOffset) * .42f
                    info.visibleItemsInfo.minByOrNull { maxOf(it.offset - y, 0f, y - it.offset - it.size) }?.let { it.index to -it.offset.toFloat() / it.size.coerceAtLeast(1) }
                }.collectLatest { at ->
                    if (at == null || r.goal != null || at.first !in doc.sheets.indices) return@collectLatest
                    if (book.current != at.first) book.current = at.first
                    r.spot = at
                    delay(350); r.save(at.second)
                }
            }
            val side = maxOf(0.dp, (roomW - width) / 2)
            // 크게 볼 때 종이가 끝나는 곳이 보이게 자리를 남긴다
            val spare = if (phone && width > roomW) PAPER_END else 0.dp
            Box(Modifier.fillMaxSize().horizontalScroll(across, enabled = !pinned)) {
                WarmPages(book)
                CompositionLocalProvider(LocalFlowing provides remember(list) { { list.isScrollInProgress } }) { LazyColumn(Modifier.width(maxOf(width, roomW) + spare).fillMaxHeight().testTag("reader"), list, contentPadding = PaddingValues(start = side, end = side + spare, top = top + 10.dp, bottom = 88.dp), verticalArrangement = Arrangement.spacedBy(12.dp), userScrollEnabled = !pinned) {
                    items(doc.sheets, key = { it.page.id }) { s ->
                        val l = parts(s.page); val h = hits[s.page.id].orEmpty()
                        if (l.size < 2) ReadPage(r, s, raw(s.page, width), h, taps)
                        else Column(Modifier.height(tall(s.page)), Arrangement.spacedBy(10.dp)) { for (b in l) {
                            val k = width / b.w
                            Box(Modifier.size(width, k * b.h).clipToBounds()) { Box(Modifier.wrapContentSize(Alignment.TopStart, true).offset(-k * b.x, -k * b.y)) { ReadPage(r, s, k * s.page.width, h, taps, part = true) } }
                        } }
                    }
                } }
            }
            seen = {
                val info = list.layoutInfo; val rows = info.visibleItemsInfo
                if (rows.isEmpty()) 0f to 1f else {
                    val first = rows.first(); val last = rows.last(); val n = doc.sheets.size.toFloat()
                    ((first.index + ((-first.offset).toFloat() / first.size).coerceIn(0f, 1f)) / n) to ((last.index + ((info.viewportEndOffset - last.offset).toFloat() / last.size).coerceIn(0f, 1f)) / n)
                }
            }
        } else {
            val book2 = layout == ReadLayout.SPREAD && spread
            val gap = if (phone) 12.dp else 44.dp
            // 폭에 맞춘 쪽은 메뉴가 사라져도 제자리다. 높이에 맞춘 쪽만 넓어진 자리로 천천히 커진다
            val wide = shape(doc.sheets[book.current.coerceIn(doc.sheets.indices)].page) * if (book2) 2 else 1
            val still = (roomW - gap) / wide <= roomH - top - gap
            val lift by animateDpAsState(if (r.full && !still) 0.dp else top, tween(260), label = "top")
            val room = roomH - lift
            if (layout == ReadLayout.SPREAD) key(doc.note.id, book2, doc.sheets.size) {
                val scope = rememberCoroutineScope()
                val turn = remember { BookTurn(book.current, book2, doc.sheets.size, scope) }
                var pan by remember { mutableStateOf(Offset.Zero) }
                val w = with(density) { roomW.toPx() }; val h = with(density) { room.toPx() }; val up = with(density) { lift.toPx() }; val g = with(density) { gap.toPx() }
                val zoom = book.zoom
                fun size(i: Int): Size { val k = shape(doc.sheets[i].page); val x = minOf((w - g) / if (book2) 2 else 1, (h - g) * k) * zoom; return Size(x, x / k) }
                fun keep(o: Offset): Offset { val s = size(book.current.coerceIn(doc.sheets.indices)); val x = maxOf(0f, (s.width * (if (book2) 2 else 1) + g - w) / 2); val y = maxOf(0f, (s.height + g - h) / 2); return Offset(o.x.coerceIn(-x, x), o.y.coerceIn(-y, y)) }
                val shift = if (zoom <= 1f) Offset.Zero else keep(pan)
                fun spine(row: Int) = w / 2 + shift.x
                fun place(i: Int, side: Int): Leaf { val s = size(i); return Leaf(i, if (!book2) (w - s.width) / 2 + shift.x else if (side == 1) w / 2 + shift.x else w / 2 + shift.x - s.width, up + (h - s.height) / 2 + shift.y, s.width, s.height) }
                SideEffect {
                    r.stepper = { by -> if (turn.turn(by)) Unit }; mover = { _, by -> pan = keep(pan - by) }
                    pinch = { center, by, move ->
                        val old = book.zoom; val next = (old * by).coerceIn(1f, MAX_READ_ZOOM); val k = next / old
                        val c = Offset(center.x - w / 2, center.y - up - h / 2)
                        book.zoom = next; pan = keep((pan - c) * k + c + move)
                    }
                }
                DisposableEffect(Unit) { onDispose { r.stepper = null } }
                LaunchedEffect(r.goal) { val to = r.goal ?: return@LaunchedEffect; turn.jump(turn.rowOf(to.index)); r.goal = null }
                LaunchedEffect(turn) {
                    snapshotFlow { turn.row }.collectLatest { row ->
                        if (r.goal != null) return@collectLatest
                        if (turn.rowOf(book.current) != row) { book.current = (turn.index(row, 0) ?: turn.index(row, 1) ?: 0); r.pick = null; pan = Offset.Zero }
                        delay(350); r.save(0f)
                    }
                }
                BookPages(turn, !pinned, zoom > 1f, ::spine, ::place, { pan = keep(pan + it) }, Modifier.testTag("reader")) { i ->
                    val s = doc.sheets[i]; ReadPage(r, s, raw(s.page, with(density) { size(i).width.toDp() }), hits[s.page.id].orEmpty(), taps)
                }
            } else key(doc.note.id) {
                val pager = rememberPagerState(book.current) { doc.sheets.size }
                val scope = rememberCoroutineScope()
                SideEffect { r.stepper = { by -> val to = pager.currentPage + by; if (to in doc.sheets.indices) scope.launch { pager.animateScrollToPage(to) } } }
                DisposableEffect(Unit) { onDispose { r.stepper = null } }
                LaunchedEffect(r.goal) { val g = r.goal ?: return@LaunchedEffect; pager.scrollToPage(g.index); r.goal = null }
                LaunchedEffect(pager, doc.sheets.size) {
                    snapshotFlow { pager.settledPage }.collectLatest { row ->
                        if (r.goal != null) return@collectLatest
                        if (book.current != row) { book.current = row.coerceIn(doc.sheets.indices); r.pick = null }
                        delay(350); r.save(0f)
                    }
                }
                HorizontalPager(pager, Modifier.fillMaxSize().testTag("reader"), userScrollEnabled = book.zoom <= 1f && !pinned, key = { doc.sheets.getOrNull(it)?.page?.id ?: it }) { row ->
                    val x = rememberScrollState(); val y = rememberScrollState()
                    if (row == pager.currentPage) SideEffect {
                        mover = { _, by -> x.dispatchRawDelta(by.x); y.dispatchRawDelta(by.y) }
                        pinch = { center, by, pan ->
                            val old = book.zoom; val next = (old * by).coerceIn(1f, MAX_READ_ZOOM); val k = next / old - 1
                            book.zoom = next
                            x.dispatchRawDelta((x.value + center.x) * k - pan.x); y.dispatchRawDelta((y.value + center.y) * k - pan.y)
                        }
                    }
                    val zoomed = book.zoom > 1f
                    Box(Modifier.padding(top = lift).fillMaxSize().then(if (zoomed) Modifier.verticalScroll(y, !pinned).horizontalScroll(x, !pinned) else Modifier), Alignment.Center) {
                        Box(Modifier.padding(gap / 2)) { doc.sheets.getOrNull(row)?.let { s -> ReadPage(r, s, raw(s.page, minOf(roomW - gap, (room - gap) * shape(s.page)) * book.zoom), hits[s.page.id].orEmpty(), taps) } }
                    }
                }
            }
        }
        if (phone && LocalPane.current == null) {
            SideEffect { book.phonePaper.pinch = { c, by, pan -> pinch?.invoke(c, by, pan) } }
            PhonePaperLayer(book, when (r.tool) { ReadTool.PEN, ReadTool.ERASER -> true; ReadTool.HAND -> false; else -> null }, if (r.full) 0.dp else top, 56.dp, always = false)
        }
        if (r.ribbon && (doc.sheets.size > 1 || doc.sheets[0].marks.isNotEmpty())) MarkStrip(r, doc, Modifier.align(Alignment.CenterEnd).padding(top = if (r.full) 0.dp else top, end = if (phone) 0.dp else 9.dp), { if (layout != ReadLayout.SCROLL && book.zoom <= 1f && r.tool == ReadTool.HAND) { r.step(1); true } else false }, seen, layout != ReadLayout.SCROLL) { f ->
            val at = f * doc.sheets.size; val i = at.toInt().coerceIn(doc.sheets.indices); r.pick = null
            r.go(i, (at - i - .3f).takeIf { it > 0f && layout == ReadLayout.SCROLL })
        }
    }
}

private val Sepia = ColorMatrix(floatArrayOf(
    .723f, .313f, .077f, 0f, 0f, .142f, .842f, .068f, 0f, 0f, .111f, .218f, .612f, 0f, 0f, 0f, 0f, 0f, 1f, 0f))
private val Night = ColorMatrix(floatArrayOf(
    .436f, -1.087f, -.109f, 0f, 224.4f, -.324f, -.327f, -.109f, 0f, 224.4f, -.324f, -1.087f, .651f, 0f, 224.4f, 0f, 0f, 0f, 1f, 0f))

internal fun Modifier.tone(tone: Tone): Modifier {
    if (tone == Tone.LIGHT) return this
    val paint = Paint().apply { colorFilter = ColorFilter.colorMatrix(if (tone == Tone.SEPIA) Sepia else Night) }
    return drawWithContent { drawIntoCanvas { it.withSaveLayer(androidx.compose.ui.geometry.Rect(Offset.Zero, size), paint) { drawContent() } } }
}

/** 교재 한 쪽. [width]는 돌리기 전의 폭이다. 단으로 나눠 같은 쪽을 여러 번 놓을 때는 [part]다 */
@Composable
internal fun ReadPage(r: Reader, sheet: Sheet, width: Dp, hits: List<PaperBox>, taps: PageTaps, part: Boolean = false) {
    val book = r.book; val page = sheet.page; val shown = remember(sheet, r.look.on, r.look.off, r.ownTints) { r.look.trim(sheet, r.ownTints) }
    val scale = PageScale(with(LocalDensity.current) { width.toPx() } / page.width)
    val height = width * (page.height / page.width)
    val turned = r.turn % 180 != 0
    val ink = remember(page.id) { PageInk() }
    LaunchedEffect(page.id) { r.read(page) }
    val mine = remember { arrayOfNulls<LayoutCoordinates>(1) }
    DisposableEffect(page.id) { onDispose { if (r.frames[page.id] === mine[0]) r.frames.remove(page.id); book.phonePaper.frames.remove(page.id) } }
    val drawing = r.tool == ReadTool.PEN || r.tool == ReadTool.ERASER
    val live = remember { mutableStateListOf<InkPoint>() }
    val soft = !LocalFrontBuffer.current
    @Suppress("RestrictedApi")
    val pens = remember(soft) { if (soft) CanvasStrokeRenderer.create(forcePathRendering = true) else CanvasStrokeRenderer.create() }
    val matrix = remember(scale.pixelsPerPoint) { android.graphics.Matrix().apply { setScale(scale.pixelsPerPoint, scale.pixelsPerPoint) } }
    val index = page.position
    Box(Modifier.size(if (turned) height else width, if (turned) width else height).shadow(2.dp).background(if (r.tone == Tone.DARK) Color(0xFF1F1F1F) else PaperColors.sheet), Alignment.Center) {
        Box(Modifier.requiredSize(width, height).graphicsLayer { rotationZ = r.turn.toFloat() }.testTag(page.id)
            .onGloballyPositioned { mine[0] = it; if (!part || r.frames[page.id]?.isAttached != true) r.frames[page.id] = it; r.moved++
                if (book.phone && !part && r.turn == 0) book.phonePaper.frames[page.id] = androidx.compose.ui.geometry.Rect(it.positionInRoot(), Size(it.size.width.toFloat(), it.size.height.toFloat())) }
            .then(if (part) Modifier.pointerInput(page.id) { awaitEachGesture { awaitFirstDown(false, PointerEventPass.Initial); mine[0]?.let { r.frames[page.id] = it } } } else Modifier)
            .semantics { contentDescription = "${index + 1}쪽" }
            .motionEventSpy { r.sideButton = it.buttonState and android.view.MotionEvent.BUTTON_STYLUS_PRIMARY != 0 }
            .readInput(r, sheet, scale, live, taps)
            .lendInk(r).let { m -> with(ink) { m.inkInput(page.id, scale, book) { r.tool != ReadTool.PEN && r.tool != ReadTool.ERASER } } }.clipToBounds()) {
            CompositionLocalProvider(LocalFrontBuffer provides (LocalFrontBuffer.current && r.tone == Tone.LIGHT && r.turn == 0)) {
                Box(Modifier.matchParentSize().tone(r.tone).background(PaperColors.sheet)) {
                    if (page.pdfId != null) PdfBackground(page, width, false, book, ink)
                    else Canvas(Modifier.matchParentSize()) { drawPaper(page.paper, page.paperColor, page.width, page.height, page.paperData) }
                    ink.Content(this, book, r.reshaping?.let { x -> if (sheet.marks.any { it.id == x }) sheet.copy(marks = sheet.marks.filter { it.id != x }) else null } ?: shown, scale, book.picked?.items?.takeIf { r.tool == ReadTool.PEN && book.ink.lasso && book.picked?.pageId == page.id }, drawing, rubs = true) { e -> PaperElement(e, page, scale, book, true, ink) }
                    if (live.isNotEmpty()) Canvas(Modifier.matchParentSize()) {
                        // 떼면 남을 획을 그대로 그린다. 손을 뗄 때 모양이 바뀌지 않는다
                        scale(scale.pixelsPerPoint, pivot = Offset.Zero) { r.markStroke(sheet, live.toList()).trace().draw(drawContext.canvas.nativeCanvas, pens, matrix) }
                    }
                    // 줄에 맞춰 칠하는 중에도 칠해질 모습으로 보인다
                    r.brushing?.takeIf { it.pageId == page.id }?.let { m -> Canvas(Modifier.matchParentSize()) { scale(scale.pixelsPerPoint, pivot = Offset.Zero) { drawContext.canvas.nativeCanvas.drawMarks(page, listOf(m)) } } }
                }
            }
            TableLayer(book, sheet, scale, kr.itda.ui.Light.view, kr.itda.ui.Light.viewB)
            val clips = r.clips[page.id].orEmpty(); val parts = taps.parts(page.id)
            val pick = r.pick?.takeIf { it.pageId == page.id }
            Canvas(Modifier.matchParentSize()) { overlay(page, scale, clips, parts, hits, pick, r.flash?.takeIf { it.pageId == page.id }, r.picking) }
            r.board?.let { b -> val on = r.bookId?.let { id -> sheet.marks.filter { b.of(id, it) != null } }.orEmpty(); val c = LocalPalette.current.tabs[4]
                if (on.isNotEmpty()) Canvas(Modifier.matchParentSize()) { val k = scale.pixelsPerPoint; val u = page.unit * k; for (m in on) for (x in m.boxes) drawLine(c, Offset(x.x * k, (x.y + x.h) * k + 2.5f * u), Offset((x.x + x.w) * k, (x.y + x.h) * k + 2.5f * u), 1.6f * u) } }
            Covers(r, sheet, scale.pixelsPerPoint)
            r.lens?.takeIf { it.first == page.id && r.turn == 0 && r.glass }?.let { (_, spot) ->
                val now by rememberUpdatedState(spot)
                Box(Modifier.matchParentSize().magnifier({ now }, { now - Offset(0f, 82.dp.toPx()) }, zoom = 1.5f, size = androidx.compose.ui.unit.DpSize(210.dp, 62.dp), cornerRadius = 18.dp, elevation = 6.dp))
            }
            val on = page.bookmark != null
            Box(Modifier.align(Alignment.TopEnd).size(48.dp).tap { r.bookmark(index) }.semantics { contentDescription = "${index + 1}쪽 책갈피"; stateDescription = if (on) "꽂음" else "안 꽂음" }) {
                Canvas(Modifier.align(Alignment.TopEnd).padding(end = 12.dp).size(19.dp, 29.dp)) { ribbon(if (on) Clipped else Color.Black.copy(alpha = if (r.tone == Tone.DARK) .4f else .11f)) }
            }
        }
    }
}

internal fun DrawScope.ribbon(color: Color) {
    val x = size.width / 20f; val y = size.height / 30f
    drawPath(Path().apply { moveTo(2 * x, 0f); lineTo(18 * x, 0f); lineTo(18 * x, 27 * y); lineTo(10 * x, 19 * y); lineTo(2 * x, 27 * y); close() }, color)
}

private val noteSign by lazy { PathParser().parsePathString(Glyph.NOTE.d).toPath() }
private val tieSign by lazy { PathParser().parsePathString(Glyph.TIE.d).toPath() }

private fun DrawScope.overlay(page: Page, s: PageScale, clips: List<Clip>, parts: List<TiedPart>, hits: List<PaperBox>, pick: Pick?, flash: Flash?, live: Boolean = false) {
    val k = s.pixelsPerPoint; val u = page.unit * k
    fun PaperBox.at(grow: Float = 0f) = Offset(x * k - grow, y * k - grow) to Size(w * k + 2 * grow, h * k + 2 * grow)
    fun dash(b: PaperBox, c: Color) { val (o, z) = b.at(); drawRoundRect(c, o, z, CornerRadius(4 * u), style = Outline(1.2f * u, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4 * u, 3 * u)))) }
    fun badge(x: Float, y: Float, c: Color, sign: Path) {
        drawCircle(c, 7.6f * u, Offset(x * k, y * k))
        translate(x * k - 4.8f * u, y * k - 4.8f * u) { scale(.4f * u, Offset.Zero) { drawPath(sign, Color.White, style = Outline(2.6f, cap = StrokeCap.Round, join = StrokeJoin.Round)) } }
    }
    val boxes = clips.map { it.box(page) }
    boxes.forEach { dash(it, Clipped) }
    val tied = parts.mapNotNull { x -> decodeArea(x.area).takeIf { it.isNotEmpty() }?.around() }
    tied.forEach { t -> if (boxes.none { close(it, t, 10 * page.unit) }) dash(t, TiedTo) }
    // 쪽을 통째로 가져갔으면 표가 쪽 안에 보이게 들인다
    boxes.forEach { badge(maxOf(it.x, 10 * page.unit), maxOf(it.y, 10 * page.unit), Clipped, noteSign) }
    parts.forEach { x -> decodeArea(x.area).takeIf { it.isNotEmpty() }?.around()?.let { b ->
        badge(b.x + b.w, b.y, TiedTo, tieSign)
        // 여러 곳에서 쓰면 몇 곳인지 적는다
        if (x.count > 1) {
            val c = Offset((b.x + b.w) * k + 8.5f * u, b.y * k - 6.5f * u)
            drawCircle(Color.White, 5.6f * u, c); drawCircle(TiedTo, 5.6f * u, c, style = Outline(1.1f * u))
            drawContext.canvas.nativeCanvas.drawText("${x.count}", c.x, c.y + 2.9f * u, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF2F7A5A.toInt(); textSize = 8.2f * u; textAlign = android.graphics.Paint.Align.CENTER; isFakeBoldText = true })
        }
    } }
    for (h in hits) { val (o, z) = h.at(2 * u); drawRoundRect(Color(0x47FF9D2E), o, z, CornerRadius(3 * u)); drawRoundRect(Color(0xFFD9720A), o, z, CornerRadius(3 * u), style = Outline(1.4f * u)) }
    if (flash != null) drawRoundRect(Chosen.copy(alpha = .3f), Offset(flash.x * k, flash.y * k), Size(flash.w * k, flash.h * k), CornerRadius(4 * u))
    if (pick == null || pick.boxes.isEmpty()) return
    when {
        pick.mark != null && pick.from == null -> { val (o, z) = pick.boxes.around().at(4 * u); drawRoundRect(Chosen, o, z, CornerRadius(5 * u), style = Outline(1.6f * u)) }
        pick.loop.isNotEmpty() -> lassoLine(pick.loop, k, Chosen, live, 1.6f * u)
        pick.box -> { val (o, z) = pick.boxes[0].at(); drawRoundRect(Chosen.copy(alpha = .1f), o, z, CornerRadius(4 * u)); drawRoundRect(Chosen, o, z, CornerRadius(4 * u), style = Outline(1.6f * u)) }
        else -> {
            if (pick.mark == null) for (b in pick.boxes) { val (o, z) = b.at(); drawRect(Chosen.copy(alpha = .26f), o, z) }
            val a = pick.boxes.first(); val z = pick.boxes.last()
            drawLine(Chosen, Offset(a.x * k, a.y * k - 2 * u), Offset(a.x * k, (a.y + a.h) * k + 2 * u), 1.8f * u)
            drawLine(Chosen, Offset((z.x + z.w) * k, z.y * k - 2 * u), Offset((z.x + z.w) * k, (z.y + z.h) * k + 2 * u), 1.8f * u)
            for (e in pick.ends(page)) { drawCircle(Color.White, 7.6f * u, Offset(e.x * k, e.y * k)); drawCircle(Chosen, 6.4f * u, Offset(e.x * k, e.y * k)) }
        }
    }
}
private fun close(a: PaperBox, b: PaperBox, d: Float) = kotlin.math.abs(a.x - b.x) < d && kotlin.math.abs(a.y - b.y) < d && kotlin.math.abs(a.w - b.w) < d && kotlin.math.abs(a.h - b.h) < d

/** 고른 글 양끝의 손잡이 */
private fun Pick.ends(page: Page): List<Point> = if (box || mark != null && from == null || boxes.isEmpty()) emptyList() else listOf(boxes.first().let { Point(it.x, it.y - 5 * page.unit) }, boxes.last().let { Point(it.x + it.w, it.y + it.h + 6 * page.unit) })
private fun PaperBox.has(p: Point, pad: Float = 0f) = p.x >= x - pad && p.x <= x + w + pad && p.y >= y - pad && p.y <= y + h + pad

/** [page]의 끝이 보일 때까지만 옮긴다. 다음 쪽으로 넘어가지 않는다 */
internal fun androidx.compose.foundation.lazy.LazyListState.glide(across: androidx.compose.foundation.ScrollState, page: String, by: Offset) {
    if (by.x != 0f) across.dispatchRawDelta(by.x)
    val i = layoutInfo; val at = i.visibleItemsInfo.find { it.key.toString().endsWith(page) } ?: return
    val down = at.offset + at.size - (i.viewportEndOffset - i.afterContentPadding)
    val y = if (by.y > 0) minOf(by.y, down.toFloat()).coerceAtLeast(0f) else maxOf(by.y, minOf(at.offset, 0).toFloat()); if (y != 0f) dispatchRawDelta(y)
}

/** 펜 단추를 누른 S펜이나 펜 뒤쪽의 지우개다. 무엇을 쥐었든 지운다 */
private fun rubs(r: Reader, down: PointerInputChange) = down.type == PointerType.Eraser || down.type == PointerType.Stylus && r.sideButton && r.root.ink.penButton.erases

/** 필통의 펜을 빌려 쓰는 동안만 상태를 맞춘다. 옆에 편 공책의 도구는 그대로 둔다 */
private fun Modifier.lendInk(r: Reader) = pointerInput(r) {
    val ink = r.root.ink
    awaitEachGesture {
        val down = awaitFirstDown(false, PointerEventPass.Initial)
        // 손, 형광펜, 발췌에서는 펜 단추나 펜 뒤쪽의 지우개로 지울 때만 빌린다
        if (r.tool != ReadTool.PEN && r.tool != ReadTool.ERASER) {
            while (!rubs(r, down)) { val e = awaitPointerEvent(PointerEventPass.Initial); val c = e.changes.find { it.id == down.id }; if (c?.pressed != true || c.uptimeMillis - down.uptimeMillis > PEN_LATE_BUTTON_MS) return@awaitEachGesture }
        }
        val old = listOf(ink.erasing, ink.lasso, ink.shapes, ink.text, ink.laser)
        val erase = r.tool == ReadTool.ERASER
        ink.erasing = erase; ink.text = false; if (erase || r.tool != ReadTool.PEN) { ink.lasso = false; ink.shapes = false; ink.laser = false } else ink.viewer = true
        val off = erase || r.tool != ReadTool.PEN
        r.pick = null; r.panel = false
        do { val e = awaitPointerEvent(PointerEventPass.Final) } while (e.changes.any { it.pressed })
        // 지운 뒤 펜으로 돌아가게 해 두었으면 문서에서도 그렇게 한다
        val back = erase && r.penned && ink.backToPen && !ink.erasing
        ink.erasing = old[0]; ink.text = old[3]; if (off) { ink.lasso = old[1]; ink.shapes = old[2]; ink.laser = old[4] }
        if (back) r.take(ReadTool.PEN)
    }
}

/**
 * 고르기. 이동일 때 손가락과 S펜은 밀면 넘기고 길게 누르면 고른다. 마우스는 바로 고른다.
 * 글자 위에서 시작하면 글, 아니면 네모다.
 */
@Composable
private fun Modifier.readInput(r: Reader, now: Sheet, size: PageScale, live: MutableList<InkPoint>, taps: PageTaps): Modifier {
    val sheet by rememberUpdatedState(now); val scale by rememberUpdatedState(size); val doors by rememberUpdatedState(taps)
    val haptic = LocalHapticFeedback.current
    val id = now.page.id
    return pointerInput(id) {
        fun at(o: Offset) = Point(scale.points(o.x).coerceIn(0f, sheet.page.width), scale.points(o.y).coerceIn(0f, sheet.page.height))
        fun root(o: Offset) = r.frames[id]?.takeIf { it.isAttached }?.let { c -> var top = c; while (true) top = top.parentLayoutCoordinates ?: break; top.localPositionOf(c, o) }

        fun under(p: Point): Highlight? { val pad = 4 * sheet.page.unit; return sheet.marks.lastOrNull { m -> m.boxes.any { it.has(p, pad) } || m.memo.isNotEmpty() && m.memoSpot(sheet.page).let { b -> p.x in b.left - pad..b.right + pad && p.y in b.top - pad..b.bottom + pad } } }

        fun tap(o: Offset) {
            val p = at(o); val u = sheet.page.unit
            if (r.pick != null) { r.pick = null; return }
            if (r.book.tables.tap(id, InkPoint(p.x, p.y))) return
            if (r.uncover(sheet, p)) return
            val near = maxOf(18 * u, scale.points(20.dp.toPx()))
            r.clips[id].orEmpty().firstOrNull { c -> c.box(sheet.page).let { hypot(p.x - it.x, p.y - it.y) < near } }?.let { return doors.clip(it) }
            doors.parts(id).firstOrNull { x -> decodeArea(x.area).takeIf { it.isNotEmpty() }?.around()?.let { hypot(p.x - it.x - it.w, p.y - it.y) < near } == true }?.let { return it.go() }
            // 판에 카드가 있는 글을 누르면 그 카드로 간다. 색과 지우기는 꾹 누르면 나온다
            under(p)?.let { m -> r.board?.let { b -> r.bookId?.let { b.of(it, m) }?.let { return b.show(it) } }; return r.choose(m) }
            if (r.frames[id]?.let { doors.edge(it, o) } == true) return
            if (r.full) return r.immerse(false)
        }

        /** 닿은 바로 뒤에 펜 단추가 눌렸다. 하던 것을 그만두고 지운다 */
        fun AwaitPointerEventScope.late(down: PointerInputChange, c: PointerInputChange) = c.pressed && c.uptimeMillis - down.uptimeMillis <= PEN_LATE_BUTTON_MS && rubs(r, down)

        /** 손을 뗄 때까지 따라간다. 두 손가락이 되면 그만둔다 */
        suspend fun AwaitPointerEventScope.follow(down: PointerInputChange, /** 화면 끝까지 끌면 쪽이 따라 움직인다 */ roll: Boolean = false, /** 지나온 자리를 빠짐없이 받는다 */ all: Boolean = false, move: (Offset) -> Unit): Offset? {
            val start = if (roll) root(down.position) else null; var hold = start; var near = false
            while (true) {
                val e = if (near) withTimeoutOrNull(16) { awaitPointerEvent() } else awaitPointerEvent()
                if (e == null) {
                    near = r.glide?.invoke(id, start!!, hold!!) == true
                    r.frames[id]?.takeIf { it.isAttached }?.let { move(it.localPositionOf(it.root(), hold!!)) }; continue
                }
                val c = e.changes.find { it.id == down.id } ?: return null
                if (late(down, c)) return null
                if (e.changes.count { it.pressed } > 1 && e.changes.none { it.isPen() }) return null
                if (!c.pressed) return if (c.isConsumed) null else c.position.also { c.consume() }
                if (all) c.trail().forEach(move) else move(c.position); e.changes.forEach { it.consume() }
                if (start != null) { hold = root(c.position) ?: hold; near = r.glide?.invoke(id, start, hold!!) == true }
            }
        }

        /** [from]부터 손가락 자리까지. 낱말 단위로 늘고, 손잡이로 끌 때([exact])는 글자 하나씩이다. [shift]는 손잡이와 글자 사이의 거리다 */
        suspend fun AwaitPointerEventScope.text(down: PointerInputChange, from: Spot, exact: Boolean = false, shift: Offset = Offset.Zero, old: Highlight? = null): Boolean {
            val text = r.texts[id] ?: return false; var last: Pick? = null; val seed = r.pick?.seed; val touch = down.type == PointerType.Touch
            fun show(o: Offset) {
                val q = o + shift; val to = text.near(at(q), from) ?: return
                val (a, b) = if (exact) minOf(from, to) to maxOf(from, to) else text.words(from, to)
                if (last?.from != a || last?.to != b) {
                    if (last != null && touch) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    val t = text.letters(a, b); last = Pick(id, t.boxes, t.text, old?.id, a, b, seed = if (exact) seed else from); r.pick = last
                    if (old != null) { r.reshaping = old.id; r.brushing = old.copy(area = t.boxes.encodeArea()) }
                }
                if (touch) r.lens = id to Offset(q.x, text.rows[to.row].let { row -> scale.screen((row[to.cell].top + row[to.cell].bottom) / 2) })
            }
            r.picking = true; show(down.position)
            return try { val ok = follow(down, true, move = ::show) != null; if (old != null) { if (ok) last?.let { r.reshape(old, it) } else r.choose(old) }; ok }
            finally { r.picking = false; r.lens = null; r.reshaping = null; if (old != null) r.brushing = null }
        }
        /** 형광펜으로 글을 따라 칠한다. 손잡이 없이 칠해질 모습만 보인다 */
        suspend fun AwaitPointerEventScope.brush(down: PointerInputChange, from: Spot, style: MarkStyle): Highlight? {
            val text = r.texts[id] ?: return null; var last: Pick? = null; var made: Highlight? = null; val touch = down.type == PointerType.Touch
            fun show(o: Offset) { val to = text.near(at(o), from) ?: return; val t = if (touch && r.letters) text.letters(from, to) else text.pick(from, to)
                if (touch) { if (last != null && last?.boxes != t.boxes) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); r.lens = id to Offset(o.x, scale.screen(text.rows[to.row][to.cell].let { (it.top + it.bottom) / 2 })) }
                last = Pick(id, t.boxes, t.text, from = from, to = to); r.brushing = Highlight(pageId = id, style = style, tint = r.shade, area = t.boxes.encodeArea()) }
            r.picking = true; show(down.position)
            try { if (follow(down, true, move = ::show) != null) last?.let { made = r.mark(it, style) } } finally { r.picking = false; r.brushing = null; r.lens = null }
            return made
        }
        suspend fun AwaitPointerEventScope.box(down: PointerInputChange): Boolean {
            val a = at(down.position); r.picking = true; val free = r.tool == ReadTool.CLIP && r.cutFree; val line = arrayListOf(InkPoint(a.x, a.y))
            fun show(o: Offset) { val b = at(o); if (free) { if (line.last().let { it.x != b.x || it.y != b.y }) line += InkPoint(b.x, b.y); if (line.size > 2) r.pick = Pick(id, listOf(inkBounds(line)), box = true, loop = line.toList()) } else r.pick = Pick(id, listOf(PaperBox(minOf(a.x, b.x), minOf(a.y, b.y), kotlin.math.abs(a.x - b.x), kotlin.math.abs(a.y - b.y))), box = true) }
            try {
                val ok = follow(down, true, free, ::show) != null
                val b = r.pick?.boxes?.firstOrNull(); val least = 12 * sheet.page.unit
                if (!ok || b == null || b.w < least || b.h < least) { r.pick = null; return false }
                val text = r.texts[id]
                // 네모 안의 글은 이름표와 찾기에 쓴다
                val loop = line.thinned().takeIf { free }.orEmpty()
                r.pick = r.pick?.copy(text = text?.inside(b, if (free) Lasso(loop) else null).orEmpty(), loop = loop)
                return true
            } finally { r.picking = false }
        }
        suspend fun AwaitPointerEventScope.select(down: PointerInputChange) {
            val p = at(down.position); val text = r.texts[id]
            r.pick = null
            val from = if (text?.on(p) == true) text.near(p) else null
            if (from != null) { if (!text(down, from)) r.pick = null } else box(down)
        }

        /** 움직일 때까지 기다렸다가 그 자리를 준다. 손을 떼면 누른 것이다 */
        suspend fun AwaitPointerEventScope.wait(down: PointerInputChange, slop: Float): Offset? {
            while (true) {
                val e = awaitPointerEvent()
                val c = e.changes.find { it.id == down.id } ?: return null
                if (late(down, c) || e.changes.count { it.pressed } > 1 || c.isConsumed) return null
                if (!c.pressed) { c.consume(); tap(c.position); return null }
                if ((c.position - down.position).getDistance() > slop) return c.position
            }
        }

        /** 손을 뗄 때까지 지나간 자리의 표시를 지운다 */
        suspend fun AwaitPointerEventScope.rub(down: PointerInputChange, from: Offset) {
            if (Erase.MARKER !in r.root.ink.erases) return
            fun rub(o: Offset) { under(at(o))?.let { m -> r.book.mark(id) { l -> l.filter { it.id != m.id } } } }
            rub(from)
            do { val e = awaitPointerEvent(); e.changes.find { it.id == down.id }?.let { rub(it.position) } } while (e.changes.any { it.pressed })
        }

        suspend fun AwaitPointerEventScope.act(down: PointerInputChange) {
            val tool = r.tool
            val direct = down.type != PointerType.Touch
            val free = r.root.ink.finger
            if (tool == ReadTool.ERASER || rubs(r, down)) { if (direct || free) rub(down, down.position); return }
            if (tool == ReadTool.PEN) {
                // 필기는 필통의 펜이 맡는다. 단추가 조금 늦게 눌리는 것만 본다
                if (down.type == PointerType.Stylus) while (true) { val c = awaitPointerEvent().changes.find { it.id == down.id }; if (c?.pressed != true || c.uptimeMillis - down.uptimeMillis > PEN_LATE_BUTTON_MS || late(down, c)) break }
                return
            }
            if (down.isConsumed) return
            // 색을 고르는 창은 칠하기 시작하면 접힌다
            if (r.panel) { r.panel = false; if (tool != ReadTool.HIGHLIGHT) { down.consume(); return } }
            val p = at(down.position); val u = sheet.page.unit
            val any = r.pick?.takeIf { it.pageId == id }; val pick = any?.takeIf { it.mark == null }
            val slop = if (direct) 4.dp.toPx() else viewConfiguration.touchSlop
            // 양끝 손잡이
            val grips = any?.ends(sheet.page).orEmpty(); val reach = maxOf(16 * u, scale.points(24.dp.toPx()))
            val grip = grips.indices.minByOrNull { hypot(grips[it].x - p.x, grips[it].y - p.y) }?.takeIf { hypot(grips[it].x - p.x, grips[it].y - p.y) < reach } ?: -1
            if (grip >= 0 && any?.from != null && any.to != null) {
                down.consume()
                val first = minOf(any.from, any.to); val last = maxOf(any.from, any.to)
                // 손잡이는 글자 바깥에 있으므로 그 글자의 안쪽을 가리키게 옮겨 잡는다
                val box = if (grip == 0) any.boxes.first() else any.boxes.last(); val inside = minOf(box.w / 3, box.h * .3f)
                val aim = Offset(scale.screen(if (grip == 0) box.x + inside else box.x + box.w - inside), scale.screen(box.y + box.h / 2))
                text(down, if (grip == 0) last else first, true, aim - down.position, r.marked(any))
                return
            }
            // 고른 곳을 잡아끌면 공책 위에 놓을 수 있다
            if (pick != null && r.showsNote && pick.boxes.any { it.has(p, 3 * u) }) {
                down.consume(); var far = false
                val end = follow(down) { o -> if (!far && (o - down.position).getDistance() > slop) far = true; if (far) { r.picking = true; r.carry(root(o)) } }
                r.picking = false; r.carry(null)
                if (far && end != null) root(end)?.let { r.dropped?.invoke(pick, it) }
                return
            }
            // 고른 표를 손가락으로 훑으면 칸들을 고른다
            if (tool == ReadTool.HAND && r.book.tables.holds(id, InkPoint(p.x, p.y))) {
                down.consume(); val desk = r.book.tables; var far = false
                val end = follow(down) { o -> if (far || (o - down.position).getDistance() > slop) { far = true; val q = at(o); desk.sweep(InkPoint(p.x, p.y), InkPoint(q.x, q.y)) } }
                if (!far && end != null) tap(end)
                return
            }
            val held = tool == ReadTool.HAND && down.type != PointerType.Mouse || tool == ReadTool.HIGHLIGHT && !direct && !free
            if (held) {
                var ended = false
                withTimeoutOrNull(420) { wait(down, viewConfiguration.touchSlop); ended = true }
                if (ended) return
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                // 이미 칠한 글을 꾹 누르면 새로 칠하지 않고 손잡이가 나온다
                under(p)?.takeIf { tool == ReadTool.HAND && r.board != null || it.style != MarkStyle.BOX && (tool == ReadTool.HAND || r.way == MarkWay.FIT || r.way == MarkWay.UNDER) && r.texts[id]?.ends(it.boxes) != null }?.let { m -> down.consume(); r.picking = true; var far = false; var end: Offset? = null
                    // 이음판을 나란히 폈으면 그대로 끌어다 놓을 수 있다
                    try { if (r.board != null) r.choose(m); end = follow(down) { o -> if (r.board != null && (far || (o - down.position).getDistance() > slop)) { far = true; r.carry(root(o)) } } } finally { r.picking = false; r.carry(null); if (!far) r.choose(m) else { val x = r.pick; r.pick = null; if (x != null) end?.let(::root)?.let { r.dropped?.invoke(x, it) } } }; return }
                if (tool == ReadTool.HAND) { select(down); return }
            }
            down.consume()
            when (tool) {
                ReadTool.HAND -> if (wait(down, slop) != null) select(down)
                ReadTool.CLIP -> {
                    // 오리지 않고 톡 누르면 네모와 올가미를 고르는 줄도 닫힌다. 이어 오리는 중에는 두고 기다린다
                    if (wait(down, slop) == null) { val c = currentEvent.changes.find { it.id == down.id }; if (c != null && !c.pressed && currentEvent.changes.none { it.pressed } && r.pick == null && r.pieces.isEmpty() && r.tool == ReadTool.CLIP) r.take(ReadTool.HAND); return }
                    r.pick = null; if (box(down)) r.take(ReadTool.HAND, keep = true) else if (r.full) r.immerse(false) }
                ReadTool.HIGHLIGHT -> {
                    // 줄 첫머리나 줄 사이의 빈 곳에서 시작해도 옆으로 그으면 그 줄을 칠한다
                    var aside = false
                    if (!held) { val o = wait(down, slop) ?: return; aside = abs(o.x - down.position.x) > abs(o.y - down.position.y) * 1.5f }
                    r.pick = null
                    val way = r.way; val text = r.texts[id]; val from = if ((way == MarkWay.FIT || way == MarkWay.UNDER) && (text?.on(p) == true || aside && text?.beside(p) == true)) text?.near(p) else null
                    if (from != null) brush(down, from, if (way == MarkWay.UNDER) MarkStyle.LINE else MarkStyle.FILL)?.let { if (held) r.choose(it) }
                    // 손가락으로 꾹 눌렀는데 글이 아니면, 글에 맞춰 칠하는 중에는 아무것도 칠하지 않는다
                    else if (held && (way == MarkWay.FIT || way == MarkWay.UNDER) && text?.beside(p) == true) follow(down) {}
                    else {
                        fun add(o: Offset) { val q = at(o); if (way == MarkWay.LINE || way == MarkWay.UNDER) { if (live.size > 1) live.removeAt(live.lastIndex); val a = live.firstOrNull(); val end = if (a == null) InkPoint(q.x, q.y) else straightEnd(a, InkPoint(q.x, q.y)); live += InkPoint(end.x, end.y, .5f, if (a == null) 0 else 8) } else live += InkPoint(q.x, q.y, .5f, if (live.isEmpty()) 0 else 8) }
                        add(down.position)
                        try {
                            if (follow(down, move = ::add) != null && live.size > 1) r.book.commitInk(id, sheet.activeId, emptyList(), listOf(r.markStroke(sheet, live.toList())))
                        } finally { live.clear() }
                    }
                }
                else -> {}
            }
        }

        awaitEachGesture {
            val down = awaitFirstDown(false); val rubbed = r.tool == ReadTool.ERASER || rubs(r, down)
            act(down)
            // 긋다가 단추가 눌려 그만두었으면 거기부터 지운다
            val c = currentEvent.changes.find { it.id == down.id }
            if (!rubbed && c != null && late(down, c)) { r.pick = null; rub(down, c.position) }
        }
    }
}

/**
 * 오른쪽 끝의 색 띠. 표시한 곳이 어디쯤인지 보인다. 누르면 가까운 표시로 가고, 표시에서 끌면 큰 목록에서 고른다.
 * 표시가 없는 곳에서 끌면 그 쪽을 미리 보다가 놓을 때 간다. 보이는 띠보다 넓게 눌린다
 */
@Composable
private fun MarkStrip(r: Reader, doc: Document, modifier: Modifier, tap: () -> Boolean, seen: () -> Pair<Float, Float>, paged: Boolean, go: (Float) -> Unit) = BoxWithConstraints(modifier.fillMaxHeight().padding(vertical = 4.dp)) {
    val p = LocalPalette.current; val n = doc.sheets.size.toFloat(); val haptic = LocalHapticFeedback.current
    val stops = r.stops(doc); val spots by rememberUpdatedState(stops.map { (it.index + it.at) / n })
    val visit by rememberUpdatedState { i: Int -> stops.getOrNull(i)?.let(r::visit); Unit }
    val move by rememberUpdatedState(go); val touch by rememberUpdatedState(tap); val pinned by rememberUpdatedState(r.book.pinned); val turning by rememberUpdatedState(paged)
    var held by remember { mutableStateOf<Float?>(null) }; var row by remember { mutableIntStateOf(-1) }
    val wide = r.tool == ReadTool.HAND && r.pick == null; val shape = remember(stops, wide) { StripShape(stops.map { (it.index + it.at) / n }, wide) }
    Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(44.dp).semantics { contentDescription = "쪽 위치"; stateDescription = "표시 ${stops.size}개" }.clip(shape).pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(); if (pinned) return@awaitEachGesture
            down.consume(); val y0 = down.position.y; var y = y0; val h = size.height.toFloat()
            // 넘겨 보는 문서에서는 오른쪽 끝을 누르면 다음 쪽이므로 더 바짝 눌러야 표시로 간다
            val start = spots.indices.minByOrNull { abs(spots[it] * h - y0) }?.takeIf { abs(spots[it] * h - y0) < (if (turning) 14.dp else 34.dp).toPx() } ?: -1
            var slid = false; var ok = false
            fun show() { if (start < 0) held = (y / h).coerceIn(0f, .999f) else { val i = (start + ((y - y0) / 26.dp.toPx()).roundToInt()).coerceIn(spots.indices); if (i != row) { if (row >= 0) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); row = i }; held = (y / h).coerceIn(0f, .999f) } }
            suspend fun AwaitPointerEventScope.next(): Boolean {
                val e = awaitPointerEvent(); val c = e.changes.find { it.id == down.id } ?: return false
                e.changes.forEach { it.consume() }; y = c.position.y; ok = !c.pressed; return c.pressed
            }
            try {
                var on = true
                // 260ms 머물거나 끌기 시작하면 목록이 뜬다
                val still = withTimeoutOrNull(260) { while (on && abs(y - y0) <= viewConfiguration.touchSlop) on = next(); true }
                if (on || still == null) { slid = true; show(); while (on && next()) show() }
                if (ok) { if (slid) { if (row >= 0) visit(row) else move((y / h).coerceIn(0f, .999f)) } else if (start >= 0) visit(start) else if (!touch()) move((y / h).coerceIn(0f, .999f)) }
            } finally { held = null; row = -1 }
        }
    })
    Canvas(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(44.dp)) {
        val (a, b) = held?.takeIf { row < 0 }?.let { val i = (it * n).toInt(); i / n to (i + 1) / n } ?: seen()
        drawRoundRect(if (held != null && row < 0) p.view.copy(alpha = .35f) else if (p.dark) Color(0x1FFFFFFF) else Color(0x14263040), Offset(size.width - 17.dp.toPx(), a * size.height), Size(16.dp.toPx(), maxOf(24.dp.toPx(), (b - a) * size.height)), CornerRadius(5.dp.toPx()))
        stops.forEachIndexed { i, s ->
            val y = (s.index + s.at) / n * size.height; val on = i == row || held == null && s.id == r.stopId
            if (s.box == null) drawCircle(Color(s.color), (if (on) 6 else 4).dp.toPx(), Offset(size.width - 16.dp.toPx(), y + 4.dp.toPx()))
            else { val w = (if (on) 22 else 14).dp.toPx(); val t = (if (on) 7 else 5).dp.toPx(); drawRoundRect(Color(s.color), Offset(size.width - 2.dp.toPx() - w, y - t / 2), Size(w, t), CornerRadius(t / 2)) }
        }
    }
    val f = held ?: return@BoxWithConstraints
    if (row >= 0) {
        val now = row.coerceIn(stops.indices); val from = (now - 3).coerceIn(0, maxOf(0, stops.size - 7)); val list = stops.subList(from, minOf(stops.size, from + 7)); val h = 48.dp * list.size + 12.dp
        Column(Modifier.align(Alignment.TopEnd).offset(x = (-52).dp, y = (maxHeight * f - h / 2).coerceIn(0.dp, maxOf(0.dp, maxHeight - h - 78.dp))).widthIn(max = 300.dp).fillMaxWidth().shadow(10.dp, RoundedCornerShape(16.dp)).background(p.sf).padding(6.dp)) {
            list.forEachIndexed { k, s -> val on = from + k == now
                Row(Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(11.dp)).background(if (on) p.viewB else Color.Transparent).padding(horizontal = 10.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
                    Box(Modifier.size(5.dp, 26.dp).background(Color(s.color), RoundedCornerShape(3.dp)))
                    T(s.text, if (on) 16.sp else 14.sp, Modifier.weight(1f), if (on) p.view else p.ink, if (on) FontWeight.Bold else FontWeight.Normal, 1); T("${s.index + 1}쪽", 12.sp, color = p.mut, lines = 1)
                } }
        }
        return@BoxWithConstraints
    }
    val i = (f * doc.sheets.size).toInt().coerceIn(doc.sheets.indices); val s = doc.sheets[i]; val w = 128.dp; val h = minOf(w * (s.page.height / s.page.width), 190.dp) + 44.dp
    val title = remember(i) { doc.sheets.take(i + 1).lastOrNull { !it.page.outline.isNullOrBlank() }?.page?.outline?.lines()?.lastOrNull { it.isNotBlank() }?.trim() }
    // 빨리 지나가는 쪽은 그리지 않는다
    val ready by produceState(false, i) { value = false; delay(70); value = true }
    Column(Modifier.align(Alignment.TopEnd).offset(x = (-52).dp, y = (maxHeight * f - h / 2).coerceIn(0.dp, maxOf(0.dp, maxHeight - h - 78.dp))).shadow(10.dp, RoundedCornerShape(12.dp)).background(p.sf).padding(8.dp).width(w)) {
        Box(Modifier.fillMaxWidth().height(h - 44.dp).background(PaperColors.sheet).clipToBounds()) { if (ready) key(s.page.id) { PaperSheet(s, r.book, w, preview = true) } }
        T("${i + 1}쪽", 15.sp, Modifier.padding(top = 5.dp), weight = FontWeight.Bold)
        T(title ?: "모두 ${doc.sheets.size}쪽", 12.sp, color = p.mut, lines = 1)
    }
}
/** 띠의 눌리는 자리. 끝의 22dp는 늘, 그 안쪽 22dp는 표시 옆에서만 눌린다. 글의 오른쪽 끝을 누를 자리를 남긴다 */
private class StripShape(val spots: List<Float>, val wide: Boolean) : androidx.compose.ui.graphics.Shape {
    override fun createOutline(size: Size, layoutDirection: androidx.compose.ui.unit.LayoutDirection, density: androidx.compose.ui.unit.Density): androidx.compose.ui.graphics.Outline = with(density) {
        val half = 22.dp.toPx(); val reach = 22.dp.toPx(); val rects = ArrayList<androidx.compose.ui.geometry.Rect>()
        if (wide) for (f in spots.sorted()) { val y = f * size.height; val a = maxOf(0f, y - reach); val b = minOf(size.height, y + reach); val l = rects.lastOrNull(); if (l != null && a <= l.bottom) rects[rects.lastIndex] = l.copy(bottom = maxOf(b, l.bottom)) else rects += androidx.compose.ui.geometry.Rect(0f, a, size.width - half, b) }
        androidx.compose.ui.graphics.Outline.Generic(Path().apply { addRect(androidx.compose.ui.geometry.Rect(size.width - half, 0f, size.width, size.height)); rects.forEach { addRect(it) } })
    }
}
