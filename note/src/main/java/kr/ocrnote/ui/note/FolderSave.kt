package kr.ocrnote.ui.note

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree
import androidx.compose.foundation.layout.*
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewModelScope
import java.io.OutputStream
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kr.itda.ui.*
import kr.ocrnote.data.*
import kr.ocrnote.pdf.*
import kr.ocrnote.ui.*

/** 파일을 만들 자리. 휴대폰의 폴더이고, 시험에서는 임시 폴더다 */
interface Place {
    fun folder(name: String): Place
    /** 파일 하나를 만들어 쓴다. 쓰다가 멈추면 쓰던 파일을 지운다 */
    fun file(name: String, mime: String, write: (OutputStream) -> Unit)
}

internal class TreePlace(private val resolver: ContentResolver, private val at: Uri) : Place {
    override fun folder(name: String) = TreePlace(resolver, checkNotNull(DocumentsContract.createDocument(resolver, at, DocumentsContract.Document.MIME_TYPE_DIR, name)))
    override fun file(name: String, mime: String, write: (OutputStream) -> Unit) {
        val to = checkNotNull(DocumentsContract.createDocument(resolver, at, mime, name))
        try { checkNotNull(resolver.openOutputStream(to, "w")).use(write) }
        catch (e: Throwable) { runCatching { DocumentsContract.deleteDocument(resolver, to) }; throw e }
    }
    companion object { fun of(resolver: ContentResolver, tree: Uri) = TreePlace(resolver, DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))) }
}

/** 파일 이름에 쓸 수 없는 글자를 뺀다 */
internal fun fileName(title: String) = title.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").replace(Regex("\\s+"), " ").trim().trimEnd('.', ' ').let { if (it.length > 80) it.take(80).trimEnd() else it }.ifEmpty { "제목 없음" }

/** 폴더 하나를 그 안의 폴더까지 휴대폰에 베껴 둔다. 앱 안의 것은 건드리지 않는다 */
class FolderSave internal constructor(private val model: NotesModel) {
    internal var progress by mutableStateOf<String?>(null); private set
    internal var done by mutableStateOf<String?>(null)
    private var job: Job? = null
    internal fun cancel() { job?.cancel() }

    /** [marked]가 아니면 Viewer 문서는 원본 PDF 그대로다. [own]이면 it:da로 다시 열 수 있는 파일도 함께 둔다 */
    fun start(folder: Folder, viewer: Boolean, marked: Boolean, own: Boolean, place: () -> Place) {
        if (job?.isActive == true) return
        progress = "준비하는 중"
        job = model.viewModelScope.launch {
            try { done = withContext(Dispatchers.IO) { copy(folder, viewer, marked, own, place()) } }
            catch (e: CancellationException) { done = "멈췄어요. 이미 만든 파일은 고른 곳에 남아 있어요."; throw e }
            catch (_: Exception) { done = "저장하지 못했어요. 고른 곳에 쓸 수 있는지와 남은 공간을 확인해 주세요." }
            finally { progress = null }
        }
    }

