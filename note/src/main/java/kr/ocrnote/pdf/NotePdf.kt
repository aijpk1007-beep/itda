package kr.ocrnote.pdf

import android.content.Context
import kr.ocrnote.Lead
import kr.ocrnote.outlines
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.*
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.util.Matrix
import kr.ocrnote.core.note.*
import kr.ocrnote.data.*
import kr.ocrnote.ui.PaperColors
import java.io.File
import java.io.OutputStream
import kotlin.math.hypot

internal data class PdfOptions(val hidden: Boolean = false, val paper: Boolean = true, val tape: Boolean = true)

internal fun writeNotePdf(context: Context, sheets: List<Sheet>, options: PdfOptions,
    image: (String) -> File, output: OutputStream, checkpoint: (Int) -> Unit = {}) {
    require(sheets.isNotEmpty())
    PDFBoxResourceLoader.init(context.applicationContext)
    PDDocument(MemoryUsageSetting.setupMixed(12L * 1024 * 1024).setTempDir(context.cacheDir)).use { pdf ->
        val fonts = mutableMapOf<Face, PDType0Font>()
        fun font(face: Face) = fonts.getOrPut(face) {
            context.assets.open(face.asset).use { PDType0Font.load(pdf, it) }
        }
        val alpha = PDExtendedGraphicsState().apply {
            nonStrokingAlphaConstant = 105 / 255f
            strokingAlphaConstant = 105 / 255f
        }
        val states = mutableMapOf<Float, PDExtendedGraphicsState>()
        fun tint(value: Float) = states.getOrPut(value) { PDExtendedGraphicsState().apply { nonStrokingAlphaConstant = value } }
        val importer = com.tom_roush.pdfbox.multipdf.LayerUtility(pdf)
        var source: PDDocument? = null
        var last: String? = null
        try {
            for ((index, sheet) in sheets.withIndex()) {
                checkpoint(index)
                val page = sheet.page
                val target = PDPage(PDRectangle(page.width, page.height))
                pdf.addPage(target)
                PDPageContentStream(pdf, target).use { stream ->
                    with(stream) {
                        page.pdfId?.let { id ->
                            if (id != last) {
                                source?.close()
                                source = context.openBookPdf(pdfFile(context.filesDir, id))
                                last = id
                            }
                            saveGraphicsState()
                            transform(Matrix(1f, 0f, 0f, 1f, 0f, page.bottomMargin))
                            background(checkNotNull(source), checkNotNull(page.pdfPage), importer)
                            restoreGraphicsState()
                        }
                        // Match the editor's top-left origin. Flip text and pictures back locally.
                        transform(Matrix(1f, 0f, 0f, -1f, 0f, page.height))
                        setLineCapStyle(1)
                        setLineJoinStyle(1)
                        if (options.paper) ruling(page) { font(Face.GOTHIC) }
                        marks(sheet)
                        fun draw(stroke: Stroke) {
                            checkpoint(index)
                            ink(stroke, alpha, ::tint) { checkpoint(index) }
                        }
                        for (layer in sheet.layers) {
                            if (!layer.visible && !options.hidden) continue
                            for (group in sheet.drawGroups(layer.id)) {
                                group.markers.forEach(::draw)
                                var cursor = 0
                                for (item in group.texts) {
                                    while (cursor < group.pens.size && group.pens[cursor].z < item.z) draw(group.pens[cursor++])
                                    if (item.text.isNotEmpty() || item.formatting != null) textBox(item, ::font)
                                }
                                while (cursor < group.pens.size) draw(group.pens[cursor++])
                                group.picture?.let {
                                    checkpoint(index)
                                    if (it.type == BlockType.TABLE) table(it, context, ::font, ::tint) else picture(pdf, it, image(checkNotNull(it.imagePath)))
                                }
                            }
                        }
                        if (options.tape) sheet.tapes(options.hidden).forEach(::draw)
                    }
                }
            }
        } finally { source?.close() }
        checkpoint(sheets.size)
        // PDFBox serializes embedded images after the last page is drawn.
        // Keep cancellation responsive while copying those bytes to SAF or print.
        val checked = object : OutputStream() {
            override fun write(b: Int) = output.write(b)
            override fun write(bytes: ByteArray, off: Int, len: Int) {
                checkpoint(sheets.size)
                output.write(bytes, off, len)
            }
            override fun flush() = output.flush()
        }
        pdf.save(checked.buffered(64 * 1024))
    }
}

