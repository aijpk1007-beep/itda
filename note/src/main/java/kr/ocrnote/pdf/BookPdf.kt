package kr.ocrnote.pdf

import android.content.Context
import android.net.Uri
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.*
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineNode
import com.tom_roush.pdfbox.text.*
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.*
import kr.ocrnote.core.note.*
import kr.ocrnote.data.*

internal fun Context.openBookPdf(file: File): PDDocument {
    PDFBoxResourceLoader.init(applicationContext)
    return PDDocument.load(file, MemoryUsageSetting.setupMixed(8L shl 20).setTempDir(cacheDir))
}

/** 고른 파일을 앱 안에 복사하고 이름표를 돌려준다. PDF가 아닌 문서면 PDF로 바꾼다 */
internal suspend fun Context.stagePdf(uri: Uri, temp: File, say: (String) -> Unit = {}): String {
    val digest = MessageDigest.getInstance("SHA-256")
    checkNotNull(contentResolver.openInputStream(uri)).use { input ->
        temp.outputStream().use { out ->
            val bytes = ByteArray(65536)
            while (true) {
                currentCoroutineContext().ensureActive()
                val n = input.read(bytes)
                if (n < 0) break
                digest.update(bytes, 0, n)
                out.write(bytes, 0, n)
            }
        }
    }
    if (Papers.turn(this, temp, Papers.name(this, uri), say)) {
        currentCoroutineContext().ensureActive()
        digest.reset(); temp.inputStream().use { i -> val b = ByteArray(65536); while (true) { val n = i.read(b); if (n < 0) break; digest.update(b, 0, n) } }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

internal fun PDDocument.bookPages(id: String, selected: Set<Int>?, progress: (Int) -> Unit): List<Page> {
    val titles = mutableMapOf<COSDictionary, MutableList<String>>()
    val seen = hashSetOf<COSDictionary>()
    fun visit(node: PDOutlineNode, depth: Int) {
        if (depth > 64) return
        var item = node.firstChild
        while (item != null && seen.add(item.cosObject)) {
            progress(0)
            val entry = item
            val dest = runCatching { entry.findDestinationPage(this) }.getOrNull()
            if (dest != null) entry.title?.let { titles.getOrPut(dest.cosObject) { mutableListOf() }.add(it) }
            visit(entry, depth + 1)
            item = entry.nextSibling
        }
    }
    documentCatalog.documentOutline?.let { visit(it, 0) }
    return pages.withIndex().mapNotNull { (index, src) ->
        progress(index + 1)
        if (selected != null && index !in selected) return@mapNotNull null
        val r = src.cropBox
        require(r.width > 0 && r.height > 0)
        val swap = src.rotation % 180 != 0
        Page(noteId = "", position = index, paper = Paper.BLANK,
            width = if (swap) r.height else r.width, height = if (swap) r.width else r.height,
            pdfId = id, pdfPage = index, outline = titles[src.cosObject]?.joinToString("\n"))
    }.also { require(it.isNotEmpty()) }
}

/** 글자를 이어 읽는 동안 열어 두는 PDF 하나. 쪽마다 새로 열면 쪽수만큼 책을 폈다 덮는다. 잠깐 쓰지 않거나 [MOST]쪽을 읽었으면 닫아서 메모리를 돌려준다 */
internal object TextBook {
    private const val MOST = 48; private const val REST = 5000L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var key: String? = null; private var pdf: PDDocument? = null; private var used = 0; private var closing: Job? = null
    /** 지금까지 연 횟수. 시험에서 본다 */ @Volatile var opens = 0; private set

    @Synchronized fun <T> read(c: Context, file: File, block: (PDDocument) -> T): T {
        closing?.cancel(); val want = "${file.path} ${file.length()} ${file.lastModified()}"
        if (key != want || used >= MOST) close()
        val doc = pdf ?: c.openBookPdf(file).also { pdf = it; key = want; used = 0; opens++ }
        used++
        return try { block(doc) } catch (e: Throwable) { close(); throw e } finally { closing = scope.launch { delay(REST); rest(coroutineContext[Job]) } }
    }
    @Synchronized private fun rest(mine: Job?) { if (closing === mine) close() }
    @Synchronized fun close() { runCatching { pdf?.close() }; pdf = null; key = null; used = 0 }
}

// Strip only the requested page. A separate dictionary keeps its parent tree intact.
internal fun PDPage.characters(): List<PdfBox> {
    val result = mutableListOf<PdfBox>()
    val crop = cropBox
    PDDocument().use { single ->
        single.addPage(PDPage(COSDictionary(cosObject)).also {
            it.resources = resources
            it.mediaBox = mediaBox
            it.cropBox = crop
            it.rotation = 0
        })
        object : PDFTextStripper() {
            override fun processTextPosition(t: TextPosition) {
                result.add(pdfCell(t.unicode ?: return, t.x, t.y, t.width, t.height, t.yScale))
            }
        }.getText(single)
    }
    return result
}

internal fun Context.cacheText(page: Page): Boolean {
    val id = checkNotNull(page.pdfId)
    val index = checkNotNull(page.pdfPage)
    val target = File(filesDir, "pdfs/$id/$index.v2.boxes")
    if (target.exists()) return target.length() > 0
    return TextBook.read(this, pdfFile(filesDir, id)) { pdf ->
        val source = pdf.getPage(index)
        val crop = source.cropBox
        val chars = source.characters()
        val lines = pdfLines(chars)
        // A book can be deleted while PDFBox is reading the page.
        if (!pdfFile(filesDir, id).exists()) return@read false
        target.parentFile!!.mkdirs()
        val temp = File.createTempFile("boxes", null, target.parentFile)
        try {
            java.io.DataOutputStream(temp.outputStream().buffered()).use { out ->
                fun box(value: PdfBox) {
                    val b = value.rotate(source.rotation, crop.width, crop.height)
                    val bytes = b.text.toByteArray()
                    out.writeInt(bytes.size)
                    out.write(bytes)
                    for (v in listOf(b.left, b.top, b.right, b.bottom)) out.writeFloat(v)
                }
                if (lines.isNotEmpty()) {
                    out.writeInt(chars.size)
                    chars.forEach(::box)
                    out.writeInt(lines.size)
                    lines.forEach { line ->
                        box(line.bounds)
                        out.writeInt(line.words.size)
                        line.words.forEach(::box)
                    }
                }
            }
            check(temp.renameTo(target))
        } finally {
            temp.delete()
        }
        lines.isNotEmpty()
    }
}

/** 스캔한 쪽에서 읽은 글자. 원본의 글자와 섞지 않고 따로 둔다. 빈 파일은 읽었지만 글자가 없다는 뜻이다 */
internal fun Context.scanned(page: Page) = scannedFile(filesDir, page)
internal fun scannedFile(files: File, page: Page) = File(files, "pdfs/${page.pdfId}/${page.pdfPage}.ocr.boxes")

/** 이 쪽의 글자. 원본에 없으면 스캔에서 읽어 둔 것을 쓴다 */
internal fun Context.pageRows(page: Page): List<List<PdfBox>> =
    if (cacheText(page)) cachedRows(page) else scanned(page).let { if (it.length() > 0) readCachedRows(it) else emptyList() }

/** 이미 적어 둔 글자 자리. 없으면 새로 읽지 않는다 */
internal fun Context.savedRows(page: Page): List<List<PdfBox>> = (File(filesDir, "pdfs/${page.pdfId}/${page.pdfPage}.v2.boxes").takeIf { it.length() > 0 } ?: scanned(page).takeIf { it.length() > 0 })?.let(::readCachedRows) ?: emptyList()

/** 읽는 사이에 문서가 지워졌으면 저장하지 않는다 */
internal fun Context.writeScanned(page: Page, rows: List<List<PdfBox>>): Boolean {
    if (!pdfFile(filesDir, page.pdfId!!).exists()) return false
    val target = scanned(page); target.parentFile!!.mkdirs()
    val temp = File.createTempFile("ocr", null, target.parentFile)
    try {
        val cells = rows.flatten()
        if (cells.isNotEmpty()) java.io.DataOutputStream(temp.outputStream().buffered()).use { out ->
            out.writeInt(cells.size)
            for (b in cells) { val t = b.text.toByteArray(); out.writeInt(t.size); out.write(t); for (v in listOf(b.left, b.top, b.right, b.bottom)) out.writeFloat(v) }
        }
        return temp.renameTo(target)
    } finally { temp.delete() }
}

internal fun Context.cachedRows(page: Page): List<List<PdfBox>> =
    readCachedRows(File(filesDir, "pdfs/${page.pdfId}/${page.pdfPage}.v2.boxes"))

internal fun readCachedRows(file: File): List<List<PdfBox>> =
    java.io.DataInputStream(file.inputStream().buffered()).use { input ->
        pdfRows(List(input.readInt()) {
            val text = ByteArray(input.readInt()).also { input.readFully(it) }.decodeToString()
            PdfBox(text, input.readFloat(), input.readFloat(), input.readFloat(), input.readFloat())
        }.flatMap { it.cells() })
    }
