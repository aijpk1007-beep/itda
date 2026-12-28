package kr.ocrnote.ui.note

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.*
import androidx.core.content.edit
import kr.ocrnote.data.InkTool
import kr.ocrnote.core.note.*

internal data class Brush(
    val tool: InkTool = InkTool.PEN,
    val color: Int = 0xff292e36.toInt(),
    val size: Int = 2,
    val sensitivity: Int = 30,
    val smoothing: Int = 30,
    val style: LineStyle = LineStyle.SOLID,
    val mode: MarkerMode = MarkerMode.FIT,
    val nib: Nib = Nib.FOUNTAIN,
    val tenths: Int = 0,
    val reach: MarkerReach = MarkerReach.FULL,
    val angle: Int = Chisel.DEFAULT_ANGLE,
    val cover: Washi = Washi.STRIPE,
    /** 형광펜 진하기(%). 0이면 처음 진하기다 */
    val opacity: Int = 0,
    /** 글자 크기에 맞춰 두께를 정한다. 자유와 직선에서만 듣는다 */
    val sized: Boolean = false,
) {
    val sizes get() = sized && tool == InkTool.HIGHLIGHTER && (mode == MarkerMode.FREE || mode == MarkerMode.STRAIGHT)
    /** 획에 남길 색 */
    val shade get() = if (tool != InkTool.HIGHLIGHTER || opacity == 0) color else (color and 0xffffff) or ((opacity * 255 / 100).coerceIn(1, 254) shl 24)
    val activeNib get() = if (tool == InkTool.HIGHLIGHTER) Nib.HIGHLIGHT else nib
    val widths get() = if (tool == InkTool.PEN) penWidths else broadWidths
    val width get() = if (tenths == 0) widths[size] else tenths / 10f
    // 손으로 긋는 형광펜은 칠하는 높이만큼 굵기를 줄인다. 글자 맞춤은 줄 높이를 기준으로 한다.
    val drawWidth get() = if (tool == InkTool.HIGHLIGHTER) width * reach.fraction else width
    fun preset(index: Int) = copy(size = index, tenths = 0)
    val kind get() = if (tool == InkTool.PEN) WidthKind.PEN else WidthKind.HIGHLIGHTER
    /** The width as shown to the user: millimetres on the paper, on the 0.05mm grid. */
    val mm get() = snapMm(pointsToMm(width))
    fun withMm(value: Float) = copy(tenths = mmToTenths(kind.clamp(value)))
}

private fun SharedPreferences.readBrush(key: String, default: Brush): Brush = Brush(
    if (getBoolean("$key.tape", default.tool == InkTool.TAPE)) InkTool.TAPE else
    if (getBoolean("$key.marker", default.tool == InkTool.HIGHLIGHTER)) InkTool.HIGHLIGHTER else InkTool.PEN,
    getInt("$key.color", default.color), getInt("$key.size", default.size).coerceIn(0, 6),
    getInt("$key.pressure", default.sensitivity), getInt("$key.smoothing", default.smoothing),
    LineStyle.entries.firstOrNull { it.name == getString("$key.style", null) } ?: LineStyle.SOLID,
    MarkerMode.entries.firstOrNull { it.name == getString("$key.mode", null) } ?: MarkerMode.FIT,
    // 마커는 0.1.43에서 뺐다. 쥐고 있었으면 굵은 사인펜이 된다
    getString("$key.nib", null).let { n -> if (n == Nib.MARKER.name) Nib.SIGN else Nib.pens.firstOrNull { it.name == n } } ?: default.nib,
    getInt("$key.tenths", 0),
    MarkerReach.entries.firstOrNull { it.name == getString("$key.reach", null) } ?: MarkerReach.FULL,
    getInt("$key.angle", Chisel.DEFAULT_ANGLE).coerceIn(0, 90),
    Washi.entries.firstOrNull { it.name == getString("$key.cover", null) } ?: Washi.STRIPE,
    getInt("$key.opacity", 0).coerceIn(0, 100), getBoolean("$key.sized", false),
)

