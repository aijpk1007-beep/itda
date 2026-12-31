package kr.ocrnote.data

import kr.ocrnote.core.note.*
import android.graphics.Bitmap
import java.io.File
import java.io.InputStream
import java.util.UUID

class NoteStore(private val db: NoteDatabase, private val filesDir: File,
    private val cacheDir: File? = null, private val keep: (String) -> Boolean = { false }) {
    private val undoImages = java.util.concurrent.ConcurrentHashMap<String, File>()

    // A crop and its original share a lifetime, including undo and clipboard retention.
    private val File.original get() = File(parentFile, "$name.original")

    private fun File.deletePicture() {
        original.delete()
        delete()
    }

    private fun File.movePicture(target: File): Boolean {
        if (!renameTo(target)) return false
        if (original.exists() && !original.renameTo(target.original)) {
            check(target.renameTo(this))
            return false
        }
        return true
    }

    internal fun copyCrop(source: String, input: InputStream): String {
        val path = copyImage(input)
        val crop = image(path)
        try {
            val previous = image(source)
            (previous.original.takeIf { it.exists() } ?: previous).copyTo(crop.original)
            return path
        } catch (e: Exception) {
            crop.deletePicture()
            throw e
        }
    }

    fun clearUndoImages() {
        undoImages.values.forEach { it.deletePicture() }
        undoImages.clear()
    }

    // A cut may outlive the last database reference. Retain the original bytes
    // only while a clipboard or undo entry can restore the image.
    private fun retire(path: String) {
        val file = image(path)
        if (cacheDir != null && keep(path) && file.exists()) {
            val backup = File(cacheDir, "undo-" + UUID.randomUUID())
            if (file.movePicture(backup)) undoImages[path] = backup
        } else file.deletePicture()
    }

    private fun restoreImages(sheets: List<Sheet>) {
        if (undoImages.isEmpty()) return
        for (sheet in sheets) for (element in sheet.elements) {
            val path = element.imagePath ?: continue
            val backup = undoImages[path] ?: continue
            check(backup.movePicture(File(filesDir, path)))
            undoImages.remove(path)
        }
        for ((path, file) in undoImages) {
            if (!keep(path) && undoImages.remove(path, file)) file.deletePicture()
        }
    }

    private val dao = db.notes()
    private val search = db.search()
    val summaries = dao.summaries()

    internal fun readSheet(page: Page): Sheet {
        val layers = dao.layers(page.id)
        return Sheet(page, layers, layers.flatMap { dao.elements(it.id) }, layers.flatMap { dao.strokes(it.id) },
            shortcuts = dao.shortcuts(page.id), marks = dao.highlights(page.id))
    }

    fun load(id: String): Document? = db.runInTransaction<Document?> {
        dao.note(id)?.let { note ->
            // A fixed number of queries even for textbooks with thousands of empty layers.
            val layers = dao.bookLayers(id).groupBy { it.pageId }
            val elements = dao.bookElements(id).groupBy { it.layerId }
            val strokes = dao.bookStrokes(id).groupBy { it.layerId }
            val shortcuts = dao.bookShortcuts(id).groupBy { it.pageId }
            val marks = dao.bookHighlights(id).groupBy { it.pageId }
            Document(note, dao.pages(id).map { page ->
                val stack = layers.getValue(page.id)
                Sheet(page, stack, stack.flatMap { elements[it.id].orEmpty() },
                    stack.flatMap { strokes[it.id].orEmpty() }, shortcuts = shortcuts[page.id].orEmpty(), marks = marks[page.id].orEmpty())
            })
        }
    }

    /** 양식에서 원문만 가져온 빈 사본. 양식에 쓴 필기와 표시는 따라오지 않는다 */
    fun copyForm(id: String, title: String): String {
        val source = checkNotNull(load(id))
        val now = System.currentTimeMillis()
        val note = source.note.copy(id = UUID.randomUUID().toString(), title = title, createdAt = now, updatedAt = now, favorite = false, asForm = false, formId = source.note.formId ?: id)
        save(Document(note, source.sheets.map { s ->
            Sheet(s.page.copy(id = UUID.randomUUID().toString(), noteId = note.id, retryFrom = null))
        }))
        return note.id
    }

    // Keep immutable image and PDF references. Cleanup checks for other users.
    fun copyBook(id: String): String {
        val source = checkNotNull(load(id))
        fun fresh() = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val note = source.note.copy(id = fresh(), title = source.note.title.ifBlank { "노트" } + " 복사본",
            createdAt = now, updatedAt = now)
        val recordings = dao.recordings(id).associate { it.id to it.copy(id = fresh(), noteId = note.id) }
        val pageIds = source.sheets.associate { it.page.id to fresh() }
        val sheets = source.sheets.map { sheet ->
            val layers = sheet.layers.associate { it.id to fresh() }
            val page = sheet.page.copy(id = pageIds.getValue(sheet.page.id), noteId = note.id,
                retryFrom = sheet.page.retryFrom?.let(layers::get))
            Sheet(page, sheet.layers.map { it.copy(id = layers.getValue(it.id), pageId = page.id) },
                sheet.elements.map { it.copy(id = fresh(), layerId = layers.getValue(it.layerId),
                    recordingId = recordings[it.recordingId]?.id) },
                sheet.strokes.map { it.copy(id = fresh(), layerId = layers.getValue(it.layerId),
                    recordingId = recordings[it.recordingId]?.id) },
                shortcuts = sheet.shortcuts.map { it.copy(id = fresh(), pageId = page.id,
                    targetPageId = pageIds[it.targetPageId] ?: it.targetPageId) },
                marks = sheet.marks.map { it.copy(id = fresh(), pageId = page.id) })
        }
        val copied = mutableListOf<File>()
        try {
            for ((old, new) in recordings) {
                val sourceFile = File(filesDir, recordingPath(old))
                val destination = File(filesDir, recordingPath(new.id))
                check(destination.createNewFile())
                copied += destination
                sourceFile.inputStream().use { input -> destination.outputStream().use { input.copyTo(it) } }
            }
            db.runInTransaction {
                save(Document(note, sheets))
                recordings.values.forEach { dao.put(it) }
            }
            return note.id
        } catch (e: Exception) {
            copied.forEach(File::delete)
            throw e
        }
    }

    fun firstSheet(id: String): Sheet? = db.runInTransaction<Sheet?> {
        dao.firstPage(id)?.let(::readSheet)
    }

    fun update(note: Note) = replace(note.id) {
        val old = dao.note(note.id)
        dao.update(note)
        if (old != null && old.title != note.title) retitle(note)
    }

    private fun retitle(note: Note) {
        search.clearTitle(note.id)
        search.insertEntries(listOf(titleEntry(note)))
    }

    fun copyCover(bitmap: Bitmap): String {
        val path = "note-images/${UUID.randomUUID()}"
        val file = image(path)
        file.parentFile?.mkdirs()
        try {
            file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
            return "photo:$path"
        } catch (e: Exception) {
            file.delete()
            throw e
        }
    }

    fun copyImage(input: InputStream): String {
        val path = "note-images/${UUID.randomUUID()}"
        val file = image(path)
        file.parentFile?.mkdirs()
        try {
            file.outputStream().use { input.copyTo(it) }
            return path
        } catch (e: Exception) {
            file.delete()
            throw e
        }
    }

    fun image(path: String): File {
        require(path.startsWith("note-images/") && path.substringAfter('/') == File(path).name)
        require(File(path).name !in listOf(".", "..", ""))
        return undoImages[path] ?: File(filesDir, path)
    }

    fun save(document: Document, discardEmpty: Boolean = false, previous: Document? = null, index: Boolean = true) {
        restoreImages(document.sheets)
        // 폴더는 책장과 정리하기에서만 바뀐다. 열어 둔 문서가 옛 자리를 되살리지 않게 한다
        val note = dao.note(document.note.id)?.let { document.note.copy(folderId = it.folderId, shelfId = it.shelfId) } ?: document.note
        val pageIds = document.sheets.mapTo(hashSetOf()) { it.page.id }
        val sheets = document.sheets.map { sheet ->
            val kept = sheet.elements.filter { it.link != null || it.type != BlockType.TEXT || it.text.isNotEmpty() }
            sheet.copy(elements = kept, shortcuts = sheet.shortcuts.filter { it.targetPageId in pageIds })
        }
        val empty = sheets.all { sheet ->
            sheet.page.pdfId == null && sheet.page.bookmark == null && sheet.strokes.isEmpty() &&
                (sheet.page.paperData == null || kr.ocrnote.core.note.gapOf(sheet.page.paperData) != null) && sheet.shortcuts.isEmpty() && sheet.marks.isEmpty() &&
                sheet.elements.all { it.link == null && it.type == BlockType.TEXT && it.text.isBlank() }
        }
        if (discardEmpty && note.title.isBlank() && empty && !dao.isMember(note.id)) return delete(note.id)
        // During handwriting only the affected rows need compression and SQLite writes.
        if (previous != null && previous.note.id == note.id && previous.sheets.size == sheets.size &&
            dao.firstPage(note.id) != null &&
            sheets.indices.all { i ->
                val old = previous.sheets[i]
                val new = document.sheets[i]
                old.page == new.page && old.layers == new.layers && old.elements == new.elements &&
                    old.shortcuts == new.shortcuts
            }) {
            db.runInTransaction {
                dao.put(note)
                if (index && previous.note.title != note.title) retitle(note)
                for ((i, sheet) in sheets.withIndex()) {
                    if (previous.sheets[i].marks != sheet.marks) { dao.clearHighlights(sheet.page.id); dao.insertHighlights(sheet.marks) }
                    val before = previous.sheets[i].strokes
                    if (before === sheet.strokes) continue
                    val old = before.associateBy { it.id }
                    val next = sheet.strokes.associateBy { it.id }
                    before.filter { next[it.id] != it }.forEach { dao.deleteStroke(it.id) }
                    dao.insertStrokes(sheet.strokes.filter { old[it.id] != it })
                    search.forgetHand(sheet.page.id)
                }
            }
            return
        }
        replace(note.id) {
            dao.put(note)
            dao.clear(note.id)
            dao.insertPages(sheets.map { it.page })
            dao.insertLayers(sheets.flatMap { it.layers })
            dao.insertShortcuts(sheets.flatMap { it.shortcuts })
            dao.insertHighlights(sheets.flatMap { it.marks })
            dao.insertStrokes(sheets.flatMap { it.strokes })
            dao.insert(sheets.flatMap { it.elements })
            if (index) {
                val before = previous?.takeIf { it.note.id == note.id }?.sheets?.associate { it.page.id to it.strokes }.orEmpty()
                for (s in sheets) if (before[s.page.id] != s.strokes) search.forgetHand(s.page.id)
                search.clearContent(note.id)
                search.clearGonePdf(note.id)
                search.insertEntries(listOf(titleEntry(note)) + contentEntries(note, sheets))
            }
        }
    }

    /** 이전 버전에서 올라온 공책과 새로 글자 위치가 저장된 PDF 쪽을 색인에 채운다. 여러 번 불러도 된다. */
    fun ensureIndex() {
        for (id in search.unindexed()) db.runInTransaction {
            val doc = load(id) ?: return@runInTransaction
            search.clearContent(id)
            search.insertEntries(listOf(titleEntry(doc.note)) + contentEntries(doc.note, doc.sheets))
        }
        // 예전에는 쪽 이름과 목차를 찾지 않았다
        search.unnamedPages().mapNotNull(::pageEntry).chunked(200).forEach { search.insertEntries(it) }
        for (page in search.unindexedPdfPages()) {
            val rows = pdfEntries(filesDir, page)
            if (rows.isNotEmpty()) search.insertEntries(rows)
        }
    }

    /** 막 읽은 한 쪽을 찾을 수 있게 한다 */
    internal fun indexPdf(page: Page) {
        if (search.pdfEntries(page.id) > 0) return
        val rows = pdfEntries(filesDir, page); if (rows.isEmpty()) return
        // 읽는 사이에 문서가 지워졌을 수 있다
        db.runInTransaction { if (dao.page(page.id) != null && search.pdfEntries(page.id) == 0) search.insertEntries(rows) }
    }
    internal fun unreadHand(): Page? = search.unreadHand()
    internal fun unreadCount(): Int = search.unreadCount()
    /** 읽은 손글씨를 적어 둔다. 읽는 사이에 획이 바뀌었으면 적지 않는다 */
    internal fun keepHand(seen: Sheet, rows: List<HeardRow>): Boolean = db.runInTransaction<Boolean> {
        val page = dao.page(seen.page.id) ?: return@runInTransaction false
        if (dao.layers(page.id).flatMap { dao.strokes(it.id) } != seen.strokes) return@runInTransaction false
        search.forgetHand(page.id); search.insertEntries(handEntries(page, rows)); true
    }
    internal fun pagesOf(id: String): List<Page> = dao.pages(id).filter { it.pdfId != null }
    internal fun page(id: String): Page? = dao.page(id)

    fun ensureTags() = db.runInTransaction {
        DEFAULT_TAGS.forEachIndexed { i, (name, color) -> search.insertTag(Tag("default-$i", name, color, i)) }
    }

    fun addTag(name: String, color: Int, position: Int): Tag? {
        val clean = name.trim().take(20)
        if (clean.isEmpty()) return null
        return Tag(name = clean, color = color, position = position).also(search::insertTag)
    }

    // 기본 태그는 지울 수 없다.
    fun deleteTag(id: String) { if (!id.startsWith("default-")) search.deleteTag(id) }

    fun tagExcerpt(excerpt: String, tag: String, on: Boolean) {
        if (on) search.insertExcerptTags(listOf(ExcerptTag(excerpt, tag))) else search.removeExcerptTag(excerpt, tag)
    }

    /** 고른 필기·글·그림을 원래 자리 정보와 함께 잘라 발췌로 저장한다. 잘라 둔 내용은 숨은 공책에 둔다. */
    fun createExcerpt(note: Note, page: Page, strokes: List<Stroke>, elements: List<Element>,
        text: String, tags: List<String>): Excerpt? {
        if (strokes.isEmpty() && elements.isEmpty()) return null
        val box = boundsOf(elements.map { it.frame } +
            strokes.map { inkBounds(it.points.samples, it.width / 2) })
        val shift = SelectionTransform(EXCERPT_MARGIN - box.x, EXCERPT_MARGIN - box.y)
        val snapshot = Note(title = "")
        val sheet = Sheet(Page(noteId = snapshot.id, position = 0, paper = Paper.BLANK,
            width = box.w + 2 * EXCERPT_MARGIN, height = box.h + 2 * EXCERPT_MARGIN))
        val layer = sheet.layer.id
        val moved = sheet.copy(
            elements = elements.mapIndexed { i, e ->
                e.copy(id = UUID.randomUUID().toString(), layerId = layer, z = i, link = null,
                    x = e.x + shift.dx, y = e.y + shift.dy)
            },
            strokes = strokes.mapIndexed { i, s ->
                s.copy(id = UUID.randomUUID().toString(), layerId = layer, z = i, points = shift.apply(s.points))
            })
        val excerpt = Excerpt(snapshotId = snapshot.id, noteId = note.id, pageId = page.id,
            x = box.x, y = box.y, w = box.w, h = box.h, text = text.trim().take(400),
            noteTitle = note.title, pageNumber = page.position + 1)
        db.runInTransaction {
            ensureTags()
            save(Document(snapshot, listOf(moved)), index = false)
            search.insertExcerpt(excerpt)
            search.insertExcerptTags(tags.map { ExcerptTag(excerpt.id, it) })
        }
        return excerpt
    }

    fun deleteExcerpt(id: String) { search.excerpt(id)?.let { delete(it.snapshotId) } }

    /** 다른 기기에서 지워 이제 아무 데서도 쓰지 않는 파일을 치운다 */
    internal fun sweep(paths: Collection<String>) = paths.forEach { p -> when {
        p.startsWith("note-images/") -> if (!dao.used(p) && !dao.coverUsed(p)) retire(p)
        p.startsWith("pdfs/") -> discardUnusedPdf(p.removePrefix("pdfs/").removeSuffix(".pdf"))
        p.startsWith("recordings/") -> if (!db.openHelper.readableDatabase.query("SELECT 1 FROM Recording WHERE id = ?", arrayOf(p.removePrefix("recordings/").removeSuffix(".m4a"))).use { it.moveToFirst() }) File(filesDir, p).delete()
    } }
    /** 노트와 문서가 쓰는 파일 */
    fun files(): Set<String> = db.openHelper.readableDatabase.query("SELECT DISTINCT imagePath FROM Element WHERE imagePath IS NOT NULL UNION SELECT cover FROM Note WHERE cover LIKE 'photo:%' UNION SELECT DISTINCT 'pdfs/' || pdfId || '.pdf' FROM Page WHERE pdfId IS NOT NULL UNION SELECT 'recordings/' || id || '.m4a' FROM Recording WHERE durationMs > 0").use { c ->
        buildSet { while (c.moveToNext()) { val p = c.getString(0); (CoverShot.parse(p)?.path ?: p).let { add(it); if (it.startsWith("note-images/")) add("$it.original") } } } }

    fun find(query: String, note: String? = null): List<SearchHit> = search.find(query, note)
    fun inBook(query: String, note: String): InBook = search.inBook(query, note)

    fun discardUnusedPdf(id: String) {
        if (!dao.referencesPdf(id)) {
            pdfFile(filesDir, id).delete()
            File(filesDir, "pdfs/$id").deleteRecursively()
        }
    }

    fun delete(id: String) {
        val recordings = dao.recordings(id).map { it.id }
        replace(id) { dao.delete(id) }
        recordings.forEach { File(filesDir, recordingPath(it)).delete() }
    }

    fun recordings(note: String): List<Recording> = dao.recordings(note)

    fun addRecording(recording: Recording) = dao.put(recording)

    /** 녹음과 파일을 지운다. 이 녹음에 이어진 획·글상자는 남기고 시점만 지운다. */
    fun deleteRecording(id: String) {
        db.runInTransaction {
            dao.forgetStrokes(id)
            dao.forgetElements(id)
            dao.deleteRecording(id)
        }
        File(filesDir, recordingPath(id)).delete()
    }

    private fun replace(id: String, write: () -> Unit) {
        val sources = mutableListOf<String>()
        val removed = db.runInTransaction<List<String>> {
            sources += dao.sources(id)
            val cover = dao.note(id)?.cover?.let { CoverShot.parse(it)?.path }
            val old = (dao.paths(id) + listOfNotNull(cover)).distinct()
            write()
            old.filterNot { dao.used(it) || dao.coverUsed(it) }
        }
        sources.forEach(::discardUnusedPdf)
        removed.forEach(::retire)
    }
}

