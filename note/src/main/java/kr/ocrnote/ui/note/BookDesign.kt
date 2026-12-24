package kr.ocrnote.ui.note

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.graphics.toArgb
import androidx.compose.material.icons.filled.Check
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import kr.ocrnote.data.*
import kr.ocrnote.core.note.PageSpec
import kr.ocrnote.core.note.PAGE_HEIGHT
import kr.ocrnote.core.note.PAGE_WIDTH
import kr.ocrnote.core.note.PaperSets
import kr.ocrnote.core.note.CoverShape
import kr.ocrnote.core.note.CoverShot
import kr.ocrnote.core.note.CornellTheme
import kr.ocrnote.core.note.LegalPaper
import kr.ocrnote.core.note.PlannerTheme
import kr.ocrnote.core.note.SetKind
import kr.ocrnote.core.note.SetOptions
import kr.ocrnote.ui.*

/** 이모지까지 붙은 이름 */
val Note.displayTitle get() = if (plainTitle.isBlank()) kr.itda.core.withEmoji(emoji, "제목 없음") else title
/** 이모지를 뺀 이름. 없으면 빈 글이다 */
internal val Note.plainTitle get() = kr.itda.core.withoutEmoji(title)
/** 이름이 없으면 첫 글을 이름처럼 보인다 */
fun Note.called(words: String?) = if (plainTitle.isBlank() && !words.isNullOrBlank()) kr.itda.core.withEmoji(emoji, words) else displayTitle
/** 이름 없는 노트의 첫 글 */
@Composable
internal fun NotesModel.words(): Map<String, String> { val l by firstWords.collectAsStateWithLifecycle(emptyMap()); return l }
/** 흰 표지의 왼쪽 줄 색. 노트마다 다르고 바뀌지 않는다 */
internal val Note.line get() = Cover.turns[id.hashCode().mod(Cover.turns.size)].spine
internal val Note.emoji get() = kr.itda.core.emojiOf(title)

internal enum class Cover(val key: String, val label: String, val color: Color) {
    SEA("plain", "바다", Color(0xFF8FB0D6)),
    MOSS("moss", "민트", Color(0xFF9CC9B8)),
    ROSE("rose", "체리", Color(0xFFE0A9B2)),
    SAND("sand", "레몬", Color(0xFFE6CF9A)),
    STRIPE("stripe", "라벤더", Color(0xFFB9ADD9)),
    DOT("dot", "크림", Color(0xFFF2F0EA)),
    GRID("grid", "하늘", Color(0xFFA9C5E4)),
    BAND("band", "연두", Color(0xFFBCD3A2)),
    ORANGE("orange", "오렌지", Color(0xFFE2B48A)),
    SUNSET("sunset", "노을", Color(0xFFEAC3B4)),
    LEAVES("leaves", "잎사귀", Color(0xFFDCE8D2)),
    CONFETTI("confetti", "색종이", Color(0xFFF2F0EA));

    val spine get() = androidx.compose.ui.graphics.lerp(color, Color.Black, .06f)

    companion object {
        /** 문서에서 일부러 고른 표지는 뒤에 느낌표가 붙는다([picked]) */
        fun find(key: String?) = entries.firstOrNull { it.key == key?.removeSuffix("!") } ?: SEA
        val turns = listOf(STRIPE, MOSS, SUNSET, GRID, ORANGE, ROSE, SAND, BAND, SEA)
        /** 예전에 가져온 문서는 모두 이 두 표지였다. 고른 적이 없는 것으로 보고 첫 쪽을 표지로 쓴다 */
        fun paged(key: String, book: Boolean) = key == "none" || book && (key == "plain" || key == "stripe")
        fun picked(key: String, book: Boolean) = if (key != "none" && paged(key, book)) "$key!" else key
    }
}

private val pastels = listOf(Cover.ROSE.color, Cover.GRID.color, Cover.BAND.color, Cover.SAND.color)