private fun SharedPreferences.Editor.writeBrush(key: String, brush: Brush) =
    putBoolean("$key.marker", brush.tool == InkTool.HIGHLIGHTER)
        .putBoolean("$key.tape", brush.tool == InkTool.TAPE)
        .putInt("$key.color", brush.color).putInt("$key.size", brush.size)
        .putInt("$key.angle", brush.angle).putString("$key.cover", brush.cover.name).putInt("$key.tenths", brush.tenths).putString("$key.reach", brush.reach.name)
        .putString("$key.nib", brush.nib.name)
        .putInt("$key.opacity", brush.opacity).putBoolean("$key.sized", brush.sized).putString("$key.style", brush.style.name).putString("$key.mode", brush.mode.name)
        .putInt("$key.pressure", brush.sensitivity).putInt("$key.smoothing", brush.smoothing)

/** 내 펜 하나. 종류, 색, 굵기, 압력, 안정화를 저마다 기억한다. 레이저는 공책에 남지 않는다 */
internal data class MyPen(val brush: Brush, val laser: Boolean = false)

/** 필통. 펜은 열여섯 자루까지 담는다 */
internal data class PenCase(val title: String, val pens: List<MyPen>)

internal const val MAX_PENS = 16
internal const val MARKER_YELLOW = 0xffffd94d.toInt()

/** 도구 줄에 꺼내 둘 수 있는 것. 지우개, 올가미, 넣기는 늘 있다 */
internal enum class BarTool(val label: String, val icon: kr.itda.ui.Glyph) {
    LAYER("층", kr.itda.ui.Glyph.LAYER), SHAPE("도형", kr.itda.ui.Glyph.SHAPE), PICTURE("사진", kr.itda.ui.Glyph.PICTURE),
    PIECE("문서 조각", kr.itda.ui.Glyph.CUT), PAGE("새 쪽", kr.itda.ui.Glyph.NEW_PAGE), PAGES("쪽 보기", kr.itda.ui.Glyph.PAGES), COVERS("가리개 모두", kr.itda.ui.Glyph.EYE), TABLE("표", kr.itda.ui.Glyph.TABLE)
}
/** 펜 줄에 늘 있어서 따로 꺼내지 않는 도구 */
internal val FIXED_TOOLS = setOf(BarTool.LAYER, BarTool.TABLE, BarTool.SHAPE)

/** 지우개가 지울 것. 하나씩 켜고 끈다 */
internal enum class Erase(val label: String) {
    PEN("글씨"), MARKER("형광펜"), TAPE("가리개");
    companion object {
        fun of(tool: InkTool) = when (tool) { InkTool.HIGHLIGHTER -> MARKER; InkTool.TAPE -> TAPE; else -> PEN }
        /** 0.1.7까지는 하나만 골랐다. '전부'는 이제 가리개까지다 */
        fun read(saved: String?): Set<Erase> = when (saved) {
            null, "ALL" -> entries.toSet()
            else -> saved.split(",").mapNotNull { name -> entries.find { it.name == name } }.toSet().ifEmpty { entries.toSet() }
        }
    }
}

/** 도구 줄에서 여는 작은 창 */
internal enum class Popup { CASE, ADD, TABLE, HAND, ORDER }

private fun pen(nib: Nib, color: Int, mm: Float) = MyPen(Brush(color = color, nib = nib).withMm(mm))
private val ball = pen(Nib.BALL, kr.ocrnote.ui.PaperColors.palette[0], .5f)
private val yellow = MyPen(Brush(InkTool.HIGHLIGHTER, MARKER_YELLOW))
private val cover = MyPen(Brush(InkTool.TAPE, kr.ocrnote.ui.PaperColors.tape.first(), sensitivity = 0))
/** 처음부터 펜 줄에 다 나와 있도록 뒤에 붙이는 종류 */
private val others = listOf(pen(Nib.CALLIGRAPHY, 0xff7a1f2b.toInt(), .6f), pen(Nib.BRUSH, 0xff1d2b4f.toInt(), .6f),
    pen(Nib.SIGN, kr.ocrnote.ui.PaperColors.palette[3], .5f), pen(Nib.PAINT, kr.ocrnote.ui.PaperColors.palette[5], .8f))