data class Sheet(
    val page: Page,
    val layers: List<Layer> = listOf(Layer(pageId = page.id)),
    val elements: List<Element> = emptyList(),
    val strokes: List<Stroke> = emptyList(),
    val activeId: String = layers.last().id,
    val shortcuts: List<Shortcut> = emptyList(),
    val marks: List<Highlight> = emptyList(),
) {
    constructor(page: Page, layer: Layer, elements: List<Element>) : this(page, listOf(layer), elements)

    val layer get() = layers.first { it.id == activeId }

    fun nextZ(id: String = activeId) = maxOf(
        elements.filter { it.layerId == id }.maxOfOrNull { it.z } ?: -1,
        strokes.filter { it.layerId == id }.maxOfOrNull { it.z } ?: -1,
    ) + 1

    fun reindex(order: List<Layer>, active: String = activeId) =
        copy(layers = order.mapIndexed { i, l -> l.copy(position = i) }, activeId = active)

    fun removeLayer(id: String, merge: Boolean): Sheet {
        val i = layers.indexOfFirst { it.id == id }
        if (layers.size <= 1 || i < 0 || (merge && i == 0)) return this
        val target = layers[if (i == 0) 1 else i - 1]
        val offset = nextZ(target.id)
        val kept = layers.filterNot { it.id == id }
        return reindex(kept, if (activeId == id) target.id else activeId).copy(
            elements = elements.mapNotNull {
                if (it.layerId != id) it else if (merge) it.copy(layerId = target.id, z = offset + it.z) else null
            },
            strokes = strokes.mapNotNull {
                if (it.layerId != id) it else if (merge) it.copy(layerId = target.id, z = offset + it.z) else null
            },
        )
    }
}

