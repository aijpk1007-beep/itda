package kr.ocrnote.ui.note

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.SavedStateHandle
import java.io.File
import java.io.OutputStream
import kotlinx.coroutines.*
import kr.itda.ui.Glyph
import kr.itda.ui.LocalPalette
import kr.itda.ui.LocalShown
import kr.itda.ui.Segments
import kr.itda.ui.T
import kr.ocrnote.core.note.pageIndices
import kr.ocrnote.data.*
import kr.ocrnote.pdf.*
import kr.ocrnote.ui.*

internal const val SEND = "보내기"
/** 발췌 모음은 책장에 있는 책이 아니어서 it:da 파일로는 보내지 않는다 */
internal const val CLIPS = "excerpts"

/** 노트와 문서를 앱 밖으로 내보내는 일을 모두 맡는다. 어느 화면에서 부르든 같은 창이 열린다 */
internal class NoteExport(private val app: Context, private val scope: CoroutineScope, private val store: NoteStore, private val state: SavedStateHandle,
    /** 마지막에 보던 쪽 */ private val last: suspend (String) -> Int?,
    /** 필기까지 그대로인 it:da 파일을 쓴다 */ private val own: suspend (String, OutputStream) -> Unit) {
    var book by mutableStateOf<Document?>(null)
    var progress by mutableStateOf<String?>(null)
    var failure by mutableStateOf<String?>(null)
    var shared by mutableStateOf<Uri?>(null)
    var current = 0
    /** 화면이 여럿이어도 창은 하나만 뜬다 */
    internal var host by mutableStateOf<Any?>(null)
    private var job: Job? = null

    fun open(id: String, doc: Document? = null, page: Int? = null) = run("노트 여는 중") {
        val d = doc ?: withContext(Dispatchers.IO) { checkNotNull(store.load(id)) }
        current = (page ?: last(id) ?: 0).coerceIn(d.sheets.indices); book = d
    }

    private fun run(label: String, block: suspend () -> Unit) {
        progress = label
        job = scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failure = "노트와 저장 공간을 확인한 뒤 다시 시도해 주세요."
            } finally {
                progress = null
            }
        }
    }

    internal fun image(path: String) = store.image(path)
    fun cancel() { job?.cancel() }

    /** 저장할 곳을 고르는 동안 앱이 닫혀도 무엇을 저장하려 했는지 남는다. [pages]가 없으면 it:da 파일이다 */
    fun prepare(doc: Document, pages: List<Int>?, options: PdfOptions) {
        state["pdfBook"] = doc.note.id
        state["pdfPages"] = pages?.toIntArray()
        state["pdfHidden"] = options.hidden
        state["pdfPaper"] = options.paper
        state["pdfTape"] = options.tape
    }

    private suspend fun write(doc: Document, pages: List<Int>?, options: PdfOptions, output: OutputStream) {
        if (pages == null) { own(doc.note.id, output); return }
        var previous = -1
        writeNotePdf(app, pages.map { doc.sheets[it] }, options, store::image, output) { index ->
            job?.ensureActive()
            if (index != previous) {
                previous = index
                progress = if (index == pages.size) "PDF 저장 중" else "PDF 만드는 중  ${index+1}/${pages.size}"
            }
        }
    }

    fun save(uri: Uri?) {
        val id = state.remove<String>("pdfBook") ?: return
        val pages = state.remove<IntArray>("pdfPages")?.toList()
        val options = PdfOptions(state.remove<Boolean>("pdfHidden") == true, state.remove<Boolean>("pdfPaper") != false, state.remove<Boolean>("pdfTape") != false)
        if (uri == null) return
        val source = book
        book = null
        run("파일 만드는 중") {
            withContext(Dispatchers.IO) {
                val resolver = app.contentResolver
                var success = false
                try {
                    val doc = source ?: checkNotNull(store.load(id))
                    check(doc.note.id == id)
                    checkNotNull(resolver.openOutputStream(uri, "w")).use { write(doc, pages, options, it) }
                    success = true
                } finally {
                    if (!success) runCatching { DocumentsContract.deleteDocument(resolver, uri) }
                }
            }
            shared = uri
        }
    }

    /** 휴대폰에 따로 저장하지 않고 고른 앱으로 바로 건넨다. 잠깐 만든 파일은 하루 뒤에 지운다 */
    fun share(doc: Document, pages: List<Int>?, options: PdfOptions, go: (Uri) -> Unit) {
        book = null
        run("파일 만드는 중") {
            val uri = withContext(Dispatchers.IO) {
                val root = File(app.cacheDir, "backup-share").apply { mkdirs() }
                root.listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - 86400000 }?.forEach { it.deleteRecursively() }
                val folder = File.createTempFile("send", "", root).apply { delete(); mkdirs() }
                val file = File(folder, fileName(doc.note.displayTitle) + if (pages == null) ".ocrnote" else ".pdf")
                try { file.outputStream().use { write(doc, pages, options, it) } } catch (e: Throwable) { folder.deleteRecursively(); throw e }
                FileProvider.getUriForFile(app, app.packageName + ".backup", file)
            }
            go(uri)
        }
    }
}

internal fun sendIntent(uri: Uri, mime: String): Intent = Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
    type = mime
    putExtra(Intent.EXTRA_STREAM, uri)
    clipData = ClipData.newRawUri("파일", uri)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
}, SEND)

