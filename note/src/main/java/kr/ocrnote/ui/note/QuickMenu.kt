package kr.ocrnote.ui.note

import android.view.MotionEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush as Gradient
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.foundation.Canvas
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.*
import kr.ocrnote.core.note.*
import android.os.SystemClock
import androidx.compose.ui.input.pointer.PointerEventType
import kotlinx.coroutines.*
import kr.ocrnote.data.InkTool
import kr.ocrnote.ui.*
import kotlin.math.roundToInt

val LocalHover = staticCompositionLocalOf<HoverButton?> { null }

// The menu opens when a short press is released: BUTTON_RELEASE can arrive without a HOVER_MOVE on a stationary pen.
class HoverButton {
    private var button = PenButton()
    private var point = Offset.Zero
    private var touching = false
    private var lastPen = Long.MIN_VALUE
    var shortcut: ((Offset) -> Unit)? = null
        set(value) {
            reset()
            field = value
        }
    // A hover press puts an open menu away at once, so the stroke that may follow reaches the page.
    var dismiss: (() -> Boolean)? = null
    // Called for every pen contact start, before the canvas sees it.
    var penDown: ((Offset) -> Unit)? = null
    /** 단추를 누른 채 떠 있는 펜의 자리(창에서 px). 닿기 전에도 지우개가 보이게 한다. 메뉴를 닫은 누름은 아니다 */
    var air by mutableStateOf<Offset?>(null)
        private set
    private var quiet = false
    // Pen hovering over the screen: a position, or null when the pen left the hover range.
    var hover: ((Offset?) -> Unit)? = null

    /** A finger next to a pen is a palm: menu items ignore it. */
    fun penNear(now: Long = SystemClock.uptimeMillis()) = now - lastPen in 0..1000L

    private fun reset() {
        button = PenButton()
        touching = false
        air = null
    }

    /** 손바닥처럼 넓게 닿은 것이 있다. [palm]은 그 너비(px)다 */
    var wide = false
        private set
    var palm = Float.MAX_VALUE
    private var inRange = false
    private var seen = Long.MIN_VALUE / 2
    /** 펜이 닿아 있거나 떠 있거나 뗀 지 얼마 안 됐다. 이때 손가락은 쪽을 움직이지 못한다 */
    fun guarding(now: Long = SystemClock.uptimeMillis()) = now - seen < (if (inRange) 2000L else 700L)

    fun observe(event: MotionEvent) {
        val i = event.actionIndex
        if (event.actionMasked == MotionEvent.ACTION_DOWN) wide = false
        if (!wide) for (k in 0 until event.pointerCount) if (event.getToolType(k) == MotionEvent.TOOL_TYPE_FINGER && event.getTouchMajor(k) > palm) wide = true
        if (event.getToolType(i) != MotionEvent.TOOL_TYPE_STYLUS) return
        val action = event.actionMasked
        seen = SystemClock.uptimeMillis()
        inRange = action != MotionEvent.ACTION_HOVER_EXIT && action != MotionEvent.ACTION_CANCEL && action != MotionEvent.ACTION_UP
        lastPen = SystemClock.uptimeMillis()
        point = Offset(event.getX(i), event.getY(i))
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) penDown?.invoke(point)
        if (action == MotionEvent.ACTION_HOVER_MOVE || action == MotionEvent.ACTION_HOVER_ENTER) hover?.invoke(point)
        if (action == MotionEvent.ACTION_HOVER_EXIT) hover?.invoke(null)
        if (shortcut == null) return
        val down = event.buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY != 0
        when (action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_MOVE -> touching = true
            MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE -> touching = false
            // Also sent just before the pen touches, so it is never taken as a release.
            MotionEvent.ACTION_HOVER_EXIT -> {
                lastPen = Long.MIN_VALUE
                air = null
                return
            }
            MotionEvent.ACTION_CANCEL -> {
                touching = false
                air = null
                button.use()
                return
            }
        }
        val up = action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP
        val contact = touching || up
        val began = down && !button.held
        val released = button.update(down, contact, event.eventTime)
        if (began) quiet = !contact && dismiss?.invoke() == true
        if (began && quiet) button.use()
        air = point.takeIf { down && !contact && !quiet }
        if (released) shortcut?.invoke(point)
        if (up) touching = false
    }
}

/** 메뉴에서 가리킨 것. 펜, 색, 굵기는 [i]째, 가운데 동그라미는 HUB */
private enum class Of { HUB, PEN, COLOR, WIDTH }
private data class Hot(val of: Of, val i: Int = 0)