/** 쓰던 필통에 없는 종류만 뒤에 붙인다. 있던 펜은 그대로 둔다 */
internal fun PenCase.withOthers(): PenCase {
    fun kind(pen: MyPen) = pen.brush.nib.takeIf { !pen.laser && pen.brush.tool == InkTool.PEN }
    val mine = pens.mapNotNull(::kind)
    val missing = defaultCases().first().pens.filter { p -> kind(p)?.let { it !in mine } == true }
    return copy(pens = (pens + missing).take(maxOf(MAX_PENS, pens.size)))
}
internal fun defaultCases() = kr.ocrnote.ui.PaperColors.palette.let { c -> listOf(
    PenCase("공부", listOf(ball, pen(Nib.FOUNTAIN, c[1], .6f), pen(Nib.BALL, c[2], .3f), yellow, pen(Nib.PENCIL, 0xff4a525e.toInt(), .5f), cover, MyPen(Brush(), laser = true)) + others),
    PenCase("업무", listOf(ball, pen(Nib.BALL, c[2], .5f), pen(Nib.BALL, c[1], .5f), yellow)),
    PenCase("꾸미기", listOf(pen(Nib.BRUSH, 0xff1d2b4f.toInt(), 1f), pen(Nib.CALLIGRAPHY, 0xff7a1f2b.toInt(), 1f), pen(Nib.FOUNTAIN, c[0], .6f),
        pen(Nib.PENCIL, 0xff6d747c.toInt(), .6f), MyPen(Brush(InkTool.HIGHLIGHTER, 0xfff2b8cc.toInt())), cover)),
) }

/** 공책을 열면 글이 먼저인지 펜이 먼저인지. 기기에 맞게는 휴대폰 글, 태블릿 펜이다 */
enum class WriteFirst(val label: String) { AUTO("기기에 맞게"), TEXT("글"), PEN("펜") }

internal class InkSettings(context: Context) {
    private val prefs = context.getSharedPreferences("ink", Context.MODE_PRIVATE)
    private val wide = context.resources.configuration.smallestScreenWidthDp >= 600
    // 예전 "한 번 누르기" 값: 둥근 메뉴는 새 기본값, 지우개 전환·없음은 누른 채 지우기만 남긴다.
    var penButton by mutableStateOf(PenButtonMode.entries.find { it.name == prefs.getString("penButton", null) }
        ?: if (prefs.getString("singlePress", null) in listOf("ERASE", "NONE")) PenButtonMode.ERASE
        else PenButtonMode.BOTH)
        private set

    fun usePenButton(mode: PenButtonMode) {
        penButton = mode
        prefs.edit { putString("penButton", mode.name) }
    }

    var menuHintSeen by mutableStateOf(prefs.getBoolean("menuHint3", false))
        private set

    fun seeMenuHint() {
        menuHintSeen = true
        prefs.edit { putBoolean("menuHint3", true) }
    }

    private val presetStore = mutableStateMapOf<WidthKind, List<Float>>().also { map ->
        for (kind in WidthKind.entries) map[kind] = decodePresets(prefs.getString("mm.${kind.name}", null), kind)
    }

    /** Quick-pick dot widths (mm) for a pen kind. */
    fun presets(kind: WidthKind): List<Float> = presetStore.getValue(kind)

    fun savePresetWidth(kind: WidthKind, index: Int, mm: Float) {
        val next = savePreset(presets(kind), index, mm, kind)
        presetStore[kind] = next
        prefs.edit { putString("mm.${kind.name}", encodePresets(next)) }
    }

    /** Each pen type remembers its own pressure sensitivity and shake correction. */
    /** 쥔 색 그대로 [nib]로 바꾼다. 굵기, 압력, 안정화는 그 종류로 마지막에 쓰던 값이다 */
    fun withNib(nib: Nib): Brush = widthOf(nib).let { brush.copy(size = it.size, tenths = it.tenths) }.copy(nib = nib,
        sensitivity = prefs.getInt("nib.${nib.name}.pressure", Brush().sensitivity),
        smoothing = prefs.getInt("nib.${nib.name}.smoothing", Brush().smoothing))