fun Note.sheet(position: Int) = Sheet(Page(noteId = id, position = position, paper = paper))

data class Document(val note: Note, val sheets: List<Sheet> = listOf(note.sheet(0))) {
    fun newSheet(position: Int): Sheet {
        val first = sheets.first().page
        // 세트 공책에서 쪽을 더하면 앞 쪽과 같은 모양의 복제 쪽이 된다.
        val before = sheets.getOrNull(position - 1)?.page
        if (note.paper == Paper.SET && before?.paper == Paper.SET) {
            val spec = before.spec
            return Sheet(Page(noteId = note.id, position = position, paper = Paper.SET, width = first.width,
                height = first.height, paperColor = first.paperColor,
                paperData = spec?.copy(args = spec.args + ("x" to "1"))?.encode()))
        }
        return Sheet(Page(noteId = note.id, position = position, paper = note.paper,
            width = first.width, height = first.height, paperColor = first.paperColor, paperData = first.paperData.takeIf { kr.ocrnote.core.note.gapOf(it) != null }))
    }

    // view: 지금 화면 가운데의 쪽 안 비율(가로, 세로). 그림 하나를 넣을 때 그 자리에 놓는다.
    fun insert(index: Int, items: List<Content>, view: Pair<Float, Float>? = null): Pair<Document, Int> {
        val result = sheets.toMutableList()
        val current = sheets[index]
        require(current.layer.visible)
        val initial = layoutPaper(items)
        val existing = current.elements.filter { it.layerId == current.activeId }
        val top = if (existing.isEmpty()) MARGIN else {
            val last = initial.lastOrNull { it.page == 0 }
            val needed = if (last == null) LINE else last.y + last.h - MARGIN
            availableTop(existing.map { it.frame }, needed)
        }
        val page = current.page
        val parts = if (page.width == PAGE_WIDTH && page.height == PAGE_HEIGHT) {
            if (top == MARGIN) initial else layoutPaper(items, top)
        } else {
            // 기본 배치의 각 요소를 실제 쪽 안쪽에 맞추고 공간이 없으면 새 쪽에 넣는다.
            var offset = 0
            val boxes = existing.map { it.frame }.toMutableList()
            initial.map { part ->
                val text = part.content.text.takeIf { part.content.path == null }
                val box = if (text == null) pictureSize(part.content.ratio, part.content.pixels, page.width, page.height)
                        .let { (w, h) -> PaperBox(MARGIN, MARGIN, w, h) }
                    else PaperBox(MARGIN, MARGIN, part.w, part.h).resize(0f, text, page.width - MARGIN, page.height - MARGIN)
                var y = availableTop(boxes, box.h)
                if (boxes.isNotEmpty() && y + box.h > page.height - MARGIN) {
                    offset++
                    boxes.clear()
                    y = MARGIN
                }
                boxes.add(box.copy(y = y))
                part.copy(page = offset, y = y, w = box.w, h = box.h)
            }
        }
        for ((offset, group) in parts.groupBy { it.page }) {
            val target = index + offset
            if (offset > 0) result.add(target, newSheet(target))
            val sheet = result[target]
            val z = sheet.nextZ()
            val added = group.mapIndexed { i, part ->
                val path = part.content.path
                // 그림은 보이는 화면 가운데(모르면 쪽 가운데)에 둔다. 다른 요소와 겹치지 않게 찾은 자리는 화면 자리가 없을 때만 쓴다.
                val spot = if (path == null) null else if (view != null && items.size == 1 && offset == 0)
                    centeredBox(part.w, part.h, sheet.page.width, sheet.page.height, view.first, view.second)
                else centeredBox(part.w, part.h, sheet.page.width, sheet.page.height).copy(y = part.y)
                Element(layerId = sheet.layer.id, z = z + i,
                    type = if (path == null) BlockType.TEXT else BlockType.IMAGE,
                    x = spot?.x ?: MARGIN, y = spot?.y ?: part.y, w = part.w, h = part.h,
                    text = part.content.text, imagePath = path)
            }
            result[target] = sheet.copy(elements = sheet.elements + added)
        }
        return copy(sheets = result.mapIndexed { i, sheet ->
            sheet.copy(page = sheet.page.copy(position = i))
        }) to (index + (parts.firstOrNull()?.page ?: 0))
    }
}

