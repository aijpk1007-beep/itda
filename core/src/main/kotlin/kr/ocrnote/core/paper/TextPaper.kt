package kr.ocrnote.core.paper

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** txt, md, csv를 워드와 엑셀 모양으로 꾸민다. PDF로 그리는 일은 워드, 엑셀과 같은 부품이 맡는다 */
object TextPaper {
    /** 글자를 푼다. 요즘 파일(UTF-8, UTF-16)과 옛 메모장의 한글(CP949)을 가린다. 글이 아니면 null */
    fun decode(b: ByteArray): String? {
        fun at(i: Int) = if (i < b.size) b[i].toInt() and 255 else -1
        val text = when {
            at(0) == 0xEF && at(1) == 0xBB && at(2) == 0xBF -> strict(b, 3, Charsets.UTF_8)
            at(0) == 0xFF && at(1) == 0xFE -> strict(b, 2, Charsets.UTF_16LE)
            at(0) == 0xFE && at(1) == 0xFF -> strict(b, 2, Charsets.UTF_16BE)
            else -> strict(b, 0, Charsets.UTF_8) ?: strict(b, 0, KOREAN)
        } ?: return null
        if (text.any { it < ' ' && it !in "\n\r\t\u000c" }) return null
        return text.replace("\r\n", "\n").replace('\r', '\n').replace("\u000c", "\n")
    }
    private val KOREAN: Charset = listOf("x-windows-949", "windows-949", "MS949", "EUC-KR").firstNotNullOf { runCatching { Charset.forName(it) }.getOrNull() }
    private fun strict(b: ByteArray, from: Int, c: Charset) = runCatching { c.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(b, from, b.size - from)).toString() }.getOrNull()

    /** 줄과 빈칸을 그대로 둔다 */
    fun txt(text: String) = word(text.trimEnd('\n').split('\n').joinToString("") { line(run(it), gap = 0) })

    /** 제목, 목록, 표, 인용, 코드와 굵은 글씨 같은 꾸밈을 살린다 */
    fun md(text: String): ByteArray {
        val rows = text.split('\n'); val out = StringBuilder(); var i = 0; val para = mutableListOf<String>()
        fun flush() { if (para.isEmpty()) return; out.append(line(rich(para.joinToString("\n") { it.trimStart() }))); para.clear() }
        while (i < rows.size) {
            val raw = rows[i]; val t = raw.trim()
            val fence = FENCE.find(t)
            val head = HEAD.matchEntire(t); val item = ITEM.matchEntire(raw)
            when {
                fence != null -> { flush(); val end = fence.value; i++; while (i < rows.size && !rows[i].trim().startsWith(end)) { out.append(line(run(rows[i].ifEmpty { " " }, "<w:sz w:val=\"19\"/>"), gap = 0, left = 160, box = "F1F1EE")); i++ }; out.append(line("", gap = 60)) }
                t.isEmpty() -> flush()
                head != null -> { flush(); val n = head.groupValues[1].length; out.append("<w:p><w:pPr><w:pStyle w:val=\"Heading$n\"/></w:pPr>${rich(head.groupValues[2])}</w:p>") }
                RULE.matches(t) -> { flush(); out.append("<w:p><w:pPr><w:pBdr><w:bottom w:val=\"single\" w:sz=\"6\" w:space=\"1\" w:color=\"BBBBBB\"/></w:pBdr><w:spacing w:after=\"160\"/></w:pPr></w:p>") }
                t.startsWith("|") && i + 1 < rows.size && SPLIT.matches(rows[i + 1].trim()) -> {
                    flush(); val sides = cells(rows[i + 1]).map { val l = it.startsWith(':'); val r = it.endsWith(':'); if (l && r) "center" else if (r) "right" else "left" }
                    val table = mutableListOf(cells(t)); i += 2; while (i < rows.size && rows[i].trim().startsWith("|")) { table += cells(rows[i]); i++ }; i--; out.append(grid(table, sides))
                }
                t.startsWith(">") -> { flush(); out.append(line(rich(t.trimStart('>', ' ')).ifEmpty { "" }, gap = 60, left = 300, bar = true)) }
                item != null -> {
                    flush(); val depth = item.groupValues[1].replace("\t", "    ").length / 2; val mark = item.groupValues[2]; var body = item.groupValues[3]
                    // 이어지는 줄은 같은 항목이다
                    while (i + 1 < rows.size && rows[i + 1].isNotBlank() && rows[i + 1].startsWith("  ") && ITEM.matchEntire(rows[i + 1]) == null && FENCE.find(rows[i + 1].trim()) == null) body += "\n" + rows[++i].trim()
                    val sign = when { body.startsWith("[ ] ") -> { body = body.drop(4); "☐" }; body.startsWith("[x] ", true) -> { body = body.drop(4); "☑" }; mark[0].isDigit() -> mark; depth % 2 == 1 -> "-"; else -> "•" }
                    out.append(line(run(sign) + "<w:r><w:tab/></w:r>" + rich(body), gap = 40, left = 360 * (depth.coerceAtMost(8) + 1), hang = 360))
                }
                else -> para += raw
            }
            i++
        }
        flush(); return word(out.toString())
    }

    /** 첫 줄을 제목으로 보고 칸 너비를 글에 맞춘다. 넓은 표는 종이를 눕히고 한 쪽 폭에 넣는다. 숫자도 적힌 그대로 둔다(010 앞의 0) */
    fun csv(text: String): ByteArray {
        val rows = split(text); val n = rows.maxOfOrNull { it.size } ?: 1
        val wide = IntArray(n) { c -> (rows.maxOfOrNull { r -> (r.getOrNull(c) ?: "").split('\n').maxOf(::span) } ?: 0).coerceIn(5, 44) * 6 / 5 + 2 }
        val sheet = StringBuilder("$XML<worksheet xmlns=\"$SHEET\"><sheetPr><pageSetUpPr fitToPage=\"1\"/></sheetPr><cols>")
        wide.forEachIndexed { c, w -> sheet.append("<col min=\"${c + 1}\" max=\"${c + 1}\" width=\"$w\" customWidth=\"1\"/>") }
        sheet.append("</cols><sheetData>")
        rows.forEachIndexed { y, r -> sheet.append("<row r=\"${y + 1}\">"); for (c in 0 until n) { val v = r.getOrNull(c) ?: ""; val s = if (y == 0) 1 else if (NUMBER.matches(v.trim())) 3 else 2; sheet.append("<c r=\"${name(c)}${y + 1}\" s=\"$s\" t=\"inlineStr\"><is><t xml:space=\"preserve\">${v.xml()}</t></is></c>") }; sheet.append("</row>") }
        sheet.append("</sheetData><pageMargins left=\"0.4\" right=\"0.4\" top=\"0.5\" bottom=\"0.5\" header=\"0.3\" footer=\"0.3\"/><pageSetup paperSize=\"9\" orientation=\"${if (wide.sum() > 95) "landscape" else "portrait"}\" fitToWidth=\"1\" fitToHeight=\"0\"/></worksheet>")
        val edge = listOf("left", "right", "top", "bottom").joinToString("") { "<$it style=\"thin\"><color rgb=\"FFBBBBBB\"/></$it>" }
        fun xf(font: Int, fill: Int, side: String) = "<xf numFmtId=\"49\" fontId=\"$font\" fillId=\"$fill\" borderId=\"1\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"$side\" vertical=\"center\" wrapText=\"1\"/></xf>"
        return pack("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml", "xl/workbook.xml", listOf("xl/worksheets/sheet1.xml" to "application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml", "xl/styles.xml" to "application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"), mapOf(
            "xl/workbook.xml" to "$XML<workbook xmlns=\"$SHEET\" xmlns:r=\"$REL\"><sheets><sheet name=\"표\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>",
            "xl/_rels/workbook.xml.rels" to "$XML<Relationships xmlns=\"$PACK\"><Relationship Id=\"rId1\" Type=\"$REL/worksheet\" Target=\"worksheets/sheet1.xml\"/><Relationship Id=\"rId2\" Type=\"$REL/styles\" Target=\"styles.xml\"/></Relationships>",
            "xl/worksheets/sheet1.xml" to sheet.toString(),
            "xl/styles.xml" to "$XML<styleSheet xmlns=\"$SHEET\"><fonts count=\"2\"><font><sz val=\"10\"/><name val=\"$FONT\"/></font><font><b/><sz val=\"10\"/><name val=\"$FONT\"/></font></fonts><fills count=\"3\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill><fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFEFEFEA\"/></patternFill></fill></fills><borders count=\"2\"><border><left/><right/><top/><bottom/><diagonal/></border><border>$edge<diagonal/></border></borders><cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs><cellXfs count=\"4\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/>${xf(1, 2, "center")}${xf(0, 0, "left")}${xf(0, 0, "right")}</cellXfs></styleSheet>"))
    }

    /** 따옴표 안의 쉼표와 줄바꿈을 지킨다. 쉼표, 탭, 쌍반점 가운데 첫 줄에 많은 것으로 나눈다 */
    fun split(text: String): List<List<String>> {
        val first = text.lineSequence().firstOrNull { it.isNotBlank() } ?: ""; val by = charArrayOf('\t', ',', ';').maxBy { c -> first.count { it == c } }
        val rows = mutableListOf<List<String>>(); var row = mutableListOf<String>(); val cell = StringBuilder(); var quoted = false; var i = 0
        fun cut() { row += cell.toString(); cell.clear() }
        fun next() { cut(); if (row.size > 1 || row[0].isNotBlank()) rows += row; row = mutableListOf() }
        while (i < text.length) { val c = text[i]
            when { quoted && c == '"' && text.getOrNull(i + 1) == '"' -> { cell.append('"'); i++ }; quoted && c == '"' -> quoted = false; quoted -> cell.append(c); c == '"' && cell.isBlank() -> { cell.clear(); quoted = true }; c == by -> cut(); c == '\n' -> next(); else -> cell.append(c) }
            i++ }
        if (cell.isNotEmpty() || row.isNotEmpty()) next()
        return rows
    }

    private const val FONT = "NanumGothic"
    private const val XML = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
    private const val WORD = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
    private const val SHEET = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
    private const val REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private const val PACK = "http://schemas.openxmlformats.org/package/2006/relationships"
    private val FENCE = Regex("^(```+|~~~+)")
    private val HEAD = Regex("(#{1,6})\\s+(.*?)\\s*#*")
    private val RULE = Regex("([-*_])(\\s*\\1){2,}")
    private val SPLIT = Regex("\\|?\\s*:?-+:?\\s*(\\|\\s*:?-+:?\\s*)*\\|?")
    private val ITEM = Regex("(\\s*)([-*+]|\\d{1,9}[.)])\\s+(.*)")
    private val NUMBER = Regex("[-+]?[\\d,]+(\\.\\d+)?%?")
    private val INLINE = Regex("\\\\([\\\\`*_{}\\[\\]()#+.!|~>-])|`([^`\n]+)`|!\\[([^\\]]*)]\\([^)]*\\)|\\[([^\\]]+)]\\(([^)\\s]*)[^)]*\\)|\\*\\*(.+?)\\*\\*(?!\\*)|__(.+?)__|~~(.+?)~~|\\*([^*\\s](?:[^*]*[^*\\s])?)\\*|(?<![\\p{L}\\d_])_([^_\\s](?:[^_]*[^_\\s])?)_(?![\\p{L}\\d_])|<br\\s*/?>|\n")

    private fun span(s: String) = s.sumOf { c -> if (c.code >= 0x1100) 2L else 1L }.coerceAtMost(999).toInt()
    private fun name(c: Int): String { var n = c; val s = StringBuilder(); do { s.insert(0, 'A' + n % 26); n = n / 26 - 1 } while (n >= 0); return s.toString() }
    private fun cells(t: String) = t.trim().removePrefix("|").removeSuffix("|").split(Regex("(?<!\\\\)\\|")).map { it.trim().replace("\\|", "|") }
    private fun String.xml() = buildString { for (c in this@xml) when { c == '&' -> append("&amp;"); c == '<' -> append("&lt;"); c == '>' -> append("&gt;"); c == '"' -> append("&quot;"); c < ' ' && c != '\n' && c != '\t' || c == '\uFFFE' || c == '\uFFFF' -> Unit; else -> append(c) } }

    private fun run(s: String, look: String = "") = s.split('\t').joinToString("<w:r><w:tab/></w:r>") { if (it.isEmpty()) "" else "<w:r><w:rPr>$look</w:rPr><w:t xml:space=\"preserve\">${it.xml()}</w:t></w:r>" }
    /** 굵게, 기울임, 취소선, 코드, 이음줄. 안에 든 꾸밈도 살린다 */
    private fun rich(s: String, look: String = ""): String {
        val out = StringBuilder(); var from = 0
        for (m in INLINE.findAll(s)) {
            out.append(run(s.substring(from, m.range.first), look)); from = m.range.last + 1; val g = m.groupValues
            out.append(when { g[1].isNotEmpty() -> run(g[1], look); g[2].isNotEmpty() -> run(g[2], "$look<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"EEEEEA\"/>"); m.value.startsWith("![") -> run("[그림" + (if (g[3].isBlank()) "" else ": ${g[3]}") + "]", "$look<w:color w:val=\"888888\"/>")
                g[4].isNotEmpty() -> rich(g[4], "$look<w:color w:val=\"2B5C8A\"/><w:u w:val=\"single\"/>"); g[6].isNotEmpty() || g[7].isNotEmpty() -> rich(g[6] + g[7], "$look<w:b/>"); g[8].isNotEmpty() -> rich(g[8], "$look<w:strike/>"); g[9].isNotEmpty() || g[10].isNotEmpty() -> rich(g[9] + g[10], "$look<w:i/>")
                else -> "<w:r><w:br/></w:r>" })
        }
        return out.append(run(s.substring(from), look)).toString()
    }
    private fun line(runs: String, gap: Int = 120, left: Int = 0, hang: Int = 0, box: String? = null, bar: Boolean = false) = "<w:p><w:pPr>" + (if (bar) "<w:pBdr><w:left w:val=\"single\" w:sz=\"18\" w:space=\"8\" w:color=\"CCCCCC\"/></w:pBdr>" else "") + (if (box != null) "<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"$box\"/>" else "") +
        (if (hang > 0) "<w:tabs><w:tab w:val=\"left\" w:pos=\"$left\"/></w:tabs>" else "") + "<w:spacing w:before=\"0\" w:after=\"$gap\" w:line=\"300\" w:lineRule=\"auto\"/>" + (if (left > 0) "<w:ind w:left=\"$left\"${if (hang > 0) " w:hanging=\"$hang\"" else ""}/>" else "") + "</w:pPr>$runs</w:p>"
    private fun grid(rows: List<List<String>>, sides: List<String>): String {
        val n = rows.maxOf { it.size }; val full = 9600; val want = List(n) { c -> rows.maxOf { span(it.getOrNull(c) ?: "") }.coerceIn(4, 40) }; val w = want.map { full * it / want.sum() }
        val edge = listOf("top", "left", "bottom", "right", "insideH", "insideV").joinToString("") { "<w:$it w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"BBBBBB\"/>" }
        return "<w:tbl><w:tblPr><w:tblW w:w=\"$full\" w:type=\"dxa\"/><w:tblBorders>$edge</w:tblBorders><w:tblLayout w:type=\"fixed\"/><w:tblCellMar><w:left w:w=\"90\" w:type=\"dxa\"/><w:right w:w=\"90\" w:type=\"dxa\"/></w:tblCellMar></w:tblPr><w:tblGrid>${w.joinToString("") { "<w:gridCol w:w=\"$it\"/>" }}</w:tblGrid>" + rows.withIndex().joinToString("") { (y, r) ->
            "<w:tr>" + (0 until n).joinToString("") { c -> "<w:tc><w:tcPr><w:tcW w:w=\"${w[c]}\" w:type=\"dxa\"/>${if (y == 0) "<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"EFEFEA\"/>" else ""}</w:tcPr><w:p><w:pPr><w:spacing w:before=\"40\" w:after=\"40\"/><w:jc w:val=\"${sides.getOrElse(c) { "left" }}\"/></w:pPr>${rich(r.getOrNull(c) ?: "", if (y == 0) "<w:b/>" else "")}</w:p></w:tc>" } + "</w:tr>" } + "</w:tbl>" + line("", gap = 60)
    }

    private fun word(body: String): ByteArray {
        val heads = listOf(36, 30, 26, 24, 22, 22).withIndex().joinToString("") { (i, z) -> "<w:style w:type=\"paragraph\" w:styleId=\"Heading${i + 1}\"><w:name w:val=\"heading ${i + 1}\"/><w:basedOn w:val=\"Normal\"/><w:pPr><w:keepNext/><w:spacing w:before=\"${if (i < 2) 320 else 220}\" w:after=\"120\"/><w:outlineLvl w:val=\"$i\"/></w:pPr><w:rPr><w:b/><w:sz w:val=\"$z\"/></w:rPr></w:style>" }
        return pack("application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml", "word/document.xml", listOf("word/styles.xml" to "application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"), mapOf(
            "word/document.xml" to "$XML<w:document xmlns:w=\"$WORD\"><w:body>$body<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/><w:pgMar w:top=\"1134\" w:right=\"1134\" w:bottom=\"1134\" w:left=\"1134\" w:header=\"567\" w:footer=\"567\" w:gutter=\"0\"/></w:sectPr></w:body></w:document>",
            "word/_rels/document.xml.rels" to "$XML<Relationships xmlns=\"$PACK\"><Relationship Id=\"rId1\" Type=\"$REL/styles\" Target=\"styles.xml\"/></Relationships>",
            "word/styles.xml" to "$XML<w:styles xmlns:w=\"$WORD\"><w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii=\"$FONT\" w:hAnsi=\"$FONT\" w:eastAsia=\"$FONT\" w:cs=\"$FONT\"/><w:sz w:val=\"21\"/></w:rPr></w:rPrDefault></w:docDefaults><w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\"><w:name w:val=\"Normal\"/></w:style>$heads</w:styles>"))
    }

    private fun pack(kind: String, main: String, others: List<Pair<String, String>>, files: Map<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            fun put(name: String, text: String) { z.putNextEntry(ZipEntry(name)); z.write(text.toByteArray()); z.closeEntry() }
            put("[Content_Types].xml", "$XML<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/>" + (others + (main to kind)).joinToString("") { (f, t) -> "<Override PartName=\"/$f\" ContentType=\"$t\"/>" } + "</Types>")
            put("_rels/.rels", "$XML<Relationships xmlns=\"$PACK\"><Relationship Id=\"rId1\" Type=\"$REL/officeDocument\" Target=\"$main\"/></Relationships>")
            files.forEach { (f, t) -> put(f, t) }
        }
        return out.toByteArray()
    }
}
