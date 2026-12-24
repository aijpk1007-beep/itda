package kr.ocrnote.ui.note

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kr.ocrnote.core.note.PdfBox
import kr.ocrnote.core.note.nearFirst
import kr.ocrnote.core.note.place
import kr.ocrnote.data.Document
import kr.ocrnote.data.Page
import kr.ocrnote.data.pdfFile
import kr.ocrnote.pdf.cacheText
import kr.ocrnote.pdf.scanned
import kr.ocrnote.pdf.writeScanned
import kr.ocrnote.scan.ModelUnavailable
import kr.ocrnote.scan.recognizeRows

/**
 * 문서의 글자를 찾을 수 있게 한 쪽씩 읽어 둔다. 보는 쪽부터 읽고, 멈췄다가도 남은 쪽부터 이어 간다.
 * 스캔한 쪽은 사용자가 좋다고 한 문서만 기기 안에서 읽는다. 원본 PDF는 고치지 않고 읽은 글자만 따로 둔다.
 */
internal class ScanReader(private val root: NotesModel, private val book: NotesModel) {
    enum class Want { NONE, ASK, ON, OFF }
    private val app: Application = root.getApplication()
    private val prefs = root.views
    internal var recognize: suspend (Bitmap) -> List<List<PdfBox>> = { app.recognizeRows(it) }
    internal var rest = 4000L
    internal val renderer = BookRenderer()

    /** 지금 연 문서를 읽을지 */
    var want by mutableStateOf(Want.NONE)
        private set
    /** 지금 연 문서에서 읽은 쪽과 전체 쪽. 다 읽었거나 읽지 않으면 없다 */
    var progress by mutableStateOf<Pair<Int, Int>?>(null)
        private set
    /** 글자 인식을 준비하지 못했다 */
    var failed by mutableStateOf(false)
        private set
    /** 막 글자를 알게 된 쪽 */
    val fresh = MutableSharedFlow<Pair<Page, List<List<PdfBox>>>>(extraBufferCapacity = 512)
    private var job: Job? = null
    private var now: Document? = null

    private fun launch(wait: Long, id: String?, pages: List<Page>, at: Int) {
        job?.cancel(); failed = false
        job = root.viewModelScope.launch {
            try {
                delay(wait)
                if (id != null) go(id, pages, at)
                // 다른 문서에서 남겨 둔 것도 이어서 읽는다
                for (key in prefs.all.keys.filter { it.endsWith(".ocr") && prefs.getBoolean(it, false) }) {
                    val other = key.removeSuffix(".ocr")
                    if (other == id || prefs.getBoolean("$other.ocrDone", false)) continue
                    val l = withContext(Dispatchers.IO) { root.store.pagesOf(other) }
                    if (l.isNotEmpty()) go(other, l, 0, true)
                }
            } catch (e: CancellationException) { throw e }
            catch (_: ModelUnavailable) { failed = true }
            catch (_: Exception) { /* 다음에 열 때 다시 한다. 내용은 기록에 남기지 않는다 */ }
            finally { withContext(kotlinx.coroutines.NonCancellable + renderer.worker) { renderer.release() } }
        }
    }

    /** 문서를 열었다 */
    fun opened(doc: Document) {
        now = doc; progress = null
        val id = doc.note.id; val pages = doc.sheets.map { it.page }.filter { it.pdfId != null }
        want = wanted(id)
        if (pages.isEmpty()) return
        launch(rest, id, pages, book.current)
    }
    /** 첫 화면에 있을 때 남은 것을 이어 읽는다 */
    fun resume() { if (job?.isActive != true) launch(rest, null, emptyList(), 0) }

    fun answer(yes: Boolean) {
        val doc = now ?: return; val id = doc.note.id
        prefs.edit().putBoolean("$id.ocr", yes).apply(); want = wanted(id); progress = null
        launch(0, id, doc.sheets.map { it.page }.filter { it.pdfId != null }, book.current)
    }

    private fun wanted(id: String) = when {
        prefs.contains("$id.ocr") -> if (prefs.getBoolean("$id.ocr", false)) Want.ON else Want.OFF
        prefs.getBoolean("$id.scan", false) -> Want.ASK
        else -> Want.NONE
    }

    private suspend fun text(p: Page) = withContext(book.renderer.textWorker) { try { app.cacheText(p) } catch (e: CancellationException) { throw e } catch (_: Exception) { null } }

    private suspend fun go(id: String, pages: List<Page>, at: Int, quiet: Boolean = false) {
        // 글자가 없는 쪽이 절반을 넘으면 스캔한 문서로 본다
        if (!prefs.contains("$id.scan")) {
            val look = listOf(at, pages.size / 3, pages.size * 2 / 3, pages.lastIndex).map { it.coerceIn(pages.indices) }.distinct()
            val blank = look.count { text(pages[it]) == false }
            prefs.edit().putBoolean("$id.scan", blank * 2 > look.size || blank == look.size && blank > 0).apply()
            if (!quiet) want = wanted(id)
        }
        val on = wanted(id) == Want.ON; var done = 0; var left = 0
        if (on && !quiet) progress = 0 to pages.size
        for (i in nearFirst(pages.size, at)) {
            val p = pages[i]; val has = text(p)
            when {
                has == true -> root.store.run { withContext(Dispatchers.IO) { indexPdf(p) } }
                has == null -> left++
                on && !app.scanned(p).exists() -> try { read(p); delay(150) }
                    catch (e: CancellationException) { throw e } catch (e: ModelUnavailable) { throw e } catch (_: Exception) { left++ }
            }
            done++
            if (on && !quiet) progress = done to pages.size
            if (has == true) delay(60)
        }
        if (on && left == 0) prefs.edit().putBoolean("$id.ocrDone", true).apply()
        if (!quiet) progress = null
    }

    private suspend fun read(p: Page) {
        val image = withContext(renderer.worker) { renderer.renderSmall(pdfFile(app.filesDir, p.pdfId!!), p.pdfPage!!, 2200) }
        val rows = try { recognize(image) } finally { image.recycle() }
        val w = p.width - p.rightMargin; val h = p.height - p.bottomMargin
        val placed = rows.map { r -> r.map { it.place(0f, 0f, w, h) } }.filter { it.isNotEmpty() }
        withContext(Dispatchers.IO) { if (app.writeScanned(p, placed)) root.store.indexPdf(p) }
        fresh.emit(p to placed)
    }
}
