package kr.ocrnote.ui.note

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.compose.runtime.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kr.ocrnote.Recorder
import kr.ocrnote.core.note.*
import kr.ocrnote.data.*
import kr.ocrnote.ui.photo.bytes
import kr.ocrnote.scan.*
import kr.ocrnote.pdf.*

/** 표지로 고른 사진. 보일 자리는 나중에도 바꿀 수 있게 통째로 두고 크기만 줄인다. 원본은 건드리지 않는다 */
internal fun Context.coverBitmap(key: String): Bitmap = withImportFile { file ->
    val uri = Uri.parse(key.removePrefix(CoverShot.PENDING))
    checkNotNull(contentResolver.openInputStream(uri)).use { input ->
        file.outputStream().use { input.copyTo(it) }
    }
    val source = readPhoto(file); val scale = 1600f / maxOf(source.width, source.height)
    val w = if (scale < 1) (source.width * scale).toInt().coerceAtLeast(1) else source.width; val h = if (scale < 1) (source.height * scale).toInt().coerceAtLeast(1) else source.height
    val result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    Canvas(result).apply {
        // 투명한 그림도 흰 종이 위에 놓는다
        drawColor(-1)
        scale(w.toFloat() / source.width, h.toFloat() / source.height)
        drawBitmap(source, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
    }
    source.recycle()
    result
}

const val MEMO_BOOK = "메모"
internal const val PHONE_WIDTH = 390f
internal const val PHONE_HEIGHT = 844f
/** 글 양옆 여백 */
internal val Page.textMargin get() = if (width < 560) 28f else kr.ocrnote.core.note.MARGIN

class NotesModel private constructor(app: Application, private val state: SavedStateHandle,
    internal val db: NoteDatabase, private val parent: NotesModel?, internal val reading: Boolean = false) : AndroidViewModel(app) {
    constructor(app: Application, state: SavedStateHandle) : this(
        app, state, app.notesDatabase()
    )
    internal constructor(app: Application, state: SavedStateHandle, db: NoteDatabase) : this(app, state, db, null)

    internal val ink: InkSettings = parent?.ink ?: InkSettings(app)
    internal val backups = BackupState()
    private val modelJob = viewModelScope.coroutineContext.job
    internal lateinit var cleanup: Job
        private set

    // 화면 수집이 끝나면 emitAll이 채널을 취소한다. 먼저 모델이 끝나도 Room 조회는
    // viewModelScope의 자식이므로 DB를 닫기 전에 진행 중인 쿼리까지 기다릴 수 있다.
    private fun <T> Flow<T>.inModel(): Flow<T> = Known(flow {
        emitAll(this@inModel.produceIn(viewModelScope))
    })
    val folderSave: FolderSave by lazy { parent?.folderSave ?: FolderSave(this) }
    /** 손글씨 읽기. 딸린 화면도 하나를 함께 쓴다 */
    val hand: HandWork by lazy { parent?.hand ?: HandWork(this) }
    internal val penWords by lazy { PenWords(this) }
    internal fun say(text: String) = android.widget.Toast.makeText(getApplication(), text, android.widget.Toast.LENGTH_SHORT).show()
    internal val faces: Faces by lazy { parent?.faces ?: Faces(getApplication()) }

    internal var autoReview by mutableStateOf(app.reviewPrefs.getBoolean("auto", false))
    internal fun reviews(auto: Boolean) = db.reviews().cards(auto).inModel()
    internal fun chosen() = db.reviews().chosen().inModel()
    internal fun reviewAction(block: (ReviewDao) -> Unit) = perform("복습을 저장하지 못했습니다.") {
        withContext(Dispatchers.IO) { block(db.reviews()) }
    }

    internal suspend fun reviewContent(card: ReviewCard) = readFromScreen {
        db.runInTransaction<ReviewContent?> {
            if (card.snapshot != null) {
                val e = db.search().excerpt(card.id) ?: return@runInTransaction null
                val sheet = store.firstSheet(card.snapshot) ?: return@runInTransaction null
                ReviewContent(sheet, card.page?.let { Flash(it, e.x, e.y, e.w, e.h) },
                    "${e.noteTitle.ifBlank { "발췌" }} · ${e.pageNumber}쪽")
            } else {
                val page = card.page?.let(db.notes()::page) ?: return@runInTransaction null
                val sheet = store.readSheet(page)
                sheet.marks.find { it.id == card.id }?.let { m -> val b = m.boxes.around(); return@runInTransaction ReviewContent(sheet, Flash(page.id, b.x, b.y, b.w, b.h),
                    "${db.notes().note(page.noteId)?.displayTitle?.ifBlank { null } ?: "문서"} · ${page.position + 1}쪽", m) }
                val tape = sheet.strokes.find { it.id == card.id } ?: return@runInTransaction null
                val box = Picked(strokes = listOf(tape)).bounds
                ReviewContent(sheet.copy(layers = sheet.layers.map {
                    if (it.id == tape.layerId) it.copy(visible = true) else it
                }), Flash(page.id, box.x, box.y, box.w, box.h), "가리개 · ${page.position + 1}쪽")
            }
        }
    }

    val textbooks = db.notes().textbooks().inModel()
    val books = db.notes().books().inModel()
    /** Note의 폴더. Viewer의 폴더는 [readFolders]다 */
    val folders = db.notes().folders().map { l -> l.filter { !it.viewer } }.inModel()
    val readFolders = db.notes().folders().map { l -> l.filter { it.viewer } }.inModel()
    private val shelving = Mutex()
    /** 열려 있는 정리하기 화면 */
    var desk by mutableStateOf<Tidy?>(null)
    /** 폴더와 노트의 자리를 바꾼다. 끝나면 그대로 되돌리는 일을 건네준다 */
    fun allFolders() = kotlinx.coroutines.runBlocking(Dispatchers.IO) { db.notes().allFolders() }
    @androidx.annotation.VisibleForTesting fun allNotes() = kotlinx.coroutines.runBlocking(Dispatchers.IO) { db.notes().books().first() }
    fun shelve(plan: ShelfPlan, done: (ShelfPlan) -> Unit = {}) { viewModelScope.launch {
        try { val back = shelving.withLock { withContext(Dispatchers.IO) { db.shelve(plan) } }; done(back) }
        catch (e: CancellationException) { throw e } catch (_: Exception) { error = "폴더를 바꾸지 못했습니다." }
    } }
    var folder by mutableStateOf(state.get<String>("folder"))
        private set

    internal val pageCounts = db.notes().pageCounts().inModel()
    internal val studyPages = db.notes().studyPages().inModel()
    internal val linkedPages = db.notes().linkedPages().inModel()
    internal fun backlinks(id: String) = db.notes().backlinks(id).inModel()
    /** 두 손가락으로 그림을 돌리는 중. 쪽은 벌어지지 않는다 */
    internal var twisting = false
    /** 그림을 옮기거나 돌리는 동안에는 메뉴 줄을 숨긴다 */
    internal var handling by mutableStateOf<String?>(null)
    internal var jump by mutableStateOf<Backlink?>(null)
    /** 이름 없는 노트에 대신 보일 첫 줄 */
    val firstWords = db.notes().firstWords().map { l -> l.mapNotNull { w -> w.title?.lines()?.firstOrNull(String::isNotBlank)?.trim()?.let { w.id to it } }.toMap() }.inModel()
    internal val tabs = db.notes().tabs().combine(firstWords) { l, words -> l.map { if (kr.itda.core.withoutEmoji(it.title).isBlank()) it.copy(title = kr.itda.core.withEmoji(kr.itda.core.emojiOf(it.title), words[it.member.noteId] ?: "제목 없음")) else it } }.inModel()
    internal val bundles = db.notes().bundles().inModel()
    internal var paired by mutableStateOf(false)
    internal val links = LinkSession(this)
    private val children = androidx.lifecycle.ViewModelStore()
    private val partnerModel = lazy {
        val factory = androidx.lifecycle.viewmodel.viewModelFactory {
            initializer { NotesModel(getApplication(), SavedStateHandle(), db, this@NotesModel) }
        }
        androidx.lifecycle.ViewModelProvider(children, factory)[NotesModel::class.java]
    }
    internal val partner by partnerModel
    internal val partnerOpen get() = paired
    private val readerModel = lazy {
        val factory = androidx.lifecycle.viewmodel.viewModelFactory {
            initializer { NotesModel(getApplication(), SavedStateHandle(), db, this@NotesModel, true) }
        }
        androidx.lifecycle.ViewModelProvider(children, factory)["reader", NotesModel::class.java]
    }
    private val boardModel = lazy {
        val factory = androidx.lifecycle.viewmodel.viewModelFactory { initializer { NotesModel(getApplication(), SavedStateHandle(), db, this@NotesModel) } }
        BoardPen(androidx.lifecycle.ViewModelProvider(children, factory)["board", NotesModel::class.java])
    }
    private val scratchModel = lazy {
        val factory = androidx.lifecycle.viewmodel.viewModelFactory { initializer { NotesModel(getApplication(), SavedStateHandle(), db, this@NotesModel) } }
        BoardPen(androidx.lifecycle.ViewModelProvider(children, factory)["scratch", NotesModel::class.java])
    }
    /** Viewer. 펜과 저장소는 함께 쓰고, 연 교재는 따로다 */
    val reader: Reader by lazy { Reader(this, readerModel.value) }
    /** 교재 옆에서 함께 쓰는 공책일 때만 이어 적을 곳을 묻는다 */
    private val study get() = if (reading) null else parent?.links

    /** 하던 일이 끝나는 대로 연다 */
    fun openSoon(id: String, page: String? = null) {
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) { while (busy) delay(16); openBook(id, page) }
    }

    /** 고친 것을 지금 저장하고 기다린다 */
    internal suspend fun settle() { timer?.cancel(); persist() }

    /** 저장된 것이 바뀌었으면 다시 읽는다. [shared]에 든 책은 다른 화면에서도 열려 있어 꼭 다시 읽는다 */
    internal suspend fun refresh(shared: Set<String>): Boolean {
        while (busy) delay(16)
        val id = document?.note?.id ?: return false
        settle()
        val next = withContext(Dispatchers.IO) {
            val row = db.notes().note(id)
            if (row != null && id !in shared && !row.trashed && row == saved?.note) return@withContext document
            if (row == null || row.trashed) null else store.load(id)
        }
        if (next === document) return false
        clearSelection()
        current = current.coerceIn(0, next?.sheets?.lastIndex ?: 0)
        saved = next
        document = next
        return true
    }

    internal fun clips(book: String) = db.notes().clips(book).inModel()

    /** [from]이 보는 교재 쪽의 [r]을 그림으로 떠서 공책에 붙인다. 공책이 없으면 [draft]로 만든다 */
    internal fun excerpt(from: NotesModel, cuts: List<CutPart>, label: String, noteId: String?, draft: Note, at: DropTarget?,
        done: (id: String, title: String, page: String, undo: () -> Unit) -> Unit) = perform("노트에 붙이지 못했습니다.") {
        val app = getApplication<Application>()
        val (sheet, r) = cuts.first(); val pieces = cuts.map { c -> from.crop(c.sheet, c.region, false).let { withContext(Dispatchers.Default) { it.onlyInside(c.loop) } } }
        // 여러 쪽에서 오린 조각은 위아래로 이어 그림 한 장으로 만든다
        val bitmap = if (pieces.size == 1) pieces[0] else withContext(Dispatchers.Default) { stitch(cuts, pieces) }
        val across = cuts.maxOf { (it.region.right - it.region.left) * it.sheet.page.width }
        val path = withContext(Dispatchers.IO) {
            app.withImportFile { file ->
                file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                file.inputStream().use(store::copyImage)
            }
        }
        val link = SourceLink(sheet.page.noteId, sheet.page.id, sheet.page.position + 1, r.left, r.top, r.right, r.bottom, label)
        fun live(id: String?) = listOfNotNull(this, partner.takeIf { paired }).find { id != null && it.document?.note?.id == id }
        live(noteId)?.takeIf { it !== this }?.let { while (it.busy) delay(16) }
        val open = live(noteId)
        val old = open?.document ?: noteId?.let { withContext(Dispatchers.IO) { store.load(it) } }
        val doc = old ?: Document(draft, listOf(firstPage(draft)))
        val index = at?.let { t -> doc.sheets.indexOfFirst { it.page.id == t.page }.takeIf { it >= 0 } } ?: open?.current
            ?: doc.sheets.indexOfFirst { it.page.id == views.getString("${doc.note.id}.page", null) }.takeIf { it >= 0 } ?: 0
        val room = sheet.page.width - sheet.page.rightMargin
        val placed = doc.place(index, link, path, bitmap.height.toFloat() / bitmap.width, (across / room * 342f).coerceIn(150f, 300f) / 350f, at?.at)
        val stamped = placed.doc.copy(note = doc.note.copy(updatedAt = System.currentTimeMillis()))
        if (open != null) open.put(placed) else withContext(Dispatchers.IO) { store.save(stamped) }
        val id = doc.note.id; val page = placed.doc.sheets[placed.index].page.id
        if (open == null) views.edit().putString("$id.page", page).apply()
        done(id, doc.note.displayTitle, page) { drop(id, setOf(placed.element.id), setOfNotNull(page.takeIf { placed.added }), old == null) }
    }
    /** 다른 앱이 공유한 사진을 노트에 넣는다. 보던 쪽의 빈 자리부터 차례로 놓고, 모자라면 새 쪽을 만든다. 노트가 없으면 [draft]로 만든다. 원본은 그대로 두고 베낀 것을 넣는다 */
    fun receive(photos: List<kr.ocrnote.ui.photo.ShelfPhoto>, noteId: String?, draft: Note, done: (id: String, title: String, count: Int, undo: () -> Unit) -> Unit, failed: () -> Unit) = perform("사진을 넣을 수 없습니다.") {
        fun live(id: String?) = listOfNotNull(this, partner.takeIf { paired }).find { id != null && it.document?.note?.id == id }
        val made = withContext(Dispatchers.IO) { photos.mapNotNull { x -> runCatching { val path = checkNotNull(getApplication<Application>().contentResolver.openInputStream(x.uri)).use(store::copyImage); origins.put(path, x); val f = store.image(path); Triple(path, imageRatio(f), imagePixels(f)) }.getOrNull() } }
        if (made.isEmpty()) { failed(); return@perform }
        try {
            live(noteId)?.takeIf { it !== this }?.let { while (it.busy) delay(16) }
            val open = live(noteId); val old = open?.document ?: noteId?.let { withContext(Dispatchers.IO) { store.load(it) } }; var doc = old ?: Document(draft, listOf(firstPage(draft))); val id = doc.note.id; val gone = HashSet<String>(); val added = HashSet<String>()
            var at = open?.current ?: doc.sheets.indexOfFirst { it.page.id == views.getString("$id.page", null) }.takeIf { it >= 0 } ?: 0
            for ((path, ratio, pixels) in made) { val wide = if (ratio > 1) .62f else .8f; val w = doc.sheets[at].page.width; val placed = doc.place(at, null, path, 1 / ratio, minOf(wide, maxOf(.2f, pixels * .5f / w)))
                if (open != null) open.put(placed); doc = open?.document ?: placed.doc; at = placed.index; gone += placed.element.id; if (placed.added) added += doc.sheets[at].page.id }
            if (open == null) { withContext(Dispatchers.IO) { store.save(doc.copy(note = doc.note.copy(updatedAt = System.currentTimeMillis()))) }; views.edit().putString("$id.page", doc.sheets[at].page.id).apply() } else open.persist()
            done(id, doc.note.displayTitle, made.size) { drop(id, gone, added, old == null) }
        } catch (e: Exception) { failed(); throw e }
    }
    private fun put(placed: Placed) {
        val page = placed.doc.sheets[placed.index].page.id
        if (!placed.added) history.record(Edit.Group(page, placed.element.layerId, Picked(), Picked(elements = listOf(placed.element)), placed.element.layerId))
        change(placed.doc)
        if (current != placed.index) { current = placed.index; scrollTo = placed.index }
    }
    /** 붙인 조각을 뗀다. 붙이면서 만든 빈 쪽과 공책도 함께 뺀다 */
    private fun drop(id: String, gone: Set<String>, added: Set<String>, book: Boolean) = perform("되돌릴 수 없습니다.") {
        fun Document.without() = copy(sheets = sheets.map { s -> s.copy(elements = s.elements.filterNot { it.id in gone }) }
            .let { l -> l.filterNot { l.size > 1 && it.page.id in added && it.isBlank() } }.mapIndexed { i, s -> if (s.page.position == i) s else s.copy(page = s.page.copy(position = i)) })
        val open = listOfNotNull(this, partner.takeIf { paired }).find { it.document?.note?.id == id }
        if (open != null) { val next = open.document!!.without(); open.current = open.current.coerceAtMost(next.sheets.lastIndex); open.change(next) }
        else withContext(Dispatchers.IO) { store.load(id)?.without()?.let { if (book && it.sheets.all(Sheet::isBlank)) store.delete(id) else store.save(it) } }
    }

    /** 양식의 빈 사본을 만든다. 원문 파일은 함께 쓰고 필기와 표시만 따로 저장한다 */
    internal suspend fun copyForm(form: String, title: String): String = withContext(Dispatchers.IO) { store.copyForm(form, title) }
    internal suspend fun markForm(id: String, on: Boolean) = withContext(Dispatchers.IO) { db.notes().note(id)?.let { store.update(it.copy(asForm = on)) } }
    internal fun trash(id: String, on: Boolean) = perform("바꾸지 못했습니다.") { withContext(Dispatchers.IO) { db.notes().note(id)?.let { store.update(it.copy(trashed = on)) } } }
    internal fun unform(id: String) { viewModelScope.launch { markForm(id, false) } }
    internal suspend fun rowOf(id: String) = readFromScreen { db.notes().note(id) }

    internal fun manage(member: Member? = null, remove: Boolean = false, new: Note? = null) =
        perform("나란히 볼 노트를 저장할 수 없습니다.") {
            val id = document!!.note.id
            withContext(Dispatchers.IO) {
                db.runInTransaction {
                    db.notes().create(StudyBundle(id))
                    if (new != null) store.save(Document(new))
                    if (member != null) {
                        if (remove) db.notes().remove(member) else db.notes().put(member)
                    }
                }
            }
        }

    internal fun switchTo(id: String?, page: String? = null) = perform("노트를 열 수 없습니다.") {
        timer?.cancel()
        persist()
        val next = withContext(Dispatchers.IO) { id?.let(store::load) }
        clearSelection()
        editing = null
        restoreView(next, page)
        scrollTo = current.takeIf { page != null }
        saved = next
        document = next
        if (parent == null) state["noteId"] = id
    }

    private suspend fun <T> readFromScreen(query: () -> T): T {
        val read = viewModelScope.async(Dispatchers.IO) { query() }
        return try { read.await() } finally { read.cancel() }
    }

    internal suspend fun firstSheet(id: String) = readFromScreen { store.firstSheet(id) }
    /** 마지막에 보던 쪽. 없으면 첫 쪽 */
    internal suspend fun lastSheet(id: String) = readFromScreen {
        views.getString("$id.page", null)?.let(db.notes()::page)?.takeIf { it.noteId == id }?.let(store::readSheet) ?: store.firstSheet(id)
    }

    /** 마지막에 보던 쪽. 아직 아무것도 쓰지 않은 쪽이면 그 앞에서 쓴 쪽을 찾는다 */
    internal suspend fun lastWritten(id: String) = readFromScreen {
        val at = views.getString("$id.page", null)?.let(db.notes()::page)?.takeIf { it.noteId == id }?.let(store::readSheet) ?: store.firstSheet(id)
        if (at == null || at.page.pdfId != null || at.written() != null) at
        else db.notes().pages(id).filter { it.position < at.page.position }.sortedByDescending { it.position }.take(20).firstNotNullOfOrNull { p -> store.readSheet(p).takeIf { it.page.pdfId != null || it.written() != null } } ?: at
    }

    internal suspend fun lastPage(id: String): Int? = readFromScreen { views.getString("$id.page", null)?.let(db.notes()::page)?.takeIf { it.noteId == id }?.position ?: 0 }

    suspend fun nameOf(id: String) = readFromScreen { db.notes().note(id)?.displayTitle }
    internal suspend fun pagesIn(id: String) = readFromScreen { db.notes().pages(id) }
    internal suspend fun highlightsIn(id: String) = readFromScreen { db.notes().bookHighlights(id) }
    internal suspend fun sheetOf(id: String, page: String) = readFromScreen { db.notes().page(page)?.takeIf { it.noteId == id }?.let(store::readSheet) }

    /** 일정에서 새로 연 공책. 아무것도 쓰지 않고 닫으면 남기지 않는다 */
    private var untouched: String? = null
    private var fresh: Document? = null
    fun keepNew() { untouched = null }
    /** 일정 이름으로 새 공책을 열고 그 번호를 돌려준다 */
    fun startBook(title: String): String {
        val note = Note(title = title, paper = kr.ocrnote.data.Paper.LINED, cover = "none")
        if (document == null) { open(newBook = Document(note, listOf(firstPage(note)))); untouched = note.id }
        else perform("노트를 만들 수 없습니다.") {
            withContext(Dispatchers.IO) { withCover(note) { store.save(Document(it, listOf(firstPage(it)))) } }
            switchLater(note.id)
        }
        return note.id
    }
    private fun switchLater(id: String) { viewModelScope.launch { while (busy) kotlinx.coroutines.delay(16); switchTo(id) } }

    /** 메모를 "메모" 공책 끝에 옮겨 적는다. 공책이 없으면 만든다. [done]에 되돌리기를 넘긴다 */
    fun keepMemo(text: String, done: (() -> Unit) -> Unit) = keepMemo(text, null) { _, undo -> done(undo) }
    /** 메모를 공책([into]) 끝에 옮겨 적는다. [done]에 옮긴 자리와 되돌리기를 넘긴다 */
    fun keepMemo(text: String, into: String?, done: (Material, () -> Unit) -> Unit) {
        // 옆에 편 공책은 그 화면이 저장한다
        if (into != null && paired && partner.document?.note?.id == into) return partner.keepMemo(text, into, done)
        putMemo(text, into, done)
    }
    private fun putMemo(text: String, into: String?, done: (Material, () -> Unit) -> Unit) = perform("메모를 옮길 수 없습니다.") {
        val items = listOf(kr.ocrnote.core.note.Content(text))
        val now = document?.takeIf { if (into != null) it.note.id == into else kr.itda.core.withoutEmoji(it.note.title) == MEMO_BOOK }
        val old = now ?: withContext(Dispatchers.IO) { (into ?: db.notes().endingWith(MEMO_BOOK).firstOrNull { kr.itda.core.withoutEmoji(it.title) == MEMO_BOOK }?.id)?.let(store::load) }
        val base = old ?: Document(Note(title = MEMO_BOOK, cover = "none", paper = kr.ocrnote.data.Paper.LINED))
        val next = base.insert(base.sheets.lastIndex, items).first
        val note = base.note.id
        if (now != null) change(next) else withContext(Dispatchers.IO) { if (old == null) withCover(next.note) { store.save(next.copy(note = it)) } else store.save(next.copy(note = next.note.copy(updatedAt = System.currentTimeMillis()))) }
        val had = base.sheets.flatMapTo(HashSet()) { s -> s.elements.map { it.id } + s.page.id }
        val made = next.sheets.flatMapTo(HashSet()) { s -> s.elements.map { it.id } + s.page.id } - had
        fun Document.without() = copy(sheets = sheets.filterNot { it.page.id in made }.map { s -> s.copy(elements = s.elements.filterNot { it.id in made }) })
        val sheet = next.sheets.first { s -> s.elements.any { it.id in made } }; val put = sheet.elements.filter { it.id in made }
        val x = put.minOf { it.x }; val y = put.minOf { it.y }
        val area = listOf(kr.ocrnote.core.note.PaperBox(x, y, put.maxOf { it.x + it.w } - x, put.maxOf { it.y + it.h } - y)).encodeArea()
        done(Material(note, sheet.page.id, next.sheets.indexOf(sheet), next.note.displayTitle, false, area)) {
            perform("되돌릴 수 없습니다.") {
                val open = document
                if (open?.note?.id == note) change(open.without())
                else withContext(Dispatchers.IO) { if (old == null) store.delete(note) else store.load(note)?.let { store.save(it.without()) } }
            }
        }
    }

    /** 새 공책 창 */
    var creating by mutableStateOf(false)
    /** 복습 화면 */
    var reviewing by mutableStateOf(false)
    /** 다른 앱에서 백업 파일을 열 때마다 하나씩 는다 */
    var arrived by mutableIntStateOf(0)
    // 획을 그을 때마다 document가 바뀐다. 앱의 바탕은 노트를 열고 닫거나 쪽을 옮길 때만 다시 짜이게 답만 알린다
    val editingBook by derivedStateOf { document != null }
    /** 펴 둔 노트 */
    val openId by derivedStateOf { document?.note?.id }
    /** 펴 둔 것이 문서 파일이다 */
    val isBook by derivedStateOf { document?.sheets?.any { it.page.pdfId != null } == true }
    /** 책장의 스크롤. 노트를 닫거나 다른 탭에 다녀와도 보던 자리다 */
    internal val shelf = androidx.compose.foundation.lazy.grid.LazyGridState()
    internal var shelfSpot = 0 to 0
    /** 지금 보는 쪽 */
    val here by derivedStateOf { document?.let { it.sheets.getOrNull(current)?.page?.id } }
    fun openBook(id: String, page: String? = null) = if (document == null) open(id, page = page) else switchTo(id, page)
    /** 폴더를 만들고 기다린다 */
    fun putFolder(value: Folder) = db.notes().insert(value)
    /** 쪽만 크게 보는 동안 도구와 메인탭을 숨긴다 */
    var full by ink::full
    /** 글로 쓰는 중인지 */
    val writing get() = ink.text

    /** 태블릿 위쪽에 꽂아 둔 공책들 */
    internal var opened by mutableStateOf(app.getSharedPreferences("pageViews", 0).getString("opened", "").orEmpty().split(',').filter { it.isNotEmpty() })
        private set

    internal fun keepOpen(ids: List<String>) {
        opened = ids.takeLast(8)
        views.edit().putString("opened", opened.joinToString(",")).apply()
    }

    /** 나란히 보던 것을 접고 다른 공책을 연다. 옆 공책을 먼저 저장해야 방금 쓴 것이 빠지지 않는다 */
    internal fun alone(id: String) {
        if (!paired) return switchTo(id)
        if (partner.busy) return
        perform("노트를 열 수 없습니다.") {
            partner.timer?.cancel()
            partner.persist()
            persist()
            val next = withContext(Dispatchers.IO) { store.load(id) } ?: return@perform
            partner.clearSelection(); partner.editing = null
            partner.document = null; partner.saved = null
            links.reset()
            paired = false
            clearSelection(); editing = null
            restoreView(next)
            saved = next; document = next
            state["noteId"] = id
        }
    }

    /** 이 공책을 교재와 묶고 나란히 연다 */
    internal fun joinBook(book: String, color: Int) {
        val id = document?.note?.id ?: return
        perform("나란히 볼 노트를 저장할 수 없습니다.") {
            withContext(Dispatchers.IO) {
                db.runInTransaction {
                    db.notes().create(StudyBundle(book))
                    db.notes().put(Member(book, id, color, 0))
                }
            }
            views.edit().putString("$book.member", id).putBoolean("$book.paired", true).apply()
        }
        viewModelScope.launch { while (busy) delay(16); switchTo(book) }
    }

    fun quickNote() = Note(folderId = folder, cover = "none", paper = ink.paper ?: if (phone) kr.ocrnote.data.Paper.LINED else kr.ocrnote.data.Paper.BLANK).let { open(newBook = Document(it, listOf(firstPage(it)))) }
    /** 휴대폰에서는 글씨가 작아지지 않게 폭이 좁은 쪽으로 만든다 */
    private fun firstPage(note: Note) = Sheet(if (phone) Page(noteId = note.id, position = 0, paper = note.paper, width = PHONE_WIDTH, height = PHONE_HEIGHT, paperData = gapData(WIDE_LINE)) else Page(noteId = note.id, position = 0, paper = note.paper))

    internal suspend fun source(link: SourceLink): Sheet? {
        document?.sheets?.find { it.page.id == link.pageId }?.let { return it }
        return readFromScreen {
            db.runInTransaction<Sheet?> { db.notes().page(link.pageId)?.let(store::readSheet) }
        }
    }

    internal fun connect(target: DropTarget, link: SourceLink, bitmap: Bitmap?, read: Boolean) =
        perform("이음을 만들 수 없습니다.") {
            val doc = document ?: return@perform
            val sheet = doc.sheets.first { it.page.id == target.page }
            if (!writable(sheet)) return@perform
            val app = getApplication<Application>()
            val text = if (!read || bitmap == null) "" else withContext(Dispatchers.Default) {
                try {
                    selectRegion(bitmap, PixelBox(0,0,bitmap.width,bitmap.height), ImportMode.TEXT) {
                        recognizePage(app, it, {}, {})
                    }.texts.joinToString("\n")
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Keep the original region accessible when local recognition is unavailable.
                    ""
                }
            }
            if (read && text.isBlank()) error = "글자를 인식하지 못해 링크만 넣었습니다."
            val path = if (bitmap == null || read) null else withContext(Dispatchers.IO) {
                app.withImportFile { file ->
                    file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                    file.inputStream().use(store::copyImage)
                }
            }
            val box = linkPlacement(target.at, sheet.page.width, sheet.page.height, text,
                if (path == null) null else bitmap!!.width.toFloat() / bitmap.height)
            val element = Element(layerId = sheet.activeId, z = sheet.nextZ(),
                type = if (path == null) BlockType.TEXT else BlockType.IMAGE,
                x = box.x, y = box.y, w = box.w, h = box.h, text = text, imagePath = path,
                link = link.copy(label = link.label.ifBlank { text.take(18).ifBlank { "이음" } }))
            val edit = Edit.Group(sheet.page.id, sheet.activeId, Picked(), Picked(elements = listOf(element)), sheet.activeId)
            history.record(edit)
            replaceSheet(doc, edit.apply(sheet, false))
        }


    fun enter(id: String?) {
        folder = id
        state["folder"] = id
    }

    fun addFolder(value: Folder) = perform("폴더를 만들 수 없습니다.") {
        withContext(Dispatchers.IO) { db.notes().insert(value) }
    }

    private fun <T> withCover(note: Note, save: (Note) -> T): T {
        val shot = CoverShot.parse(note.cover)?.takeIf { !it.saved } ?: return save(note)
        val kept = shot.copy(source = store.copyCover(getApplication<Application>().coverBitmap(shot.source)))
        try {
            return save(note.copy(cover = kept.encode()))
        } catch (e: Exception) {
            store.image(kept.path!!).delete()
            throw e
        }
    }

    fun update(note: Note) = perform("노트를 변경할 수 없습니다.") {
        withContext(Dispatchers.IO) { withCover(note) { store.update(it.copy(updatedAt = System.currentTimeMillis())) } }
    }

    val store: NoteStore = parent?.store ?: NoteStore(db, app.filesDir, app.cacheDir) { path ->
        clipboard?.elements?.any { it.imagePath == path } == true || histories.values.any { it.keeps(path) }
    }
    // 마이크 권한을 거부하면 녹음 단추를 끈다. 설정에서 허용한 뒤 앱을 다시 열면 풀린다.
    internal var micDenied by mutableStateOf(false)
    internal var recordingError by mutableStateOf<String?>(null)
    internal val player = LecturePlayer(app.filesDir, store)
    internal fun deleteRecording(recording: Recording) = perform("녹음을 지울 수 없습니다.") {
        withContext(Dispatchers.IO) { store.deleteRecording(recording.id) }
        player.forget(recording.id)
        // 메모리의 필기에서도 시점을 지워야 다음 저장 때 되살아나지 않는다.
        fun forget(doc: Document?) = doc?.copy(sheets = doc.sheets.map { sheet ->
            sheet.copy(
                strokes = sheet.strokes.map { if (it.recordingId == recording.id) it.copy(recordingId = null, recordingMs = 0) else it },
                elements = sheet.elements.map { if (it.recordingId == recording.id) it.copy(recordingId = null, recordingMs = 0) else it })
        })
        document = forget(document)
        saved = forget(saved)
    }

    /** 녹음 중이면 지금 쓰는 필기에 붙일 시점. 다른 공책을 쓰고 있으면 붙이지 않는다. */
    internal fun stamp(deltas: List<Int> = emptyList()): Stamp? {
        val live = Recorder.live?.takeIf { it.noteId == document?.note?.id } ?: return null
        return Stamp(live.id, strokeStartMs(android.os.SystemClock.elapsedRealtime() - live.startedAt, deltas))
    }
    internal val export = NoteExport(app, viewModelScope, store, state, { lastPage(it) }) { id, out -> val on = kotlinx.coroutines.currentCoroutineContext(); db.backup(app.filesDir, BackupScope(id), out) { on.ensureActive() } }
    var document by mutableStateOf<Document?>(null)
        internal set
    internal val traces = TraceShelf()
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    internal val recognized = android.util.LruCache<String, List<List<PdfBox>>>(16)
    private val histories: java.util.concurrent.ConcurrentHashMap<String, EditHistory> = parent?.histories ?: java.util.concurrent.ConcurrentHashMap<String, EditHistory>()
    internal val history get() = histories.getOrPut(checkNotNull(document).note.id) { EditHistory() }
    private var timer: Job? = null
    private val writes = Mutex()
    private var saved by mutableStateOf<Document?>(null)
    val isSaved get() = saved === document
    var current by mutableIntStateOf(0)
    internal class TextEdit(val id: String, val position: androidx.compose.ui.geometry.Offset? = null) {
        var value by mutableStateOf<androidx.compose.ui.text.input.TextFieldValue?>(null)
        var typing by mutableStateOf<kr.ocrnote.core.note.Letter?>(null)
    }
    internal var editing by mutableStateOf<TextEdit?>(null)
    var selected by mutableStateOf<String?>(null)
    internal val views = app.getSharedPreferences("pageViews", 0)
    // Practice state belongs to the page, even after switching notebooks.
    internal val openedTapes = mutableStateMapOf<String, Boolean>()
    /** 고치는 가리개: 쪽과 가리개 번호 */
    /** 방금 누른 글 속의 링크: 글의 번호와 주소 */
    internal var linkAt by mutableStateOf<Pair<String, kr.itda.core.Links.Spot>?>(null)
    internal var tapeMenu by mutableStateOf<Pair<String, String>?>(null)
    /** 끄는 동안 보이는 모양. 손을 떼면 [changeTape]로 남긴다 */
    internal var tapeShown by mutableStateOf<Stroke?>(null)
    internal val comparing = mutableStateMapOf<String, Boolean>()

    internal var wideScreen = false
    internal var pageView by mutableStateOf(PageView.CONTINUOUS)
    var wholePage by mutableStateOf(false)
    private fun restoreView(doc: Document?, target: String? = null) {
        if (doc != null) creating = false
        openedTapes.clear()
        comparing.clear()
        tapeMenu = null
        val id = doc?.note?.id
        // 책장의 "최근에 연 순"
        if (id != null) views.edit().putLong("$id.opened", System.currentTimeMillis()).apply()
        val page = target ?: views.getString("$id.page", null)
        current = doc?.sheets?.indexOfFirst { it.page.id == page }?.coerceAtLeast(0) ?: 0
        zoom = views.getFloat("$id.zoom", 1f)
        // 공책만 열었을 때 태블릿 가로라면 두 쪽 펼쳐 보기가 기본이다(PDF 교재와 나란히 보기 쪽은 제외).
        // 한 쪽뿐인 공책은 반쪽이 비므로 한 쪽을 화면 너비에 맞춘다. 어느 쪽이든 기본은 너비 맞춤이다.
        val spread = wideScreen && parent == null && (doc?.sheets?.size ?: 0) > 1 && doc?.sheets?.firstOrNull()?.page?.pdfId == null &&
            views.getString("$id.view", null) == null
        pageView = PageView.entries.find { it.name == views.getString("$id.view", null) }
            ?: if (spread) PageView.DOUBLE else PageView.CONTINUOUS
        wholePage = views.getBoolean("$id.whole", false)
        locked = id != null && views.getBoolean("$id.locked", false)
    }

    var zoom by mutableFloatStateOf(1f)
    /** 휴대폰에서 크게 놓고 쓰기 */
    val phone get() = getApplication<Application>().resources.configuration.smallestScreenWidthDp < 600
    internal val phonePaper = PhonePaper()
    internal var penDown by mutableStateOf(false)
    internal var penUp by mutableStateOf<PenUp?>(null)
    /** 남긴 획의 수. 아주 짧은 획도 쓰는 중인 것을 안다 */
    internal var penCount by mutableIntStateOf(0)
    /** 오른쪽 끝까지 쓰면 종이가 따라온다 */
    var follow by mutableStateOf(views.getBoolean("follow", true)); private set
    fun follow(on: Boolean) { follow = on; views.edit().putBoolean("follow", on).apply() }
    var scrollTo by mutableStateOf<Int?>(null)
    /** 쪽마다 단추로 떠날 때 보던 높이(쪽 높이에 대한 비율). 노트를 닫으면 잊는다 */
    internal val spots = HashMap<String, Float>()
    /** 이전 쪽, 다음 쪽 단추로 가는 중. 이때만 보던 자리로 돌아간다 */
    internal var stepping = false
    fun step(by: Int) { val to = current + by; if (to in (document ?: return).sheets.indices) { stepping = true; scrollTo = to } }
    /** 멀리 건너뛰기 전에 보던 쪽 */
    var cameFrom by mutableStateOf<Int?>(null)
    /** 쪽 고정: 손가락으로 움직이거나 키우지 않는다 */
    var pinned by mutableStateOf(false)
    /** 필기 잠금: 보기만 한다. 공책마다 기억한다 */
    var locked by mutableStateOf(false); private set
    fun lock(on: Boolean) {
        val id = document?.note?.id ?: return
        if (on) { clearSelection(); editing = null; ink.exitSpecial(); ink.closePanel(); tapeMenu = null }
        locked = on; views.edit().putBoolean("$id.locked", on).apply()
    }
    // 지금 화면 가운데가 닿은 쪽 번호와 쪽 안 비율(가로, 세로). 그림을 화면 가운데에 놓는 데 쓴다.
    internal var viewCenter: Pair<Int, Pair<Float, Float>>? = null
    internal var importing by mutableStateOf<ImportStep?>(null)
    private var importJob: Job? = null
    private var pdf: AndroidPages? = null
    internal val renderer = BookRenderer()
    internal fun bookmark(index: Int, title: String?) {
        val doc = document ?: return
        val sheet = doc.sheets[index]
        replaceSheet(doc, sheet.copy(page = sheet.page.copy(bookmark = title)))
    }

    /** [fresh]면 열린 교재에 끼우지 않고 새 교재로 만든다 */
    internal fun bookPdf(uri: Uri?, draft: Note? = null, fresh: Boolean = false) {
        if (uri == null || busy) return
        val app = getApplication<Application>()
        val after = current
        val original = document.takeUnless { fresh }
        runImport("파일 복사 중") {
            if (fresh) settle()
            val temp = java.io.File.createTempFile("book", ".pdf", app.cacheDir)
            try {
                val id = withContext(Dispatchers.IO) { app.stagePdf(uri, temp) { importing = ImportStep.Progress(it) } }
                val selected = if (original == null) null else {
                    val choice = CompletableDeferred<Set<Int>>()
                    withContext(Dispatchers.IO) {
                        renderer.open(temp).use { renderer ->
                            withContext(Dispatchers.Main) {
                                importing = ImportStep.PickPdf(renderer, renderer.count, choice)
                            }
                            choice.await()
                        }
                    }
                }
                importing = ImportStep.Progress("PDF 쪽 읽는 중")
                val next = withContext(Dispatchers.IO) {
                    app.openBookPdf(temp).use { source ->
                        if (source.isEncrypted) throw SecurityException()
                        val count = source.numberOfPages
                        val pages = source.bookPages(id, selected) { i ->
                            ensureActive()
                            if (i > 0 && i % 50 == 0) importing = ImportStep.Progress("PDF 쪽 읽는 중 $i/$count")
                        }
                        val doc = original ?: Document(draft ?: Note(title = "PDF 문서", folderId = folder, cover = "none"), emptyList())
                        doc.insertPdf(if (original == null) -1 else after, pages)
                            .copy(note = doc.note.copy(updatedAt = System.currentTimeMillis()))
                    }
                }
                importing = ImportStep.Progress("저장 중", false)
                writes.withLock {
                    val imported = withContext(Dispatchers.IO + NonCancellable) {
                        val file = pdfFile(app.filesDir, id)
                        file.parentFile!!.mkdirs()
                        if (!file.exists()) check(temp.renameTo(file))
                        try {
                            withCover(next.note) { note -> next.copy(note = note).also(store::save) }
                        } catch (e: Exception) {
                            store.discardUnusedPdf(id)
                            throw e
                        }
                    }
                    state["noteId"] = next.note.id
                    if (original == null) current = 0
                    saved = imported
                    document = imported
                    clearSelection()
                    scrollTo = if (original == null) 0 else after + 1
                    importing = null
                }
            } catch (e: com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException) {
                throw SecurityException()
            } catch (e: java.io.IOException) {
                currentCoroutineContext().ensureActive()
                importing = ImportStep.Failure("PDF가 손상됐거나 읽을 수 없어요. 파일과 저장 공간을 확인해 주세요.")
            } finally {
                temp.delete()
            }
        }
    }


    /** 여러 PDF를 저마다 새 문서로 넣는다. 열지는 않는다. 못 가져온 것이 있어도 나머지는 넣는다 */
    internal fun importPdfs(items: List<Pair<Uri, Note>>, done: (Int) -> Unit) {
        if (busy || items.isEmpty()) return
        val app = getApplication<Application>()
        runImport("파일 복사 중") {
            var count = 0
            for ((k, x) in items.withIndex()) {
                val (uri, note) = x; val temp = java.io.File.createTempFile("book", ".pdf", app.cacheDir)
                importing = ImportStep.Progress("문서 ${k + 1} / ${items.size} 가져오는 중")
                try {
                    withContext(Dispatchers.IO) {
                        val id = app.stagePdf(uri, temp)
                        val doc = app.openBookPdf(temp).use { source ->
                            if (source.isEncrypted) throw SecurityException()
                            Document(note, emptyList()).insertPdf(-1, source.bookPages(id, null) { ensureActive() })
                        }
                        writes.withLock { withContext(NonCancellable) {
                            val file = pdfFile(app.filesDir, id); file.parentFile!!.mkdirs()
                            if (!file.exists()) check(temp.renameTo(file))
                            try { store.save(doc) } catch (e: Exception) { store.discardUnusedPdf(id); throw e }
                        } }
                    }
                    count++
                } catch (e: CancellationException) { throw e } catch (_: Exception) { currentCoroutineContext().ensureActive() } finally { temp.delete() }
            }
            importing = if (count == items.size) null else ImportStep.Failure("${items.size}개 가운데 ${items.size - count}개를 가져오지 못했어요. 암호가 걸렸거나 손상된 파일일 수 있어요.")
            done(count)
        }
    }

    fun cancelImport() {
        importJob?.cancel()
        importJob = null
        importing = null
        releasePdf()
    }

    private fun releasePdf() {
        val pages = pdf ?: return
        pdf = null
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            withContext(Dispatchers.IO + NonCancellable) { pages.close() }
        }
    }

    private fun runImport(message: String, action: suspend () -> Unit) {
        importing = ImportStep.Progress(message)
        importJob = viewModelScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                releasePdf()
                importing = ImportStep.Failure(when (e) {
                    is kr.ocrnote.pdf.HwpProblem -> e.message!!
                    is SecurityException -> "암호가 걸렸거나 접근할 수 없는 파일입니다."
                    is ModelUnavailable -> "한글 인식 모델을 준비하지 못했어요. 연결을 확인해 주세요."
                    else -> "가져오지 못했어요. 파일과 저장 공간을 확인해 주세요."
                })
            }
        }
    }

    fun readImport(uri: Uri?) {
        if (uri == null) return cancelImport()
        runImport("자료 여는 중") {
            val app = getApplication<Application>()
            var opened: AndroidPages? = null
            try {
                val step = withContext(Dispatchers.IO) {
                    app.withImportFile { file ->
                        val resolver = app.contentResolver
                        checkNotNull(resolver.openInputStream(uri)).use { input ->
                            file.outputStream().use { output ->
                                val buffer = ByteArray(65536)
                                while (true) {
                                    ensureActive()
                                    val n = input.read(buffer)
                                    if (n < 0) break
                                    output.write(buffer, 0, n)
                                }
                            }
                        }
                        val hwp = kr.ocrnote.pdf.Papers.turn(app, file, kr.ocrnote.pdf.Papers.name(app, uri))
                        val header = ByteArray(5)
                        file.inputStream().use { it.read(header) }
                        if (header.decodeToString() == "%PDF-" || !hwp && resolver.getType(uri) == "application/pdf") {
                            // 열린 파일 디스크립터는 캐시 경로 삭제 후에도 유효하다.
                            val pages = AndroidPages(file)
                            opened = pages
                            check(pages.count > 0)
                            ImportStep.Pages(pages, pages.count)
                        } else ImportStep.Crop(readPhoto(file))
                    }
                }
                pdf = opened
                opened = null
                importing = step
            } finally {
                opened?.close()
            }
        }
    }

    fun page(index: Int) {
        val pages = pdf ?: return
        runImport("쪽 여는 중") {
            val bitmap = withContext(Dispatchers.IO) { pages.render(index) }
            releasePdf()
            importing = ImportStep.Crop(bitmap)
        }
    }

    internal fun replaceElement(pageId: String, before: Element, after: Element?, cut: Boolean = false) {
        val doc = document ?: return
        val sheet = doc.sheets.find { it.page.id == pageId } ?: return
        if (sheet.page.retryFrom != null && (before.layerId != sheet.activeId || (after != null && after.layerId != sheet.activeId))) return
        if (before !in sheet.elements || before == after) return
        val source = Picked(elements = listOf(before))
        if (cut) { clipboard = source; clippedAt = System.currentTimeMillis() }
        val edit = Edit.Group(pageId, before.layerId, source, Picked(elements = listOfNotNull(after)),
            after?.layerId ?: before.layerId)
        history.record(edit)
        replaceSheet(doc, edit.apply(sheet, false))
        if (after == null || after.layerId != before.layerId) clearSelection()
    }

    /** 돌리는 동안의 모습. 놓으면 저장하고 비운다 */
    internal class Spun(val pageId: String, val before: Picked, val after: Picked)
    internal var spinning by mutableStateOf<Spun?>(null)
    /** 각도 눈금을 끄는 중이면 모습만 바꾸고, [done]이면 저장한다 */
    internal fun twist(sheet: Sheet, items: Picked, by: Float, done: Boolean) {
        val after = items.spun(kr.ocrnote.core.note.Spin(angle = kr.ocrnote.core.note.Spin.whole(by)), sheet.page.width, sheet.page.height)
        if (!done) { spinning = Spun(sheet.page.id, items, after); return }
        spinning = null; if (by != 0f) respin(sheet.page.id, items, after)
    }
    private fun respin(pageId: String, items: Picked, after: Picked) { val e = items.elements.singleOrNull(); if (picked?.items == items) replaceSelection(after) else if (e != null && items.strokes.isEmpty()) replaceElement(pageId, e, after.elements[0]) }
    /** 돌리거나 뒤집는다. 뒤집은 그림은 새 파일로 만들고 원본은 자르기처럼 함께 둔다 */
    internal fun spin(sheet: Sheet, items: Picked, s: kr.ocrnote.core.note.Spin) {
        spinning = null; if (busy || importing != null || !items.turns) return
        val pictures = if (s.flip) items.elements.filter { it.type == BlockType.IMAGE }.mapNotNull { it.imagePath }.distinct() else emptyList()
        if (pictures.isEmpty()) return respin(sheet.page.id, items, items.spun(s, sheet.page.width, sheet.page.height))
        runImport("그림 뒤집는 중") {
            val paths = withContext(Dispatchers.IO) { pictures.associateWith { p -> val b = readPhoto(store.image(p)); val m = Bitmap.createBitmap(b, 0, 0, b.width, b.height, android.graphics.Matrix().apply { setScale(-1f, 1f) }, false)
                getApplication<Application>().withImportFile { f -> f.outputStream().use { check(m.compress(if (m.hasAlpha()) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 96, it)) }; f.inputStream().use { store.copyCrop(p, it) } } } }
            paths.forEach { (a, b) -> origins.same(b, a) }
            importing = null; respin(sheet.page.id, items, items.spun(s, sheet.page.width, sheet.page.height, paths))
        }
    }

    internal fun pictureAction(image: Element, read: Boolean,
        recognize: suspend (Bitmap) -> kr.ocrnote.core.scan.OcrPage = { bitmap ->
            recognizePage(getApplication<Application>(), bitmap, {}, {})
        },
    ) = runImport(if (read) "글자 인식 중" else "그림 준비 중") {
        val bitmap = withContext(Dispatchers.IO) { readPhoto(store.image(checkNotNull(image.imagePath))) }
        if (!read) {
            importing = ImportStep.Crop(bitmap, image)
            return@runImport
        }
        val result = try {
            withContext(Dispatchers.Default) {
                selectRegion(bitmap, ImportStep.Crop(bitmap).box, ImportMode.TEXT, recognize)
            }
        } catch (_: NoImportText) {
            importing = ImportStep.Failure("읽을 글자가 없습니다.")
            return@runImport
        }
        val doc = checkNotNull(document)
        val index = doc.sheets.indexOfFirst { image in it.elements }
        val sheet = doc.sheets[index]
        if (sheet.page.retryFrom != null && image.layerId != sheet.activeId) return@runImport
        val text = result.texts.joinToString("\n")
        val box = image.frame.textBelow(text)
        if (box.y + box.h <= sheet.page.height) {
            val label = Element(layerId = image.layerId, z = sheet.nextZ(image.layerId), type = BlockType.TEXT,
                x = box.x, y = box.y, w = box.w, h = box.h, text = text)
            val edit = Edit.Group(sheet.page.id, image.layerId, Picked(), Picked(elements = listOf(label)), image.layerId)
            history.record(edit)
            replaceSheet(doc, edit.apply(sheet, false))
            selected = label.id
        } else {
            val pages = doc.sheets.toMutableList()
            pages.add(index + 1, doc.newSheet(index + 1))
            val (next, page) = doc.copy(sheets = pages).insert(index + 1, listOf(Content(text)))
            change(next)
            scrollTo = page
            clearSelection()
        }
        importing = null
    }

    internal fun insert(crop: ImportStep.Crop, mode: ImportMode) {
        runImport(if (mode == ImportMode.IMAGE) "그림 준비 중" else "한글 인식 모델 준비 중") {
            val app = getApplication<Application>()
            val selection = try {
                withContext(Dispatchers.Default) {
                    selectRegion(crop.source, crop.box, mode) { bitmap ->
                        fun status(label: String) {
                            launch(Dispatchers.Main) { importing = ImportStep.Progress(label) }
                        }
                        recognizePage(app, bitmap, { status("한글 인식 모델 받는 중") }, { status("글자 인식 중") })
                    }
                }
            } catch (_: NoImportText) {
                importing = ImportStep.Empty(crop)
                return@runImport
            }
            importing = ImportStep.Progress("노트에 저장 중", cancelable = false)
            val target = crop.target
            if (target != null) {
                val sheet = checkNotNull(document).sheets.first { target in it.elements }
                val path = withContext(Dispatchers.IO) {
                    app.withImportFile { file ->
                        file.outputStream().use { check(selection.bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                        file.inputStream().use { store.copyCrop(checkNotNull(target.imagePath), it) }
                    }
                }
                origins.same(path, target.imagePath!!)
                val part = target.tilt.keep(target.box.crop(crop.box, crop.source.width, crop.source.height))
                replaceElement(sheet.page.id, target, target.with(part).copy(imagePath = path))
                importing = null
                return@runImport
            }
            writes.withLock {
                val doc = checkNotNull(document)
                val (next, index) = withContext(Dispatchers.IO) {
                    store.insertSelection(app, doc, current, mode, selection, viewCenter?.takeIf { it.first == current }?.second)
                }
                saved = next
                document = next
                error = null
                scrollTo = index
            }
            importing = null
        }
    }

    private val memory = object : android.content.ComponentCallbacks2 {
        override fun onTrimMemory(level: Int) { if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) renderer.trim() }
        override fun onConfigurationChanged(c: android.content.res.Configuration) {}
        @Deprecated("") override fun onLowMemory() = renderer.trim()
    }
    init { app.registerComponentCallbacks(memory) }
    init {
        state.get<String>("noteId")?.let { open(it) }
        if (parent == null) viewModelScope.launch(Dispatchers.IO) {
            try {
                store.ensureTags()
                store.ensureIndex()
                withContext(Dispatchers.Main) { hand.start() }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // 색인은 다음에 다시 채운다. 내용은 로그에 남기지 않는다.
            }
        }
    }

    internal fun perform(message: String, action: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        viewModelScope.launch {
            try {
                while (landing) delay(8)
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = message
            } finally {
                busy = false
            }
        }
    }

    fun copyBook(id: String) = perform("노트를 복제할 수 없습니다.") {
        withContext(Dispatchers.IO) { store.copyBook(id) }
    }

    /** 여러 권을 한꺼번에 바꾼다. 차례(고친 때)는 그대로 둔다 */
    internal fun updateAll(notes: List<Note>) = perform("노트를 바꾸지 못했습니다.") { withContext(Dispatchers.IO) { db.runInTransaction { notes.forEach(store::update) } } }
    internal fun open(id: String? = null, newBook: Document? = null, page: String? = null, spot: Flash? = null, image: Uri? = null) = perform("노트를 열 수 없습니다.") {
        val loaded = withContext(Dispatchers.IO) {
            if (id == null) {
                val draft = newBook ?: Document(Note())
                withCover(draft.note) { note ->
                    val clean = draft.copy(note = note)
                    if (image == null) clean.also(store::save) else {
                        val path = checkNotNull(getApplication<Application>().contentResolver.openInputStream(image))
                            .use(store::copyImage)
                        try {
                            val page = clean.sheets.first().page
                            val base = Layer(pageId = page.id, name = "속지")
                            val ink = Layer(pageId = page.id, position = 1)
                            val ratio = imageRatio(store.image(path))
                            val w = minOf(page.width, page.height * ratio)
                            val h = w / ratio
                            val picture = Element(layerId = base.id, z = 0, type = BlockType.IMAGE,
                                x = (page.width - w) / 2, y = (page.height - h) / 2, w = w, h = h, imagePath = path)
                            Document(note, listOf(Sheet(page, listOf(base, ink), listOf(picture)))).also(store::save)
                        } catch (e: Exception) {
                            store.image(path).delete()
                            throw e
                        }
                    }
                }
            }
            else store.load(id)
        } ?: return@perform
        state["noteId"] = loaded.note.id
        restoreView(loaded, page)
        saved = loaded
        document = saved
        fresh = loaded
        if (page != null) scrollTo = current
        flash = spot
    }

    /** 찾은 자리·발췌의 원래 자리로 가서 그 영역을 잠깐 반짝인다. */
    internal fun go(noteId: String, pageId: String?, spot: Flash?) {
        val doc = document
        when {
            doc == null -> open(noteId, page = pageId, spot = spot)
            doc.note.id != noteId -> {
                switchTo(noteId, pageId)
                flash = spot
            }
            else -> {
                val index = doc.sheets.indexOfFirst { it.page.id == pageId }
                if (index >= 0) {
                    current = index
                    scrollTo = index
                }
                flash = spot
            }
        }
    }

    internal var flash by mutableStateOf<Flash?>(null)

    // 바로가기를 누른 순간 반짝이는 칸
    internal var pressed by mutableStateOf<Flash?>(null)

    /** 바로가기를 눌러 같은 공책의 다른 쪽으로 이동한다. */
    internal fun followShortcut(from: Sheet, hit: ShortcutHit) {
        pressed = Flash(from.page.id, hit.box.x, hit.box.y, hit.box.w, hit.box.h)
        current = hit.index
        scrollTo = hit.index
        clearSelection()
    }

    internal fun addShortcut(pageId: String, area: PaperBox, target: String) {
        val doc = document ?: return
        val sheet = doc.sheets.find { it.page.id == pageId } ?: return
        if (busy) return
        val pad = 4f
        val x = (area.x - pad).coerceAtLeast(0f)
        val y = (area.y - pad).coerceAtLeast(0f)
        replaceSheet(doc, sheet.copy(shortcuts = sheet.shortcuts + Shortcut(pageId = pageId, x = x, y = y,
            w = minOf(area.w + 2 * pad, sheet.page.width - x), h = minOf(area.h + 2 * pad, sheet.page.height - y),
            targetPageId = target)))
        clearSelection()
    }

    internal fun removeShortcut(pageId: String, id: String) {
        val doc = document ?: return
        val sheet = doc.sheets.find { it.page.id == pageId } ?: return
        if (!busy) replaceSheet(doc, sheet.copy(shortcuts = sheet.shortcuts.filter { it.id != id }))
    }

    /** 세트의 현재 쪽과 같은 모양 쪽을 바로 뒤에 더한다(예: 이 장에 쪽 더하기). */
    internal fun addSetPage(index: Int) {
        val doc = document ?: return
        val source = doc.sheets.getOrNull(index)?.page?.takeIf { it.paper == Paper.SET && it.spec != null } ?: return
        if (busy) return
        val spec = source.spec!!
        val copy = Sheet(Page(noteId = doc.note.id, position = index + 1, paper = Paper.SET, width = source.width,
            height = source.height, paperColor = source.paperColor,
            paperData = spec.copy(args = spec.args + ("x" to "1")).encode()))
        updatePages(doc, doc.sheets.toMutableList().apply { add(index + 1, copy) })
        scrollTo = index + 1
    }

    /** 통째로 든 줄을 찾고, 없으면 띄어 쓴 낱말이 모두 든 권을 찾는다 */
    suspend fun findAll(query: String): List<SearchHit> {
        val whole = search(query); val words = query.trim().split(Regex("\\s+"))
        if (whole.isNotEmpty() || words.size < 2) return whole
        val each = words.map { search(it) }; val all = each.map { l -> l.map { it.entry.noteId }.toSet() }.reduce(Set<String>::intersect)
        return each.flatten().filter { it.entry.noteId in all }.distinctBy { it.entry.id }
    }
    /** 찾은 자리를 열고 비춘다. 문서는 Viewer에서 연다 */
    fun openHit(id: String, doc: Boolean, hit: SearchHit?, word: String) {
        val page = hit?.entry?.pageId
        if (!doc) { if (hit == null) openBook(id) else go(id, page, hit.flash()) }
        else if (page == null) reader.open(id)
        else reader.openFound(id, page, hit.entry.takeIf { it.kind == SearchKind.PDF || it.kind == SearchKind.HAND }?.let { listOf(PaperBox(it.x, it.y, it.w, it.h)).encodeArea() }, word.trim())
    }

    internal suspend fun search(query: String, note: String? = null): List<SearchHit> =
        withContext(Dispatchers.IO) { store.find(query, note) }
    /** 연 문서 안 찾기. 적어 둔 글자에서 찾아 이 말이 든 쪽만 펼쳐 보면 된다 */
    internal suspend fun inBook(query: String, note: String): kr.ocrnote.data.InBook = withContext(Dispatchers.IO) { store.inBook(query, note) }

    // 공책 안 찾기 상태. 공책을 닫아도 검색어는 남겨 둔다.
    internal val finder = NoteFinder()
    /** 치고 있는 커서의 자리(쪽 좌표). 화면이 따라간다 */
    var caret by mutableStateOf<Caret?>(null)

    // 발췌 만들기: 대상이 정해지면 태그 고르기 창이 뜬다.
    internal var excerptTarget by mutableStateOf<Pair<String, Picked>?>(null)
        private set

    // 선택 말풍선이 떠 있으면 키보드가 올라올 때 화면이 계속 다시 배치되므로 선택을 닫고 창을 연다.
    internal fun startExcerpt(pageId: String, items: Picked) {
        if (items.empty) return
        clearSelection()
        excerptTarget = pageId to items
    }

    internal fun cancelExcerpt() { excerptTarget = null }
    internal val tags = db.search().tags().inModel()
    internal val excerptTags = db.search().excerptTags().inModel()
    internal val excerpts = db.search().excerpts().inModel()

    internal fun makeExcerpt(tagIds: List<String>) {
        val (pageId, items) = excerptTarget ?: return
        excerptTarget = null
        val doc = document ?: return
        val sheet = doc.sheets.find { it.page.id == pageId } ?: return
        perform("발췌를 저장할 수 없습니다.") {
            val app = getApplication<Application>()
            withContext(Dispatchers.IO) {
                val box = items.bounds
                val own = items.elements.filter { it.text.isNotBlank() }.joinToString("\n") { it.text }
                val pdf = if (sheet.page.pdfId == null) "" else runCatching {
                    app.cachedRows(sheet.page).joinToString("\n") { row ->
                        row.filter { it.right >= box.x && it.left <= box.x + box.w && it.bottom >= box.y && it.top <= box.y + box.h }
                            .sortedBy { it.left }.joinToString("") { it.text }
                    }.lines().filter { it.isNotBlank() }.joinToString("\n")
                }.getOrDefault("")
                // 원본 문서는 아직 저장 전일 수 있으므로 먼저 저장한다.
                persist()
                store.createExcerpt(doc.note, sheet.page, items.strokes, items.elements,
                    listOf(own, pdf).filter { it.isNotBlank() }.joinToString("\n"), tagIds)
            }
        }
    }

    internal fun excerptAction(block: (NoteStore) -> Unit) = perform("발췌를 바꿀 수 없습니다.") {
        withContext(Dispatchers.IO) { block(store) }
    }

    internal fun addTag(name: String, color: Int, position: Int) = excerptAction { it.addTag(name, color, position) }

    // 발췌 모음을 한 PDF로 내보낸다. 카드마다 한 쪽이며 필기는 벡터로 남는다.
    internal fun exportExcerpts(rows: List<ExcerptRow>, tagNames: Map<String, List<String>>) =
        perform("발췌를 내보낼 수 없습니다.") {
            val sheets = withContext(Dispatchers.IO) {
                rows.mapNotNull { row ->
                    val sheet = store.firstSheet(row.excerpt.snapshotId) ?: return@mapNotNull null
                    excerptCard(sheet, row, tagNames[row.excerpt.id].orEmpty())
                }
            }
            if (sheets.isNotEmpty()) export.open(CLIPS, Document(Note(id = CLIPS, title = "발췌 모음"), sheets))
        }

    fun delete(id: String) = perform("노트를 지울 수 없습니다.") {
        withContext(Dispatchers.IO) { store.delete(id) }
        withContext(renderer.worker) { renderer.release() }
        histories.remove(id)
    }

    /** 이음판의 펜. 노트에 저장하지 않고 판에 알린다 */
    internal var board: BoardPen? = null
    val boardPen: BoardPen by boardModel
    /** 떠 있는 낙서장의 펜 */
    val scratchPen: BoardPen by scratchModel
    /** 낙서장에 적은 것으로 새 노트를 만든다. 글은 위에, 손글씨는 그 아래에 놓인다. [done]에 노트와 첫 쪽을 넘긴다 */
    fun noteFrom(title: String, text: String, lines: List<BoardPen.Line>, done: (note: String, page: String) -> Unit) = perform("노트를 만들 수 없습니다.") {
        val note = Note(title = title, paper = kr.ocrnote.data.Paper.LINED, cover = "none")
        var doc = Document(note, listOf(firstPage(note))); if (text.isNotBlank()) doc = doc.insert(0, listOf(kr.ocrnote.core.note.Content(text))).first
        withContext(Dispatchers.IO) { withCover(note) { n -> store.save(doc.copy(note = n, sheets = BoardPen.laid(doc.sheets, lines))) } }
        done(note.id, doc.sheets.first().page.id)
    }
    /** 노트나 문서에서 무엇을 했는지 듣는다. 프로젝트의 책상이 쓴다 */
    var worked: ((Work) -> Unit)? = null

    internal fun change(next: Document) {
        board?.let { b -> val was = document ?: return; document = next; return b.wrote(was, next) }
        (parent ?: this).worked?.let { tell -> document?.work(next)?.let(tell) }
        document = next.copy(note = next.note.copy(updatedAt = System.currentTimeMillis()))
        timer?.cancel()
        timer = viewModelScope.launch {
            delay(450)
            flush(discardEmpty = false)
        }
    }

    fun title(value: String) {
        val doc = document ?: return
        change(doc.copy(note = doc.note.copy(title = value)))
    }

    internal fun writable(sheet: Sheet = checkNotNull(document).sheets[current]): Boolean {
        if (locked) {
            android.widget.Toast.makeText(getApplication(), "필기 잠금 중이에요. 도구 줄에서 풀 수 있어요.", android.widget.Toast.LENGTH_SHORT).show()
            return false
        }
        if (!sheet.layer.visible) {
            android.widget.Toast.makeText(getApplication(), "숨긴 층입니다. 층을 보이게 하거나 다른 층을 선택하세요.",
                android.widget.Toast.LENGTH_SHORT).show()
            return false
        }
        return true
    }

    private fun replaceSheet(doc: Document, sheet: Sheet) {
        change(doc.copy(sheets = doc.sheets.map { if (it.page.id == sheet.page.id) sheet else it }))
    }

    internal var picked by mutableStateOf<LassoSelection?>(null)
    /** 올가미로 고른 것의 수(놓은 것, 획) */
    @get:androidx.annotation.VisibleForTesting val pickedCount get() = (picked?.items?.elements?.size ?: 0) to (picked?.items?.strokes?.size ?: 0)
    internal var clipboard by mutableStateOf<Picked?>(null)
        private set
    /** 앱 안에서 복사한 때. 다른 데서 복사한 그림과 견주어 나중 것을 붙인다 */
    internal var clippedAt = 0L
        private set
    internal val picture: (String) -> java.io.File = store::image

    /** 표를 만들고 고치는 일 */
    internal val tables = TableDesk(this)
    internal val scope get() = viewModelScope
    internal val tableForms = db.notes().tableForms().inModel()
    internal fun keepForm(form: TableForm) = perform("내 표에 넣지 못했습니다.") { withContext(Dispatchers.IO) { db.notes().put(form) } }
    internal fun dropForm(id: String) = perform("내 표를 지우지 못했습니다.") { withContext(Dispatchers.IO) { db.notes().dropTableForm(id) } }
    /** 표와 그 안의 획을 한꺼번에 바꾼다 */
    internal fun swap(pageId: String, layerId: String, before: Picked, after: Picked, record: Boolean = true, join: Boolean = false): Boolean {
        val doc = document ?: return false
        val sheet = doc.sheets.find { it.page.id == pageId } ?: return false
        if (busy || importing != null || before == after) return false
        val edit = Edit.Group(pageId, layerId, before, after, layerId)
        if (join) history.join(edit) else if (record) history.record(edit)
        replaceSheet(doc, edit.apply(sheet, false))
        return true
    }
    /** 이미 바꿔 둔 것을 되돌리기에 적는다 */
    internal fun note(pageId: String, layerId: String, before: Picked, after: Picked) = history.record(Edit.Group(pageId, layerId, before, after, layerId))

    internal fun clearSelection() {
        tables.clear()
        ink.shapeId = null
        ink.shapeMenu = false
        editing = null
        selected = null
        picked = null
    }

    internal fun selectionSheet() = document?.sheets?.find { it.page.id == picked?.pageId }

    internal fun replaceSelection(items: Picked, destination: String? = null, paste: Boolean = false) {
        val doc = document ?: return
        if (busy || importing != null) return
        val sheet = if (paste) doc.sheets[current] else selectionSheet() ?: return
        if (!writable(sheet)) return
        val layer = destination ?: sheet.activeId
        if (sheet.page.retryFrom != null && layer != sheet.activeId) return
        val before = if (paste) Picked() else picked?.items ?: return
        if (before == items || sheet.layers.none { it.id == layer }) return
        val edit = Edit.Group(sheet.page.id, sheet.activeId, before, items, layer)
        history.record(edit)
        replaceSheet(doc, edit.apply(sheet, false))
        picked = if (items.empty || layer != sheet.activeId) null else LassoSelection(sheet.page.id, layer, items)
    }

    internal fun copyPicked(cut: Boolean) {
        clipboard = picked?.items ?: return; clippedAt = System.currentTimeMillis()
        if (cut) replaceSelection(Picked())
    }

    internal fun paste() {
        val sheet = document?.sheets?.get(current) ?: return
        val source = clipboard ?: return
        val copy = source.transform(source.bounds.paste(sheet.page.width, sheet.page.height))
        replaceSelection(copy.transfer(sheet, sheet.activeId, true), paste = true)
    }

    internal fun changeTape(pageId: String, tape: Stroke, next: Stroke?) {
        val doc = document ?: return
        val sheet = doc.sheets.find { it.page.id == pageId } ?: return
        if (busy || tape !in sheet.strokes || (sheet.page.retryFrom != null && tape.layerId != sheet.activeId)) return
        val edit = Edit.Ink(pageId, tape.layerId, listOf(tape), listOfNotNull(next))
        history.record(edit)
        openedTapes.remove(tape.id)
        replaceSheet(doc, edit.apply(sheet, false))
    }

    /** 쪽을 비우면 지워질 것. [all]이 아니면 지우개에서 고른 종류의 획만이다 */
    private fun Sheet.emptied(all: Boolean): Picked = Picked(strokes.filter { (all || Erase.of(it.tool) in ink.erases) && (page.retryFrom == null || it.layerId == activeId) }, if (all && page.retryFrom == null) elements else emptyList())
    private fun Sheet.unmarked(all: Boolean) = if (all || Erase.MARKER in ink.erases) emptyList() else marks
    internal fun canEmpty(pageId: String?, all: Boolean): Boolean = document?.sheets?.find { it.page.id == pageId }?.let { !it.emptied(all).empty || it.unmarked(all).size < it.marks.size } == true
    /** 쪽을 비운다. 여러 쪽이어도 되돌리기는 쪽마다 한 번이다. 종이는 그대로 둔다. 비운 쪽의 수를 돌려준다 */
    internal fun emptyPages(ids: Collection<String>, all: Boolean = false): Int {
        if (busy || importing != null || document == null || locked) return 0
        clearSelection(); tapeMenu = null; var n = 0
        for (id in ids) {
            val doc = document ?: break; val sheet = doc.sheets.find { it.page.id == id } ?: continue
            val gone = sheet.emptied(all); val marks = sheet.unmarked(all); if (gone.empty && marks.size == sheet.marks.size) continue
            val parts = listOfNotNull(if (gone.empty) null else Edit.Group(id, sheet.activeId, gone, Picked(), sheet.activeId), if (marks.size == sheet.marks.size) null else Edit.Marks(id, sheet.activeId, sheet.marks, marks))
            val edit = if (parts.size == 1) parts[0] else Edit.Both(parts[0], parts[1])
            history.record(edit); for (s in gone.strokes) openedTapes.remove(s.id)
            replaceSheet(doc, edit.apply(sheet, false)); n++
        }
        return n
    }

    internal fun retry(hide: Set<String>) {
        val doc = document ?: return
        val sheet = doc.sheets[current]
        if (busy || sheet.page.retryFrom != null) return
        val temporary = Layer(pageId = sheet.page.id, position = sheet.layers.size, name = "임시 풀이")
        clearSelection()
        replaceSheet(doc, sheet.copy(page = sheet.page.copy(retryFrom = sheet.activeId),
            layers = sheet.layers.map {
                if (it.visible && it.id in hide) it.copy(visible = false, hiddenForRetry = true) else it
            } + temporary, activeId = temporary.id))
    }

    internal fun finishRetry(keep: Boolean) {
        val doc = document ?: return
        val sheet = doc.sheets[current]
        val original = sheet.page.retryFrom ?: return
        if (busy) return
        comparing.remove(sheet.page.id)
        val next = if (keep) sheet else sheet.removeLayer(sheet.activeId, false)
        val restored = next.layers.map {
            when {
                it.hiddenForRetry -> it.copy(visible = true, hiddenForRetry = false)
                it.id == sheet.activeId -> it.copy(name = "새 풀이")
                else -> it
            }
        }
        clearSelection()
        if (!keep) history.forget { it.layerId == sheet.activeId }
        replaceSheet(doc, next.copy(page = sheet.page.copy(retryFrom = null), layers = restored,
            activeId = if (keep) sheet.activeId else original))
    }

    internal fun insertBlank(after: Int, paper: Paper) {
        val doc = document ?: return
        val p = doc.sheets[after].page
        val blank = Sheet(Page(noteId = doc.note.id, position = after + 1, paper = paper,
            width = p.width - p.rightMargin, height = p.height - p.bottomMargin, paperColor = p.paperColor))
        updatePages(doc, doc.sheets.toMutableList().apply { add(after + 1, blank) })
        scrollTo = after + 1
    }

    internal fun extend(right: Boolean) {
        val doc = document ?: return
        val sheet = doc.sheets[current]
        val p = sheet.page
        if (p.pdfId == null || busy) return
        val dx = if (right) marginStep(p.width, p.rightMargin) else 0f
        val dy = if (right) 0f else marginStep(p.height, p.bottomMargin)
        replaceSheet(doc, sheet.copy(page = p.copy(width = p.width + dx, height = p.height + dy,
            rightMargin = p.rightMargin + dx, bottomMargin = p.bottomMargin + dy)))
    }

    internal fun layers(next: Sheet) {
        if (next.page.retryFrom != null) return
        val doc = document ?: return
        val old = doc.sheets.first { it.page.id == next.page.id }
        val removed = old.layers.map { it.id } - next.layers.map { it.id }.toSet()
        if (removed.isNotEmpty()) history.forget { it.layerId in removed || it is Edit.Group && it.destination in removed }
        clearSelection()
        replaceSheet(doc, next)
    }

    /** 방금 쓴 글씨. 안내선과 줄 맞춤이 보고 따라간다 */
    internal var wrote by mutableStateOf<Wrote?>(null)

    internal fun commitInk(pageId: String, layerId: String, removed: List<Stroke>, added: List<Stroke>) {
        val doc = document ?: return
        if (busy || importing != null || (removed.isEmpty() && added.isEmpty())) return
        val sheet = doc.sheets.find { it.page.id == pageId } ?: return
        if (sheet.activeId != layerId || !writable(sheet)) return
        if (removed.isEmpty()) added.lastOrNull()?.let { stroke ->
            val region = stroke.sourceBounds(sheet.page)
            if (parent == null && paired && stroke.tool == InkTool.HIGHLIGHTER)
                links.marker = Area(sheet.page, region)
        }
        val edit = Edit.Ink(pageId, layerId, removed, added)
        history.record(edit)
        replaceSheet(doc, edit.apply(sheet, false))
    }

    /** 한 쪽의 표시를 바꾼다. 필기와 같은 줄에서 되돌린다 */
    internal fun mark(pageId: String, transform: (List<Highlight>) -> List<Highlight>) {
        val doc = document ?: return
        val sheet = doc.sheets.find { it.page.id == pageId } ?: return
        if (busy || importing != null) return
        val next = transform(sheet.marks)
        if (next == sheet.marks) return
        val edit = Edit.Marks(pageId, sheet.activeId, sheet.marks, next)
        history.record(edit)
        replaceSheet(doc, edit.apply(sheet, false))
    }

    internal fun canReplay(undo: Boolean) = board?.can?.invoke(undo) ?: if (undo) history.canUndo else history.canRedo
    internal fun replay(undo: Boolean) {
        board?.let { clearSelection(); it.replay(undo); return }
        tables.stopTyping(); tables.offer = null
        val kept = tables.on
        val doc = document ?: return
        val step = history.peek(undo) ?: return
        val index = doc.sheets.indexOfFirst { it.page.id == step.pageId }
        val target = doc.sheets.getOrNull(index) ?: return
        val active = doc.sheets[current]
        if (active.page.retryFrom != null && step.layerId != active.activeId) return
        if (target.page.retryFrom != null && step.layerId != target.activeId) return
        history.take(undo)
        clearSelection()
        if (current != index) scrollTo = index
        if (step is Edit.Body) {
            // 넘쳐서 끼운 쪽은 되돌릴 때 비어 있으면 함께 뺀다
            val pages = doc.sheets.map { step.apply(it, undo) }.toMutableList()
            val added = step.added.mapTo(HashSet()) { it.page.id }
            if (undo) pages.removeAll { it.page.id in added && it.strokes.isEmpty() && it.elements.isEmpty() }
            else for (one in step.added) if (pages.none { it.page.id == one.page.id }) pages.add(one.page.position.coerceIn(0, pages.size), step.apply(one, false))
            current = current.coerceAtMost(pages.lastIndex)
            change(doc.copy(sheets = pages.mapIndexed { i, s -> if (s.page.position == i) s else s.copy(page = s.page.copy(position = i)) }))
            if (ink.text) write(step.pageId)
        } else replaceSheet(doc, step.apply(doc.sheets[index], undo))
        if (kept != null && tables.find(kept) != null) tables.choose(kept)
    }

    internal fun finishMove(pageId: String, before: Element) {
        val sheet = document?.sheets?.find { it.page.id == pageId } ?: return
        val after = sheet.elements.find { it.id == before.id } ?: return
        if (before != after) history.record(Edit.Move(pageId, before, after))
    }

    fun edit(id: String, transform: (Element) -> Element?) {
        val doc = document ?: return
        if (busy || importing != null) return
        val sheet = doc.sheets.find { page -> page.elements.any { it.id == id } } ?: return
        val old = sheet.elements.first { it.id == id }
        if (sheet.page.retryFrom != null && old.layerId != sheet.activeId) return
        if (sheet.layers.none { it.id == old.layerId && it.visible }) return
        val next = transform(old)
        if (next == null && old.link != null) return replaceElement(sheet.page.id, old, null)
        if (next == null) history.forget {
            it is Edit.Move && it.before.id == id || it is Edit.Group && (id in it.before.ids || id in it.after.ids)
        }
        val front = next?.z == Int.MAX_VALUE
        val back = next?.z == -1
        val elements = sheet.elements.mapNotNull {
            when {
                it.id == id && front -> old.copy(z = sheet.nextZ(old.layerId))
                it.id == id && back -> old.copy(z = 0)
                it.id == id -> next
                back && it.layerId == old.layerId -> it.copy(z = it.z + 1)
                else -> it
            }
        }.sortedBy { it.z }
        val strokes = if (!back) sheet.strokes else sheet.strokes.map {
            if (it.layerId == old.layerId) it.copy(z = it.z + 1) else it
        }
        replaceSheet(doc, sheet.copy(elements = elements, strokes = strokes))
    }

    fun duplicate(id: String) {
        val doc = document ?: return
        val index = doc.sheets.indexOfFirst { sheet -> sheet.elements.any { it.id == id } }
        if (index < 0) return
        val sheet = doc.sheets[index]
        val e = sheet.elements.first { it.id == id }
        if (!writable(sheet)) return
        val copy = e.copy(id = java.util.UUID.randomUUID().toString(), layerId = sheet.activeId, z = sheet.nextZ(),
            x = minOf(e.x + 16, sheet.page.width - e.w),
            y = minOf(e.y + 16, sheet.page.height - e.h).coerceAtLeast(0f))
        selected = copy.id
        change(doc.copy(sheets = doc.sheets.toMutableList().apply {
            set(index, sheet.copy(elements = sheet.elements + copy))
        }))
    }

    internal fun movePage(from: Int, to: Int) {
        val doc = document ?: return
        if (busy || from == to || from !in doc.sheets.indices || to !in doc.sheets.indices) return
        val pages = doc.sheets.toMutableList()
        pages.add(to, pages.removeAt(from))
        updatePages(doc, pages)
    }

    internal fun deletePage(id: String) {
        val doc = document ?: return
        if (busy || doc.sheets.size <= 1 || doc.sheets.none { it.page.id == id }) return
        history.forget { it.pageId == id }
        updatePages(doc, doc.sheets.filterNot { it.page.id == id })
    }

    /** [index]쪽을 필기까지 그대로 하나 더 만들어 바로 뒤에 둔다 */
    internal fun copyPage(index: Int) {
        val doc = document ?: return
        val from = doc.sheets.getOrNull(index)?.takeIf { it.page.retryFrom == null } ?: return
        if (busy) return
        fun fresh() = java.util.UUID.randomUUID().toString()
        val layers = from.layers.associate { it.id to fresh() }
        val page = from.page.copy(id = fresh(), position = index + 1, bookmark = null, outline = null)
        val copy = Sheet(page, from.layers.map { it.copy(id = layers.getValue(it.id), pageId = page.id) },
            from.elements.map { it.copy(id = fresh(), layerId = layers.getValue(it.layerId)) },
            from.strokes.map { it.copy(id = fresh(), layerId = layers.getValue(it.layerId)) }, layers.getValue(from.activeId),
            from.shortcuts.map { it.copy(id = fresh(), pageId = page.id) }, from.marks.map { it.copy(id = fresh(), pageId = page.id) })
        updatePages(doc, doc.sheets.toMutableList().apply { add(index + 1, copy) })
    }

    /** 속지만 바꾼다. 쓴 것은 그대로다 */
    internal fun paper(index: Int, paper: Paper) {
        val doc = document ?: return
        val sheet = doc.sheets.getOrNull(index) ?: return
        if (busy || sheet.page.pdfId != null || sheet.page.paper == paper) return
        replaceSheet(doc, sheet.copy(page = sheet.page.copy(paper = paper, paperData = sheet.page.paperData.takeIf { gapOf(it) != null && paper != Paper.SET })))
    }

    private fun updatePages(doc: Document, pages: List<Sheet>) {
        val active = doc.sheets[current].page.id
        clearSelection()
        current = pages.indexOfFirst { it.page.id == active }.takeIf { it >= 0 } ?: current.coerceAtMost(pages.lastIndex)
        scrollTo = current
        change(doc.copy(sheets = pages.mapIndexed { index, sheet ->
            if (sheet.page.position == index) sheet else sheet.copy(page = sheet.page.copy(position = index))
        }))
    }

    /** [stay]면 보던 자리에 둔 채 아래에 붙인다 */
    fun addPage(paper: Paper? = null, stay: Boolean = false) {
        val doc = document ?: return
        selected = null
        if (!stay) scrollTo = doc.sheets.size
        val made = doc.newSheet(doc.sheets.size)
        val page = if (paper == null) made else made.copy(page = made.page.copy(paper = paper, paperData = made.page.paperData.takeIf { gapOf(it) != null && paper != Paper.SET }))
        // 되돌리면 비어 있는 동안에만 다시 빠진다
        doc.sheets.lastOrNull()?.let { history.record(Edit.Body(it.page.id, it.activeId, "", 0, emptyMap(), listOf(page))) }
        change(doc.copy(sheets = doc.sheets + page))
    }

    private fun add(content: Content) {
        val doc = document ?: return
        if (!writable()) return
        val (inserted, index) = doc.insert(current, listOf(content), viewCenter?.takeIf { it.first == current }?.second)
        val stamp = stamp()
        val next = if (stamp == null) inserted else inserted.copy(sheets = inserted.sheets.mapIndexed { i, sheet ->
            if (i != index) sheet else sheet.copy(elements = sheet.elements.dropLast(1) +
                sheet.elements.last().copy(recordingId = stamp.recordingId, recordingMs = stamp.ms))
        })
        selected = next.sheets[index].elements.last().id
        if (index != current) scrollTo = index
        change(next)
    }

    fun addText() {
        add(Content())
        editing = selected?.let { TextEdit(it) }
    }

    /** 쪽의 본문 글. 없으면 폭이 같은 예전 글을 본문으로 본다 */
    fun bodyOf(sheet: Sheet): Element? {
        val m = sheet.page.textMargin
        return sheet.elements.find { it.id == "${sheet.page.id}:text" }
            ?: sheet.elements.filter { it.type == BlockType.TEXT && it.link == null && kotlin.math.abs(it.x - m) < 1 && it.w >= sheet.page.width - 2 * m - 1 }.minByOrNull { it.y }
    }
    private fun newBody(sheet: Sheet): Element {
        val m = sheet.page.textMargin
        val top = sheet.elements.maxOfOrNull { it.frame.y + it.frame.h }?.let { kotlin.math.ceil((it + 8) / LINE) * LINE } ?: LINE
        return Element(id = "${sheet.page.id}:text", layerId = sheet.activeId, z = sheet.nextZ(), type = BlockType.TEXT,
            x = m, y = if (top > sheet.page.height - 4 * LINE) LINE else top, w = sheet.page.width - 2 * m, h = LINE)
    }

    /** 그 쪽의 본문에 커서를 둔다. 빈 본문만 만드는 것은 고친 것으로 치지 않는다 */
    internal fun write(pageId: String? = null, position: androidx.compose.ui.geometry.Offset? = null) {
        val doc = document ?: return
        val sheet = doc.sheets.find { it.page.id == pageId } ?: doc.sheets[current]
        if (busy || locked || !writable(sheet)) return
        val body = bodyOf(sheet) ?: newBody(sheet).also { made ->
            val next = doc.copy(sheets = doc.sheets.map { if (it.page.id == sheet.page.id) it.copy(elements = it.elements + made) else it })
            if (fresh === doc) fresh = next
            if (saved === doc) saved = next
            document = next
        }
        picked = null
        selected = body.id
        editing = TextEdit(body.id, position)
    }

    /** 본문에 친 것을 담는다. 이어서 친 것은 한 번에 되돌린다 */
    internal fun type(id: String, typed: kr.ocrnote.core.note.Typed) {
        val doc = document ?: return
        if (busy || importing != null) return
        val sheet = doc.sheets.find { s -> s.elements.any { it.id == id } } ?: return
        if (!writable(sheet)) return
        val old = sheet.elements.first { it.id == id }
        editing?.takeIf { it.id == id }?.let { it.value = androidx.compose.ui.text.input.TextFieldValue(typed.text, androidx.compose.ui.text.TextRange(typed.cursor)); it.typing = typed.typing }
        val next = old.withFormatting(typed.text, typed.format)
        if (next == old) return
        val now = System.currentTimeMillis()
        val edit = Edit.Body(sheet.page.id, old.layerId, id, now, mapOf(sheet.page.id to (old to next)))
        history.body(edit, history.lastBody()?.let { it.id == id && now - it.at < 900 } == true)
        replaceSheet(doc, edit.apply(sheet, false))
    }

    /** 본문이 쪽을 넘치면 [at]부터를 다음 쪽 본문 앞으로 보낸다. 다음 쪽에 글이 들어갈 자리가 없으면 새 쪽을 끼운다 */
    internal fun spill(id: String, at: Int) {
        val doc = document ?: return
        val index = doc.sheets.indexOfFirst { s -> s.elements.any { it.id == id } }
        val sheet = doc.sheets.getOrNull(index) ?: return
        val old = sheet.elements.first { it.id == id }
        if (busy || at <= 0 || at >= old.text.length) return
        val after = doc.sheets.getOrNull(index + 1)?.takeIf { s -> s.page.pdfId == null && s.page.retryFrom == null && (bodyOf(s) != null || s.elements.isEmpty() && s.strokes.isEmpty()) }
        val added = if (after == null) doc.newSheet(index + 1) else null
        val target = after ?: added!!
        val body = bodyOf(target)
        val split = kr.ocrnote.core.note.spillBody(old.text, Formatting.read(old.formatting, old.text.length), at,
            body?.text.orEmpty(), Formatting.read(body?.formatting, body?.text?.length ?: 0))
        val here = old.withFormatting(split.here, split.hereFormat)
        val there = (body ?: newBody(target)).withFormatting(split.next, split.nextFormat)
        val edit = Edit.Body(sheet.page.id, old.layerId, id, System.currentTimeMillis(), mapOf(sheet.page.id to (old to here), target.page.id to (body to there)), listOfNotNull(added))
        history.body(edit, true)
        val cursor = editing?.takeIf { it.id == id }?.value?.selection?.end
        val pages = doc.sheets.toMutableList().apply { if (added != null) add(index + 1, added) }
        change(doc.copy(sheets = pages.mapIndexed { i, s -> edit.apply(s, false).let { if (it.page.position == i) it else it.copy(page = it.page.copy(position = i)) } }))
        fun put(e: Element, c: Int) { selected = e.id; editing = TextEdit(e.id).also { it.value = androidx.compose.ui.text.input.TextFieldValue(e.text, androidx.compose.ui.text.TextRange(c.coerceIn(0, e.text.length))) } }
        if (cursor != null) if (cursor >= at) { put(there, cursor - at); if (current != index + 1) scrollTo = index + 1 } else put(here, cursor)
    }

    internal val origins = kr.ocrnote.ui.photo.PhotoOrigins(app)
    /** 지금 노트에 이 사진이 있는지. 그림을 지우면 없는 것이 된다 */
    internal fun hasPhoto(key: String) = key.isNotEmpty() && document?.sheets.orEmpty().any { s -> s.elements.any { e -> e.imagePath?.let(origins::of) == key } }

    /** 사진 서랍의 [shots]를 한 쪽에 놓는다. 한 번에 되돌려진다 */
    internal suspend fun putPhotos(shelf: kr.ocrnote.ui.photo.PhotoShelf, shots: List<kr.ocrnote.ui.photo.Shot>, pageId: String, at: InkPoint): Boolean {
        val first = document?.sheets?.find { it.page.id == pageId } ?: return false
        if (busy || !writable(first)) return false
        busy = true; val made = ArrayList<String>(); var placed = false
        try {
            for (x in shots) { val path = shelf.bytes(x).use { withContext(Dispatchers.IO) { store.copyImage(it) } }; made += path; origins.put(path, x.photo) }
            val sizes = withContext(Dispatchers.IO) { made.map { store.image(it).let { f -> PhotoShape(imageRatio(f), imagePixels(f)) } } }
            val doc = document ?: error("닫힘"); val sheet = doc.sheets.find { it.page.id == pageId } ?: error("없는 쪽")
            val stamp = stamp()
            val added = arrange(sizes, at, sheet.page.width, sheet.page.height).mapIndexed { i, b ->
                Element(layerId = sheet.activeId, z = sheet.nextZ() + i, type = BlockType.IMAGE, x = b.x, y = b.y, w = b.w, h = b.h, imagePath = made[i], recordingId = stamp?.recordingId, recordingMs = stamp?.ms ?: 0)
            }
            clearSelection(); ink.exitSpecial()
            val edit = Edit.Group(pageId, sheet.activeId, Picked(), Picked(elements = added), sheet.activeId)
            history.record(edit); replaceSheet(doc, edit.apply(sheet, false))
            selected = added.singleOrNull()?.id; placed = true
            persist(); return true
        } catch (e: CancellationException) { throw e } catch (_: Exception) { if (!placed) made.forEach { store.image(it).delete() }; error = if (placed) "저장하지 못했습니다." else "사진을 넣을 수 없습니다."; return placed } finally { busy = false }
    }

    fun photo(uri: Uri) = perform("사진을 넣을 수 없습니다.") {
        if (!writable()) return@perform
        val content = withContext(Dispatchers.IO) {
            val path = checkNotNull(getApplication<Application>().contentResolver.openInputStream(uri)).use(store::copyImage)
            Content(path = path, ratio = imageRatio(store.image(path)), pixels = imagePixels(store.image(path)))
        }
        add(content)
        persist()
    }

    private suspend fun persist(discardEmpty: Boolean = false) = writes.withLock { keep(discardEmpty) }
    private suspend fun keep(discardEmpty: Boolean = false) {
        if (board != null) return
        val current = document ?: return
        if (discardEmpty || current !== saved) {
            withContext(Dispatchers.IO) { store.save(current, discardEmpty, saved) }
            saved = current
            error = null
            hand.wake()
        }
    }

    // ---- 동기화

    /** 다른 기기의 것을 적는 중. 여닫는 일은 끝날 때까지 기다린다 */
    private var absorbing = false
    private val landing: Boolean get() = (parent ?: this).absorbing
    private fun live() = listOfNotNull(this, if (partnerModel.isInitialized()) partner else null, if (readerModel.isInitialized()) readerModel.value else null)
    internal suspend fun settleAll() = live().forEach { it.settle() }

    /**
     * 다른 기기에서 온 것을 [take]가 적는다. 화면에 있던 것을 먼저 저장하고, 적는 동안 저장을 붙들어 두었다가,
     * 열어 둔 노트가 바뀌었으면 그 사이에 쓴 것을 얹어 다시 보인다. 획을 긋는 중에는 바꾸지 않는다.
     */
    internal suspend fun absorb(quiet: suspend () -> Unit, take: () -> kr.ocrnote.data.Landed): kr.ocrnote.data.Landed = withContext(Dispatchers.Main) {
        suspend fun still() { while (true) { quiet(); if (live().none { it.busy || it.importing != null || it.penDown }) return; delay(40) } }
        still(); absorbing = true
        val models = live(); val held = ArrayList<Mutex>()
        try {
            for (m in models) { m.writes.lock(); held += m.writes; m.keep() }
            val out = withContext(NonCancellable + Dispatchers.IO) { take() }
            val open = models.filter { m -> m.board == null && m.document?.note?.id.let { it != null && it in out.notes } }
            if (open.isNotEmpty()) {
                val next = withContext(Dispatchers.IO) { open.map { it.document!!.note.id }.distinct().associateWith(store::load) }
                val ready = open.map { m -> val base = m.saved ?: m.document!!; val fresh = next[m.document!!.note.id]; Triple(m, base, fresh?.let { withContext(Dispatchers.Default) { rebase(base, base, it) } }) }
                still()
                for ((m, base, fresh) in ready) m.show(base, fresh)
            }
            if (out.count > 0) withContext(NonCancellable + Dispatchers.IO) { runCatching { store.sweep(out.files) } }
            out
        } finally { held.forEach { it.unlock() }; absorbing = false }
    }.also { out -> if (out.count > 0) { withContext(Dispatchers.IO) { runCatching { store.ensureTags(); store.ensureIndex() } }; hand.wake() } }

    /** 새로 저장된 [fresh]를 보인다. [base]는 앞서 저장한 것이다 */
    private fun show(base: Document, fresh: Document?) {
        val now = document ?: return
        if (fresh == null) {
            // 다른 기기에서 지웠다. 그 사이에 쓴 것이 있으면 새로 저장되게 둔다
            saved = null; if (now !== base) return change(now)
            timer?.cancel(); clearSelection(); document = null; current = 0; if (parent == null) { state.remove<String>("noteId"); full = false; ink.exitSpecial() }; return
        }
        val at = now.sheets.getOrNull(current)?.page?.id
        val next = if (now === base) fresh else rebase(base, now, fresh)
        val items = next.sheets.flatMap { s -> s.elements }.associateBy { it.id }
        fun same(e: Element) = items[e.id] == e
        val old = now.sheets.flatMap { it.elements }.associateBy { it.id }
        val lost = picked?.let { p -> val s = next.sheets.find { it.page.id == p.pageId }; s == null || !p.items.elements.all(::same) || p.items.strokes.isNotEmpty() && s.strokes.associateBy { it.id }.let { by -> p.items.strokes.any { by[it.id] != it } } } == true ||
            listOfNotNull(selected, editing?.id, tables.on?.id).any { id -> old[id]?.let { !same(it) } ?: true }
        if (lost) clearSelection()
        saved = fresh; document = next
        next.sheets.indexOfFirst { it.page.id == at }.let { i -> if (i < 0) { current = current.coerceIn(0, next.sheets.lastIndex); scrollTo = current } else if (i != current) { current = i; scrollTo = i } }
        if (next !== fresh) { timer?.cancel(); timer = viewModelScope.launch { delay(450); flush(discardEmpty = false) } }
    }

    /** 이 화면과 나란히 편 화면에 쓰던 것까지 저장한 뒤에 한다 */
    internal fun settled(ready: () -> Unit) { (parent ?: this).prepareBackup(ready) }
    internal fun prepareBackup(ready: () -> Unit) = perform("백업 전 저장하지 못했습니다.") {
        if (paired) partner.persist()
        if (readerModel.isInitialized()) readerModel.value.settle()
        persist()
        ready()
    }

    fun flush() = flush(discardEmpty = true)

    private fun flush(discardEmpty: Boolean) {
        viewModelScope.launch {
            try {
                persist(discardEmpty)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = "저장하지 못했습니다. 뒤로 가면 다시 시도합니다."
            }
        }
    }

    fun close() = perform("저장하지 못했습니다. 다시 시도해 주세요.") {
        if (paired) {
            if (partner.busy) return@perform
            partner.persist()
            partner.document = null
            partner.saved = null
            paired = false
        }
        links.reset()
        timer?.cancel()
        persist(discardEmpty = true)
        document?.takeIf { it.note.id == untouched && it === fresh }?.let { withContext(Dispatchers.IO) { store.delete(it.note.id) } }
        untouched = null; fresh = null
        state.remove<String>("noteId")
        ink.exitSpecial()
        full = false
        picked = null
        document = null; cameFrom = null; pinned = false; spots.clear(); stepping = false
        recognized.evictAll()
        viewModelScope.launch(renderer.worker) { renderer.release() }
        current = 0
        selected = null
        wholePage = false
        zoom = 1f
        scrollTo = null
        saved = null
    }

    override fun onCleared() {
        getApplication<Application>().unregisterComponentCallbacks(memory)
        player.release()
        children.clear()
        val partnerCleanup = if (partnerModel.isInitialized()) partner.cleanup else null
        val readerCleanup = if (readerModel.isInitialized()) readerModel.value.cleanup else null
        // ViewModelStore.clear()가 이미 각 viewModelScope를 취소했다.
        // 메인 스레드는 취소된 작업의 복귀에 필요하므로 여기서 차단하지 않는다.
        cleanup = CoroutineScope(Dispatchers.IO).launch {
            modelJob.join()
            backups.close()
            partnerCleanup?.join()
            readerCleanup?.join()
            try {
                withContext(renderer.worker) { renderer.release() }
                pdf?.close()
            } finally {
                if (parent == null) {
                    store.clearUndoImages()
                    db.close()
                }
            }
        }
    }
}