    /** [nib]로 마지막에 쓰던 굵기. 아직 쓴 적이 없으면 필통의 그 펜, 그것도 없으면 처음 필통의 굵기다 */
    private fun widthOf(nib: Nib): Brush = if (brush.tool == InkTool.PEN && brush.nib == nib) brush
        else if (prefs.contains("nib.${nib.name}.size")) Brush(size = prefs.getInt("nib.${nib.name}.size", 0).coerceIn(0, 6), tenths = prefs.getInt("nib.${nib.name}.tenths", 0))
        else (pens + defaultCases().first().pens).firstOrNull { !it.laser && it.brush.tool == InkTool.PEN && it.brush.nib == nib }?.brush ?: brush

    /** 필통 [c]의 [i]째가 이제 없는 마커인가 */
    private fun gone(c: Int, i: Int) = prefs.getString("case$c.$i.nib", null) == Nib.MARKER.name && !prefs.getBoolean("case$c.$i.laser", false) && !prefs.getBoolean("case$c.$i.marker", false) && !prefs.getBoolean("case$c.$i.tape", false)
    var cases by mutableStateOf(readCases())
        private set
    var caseAt by mutableIntStateOf(prefs.getInt("caseAt", 0).coerceIn(cases.indices))
        private set
    /** 지금 쥔 펜. 필통에 없는 도구를 쓰는 동안은 -1 */
    var penAt by mutableIntStateOf(prefs.getInt("penAt", 0).let { at -> (if (at < 0) at else at - (0 until at).count { gone(caseAt, it) }).coerceIn(-1, cases[caseAt].pens.lastIndex) })
        private set
    /** 마커를 쥔 채로 새 판이 됐으면 필통의 사인펜을, 없으면 첫 펜을 쥔다 */
    private val swapped = (prefs.getInt("penAt", 0).let { it >= 0 && gone(caseAt, it) }).also { lost ->
        if (lost) penAt = cases[caseAt].pens.let { l -> l.indexOfFirst { !it.laser && it.brush.tool == InkTool.PEN && it.brush.nib == Nib.SIGN }.takeIf { it >= 0 } ?: l.indexOfFirst { !it.laser }.coerceAtLeast(0) }
    }
    init { if ((0 until prefs.getInt("cases", 0)).any { c -> (0 until prefs.getInt("case$c.count", 0)).any { gone(c, it) } }) putCases(cases) }
    val pens get() = cases[caseAt].pens
    val pen get() = pens.getOrNull(penAt)
    var popup by mutableStateOf<Popup?>(null)
    /** 꺼낼 도구를 고르는 창 */
    var arranging by mutableStateOf(false)
    /** 도구를 숨기고 쪽만 크게 본다 */
    var full by mutableStateOf(false)

    private fun readCases(): List<PenCase> {
        val count = prefs.getInt("cases", 0)
        if (count == 0) return defaultCases()
        return List(count) { c -> PenCase(prefs.getString("case$c.title", null) ?: "필통", (0 until prefs.getInt("case$c.count", 0)).filterNot { gone(c, it) }.map { i ->
            MyPen(prefs.readBrush("case$c.$i", Brush()), prefs.getBoolean("case$c.$i.laser", false))
        }.ifEmpty { listOf(ball) }) }.let { saved ->
            // 0.1.6까지의 첫 필통에는 다섯 종류가 빠져 있었다. 한 번만 채우고, 그 뒤에 뺀 펜은 되살리지 않는다.
            if (prefs.getBoolean("allKinds", false)) saved else saved.mapIndexed { i, case -> if (i == 0) case.withOthers() else case }
        }
    }

    private fun putCases(next: List<PenCase>, at: Int = caseAt, pen: Int = penAt) {
        cases = next
        caseAt = at.coerceIn(next.indices)
        penAt = pen.coerceIn(-1, pens.lastIndex)
        prefs.edit {
            putBoolean("allKinds", true).putInt("cases", next.size).putInt("caseAt", caseAt).putInt("penAt", penAt)
            next.forEachIndexed { c, case ->
                putString("case$c.title", case.title).putInt("case$c.count", case.pens.size)
                case.pens.forEachIndexed { i, it -> writeBrush("case$c.$i", it.brush).putBoolean("case$c.$i.laser", it.laser) }
            }
        }
    }

    private fun putPens(next: List<MyPen>, at: Int = penAt) = putCases(cases.mapIndexed { i, c -> if (i == caseAt) c.copy(pens = next) else c }, pen = at)

