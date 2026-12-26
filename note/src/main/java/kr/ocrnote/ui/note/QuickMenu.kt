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
    /** 지금 닿은 펜이 떠 있던 메뉴를 닫았다. 그 펜으로 쓰면 써지고, 톡 찍기만 했으면 종이에 남기지 않는다 */
    var closing = false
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
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) { closing = false; penDown?.invoke(point) }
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
private const val COLOR_AT = 106f
private const val WIDTH_AT = 88f
/** 고른 뒤 펜을 띄운 채 메뉴 끝에서 이만큼(dp) 멀어지면 저절로 닫는다 */
private const val AWAY = 48f
/** 연 직후에 또 누른 것은 닫으라는 뜻이 아니다 */
private const val JUST_OPENED = 450L

private fun turn(angle: Float, r: Float) = Offset(kotlin.math.cos(Math.toRadians(angle.toDouble())).toFloat() * r,
    kotlin.math.sin(Math.toRadians(angle.toDouble())).toFloat() * r)
/** 위쪽이 0도, 오른쪽이 양수 */
private fun Offset.lean() = Math.toDegrees(kotlin.math.atan2(x.toDouble(), -y.toDouble())).toFloat()

/** 1초에 [speed]자루로 밀고 놓으면 어디에 서는가. 늘 펜 하나에 맞춰 선다 */
internal fun rollStop(at: Float, speed: Float, last: Int) = (at + speed * .22f).roundToInt().coerceIn(0, last)
/** 부채를 [degrees]만큼 돌린 뒤의 자리. 펜이 손을 따라가므로 오른쪽으로 돌리면 앞의 펜이 온다 */
internal fun rollBy(at: Float, degrees: Float, last: Int) = (at - degrees / FAN_STEP).coerceIn(0f, last.toFloat())
/** 부채를 찍은 각도에서 가장 가까운 펜 */
internal fun nearPen(at: Float, degrees: Float, last: Int) = (degrees / FAN_STEP + at).roundToInt().coerceIn(0, last)

