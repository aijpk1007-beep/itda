package kr.ocrnote.pdf

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import java.io.File
import java.util.zip.ZipFile
import kr.ocrnote.core.paper.TextPaper

/** PDF가 아닌 문서. [label]은 화면에 보이는 이름, [code]는 `office/`에 넘기는 번호다 */
internal enum class PaperKind(val label: String, val code: Int) { HWP("한글", -1), WORD("워드", 0), SHEET("엑셀", 1), SLIDE("파워포인트", 2), TEXT("글", 0), MARKDOWN("마크다운", 0), CSV("표", 1) }

/** 워드, 엑셀, 파워포인트를 PDF로 바꾼다. 그리는 일은 `office/`의 office2pdf가 기기 안에서 한다 */
internal object Office {
    external fun native(from: String, out: String, fonts: String, kind: Int): Int
    /** 0이면 바꿨고, 0보다 작으면 못 바꾼 까닭이다. 시험에서는 바꿔 끼운다 */
    var engine: (Context, File, File, File, Int) -> Int = { c, from, out, fonts, kind ->
        // 메모리가 모자라거나 부품이 멈춰도 쓰던 노트가 꺼지지 않게 다른 프로세스에서 돌린다
        val client = c.contentResolver.acquireUnstableContentProviderClient("${c.packageName}.paper")
        try { client?.call("turn", null, Bundle().apply { putString("from", from.path); putString("out", out.path); putString("fonts", fonts.path); putInt("kind", kind) })?.getInt("n", BROKEN) ?: BROKEN } catch (_: android.os.DeadObjectException) { HEAVY } finally { client?.close() }
    }

    fun turn(context: Context, file: File, kind: PaperKind) {
        val out = File.createTempFile("office", ".pdf", context.cacheDir); val app = kind.label
        try {
            if (kind == PaperKind.SHEET && cells(file) > CELLS) throw HwpProblem("칸이 너무 많은 엑셀 파일이에요. 필요한 시트나 줄만 따로 저장해서 가져와 주세요.")
            val n = engine(context, file, out, Hwp.fonts(context), kind.code)
            when { n == LOCKED -> throw HwpProblem(LOCK); n == MISSING -> throw HwpProblem("이 기기에서는 $app 파일을 열 수 없어요. PDF로 저장해서 가져와 주세요."); n == HEAVY -> throw HwpProblem("$app 파일이 너무 커서 바꾸지 못했어요. 나누거나 PDF로 저장해서 가져와 주세요.") }
            if (n < 0 || out.length() == 0L) throw HwpProblem("$app 파일을 읽지 못했어요. PDF로 저장해서 가져와 주세요.")
            out.copyTo(file, overwrite = true)
        } finally { out.delete() }
    }
    /** 엑셀의 칸 수. 한 칸을 그리는 데 메모리가 60KB쯤 들어 [CELLS]까지만 받는다 */
    fun cells(file: File): Int { var n = 0; val b = ByteArray(1 shl 16)
        ZipFile(file).use { z -> for (e in z.entries()) if (e.name.startsWith("xl/worksheets/sheet")) z.getInputStream(e).use { i -> var x = 0.toByte(); var y = 0.toByte(); while (n <= CELLS) { val k = i.read(b); if (k < 0) break; for (p in 0 until k) { val c = b[p]; if (x == '<'.code.toByte() && y == 'c'.code.toByte() && (c == ' '.code.toByte() || c == '>'.code.toByte())) n++; x = y; y = c } } } }
        return n }
    const val CELLS = 10000
    const val BROKEN = -1; const val LOCKED = -2; const val MISSING = -8; const val HEAVY = -9
    const val LOCK = "암호가 걸린 파일이에요. 암호를 풀어 저장한 뒤 가져와 주세요."
}

/** 문서를 바꾸는 다른 프로세스의 문. 이 앱만 부를 수 있고 자료를 내주지 않는다 */
class PaperWorker : ContentProvider() {
    override fun onCreate() = true
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val e = extras ?: Bundle(); val n = if (method != "turn") Office.BROKEN else try { System.loadLibrary("itdaoffice"); Office.native(e.getString("from")!!, e.getString("out")!!, e.getString("fonts")!!, e.getInt("kind")) } catch (_: LinkageError) { Office.MISSING }
        return Bundle().apply { putInt("n", n) }
    }
    override fun query(uri: Uri, projection: Array<String>?, selection: String?, selectionArgs: Array<String>?, sortOrder: String?) = null
    override fun getType(uri: Uri) = null
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?) = 0
}