// 자리(가운데에서 dp, 각도는 오른쪽이 0이고 아래로 돈다)
private const val HUB = 46f
private const val PEN_IN = 52f
private const val PEN_LONG = 86f
private const val FAN_STEP = 24f
private const val COLOR_AT = 102f
private const val WIDTH_AT = 88f
/** 펜이 화면 인식 밖으로 잠깐 나가도 이만큼은 닫지 않고 굴러간다 */
private const val WAIT = 700L

private fun turn(angle: Float, r: Float) = Offset(kotlin.math.cos(Math.toRadians(angle.toDouble())).toFloat() * r,
    kotlin.math.sin(Math.toRadians(angle.toDouble())).toFloat() * r)
/** 위쪽이 0도, 오른쪽이 양수 */
private fun Offset.lean() = Math.toDegrees(kotlin.math.atan2(x.toDouble(), -y.toDouble())).toFloat()

/** 부채 끝에서 펜이 굴러가는 빠르기(1초에 몇 자루). 가운데에서는 멈추고 끝으로 갈수록 빠르다 */
internal fun rollSpeed(p: Offset): Float {
    val a = p.lean(); val d = p.getDistance(); val far = kotlin.math.abs(a) - 34f
    return if (d !in 48f..190f || p.y >= 30f || far <= 0f) 0f else kotlin.math.sign(a) * (1.5f + (far / 36f).coerceAtMost(1f) * 7f)
}

/**
 * S펜 단추로 여는 메뉴. 위는 펜 부채, 왼쪽 아래는 굵기, 오른쪽 아래는 색이고 가운데에 지금 써질 획이 보인다.
 * 펜을 부채 끝으로 가져가면 나머지 펜이 굴러 나온다. 펜이 조금이라도 움직이기 전에는 아무것도 반응하지 않는다.
 */
