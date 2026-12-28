package kr.ocrnote.ui.note

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import androidx.lifecycle.viewModelScope
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kr.ocrnote.core.note.InkPoint
import kr.ocrnote.core.note.PaperBox
import kr.ocrnote.core.note.Point
import kr.ocrnote.core.note.Region
import kr.ocrnote.core.note.around
import kr.ocrnote.core.note.decodeArea
import kr.ocrnote.core.note.decodeLoop
import kr.ocrnote.data.MarkStyle
import kr.ocrnote.data.Sheet
import kr.ocrnote.data.pdfFile
import kr.ocrnote.pdf.PdfOptions
import kr.ocrnote.pdf.writeNotePdf

/** 그림으로 복사하고 붙여넣는 일. 노트, Viewer, 이음판, 일정, 인터넷이 함께 쓴다. 다른 앱에도 붙는다 */
object PictureClip {
    const val DONE = "그림으로 복사했어요"
    const val FAIL = "그림으로 복사하지 못했어요"
    private fun board(c: Context) = c.getSystemService(ClipboardManager::class.java)

    /** 파일 이름에는 문서 이름을 넣지 않는다. 앞서 복사한 것은 몇 장만 남긴다 */
    suspend fun put(c: Context, b: Bitmap): Boolean = keep(c, "png") { f -> f.outputStream().use { check(b.compress(Bitmap.CompressFormat.PNG, 100, it)) } }
    /** 이미 담아 둔 사진 파일은 다시 줄이지 않고 그대로 건넨다 */
    suspend fun put(c: Context, from: File): Boolean = keep(c, "jpg") { f -> from.copyTo(f, true) }
    private suspend fun keep(c: Context, kind: String, write: (File) -> Unit): Boolean = withContext(Dispatchers.IO) {
        try {
            val dir = File(c.cacheDir, "picture-copy").apply { mkdirs() }
            dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(4)?.forEach { it.delete() }
            val f = File.createTempFile("picture-", ".$kind", dir); write(f)
            val uri = FileProvider.getUriForFile(c, c.packageName + ".backup", f)
            board(c).setPrimaryClip(ClipData(ClipDescription("그림", arrayOf(if (kind == "png") "image/png" else "image/jpeg")), ClipData.Item(uri))); true
        } catch (e: CancellationException) { throw e } catch (_: Exception) { false } catch (_: OutOfMemoryError) { false }
    }

    /** 복사해 둔 그림이 있는지. 내용은 읽지 않고 종류만 본다 */
    fun has(c: Context) = at(c) > 0
    internal fun at(c: Context): Long = runCatching { board(c).primaryClipDescription?.takeIf { it.hasMimeType("image/*") }?.timestamp?.coerceAtLeast(1) }.getOrNull() ?: 0
    /** 붙여넣기를 눌렀을 때만 읽는다 */
    fun uri(c: Context): Uri? = runCatching { board(c).primaryClip?.takeIf { it.itemCount > 0 && it.description.hasMimeType("image/*") }?.getItemAt(0)?.uri }.getOrNull()
}

/** 복사해 둔 그림이 있는지 지켜본다 */
@Composable
fun copiedPicture(): Boolean {
    val c = LocalContext.current; var on by remember { mutableStateOf(PictureClip.has(c)) }
    DisposableEffect(c) { val b = c.getSystemService(ClipboardManager::class.java); val l = ClipboardManager.OnPrimaryClipChangedListener { on = PictureClip.has(c) }; b.addPrimaryClipChangedListener(l); on = PictureClip.has(c); onDispose { b.removePrimaryClipChangedListener(l) } }
    val active = androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
    // 다른 앱에서 복사하고 돌아오면 창이 앞에 온 뒤에야 읽을 수 있다
    androidx.compose.runtime.LaunchedEffect(active) { if (active) on = PictureClip.has(c) }
    return on
}