fun imagePixels(file: File): Int {
    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    runCatching { file.inputStream().use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) } }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return 0
    return if (imageOrientation(file) in 5..8) bounds.outHeight else bounds.outWidth
}

fun imageRatio(file: File): Float {
    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    runCatching { file.inputStream().use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) } }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return 4f / 3
    return if (imageOrientation(file) in 5..8) bounds.outHeight.toFloat() / bounds.outWidth
        else bounds.outWidth.toFloat() / bounds.outHeight
}

internal fun imageOrientation(file: File): Int = runCatching {
    file.inputStream().use {
        android.media.ExifInterface(it).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)
    }
}.getOrDefault(1)

fun pdfFile(root: File, id: String): File {
    require(id.matches(Regex("[a-f0-9]{64}")))
    return File(root, "pdfs/$id.pdf")
}

fun Document.insertPdf(after: Int, pages: List<Page>): Document {
    val added = pages.map { Sheet(it.copy(noteId = note.id)) }
    val all = sheets.take(after + 1) + added + sheets.drop(after + 1)
    return copy(sheets = all.mapIndexed { i, s ->
        if (s.page.position == i) s else s.copy(page = s.page.copy(position = i))
    })
}

/** 공책에 놓은 조각과 그 쪽. [added]면 자리가 모자라 새 쪽을 끼운 것이다 */
internal class Placed(val doc: Document, val index: Int, val element: Element, val added: Boolean)

