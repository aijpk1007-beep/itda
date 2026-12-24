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
    /** Held still in the air this long the menu opens at once: point at an item and let go to take it. */
    var hold: ((Offset) -> Unit)? = null
    var drop: (() -> Unit)? = null
    var slop = 24f
    private var pressedAt = 0L
    private var pressed = Offset.Zero
    private var holding = false
    // Pen hovering over the screen: a position, or null when the pen left the hover range.
    var hover: ((Offset?) -> Unit)? = null

    /** A finger next to a pen is a palm: menu items ignore it. */
    fun penNear(now: Long = SystemClock.uptimeMillis()) = now - lastPen in 0..1000L

    private fun reset() {
        button = PenButton()
        touching = false
        holding = false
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
                return
            }
            MotionEvent.ACTION_CANCEL -> {
                touching = false
                button.use()
                return
            }
        }
        val up = action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP
        val contact = touching || up
        val began = down && !button.held
        val released = button.update(down, contact, event.eventTime)
        if (began && !contact && dismiss?.invoke() == true) button.use()
        else if (began) { pressedAt = event.eventTime; pressed = point }
        if (contact) holding = false
        else if (holding && !down) { holding = false; drop?.invoke() }
        else if (button.waiting && !holding && hold != null && event.eventTime - pressedAt >= HOLD_MS && (point - pressed).getDistance() <= slop) {
            holding = true
            button.use()
            hold?.invoke(point)
        }
        if (released) shortcut?.invoke(point)
        if (up) touching = false
    }
}

private const val HOLD_MS = 500L
private enum class Page { MAIN, PENS, COLORS, WHEEL, WIDTH, FAVORITES }

// 자리는 어느 쪽을 펼쳐도 바뀌지 않는다 (가운데에서 dp)
private const val DISC = 84f
private const val SLOT = 58f
private const val RING = 112f
private const val REACH = 138f
private const val FAN = 150f
private const val FAN_R = 270f
private const val STEP = 15f
private const val SHOWN = 5
private const val ARC = 1.08

/** 메뉴의 한 칸. x, y는 가운데에서 잰 dp. [opens]면 펜을 올려 두기만 해도 펼쳐진다 */
private class Spot(val key: String, val label: String, val x: Float, val y: Float, val r: Float, val opens: Boolean = false,
                   val tall: Float = r, val act: () -> Unit)

private fun turn(angle: Float, r: Float) = Offset(kotlin.math.cos(Math.toRadians(angle.toDouble())).toFloat() * r,
    kotlin.math.sin(Math.toRadians(angle.toDouble())).toFloat() * r)

