package kr.ocrnote

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.Shader
import android.view.SurfaceView
import androidx.annotation.RequiresApi
import androidx.compose.ui.unit.IntOffset
import androidx.graphics.lowlatency.CanvasFrontBufferedRenderer
import kr.ocrnote.core.note.*
import kr.ocrnote.data.Stroke
import kotlin.math.ceil
import kotlin.math.floor

internal fun Path.addPolygon(points: List<InkPoint>) {
    points.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }
    close()
}

/**
 * 연필은 힘이 센 자리일수록 여러 겹이다. 겹마다 한 번에 칠해 한 획 안의 겹침은 진해지지 않고,
 * 결은 종이에 붙어 있어 쓰는 중과 저장한 뒤가 같다.
 */
internal object Lead {
    // 단계마다 쌓였을 때 .5, .66, .82, .93이 되도록 나눈 겹의 진하기.
    val layers = floatArrayOf(.5f, .32f, .47f, .6f)
    // 결이 차지하는 몫. 세게 누를수록 종이 골까지 메워진다.
    private val rough = floatArrayOf(.85f, .8f, .55f, .25f)
    /** 결 때문에 옅어지는 만큼. PDF에는 결 대신 이 값만 쓴다. */
    fun flat(tone: Int) = layers[tone] * (1 - rough[tone] / 2)
    private const val SIDE = 128
    // 결 한 알의 크기(종이 좌표).
    private const val CELL = .3f

    private val grains by lazy {
        val random = java.util.Random(7)
        val fine = FloatArray(SIDE * SIDE) { random.nextFloat() }
        fun at(x: Int, y: Int) = fine[(y and SIDE - 1) * SIDE + (x and SIDE - 1)]
        // 이웃과 조금 섞어 알갱이가 뭉치게 하고 대비를 다시 벌린다.
        val noise = FloatArray(SIDE * SIDE) { i ->
            val x = i % SIDE; val y = i / SIDE
            val mean = at(x, y) * .5f + (at(x + 1, y) + at(x - 1, y) + at(x, y + 1) + at(x, y - 1)) * .125f
            ((mean - .5f) * 2.2f + .5f).coerceIn(0f, 1f)
        }
        List(layers.size) { tone ->
            val pixels = IntArray(noise.size) { ((1 - rough[tone] * noise[it]) * 255).toInt() shl 24 or 0xffffff }
            BitmapShader(Bitmap.createBitmap(pixels, SIDE, SIDE, Bitmap.Config.ARGB_8888), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
                .apply { setLocalMatrix(Matrix().apply { setScale(CELL, CELL) }) }
        }
    }

    fun paint(color: Int, tone: Int) = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        shader = grains[tone]
        colorFilter = PorterDuffColorFilter(color or (255 shl 24), PorterDuff.Mode.SRC_IN)
        alpha = (layers[tone] * 255).toInt()
    }

    /** 다각형들을 진하기 겹으로 나눈 것. 서예펜은 늘 한 겹이다. */
    fun sheets(nib: Nib, color: Int, streams: List<Chisel.Stream>, keep: (Int, Int) -> Boolean = { _, _ -> true }): List<Pair<Path, Paint>> {
        val count = if (nib == Nib.PENCIL) layers.size else 1
        val paths = List(count) { Path() }
        streams.forEachIndexed { s, stream ->
            stream.polygons.forEachIndexed { i, polygon ->
                if (keep(s, i)) for (tone in 0..stream.tones[i]) paths[tone].addPolygon(polygon)
            }
        }
        return paths.mapIndexedNotNull { tone, path ->
            if (path.isEmpty) null
            else path to if (nib == Nib.PENCIL) paint(color, tone) else Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        }
    }
}

/** 앞 버퍼에서 [dirty](화면 픽셀)만 지우고 그 안을 [sheets](종이 좌표)로 다시 칠한다. */
internal class WetPatch(private val dirty: Rect, private val sheets: List<Pair<Path, Paint>>,
    private val zoom: Float, private val origin: IntOffset) {
    fun draw(canvas: Canvas) {
        canvas.save()
        canvas.clipRect(dirty)
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        canvas.translate(-origin.x.toFloat(), -origin.y.toFloat())
        canvas.scale(zoom, zoom)
        for ((path, paint) in sheets) canvas.drawPath(path, paint)
        canvas.restore()
    }
}

/**
 * 서예펜과 연필의 쓰는 중인 획. 저장된 획과 같은 윤곽선([Chisel.Stream])을 만들고,
 * 지난번과 달라진 곳만 [WetPatch]로 돌려준다.
 */
