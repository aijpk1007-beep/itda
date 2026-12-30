package kr.ocrnote.ui.note

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import android.graphics.Bitmap
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Add
import android.net.Uri
import android.util.LruCache
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import kr.ocrnote.data.*
import kr.ocrnote.pdf.cacheText
import kr.ocrnote.pdf.pageRows
import kr.ocrnote.pdf.cachedRows
import kr.ocrnote.core.note.*
import kr.ocrnote.scan.recognizeRows
import kr.ocrnote.scan.AndroidPages
import kr.ocrnote.ui.*
import java.io.File
import kotlin.math.roundToInt

@Composable
internal fun bookPicker(model: NotesModel): () -> Unit {
    val picker = rememberLauncherForActivityResult(OpenDocument()) { uri: Uri? ->
        if (uri != null) model.bookPdf(uri)
    }
    return { picker.launch(kr.ocrnote.pdf.Papers.MIMES) }
}

internal interface PdfImages : AutoCloseable {
    val count: Int
    fun render(index: Int, edge: Int): Bitmap
    /** 한 부분만 크게. 자리는 쪽에 대한 비율이다 */
    fun part(index: Int, x: Float, y: Float, w: Float, h: Float, px: Int): Bitmap {
        val all = render(index, 3072)
        val l = (x * all.width).toInt().coerceIn(0, all.width - 1); val t = (y * all.height).toInt().coerceIn(0, all.height - 1)
        return Bitmap.createBitmap(all, l, t, (w * all.width).toInt().coerceIn(1, all.width - l), (h * all.height).toInt().coerceIn(1, all.height - t))
    }
}

/** 카드에 보이는 부분(쪽 좌표). 있으면 작은 그림 위에 그 부분만 선명하게 다시 그린다 */
internal val LocalSharp = androidx.compose.runtime.staticCompositionLocalOf<kr.ocrnote.core.note.PaperBox?> { null }

private class SystemImages(file: File) : PdfImages {
    private val pages = AndroidPages(file)
    override val count = pages.count
    override fun render(index: Int, edge: Int) = pages.render(index, edge)
    override fun part(index: Int, x: Float, y: Float, w: Float, h: Float, px: Int) = pages.part(index, x, y, w, h, px)
    override fun close() = pages.close()
}

private const val SMALL = 900
/** 또렷한 그림을 둘 자리. 태블릿의 한 쪽이 27MB쯤이라 앞뒤 쪽까지 남도록 기기의 크기에 맞춘다 */
private val ROOM = (Runtime.getRuntime().maxMemory() / 3).coerceIn(32L shl 20, 192L shl 20).toInt()

@OptIn(ExperimentalCoroutinesApi::class)
internal class BookRenderer {
    private data class ImageKey(val source: File, val index: Int, val edge: Int)

    private val images = object : LruCache<ImageKey, Bitmap>(ROOM) {
        override fun sizeOf(key: ImageKey, value: Bitmap) = value.byteCount
    }
    /** 또렷한 그림은 몇 장이면 밀려난다. 다시 나온 쪽이 비어 보이지 않게 작은 것을 따로 둔다 */
    private val small = object : LruCache<Pair<File, Int>, Bitmap>(24 shl 20) {
        override fun sizeOf(key: Pair<File, Int>, value: Bitmap) = value.byteCount
    }
    /** 그려 둔 것 가운데 가장 또렷한 것. 기다리지 않는다 */
    fun ready(source: File, index: Int): Bitmap? =
        images.snapshot().entries.filter { it.key.source == source && it.key.index == index }.maxByOrNull { it.key.edge }?.value ?: small.get(source to index)
    private var file: File? = null
    internal var open: (File) -> PdfImages = ::SystemImages
    private var renderer: PdfImages? = null
    val worker = Dispatchers.IO.limitedParallelism(1)
    val textWorker = Dispatchers.IO.limitedParallelism(1)

    fun render(source: File, index: Int, edge: Int): Bitmap {
        val key = ImageKey(source, index, edge)
        images.get(key)?.let { return it }
        if (file != source) {
            close()
            renderer = open(source)
            file = source
        }
        return checkNotNull(renderer).render(index, edge).also { made ->
            // 화면에 처음 보일 때 멈칫하지 않게 미리 올려 둔다
            made.prepareToDraw()
            images.put(key, made)
            val at = source to index; val most = maxOf(made.width, made.height)
            if (small.get(at) == null && most > 0) small.put(at, if (most <= SMALL) made else Bitmap.createScaledBitmap(made, (made.width * SMALL / most).coerceAtLeast(1), (made.height * SMALL / most).coerceAtLeast(1), true))
        }
    }

    /** 작은 미리보기용. 본문 캐시를 밀어내지 않도록 저장하지 않는다. */
    fun renderSmall(source: File, index: Int, edge: Int): Bitmap {
        if (file != source) {
            close()
            renderer = open(source)
            file = source
        }
        return checkNotNull(renderer).render(index, edge)
    }