    /** 펜을 쥔다. 쓰던 펜을 다시 누르면 고치는 창을 연다 */
    fun press(index: Int, drawing: Boolean) {
        val again = drawing && index == penAt
        val open = panel
        exitSpecial()
        erasing = false
        hold(index)
        panel = again && !open
        if (!again && !wide) barOpen = false
    }

    /** 길게 누르면 그 펜을 쥐고 바로 고치는 창을 연다 */
    fun openPen(index: Int) { exitSpecial(); erasing = false; if (index >= 0) hold(index); panel = true }

    /** 필통에 없는 지금 펜을 누른다. 쓰던 중이면 고치는 창을 연다 */
    fun pressLoose(drawing: Boolean) {
        val open = panel
        exitSpecial()
        erasing = false
        panel = drawing && !open
        if (!drawing && !wide) barOpen = false
    }

    private fun hold(index: Int) {
        val next = pens.getOrNull(index) ?: return
        if (index != penAt) beforeAt = penAt
        penAt = index
        prefs.edit { putInt("penAt", index) }
        laser = next.laser
        if (!next.laser) applyBrush(next.brush)
    }

    /** 고친 펜을 필통에 넣는다 */
    fun change(next: MyPen) {
        if (penAt < 0) { if (!next.laser) applyBrush(next.brush); return }
        putPens(pens.mapIndexed { i, it -> if (i == penAt) next else it })
        hold(penAt)
    }

    fun addPen() { if (pens.size < MAX_PENS) { putPens(pens + (pen ?: MyPen(brush)), pens.size); hold(penAt) } }
    fun dropPen() {
        if (pens.size < 2 || penAt < 0) return
        putPens(pens.filterIndexed { i, _ -> i != penAt }, penAt.coerceAtMost(pens.size - 2))
        hold(penAt)
    }
    fun openCase(index: Int) { putCases(cases, index, 0); exitSpecial(); erasing = false; hold(0) }
    fun addCase(title: String) { putCases(cases + PenCase(title.ifBlank { "필통 ${cases.size + 1}" }, pens), cases.size) }
    fun renameCase(title: String) { if (title.isNotBlank()) putCases(cases.mapIndexed { i, c -> if (i == caseAt) c.copy(title = title) else c }) }
    fun dropCase() { if (cases.size > 1) { putCases(cases.filterIndexed { i, _ -> i != caseAt }, (caseAt - 1).coerceAtLeast(0), 0); hold(0) } }

    private var chosen by mutableStateOf(prefs.getString("barTools", null)?.split(',')?.mapNotNull { n -> BarTool.entries.find { it.name == n } })
    /** 쪽 묶음에 꺼내 둔 도구 */
    val tools get() = chosen.orEmpty().filter { it !in FIXED_TOOLS }
    var strip by mutableStateOf(prefs.getString("strip", null)?.split(',')?.mapNotNull { n -> StripPart.entries.find { it.name == n } }.orEmpty().let { it + (StripPart.entries - it.toSet()) }); private set
    fun order(next: List<StripPart>) { strip = next; prefs.edit { putString("strip", next.joinToString(",") { it.name }) } }
    fun putTools(next: List<BarTool>) { chosen = next.distinct(); prefs.edit { putString("barTools", chosen!!.joinToString(",") { it.name }) } }
    /** 도형 도구를 쥔다. 고르던 도형은 그대로다 */
    fun drawShapes() { val kind = shape; exitSpecial(); choose(InkTool.PEN); panel = false; erasing = false; shape = kind; shapes = true }

    var hideBars by mutableStateOf(prefs.getBoolean("hideBars", true))
        private set
    var hideStatus by mutableStateOf(prefs.getBoolean("hideStatus", false))
        private set

    fun hideSystemBars(navigation: Boolean = hideBars, status: Boolean = hideStatus) {
        hideBars = navigation
        hideStatus = status
        prefs.edit { putBoolean("hideBars", navigation).putBoolean("hideStatus", status) }
    }

    var bar by mutableStateOf(BarPosition(
        Dock.entries.firstOrNull { it.name == prefs.getString("dock", null) } ?: Dock.TOP,
        prefs.getFloat("x", 0f), prefs.getFloat("y", 0f)))
        private set
    var custom by mutableStateOf(prefs.getString("custom", "")!!.split(',').mapNotNull { it.toIntOrNull() })
        private set