/** 가져올 수 있는 문서. PDF가 아니면 PDF로 바꿔 넣는다 */
internal object Papers {
    private const val OPEN = "application/vnd.openxmlformats-officedocument"
    /** 파일 고르기 창에 넘기는 종류 */
    val MIMES = arrayOf("application/pdf") + Hwp.MIMES + arrayOf("$OPEN.wordprocessingml.document", "$OPEN.spreadsheetml.sheet", "$OPEN.presentationml.presentation", "$OPEN.presentationml.slideshow",
        "application/vnd.ms-word.document.macroEnabled.12", "application/vnd.ms-excel.sheet.macroEnabled.12", "application/vnd.ms-powerpoint.presentation.macroEnabled.12", "application/msword", "application/vnd.ms-excel", "application/vnd.ms-powerpoint",
        "text/plain", "text/markdown", "text/x-markdown", "text/csv", "text/comma-separated-values", "text/tab-separated-values")
    private val ENDS = Regex("\\.(pdf|hwpx?|docx|docm|xlsx|xlsm|pptx|pptm|ppsx|txt|text|log|md|markdown|csv|tsv)$", RegexOption.IGNORE_CASE)

    /** 문서 이름으로 쓸 파일 이름. 꼬리표는 뗀다 */
    fun title(name: String?) = name?.replace(ENDS, "")?.take(60)?.ifBlank { null } ?: "PDF 문서"
    fun name(context: Context, uri: Uri): String = runCatching { context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull() ?: uri.lastPathSegment ?: ""

    /** 안을 보고 어떤 문서인지 가린다. 글 파일만 안이 다 같아서 [name]의 꼬리표를 본다. PDF나 그림이면 null */
    fun kind(file: File, name: String = ""): PaperKind? {
        val head = ByteArray(5); file.inputStream().use { it.read(head) }; val h = String(head, Charsets.ISO_8859_1)
        if (h == "%PDF-") return null
        if (Hwp.looks(file)) {
            // 옛 워드와 엑셀, 암호 건 새 문서는 한글 파일과 같은 상자에 담겨 있다
            when (old(file)) { "EncryptedPackage" -> throw HwpProblem(Office.LOCK); "WordDocument" -> old("워드", "doc"); "Workbook" -> old("엑셀", "xls"); "PowerPoint Document" -> old("파워포인트", "ppt") }
            return PaperKind.HWP
        }
        if (h.startsWith("PK")) return runCatching { ZipFile(file).use { z -> when { z.getEntry("word/document.xml") != null -> PaperKind.WORD; z.getEntry("xl/workbook.xml") != null -> PaperKind.SHEET; z.getEntry("ppt/presentation.xml") != null -> PaperKind.SLIDE; else -> null } } }.getOrNull()
        return when (name.substringAfterLast('.', "").lowercase()) { "txt", "text", "log" -> PaperKind.TEXT; "md", "markdown" -> PaperKind.MARKDOWN; "csv", "tsv" -> PaperKind.CSV; else -> null }
    }
    private fun old(app: String, end: String): Nothing = throw HwpProblem("옛 $app 파일($end)이에요. ${app}에서 ${end}x로 저장한 뒤 가져와 주세요.")
    private fun old(file: File): String? { val names = listOf("DocInfo", "EncryptedPackage", "WordDocument", "Workbook", "PowerPoint Document"); val seen = HashSet<String>(); val b = ByteArray(1 shl 16); var tail = ""
        file.inputStream().use { i -> while (true) { val n = i.read(b); if (n < 0) break; val t = tail + String(b, 0, n, Charsets.ISO_8859_1); for (x in names) if (x.toCharArray().joinToString("\u0000") in t) seen += x; tail = t.takeLast(64) } }
        return if ("DocInfo" in seen) null else names.firstOrNull { it in seen } }

    /** 바꿀 문서면 PDF로 바꿔 그 자리에 둔다. [say]로 무엇을 하는지 알린다. 바꿨으면 true */
    fun turn(context: Context, file: File, name: String = "", say: (String) -> Unit = {}): Boolean {
        val k = kind(file, name) ?: return false; say("${k.label} 파일을 PDF로 바꾸는 중")
        if (k == PaperKind.HWP) { Hwp.turn(context, file); return true }
        if (k == PaperKind.TEXT || k == PaperKind.MARKDOWN || k == PaperKind.CSV) {
            if (file.length() > WORDS) throw HwpProblem("글이 너무 긴 파일이에요. 나눠서 가져와 주세요.")
            val t = TextPaper.decode(file.readBytes()) ?: throw HwpProblem("글자를 읽지 못했어요. UTF-8로 저장해서 가져와 주세요."); if (t.isBlank()) throw HwpProblem("빈 파일이에요.")
            if (k == PaperKind.CSV && TextPaper.split(t).let { r -> r.size.toLong() * r.maxOf { it.size } } > Office.CELLS) throw HwpProblem("칸이 너무 많은 표예요. 나눠서 가져와 주세요.")
            file.writeBytes(if (k == PaperKind.TEXT) TextPaper.txt(t) else if (k == PaperKind.MARKDOWN) TextPaper.md(t) else TextPaper.csv(t))
        }
        Office.turn(context, file, k); return true
    }
    private const val WORDS = 500_000L
}