/** 교재에 남긴 형광펜과 밑줄. 메모의 글은 종이에 넣지 않고 쪽지 자리만 남긴다 */
private fun PDPageContentStream.marks(sheet: Sheet) {
    if (sheet.marks.isEmpty()) return
    val u = sheet.page.unit
    saveGraphicsState()
    val blend = PDExtendedGraphicsState().apply { setBlendMode(com.tom_roush.pdfbox.pdmodel.graphics.blend.BlendMode.DARKEN) }
    for (m in sheet.marks) {
        for (b in m.boxes) when (m.style) {
            MarkStyle.FILL -> { saveGraphicsState(); setGraphicsStateParameters(blend); color(kr.ocrnote.data.Tint.fill(m.tint)); addRect(b.x - u, b.y, b.w + 2 * u, b.h); fill(); restoreGraphicsState() }
            MarkStyle.LINE -> { color(kr.ocrnote.data.Tint.line(m.tint)); setLineWidth(2 * u); moveTo(b.x, b.y + b.h + u); lineTo(b.x + b.w, b.y + b.h + u); stroke() }
            MarkStyle.BOX -> { color(MARK_BOX); setLineWidth(1.6f * u); addRect(b.x, b.y, b.w, b.h); stroke() }
        }
        if (m.memo.isNotEmpty() && m.boxes.isNotEmpty()) m.memoSpot(sheet.page).let { color(0xffffe27a.toInt()); addRect(it.left, it.top, it.width(), it.height()); fill() }
    }
    restoreGraphicsState()
}

private fun PDPageContentStream.color(argb: Int) {
    val r = Color.red(argb) / 255f
    val g = Color.green(argb) / 255f
    val b = Color.blue(argb) / 255f
    setStrokingColor(r, g, b)
    setNonStrokingColor(r, g, b)
}

private fun PDPageContentStream.setRuling(page: Page, spec: PageSpec, font: () -> PDType0Font) {
    val face = font()
    PaperSets.draw(spec, page.width, page.height, PaperSets.Pen(
        line = { x, y, r, b, width, argb ->
            color(argb)
            setLineWidth(width)
            moveTo(x, y)
            lineTo(r, b)
            stroke()
        },
        fill = { x, y, w, h, argb ->
            color(argb)
            addRect(x, y, w, h)
            fill()
        },
        text = { text, x, y, size, argb, align ->
            val width = runCatching { face.getStringWidth(text) / 1000f * size }.getOrDefault(0f)
            color(argb)
            beginText()
            setFont(face, size)
            setTextMatrix(Matrix(1f, 0f, 0f, -1f, x - width * (align and 3) / 2, y))
            runCatching { showText(text) }
            endText()
        }))
}

private fun PDPageContentStream.ruling(page: Page, font: () -> PDType0Font) {
    if (page.pdfId == null && page.paperColor != -1) {
        color(page.paperColor)
        addRect(0f, 0f, page.width, page.height)
        fill()
    }
    if (page.paper == Paper.BLANK) return
    page.spec?.takeIf { page.paper == Paper.SET }?.let { return setRuling(page, it, font) }
    color(if (page.paperColor == Color.BLACK) Color.GRAY else PaperColors.rule.toArgb())
    setLineWidth(when (page.paper) { Paper.DOT -> 2.8f; Paper.BOLD -> 1.8f; else -> .6f })
    page.paper.draw(page.width, page.height, kr.ocrnote.core.note.gapOf(page.paperData) ?: kr.ocrnote.core.note.LINE) { x, y, right, bottom ->
        moveTo(x, y)
        lineTo(right, bottom)
    }
    stroke()
}

