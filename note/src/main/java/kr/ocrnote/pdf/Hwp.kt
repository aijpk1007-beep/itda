package kr.ocrnote.pdf

import android.content.Context
import java.io.File

/** 한글 파일을 열지 못한 까닭. 화면에 그대로 보인다 */
internal class HwpProblem(message: String) : Exception(message)

/**
 * 한글 파일(hwp, hwpx)을 PDF로 바꾼다. 그리는 일은 `hwp/`의 rhwp가 기기 안에서 한다.
 * 고른 파일은 읽기만 하고, 앱에는 바꾼 PDF만 남는다
 */
internal object Hwp {
    /** 파일 고르기 창에 넘기는 종류. 한글 파일의 종류를 모르는 앱이 많아 '모르는 파일'도 넣는다 */
    val MIMES = arrayOf("application/x-hwp", "application/haansofthwp", "application/vnd.hancom.hwp", "application/vnd.hancom.hwpx", "application/hwp+zip", "application/x-hwpx", "application/octet-stream")
    private val OLE = byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte())

    /** 앞부분을 보고 한글 파일인지 가린다. 이름과 종류는 믿지 않는다 */
    fun looks(file: File): Boolean {
        val head = ByteArray(128); val n = file.inputStream().use { it.read(head) }; if (n < 4) return false
        val text = String(head, 0, n, Charsets.ISO_8859_1)
        if (head.copyOf(4).contentEquals(OLE) || text.startsWith("HWP Document File")) return true
        return text.startsWith("PK") && ("hwp+zip" in text || runCatching { java.util.zip.ZipFile(file).use { it.getEntry("Contents/header.xml") != null } }.getOrDefault(false))
    }

    private external fun native(from: String, out: String, fonts: String): Int
    /** 쪽수를 돌려준다. 0보다 작으면 못 바꾼 까닭이다. 시험에서는 바꿔 끼운다 */
    var engine: (File, File, File) -> Int = { from, out, fonts -> System.loadLibrary("itdahwp"); native(from.path, out.path, fonts.path) }

    /** [file]을 PDF로 바꿔 그 자리에 둔다 */
    fun turn(context: Context, file: File) {
        val out = File.createTempFile("hwp", ".pdf", context.cacheDir)
        try {
            val n = try { engine(file, out, fonts(context)) } catch (_: LinkageError) { throw HwpProblem("이 기기에서는 한글 파일을 열 수 없어요. PDF로 저장해서 가져와 주세요.") }
            if (n == -2) throw HwpProblem("암호가 걸린 한글 파일이에요. 암호를 풀어 저장한 뒤 가져와 주세요.")
            if (n <= 0 || out.length() == 0L) throw HwpProblem("한글 파일을 읽지 못했어요. 한글에서 PDF로 저장해서 가져와 주세요.")
            out.copyTo(file, overwrite = true)
        } finally { out.delete() }
    }

    private val FACES = listOf("NanumGothic-Regular.ttf", "NanumGothic-Bold.ttf", "NanumMyeongjo-Regular.ttf", "NanumMyeongjo-Bold.ttf")
    private fun fonts(context: Context) = File(context.cacheDir, "hwpfonts").also { dir ->
        dir.mkdirs()
        for (f in FACES) { val to = File(dir, f); if (to.length() > 0) continue; val part = File(dir, "$f.part"); context.assets.open("fonts/$f").use { i -> part.outputStream().use { i.copyTo(it) } }; part.renameTo(to) }
    }
}