    /** 떠 있는 펜 줄을 펼쳤는가. 쓰기 시작하면 접힌다. 휴대폰은 펜을 골라도 접힌다 */
    var barOpen by mutableStateOf(wide)
    /** 붙여 둔 펜 줄을 접었는가. 기기마다 기억한다 */
    var barFolded by mutableStateOf(prefs.getBoolean("barFolded", false))
        private set
    val folded get() = if (bar.dock == Dock.FLOAT) !barOpen else barFolded
    fun fold(value: Boolean) {
        closePanel()
        if (bar.dock == Dock.FLOAT) barOpen = !value else { barFolded = value; prefs.edit { putBoolean("barFolded", value) } }
    }
    /** 바로 전에 쓰던 펜의 자리 */
    private var beforeAt by mutableIntStateOf(-1)
    val lastPen: Int? get() = beforeAt.takeIf { it in pens.indices && it != penAt } ?: pens.indices.firstOrNull { it != penAt }
    fun moveBar(position: BarPosition) {
        bar = position
        barOpen = wide
        prefs.edit { putString("dock", bar.dock.name).putFloat("x", bar.x).putFloat("y", bar.y) }
    }

    fun addColor(color: Int) {
        custom = (listOf(color) + custom).distinct()
        prefs.edit { putString("custom", custom.joinToString(",")) }
        applyBrush(brush.copy(color = color))
    }

    private val shortcuts = mutableStateMapOf<String, Int>()

    /** 도구 줄의 빠른 색 여섯. 길게 누르면 바꾼다 */
    fun shortcut(index: Int): Int {
        val key = "shortcut.${brush.tool}.$index"
        val default = quickColors(brush.tool)[index]
        return shortcuts[key] ?: prefs.getInt(key, default)
    }

    fun editShortcut(index: Int, value: Int) {
        val key = "shortcut.${brush.tool}.$index"
        shortcuts[key] = value
        prefs.edit { putInt(key, value) }
    }

    private val marker = Brush(InkTool.HIGHLIGHTER, MARKER_YELLOW)
    var brush by mutableStateOf(pen?.takeIf { swapped && !it.laser }?.brush ?: prefs.readBrush("last", pen?.takeIf { !it.laser }?.brush ?: Brush()))
        private set
    var recent by mutableStateOf(prefs.getString("recent", "")!!.split(',').mapNotNull { it.toIntOrNull() })
        private set
    /** 글로 쓰는 중. 끄면 펜이다 */
    var text by mutableStateOf(false)
    /** 공책을 열 때 먼저 나오는 것 */
    var opening by mutableStateOf(WriteFirst.entries.find { it.name == prefs.getString("opening", null) } ?: WriteFirst.AUTO)
        private set
    fun openWith(value: WriteFirst) { opening = value; prefs.edit { putString("opening", value.name) } }
    var finger by mutableStateOf(prefs.getBoolean("finger", false))
        private set
    /** 바로 쓰기로 만드는 노트의 종이. null이면 휴대폰은 줄, 태블릿은 빈 종이다 */
    var paper by mutableStateOf(kr.ocrnote.data.Paper.entries.find { it.name == prefs.getString("paper", null) })
        private set
    fun usePaper(value: kr.ocrnote.data.Paper?) { paper = value; prefs.edit { putString("paper", value?.name) } }
    var whole by mutableStateOf(prefs.getBoolean("whole", true))
        private set
    var eraserSize by mutableIntStateOf(prefs.getInt("radius", 1))
        private set
    var erases by mutableStateOf(Erase.read(prefs.getString("eraseOnly", null)))
        private set
    /** 한 번 지우면 쓰던 펜으로 돌아간다 */
    var backToPen by mutableStateOf(prefs.getBoolean("backToPen", false))
        private set
    fun backAfterErase(back: Boolean) { backToPen = back; prefs.edit { putBoolean("backToPen", back) } }
    /** 다 끄면 지울 것이 없으므로 마지막 하나는 꺼지지 않는다 */
    fun toggleErase(kind: Erase) {
        val next = if (kind in erases) erases - kind else erases + kind
        if (next.isEmpty()) return
        erases = next
        prefs.edit { putString("eraseOnly", next.joinToString(",") { it.name }) }
    }
    val radius get() = listOf(5f, 12f, 24f)[eraserSize]
    var erasing by mutableStateOf(false)
    var anchor by mutableStateOf(androidx.compose.ui.geometry.Rect.Zero)
    var panel by mutableStateOf(false)
    /** 떠 있는 낙서장에서 펜을 쥐고 있으면 그 화면. 펜 줄에서 연 창은 그 화면에만 뜬다 */
    internal var guest by mutableStateOf<NotesModel?>(null)
    var shapePanel by mutableStateOf(false)
    var selectionOption by mutableStateOf<SelectionOption?>(null)