private fun PDPageContentStream.ink(line: Stroke, alpha: PDExtendedGraphicsState,
    tint: (Float) -> PDExtendedGraphicsState, check: () -> Unit) {
    if (line.points.samples.isEmpty()) return
    saveGraphicsState()
    line.points.interior(line.color)?.let { (polygon, argb) ->
        saveGraphicsState()
        color(argb)
        if (Color.alpha(argb) != 255) setGraphicsStateParameters(PDExtendedGraphicsState().apply {
            nonStrokingAlphaConstant = Color.alpha(argb) / 255f
        })
        polygon.forEachIndexed { i, p -> if (i == 0) moveTo(p.x,p.y) else lineTo(p.x,p.y) }
        closePath()
        fill()
        restoreGraphicsState()
    }
    color(if (line.flatMark) kr.ocrnote.data.flatColor(line.color) else line.color)
    val marker = line.tool == InkTool.HIGHLIGHTER || line.points.nib == Nib.HIGHLIGHT
    if (line.flatMark) setGraphicsStateParameters(PDExtendedGraphicsState().apply { blendMode = com.tom_roush.pdfbox.pdmodel.graphics.blend.BlendMode.DARKEN })
    else if (marker) setGraphicsStateParameters(if (kr.ocrnote.markerAlpha(line.color) == kr.ocrnote.HIGHLIGHT_ALPHA) alpha else PDExtendedGraphicsState().apply { (kr.ocrnote.markerAlpha(line.color) / 255f).let { nonStrokingAlphaConstant = it; strokingAlphaConstant = it } })
    val sensitivity = line.points.sensitivity
    val paths by lazy { line.points.paths(line.width) }
    val samples = line.points.samples
    if (line.tool != InkTool.TAPE && line.points.nib == Nib.HIGHLIGHT) {
        setLineWidth(line.width); setLineCapStyle(1); setLineJoinStyle(1)
        for (list in line.points.markerLines(line.width)) { check(); var x = 0f; var y = 0f
            list.flow(line.points.figure != null, { a, b -> moveTo(a, b); x = a; y = b }, { a, b -> lineTo(a, b); x = a; y = b },
                { cx, cy, a, b -> curveTo(x + (cx - x) * 2 / 3, y + (cy - y) * 2 / 3, a + (cx - a) * 2 / 3, b + (cy - b) * 2 / 3, a, b); x = a; y = b }) }
        stroke()
    } else if (line.tool != InkTool.TAPE && line.points.nib != null) {
        val nib = line.points.nib!!
        var vertex = 0
        var drawn = false
        fun trace(tone: Int) = line.outlines({ x, y -> drawn = true; moveTo(x, y) }, { x, y ->
            if (vertex++ % 256 == 0) check()
            lineTo(x, y)
        }, ::closePath, tone)
        // PDF에는 연필 결을 넣지 않고 진하기 겹만 옮긴다.
        if (nib == Nib.PENCIL) for (tone in Lead.layers.indices) {
            drawn = false
            setGraphicsStateParameters(tint(Lead.flat(tone)))
            trace(tone)
            if (drawn) fill()
        } else {
            if (nib.alpha != 255) setGraphicsStateParameters(tint(nib.alpha / 255f))
            trace(0)
            fill()
        }
    } else if (line.tool == InkTool.TAPE) {
        val turn = line.points.tapeTurn(); val o = line.points.tapeCentre()
        fun trace(flat: List<InkPoint>) { val shape = flat.map { it.around(o, turn) }; shape.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }; closePath() }
        val torn = line.points.tornTape(line.width)
        trace(torn)
        fill()
        trace(torn)
        clip()
        for (layer in line.points.cover.inks(line.points.tapeBox(line.width))) {
            if (layer.shapes.isEmpty()) continue
            color(if (layer.dark) kr.ocrnote.ui.note.tapeDark(line.color) else Color.WHITE)
            setGraphicsStateParameters(PDExtendedGraphicsState().apply { nonStrokingAlphaConstant = layer.alpha })
            for (shape in layer.shapes) { check(); trace(shape) }
            fill()
        }
    } else if ((line.points.band && line.points.style == LineStyle.SOLID)) {
        val outline = line.points.bandOutline(line.width)
        outline.forEachIndexed { i, p ->
            if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
        }
        closePath()
        fill()
    } else if (sensitivity == 0 || samples.all { it.pressure == samples.first().pressure }) {
        setLineWidth(pressureWidth(line.width, samples.first().pressure, sensitivity))
        for (pts in paths) {
            moveTo(pts.first().x, pts.first().y)
            for ((i, p) in pts.withIndex()) {
                if (i % 256 == 0) check()
                lineTo(p.x, p.y)
            }
        }
        stroke()
    } else {
        // Use one nonzero fill so overlapping round caps don't darken a marker.
        for (pts in paths) for (i in pts.indices) {
            if (i % 256 == 0) check()
            val a = pts[maxOf(0, i - 1)]
            val b = pts[i]
            val r = segmentWidth(line.width, sensitivity, a, b) / 2
            val len = hypot(b.x - a.x, b.y - a.y)
            val x = if (len == 0f) r else (b.x - a.x) * r / len
            val y = if (len == 0f) 0f else (b.y - a.y) * r / len
            moveTo(a.x + y, a.y - x)
            lineTo(b.x + y, b.y - x)
            cap(b, x, y)
            lineTo(a.x - y, a.y + x)
            cap(a, -x, -y)
            closePath()
        }
        fill()
    }
    restoreGraphicsState()
}