/** 보내기 창. 무엇을(모양과 쪽), 어디로(다른 앱, 휴대폰, 인쇄)를 한곳에서 정한다 */
@Composable
internal fun SendSheet(export: NoteExport, model: NotesModel) {
    val context = LocalContext.current; val p = LocalPalette.current
    val pdf = rememberLauncherForActivityResult(CreateDocument("application/pdf"), export::save)
    val file = rememberLauncherForActivityResult(CreateDocument(BACKUP_MIME), export::save)
    if (!LocalShown.current) return
    val me = remember { Any() }
    DisposableEffect(export, export.host == null) { if (export.host == null) export.host = me; onDispose { } }
    DisposableEffect(export) { onDispose { if (export.host === me) export.host = null } }
    if (export.host !== me) return
    export.progress?.let { label ->
        GuardedAlert(onDismissRequest = export::cancel, title = { SectionTitle(label) },
            text = { LinearProgressIndicator(Modifier.fillMaxWidth()) },
            confirmButton = { SmallAction("취소", action = export::cancel) })
    }
    export.failure?.let {
        GuardedAlert(onDismissRequest = { export.failure = null }, title = { SectionTitle(it) },
            confirmButton = { SmallAction("확인") { export.failure = null } })
    }
    fun hand(uri: Uri, mime: String) { try { context.startActivity(sendIntent(uri, mime)) } catch (_: Exception) { export.failure = "보낼 앱을 열 수 없어요." } }
    export.shared?.let { uri ->
        GuardedAlert(onDismissRequest = { export.shared = null }, title = { SectionTitle("휴대폰에 저장했어요.") }, confirmButton = { SmallAction("확인") { export.shared = null } })
    }
    val doc = export.book ?: return
    val count = doc.sheets.size; val clips = doc.note.id == CLIPS
    var raw by rememberSaveable(doc.note.id) { mutableStateOf(false) }
    var mode by rememberSaveable(doc.note.id) { mutableIntStateOf(0) }
    var range by rememberSaveable(doc.note.id) { mutableStateOf("") }
    var hidden by rememberSaveable { mutableStateOf(false) }
    var paper by rememberSaveable { mutableStateOf(true) }
    var tape by rememberSaveable { mutableStateOf(true) }
    val pages = when (mode) { 0 -> doc.sheets.indices.toList(); 1 -> listOf(export.current); else -> pageIndices(range, count) }
    val ready = raw || !pages.isNullOrEmpty(); val options = PdfOptions(hidden, paper, tape); val shut = { export.book = null }
    ShelfSheet(SEND, shut) {
        T(if (clips) "발췌 ${count}장" else "${doc.note.displayTitle}, ${count}쪽", 13.sp, Modifier.padding(start = 4.dp, bottom = 10.dp), p.mut, lines = 1)
        if (!clips) Segments(listOf(false to "PDF", true to "it:da 파일"), raw, Modifier.fillMaxWidth(), fill = true) { raw = it }
        if (raw) T("필기를 이어서 고칠 수 있는 파일이에요. 받는 쪽에도 it:da가 있어야 열려요. 복습 날짜와 일정은 들어가지 않아요.", 13.sp, Modifier.padding(horizontal = 4.dp, vertical = 12.dp), p.mut)
        else {
            if (count > 1) Segments(listOf(0 to "전체", 1 to "지금 ${export.current + 1}쪽", 2 to "쪽 고르기"), mode, Modifier.fillMaxWidth().padding(top = 8.dp), fill = true) { mode = it }
            if (mode == 2) {
                Spacer(Modifier.height(8.dp)); EditField(range, "예) 1-3, 5", true, true) { range = it }
                if (pages == null) T("1부터 $count 사이의 쪽 번호를 적어 주세요", 13.sp, Modifier.padding(start = 4.dp, top = 6.dp), p.mut)
            }
            Spacer(Modifier.height(8.dp))
            Toggle("속지 무늬", null, paper) { paper = it }; Toggle("가리개", null, tape) { tape = it }; Toggle("숨긴 층", null, hidden) { hidden = it }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            val mime = if (raw) BACKUP_MIME else "application/pdf"; val l = pages.takeIf { !raw }
            // 쓰던 것까지 모두 저장한 뒤에 만든다
            Tile(Glyph.SHARE, "다른 앱으로", Modifier.weight(1f), ready) { if (clips) export.share(doc, l, options) { hand(it, mime) } else model.settled { export.share(doc, l, options) { hand(it, mime) } } }
            Tile(Glyph.SAVE, "휴대폰에 저장", Modifier.weight(1f), ready) {
                fun go() { try { export.prepare(doc, l, options); fileName(doc.note.displayTitle).let { if (raw) file.launch("$it.ocrnote") else pdf.launch("$it.pdf") } } catch (_: Exception) { export.book = null; export.failure = "저장할 곳을 고르는 창을 열 수 없어요." } }
                if (clips) go() else model.settled { go() }
            }
            if (!raw) Tile(Glyph.PRINT, "인쇄", Modifier.weight(1f), ready) { export.book = null; try { printNote(context, l!!.map(doc.sheets::get), options, export::image) } catch (_: Exception) { export.failure = "인쇄 화면을 열 수 없어요." } }
        }
    }
}