    var lasso by mutableStateOf(false)
    /** 올가미를 네모로 끈다 */
    var lassoBox by mutableStateOf(prefs.getBoolean("lassoBox", false)); private set
    /** 일부만 걸린 것도 고른다 */
    var lassoLoose by mutableStateOf(prefs.getBoolean("lassoLoose", false)); private set
    fun useLasso(box: Boolean = lassoBox, loose: Boolean = lassoLoose) { lassoBox = box; lassoLoose = loose; prefs.edit { putBoolean("lassoBox", box).putBoolean("lassoLoose", loose) } }
    var shapes by mutableStateOf(false)
    var vertices by mutableIntStateOf(5)
    var shapeId by mutableStateOf<String?>(null)
    var shapeMenu by mutableStateOf(false)
    var shape by mutableStateOf(ShapeKind.LINE)
    var fixed by mutableStateOf(false)
    var pageSidebar by mutableStateOf(prefs.getBoolean("pageSidebar", false))
        private set

    fun showPageSidebar(on: Boolean) {
        pageSidebar = on
        prefs.edit { putBoolean("pageSidebar", on) }
    }
    var laser by mutableStateOf(false)
    var laserColor by mutableStateOf(LaserColor.RED)
    var laserShape by mutableStateOf(LaserShape.entries.firstOrNull { it.name == prefs.getString("laserShape", null) } ?: LaserShape.SCRIBBLE)
        private set
    var laserFade by mutableStateOf(LaserFade.entries.firstOrNull { it.name == prefs.getString("laserFade", null) } ?: LaserFade.TWO)
        private set

    fun useLaser(shape: LaserShape = laserShape, fade: LaserFade = laserFade) {
        laserShape = shape
        // 끄적이기에는 "뗄 때까지"가 없고 꼬리에는 "안 지움"이 없다
        laserFade = if (shape == LaserShape.SCRIBBLE && fade == LaserFade.UNTIL_LIFT || shape == LaserShape.TRAIL && fade == LaserFade.KEEP) LaserFade.TWO else fade
        prefs.edit { putString("laserShape", laserShape.name).putString("laserFade", laserFade.name) }
    }

    /** 펜으로 글씨 위를 여러 번 문지르면 지운다 */
    var scrub by mutableStateOf(prefs.getBoolean("scrub", true))
        private set

    fun useScrub(value: Boolean) {
        scrub = value
        prefs.edit { putBoolean("scrub", value) }
    }
    val laserBoard = LaserBoard()
    var favoriteShapes by mutableStateOf(prefs.getString("favShapes", "").orEmpty().split(",")
        .mapNotNull { name -> ShapeKind.entries.find { it.name == name } })
        private set

    fun toggleFavorite(kind: ShapeKind) {
        favoriteShapes = if (kind in favoriteShapes) favoriteShapes - kind else (favoriteShapes + kind).takeLast(12)
        prefs.edit { putString("favShapes", favoriteShapes.joinToString(",") { it.name }) }
    }
    val hand = HandHelp(prefs)
    var straighten by mutableStateOf(prefs.getBoolean("straighten", true))
        private set

    fun autoShape(value: Boolean) {
        straighten = value
        prefs.edit { putBoolean("straighten", value) }
    }

    /** 펜 줄을 마지막에 만진 곳이 문서다. 나란히 펴 둘 때 창이 한쪽에만 뜬다 */
    var viewer by mutableStateOf(false)
    fun exitSpecial() {
        laser = false
        laserBoard.clear()
        shapePanel = false
        selectionOption = null
        lasso = false
        shapes = false
        panel = false
        popup = null
    }