private fun PDPageContentStream.cap(p: InkPoint, x: Float, y: Float) {
    val k = .55228475f
    curveTo(p.x + y + k*x, p.y - x + k*y, p.x + x + k*y, p.y + y - k*x, p.x + x, p.y + y)
    curveTo(p.x + x - k*y, p.y + y + k*x, p.x - y + k*x, p.y + x + k*y, p.x - y, p.y + x)
}

private class TextPart(val style: Letter, val font: PDType0Font) {
    val text = StringBuilder()
    var width = 0f
}

private fun PDPageContentStream.textBox(e: Element, font: (Face) -> PDType0Font) {
    val format = Formatting.read(e.formatting, e.text.length)
    saveGraphicsState()
    format.fill?.let {
        color(it)
        addRect(e.x, e.y, e.w, e.h)
        fill()
    }
    format.border?.let {
        color(it)
        setLineWidth(1f)
        addRect(e.x, e.y, e.w, e.h)
        stroke()
    }
    var top = e.y
    format.paragraphs(e.text) { start, end, paragraph, height ->
        val line = mutableListOf<TextPart>()
        var width = 0f
        val step = height * e.textScale
        val indent = paragraph.indent * INDENT * e.textScale
        fun flush() {
            var x = e.x + indent + (e.w - indent - width) * paragraph.align / 2
            val baseline = top + step / 2 + (line.maxOfOrNull { it.style.size } ?: 20) * .35f * e.textScale
            for (part in line) {
                part.style.highlight?.let {
                    color(it)
                    addRect(x, top, part.width, step)
                    fill()
                }
                x += part.width
            }
            x -= width
            for (part in line) {
                val style = part.style
                val size = style.size * e.textScale
                color(style.ink ?: PaperColors.ink.toArgb())
                setLineWidth(size * .035f)
                beginText()
                setFont(part.font, size)
                setRenderingMode(if (style.bold) RenderingMode.FILL_STROKE else RenderingMode.FILL)
                setTextMatrix(Matrix(1f, 0f, if (style.italic) .2f else 0f, -1f, x, baseline))
                showText(part.text.toString())
                endText()
                fun rule(y: Float) {
                    moveTo(x, y)
                    lineTo(x + part.width, y)
                    stroke()
                }
                if (style.underline) rule(baseline + size * .12f)
                if (style.strike) rule(baseline - size * .32f)
                x += part.width
            }
            line.clear()
            width = 0f
            top += step
        }
        var i = start
        while (i < end) {
            val style = format.at(i)
            val cp = e.text.codePointAt(i)
            i += Character.charCount(cp)
            if (cp == 10 || cp == 13) continue
            var face = font(style.face)
            var glyph = if (cp == 9) "    " else String(Character.toChars(cp))
            val units = try {
                face.getStringWidth(glyph)
            } catch (_: IllegalArgumentException) {
                face = font(Face.GOTHIC)
                try { face.getStringWidth(glyph) } catch (_: IllegalArgumentException) {
                    glyph = "□"
                    face.getStringWidth(glyph)
                }
            }
            val advance = units * style.size * e.textScale / 1000
            if (width + advance > e.w - indent + .001f && line.isNotEmpty()) flush()
            val part = line.lastOrNull()?.takeIf { it.style == style && it.font == face }
                ?: TextPart(style, face).also { line.add(it) }
            part.text.append(glyph)
            part.width += advance
            width += advance
        }
        flush()
    }
    restoreGraphicsState()
}