internal class ChiselWet(private val sensitivity: Int, private val angle: Int, private val origin: IntOffset,
    private val nib: Nib = Nib.CALLIGRAPHY) {
    private var stream: Chisel.Stream? = null
    private val bounds = ArrayList<FloatArray>()

    fun patch(samples: List<InkPoint>, predicted: InkPoint?, width: Float, color: Int, smoothing: Int,
        zoom: Float, whole: Boolean = false): WetPatch? {
        val outline = stream ?: Chisel.Stream(width * nib.scale, sensitivity, smoothing, angle, nib)
            .also { stream = it }
        val from = outline.update(if (predicted == null) samples else samples + predicted, samples.size)
        val area = floatArrayOf(Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
        fun include(b: FloatArray) {
            area[0] = minOf(area[0], b[0])
            area[1] = minOf(area[1], b[1])
            area[2] = maxOf(area[2], b[2])
            area[3] = maxOf(area[3], b[3])
        }
        // 사라지는 다각형 자리와 새 다각형 자리를 모두 다시 칠한다.
        while (bounds.size > from) include(bounds.removeAt(bounds.lastIndex))
        for (i in from until outline.polygons.size) {
            val polygon = outline.polygons[i]
            val b = floatArrayOf(polygon.minOf { it.x }, polygon.minOf { it.y },
                polygon.maxOf { it.x }, polygon.maxOf { it.y })
            bounds.add(b)
            include(b)
        }
        // 그리는 중에는 닿는 다각형만 칠해 빠르게 한다. 가장자리 번짐이 조금 다를 수 있어
        // 펜을 뗄 때([whole])는 저장된 획과 같은 전체 윤곽선으로 한 번 다시 칠한다.
        if (whole) bounds.forEach(::include)
        if (area[0] > area[2]) return null
        // 화면 픽셀에 맞춘 사각형(가장자리 번짐 1~2픽셀 포함).
        val dirty = Rect(floor(area[0] * zoom).toInt() - origin.x - 2, floor(area[1] * zoom).toInt() - origin.y - 2,
            ceil(area[2] * zoom).toInt() - origin.x + 2, ceil(area[3] * zoom).toInt() - origin.y + 2)
        val left = (dirty.left + origin.x - 1) / zoom
        val top = (dirty.top + origin.y - 1) / zoom
        val right = (dirty.right + origin.x + 1) / zoom
        val bottom = (dirty.bottom + origin.y + 1) / zoom
        val sheets = Lead.sheets(nib, color, listOf(outline)) { _, i ->
            val b = bounds[i]
            whole || b[0] <= right && b[2] >= left && b[1] <= bottom && b[3] >= top
        }
        return WetPatch(dirty, sheets, zoom, origin)
    }
}

@RequiresApi(29)
internal class ChiselSurface(val view: SurfaceView) : CanvasFrontBufferedRenderer.Callback<WetPatch> {
    init {
        view.setZOrderOnTop(true)
        view.holder.setFormat(PixelFormat.TRANSLUCENT)
    }

    private val renderer = CanvasFrontBufferedRenderer(view, this)
    private val waiting = mutableSetOf<String>()
    private var stroke = 0
    val ready get() = renderer.isValid()

    fun start() {
        stroke++
        clear()
    }

    fun draw(patch: WetPatch) = renderer.renderFrontBufferedLayer(patch)

    fun clear() {
        waiting.clear()
        renderer.clear()
    }

    /** 저장된 획이 화면에 그려질 때까지 앞 버퍼를 남겨 둔다. */
    fun hold(ids: List<String>) {
        if (ids.isEmpty()) clear() else waiting.addAll(ids)
    }

    fun holds(id: String) = id in waiting

    fun drawn(id: String) {
        if (!waiting.remove(id) || waiting.isNotEmpty()) return
        val done = stroke
        // 저장된 획이 화면에 나온 다음 지운다. 그 사이 새 획이 시작됐으면 건드리지 않는다.
        view.postOnAnimation { if (stroke == done) clear() }
    }

    // 그려지기 전에 지워졌거나 숨겨진 획은 기다리지 않는다.
    fun reconcile(visible: Set<String>) {
        for (id in waiting.toList()) if (id !in visible) drawn(id)
    }

    fun release() = renderer.release(true)

    override fun onDrawFrontBufferedLayer(canvas: Canvas, bufferWidth: Int, bufferHeight: Int, param: WetPatch) =
        param.draw(canvas)

    // commit()을 쓰지 않으므로 뒤 버퍼에는 그릴 것이 없다.
    override fun onDrawMultiBufferedLayer(canvas: Canvas, bufferWidth: Int, bufferHeight: Int,
        params: Collection<WetPatch>) = Unit
}

@RequiresApi(29)
internal class ChiselPen(private val surface: ChiselSurface, sensitivity: Int, angle: Int, origin: IntOffset,
    nib: Nib = Nib.CALLIGRAPHY) : WetPen {
    private val wet = ChiselWet(sensitivity, angle, origin, nib)
    private var drawing: ((List<InkPoint>) -> WetPatch?)? = null

    override fun append(samples: List<InkPoint>, previous: InkPoint?, width: Float, color: Int, smoothing: Int,
        zoom: Float) {
        if (drawing == null) surface.start()
        drawing = { wet.patch(it, null, width, color, smoothing, zoom, whole = true) }
        // Ink 펜과 같은 짧은 예측으로 지연을 줄인다. 저장하는 획에는 들어가지 않는다.
        val predicted = previous?.let { samples.last().predictFrom(it) }
        wet.patch(samples, predicted, width, color, smoothing, zoom)?.let(surface::draw)
    }

    override fun handoff(added: List<Stroke>, samples: List<InkPoint>) {
        val last = drawing ?: return
        drawing = null
        if (added.isNotEmpty()) last(samples)?.let(surface::draw)
        surface.hold(added.map { it.id })
    }

    override fun clear() {
        if (drawing != null) surface.clear()
        drawing = null
    }
}