/** 쪽의 한 부분을 보이는 그대로 그린다. 글씨, 형광펜, 가리개, 붙인 그림이 모두 나온다 */
internal suspend fun NotesModel.snap(cut: CutPart): Bitmap {
    val app = getApplication<android.app.Application>(); val r = cut.region; val page = cut.sheet.page
    val w = (r.right - r.left).coerceIn(.001f, 1f); val h = (r.bottom - r.top).coerceIn(.001f, 1f)
    // 쪽 전체의 너비를 2160점으로 본다. 작은 부분도 글자가 뭉개지지 않는다
    val px = minOf(w * 2160f, 8000f * (w * page.width) / (h * page.height)).roundToInt().coerceAtLeast(1)
    // 메모 쪽지의 자리와 발췌 테두리는 종이에 있는 것이 아니다
    val sheet = cut.sheet.copy(marks = cut.sheet.marks.filter { it.style != MarkStyle.BOX }.map { it.copy(memo = "") })
    val bare = page.pdfId != null && page.rightMargin == 0f && page.bottomMargin == 0f && sheet.marks.isEmpty() && sheet.strokes.isEmpty() && sheet.elements.isEmpty()
    val part = if (bare) withContext(renderer.worker) { renderer.renderPart(pdfFile(app.filesDir, page.pdfId!!), page.pdfPage!!, r.left, r.top, w, h, px) }
    else withContext(Dispatchers.IO) {
        val temp = File.createTempFile("snap", ".pdf", app.cacheDir)
        try { temp.outputStream().use { writeNotePdf(app, listOf(sheet), PdfOptions(), picture, it) }; renderer.open(temp).use { it.part(0, r.left, r.top, w, h, px) } } finally { temp.delete() }
    }
    return withContext(Dispatchers.Default) { part.onlyInside(cut.loop, android.graphics.Color.WHITE) }
}

/** 여러 조각은 위아래로 이어 한 장으로 복사한다 */
internal fun NotesModel.copyPicture(cuts: List<CutPart>, done: (Boolean) -> Unit) = viewModelScope.launch {
    val ok = try { cuts.isNotEmpty() && cuts.map { snap(it) }.let { l -> if (l.size == 1) l[0] else withContext(Dispatchers.Default) { stitch(cuts, l) } }.let { PictureClip.put(getApplication(), it) } }
    catch (e: CancellationException) { throw e } catch (_: Exception) { false } catch (_: OutOfMemoryError) { false }
    done(ok)
}
/** 쪽에서 자리를 정해 복사한다. [area]가 없으면 쪽 전체다 */
fun NotesModel.copyPicture(note: String, page: String, area: String?, done: (Boolean) -> Unit) { viewModelScope.launch {
    val sheet = try { sheetOf(note, page) } catch (e: CancellationException) { throw e } catch (_: Exception) { null } ?: return@launch done(false)
    copyPicture(listOf(sheet.cut(area?.let(::decodeArea)?.takeIf { it.isNotEmpty() }?.around(), area?.let(::decodeLoop).orEmpty())), done)
} }
internal fun Sheet.cut(box: PaperBox?, loop: List<InkPoint> = emptyList()): CutPart {
    val w = page.width; val h = page.height; val b = box ?: PaperBox(0f, 0f, w, h)
    val l = b.x.coerceIn(0f, w); val t = b.y.coerceIn(0f, h); val r = (b.x + b.w).coerceIn(l, w); val u = (b.y + b.h).coerceIn(t, h)
    return CutPart(this, Region.between(Point(l / w, t / h), Point(r / w, u / h)), loop.map { InkPoint((it.x - l) / (r - l).coerceAtLeast(1f), (it.y - t) / (u - t).coerceAtLeast(1f)) })
}

/** 나중에 복사한 것을 붙인다. 앱 안에서 복사한 획과 글, 또는 어디서든 복사한 그림이다 */
internal fun NotesModel.pastesPicture(c: Context) = board == null && PictureClip.at(c).let { it > 0 && (clipboard == null || it >= clippedAt) }
internal fun NotesModel.pasteLatest(c: Context) {
    if (!pastesPicture(c)) return paste()
    val uri = PictureClip.uri(c) ?: return paste()
    clearSelection(); ink.exitSpecial(); picked = null; photo(uri)
}
