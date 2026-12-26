package kr.ocrnote.ui.note

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** 마지막에 읽은 값을 기억하는 흐름. 다른 화면에 다녀와도 첫 장면부터 목록이 있다 */
internal class Known<T>(private val source: Flow<T>) : Flow<T> {
    @Volatile var last: Any? = NONE
    override suspend fun collect(collector: FlowCollector<T>) = source.collect { last = it; collector.emit(it) }
    companion object { val NONE = Any() }
}

/** 아는 값이 있으면 그것부터 보인다 */
@Suppress("UNCHECKED_CAST")
@Composable
fun <T> Flow<T>.seen(initial: T): State<T> = collectAsStateWithLifecycle(remember(this) { (this as? Known<*>)?.last?.takeIf { it !== Known.NONE } as T? ?: initial })

/** 노트를 처음 열 때 기다리지 않게 책장의 목록과 저장한 표지를 미리 읽는다 */
suspend fun NotesModel.warm() {
    for (f in listOf(folders, readFolders, studyPages, tabs, linkedPages, tags, pageCounts, firstWords)) if ((f as? Known<*>)?.last === Known.NONE) f.first()
    faces.warm()
}

/** 표지 그림. 노트가 바뀔 때만 다시 그린다. 원본이 아니라 언제 지워져도 된다 */
internal class Faces(context: Context) {
    private val dir by lazy { File(context.cacheDir, "faces").apply { mkdirs() } }
    private val memory = object : LruCache<String, Bitmap>(28 shl 20) { override fun sizeOf(key: String, value: Bitmap) = value.byteCount }
    /** 그림의 이름마다 저장해 둔 너비 */
    private val widths = ConcurrentHashMap<String, Set<Int>>()
    private fun file(key: String, w: Int) = File(dir, "$key.$w.webp")
    private fun fit(key: String, w: Int) = widths[key]?.filter { it >= w * 3 / 4 }?.minOrNull()

    /** 기다리지 않고 쓸 수 있는 것 */
    fun ready(key: String, w: Int): Bitmap? = fit(key, w)?.let { memory.get("$key.$it") }

    suspend fun read(key: String, w: Int): Bitmap? = ready(key, w) ?: withContext(Dispatchers.IO) {
        if (widths.isEmpty()) index()
        val at = fit(key, w) ?: return@withContext null
        BitmapFactory.decodeFile(file(key, at).path)?.also { memory.put("$key.$at", it) } ?: null.also { widths.computeIfPresent(key) { _, s -> s - at } }
    }

    suspend fun keep(key: String, made: Bitmap) = withContext(Dispatchers.IO) {
        val copy = if (made.config == Bitmap.Config.ARGB_8888) made else made.copy(Bitmap.Config.ARGB_8888, false) ?: return@withContext
        memory.put("$key.${copy.width}", copy)
        widths.merge(key, setOf(copy.width)) { a, b -> a + b }
        try {
            val to = file(key, copy.width); val part = File(dir, "${to.name}.part")
            part.outputStream().use { @Suppress("DEPRECATION") copy.compress(Bitmap.CompressFormat.WEBP, 90, it) }
            part.renameTo(to)
            // 같은 노트의 지난 그림은 지운다
            val note = key.substringBefore('~'); val kind = key.substringAfterLast('~')
            dir.listFiles { f -> f.name.startsWith("$note~") && !f.name.startsWith("$key.") && f.name.substringBefore('.').endsWith("~$kind") }?.forEach { it.delete() }
        } catch (_: java.io.IOException) {}
    }

    private fun index() {
        val all = dir.listFiles().orEmpty().filter { it.name.endsWith(".webp") }.sortedByDescending { it.lastModified() }
        all.drop(600).forEach { it.delete() }
        for (f in all.take(600)) { val (key, w) = f.name.split('.'); w.toIntOrNull()?.let { n -> widths.merge(key, setOf(n)) { a, b -> a + b } } }
    }

    suspend fun warm() = withContext(Dispatchers.IO) {
        if (widths.isEmpty()) index()
        for (f in dir.listFiles().orEmpty().filter { it.name.endsWith(".webp") }.sortedByDescending { it.lastModified() }.take(40)) {
            val name = f.name.removeSuffix(".webp")
            if (memory.get(name) == null && memory.size() < memory.maxSize() * 3 / 4) BitmapFactory.decodeFile(f.path)?.let { memory.put(name, it) }
        }
    }
}

/** 그림이 다 읽혔는지 센다. PDF 쪽과 사진이 늦게 오면 기다리고, 못 읽은 것이 있으면 저장하지 않는다 */
internal class Loads {
    private val open = mutableStateMapOf<Any, Boolean>()
    fun wait(key: Any) { if (key !in open) open[key] = false }
    fun done(key: Any) { open[key] = true }
    val ready get() = open.values.all { it }
}
internal val LocalLoads = staticCompositionLocalOf<Loads?> { null }

/** 저장해 둔 그림이 있으면 그것을, 없으면 [draw]를 그리고 저장한다. [draw]는 다 그릴 수 있으면 true를 준다 */
@Composable
internal fun BoxScope.KeptPicture(faces: Faces, key: String, width: Int, draw: @Composable () -> Boolean) {
    var picture by remember(key, width) { mutableStateOf(faces.ready(key, width)) }
    var asked by remember(key, width) { mutableStateOf(picture != null) }
    LaunchedEffect(key, width) { if (picture == null) { picture = faces.read(key, width); asked = true } }
    picture?.let { return Image(it.asImageBitmap(), null, Modifier.matchParentSize(), contentScale = ContentScale.FillBounds) }
    if (!asked) return
    val loads = remember(key) { Loads() }; val layer = rememberGraphicsLayer()
    var full by remember(key) { mutableStateOf(false) }; var size by remember { mutableStateOf(IntSize.Zero) }
    Box(Modifier.fillMaxSize().onSizeChanged { size = it }.drawWithContent { layer.record { this@drawWithContent.drawContent() }; drawLayer(layer) }) {
        CompositionLocalProvider(LocalLoads provides loads) { full = draw() }
    }
    if (full && loads.ready && size.width > 0) LaunchedEffect(key, size) {
        delay(120); withFrameNanos { }; withFrameNanos { }
        if (!loads.ready) return@LaunchedEffect
        try { withTimeoutOrNull(3000) { faces.keep(key, layer.toImageBitmap().asAndroidBitmap()); picture = faces.ready(key, width) } }
        catch (e: CancellationException) { throw e } catch (_: Exception) {}
    }
}