    fun renderPart(source: File, index: Int, x: Float, y: Float, w: Float, h: Float, px: Int): Bitmap {
        if (file != source) {
            close()
            renderer = open(source)
            file = source
        }
        return checkNotNull(renderer).part(index, x, y, w, h, px)
    }

    /** 앱이 뒤로 가면 자리를 비운다. 작은 것은 남겨 돌아왔을 때 바로 보인다 */
    fun trim() = images.trimToSize(32 shl 20)
    fun has(source: File, index: Int, edge: Int) = images.get(ImageKey(source, index, edge)) != null

    // 본문이나 이전 열 배치에서 이미 그린 쪽은 단일 PDF 작업 큐를 기다리지 않는다.
    fun cachedPreview(source: File, index: Int, edge: Int): Bitmap? {
        val key = images.snapshot().keys
            .filter { it.source == source && it.index == index && it.edge >= edge }
            .minByOrNull { it.edge } ?: return null
        return images.get(key)
    }

    fun release() {
        close()
        images.evictAll()
        small.evictAll()
    }

    private fun close() {
        renderer?.close()
        renderer = null
        file = null
    }
}

@Composable
internal fun BoxScope.PdfBackground(page: Page, width: Dp, preview: Boolean, model: NotesModel, ink: PageInk) {
    val context = LocalContext.current.applicationContext
    val renderer = model.renderer
    val edge = with(LocalDensity.current) { (width * maxOf(1f, page.height / page.width)).roundToPx() }
    val wide = with(LocalDensity.current) { width.toPx() }
    val initial = if (preview) edge.coerceIn(128, 768) else (edge / model.zoom).toInt().coerceIn(256, 1080)
    var bitmap by remember(page.id) { mutableStateOf(runCatching { renderer.ready(pdfFile(context.filesDir, page.pdfId!!), page.pdfPage!!) }.getOrNull()) }
    // 금방 나올 쪽에는 글을 비추지 않는다
    var slow by remember(page.id) { mutableStateOf(false) }
    if (bitmap == null && !slow) LaunchedEffect(page.id) { delay(500); slow = true }
    var failed by remember(page.id) { mutableStateOf(false) }
    // 다른 기기에서 글은 왔는데 문서 파일은 아직 오지 않았다. 오면 바로 보인다
    var away by remember(page.id) { mutableStateOf(false) }
    val loads = LocalLoads.current
    if (loads != null) { remember(loads, page.id) { loads.wait(page.id) }; val done = bitmap != null; LaunchedEffect(loads, done) { if (done) loads.done(page.id) } }
    LaunchedEffect(page.id, edge, preview) {
        try {
            val source = pdfFile(context.filesDir, page.pdfId!!)
            val index = page.pdfPage!!
            if (bitmap == null && !withContext(Dispatchers.IO) { source.exists() }) { away = true; while (!withContext(Dispatchers.IO) { source.exists() }) delay(2000) }; away = false
            suspend fun render(size: Int) = withContext(renderer.worker) {
                renderer.render(source, index, size)
            }
            if (preview) bitmap = renderer.cachedPreview(source, index, initial) ?: render(initial)
            else if (bitmap == null) bitmap = render(initial)
            if (!preview) {
                val target = edge.coerceIn(128, 3072)
                if (renderer.has(source, index, target)) bitmap = render(target)
                else {
                    // 빨리 넘기는 중인 쪽과 크기를 바꾸는 중에는 또렷하게 그리지 않는다
                    delay(if (model.zoom > 1f) 220 else 90)
                    if (bitmap?.let { maxOf(it.width, it.height) } != target) bitmap = render(target)
                }
                // 넘기면 바로 보이게 앞뒤 쪽을 미리 그려 둔다
                if (model.zoom <= 1f) {
                    delay(160)
                    val all = model.document?.sheets.orEmpty(); val at = all.indexOfFirst { it.page.id == page.id }
                    for (i in listOf(1, -1, 2)) {
                        val next = all.getOrNull(at + i)?.page?.takeIf { at >= 0 && it.pdfId != null } ?: continue
                        val file = pdfFile(context.filesDir, next.pdfId!!)
                        val size = (wide * maxOf(1f, next.height / next.width)).roundToInt().coerceIn(128, 3072)
                        if (!renderer.has(file, next.pdfPage!!, size)) runCatching { withContext(renderer.worker) { renderer.render(file, next.pdfPage!!, size) } }.onFailure { if (it is CancellationException) throw it }
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }
    val originalWidth = page.width - page.rightMargin
    val originalHeight = page.height - page.bottomMargin
    bitmap?.let {
        Image(it.asImageBitmap(), null, Modifier.size(
            width * (originalWidth / page.width), width * (originalHeight / page.width)),
            contentScale = ContentScale.FillBounds)
    }
        ?: if (failed || slow) Box(Modifier.padding(if (preview) 12.dp else 0.dp)) { Muted(if (away) "문서 파일이 아직 오지 않았어요" else if (failed) "PDF를 열 수 없어요" else "불러오는 중") } else Unit
    val sharp = LocalSharp.current
    if (preview && sharp != null && edge > 768) {
        val at = sharp.let { b -> val x = b.x.coerceIn(0f, originalWidth - 1); val y = b.y.coerceIn(0f, originalHeight - 1); kr.ocrnote.core.note.PaperBox(x, y, minOf(b.w, originalWidth - x), minOf(b.h, originalHeight - y)) }
        val px = with(LocalDensity.current) { (width * (at.w / page.width)).roundToPx() }.coerceIn(1, 2600)
        // 크기를 바꾸는 동안에는 앞의 것을 늘려 보이고, 멈추면 다시 그린다
        val part by produceState<Bitmap?>(null, page.id, at, px) {
            delay(200)
            try { value = withContext(renderer.worker) { renderer.renderPart(pdfFile(context.filesDir, page.pdfId!!), page.pdfPage!!, at.x / originalWidth, at.y / originalHeight, at.w / originalWidth, at.h / originalHeight, px) } }
            catch (e: CancellationException) { throw e } catch (_: Exception) {}
        }
        part?.let { Image(it.asImageBitmap(), null, Modifier.offset(width * (at.x / page.width), width * (at.y / page.width)).size(width * (at.w / page.width), width * (at.h / page.width)), contentScale = ContentScale.FillBounds) }
    }
    if (!preview) {
        val fitting = model.ink.needsRows
        val text by produceState<Boolean?>(null, page.id, fitting, away) {
            if (away) { value = null; return@produceState }
            if (value != null) return@produceState
            if (!fitting) delay(300)
            val rows = withContext(renderer.textWorker) {
                runCatching {
                    context.pageRows(page)
                }.getOrDefault(emptyList())
            }
            ink.textRows[page.id] = rows
            value = rows.isNotEmpty()
        }
        if (text == false && fitting) {
            ImageRows(model, ink, page.id, "pdf:${page.pdfId}:${page.pdfPage}", 0f, 0f, originalWidth, originalHeight) {
                withContext(renderer.worker) {
                    renderer.render(pdfFile(context.filesDir, page.pdfId!!), page.pdfPage!!, 1920)
                }
            }
        }
        val status = when {
            text == null && fitting -> "글자 위치 확인 중"
            // Viewer는 스캔한 문서를 따로 묻고 읽는다
            text == false && !fitting && !model.reading -> "글자 없음"
            else -> null
        }
        if (status != null) Muted(status, Modifier.align(androidx.compose.ui.Alignment.BottomEnd)
            .background(MaterialTheme.colorScheme.surface))
    }
}

@Composable
internal fun PdfPicker(step: ImportStep.PickPdf) {
    var selected by remember(step) { mutableStateOf(emptySet<Int>()) }
    SectionTitle("PDF 쪽 고르기")
    PrimaryButton("${selected.size}쪽 넣기", enabled = selected.isNotEmpty()) { step.choice.complete(selected) }
    LazyVerticalGrid(GridCells.Adaptive(128.dp)) {
        items(step.count) { i ->
            val bitmap by produceState<Bitmap?>(null, step, i) {
                value = withContext(Dispatchers.IO) { runCatching { step.renderer.render(i, 320) }.getOrNull() }
            }
            val active = i in selected
            PreviewChoice(active, { selected = if (active) selected - i else selected + i }) {
                Box(Modifier.fillMaxWidth().height(160.dp)) {
                    bitmap?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize()) }
                }
                Muted((if (active) "✓ " else "") + "${i+1}쪽")
            }
        }
    }
}

internal val InkSettings.needsRows get() = brush.tool != InkTool.PEN &&
    (brush.mode == MarkerMode.FIT || brush.mode == MarkerMode.UNDERLINE)

@Composable
internal fun ImageRows(model: NotesModel, ink: PageInk, id: String, key: String,
    x: Float, y: Float, width: Float, height: Float, load: suspend () -> Bitmap) {
    val context = LocalContext.current.applicationContext
    DisposableEffect(ink, id, key) {
        onDispose {
            ink.textRows.remove(id)
            ink.reading.remove(id)
        }
    }
    LaunchedEffect(ink, id, key, x, y, width, height) {
        ink.reading[id] = true
        try {
            val rows = model.recognized.get(key) ?: context.recognizeRows(load()).also {
                model.recognized.put(key, it)
            }
            ink.textRows[id] = rows.map { row -> row.map { it.place(x, y, width, height) } }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // With no local model or unreadable input the horizontal fallback still works.
            ink.textRows.remove(id)
        } finally {
            ink.reading.remove(id)
        }
    }
}