private fun DrawScope.pattern(style: Cover) {
    val w = size.width
    val h = size.height
    val white = Color.White.copy(.68f)
    val line = w * .008f
    when (style) {
        Cover.SEA -> drawRect(Brush.verticalGradient(listOf(style.color, Color(0xFFA9C5E4))))
        Cover.MOSS -> for (y in listOf(.68f * h, .75f * h)) {
            val wave = Path().apply {
                moveTo(0f, y)
                for (i in 0..1) {
                    val x = i * w / 2
                    cubicTo(x + .17f*w, y - .12f*h, x + .33f*w, y + .12f*h, x + .5f*w, y)
                }
            }
            drawPath(wave, white, style = Stroke(line * 2))
        }
        Cover.ROSE -> for (i in -10..8) {
            val x = w * i / 8
            drawLine(Color.White.copy(.24f), Offset(x, h), Offset(x + w, 0f), w * .035f)
        }
        Cover.SAND, Cover.DOT -> for (j in 0..8) for (i in 0..5) {
            val color = if (style == Cover.SAND) white else pastels[(i + j * 3) % 4]
            drawCircle(color, w * .027f, Offset((i + .3f + j % 2 * .5f) * w / 6, (j + .5f) * h / 9))
        }
        Cover.STRIPE, Cover.GRID -> {
            for (i in 1..9) drawLine(white, Offset(w*i/10, 0f), Offset(w*i/10, h), line)
            if (style == Cover.GRID) for (i in 1..14)
                drawLine(white, Offset(0f, w*i/10), Offset(w, w*i/10), line)
        }
        Cover.BAND -> drawRect(Color.White, Offset(0f, h * .43f), Size(w, h * .14f))
        Cover.ORANGE -> {
            drawCircle(Color(0xFFD99F6C), w * .62f, Offset(w, h))
            drawCircle(Cover.SAND.color, w * .49f, Offset.Zero)
            drawCircle(white, w * .26f, Offset(.12f*w, h))
        }
        Cover.SUNSET -> {
            drawRect(Brush.verticalGradient(listOf(style.color, Color(0xFFCFC4E2))))
            drawCircle(Color(0xFFF6E6BD), w * .19f, Offset(.64f*w, .66f*h))
        }
        Cover.LEAVES -> {
            val stem = Offset(.51f*w, .83f*h)
            for (angle in listOf(-52f, 0f, 52f)) rotate(angle, stem) {
                val leaf = Path().apply {
                    moveTo(stem.x, stem.y)
                    relativeCubicTo(-.14f*w, -.1f*w, -.11f*w, -.26f*w, 0f, -.4f*w)
                    relativeCubicTo(.11f*w, .14f*w, .14f*w, .3f*w, 0f, .4f*w)
                }
                drawPath(leaf, if (angle == 0f) Color(0xFF6FA98A) else Color(0xFF9CC08E))
            }
        }
        Cover.CONFETTI -> {
            val random = kotlin.random.Random(33)
            repeat(52) {
                val point = Offset(random.nextFloat()*w, random.nextFloat()*h)
                rotate(random.nextFloat()*180, point) {
                    drawRect(pastels[it % 4], point, Size(w * .025f, w * .066f))
                }
            }
        }
    }
}

/** 흰 표지의 왼쪽 줄 하나 */
@Composable
internal fun CoverLine(color: Color) = Box(Modifier.fillMaxHeight().fillMaxWidth(.055f).background(color))

/** 흰 표지 왼쪽 아래의 작은 이모지 */
@Composable
internal fun BoxWithConstraintsScope.CoverEmoji(emoji: String) {
    if (emoji.isEmpty()) return
    val size = with(androidx.compose.ui.platform.LocalDensity.current) { (maxWidth * .15f).toSp() }
    kr.itda.ui.T(emoji, size, Modifier.align(Alignment.BottomStart).padding(start = maxWidth * .11f, bottom = maxHeight * .035f), lines = 1)
}