/**
 * S펜 단추로 여는 둥근 메뉴. 처음 자리에서 움직이지 않고, 색과 굵기는 둘레에 고리로, 펜은 부채로 펼쳐진다.
 * 펜이 조금이라도 움직이기 전에는 아무 칸도 반응하지 않는다.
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
    var area by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    var page by remember { mutableStateOf(Page.MAIN) }
    var hot by remember { mutableStateOf<String?>(null) }
    var holding by remember { mutableStateOf(false) }
    var roll by remember { mutableFloatStateOf(0f) }
    var edge by remember { mutableIntStateOf(0) }
    var leaving by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf(false) }
    val state = remember { RadialMenuState() }
    // 펜이 마지막으로 있던 자리와, 움직였는지를 재는 기준 자리 (가운데에서 dp)
    val pen = remember { arrayOf(Offset.Zero, Offset.Zero) }
    val live = remember { booleanArrayOf(false) }

    fun close() { state.close(); anchor = null; leaving = false; hint = false; hot = null; holding = false; edge = 0 }
    fun go(to: Page) {
        page = to
        hot = null
        edge = 0
        live[0] = false
        pen[1] = pen[0]
        if (to == Page.PENS || to == Page.FAVORITES) {
            val at = if (to == Page.PENS) Nib.entries.indexOf(settings.brush.activeNib) else settings.penAt ?: 0
            val size = if (to == Page.PENS) Nib.entries.size else settings.pens.size
            roll = (at - 2f).coerceIn(0f, (size - SHOWN).coerceAtLeast(0).toFloat())
        }
    }
    fun apply(change: () -> Unit) {
        focus.clearFocus()
        model.clearSelection()
        settings.exitSpecial()
        settings.erasing = false
        change()
        settings.panel = false
    }
    fun open(point: Offset, held: Boolean) {
        if (model.busy || !settings.penButton.opens) return
        settings.exitSpecial()
        focus.clearFocus()
        model.clearSelection()
        val local = (point - origin) / density
        val w = area.width / density
        val h = area.height / density
        fun fit(v: Float, all: Float) = if (all < 2 * REACH) all / 2 else v.coerceIn(REACH, all - REACH)
        val at = Offset(fit(local.x, w), fit(local.y, h))
        anchor = at
        pen[0] = local - at
        go(Page.MAIN)
        leaving = false
        holding = held
        state.open(0f, 0f, DISC)
        hint = !settings.menuHintSeen
        if (hint) settings.seeMenuHint()
    }
    fun up() = (anchor?.y ?: 0f) >= FAN + 58f
    /** 부채 위의 자리. 가운데 다섯만 또렷하다 */
    fun fan(i: Int, size: Int): Offset {
        val k = if (size <= SHOWN) i - (size - 1) / 2f else i - roll - 2f
        val a = Math.toRadians((k * STEP).toDouble())
        val y = FAN - (1 - kotlin.math.cos(a).toFloat()) * FAN_R * .55f
        return Offset(kotlin.math.sin(a).toFloat() * FAN_R, if (up()) -y else y)
    }
    fun shown(i: Int, size: Int) = size <= SHOWN || i - roll in -.6f..(SHOWN - .4f)
    fun ring() = (settings.recent + settings.custom + PaperColors.palette).distinct().take(10)
    fun spots(): List<Spot> {
        fun slot(key: String, label: String, angle: Float, to: Page? = null, act: () -> Unit = { go(if (page == to) Page.MAIN else to!!) }) =
            turn(angle, SLOT).let { Spot(key, label, it.x, it.y, 22f, to != null, act = act) }
        val base = listOf(
            Spot("mid", "펜 종류 펼치기", 0f, 0f, 32f) { go(if (page == Page.PENS) Page.MAIN else Page.PENS) },
            slot("undo", "실행 취소", -135f) { model.replay(true) },
            slot("redo", "다시 실행", -45f) { model.replay(false) },
            slot("color", "색 고르기", 0f, Page.COLORS),
            slot("eraser", "빠른 지우개", 45f) { apply { settings.erasing = true }; close() },
            slot("pens", "펜 종류", 90f, Page.PENS),
            slot("star", "내 펜", 135f, Page.FAVORITES),
            slot("width", "굵기 고르기", 180f, Page.WIDTH))
        return base + when (page) {
            Page.COLORS -> ring().let { all ->
                val gap = 360f / (all.size + 1)
                all.mapIndexed { i, c -> turn(-90 + i * gap, RING).let { Spot("c$i", "고리 색 ${i + 1}", it.x, it.y, 22f) {
                    apply { settings.applyBrush(settings.brush.copy(color = c)) }; close() } } } +
                    turn(-90 + all.size * gap, RING).let { Spot("wheel", "무지개 색 고르기", it.x, it.y, 22f) { go(Page.WHEEL) } }
            }
            Page.PENS -> Nib.entries.mapIndexedNotNull { i, nib -> if (!shown(i, Nib.entries.size)) null else fan(i, Nib.entries.size).let {
                Spot("p$i", "펜 ${nib.label}", it.x, it.y, 32f, tall = 56f) {
                    apply {
                        if (nib == Nib.HIGHLIGHT) settings.choose(InkTool.HIGHLIGHTER)
                        else {
                            settings.choose(InkTool.PEN)
                            settings.applyBrush(settings.withNib(nib))
                        }
                    }
                    close()
                } } }
            Page.FAVORITES -> settings.pens.indices.mapNotNull { i -> if (!shown(i, settings.pens.size)) null else fan(i, settings.pens.size).let {
                Spot("f$i", "내 펜 ${i + 1}", it.x, it.y, 32f, tall = 56f) { apply { settings.press(i, false) }; close() } } }
            else -> emptyList()
        }
    }
    fun at(p: Offset) = spots().filter { kotlin.math.abs(p.x - it.x) <= it.r && kotlin.math.abs(p.y - it.y) <= it.tall }
        .minByOrNull { Offset(p.x - it.x, p.y - it.y).getDistance() }
    fun onFan(p: Offset) = (page == Page.PENS || page == Page.FAVORITES) && kotlin.math.abs(p.x) <= 172f && kotlin.math.abs(p.y - (if (up()) -FAN else FAN) * .94f) <= 72f
    /** 무지개 판의 가운데 높이 */
    fun wheelY(): Float {
        val h = area.height / density
        val c = anchor?.y ?: 0f
        val want = if (c - DISC - 8 - 250 >= 0) -DISC - 8 - 125 else DISC + 8 + 125
        return if (h < 250) h / 2 - c else (c + want).coerceIn(125f, h - 125f) - c
    }
    fun inside(p: Offset) = p.getDistance() <= DISC || onFan(p) || (page == Page.COLORS || page == Page.WIDTH) && p.getDistance() <= REACH ||
        page == Page.WHEEL && kotlin.math.abs(p.x) <= 112f && kotlin.math.abs(p.y - wheelY()) <= 125f
    fun point(key: String?) {
        if (hot == key) return
        hot = key
        if (key != null) view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
    }

    LaunchedEffect(leaving) {
        // The pen leaving the screen also ends a tap on the menu with a hover exit, so wait a moment for a contact.
        if (leaving) { delay(450); close() }
    }
    LaunchedEffect(hot, page) {
        val spot = spots().firstOrNull { it.key == hot && it.opens } ?: return@LaunchedEffect
        delay(260)
        val to = page
        if (anchor != null) when (spot.key) {
            "color" -> if (to != Page.COLORS) go(Page.COLORS)
            "width" -> if (to != Page.WIDTH) go(Page.WIDTH)
            "star" -> if (to != Page.FAVORITES) go(Page.FAVORITES)
            "pens" -> if (to != Page.PENS) go(Page.PENS)
        }
    }
    // 부채 끝에 펜을 대고 있으면 나머지 펜이 따라 나온다
    LaunchedEffect(edge) {
        val last = ((if (page == Page.PENS) Nib.entries.size else settings.pens.size) - SHOWN).coerceAtLeast(0).toFloat()
        var before = 0L
        while (edge != 0 && (if (edge > 0) roll < last else roll > 0f)) withFrameNanos { now ->
            if (before != 0L) roll = (roll + edge * (now - before) / 1e9f * 3.2f).coerceIn(0f, last)
            before = now
            point(at(pen[0])?.key)
        }
    }
    DisposableEffect(model, button) {
        button.slop = 10 * density
        button.palm = 96 * density
        button.shortcut = { open(it, false) }
        button.hold = { if (settings.penButton.opens && anchor == null) open(it, true) }
        button.drop = {
            val spot = spots().firstOrNull { it.key == hot }
            holding = false
            if (spot != null) spot.act() else if (live[0] && page == Page.MAIN) close()
        }
        // 메뉴가 열린 채 단추를 누르면 가리킨 것을 고른다. 가리킨 것이 없으면 닫는다
        button.dismiss = {
            val open = anchor != null
            if (open) spots().firstOrNull { it.key == hot }?.act?.invoke() ?: close()
            open
        }
        // Starting to write outside closes the menu; the stroke itself still reaches the page.
        button.penDown = { p ->
            leaving = false
            anchor?.let { c -> if (state.penDown(!holding && inside((p - origin) / density - c))) close() }
        }
        button.hover = { p ->
            anchor?.let { c ->
                if (p == null) leaving = true
                else {
                    leaving = false
                    val q = (p - origin) / density - c
                    pen[0] = q
                    if (!live[0] && (q - pen[1]).getDistance() > 8f) live[0] = true
                    val far = when (page) { Page.MAIN -> 140f; Page.WHEEL -> 380f; Page.PENS, Page.FAVORITES -> 270f; else -> 190f }
                    // 화면 가장자리에서 열면 펜이 가운데에서 떨어져 있다
                    state.resize(maxOf(far, pen[1].getDistance() + 40f) / MENU_CLOSE_FACTOR)
                    if (state.hover(q.x, q.y)) close()
                    else if (live[0]) {
                        point(at(q)?.key)
                        edge = if (onFan(q) && kotlin.math.abs(q.x) > 100f) (if (q.x > 0) 1 else -1) else 0
                    }
                }
            }
        }
        onDispose { button.shortcut = null; button.dismiss = null; button.penDown = null; button.hover = null; button.hold = null; button.drop = null }
    }
    val brush = settings.brush
    fun width(p: Offset) {
        val kind = settings.brush.kind
        val max = ((kind.maxMm - kind.minMm) / MM_STEP).roundToInt() + 1
        val units = arcValue(kotlin.math.atan2(-p.y.toDouble(), -p.x.toDouble()), -ARC, ARC, max)
        settings.applyBrush(settings.brush.withMm(kind.minMm + (units - 1) * MM_STEP))
    }
    Box(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInWindow(); area = it.size }) {
        val c = anchor ?: return@Box
        BackHandler { close() }
        fun Modifier.put(x: Float, y: Float, w: Float, h: Float = w) = offset { IntOffset(((c.x + x - w / 2) * density).roundToInt(), ((c.y + y - h / 2) * density).roundToInt()) }.size(w.dp, h.dp)
        /** 손가락과 펜이 닿는 자리. 펜 단추를 누르고 있는 동안에는 두지 않아서, 그대로 닿으면 지우개가 된다 */
        fun Modifier.touch(x: Float, y: Float, w: Float, h: Float = w) = if (holding) this else pointerInput(page) {
            awaitEachGesture {
                val down = awaitFirstDown()
                val ignore = down.type == PointerType.Touch && button.penNear()
                down.consume()
                fun local(p: Offset) = p / density + Offset(x - w / 2, y - h / 2)
                val from = local(down.position)
                val first = roll
                val arc = page == Page.WIDTH && from.getDistance() > DISC && from.x < 0 && !ignore
                if (arc) width(from) else if (!ignore) point(at(from)?.key)
                var slid = false
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    val now = local(change.position)
                    if (!change.pressed) {
                        change.consume()
                        val spot = at(now)
                        hot = null
                        if (!arc && !slid && !ignore && spot != null && spot.key == at(from)?.key) spot.act()
                        break
                    }
                    if (arc) width(now)
                    else if (!ignore && onFan(from) && (slid || kotlin.math.abs(now.x - from.x) > 8f)) {
                        slid = true
                        val size = if (page == Page.PENS) Nib.entries.size else settings.pens.size
                        roll = (first - (now.x - from.x) / 68f).coerceIn(0f, (size - SHOWN).coerceAtLeast(0).toFloat())
                    }
                    change.consume()
                }
            }
        }
        val bloom = remember(page) { Animatable(0f) }
        LaunchedEffect(page) { bloom.animateTo(1f, tween(170)) }
        val rise = remember { Animatable(0f) }
        LaunchedEffect(Unit) { rise.animateTo(1f, tween(130)) }
        val spots = spots()

        if (page == Page.COLORS || page == Page.WIDTH) Box(Modifier.put(0f, 0f, REACH * 2).clip(CircleShape).touch(0f, 0f, REACH * 2))
        if (page == Page.WIDTH) {
            val kind = brush.kind
            val ink = scheme.onSurface
            val rest = androidx.compose.ui.graphics.lerp(scheme.surface, ink, .22f)
            Canvas(Modifier.put(0f, 0f, REACH * 2).semantics { contentDescription = "굵기 호" }.graphicsLayer { alpha = bloom.value; scaleX = .8f + .2f * bloom.value; scaleY = scaleX }) {
                val r = RING.dp.toPx()
                fun spot(a: Double) = center - Offset(kotlin.math.cos(a).toFloat(), kotlin.math.sin(a).toFloat()) * r
                val fraction = kind.fraction(brush.mm)
                val steps = 48
                for (i in 0 until steps) {
                    val t = i / (steps - 1f)
                    drawLine(scheme.surface, spot(-ARC + 2 * ARC * t), spot(-ARC + 2 * ARC * (i + 1) / (steps - 1f)), (10f + 12f * t).dp.toPx(), StrokeCap.Round)
                }
                for (i in 0 until steps - 1) {
                    val t = i / (steps - 1f)
                    drawLine(if (t <= fraction) ink else rest, spot(-ARC + 2 * ARC * t), spot(-ARC + 2 * ARC * (i + 1) / (steps - 1f)), (2f + 12f * t).dp.toPx(), StrokeCap.Round)
                }
                val knob = spot(-ARC + 2 * ARC * fraction)
                drawCircle(scheme.surface, 12.dp.toPx(), knob)
                drawCircle(Color(brush.color), 9.dp.toPx(), knob)
            }
            Text("%.2f".format(brush.mm) + "mm", Modifier.put(0f, -RING, 84f, 28f).background(scheme.surface, CircleShape).padding(top = 5.dp),
                style = MaterialTheme.typography.labelMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        Box(Modifier.put(0f, 0f, DISC * 2).graphicsLayer { alpha = rise.value; scaleX = .75f + .25f * rise.value; scaleY = scaleX }
            .shadow(10.dp, CircleShape).background(scheme.surface, CircleShape).border(1.dp, scheme.outline.copy(alpha = .3f), CircleShape)
            .semantics { contentDescription = "빠른 메뉴" }.clip(CircleShape).touch(0f, 0f, DISC * 2))
        if (page == Page.PENS || page == Page.FAVORITES) {
            val y = (if (up()) -FAN else FAN) * .94f
            Box(Modifier.put(0f, y, 344f, 144f).touch(0f, y, 344f, 144f))
        }
        for (s in spots) key(s.key) {
            val fanned = s.tall != s.r
            val outer = fanned || s.key == "wheel" || s.key[0] == 'c' && s.key != "color"
            val grow by androidx.compose.animation.core.animateFloatAsState(if (hot == s.key) 1.14f else 1f, tween(90), label = "hot")
            val on = when (s.key) {
                "eraser" -> settings.erasing
                "color" -> page == Page.COLORS || page == Page.WHEEL
                "width" -> page == Page.WIDTH
                "pens" -> page == Page.PENS
                "star" -> page == Page.FAVORITES
                else -> false
            }
            Box((if (fanned) Modifier.put(s.x, s.y, 60f, 112f) else Modifier.put(s.x, s.y, s.r * 2))
                .semantics { contentDescription = s.label; role = Role.Button; onClick(s.label) { s.act(); true } }
                .graphicsLayer {
                    val b = if (outer) bloom.value else rise.value
                    val edge = if (fanned) (1f - (kotlin.math.abs(s.x) - 150f).coerceAtLeast(0f) / 20f).coerceIn(0f, 1f) else 1f
                    alpha = b * edge
                    translationX = -s.x * density * .4f * (1 - b)
                    translationY = -s.y * density * .4f * (1 - b)
                    scaleX = grow * (.6f + .4f * b)
                    scaleY = scaleX
                }, contentAlignment = Alignment.Center) {
                if (!fanned) Box(Modifier.matchParentSize().background(if (on || hot == s.key) scheme.primaryContainer else Color.Transparent, CircleShape))
                when {
                    s.key == "mid" -> PenArt(brush.activeNib, Color(brush.color), Modifier.size(58.dp))
                    s.key == "undo" -> Icon(Icons.AutoMirrored.Filled.Undo, null)
                    s.key == "redo" -> Icon(Icons.AutoMirrored.Filled.Redo, null)
                    s.key == "eraser" -> Icon(EraserIcon, null)
                    s.key == "pens" -> Icon(Icons.Default.Edit, null)
                    s.key == "star" -> Icon(Icons.Default.Star, null)
                    s.key == "width" -> Box(Modifier.size(mmDp(brush.mm, 3f, 22f)).background(scheme.onSurface, CircleShape))
                    s.key == "color" -> Box(Modifier.size(23.dp).background(Color(brush.color), CircleShape).border(1.dp, scheme.outline, CircleShape))
                    s.key == "wheel" -> Box(Modifier.size(28.dp).background(Gradient.sweepGradient((0..6).map { Color.hsv(it * 60f, 1f, 1f) }), CircleShape))
                    fanned -> {
                        val i = s.key.drop(1).toInt()
                        val mine = if (s.key[0] == 'p') Nib.entries[i] == brush.activeNib && !settings.erasing else i == settings.penAt
                        val shape = RoundedCornerShape(20.dp)
                        Column(Modifier.fillMaxSize().shadow(5.dp, shape).background(if (hot == s.key) scheme.primaryContainer else scheme.surface, shape)
                            .border(if (mine) 2.5.dp else 1.dp, if (mine) scheme.primary else scheme.outline.copy(alpha = .3f), shape).padding(top = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            // 펜 그림은 비스듬히 그려져 있어 세워서 쓴다
                            Box(Modifier.height(78.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                if (s.key[0] == 'p') PenArt(Nib.entries[i], Color(brush.color), Modifier.requiredSize(74.dp).rotate(-45f))
                                else settings.pens[i].let { PenPicture(it, it.tint(settings), 44.dp, 72.dp) }
                            }
                            Text(if (s.key[0] == 'p') Nib.entries[i].label else "${i + 1}", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                        }
                    }
                    else -> ring().getOrNull(s.key.drop(1).toInt())?.let { color ->
                        if (color == brush.color) Box(Modifier.size(38.dp).border(2.5.dp, scheme.primary, CircleShape))
                        Box(Modifier.size(28.dp).shadow(2.dp, CircleShape).background(Color(color), CircleShape).border(1.dp, scheme.outline.copy(alpha = .3f), CircleShape))
                    }
                }
            }
        }
        if (page == Page.WHEEL) Column(Modifier.put(0f, wheelY(), 216f, 250f).shadow(8.dp, RoundedCornerShape(28.dp)).background(scheme.surface, RoundedCornerShape(28.dp))
            .pointerInput(Unit) { detectTapGestures {} }.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            var hs by remember { mutableStateOf(0f to 1f) }
            var value by remember { mutableFloatStateOf(1f) }
            val color = Color.hsv(hs.first, hs.second, value)
            Canvas(Modifier.size(128.dp).pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val radius = size.width / 2f
                    fun pick(p: Offset) { hs = wheelHS(p.x / radius - 1, p.y / radius - 1) }
                    down.consume()
                    pick(down.position)
                    drag(down.id) { it.consume(); pick(it.position) }
                }
            }) {
                drawCircle(Gradient.sweepGradient((0..6).map { Color.hsv(it * 60f, 1f, 1f) }))
                drawCircle(Gradient.radialGradient(listOf(Color.White, Color.White.copy(alpha = 0f)), radius = size.width / 2))
                drawCircle(Color.Black.copy(alpha = 1 - value))
                val angle = Math.toRadians(hs.first.toDouble())
                val at = center + Offset(kotlin.math.cos(angle).toFloat(), kotlin.math.sin(angle).toFloat()) * (hs.second * size.width / 2)
                drawCircle(Color.Black, 6.dp.toPx(), at)
                drawCircle(Color.White, 4.dp.toPx(), at)
            }
            Slider(value, { value = it }, Modifier.height(44.dp))
            Button({ apply { settings.addColor(color.toArgb()) }; close() }, Modifier.semantics { contentDescription = "무지개 색 적용" }) {
                Box(Modifier.size(20.dp).background(color, CircleShape).border(1.dp, scheme.surface, CircleShape))
                Text("이 색 쓰기", Modifier.padding(start = 8.dp))
            }
        }
        if (hint && page == Page.MAIN) Text("펜을 올려 두면 펼쳐지고, 멀어지면 닫혀요. 단추를 누른 채 가리키고 떼도 골라져요",
            Modifier.offset { IntOffset(((c.x - 120) * density).roundToInt(), ((c.y + DISC + 8) * density).roundToInt()) }
                .width(240.dp).background(scheme.surface.copy(alpha = .9f), RoundedCornerShape(12.dp)).padding(8.dp),
            style = MaterialTheme.typography.labelMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

// A small vector pen: each nib has its own tip and body shape; the body is painted in the current colour.
@Composable
internal fun PenArt(nib: Nib, color: Color, modifier: Modifier = Modifier) {
    val steel = Color(0xff9aa1ad)
    val gold = Color(0xffd4a93a)
    val dark = Color(0xff2b2b30)
    val outline = MaterialTheme.colorScheme.onSurface.copy(alpha = .6f)
    Canvas(modifier) {
        val u = size.minDimension / 40f
        rotate(45f, center) {
            fun p(vararg xy: Float) = Path().apply {
                moveTo(xy[0] * u, xy[1] * u)
                for (k in 2 until xy.size step 2) lineTo(xy[k] * u, xy[k + 1] * u)
                close()
            }
            fun fill(path: Path, c: Color) { drawPath(path, c); drawPath(path, outline, style = Stroke(1f * u)) }
            fun body(half: Float, top: Float, bottom: Float, c: Color = color) {
                val at = Offset((20 - half) * u, top * u)
                val box = androidx.compose.ui.geometry.Size(2 * half * u, (bottom - top) * u)
                val r = androidx.compose.ui.geometry.CornerRadius(2.5f * u)
                drawRoundRect(c, at, box, r)
                drawRoundRect(outline, at, box, r, style = Stroke(1.1f * u))
            }
            when (nib) {
                Nib.FOUNTAIN -> {
                    body(4f, 1f, 22f)
                    drawRect(gold, Offset(15.5f * u, 20f * u), androidx.compose.ui.geometry.Size(9f * u, 2.5f * u))
                    // A split metal nib with a breather hole.
                    val tip = Path().apply {
                        moveTo(15.5f * u, 22.5f * u); lineTo(24.5f * u, 22.5f * u)
                        quadraticBezierTo(24f * u, 31f * u, 20f * u, 39f * u)
                        quadraticBezierTo(16f * u, 31f * u, 15.5f * u, 22.5f * u); close()
                    }
                    fill(tip, gold)
                    drawCircle(outline, 1.3f * u, Offset(20 * u, 28f * u))
                    drawLine(outline, Offset(20 * u, 29.5f * u), Offset(20 * u, 38.5f * u), 1f * u)
                }
                Nib.CALLIGRAPHY -> {
                    body(4f, 1f, 22f)
                    drawRect(gold, Offset(15.5f * u, 20f * u), androidx.compose.ui.geometry.Size(9f * u, 2.5f * u))
                    // A flat, slanted chisel nib.
                    fill(p(15.5f, 22.5f, 24.5f, 22.5f, 24.5f, 31f, 15.5f, 39f), gold)
                }
                Nib.PAINT -> {
                    body(4.5f, 1f, 21f)
                    fill(p(15f, 21f, 25f, 21f, 24f, 25f, 16f, 25f), steel)
                    val tip = Path().apply {
                        moveTo(15.5f * u, 25f * u); lineTo(24.5f * u, 25f * u)
                        quadraticBezierTo(28f * u, 33f * u, 20f * u, 40f * u)
                        quadraticBezierTo(12f * u, 33f * u, 15.5f * u, 25f * u); close()
                    }
                    fill(tip, dark)
                }
                Nib.BALL -> {
                    body(3f, 1f, 24f)
                    drawRect(steel, Offset(18.2f * u, 3f * u), androidx.compose.ui.geometry.Size(1.4f * u, 8f * u))
                    fill(p(17f, 24f, 23f, 24f, 20.9f, 35f, 19.1f, 35f), steel)
                    drawCircle(dark, 1.5f * u, Offset(20 * u, 36.2f * u))
                }
                Nib.SIGN -> {
                    body(4.5f, 1f, 25f)
                    drawRect(Color.White.copy(alpha = .5f), Offset(15.5f * u, 22f * u),
                        androidx.compose.ui.geometry.Size(9f * u, 3f * u))
                    fill(p(16.5f, 25f, 23.5f, 25f, 22f, 31f, 18f, 31f), dark)
                    // Round felt tip.
                    drawCircle(color, 3.4f * u, Offset(20 * u, 34.5f * u))
                    drawCircle(outline, 3.4f * u, Offset(20 * u, 34.5f * u), style = Stroke(1f * u))
                }
                Nib.BRUSH -> {
                    body(3f, 1f, 22f)
                    fill(p(16.5f, 22f, 23.5f, 22f, 22.5f, 26f, 17.5f, 26f), steel)
                    val tip = Path().apply {
                        moveTo(17f * u, 26f * u); lineTo(23f * u, 26f * u)
                        quadraticBezierTo(25.5f * u, 33f * u, 20.5f * u, 40f * u)
                        quadraticBezierTo(15f * u, 33f * u, 17f * u, 26f * u); close()
                    }
                    fill(tip, dark)
                }
                Nib.PENCIL -> {
                    body(4.2f, 1f, 24f)
                    // Metal band and an eraser end.
                    drawRect(steel, Offset(15.8f * u, 4f * u), androidx.compose.ui.geometry.Size(8.4f * u, 3f * u))
                    fill(p(15.8f, 24f, 24.2f, 24f, 20f, 36f), Color(0xffe6c48f))
                    drawPath(p(18.2f, 31f, 21.8f, 31f, 20f, 36f), dark)
                }
                Nib.MARKER -> {
                    body(6f, 1f, 22f)
                    fill(p(14f, 22f, 26f, 22f, 26f, 28f, 14f, 28f), dark)
                    // Wide square tip.
                    val tip = p(14.5f, 28f, 25.5f, 28f, 25.5f, 38f, 14.5f, 38f)
                    fill(tip, color)
                }
                Nib.HIGHLIGHT -> {
                    body(6f, 1f, 22f)
                    fill(p(14f, 22f, 26f, 22f, 26f, 27f, 14f, 27f), dark)
                    // Slanted chisel tip in a see-through colour.
                    fill(p(14f, 27f, 26f, 27f, 26f, 32f, 18f, 39f, 14f, 39f), color.copy(alpha = .6f))
                }
            }
        }
    }
}
