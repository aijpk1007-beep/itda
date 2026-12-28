package kr.ocrnote.pdf

import android.content.Context
import java.io.File
import java.util.zip.ZipFile

/** PDF가 아닌 문서. [label]은 화면에 보이는 이름이다 */
internal enum class PaperKind(val label: String) { HWP("한글"), WORD("워드"), SHEET("엑셀") }

/** 워드(docx)와 엑셀(xlsx)을 PDF로 바꾼다. 그리는 일은 `office/`의 office2pdf가 기기 안에서 한다 */
internal object Office {
    private external fun native(from: String, out: String, fonts: String, sheet: Boolean): Int
    /** 0이면 바꿨고, 0보다 작으면 못 바꾼 까닭이다. 시험에서는 바꿔 끼운다 */
    var engine: (File, File, File, Boolean) -> Int = { from, out, fonts, sheet -> System.loadLibrary("itdaoffice"); native(from.path, out.path, fonts.path, sheet) }

    fun turn(context: Context, file: File, kind: PaperKind) {
        val out = File.createTempFile("office", ".pdf", context.cacheDir); val app = kind.label
        try {
            val n = try { engine(file, out, Hwp.fonts(context), kind == PaperKind.SHEET) } catch (_: LinkageError) { throw HwpProblem("이 기기에서는 $app 파일을 열 수 없어요. PDF로 저장해서 가져와 주세요.") }
            if (n == -2) throw HwpProblem(LOCKED)
            if (n < 0 || out.length() == 0L) throw HwpProblem("$app 파일을 읽지 못했어요. PDF로 저장해서 가져와 주세요.")
            out.copyTo(file, overwrite = true)
        } finally { out.delete() }
    }
    const val LOCKED = "암호가 걸린 파일이에요. 암호를 풀어 저장한 뒤 가져와 주세요."
}

/** 가져올 수 있는 문서. 한글, 워드, 엑셀은 PDF로 바꿔 넣는다 */
internal object Papers {
    /** 파일 고르기 창에 넘기는 종류 */
    val MIMES = arrayOf("application/pdf") + Hwp.MIMES + arrayOf("application/vnd.openxmlformats-officedocument.wordprocessingml.document", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "application/vnd.ms-word.document.macroEnabled.12", "application/vnd.ms-excel.sheet.macroEnabled.12", "application/msword", "application/vnd.ms-excel")

    /** 안을 보고 어떤 문서인지 가린다. 이름과 종류는 믿지 않는다. PDF나 그림이면 null */
    fun kind(file: File): PaperKind? {
        if (!Hwp.looks(file)) { val head = ByteArray(2); file.inputStream().use { it.read(head) }; if (head[0] != 'P'.code.toByte() || head[1] != 'K'.code.toByte()) return null
            return runCatching { ZipFile(file).use { z -> if (z.getEntry("word/document.xml") != null) PaperKind.WORD else if (z.getEntry("xl/workbook.xml") != null) PaperKind.SHEET else null } }.getOrNull() }
        // 옛 워드와 엑셀, 암호 건 새 워드와 엑셀은 한글 파일과 같은 상자에 담겨 있다
        when (old(file)) { "EncryptedPackage" -> throw HwpProblem(Office.LOCKED); "WordDocument" -> throw HwpProblem("옛 워드 파일(doc)이에요. 워드에서 docx로 저장한 뒤 가져와 주세요."); "Workbook" -> throw HwpProblem("옛 엑셀 파일(xls)이에요. 엑셀에서 xlsx로 저장한 뒤 가져와 주세요.") }
        return PaperKind.HWP
    }
    private fun old(file: File): String? { val names = listOf("DocInfo", "EncryptedPackage", "WordDocument", "Workbook"); val seen = HashSet<String>(); val b = ByteArray(1 shl 16); var tail = ""
        file.inputStream().use { i -> while (true) { val n = i.read(b); if (n < 0) break; val t = tail + String(b, 0, n, Charsets.ISO_8859_1); for (x in names) if (x.toCharArray().joinToString("\u0000") in t) seen += x; tail = t.takeLast(64) } }
        return if ("DocInfo" in seen) null else names.firstOrNull { it in seen } }

    /** 바꿀 문서면 PDF로 바꿔 그 자리에 둔다. [say]로 무엇을 하는지 알린다. 바꿨으면 true */
    fun turn(context: Context, file: File, say: (String) -> Unit = {}): Boolean { val k = kind(file) ?: return false; say("${k.label} 파일을 PDF로 바꾸는 중"); if (k == PaperKind.HWP) Hwp.turn(context, file) else Office.turn(context, file, k); return true }
}