private fun PDPageContentStream.table(e: Element, context: Context, font: (Face) -> PDType0Font, tint: (Float) -> PDExtendedGraphicsState) {
    val g = e.table ?: return; val face = font(Face.GOTHIC)
    fun known(s: String) = buildString { var i = 0; while (i < s.length) { val n = Character.charCount(s.codePointAt(i)); val c = s.substring(i, i + n); i += n; append(if (runCatching { face.getStringWidth(c) }.isSuccess) c else "□") } }
    e.drawTable(g, CellType(context, e.textScale), PaperColors.ink.toArgb(), object : TablePen {
        override fun fill(x: Float, y: Float, w: Float, h: Float, argb: Int) { saveGraphicsState(); setGraphicsStateParameters(tint(Color.alpha(argb) / 255f)); color(argb); addRect(x, y, w, h); this@table.fill(); restoreGraphicsState() }
        override fun line(x: Float, y: Float, r: Float, b: Float, width: Float, argb: Int) { saveGraphicsState(); setLineCapStyle(0); color(argb); setLineWidth(width); moveTo(x, y); lineTo(r, b); stroke(); restoreGraphicsState() }
        override fun text(text: String, x: Float, base: Float, size: Float, argb: Int, bold: Boolean) {
            saveGraphicsState(); color(argb); setLineWidth(size * .035f); beginText(); setFont(face, size); setRenderingMode(if (bold) RenderingMode.FILL_STROKE else RenderingMode.FILL)
            setTextMatrix(Matrix(1f, 0f, 0f, -1f, x, base)); showText(known(text)); endText(); restoreGraphicsState()
        }
    })
}

private fun PDPageContentStream.picture(pdf: PDDocument, e: Element, file: File) {
    val jpeg = file.inputStream().use { it.read() == 255 && it.read() == 216 }
    val obj = if (jpeg) file.inputStream().use { JPEGFactory.createFromStream(pdf, it) }
    else {
        val bitmap = checkNotNull(file.inputStream().use { BitmapFactory.decodeStream(it) })
        try { LosslessFactory.createFromImage(pdf, bitmap) } finally { bitmap.recycle() }
    }
    check(obj.width > 0 && obj.height > 0)
    val orientation = imageOrientation(file)
    val w = e.w
    val h = e.h
    val x = e.x
    val y = e.y
    val matrix = when (orientation) {
        2 -> Matrix(-w, 0f, 0f, -h, x + w, y + h)
        3 -> Matrix(-w, 0f, 0f, h, x + w, y)
        4 -> Matrix(w, 0f, 0f, h, x, y)
        5 -> Matrix(0f, h, -w, 0f, x + w, y)
        6 -> Matrix(0f, h, w, 0f, x, y)
        7 -> Matrix(0f, -h, w, 0f, x, y + h)
        8 -> Matrix(0f, -h, -w, 0f, x + w, y + h)
        else -> Matrix(w, 0f, 0f, -h, x, y + h)
    }
    if (e.angle == 0f) return drawImage(obj, matrix)
    // 가운데를 축으로 돌린다. 이 자리의 세로는 아래로 자란다
    val a = Math.toRadians(e.angle.toDouble()); val c = kotlin.math.cos(a).toFloat(); val s = kotlin.math.sin(a).toFloat(); val cx = x + w / 2; val cy = y + h / 2
    saveGraphicsState()
    transform(Matrix(c, s, -s, c, cx - cx * c + cy * s, cy - cx * s - cy * c))
    drawImage(obj, matrix)
    restoreGraphicsState()
}

// LayerUtility copies fonts and streams. Set the crop and rotation explicitly
// so a landscape page uses the same point coordinates as the editor.
private fun PDPageContentStream.background(source: PDDocument, index: Int,
    importer: com.tom_roush.pdfbox.multipdf.LayerUtility) {
    val page = source.getPage(index)
    val form = importer.importPageAsForm(source, page)
    form.cosObject.removeItem(com.tom_roush.pdfbox.cos.COSName.MATRIX)
    val r = page.cropBox
    saveGraphicsState()
    transform(when (page.rotation) {
        90 -> Matrix(0f,-1f,1f,0f,-r.lowerLeftY,r.upperRightX)
        180 -> Matrix(-1f,0f,0f,-1f,r.upperRightX,r.upperRightY)
        270 -> Matrix(0f,1f,-1f,0f,r.upperRightY,-r.lowerLeftX)
        else -> Matrix(1f,0f,0f,1f,-r.lowerLeftX,-r.lowerLeftY)
    })
    drawForm(form)
    restoreGraphicsState()
}