    fun choose(tool: InkTool) {
        laser = false
        panel = !shapes && !lasso && !erasing && tool == brush.tool && !panel
        shapes = false
        lasso = false
        erasing = false
        popup = null
        if (pen?.takeIf { !it.laser }?.brush?.tool != tool) {
            penAt = pens.indexOfFirst { !it.laser && it.brush.tool == tool }
            pen?.let { applyBrush(it.brush); return }
        }
        if (tool != brush.tool) applyBrush(prefs.readBrush(tool.name, when (tool) {
            InkTool.PEN -> Brush()
            InkTool.TAPE -> marker.copy(tool = tool, color = kr.ocrnote.ui.PaperColors.tape.first(), sensitivity = 0)
            else -> marker
        }))
    }

    /** 펜 종류로 쥔다. 필통에 그 펜이 있으면 그것을 쥐고, 없으면 필통의 다른 펜은 그대로 두고 쓰던 색으로 쥔다 */
    fun take(nib: Nib) {
        // 펜을 쥐고 있었으면 색은 그대로다. 필통의 같은 종류는 색까지 같을 때만 쥔다
        val same = brush.color.takeIf { brush.tool == InkTool.PEN }
        fun MyPen.fits() = !laser && brush.tool == InkTool.PEN && brush.nib == nib && (same == null || brush.color == same)
        val at = if (pen?.fits() == true) penAt else pens.indexOfFirst { it.fits() }
        if (at >= 0) return press(at, false)
        if (brush.tool != InkTool.PEN) brush = prefs.readBrush(InkTool.PEN.name, Brush())
        if (penAt >= 0) beforeAt = penAt
        penAt = -1
        laser = false
        prefs.edit { putInt("penAt", -1) }
        applyBrush(withNib(nib))
    }

    /** 에어 커맨드에서 [nib]를 고르면 쥐게 될 붓. 부채의 펜은 이 색으로 보인다 */
    fun likely(nib: Nib): Brush {
        val tool = if (nib == Nib.HIGHLIGHT) InkTool.HIGHLIGHTER else InkTool.PEN
        if (brush.tool == tool) return if (tool == InkTool.PEN) withNib(nib) else brush
        return pens.firstOrNull { !it.laser && it.brush.tool == tool && (tool != InkTool.PEN || it.brush.nib == nib) }?.brush ?: prefs.readBrush(tool.name, if (tool == InkTool.PEN) Brush() else marker).copy(nib = nib)
    }

    fun applyBrush(next: Brush) {
        if (next.color != brush.color) recent = (listOf(next.color, brush.color) + recent).distinct().take(6)
        brush = next
        pen?.let { if (!it.laser && it.brush.tool == next.tool && it.brush != next) putPens(pens.mapIndexed { i, x -> if (i == penAt) MyPen(next) else x }) }
        prefs.edit {
            writeBrush("last", next).writeBrush(next.tool.name, next)
            if (next.tool == InkTool.PEN) putInt("nib.${next.nib.name}.pressure", next.sensitivity)
                .putInt("nib.${next.nib.name}.smoothing", next.smoothing).putInt("nib.${next.nib.name}.size", next.size).putInt("nib.${next.nib.name}.tenths", next.tenths)
            putString("recent", recent.joinToString(","))
        }
    }

    fun useFinger(value: Boolean) {
        finger = value
        prefs.edit { putBoolean("finger", value) }
    }

    fun eraser(all: Boolean = whole, size: Int = eraserSize) {
        whole = all
        eraserSize = size
        prefs.edit { putBoolean("whole", all).putInt("radius", size) }
    }
}

internal fun quickColors(tool: InkTool): List<Int> = when (tool) {
    InkTool.TAPE -> kr.ocrnote.ui.PaperColors.tape
    InkTool.HIGHLIGHTER -> listOf(MARKER_YELLOW, 0xfff2b8cc.toInt(), 0xffa8dcb5.toInt(), 0xffa9cdf5.toInt(), 0xfff7c08a.toInt(), 0xffcdb9ee.toInt())
    else -> kr.ocrnote.ui.PaperColors.palette.take(6)
}