    internal suspend fun copy(folder: Folder, viewer: Boolean, marked: Boolean, own: Boolean, place: Place): String = coroutineScope {
        val tree = FolderTree(model.allFolders().filter { it.viewer == viewer }); val within = tree.under(folder.id)
        val books = model.textbooks.first().toSet().let { t -> model.books.first().filter { !it.trashed && (it.id in t) == viewer && it.shelf(viewer) in within } }; val words = model.firstWords.first()
        var at = 0; var made = 0; val missed = mutableListOf<String>()
        suspend fun put(f: Folder, to: Place) {
            val here = to.folder(fileName(f.name)); val used = HashSet<String>()
            for (n in books.filter { it.shelf(viewer) == f.id }) {
                ensureActive()
                val title = n.called(words[n.id]); progress = "${++at} / ${books.size}  $title"
                val base = fileName(title); var name = base; var k = 2; while (!used.add(name.lowercase())) name = "$base ${k++}"
                try {
                    val doc = checkNotNull(model.store.load(n.id)); val raw = if (viewer && !marked) doc.sheets.firstNotNullOfOrNull { it.page.pdfId } else null
                    here.file("$name.pdf", "application/pdf") { out ->
                        if (raw != null) pdfFile(model.getApplication<android.app.Application>().filesDir, raw).inputStream().use { it.copyTo(out) }
                        else writeNotePdf(model.getApplication(), doc.sheets, PdfOptions(), model.store::image, out) { ensureActive() }
                    }
                    if (own) here.file("$name.ocrnote", BACKUP_MIME) { out -> model.db.backup(model.getApplication<android.app.Application>().filesDir, BackupScope(n.id), out) { ensureActive() } }
                    made++
                } catch (e: CancellationException) { throw e } catch (_: Exception) { missed += title }
            }
            for (k in tree.of(f.id)) put(k, here)
        }
        model.flush(); put(folder, place)
        val what = if (viewer) "문서" else "노트"
        "'${folder.plainName}' 폴더와 $what ${made}권을 저장했어요." + if (missed.isEmpty()) "" else "\n${missed.size}권은 저장하지 못했어요: ${missed.take(5).joinToString(", ")}" + if (missed.size > 5) " 외" else ""
    }
}

/** 저장하기 전에 고르는 창 */
@Composable
internal fun FolderSaveSheet(f: Folder, tree: FolderTree, model: NotesModel, viewer: Boolean, close: () -> Unit) {
    val p = LocalPalette.current; val resolver = androidx.compose.ui.platform.LocalContext.current.applicationContext.contentResolver
    var marked by rememberSaveable { mutableStateOf(true) }; var own by rememberSaveable { mutableStateOf(false) }
    val books by model.books.seen(emptyList()); val textbooks by model.textbooks.seen(emptyList()); val within = remember(tree, f.id) { tree.under(f.id) }
    val count = books.count { !it.trashed && (it.id in textbooks) == viewer && it.shelf(viewer) in within }
    val pick = rememberLauncherForActivityResult(OpenDocumentTree()) { uri -> if (uri != null) { model.folderSave.start(f, viewer, marked, own) { TreePlace.of(resolver, uri) }; close() } }
    ShelfSheet("휴대폰에 저장", close) {
        T(listOfNotNull("'${f.plainName}' 폴더", (within.size - 1).takeIf { it > 0 }?.let { "안의 폴더 ${it}개" }, "${if (viewer) "문서" else "노트"} ${count}권").joinToString(", "), 15.sp, Modifier.padding(horizontal = 4.dp, vertical = 4.dp))
        T("고른 곳에 같은 모양의 폴더를 만들고 PDF로 넣어요. 지금 것을 한 번 베껴 두는 것이라, 나중에 고친 내용은 따라가지 않아요.", 13.sp, Modifier.padding(horizontal = 4.dp).padding(bottom = 8.dp), p.mut)
        if (viewer) Segments(listOf(true to "표시한 것까지", false to "원본만"), marked, Modifier.fillMaxWidth().padding(vertical = 6.dp), fill = true) { marked = it }
        Toggle("it:da 파일도 함께", "다시 가져와서 이어 쓸 수 있는 파일이에요", own) { own = it }
        WideRow("저장할 곳 고르기", Glyph.FOLDER) { try { pick.launch(null) } catch (_: Exception) { model.folderSave.done = "폴더를 고르는 창을 열지 못했어요."; close() } }
    }
}

/** 저장하는 동안과 끝난 뒤의 알림. 화면을 옮겨도 보인다 */
@Composable
fun FolderSaveHost(model: NotesModel) {
    val s = model.folderSave
    s.progress?.let { GuardedAlert(onDismissRequest = {}, title = { SectionTitle("휴대폰에 저장하는 중") }, text = { Column { Muted(it); LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 10.dp)) } }, confirmButton = { SmallAction("멈추기", action = s::cancel) }) }
    if (s.progress == null) s.done?.let { GuardedAlert(onDismissRequest = { s.done = null }, title = { SectionTitle("휴대폰에 저장") }, text = { Muted(it) }, confirmButton = { SmallAction("확인") { s.done = null } }) }
}