/**
 * 교재 조각을 [index]쪽에 놓는다. [at]은 놓을 자리(쪽 안 비율)이고, 없으면 쓴 것 아래에 놓는다.
 * [share]는 쪽 너비에서 차지할 몫, [ratio]는 그림의 세로 나누기 가로다.
 */
internal fun Document.place(index: Int, link: SourceLink?, path: String, ratio: Float, share: Float, at: Point? = null): Placed {
    val sheet = sheets[index]; val page = sheet.page
    var w = page.width * share; var h = w * ratio
    if (h > page.height * .62f) { h = page.height * .62f; w = h / ratio }
    val shown = sheet.layers.filter { it.visible }.mapTo(HashSet()) { it.id }
    val edge = page.width * .04f
    fun put(to: Sheet, x: Float, y: Float): Element {
        val layer = to.activeId.takeIf { a -> to.layers.any { it.id == a && it.visible } } ?: to.layers.firstOrNull { it.visible }?.id ?: to.activeId
        return Element(layerId = layer, z = to.nextZ(layer), type = BlockType.IMAGE, x = x, y = y, w = w, h = h, imagePath = path, link = link)
    }
    fun with(e: Element) = copy(sheets = sheets.map { if (it.page.id == page.id) it.copy(elements = it.elements + e) else it })
    if (at != null) {
        val e = put(sheet, (at.x * page.width - w / 2).coerceIn(4f, maxOf(4f, page.width - w - 4)), (at.y * page.height - 20).coerceIn(4f, maxOf(4f, page.height - h - 4)))
        return Placed(with(e), index, e, false)
    }
    // 글 높이는 저장된 칸보다 길 수 있고, 조각 아래에는 원본 이름표가 붙는다
    val bottom = maxOf(sheet.elements.filter { it.layerId in shown && (it.text.isNotEmpty() || it.type != BlockType.TEXT) }.maxOfOrNull { it.frame.y + maxOf(it.frame.h, if (it.type == BlockType.TEXT) textHeight(it.text, it.w) else 0f) + if (it.link != null) LINE else 0f } ?: 0f,
        sheet.strokes.filter { it.layerId in shown && it.points.samples.isNotEmpty() }.maxOfOrNull { inkBounds(it.points.samples, it.width / 2).let { b -> b.y + b.h } } ?: 0f)
    val y = if (bottom == 0f) LINE else kotlin.math.ceil((bottom + 6) / LINE) * LINE
    if (y + h + LINE <= page.height || bottom == 0f) { val e = put(sheet, edge, minOf(y, page.height - h).coerceAtLeast(0f)); return Placed(with(e), index, e, false) }
    val blank = newSheet(index + 1); val e = put(blank, edge, LINE)
    val next = sheets.toMutableList().apply { add(index + 1, blank.copy(elements = listOf(e))) }
    return Placed(copy(sheets = next.mapIndexed { i, s -> if (s.page.position == i) s else s.copy(page = s.page.copy(position = i)) }), index + 1, e, true)
}