@Composable
internal fun BookCover(key: String, title: String?, modifier: Modifier = Modifier, emoji: String = "", line: Color = Cover.SEA.spine) {
    val style = Cover.find(key)
    val shot = remember(key) { CoverShot.parse(key) }
    val white = key == "none" || shot != null && shot.shape != CoverShape.FULL
    // 책등 쪽은 조금만, 펼치는 쪽은 많이 둥글다
    val shape = RoundedCornerShape(4.dp, 10.dp, 10.dp, 4.dp)
    val label = RoundedCornerShape(8.dp)
    Box(modifier.aspectRatio(.77f).shadow(2.dp, shape).background(PaperColors.sheet, shape)) {
        Box(Modifier.matchParentSize().clip(shape).background(if (white) PaperColors.sheet else style.color)) {
            if (shot != null) CoverPhoto(shot)
            if (white) CoverLine(shot?.line?.let { Color(it) } ?: line)
            else Canvas(Modifier.matchParentSize()) {
                if (shot == null) pattern(style)
                drawRect(PaperColors.ink.copy(.15f), size = Size(size.width * .075f, size.height))
            }
            if (emoji.isNotEmpty()) BoxWithConstraints(Modifier.fillMaxSize()) {
                val size = with(androidx.compose.ui.platform.LocalDensity.current) { (maxWidth * .22f).toSp() }
                if (white) CoverEmoji(emoji) else kr.itda.ui.T(emoji, size, Modifier.padding(start = maxWidth * .13f, top = maxHeight * .06f), lines = 1)
            }
            if (title != null) BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                val compact = maxWidth < 86.dp
                Box(Modifier.fillMaxWidth(if (compact) .94f else .84f)
                    .offset(x = if (compact) 1.dp else 2.dp, y = maxHeight * .22f).softCard(8.dp)
                    .background(PaperColors.sheet, label).padding(horizontal = if (compact) 1.dp else 4.dp, vertical = 4.dp), contentAlignment = Alignment.Center) {
                    Text(title.ifBlank { "제목 없음" }, color = PaperColors.ink,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        style = MaterialTheme.typography.labelSmall, fontSize = 13.5.sp, lineHeight = 18.sp, letterSpacing = 0.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** 표지 고르기. [book]이면 표지 없음은 첫 쪽이다. 사진은 보일 자리와 모양을 먼저 정한다 */
@Composable
internal fun Covers(title: String?, key: String, grid: Boolean = false, book: Boolean = false, choose: (String) -> Unit) {
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) editing = "${CoverShot.PENDING}$uri"
    }
    val pick = { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
    val photo = CoverShot.parse(key) != null
    val options = Cover.entries
    editing?.let { now -> return PhotoCover(now, pick, { editing = null }) { editing = null; choose(it) } }
    val preview: @Composable (Int) -> Unit = { index ->
        if (index == 0) {
            // 지금 사진 표지이면 그 사진의 자리를 다시 고른다
            PreviewChoice(photo, { if (photo) editing = key else pick() }) {
                if (photo) BookCover(key, title, Modifier.fillMaxWidth())
                else Box(Modifier.fillMaxWidth().aspectRatio(.77f).background(MaterialTheme.colorScheme.surfaceContainer),
                    contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.AddPhotoAlternate, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Muted(if (photo) "사진 고치기" else "사진으로")
            }
        } else {
            val cover = options.getOrNull(index - 2); val value = cover?.key ?: "none"; val on = value == key.removeSuffix("!")
            PreviewChoice(on, { choose(value) }) {
                Box {
                    BookCover(value, title, Modifier.fillMaxWidth())
                    if (on) PreviewCheck()
                }
                Muted(cover?.label ?: if (book) "첫 쪽" else "표지 없음")
            }
        }
    }
    if (grid) BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = (maxWidth / 86.dp).toInt().coerceAtLeast(1)
        Column {
            (0..options.size + 1).chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { row.forEach { preview(it) } }
            }
        }
    } else {
        val state = androidx.compose.foundation.lazy.rememberLazyListState(if (photo || key == "none") 0 else Cover.find(key).ordinal + 1)
        LaunchedEffect(photo) { if (photo) state.scrollToItem(0) }
        androidx.compose.foundation.lazy.LazyRow(state = state) {
            items(options.size + 2) { preview(it) }
        }
    }
}

@Composable
private fun BoxScope.PreviewCheck() {
    Icon(Icons.Default.Check, "선택됨", Modifier.align(Alignment.TopEnd)
        .background(MaterialTheme.colorScheme.primary), tint = MaterialTheme.colorScheme.onPrimary)
}

private enum class Format(val label: String, val w: Float, val h: Float) {
    // 높이는 기기 화면 비율로 만들 때 정한다.
    SCREEN("이 기기 화면에 맞춤", PAGE_WIDTH, PAGE_HEIGHT),
    A4("A4", 595f, 842f), B5("B5", 499f, 709f), LETTER("레터", 612f, 792f), PHONE("폰 화면", 390f, 844f)
}

internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawPaper(paper: Paper, tint: Int, w: Float, h: Float, data: String? = null) {
    drawRect(Color(tint))
    val spec = if (paper == Paper.SET) PageSpec.parse(data) else null
    if (spec != null) {
        drawSetPage(spec, w, h)
        return
    }
    val color = if (tint == android.graphics.Color.BLACK) Color.Gray else PaperColors.rule
    val sx = size.width / w
    val sy = size.height / h
    val thickness = (if (paper == Paper.BOLD) 1.8f * sx else .6f * sx).coerceAtLeast(1f)
    paper.draw(w, h) { x, y, right, bottom ->
        val from = Offset(x * sx, y * sy)
        if (paper == Paper.DOT) drawCircle(color, maxOf(1f, sx * 1.4f), from)
        else drawLine(color, from, Offset(right * sx, bottom * sy), thickness)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSetPage(spec: PageSpec, w: Float, h: Float) {
    val sx = size.width / w
    val sy = size.height / h
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    PaperSets.draw(spec, w, h, PaperSets.Pen(
        line = { x, y, r, b, width, argb ->
            drawLine(Color(argb), Offset(x * sx, y * sy), Offset(r * sx, b * sy), (width * sx).coerceAtLeast(1f))
        },
        fill = { x, y, bw, bh, argb -> drawRect(Color(argb), Offset(x * sx, y * sy), androidx.compose.ui.geometry.Size(bw * sx, bh * sy)) },
        text = { text, x, y, textSize, argb, align ->
            paint.color = argb
            paint.textSize = textSize * sx
            paint.typeface = when {
                align and PaperSets.MONO != 0 -> android.graphics.Typeface.MONOSPACE
                align and PaperSets.SERIF != 0 -> android.graphics.Typeface.SERIF
                else -> android.graphics.Typeface.DEFAULT
            }
            paint.textAlign = when (align and 3) {
                PaperSets.CENTER -> android.graphics.Paint.Align.CENTER
                PaperSets.RIGHT -> android.graphics.Paint.Align.RIGHT
                else -> android.graphics.Paint.Align.LEFT
            }
            if (paint.textSize >= 3f) drawIntoCanvas { it.nativeCanvas.drawText(text, x * sx, y * sy, paint) }
        }))
}

@Composable
internal fun BookTags(model: NotesModel, initial: String, close: () -> Unit, save: (String) -> Unit) {
    val tags by model.tags.collectAsStateWithLifecycle(emptyList())
    var selected by rememberSaveable { mutableStateOf(initial) }
    var adding by rememberSaveable { mutableStateOf(false) }
    val names = selected.lines().filter(String::isNotBlank)
    val color = MaterialTheme.colorScheme.primary.toArgb()
    GuardedAlert(onDismissRequest = close, title = { SectionTitle("태그") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            SmallAction("+ 새 태그") { adding = true }
            (tags.map { it.name } + names).distinct().forEach { name ->
                SmallAction(if (name in names) "✓ $name" else name) {
                    selected = (if (name in names) names - name else names + name).joinToString("\n")
                }
            }
        }
    }, confirmButton = { SmallAction("확인") { save(selected); close() } },
        dismissButton = { SmallAction("취소", action = close) })
    if (adding) NameDialog("새 태그", "", { adding = false }) {
        val name = it.replace('\n', ' ').take(20)
        model.addTag(name, color, tags.size)
        selected = (names + name).distinct().joinToString("\n")
    }
}

@Composable
private fun PaperPreview(paper: Paper, tint: Int, w: Float, h: Float, data: String? = null) {
    Box(Modifier.fillMaxWidth().height(102.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.aspectRatio(w / h).border(1.dp, PaperColors.rule)) { drawPaper(paper, tint, w, h, data) }
    }
}

@Composable
private fun CustomPreview(uri: android.net.Uri, pdf: Boolean) {
    val resolver = LocalContext.current.contentResolver
    val bitmap by produceState<android.graphics.Bitmap?>(null, uri, pdf) {
        value = withContext(Dispatchers.IO) {
            try {
                if (pdf) {
                    checkNotNull(resolver.openFileDescriptor(uri, "r")).use { fd ->
                        android.graphics.pdf.PdfRenderer(fd).use { renderer ->
                            renderer.openPage(0).use { page ->
                                val scale = 320f / maxOf(page.width, page.height)
                                android.graphics.Bitmap.createBitmap((page.width * scale).toInt().coerceAtLeast(1),
                                    (page.height * scale).toInt().coerceAtLeast(1), android.graphics.Bitmap.Config.ARGB_8888).apply {
                                    eraseColor(android.graphics.Color.WHITE)
                                    page.render(this, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                }
                            }
                        }
                    }
                } else if (android.os.Build.VERSION.SDK_INT >= 29) {
                    resolver.loadThumbnail(uri, android.util.Size(320, 320), null)
                } else {
                    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    resolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
                    bounds.inJustDecodeBounds = false
                    bounds.inSampleSize = maxOf(1, maxOf(bounds.outWidth, bounds.outHeight) / 320)
                    resolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
                }
            } catch (_: java.io.IOException) { null }
            catch (_: SecurityException) { null }
            catch (_: IllegalArgumentException) { null }
        }
    }
    Box(Modifier.fillMaxWidth().height(102.dp), contentAlignment = Alignment.Center) {
        bitmap?.let { Image(it.asImageBitmap(), "속지 미리보기", Modifier.fillMaxSize()) }
            ?: Muted("미리보기 없음")
    }
}

// 시스템 막대를 포함한 화면 전체의 비율을 쓴다.
@Suppress("DEPRECATION")
internal fun android.content.Context.screenPaperHeight(): Float {
    val metrics = android.util.DisplayMetrics()
    getSystemService(android.hardware.display.DisplayManager::class.java)
        .getDisplay(android.view.Display.DEFAULT_DISPLAY).getRealMetrics(metrics)
    return kr.ocrnote.core.note.screenPaperHeight(metrics.widthPixels, metrics.heightPixels)
}

@Composable
internal fun NewBook(model: NotesModel, cancel: () -> Unit) {
    val prefs = LocalContext.current.getSharedPreferences("book_defaults", 0)
    var title by rememberSaveable { mutableStateOf("") }
    var cover by rememberSaveable { mutableStateOf("none") }
    var paper by rememberSaveable { mutableStateOf(Paper.entries.find { it.name == prefs.getString("paper", null) } ?: Paper.BLANK) }
    val tablet = androidx.compose.ui.platform.LocalConfiguration.current.smallestScreenWidthDp >= 600
    // 태블릿은 예전 "format" 기억(A4가 기본이던 값)을 쓰지 않아 처음에 화면 맞춤이 선택된다.
    var format by rememberSaveable {
        val saved = prefs.getString("size", null) ?: prefs.getString("format", null).takeUnless { tablet }
        mutableStateOf(Format.entries.find { it.name == saved } ?: if (tablet) Format.SCREEN else Format.A4)
    }
    var landscape by rememberSaveable { mutableStateOf(prefs.getBoolean("landscape", false)) }
    var editingCover by rememberSaveable { mutableStateOf(true) }
    var tags by rememberSaveable { mutableStateOf("") }
    var tagging by rememberSaveable { mutableStateOf(false) }
    var language by rememberSaveable { mutableStateOf("한국어") }
    var category by rememberSaveable { mutableStateOf(paper.category) }
    var source by rememberSaveable { mutableStateOf("서식") }
    var custom by rememberSaveable { mutableStateOf<android.net.Uri?>(null) }
    var pdf by rememberSaveable { mutableStateOf(false) }
    val file = rememberLauncherForActivityResult(OpenDocument()) { if (it != null) { custom = it; pdf = true } }
    val image = rememberLauncherForActivityResult(PickVisualMedia()) { if (it != null) { custom = it; pdf = false } }
    var tint by rememberSaveable { mutableIntStateOf(-1) }
    var setCode by rememberSaveable { mutableStateOf<String?>(null) }
    var optionsFor by rememberSaveable { mutableStateOf<SetKind?>(null) }
    val set = remember(setCode) { setCode?.let(::readSetOptions) }
    val context = LocalContext.current
    val screenHeight = remember(context) { context.screenPaperHeight() }
    val tall = if (format == Format.SCREEN) screenHeight else format.h
    val w = if (landscape) tall else format.w
    val h = if (landscape) format.w else tall
    if (tagging) BookTags(model, tags, { tagging = false }) { tags = it }
    optionsFor?.let { kind ->
        SetOptionsSheet(kind, set?.takeIf { it.kind == kind }, { optionsFor = null }) { chosen, color ->
            setCode = writeSetOptions(chosen)
            custom = null
            if (color != null) tint = color
            optionsFor = null
        }
    }
    BackHandler(onBack = cancel)
    Column {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            SmallAction("취소", action = cancel)
            SectionTitle("새 노트")
            SmallAction("만들기", !model.busy && model.importing == null) {
                val defaults = prefs.edit()
                defaults.putString("paper", paper.name).putString("size", format.name)
                    .putBoolean("landscape", landscape).apply()
                val chosen = set.takeIf { custom == null }
                val note = Note(title = title.trim(), cover = cover,
                    paper = if (chosen != null) Paper.SET else paper, folderId = model.folder, tagNames = tags, language = language)
                val page = Page(noteId = note.id, position = 0, paper = paper, width = w, height = h, paperColor = tint)
                if (custom != null && pdf) model.bookPdf(custom, note)
                else if (chosen != null) model.open(newBook = Document(note, setSheets(chosen, note.id, w, h, tint)))
                else model.open(newBook = Document(note, listOf(Sheet(page))), image = custom)
            }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp)) {
            val p = kr.itda.ui.LocalPalette.current
            Column(Modifier.align(Alignment.TopCenter).widthIn(max = 720.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.padding(vertical = 8.dp), Arrangement.spacedBy(18.dp), Alignment.CenterVertically) {
                    Box(Modifier.width(96.dp)) {
                        BookCover(cover, null, Modifier.fillMaxWidth())
                    }
                    Column(Modifier.weight(1f)) {
                        EditField(title, "이름", true, true) { title = it }
                        SmallAction(if (tags.isEmpty()) "태그 +" else "태그 ${tags.lines().size} +") { tagging = true }
                    }
                }
                // 이름과 표지만 먼저 묻는다. 종이는 "바꾸기"를 눌러야 펼친다
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.sf).border(1.dp, p.ln, RoundedCornerShape(16.dp)).padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Box(Modifier.width(38.dp)) {
                        custom?.let { CustomPreview(it, pdf) } ?: PaperPreview(if (set != null) Paper.SET else paper, tint, w, h, set?.let { PaperSets.plan(it).first().encode() })
                    }
                    Column(Modifier.weight(1f)) {
                        kr.itda.ui.T("종이", 12.sp, color = p.mut)
                        val kind = if (custom != null) (if (pdf) "내 PDF" else "내 그림") else if (set != null) set.kind.label else paper.label
                        kr.itda.ui.T("$kind, ${if (format == Format.SCREEN) "이 기기에 맞춤" else format.label} ${if (landscape) "가로" else "세로"}", 15.sp, color = p.ink)
                    }
                    SmallAction(if (editingCover) "바꾸기" else "접기") { editingCover = !editingCover }
                }
                if (!editingCover) {
                    ChoiceRow(listOf("서식", "내가 만든 종이"), source, true, { it }, true) { source = it }
                    ChoiceRow(Format.entries, format, true, { it.label }, true) { format = it }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(112.dp)) {
                            ChoiceRow(listOf(false, true), landscape, true, { if (it) "가로" else "세로" }, true) { landscape = it }
                        }
                        var languages by remember { mutableStateOf(false) }
                        Box {
                            SmallAction("손글씨 인식 · $language ▾") { languages = true }
                            GuardedMenu(languages, { languages = false }) {
                                listOf("한국어", "영어", "일본어", "중국어").forEach {
                                    DropdownMenuItem({ Text(it) }, { language = it; languages = false })
                                }
                            }
                        }
                    }
                }
                when {
                    editingCover -> Covers(null, cover, grid = true) { cover = it }
                    source == "내가 만든 종이" -> {
                        SmallAction("PDF를 속지로") { file.launch(arrayOf("application/pdf")) }
                        SmallAction("그림을 속지로") { image.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
                        if (custom != null) SmallAction("선택 해제") { custom = null }
                    }
                    else -> {
                        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                            Muted("종이 색")
                            listOf("흰색" to -1, "미색" to 0xFFFFF6DC.toInt(), "연회색" to 0xFFE6E8EB.toInt(),
                                "연초록" to 0xFFE1F2DA.toInt(), "검정" to android.graphics.Color.BLACK).forEach { (name, c) ->
                                PaperDot(name, Color(c), tint == c) { tint = c }
                            }
                        }
                        ChoiceRow(Paper.entries.filter { it != Paper.SET }.map { it.category }.distinct(), category, true, { it }, true) { category = it }
                        val sets = SetKind.entries.filter { it.category == category }
                        val choices: List<Any> = Paper.entries.filter { it.category == category && it != Paper.SET } + sets
                        choices.chunked((this@BoxWithConstraints.maxWidth / 86.dp).toInt().coerceAtLeast(1)).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                row.forEach { option ->
                                    if (option is SetKind) {
                                        val sample = SetOptions(option)
                                        val selected = set?.kind == option && custom == null
                                        PreviewChoice(selected, { optionsFor = option }) {
                                            Box {
                                                PaperPreview(Paper.SET, if (option == SetKind.LEGAL) 0xFFFFF9C4.toInt() else tint, w, h,
                                                    PaperSets.plan(sample).first().encode())
                                                if (selected) PreviewCheck()
                                            }
                                            Muted(option.label, lines = 2)
                                            Muted(PaperSets.badge(if (selected) set!! else sample))
                                        }
                                    } else if (option is Paper) {
                                        val selected = option == paper && custom == null && set == null
                                        PreviewChoice(selected, { paper = option; custom = null; setCode = null }) {
                                            Box {
                                                PaperPreview(option, tint, w, h)
                                                if (selected) PreviewCheck()
                                            }
                                            Muted(option.label)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun writeSetOptions(o: SetOptions) = listOf(o.kind.code, o.count, o.perSection, o.year, if (o.mondayStart) 1 else 0,
    o.theme.ordinal, o.firstMonth, o.months, o.cornell.ordinal, if (o.korean) 1 else 0,
    o.legalPaper.ordinal).joinToString(",")

private fun readSetOptions(code: String): SetOptions? = runCatching {
    val p = code.split(',')
    SetOptions(SetKind.of(p[0])!!, p[1].toInt(), p[2].toInt(), p[3].toInt(), p[4] == "1",
        PlannerTheme.entries[p[5].toInt()], p[6].toInt(), p[7].toInt(),
        CornellTheme.entries.getOrElse(p.getOrNull(8)?.toInt() ?: 0) { CornellTheme.WATER }, p.getOrNull(9) == "1",
        LegalPaper.entries.getOrElse(p.getOrNull(10)?.toInt() ?: 0) { LegalPaper.PLATINUM })
}.getOrNull()

/** 세트의 모든 쪽. 쪽마다 종류와 날짜 문자열만 저장하고 그림은 그릴 때 계산한다. */
internal fun setSheets(o: SetOptions, noteId: String, w: Float, h: Float, tint: Int) =
    PaperSets.plan(o).mapIndexed { i, spec ->
        Sheet(Page(noteId = noteId, position = i, paper = Paper.SET, width = w, height = h, paperColor = tint,
            paperData = spec.encode()))
    }

@Composable
private fun SetOptionsSheet(kind: SetKind, current: SetOptions?, close: () -> Unit, apply: (SetOptions, Int?) -> Unit) {
    val today = remember { java.time.LocalDate.now() }
    var count by rememberSaveable { mutableIntStateOf(current?.count ?: if (kind == SetKind.LEGAL) 6 else 10) }
    var perSection by rememberSaveable { mutableIntStateOf(current?.perSection ?: 4) }
    var year by rememberSaveable { mutableIntStateOf(current?.year ?: today.year + if (today.monthValue >= 11) 1 else 0) }
    var monday by rememberSaveable { mutableStateOf(current?.mondayStart ?: true) }
    var theme by rememberSaveable { mutableStateOf(current?.theme ?: PlannerTheme.BLUE) }
    var threeMonths by rememberSaveable { mutableStateOf(current?.months == 3) }
    var cornellTheme by rememberSaveable { mutableStateOf(current?.cornell ?: CornellTheme.WATER) }
    var korean by rememberSaveable { mutableStateOf(current?.korean ?: false) }
    var legalPaper by rememberSaveable { mutableStateOf(current?.legalPaper ?: LegalPaper.PLATINUM) }
    val options = SetOptions(kind, count, perSection, year, monday, theme,
        if (year == today.year) today.monthValue else 1, if (threeMonths) 3 else 12, cornellTheme, korean, legalPaper)
    GuardedAlert(onDismissRequest = close, title = { SectionTitle(kind.label) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            when (kind) {
                SetKind.CORNELL -> {
                    Muted("장 수")
                    ChoiceRow(PaperSets.CHAPTER_CHOICES, count.takeIf { it in PaperSets.CHAPTER_CHOICES } ?: 10, true, { "${it}장" }, true) { count = it }
                    Muted("색 테마")
                    ChoiceRow(CornellTheme.entries, cornellTheme, true, { it.label }, true) { cornellTheme = it }
                    Muted("머리글")
                    ChoiceRow(listOf(false, true), korean, true, { if (it) "장 · 제목 · 날짜" else "ch. · Title · date" }, true) { korean = it }
                }
                SetKind.LEGAL -> {
                    Muted("종이 색")
                    ChoiceRow(LegalPaper.entries, legalPaper, true, { it.label }, true) { legalPaper = it }
                    Muted("구역 수 (색인 탭)")
                    ChoiceRow(listOf(3, 6, 9, 12), count.takeIf { it in listOf(3, 6, 9, 12) } ?: 6, true, { "${it}구역" }, true) { count = it }
                    Muted("구역당 쪽 수")
                    ChoiceRow(listOf(2, 4, 8, 16), perSection.takeIf { it in listOf(2, 4, 8, 16) } ?: 4, true, { "${it}쪽" }, true) { perSection = it }
                }
                SetKind.PLANNER -> {
                    Muted("연도")
                    ChoiceRow((today.year - 1..today.year + 2).toList(), year, true, { "${it}년" }, true) { year = it }
                    Muted("한 주의 시작")
                    ChoiceRow(listOf(true, false), monday, true, { if (it) "월요일" else "일요일" }, true) { monday = it }
                    Muted("색 테마")
                    ChoiceRow(PlannerTheme.entries, theme, true, { it.label }, true) { theme = it }
                    Muted("기간")
                    ChoiceRow(listOf(false, true), threeMonths, true, { if (it) "이번 달부터 3개월" else "1년 전체" }, true) { threeMonths = it }
                }
            }
            Muted(PaperSets.badge(options))
        }
    }, confirmButton = { SmallAction("적용") { apply(options, if (kind == SetKind.LEGAL) legalPaper.paper else null) } },
        dismissButton = { SmallAction("취소", action = close) })
}