/**
 * S펜 단추로 여는 메뉴. 위는 펜 부채, 왼쪽 아래는 굵기, 오른쪽 아래는 색이고 가운데에 지금 써질 획이 보인다.
 * 부채는 밀면 손을 따라 돌고, 대면 가장 가까운 펜이 골라진다. 골라도 떠 있어서 이어서 고르고 확인한다.
 * 메뉴 밖에서 쓰기 시작하면 닫히면서 그 획이 그대로 써진다. 톡 찍기만 하면 닫히기만 한다. 고른 뒤에 펜이 멀어져도 닫힌다.
 * 손가락과 손바닥에는 반응하지 않는다.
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
    var hint by remember { mutableStateOf(false) }
    var colors by remember { mutableStateOf(emptyList<Int>()) }
    var opened by remember { mutableLongStateOf(0L) }
    /** 연 뒤로 펜, 색, 굵기를 골랐는가 */
    var picked by remember { mutableStateOf(false) }
    /** 메뉴 밖에 닿은 펜은 아래의 종이와 도구 줄이 받는다 */
    val through = remember { booleanArrayOf(false) }
    val scope = rememberCoroutineScope()
    val spin = remember { arrayOfNulls<Job>(1) }

    fun close() { spin[0]?.cancel(); anchor = null; hint = false; hot = null }
    fun size() = if (mine) settings.pens.size else Nib.entries.size
    fun held() = if (settings.erasing) -1 else if (mine) settings.penAt else Nib.entries.indexOf(settings.brush.activeNib)
    fun sizes() = settings.presets(settings.brush.kind).take(5)
    fun center() { spin[0]?.cancel(); roll = held().coerceAtLeast(0).coerceAtMost(size() - 1).toFloat(); hot = null }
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
        opened = SystemClock.uptimeMillis()
        picked = false; through[0] = false
        mine = false
        colors = (settings.recent + settings.custom + PaperColors.palette).distinct().take(7).let { if (settings.brush.color in it) it else listOf(settings.brush.color) + it.dropLast(1) }
        center()
        hint = !settings.menuHintSeen
        if (hint) settings.seeMenuHint()
    }
    fun dot(h: Hot) = if (h.of == Of.COLOR) turn(78f - h.i * 14f, COLOR_AT) else turn(180f - h.i * 21f, WIDTH_AT)
    fun dots() = if (mine) emptyList() else sizes().indices.map { Hot(Of.WIDTH, it) } + colors.indices.map { Hot(Of.COLOR, it) }
    fun fan(p: Offset) = p.y < 20f && p.getDistance() in HUB - 2..190f
    fun at(p: Offset): Hot? {
        if (p.getDistance() < HUB - 2) return Hot(Of.HUB)
        val dot = dots().minByOrNull { (p - dot(it)).getDistance() }; val near = dot?.let { (p - dot(it)).getDistance() } ?: 999f
        return if (near < 13f || near < 22f && !fan(p)) dot else if (fan(p)) Hot(Of.PEN, nearPen(roll, p.lean(), size() - 1)) else null
    }
    fun inside(p: Offset) = at(p) != null || p.getDistance() < if (mine) HUB + 12 else 132f
    fun away(p: Offset) = p.getDistance() > AWAY + if (mine && p.y >= 20f) HUB else if (p.y < 20f) PEN_IN + PEN_LONG + 14f else 132f
    fun tick(end: Boolean = false) { view.performHapticFeedback(if (end) android.view.HapticFeedbackConstants.CONTEXT_CLICK else android.view.HapticFeedbackConstants.CLOCK_TICK) }
    /** 한 자루 넘어갈 때마다 울리고 끝에서는 묵직하게 울린다 */
    fun rollTo(to: Float) {
        val was = roll.roundToInt(); roll = to; val now = roll.roundToInt()
        if (now != was) tick(now == 0 || now == size() - 1)
    }
    /** [speed]로 미끄러지다 펜 하나에 맞춰 선다 */
    fun glide(to: Int, speed: Float = 0f) {
        spin[0]?.cancel()
        spin[0] = scope.launch {
            val from = roll; val way = to - from; if (way == 0f) return@launch
            val pull = (speed / way).coerceIn(4.5f, 16f); var start = 0L; var on = true
            while (on) withFrameNanos { now ->
                if (start == 0L) start = now
                val left = way * kotlin.math.exp(-pull * (now - start) / 1e9f)
                on = kotlin.math.abs(left) > .006f; rollTo(if (on) to - left else to.toFloat())
            }
        }
    }
    fun act(h: Hot?) {
        // 이미 쥔 펜을 또 찍으면 바로 쓰겠다는 뜻이다
        if (h?.of == Of.PEN && h.i == held()) { tick(true); return close() }
        when (h?.of) {
            null -> return
            Of.HUB -> { mine = !mine; center() }
            Of.PEN -> { apply { if (mine) settings.press(h.i, false) else Nib.entries[h.i].let { if (it == Nib.HIGHLIGHT) settings.choose(InkTool.HIGHLIGHTER) else settings.take(it) } }; glide(h.i) }
            Of.COLOR -> colors.getOrNull(h.i)?.let { c -> apply { settings.applyBrush(settings.brush.copy(color = c)) } }
            Of.WIDTH -> sizes().getOrNull(h.i)?.let { mm -> apply { settings.applyBrush(settings.brush.withMm(mm)) } }
        }
        if (h.of != Of.HUB) picked = true
        // 펜마다 색이 다를 수 있다. 지금 색은 늘 고리에 있다
        settings.brush.color.let { if (it !in colors) colors = listOf(it) + colors.dropLast(1) }
        tick(true)
    }

    DisposableEffect(model, button) {
        button.palm = 96 * density
        button.shortcut = { open(it) }
        // 메뉴가 열린 채 단추를 누르면 닫는다
        button.dismiss = {
            val open = anchor != null
            if (open && SystemClock.uptimeMillis() - opened > JUST_OPENED) close()
            open
        }
        // 화면이 이 닿음을 나누어 주기 전에 불린다. 메뉴 밖이면 닫고 그 펜을 아래로 보낸다
        button.penDown = { p -> through[0] = false; anchor?.let { c -> if (!inside((p - origin) / density - c)) { through[0] = true; button.closing = true; close() } } }
        button.hover = { p -> anchor?.let { c -> val at = p?.let { (it - origin) / density - c }; if (picked && at != null && away(at)) close() else hot = at?.let(::at) } }
        onDispose { button.shortcut = null; button.dismiss = null; button.penDown = null; button.hover = null }
    }
    val brush = settings.brush
    var pressing by remember { mutableStateOf(false) }
    val share = Sharing { through[0] || anchor == null && !pressing }
    Box(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInWindow(); area = it.size }.then(share)) {
        // 메뉴에서 시작한 닿음은 뗄 때까지 이 막이 받아서 종이에는 아무것도 닿지 않는다
        if (anchor != null || pressing) Box(Modifier.matchParentSize().then(share).pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent()
                    if (through[0]) continue
                    event.changes.forEach { it.consume() }
                    val down = event.changes.firstOrNull { it.type != PointerType.Touch && it.pressed && !it.previousPressed } ?: continue
                    val c = anchor ?: continue
                    fun local(p: Offset) = p / density - c
                    val from = local(down.position)
                    pressing = true
                    if (!inside(from)) close() else {
                        spin[0]?.cancel(); hot = at(from)
                        val turns = fan(from) && hot?.of == Of.PEN; var lean = from.lean(); var moved = false
                        val trail = ArrayDeque<Pair<Long, Float>>(); var free = roll
                        while (true) {
                            val e = awaitPointerEvent(); e.changes.forEach { it.consume() }
                            val change = e.changes.firstOrNull { it.id == down.id } ?: break
                            val now = local(change.position)
                            if (turns && !moved && (now - from).getDistance() > 9f) { moved = true; hot = null; lean = now.lean() }
                            if (moved) {
                                val by = (now.lean() - lean).let { if (it > 180) it - 360 else if (it < -180) it + 360 else it }; lean = now.lean()
                                free -= by / FAN_STEP; rollTo(rollBy(roll, by, size() - 1))
                                trail += change.uptimeMillis to free; while (trail.size > 2 && change.uptimeMillis - trail.first().first > 90) trail.removeFirst()
                            }
                            if (!change.pressed) {
                                if (moved) {
                                    val ms = trail.last().first - trail.first().first
                                    val speed = if (ms > 0) (trail.last().second - trail.first().second) / ms * 1000 else 0f
                                    glide(rollStop(roll, speed, size() - 1), speed)
                                } else act(at(from))
                                break
                            }
                        }
                        // 다른 손이 메뉴를 가져가면 가까운 펜에 선다
                        if (roll != roll.roundToInt().toFloat() && spin[0]?.isActive != true) glide(roll.roundToInt())
                        hot = null
                    }
                    while (currentEvent.changes.any { it.type != PointerType.Touch && it.pressed }) awaitPointerEvent().changes.forEach { it.consume() }
                    pressing = false
                }
            }
        })
        val c = anchor ?: return@Box
        BackHandler { close() }
        fun Modifier.put(x: Float, y: Float, w: Float, h: Float = w) = offset { IntOffset(((c.x + x - w / 2) * density).roundToInt(), ((c.y + y - h / 2) * density).roundToInt()) }.size(w.dp, h.dp)
        val rise = remember { Animatable(0f) }
        LaunchedEffect(Unit) { rise.animateTo(1f, tween(150)) }
        Box(Modifier.put(0f, -15f, 292f, 282f).semantics { contentDescription = "빠른 메뉴" })
        // 펜 부채
        val own = mine // 늦게 도는 부분이 바뀐 값을 읽지 않게 잡아 둔다
        val inHand = held()
        repeat(size()) { i -> key(own, i) {
            val kind = if (own) settings.pens[i] else remember(brush, i) { MyPen(settings.likely(Nib.entries[i])) }
            FanPen(kind, if (own) kind.tint(settings) else Color(kind.brush.color), i == inHand, hot == Hot(Of.PEN, i), { i - roll }, { rise.value }, Modifier.put(0f, -48f, 34f, PEN_LONG).semantics {
                contentDescription = if (own) "내 펜 ${i + 1}" else "펜 ${Nib.entries[i].label}"; selected = i == inHand; role = Role.Button; onClick { act(Hot(Of.PEN, i)); true }
            })
        } }
        // 굵기와 색
        for (h in dots()) key(h) {
            val on = hot == h; val at = dot(h)
            Box(Modifier.put(at.x, at.y, 44f).graphicsLayer { alpha = rise.value }.semantics {
                contentDescription = if (h.of == Of.COLOR) "고리 색 ${h.i + 1}" else "굵기 %.1fmm".format(sizes()[h.i]); selected = if (h.of == Of.COLOR) colors[h.i] == brush.color else kotlin.math.abs(sizes()[h.i] - brush.mm) < .05f; role = Role.Button; onClick { act(h); true }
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
                    Box(Modifier.size(s + if (now) 9.dp else 3.dp).background(Color.White.copy(alpha = if (now || on) 1f else .5f), CircleShape).then(if (now) Modifier.border(2.dp, scheme.primary, CircleShape).padding(4.dp) else Modifier), Alignment.Center) { Box(Modifier.size(s).background(Color(if (now || on) 0xff292e36 else 0xffa4abb4), CircleShape)) }
                }
            }
        }
        // 가운데: 지금 써질 획. 누르면 펜 종류와 내 펜이 바뀐다
        // 가리키는 것이 아니라 고른 것만 보인다. 여기만 보면 맞게 골랐는지 안다
        val laser = own && settings.pens.getOrNull(inHand)?.laser == true
        val ink = if (laser) settings.pens[inHand].tint(settings) else Color(brush.color)
        val thick = mmDp(brush.mm, 1.6f, 13f)
        Box(Modifier.put(0f, 0f, HUB * 2).graphicsLayer { alpha = rise.value; scaleX = .86f + .14f * rise.value; scaleY = scaleX; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha }.shadow(8.dp, CircleShape).background(scheme.surface, CircleShape)
            .semantics { contentDescription = if (mine) "펜 종류 보기" else "내 펜 보기"; role = Role.Button; onClick { act(Hot(Of.HUB)); true } }, Alignment.Center) {
            Canvas(Modifier.size(70.dp, 50.dp)) {
                val u = size.width / 70f
                val line = Path().apply { moveTo(8 * u, 30 * u); cubicTo(16 * u, 10 * u, 24 * u, 10 * u, 28 * u, 24 * u); cubicTo(32 * u, 38 * u, 40 * u, 42 * u, 46 * u, 26 * u); cubicTo(52 * u, 10 * u, 56 * u, 14 * u, 62 * u, 20 * u) }
                drawPath(line, ink.copy(alpha = if (!laser && brush.tool == InkTool.HIGHLIGHTER) .55f else 1f), style = Stroke(thick.toPx(), cap = StrokeCap.Round))
            }
        }
        val name = when { hot?.of == Of.HUB -> if (mine) "펜 종류 보기" else "내 펜 보기"; laser -> "레이저"; settings.erasing -> "지우개"; else -> "${brush.activeNib.label} ${"%.1f".format(brush.mm)}mm" }
        Box(Modifier.put(0f, 65f, 160f, 22f).graphicsLayer { alpha = rise.value }, Alignment.Center) {
            Text(name, Modifier.background(scheme.surface, CircleShape).padding(horizontal = 8.dp, vertical = 2.dp), color = scheme.onSurface, style = MaterialTheme.typography.labelMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, maxLines = 1)
        }
        if (hint) Text("밀면 펜이 주르륵 넘어가고, 대면 골라져요. 다 골랐으면 바로 쓰세요",
            Modifier.offset { IntOffset(((c.x - 120) * density).roundToInt(), ((c.y + 128) * density).roundToInt()) }
                .width(240.dp).background(scheme.surface.copy(alpha = .92f), RoundedCornerShape(12.dp)).padding(8.dp),
            style = MaterialTheme.typography.labelMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

/** [share]가 참이면 여기에 닿은 것을 아래에 깔린 화면도 함께 받는다 */
private data class Sharing(val share: () -> Boolean) : androidx.compose.ui.node.ModifierNodeElement<SharingNode>() {
    override fun create() = SharingNode(share)
    override fun update(node: SharingNode) { node.share = share }
}
private class SharingNode(var share: () -> Boolean) : Modifier.Node(), androidx.compose.ui.node.PointerInputModifierNode {
    override fun onPointerEvent(pointerEvent: androidx.compose.ui.input.pointer.PointerEvent, pass: androidx.compose.ui.input.pointer.PointerEventPass, bounds: IntSize) {}
    override fun onCancelPointerInput() {}
    override fun sharePointerInputWithSiblings() = share()
}

/** 부채의 펜 한 자루. 구를 때는 [lean]만 바뀌어 다시 짜지 않고 움직이기만 한다 */
@Composable
private fun FanPen(pen: MyPen, color: Color, held: Boolean, hot: Boolean, lean: () -> Float, rise: () -> Float, modifier: Modifier) {
    val density = LocalDensity.current.density
    val grow by androidx.compose.animation.core.animateFloatAsState(if (held) 1f else if (hot) .6f else 0f, tween(140), label = "pen")
    Box(modifier.graphicsLayer {
        val k = lean(); val far = kotlin.math.abs(k)
        alpha = (3.1f - far).coerceIn(0f, 1f) * rise()
        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(.5f, 1f)
        rotationZ = k * FAN_STEP
        val r = (PEN_IN + 14f * grow) * density * (.8f + .2f * rise()); val a = Math.toRadians(rotationZ.toDouble())
        translationX = kotlin.math.sin(a).toFloat() * r; translationY = -kotlin.math.cos(a).toFloat() * r
        scaleX = 1f + .12f * grow; scaleY = scaleX
    }) {
        // 종이 위에 놓인 그림자
        Box(Modifier.offset(1.dp, 4.dp).size(34.dp, PEN_LONG.dp).graphicsLayer { alpha = .16f }) { PenPicture(pen, Color.Black, 34.dp, PEN_LONG.dp) }
        PenPicture(pen, color, 34.dp, PEN_LONG.dp)
    }
}
