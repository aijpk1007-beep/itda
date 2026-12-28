package kr.ocrnote.core.paper

import java.io.File
import java.util.zip.ZipInputStream
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class TextPaperTest {
    private fun assertContains(all: String, x: String) = assertTrue(x in all, x)
    private fun assertContains(all: List<String>, x: String) = assertTrue(x in all, "$x: $all")
    private fun part(b: ByteArray, name: String) = ZipInputStream(b.inputStream()).use { z -> generateSequence { z.nextEntry }.first { it.name == name }; z.readBytes().decodeToString() }.also { javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it.byteInputStream()) }
    private fun words(b: ByteArray) = Regex("<w:t [^>]*>([^<]*)").findAll(part(b, "word/document.xml")).map { it.groupValues[1] }.toList()

    @Test fun `글자를 가려 푼다`() {
        val s = "소방 안전\n둘째 줄"
        assertEquals(s, TextPaper.decode(s.toByteArray())); assertEquals(s, TextPaper.decode(byteArrayOf(-17, -69, -65) + s.toByteArray())); assertEquals(s, TextPaper.decode(s.replace("\n", "\r\n").toByteArray(charset("MS949"))))
        assertEquals(s, TextPaper.decode(byteArrayOf(-1, -2) + s.toByteArray(Charsets.UTF_16LE))); assertEquals("", TextPaper.decode(ByteArray(0)))
        assertNull(TextPaper.decode(byteArrayOf(1, 2, 0, 5))); assertNull(TextPaper.decode(byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10, 0, 0)))
    }
    @Test fun `txt는 줄과 빈칸을 그대로 둔다`() {
        val d = TextPaper.txt("첫 줄\n\n  들여 쓴 <글> & 끝\t탭\n"); assertEquals(listOf("첫 줄", "  들여 쓴 &lt;글&gt; &amp; 끝", "탭"), words(d)); assertEquals(3, Regex("<w:p>").findAll(part(d, "word/document.xml")).count())
    }
    @Test fun `md의 꾸밈을 살린다`() {
        val d = TextPaper.md("# 제목\n글 **굵게 *함께*** 그리고 `코드` [이름](https://a.b)\n이어진 줄\n\n- 하나\n  - 안쪽\n1. 첫째\n- [x] 한 일\n\n| 가 | 나 |\n|---|--:|\n| 1 | 2 |\n\n> 인용\n\n```\n**그대로**\n```\n---\nsnake_case_name 2 * 3 * 4"); val x = part(d, "word/document.xml"); val w = words(d)
        assertContains(x, "Heading1"); assertContains(x, "<w:tbl>"); assertContains(x, "<w:jc w:val=\"right\"/>")
        for (t in listOf("제목", "굵게 ", "함께", "코드", "이름", "이어진 줄", "•", "하나", "-", "안쪽", "1.", "첫째", "☑", "한 일", "가", "2", "인용", "**그대로**", "snake_case_name 2 * 3 * 4")) assertContains(w, t)
        assertFalse(w.any { "https" in it || "```" in it || it.startsWith("#") })
    }
    @Test fun `csv는 따옴표를 지키고 숫자를 적힌 대로 둔다`() {
        assertEquals(listOf(listOf("이름", "전화"), listOf("가, 나", "010"), listOf("줄\n바꿈", "\"큰\"")), TextPaper.split("이름,전화\n\"가, 나\",010\n\n\"줄\n바꿈\",\"\"\"큰\"\"\"\n")); assertEquals(listOf(listOf("a", "b,c")), TextPaper.split("a\tb,c"))
        val x = part(TextPaper.csv("이름,전화\n가,010"), "xl/worksheets/sheet1.xml"); assertContains(x, ">010<"); assertContains(x, "r=\"B2\" s=\"3\""); part(TextPaper.csv(""), "xl/styles.xml"); part(TextPaper.csv(""), "xl/worksheets/sheet1.xml")
        assertContains(part(TextPaper.csv((0..27).joinToString(",")), "xl/worksheets/sheet1.xml"), "r=\"AB1\"")
    }
    /** 컴퓨터에서 실제로 그려 볼 때 쓴다 */
    @Test fun `견본을 남긴다`() { val to = File(System.getenv("ITDA_PAPERS") ?: return); fun put(n: String, b: ByteArray) = File(to, n).writeBytes(b)
        for (f in to.listFiles()!!) { val t = TextPaper.decode(f.readBytes()) ?: continue; when (f.extension) { "txt" -> put("${f.name}.docx", TextPaper.txt(t)); "md" -> put("${f.name}.docx", TextPaper.md(t)); "csv" -> put("${f.name}.xlsx", TextPaper.csv(t)) } } }
}