@Composable
internal fun QuickMenu(model: NotesModel) {
    val button = LocalHover.current ?: return
    val settings = model.ink
    val focus = LocalFocusManager.current
    val density = LocalDensity.current.density
    val view = androidx.compose.ui.platform.LocalView.current
    val scheme = MaterialTheme.colorScheme
    var anchor by remember(model) { mutableStateOf<Offset?>(null) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var area by remember { mutableStateOf(IntSize.Zero) }
    var mine by remember { mutableStateOf(false) }
    var hot by remember { mutableStateOf<Hot?>(null) }
    /** 부채 가운데에 온 펜. 구르는 동안은 소수다 */
    var roll by remember { mutableFloatStateOf(0f) }
    var speed by remember { mutableFloatStateOf(0f) }
    var leaving by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf(false) }
    var colors by remember { mutableStateOf(emptyList<Int>()) }
    val state = remember { RadialMenuState() }
    // 펜이 마지막으로 있던 자리와, 움직였는지를 재는 기준 자리 (가운데에서 dp)
    val pen = remember { arrayOf(Offset.Zero, Offset.Zero) }
    val live = remember { booleanArrayOf(false) }

    fun close() { state.close(); anchor = null; leaving = false; hint = false; hot = null; speed = 0f }
    fun size() = if (mine) settings.pens.size else Nib.entries.size
    fun held() = if (settings.erasing) -1 else if (mine) settings.penAt else Nib.entries.indexOf(settings.brush.activeNib)
    fun sizes() = settings.presets(settings.brush.kind).take(5)
    fun center() { roll = held().coerceAtLeast(0).coerceAtMost(size() - 1).toFloat(); hot = null; speed = 0f; live[0] = false; pen[1] = pen[0] }
    fun apply(change: () -> Unit) {
        focus.clearFocus()
        model.clearSelection()
        settings.exitSpecial()
        settings.erasing = false
        change()
        settings.panel = false
    }
    fun open(point: Offset) {
        if (model.busy || !settings.penButton.opens) return
        settings.exitSpecial()
        focus.clearFocus()
        model.clearSelection()
        val local = (point - origin) / density
        val w = area.width / density
        val h = area.height / density
        fun fit(v: Float, before: Float, after: Float, all: Float) = if (all < before + after) (all - after + before) / 2 else v.coerceIn(before, all - after)
        val at = Offset(fit(local.x, 146f, 146f, w), fit(local.y, 156f, 126f, h))
        anchor = at
        pen[0] = local - at
        mine = false
        colors = (settings.recent + settings.custom + PaperColors.palette).distinct().take(7).let { if (settings.brush.color in it) it else listOf(settings.brush.color) + it.dropLast(1) }
        center()
        leaving = false
        state.open(0f, 0f, HUB)
        hint = !settings.menuHintSeen
        if (hint) settings.seeMenuHint()
    }
    fun dot(h: Hot) = if (h.of == Of.COLOR) turn(68f - h.i * 15f, COLOR_AT) else turn(180f - h.i * 21f, WIDTH_AT)
    fun dots() = if (mine) emptyList() else sizes().indices.map { Hot(Of.WIDTH, it) } + colors.indices.map { Hot(Of.COLOR, it) }
    fun at(p: Offset): Hot? {
        val d = p.getDistance()
        if (d < HUB - 2) return Hot(Of.HUB)
        if (p.y < 10f && d in 48f..172f && kotlin.math.abs(p.lean()) < 70f) (p.lean() / FAN_STEP + roll).roundToInt().let { if (it in 0 until size()) return Hot(Of.PEN, it) }
        return dots().minByOrNull { (p - dot(it)).getDistance() }?.takeIf { (p - dot(it)).getDistance() < 22f }
    }
    fun inside(p: Offset) = at(p) != null || p.getDistance() < 150f && p.y < 20f || p.getDistance() < 124f
    fun tick(end: Boolean = false) { view.performHapticFeedback(if (end) android.view.HapticFeedbackConstants.CONTEXT_CLICK else android.view.HapticFeedbackConstants.CLOCK_TICK) }
    fun point(to: Hot?) {
        if (hot == to) return
        // 구를 때는 부채가 스스로 울린다
        if (to != null && speed == 0f) tick()
        hot = to
    }
    fun aim(p: Offset) { point(at(p)); speed = rollSpeed(p) }
    fun act(h: Hot?) {
        when (h?.of) {
            null -> close()
            Of.HUB -> { mine = !mine; center() }
            Of.PEN -> { apply { if (mine) settings.press(h.i, false) else Nib.entries[h.i].let { if (it == Nib.HIGHLIGHT) settings.choose(InkTool.HIGHLIGHTER) else settings.take(it) } }; tick(true); close() }
            Of.COLOR -> { colors.getOrNull(h.i)?.let { c -> apply { settings.applyBrush(settings.brush.copy(color = c)) } }; tick(true); close() }
            Of.WIDTH -> { sizes().getOrNull(h.i)?.let { mm -> apply { settings.applyBrush(settings.brush.withMm(mm)) } }; tick(true); close() }
        }
    }

    LaunchedEffect(leaving) {
        // The pen leaving the screen also ends a tap on the menu with a hover exit, so wait a moment for a contact.
        if (leaving) { delay(WAIT); close() }
    }
    // 끝에 대고 있으면 주르륵 굴러가고, 돌아오면 가까운 펜에 부드럽게 선다. 한 자루마다 울리고 끝에서는 묵직하게 울린다
    LaunchedEffect(anchor != null, speed == 0f, mine) {
        if (anchor == null) return@LaunchedEffect
        var before = 0L; val last = (size() - 1).toFloat()
        while (if (speed != 0f) (if (speed > 0) roll < last else roll > 0f) else kotlin.math.abs(roll - roll.roundToInt()) > .004f) withFrameNanos { now ->
            val dt = if (before == 0L) 0f else ((now - before) / 1e9f).coerceAtMost(.05f)
            before = now
            val was = roll.roundToInt()
            roll = if (speed != 0f) (roll + speed * dt).coerceIn(0f, last) else roll + (roll.roundToInt() - roll) * (dt * 14).coerceAtMost(1f)
            if (roll.roundToInt() != was) tick(roll.roundToInt() == 0 || roll.roundToInt() == last.toInt())
            if (live[0]) hot = at(pen[0])
        }
        if (speed == 0f) roll = roll.roundToInt().toFloat()
    }
    DisposableEffect(model, button) {
        button.palm = 96 * density
        button.shortcut = { open(it) }
        // 메뉴가 열린 채 단추를 누르면 가리킨 것을 고른다. 가리킨 것이 없으면 닫는다
        button.dismiss = {
            val open = anchor != null
            if (open) act(hot)
            open
        }
        // Starting to write outside closes the menu; the stroke itself still reaches the page.
        button.penDown = { p ->
            leaving = false
            anchor?.let { c -> if (state.penDown(inside((p - origin) / density - c))) close() }
        }
        button.hover = { p ->
            anchor?.let { c ->
                if (p == null) leaving = true
                else {
                    leaving = false
                    val q = (p - origin) / density - c
                    pen[0] = q
                    if (!live[0] && (q - pen[1]).getDistance() > 8f) live[0] = true
                    // 화면 가장자리에서 열면 펜이 가운데에서 떨어져 있다
                    state.resize(maxOf(230f, pen[1].getDistance() + 60f) / MENU_CLOSE_FACTOR)
                    if (state.hover(q.x, q.y)) close()
                    else if (live[0]) aim(q)
                }
            }
        }
        onDispose { button.shortcut = null; button.dismiss = null; button.penDown = null; button.hover = null }
    }
    val brush = settings.brush
    Box(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInWindow(); area = it.size }) {
        val c = anchor ?: return@Box
        BackHandler { close() }
        fun Modifier.put(x: Float, y: Float, w: Float, h: Float = w) = offset { IntOffset(((c.x + x - w / 2) * density).roundToInt(), ((c.y + y - h / 2) * density).roundToInt()) }.size(w.dp, h.dp)
        val rise = remember { Animatable(0f) }
        LaunchedEffect(Unit) { rise.animateTo(1f, tween(150)) }
        // 손가락과 펜이 닿는 자리. 닿으면 구르던 것이 멈추고, 끌어서 가리키다 떼면 골라진다
        Box(Modifier.put(0f, -15f, 292f, 282f).semantics { contentDescription = "빠른 메뉴" }.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                fun local(p: Offset) = p / density + Offset(-146f, -156f)
                val from = local(down.position)
                if (!inside(from)) return@awaitEachGesture
                val ignore = down.type == PointerType.Touch && button.penNear()
                down.consume()
                live[0] = true; pen[0] = from
                val stopped = speed != 0f
                speed = 0f
                if (!ignore) point(at(from))
                var moved = false
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    val now = local(change.position)
                    change.consume()
                    if (!change.pressed) { val pick = if (moved) hot else at(from) ?: hot; speed = 0f; if (!ignore) { if (moved || !stopped || pick != null) act(pick) }; break }
                    if ((now - from).getDistance() > 10f) moved = true
                    if (moved && !ignore) { pen[0] = now; aim(now) }
                }
            }
        })
        // 펜 부채
        val own = mine // 늦게 도는 부분이 바뀐 값을 읽지 않게 잡아 둔다
        repeat(size()) { i -> key(own, i) {
            val grow by androidx.compose.animation.core.animateFloatAsState(if (hot == Hot(Of.PEN, i)) 1f else 0f, tween(110), label = "pen")
            val out = if (i == held()) 6f else 0f
            val kind = if (own) settings.pens[i] else MyPen(brush.copy(tool = if (Nib.entries[i] == Nib.HIGHLIGHT) InkTool.HIGHLIGHTER else InkTool.PEN, nib = Nib.entries[i]))
            Box(Modifier.put(0f, -48f, 34f, PEN_LONG).graphicsLayer {
                val k = i - roll; val far = kotlin.math.abs(k)
                alpha = (3.1f - far).coerceIn(0f, 1f) * rise.value
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(.5f, 1f)
                rotationZ = k * FAN_STEP
                val r = (PEN_IN + out + (12f - out) * grow) * density * (.8f + .2f * rise.value); val a = Math.toRadians(rotationZ.toDouble())
                translationX = kotlin.math.sin(a).toFloat() * r; translationY = -kotlin.math.cos(a).toFloat() * r
                scaleX = 1f + .12f * grow; scaleY = scaleX
            }.semantics { contentDescription = if (own) "내 펜 ${i + 1}" else "펜 ${Nib.entries[i].label}"; role = Role.Button; onClick { act(Hot(Of.PEN, i)); true } }) {
                // 종이 위에 놓인 그림자
                Box(Modifier.offset(1.dp, 4.dp).size(34.dp, PEN_LONG.dp).graphicsLayer { alpha = .16f }) { PenPicture(kind, Color.Black, 34.dp, PEN_LONG.dp) }
                PenPicture(kind, if (own) kind.tint(settings) else Color(brush.color), 34.dp, PEN_LONG.dp)
            }
        } }
        // 굵기와 색
        for (h in dots()) key(h) {
            val on = hot == h; val at = dot(h)
            Box(Modifier.put(at.x, at.y, 44f).graphicsLayer { alpha = rise.value }.semantics {
                contentDescription = if (h.of == Of.COLOR) "고리 색 ${h.i + 1}" else "굵기 %.1fmm".format(sizes()[h.i]); role = Role.Button; onClick { act(h); true }
            }, Alignment.Center) {
                if (h.of == Of.COLOR) {
                    val color = colors[h.i]; val now = color == brush.color
                    val s by androidx.compose.animation.core.animateDpAsState(if (on) 30.dp else if (now) 26.dp else 20.dp, tween(110), label = "dot")
                    if (now) Box(Modifier.size(s + 8.dp).border(2.dp, Color(color), CircleShape))
                    Box(Modifier.size(s).background(Color(color), CircleShape).border(1.dp, scheme.outline.copy(alpha = .25f), CircleShape))
                } else {
                    val mm = sizes()[h.i]; val now = kotlin.math.abs(mm - brush.mm) < .05f
                    val s by androidx.compose.animation.core.animateDpAsState((5 + h.i * 3).dp + if (on) 5.dp else 0.dp, tween(110), label = "dot")
                    // 흰 종이와 어두운 책상 어디서나 보이는 색
                    Box(Modifier.size(s + 3.dp).background(Color.White.copy(alpha = if (now || on) 1f else .5f), CircleShape), Alignment.Center) { Box(Modifier.size(s).background(Color(if (now || on) 0xff292e36 else 0xffa4abb4), CircleShape)) }
                }
            }
        }
        // 가운데: 지금 써질 획. 누르면 펜 종류와 내 펜이 바뀐다
        val aimed = hot?.takeIf { it.of == Of.PEN && it.i < size() }?.i
        val look = when { aimed == null -> brush; mine -> settings.pens[aimed].takeIf { !it.laser }?.brush; else -> brush.copy(nib = Nib.entries[aimed], tool = if (Nib.entries[aimed] == Nib.HIGHLIGHT) InkTool.HIGHLIGHTER else InkTool.PEN) }
        val ink = when { hot?.of == Of.COLOR -> Color(colors.getOrElse(hot!!.i) { brush.color }); mine && aimed != null -> settings.pens[aimed].tint(settings); else -> Color((look ?: brush).color) }
        val thick = mmDp(if (hot?.of == Of.WIDTH) sizes().getOrElse(hot!!.i) { brush.mm } else (look ?: brush).mm, 1.6f, 13f)
        Box(Modifier.put(0f, 0f, HUB * 2).graphicsLayer { alpha = rise.value; scaleX = .86f + .14f * rise.value; scaleY = scaleX }.shadow(14.dp, CircleShape).background(scheme.surface, CircleShape)
            .semantics { contentDescription = if (mine) "펜 종류 보기" else "내 펜 보기"; role = Role.Button; onClick { act(Hot(Of.HUB)); true } }, Alignment.Center) {
            Canvas(Modifier.size(70.dp, 50.dp)) {
                val u = size.width / 70f
                val line = Path().apply { moveTo(8 * u, 30 * u); cubicTo(16 * u, 10 * u, 24 * u, 10 * u, 28 * u, 24 * u); cubicTo(32 * u, 38 * u, 40 * u, 42 * u, 46 * u, 26 * u); cubicTo(52 * u, 10 * u, 56 * u, 14 * u, 62 * u, 20 * u) }
                drawPath(line, ink.copy(alpha = if (look?.tool == InkTool.HIGHLIGHTER) .55f else 1f), style = Stroke(thick.toPx(), cap = StrokeCap.Round))
            }
        }
        val name = when { hot?.of == Of.HUB -> if (mine) "펜 종류 보기" else "내 펜 보기"; mine -> (aimed ?: held()).let { i -> settings.pens.getOrNull(i)?.let { if (it.laser) "레이저" else it.brush.activeNib.label } ?: "내 펜" }; hot?.of == Of.WIDTH -> "%.1fmm".format(sizes().getOrElse(hot!!.i) { brush.mm }); else -> (look ?: brush).activeNib.label }
        Text(name, Modifier.put(0f, 63f, 90f, 22f).background(scheme.surface.copy(alpha = .88f), CircleShape).padding(top = 2.dp), color = scheme.onSurface, style = MaterialTheme.typography.labelMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, maxLines = 1, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (hint) Text("부채 끝으로 가져가면 펜이 주르륵 넘어가요. 종이에 닿거나 단추를 누르면 골라져요",
            Modifier.offset { IntOffset(((c.x - 120) * density).roundToInt(), ((c.y + 128) * density).roundToInt()) }
                .width(240.dp).background(scheme.surface.copy(alpha = .92f), RoundedCornerShape(12.dp)).padding(8.dp),
            style = MaterialTheme.typography.labelMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}
