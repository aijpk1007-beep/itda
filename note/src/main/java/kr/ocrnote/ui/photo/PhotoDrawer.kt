package kr.ocrnote.ui.photo

import kr.itda.ui.pulls
import kr.ocrnote.ui.note.trail
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kr.itda.ui.*
import kr.ocrnote.core.note.InkPoint
import kr.ocrnote.core.note.PaperBox
import kr.ocrnote.core.note.area
import kr.ocrnote.core.note.roped
import kr.ocrnote.core.note.within
import kr.ocrnote.ui.note.isPen

/** 사진을 넣을 곳 */
class DrawerPlace(
    /** 같은 곳이면 같은 값 */
    val key: String,
    /** 넣는 곳의 이름. 노트에서는 보이는 쪽이라 적지 않는다 */
    val label: String? = null,
    /** 한 장만 고른다. 누르면 바로 정해진다 */
    val one: Boolean = false,
    /** 휴대폰에서 뒤의 화면을 서랍 위로 올린다. 노트는 올리지 않고 밀어서 본다 */
    val raise: Boolean = true,
    val has: (ShelfPhoto) -> Boolean = { false },
    /** 서랍에 함께 두는 줄. 이음판에서는 다른 가져올 곳으로 가는 줄이다 */
    val rail: (@Composable () -> Unit)? = null,
    /** 놓일 자리(화면 좌표). 놓을 수 없으면 빈 목록이다 */
    val spots: ((List<Shot>, Offset) -> List<Rect>)? = null,
    /** 넣는다. 자리가 없으면 알아서 놓는다. 넣지 못했으면 거짓이다 */
    val put: suspend (List<Shot>, Offset?) -> Boolean,
)

internal enum class DrawerSide { BOTTOM, LEFT, RIGHT }
internal class Carry(val shots: List<Shot>, val at: Offset)

/** 사진 서랍. 앱에 하나이고 노트와 달력이 함께 쓴다 */
@Stable
class PhotoDrawer(val shelf: PhotoShelf, private val prefs: android.content.SharedPreferences? = null) {
    var place by mutableStateOf<DrawerPlace?>(null); private set
    val open get() = place != null
    internal var side by mutableStateOf(if (prefs?.getString("side", null) == "LEFT") DrawerSide.LEFT else DrawerSide.RIGHT)
    internal var tall by mutableFloatStateOf(HALF)
    internal var photos by mutableStateOf<List<ShelfPhoto>?>(null)
    internal var access by mutableStateOf(shelf.access())
    internal var album by mutableStateOf(RECENT)
    internal val picks = mutableStateListOf<ShelfPhoto>()
    internal var many by mutableStateOf(false)
    internal var big by mutableStateOf<ShelfPhoto?>(null)
    internal var cut by mutableStateOf<List<InkPoint>?>(null)
    internal var box by mutableStateOf(false)
    internal var carry by mutableStateOf<Carry?>(null)
    internal var low by mutableStateOf(false)
    internal var bounds = Rect.Zero
    internal var host by mutableStateOf(Rect.Zero)
    internal var rope by mutableStateOf<List<Offset>>(emptyList())
    internal var said by mutableStateOf<Pair<Int, String>?>(null)
    internal var penSeen = false
    internal var scope: CoroutineScope? = null
    private var busy = false
    /** 노트 쪽들의 자리 */
    val pages = HashMap<String, LayoutCoordinates>()
    /** 아래에 열린 서랍이 노트를 가린 높이 */
    var cover by mutableStateOf(0.dp); internal set

    fun show(p: DrawerPlace) {
        if (place?.key != p.key) { picks.clear(); many = false; big = null; cut = null }
        place = p; access = shelf.access(); tall = HALF
    }
    /** 열려 있으면 닫는다 */
    fun toggle(p: DrawerPlace) { if (place?.key == p.key) close() else show(p) }
    /** [key]를 주면 그곳에 넣으려고 연 서랍만 닫는다 */
    fun close(key: String? = null) { if (key != null && place?.key != key) return; place = null; big = null; cut = null; picks.clear(); many = false; carry = null; low = false; rope = emptyList() }
    fun say(t: String) { said = (said?.first ?: 0) + 1 to t }
    internal fun swap(to: DrawerSide) { side = to; prefs?.edit()?.putString("side", to.name)?.apply() }

    internal val shown get() = photos.orEmpty().let { l -> if (album == RECENT) l else l.filter { it.album == album } }
    internal fun toggle(p: ShelfPhoto) { if (!picks.removeAll { it.id == p.id }) picks += p }
    internal fun tap(p: ShelfPhoto) {
        val to = place ?: return
        if (to.one) put(listOf(Shot(p)), null) else if (many || picks.isNotEmpty()) toggle(p) else { big = p; cut = null }
    }
    internal fun put(shots: List<Shot>, at: Offset?) {
        val to = place ?: return; if (busy || shots.isEmpty()) return
        busy = true
        val again = shots.size == 1 && !to.one && to.has(shots[0].photo)
        scope?.launch {
            try {
                if (!to.put(shots, at)) { if (place === to && !to.raise) say("사진을 넣지 못했어요"); return@launch }
                // 사진첩을 허용하지 않고 휴대폰 사진 창으로 넣었으면 더 보여 줄 것이 없다
                if (access == Access.NONE && place === to) close()
                picks.clear(); many = false; if (shots.any { it.cut != null }) cut = null
                // 달력은 되돌리기가 있는 제 알림을 띄운다
                if (!to.one && (!to.raise || again)) say(when { shots[0].cut != null -> "오린 것을 넣었어요"; shots.size > 1 -> "${shots.size}장을 넣었어요"; again -> "이미 있는 사진이라 한 장 더 넣었어요"; else -> "사진을 넣었어요" })
            } finally { busy = false }
        } ?: run { busy = false }
    }
    internal fun over(at: Offset) = !bounds.contains(at) && host.contains(at)
    internal fun landing(up: Float): List<Rect>? { val c = carry ?: return null; return if (over(c.at)) place?.spots?.invoke(c.shots, c.at - Offset(0f, up)) else emptyList() }
    internal fun drop(up: Float) {
        val c = carry ?: return; val ok = over(c.at); val spots = place?.spots; carry = null; low = false
        if (!ok) return
        val at = c.at - Offset(0f, up)
        if (spots == null) put(c.shots, null) else if (spots(c.shots, at).isNotEmpty()) put(c.shots, at)
    }
    companion object { internal const val HALF = .5f; internal const val TALL = .86f }
}

val LocalPhotoDrawer = staticCompositionLocalOf<PhotoDrawer?> { null }

@Composable
fun rememberPhotoDrawer(): PhotoDrawer { val context = LocalContext.current.applicationContext; return remember { PhotoDrawer(DeviceShelf(context), context.getSharedPreferences("photo_drawer", 0)) } }

private val WIDE = 336.dp
private val STRIP = 74.dp

/** 화면을 감싼다. 넓으면 서랍이 옆에 붙고 화면이 비켜나며, 좁으면 아래에서 올라온다 */
@Composable
fun DrawerHost(d: PhotoDrawer, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope(); val density = LocalDensity.current
    SideEffect { d.scope = scope }
    BoxWithConstraints(modifier.onGloballyPositioned { d.host = it.boundsInRoot() }) {
        val side = if (maxWidth >= 600.dp + WIDE) d.side else DrawerSide.BOTTOM
        val high = maxHeight; val last = remember { mutableStateOf(d.place) }; d.place?.let { last.value = it }
        val show by animateFloatAsState(if (d.open) 1f else 0f, tween(260, easing = Ease), label = "drawer")
        val push by animateDpAsState(if (d.open && side != DrawerSide.BOTTOM) WIDE else 0.dp, tween(260, easing = Ease), label = "push")
        val tall by animateDpAsState(high * d.tall, tween(260, easing = Ease), label = "tall")
        var pull by remember { mutableFloatStateOf(0f) }
        val raise = if (d.open && side == DrawerSide.BOTTOM && last.value?.raise == true) (if (d.low) STRIP else high * minOf(d.tall, .6f)) else 0.dp
        SideEffect { d.cover = if (d.open && side == DrawerSide.BOTTOM && last.value?.raise == false) high * d.tall else 0.dp }
        Box(Modifier.fillMaxSize().padding(start = if (side == DrawerSide.LEFT) push else 0.dp, end = if (side == DrawerSide.RIGHT) push else 0.dp, bottom = raise)) {
            CompositionLocalProvider(LocalPhotoDrawer provides d) { content() }
        }
        val to = last.value
        if (to != null && show > 0f) {
            val sink by animateFloatAsState(if (d.low) 1f else 0f, tween(220, easing = Ease), label = "low")
            val now = with(density) { (tall.toPx() - pull).coerceIn(high.toPx() * .12f, high.toPx() * .9f).toDp() }
            val shape = when (side) { DrawerSide.BOTTOM -> RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp); DrawerSide.RIGHT -> RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp); DrawerSide.LEFT -> RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp) }
            val place = when (side) {
                DrawerSide.BOTTOM -> Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(now).offset { IntOffset(0, ((1 - show) * now.toPx() + sink * (now - STRIP).toPx().coerceAtLeast(0f)).roundToInt()) }
                DrawerSide.RIGHT -> Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(WIDE).offset { IntOffset(((1 - show) * WIDE.toPx() + pull).roundToInt(), 0) }
                DrawerSide.LEFT -> Modifier.align(Alignment.CenterStart).fillMaxHeight().width(WIDE).offset { IntOffset((-(1 - show) * WIDE.toPx() + pull).roundToInt(), 0) }
            }
            val reach = constraints.maxWidth
            val back = remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }
            /** 놓은 자리에서 갈 크기까지 튀지 않고 이어서 간다 */
            fun settle() { back[0] = scope.launch { androidx.compose.animation.core.animate(pull, 0f, animationSpec = tween(260, easing = Ease)) { x, _ -> pull = x } } }
            val grab = if (side == DrawerSide.BOTTOM) Modifier.pulls(true, { back[0]?.cancel() }, stop = { v ->
                val at = d.tall - pull / constraints.maxHeight; val quick = v / density.density; val was = d.tall
                settle()
                if (quick > 900 && was < .6f || at < .28f) d.close() else d.tall = if (quick < -900 || quick <= 900 && at > .67f) PhotoDrawer.TALL else PhotoDrawer.HALF
            }) { pull += it } else Modifier.pulls(false, { back[0]?.cancel() }, stop = { v ->
                val out = if (side == DrawerSide.RIGHT) pull else -pull; val quick = (if (side == DrawerSide.RIGHT) v else -v) / density.density; settle()
                if (-out > reach * .3f) d.swap(if (side == DrawerSide.RIGHT) DrawerSide.LEFT else DrawerSide.RIGHT) else if (out > 70 * density.density || quick > 900) d.close()
            }) { pull += it }
            Box(place.shadow(14.dp, shape).background(LocalPalette.current.bg).onGloballyPositioned { d.bounds = it.boundsInRoot() }.hold().semantics { paneTitle = "사진 서랍" }) { Panel(d, to, side, grab) }
        }
        if (d.open) BackHandler { if (d.big != null) { d.big = null; d.cut = null } else if (d.picks.isNotEmpty() || d.many) { d.picks.clear(); d.many = false } else d.close() }
        Over(d)
        d.said?.let { s ->
            LaunchedEffect(s) { delay(1900); if (d.said == s) d.said = null }
            val p = LocalPalette.current
            Box(Modifier.align(Alignment.TopCenter).padding(top = 70.dp).background(p.ink, RoundedCornerShape(16.dp)).padding(horizontal = 16.dp, vertical = 9.dp).semantics { liveRegion = LiveRegionMode.Polite }) { T(s.second, 14.sp, color = p.bg, lines = 1) }
        }
    }
}

/** 끌고 있는 사진, 놓일 자리, 두르는 줄 */
@Composable
private fun BoxScope.Over(d: PhotoDrawer) {
    val p = LocalPalette.current; val c = d.carry; val up = with(LocalDensity.current) { 30.dp.toPx() }
    if (c == null && d.rope.isEmpty()) return
    val from = d.host.topLeft; val spots = d.landing(up)
    Canvas(Modifier.matchParentSize().semantics { if (!spots.isNullOrEmpty()) contentDescription = "놓일 자리 ${spots.size}곳" }) {
        val dash = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))
        for (r in spots.orEmpty()) { val at = r.topLeft - from; drawRoundRect(p.note.copy(alpha = .1f), at, r.size, androidx.compose.ui.geometry.CornerRadius(4.dp.toPx())); drawRoundRect(p.note, at, r.size, androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()), Stroke(2.dp.toPx(), pathEffect = dash)) }
        if (spots == null && c != null && d.over(c.at)) drawRoundRect(p.cal, d.host.topLeft - from + Offset(8.dp.toPx(), 8.dp.toPx()), androidx.compose.ui.geometry.Size(size.width - 16.dp.toPx(), (d.bounds.top.takeIf { it > d.host.top } ?: d.host.bottom) - d.host.top - 16.dp.toPx()), androidx.compose.ui.geometry.CornerRadius(20.dp.toPx()), Stroke(2.dp.toPx(), pathEffect = dash))
        if (d.rope.size > 1) {
            val path = Path().apply { d.rope.forEachIndexed { i, q -> (q - from).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } } }
            val top = d.bounds.top - from.y; val left = d.bounds.left - from.x
            drawContext.canvas.save(); drawContext.canvas.clipRect(left, top, left + d.bounds.width, top + d.bounds.height)
            drawPath(path, p.note.copy(alpha = .1f)); drawPath(path, p.note, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(1f, 7.dp.toPx()))))
            drawContext.canvas.restore()
        }
    }
    if (c != null) Box(Modifier.offset { (c.at - from).let { IntOffset((it.x - 43.dp.toPx()).roundToInt(), (it.y - 74.dp.toPx()).roundToInt()) } }.size(86.dp)) {
        val l = c.shots.take(3)
        for (i in l.indices.reversed()) { val x = l[i]; val m = Modifier.size(86.dp).graphicsLayer { rotationZ = i * 7f; translationX = i * 5.dp.toPx(); translationY = -i * 3.dp.toPx() }
            if (!x.whole) Piece(d, x, m) else Thumb(d, x.photo, m.shadow(8.dp, RoundedCornerShape(9.dp)).clip(RoundedCornerShape(9.dp))) }
        if (c.shots.size > 1) Box(Modifier.align(Alignment.TopEnd).offset(12.dp, (-12).dp).heightIn(min = 27.dp).widthIn(min = 27.dp).background(p.note, CircleShape).padding(horizontal = 6.dp), Alignment.Center) { T("${c.shots.size}", 15.sp, color = p.onAccent, weight = FontWeight.Bold) }
    }
}

@Composable
private fun Thumb(d: PhotoDrawer, x: ShelfPhoto, modifier: Modifier) {
    val b by produceState<android.graphics.Bitmap?>(null, x.id, x.uri) { value = d.shelf.thumb(x) }
    Box(modifier.background(LocalPalette.current.s2)) { b?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
}

@Composable
private fun Piece(d: PhotoDrawer, x: Shot, modifier: Modifier) {
    val b by produceState<android.graphics.Bitmap?>(null, x) { value = d.shelf.full(x.photo, 700)?.let { cutOut(it, x) } }
    Box(modifier) { b?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) } }
}

/** 이미 있는 줄 위에서 손을 떼거나 끌 때까지 사진을 들고 다닌다 */
private suspend fun AwaitPointerEventScope.carry(d: PhotoDrawer, id: PointerId, shots: List<Shot>, start: Offset, low: Boolean, up: Float, root: (Offset) -> Offset) {
    d.rope = emptyList(); d.carry = Carry(shots, start)
    try {
        while (true) {
            val e = awaitPointerEvent(PointerEventPass.Initial); val c = e.changes.find { it.id == id }
            // 이미 소비된 up은 손바닥 무시 같은 취소다
            val off = c == null || c.changedToUpIgnoreConsumed() && c.isConsumed
            e.changes.forEach { it.consume() }
            if (off) return
            val at = root(c!!.position); d.carry = Carry(shots, at)
            if (low && !d.low && at.y < d.bounds.top - 4) d.low = true
            if (!c.pressed) { d.drop(up); return }
        }
    } finally { d.carry = null; d.low = false }
}

@Composable
private fun Panel(d: PhotoDrawer, to: DrawerPlace, side: DrawerSide, grab: Modifier) {
    val context = LocalContext.current; val activity = LocalActivity.current
    var blocked by remember { mutableStateOf(false) }; var turn by remember { mutableIntStateOf(0) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        d.access = d.shelf.access(); turn++
        blocked = d.access == Access.NONE && activity != null && PHOTO_PERMISSIONS.none { activity.shouldShowRequestPermissionRationale(it) }
    }
    fun take(l: List<Uri>) { if (l.isNotEmpty()) d.put(l.map { Shot(ShelfPhoto(0, it, "사진", 0, 0, RECENT, "")) }, null) }
    val one = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { take(listOfNotNull(it)) }
    val some = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { take(it) }
    val system = { val ask1 = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly); try { if (to.one) one.launch(ask1) else some.launch(ask1) } catch (_: Exception) { d.say("사진 고르기를 열지 못했어요") } }
    LifecycleResumeEffect(Unit) { d.access = d.shelf.access(); turn++; onPauseOrDispose { } }
    DisposableEffect(d.access) { val off = if (d.access == Access.NONE) null else d.shelf.watch { turn++ }; onDispose { off?.invoke() } }
    LaunchedEffect(d.access, turn) {
        // 사진첩이 잇달아 바뀔 때는 마지막에 한 번만 읽는다
        if (d.photos != null) delay(250)
        d.photos = if (d.access == Access.NONE) emptyList() else d.shelf.list()
        val ids = d.photos.orEmpty().mapTo(HashSet()) { it.id }; d.picks.removeAll { it.id !in ids }; if (d.big?.id?.let { it !in ids } == true) { d.big = null; d.cut = null }
        if (d.album != RECENT && d.photos.orEmpty().none { it.album == d.album }) d.album = RECENT
    }
    val handle = @Composable { m: Modifier -> Box(m.semantics { contentDescription = if (side == DrawerSide.BOTTOM) "서랍 크기" else "서랍 옮기기" }.then(if (side == DrawerSide.BOTTOM) Modifier.tap { d.tall = if (d.tall > .6f) PhotoDrawer.HALF else PhotoDrawer.TALL } else Modifier), Alignment.Center) {
        Box((if (side == DrawerSide.BOTTOM) Modifier.size(40.dp, 5.dp) else Modifier.size(5.dp, 44.dp)).background(LocalPalette.current.mut.copy(alpha = .45f), CircleShape))
    } }
    val body = @Composable { m: Modifier -> Column(m) {
        val big = d.big; if (side != DrawerSide.BOTTOM && big == null) to.rail?.invoke()
        Row(Modifier.fillMaxWidth().then(grab).padding(top = if (side == DrawerSide.BOTTOM) 0.dp else 10.dp, end = 4.dp).height(48.dp), verticalAlignment = Alignment.CenterVertically) { if (d.access == Access.NONE) Title(to.label?.let { "${it}에 넣을 사진" } ?: "사진") else if (big != null) BigHead(d, big) else Albums(d, to, side); IconTap(Glyph.CLOSE, "사진 서랍 닫기", box = 44.dp) { d.close() } }
        if (d.access == Access.NONE) Box(Modifier.weight(1f)) { Ask(blocked, { ask.launch(PHOTO_PERMISSIONS) }, { try { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) { } }, system) }
        else if (big != null) Cutting(d, big, side)
        else {
            if (to.label != null) T("${to.label}에 넣습니다", 13.sp, Modifier.padding(start = 16.dp, bottom = 4.dp), LocalPalette.current.mut, lines = 1)
            if (d.access == Access.SOME) Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) { T("고른 사진만 보입니다", 14.sp, Modifier.weight(1f), LocalPalette.current.mut); TextTap("더 고르기") { ask.launch(PHOTO_PERMISSIONS) } }
            Box(Modifier.weight(1f)) { Shelf(d, to, side, system) }
        }
        if (side == DrawerSide.BOTTOM && big == null) to.rail?.invoke()
    } }
    when (side) {
        DrawerSide.BOTTOM -> Column(Modifier.fillMaxSize()) { handle(Modifier.fillMaxWidth().then(grab).height(24.dp)); body(Modifier.weight(1f)) }
        DrawerSide.RIGHT -> Row(Modifier.fillMaxSize()) { handle(Modifier.fillMaxHeight().then(grab).width(20.dp)); body(Modifier.weight(1f)) }
        DrawerSide.LEFT -> Row(Modifier.fillMaxSize()) { body(Modifier.weight(1f)); handle(Modifier.fillMaxHeight().then(grab).width(20.dp)) }
    }
}

@Composable
private fun RowScope.Title(t: String) = T(t, 16.sp, Modifier.weight(1f).padding(start = 16.dp), weight = FontWeight.Bold, lines = 1)

@Composable
private fun TextTap(t: String, on: Boolean = false, onClick: () -> Unit) { val p = LocalPalette.current
    Box(Modifier.height(44.dp).tap(onClick = onClick), Alignment.Center) { T(t, 15.sp, Modifier.clip(RoundedCornerShape(12.dp)).background(if (on) p.noteB else Color.Transparent).padding(horizontal = 9.dp, vertical = 7.dp), p.note, FontWeight.Medium, 1) } }

@Composable
private fun RowScope.Albums(d: PhotoDrawer, to: DrawerPlace, side: DrawerSide) {
    val p = LocalPalette.current; val scroll = rememberScrollState()
    Row(Modifier.weight(1f).horizontalScroll(scroll, scroll.maxValue > 0).padding(start = if (side == DrawerSide.BOTTOM) 16.dp else 10.dp).selectableGroup(), Arrangement.spacedBy(if (side == DrawerSide.BOTTOM) 16.dp else 12.dp)) {
        for (a in albums(d.photos.orEmpty())) { val on = a == d.album
            Box(Modifier.height(44.dp).tap(role = Role.Tab) { d.album = a }.semantics { selected = on }, Alignment.Center) { T(a, if (side == DrawerSide.BOTTOM) 15.sp else 14.sp, color = if (on) p.ink else p.mut, weight = if (on) FontWeight.Bold else FontWeight.Normal, lines = 1) } }
    }
    val on = d.many || d.picks.isNotEmpty()
    if (!to.one) TextTap("여러 장", on) { d.many = !on; d.picks.clear() }
}

@Composable
private fun Ask(blocked: Boolean, ask: () -> Unit, settings: () -> Unit, system: () -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 4.dp)) {
        T("사진첩을 보여 줄까요?", 17.sp, weight = FontWeight.Bold)
        T(if (blocked) "허용하지 않은 상태입니다. 휴대폰 설정의 권한에서 사진을 켜면 여기에 보입니다." else "사진은 휴대폰 안에서만 봅니다. 고른 것만 복사해 넣고 원본은 그대로 둡니다. 다음 창에서 모두 보일지 고른 사진만 보일지 정합니다.", 15.sp, Modifier.padding(top = 4.dp, bottom = 14.dp), p.mut)
        @Composable fun row(t: String, main: Boolean, go: () -> Unit) = Box(Modifier.fillMaxWidth().padding(bottom = 8.dp).height(50.dp).clip(RoundedCornerShape(14.dp)).background(if (main) p.note else p.wd).tap(onClick = go).padding(horizontal = 16.dp), Alignment.CenterStart) { T(t, 15.sp, color = if (main) p.onAccent else p.ink, weight = FontWeight.Medium, lines = 1) }
        if (blocked) row("설정 열기", true, settings) else row("사진첩 보기", true, ask)
        row("휴대폰 사진 창 쓰기", false, system)
    }
}

/** 사진 목록. 손가락으로 넘기고, 펜으로 두르면 엮인다. 꾹 누르면 들린다 */
@Composable
private fun Shelf(d: PhotoDrawer, to: DrawerPlace, side: DrawerSide, system: () -> Unit) {
    val p = LocalPalette.current; val l = d.shown; val grid = remember(d.album) { LazyGridState() }; val view = LocalView.current; val density = LocalDensity.current
    val now by rememberUpdatedState(l); val spot by rememberUpdatedState(to); val under by rememberUpdatedState(side == DrawerSide.BOTTOM)
    if (d.photos == null) return
    if (l.isEmpty()) return Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) { T("보일 사진이 없어요", 15.sp, color = p.mut); TextTap("휴대폰 사진 창 쓰기", onClick = system) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val cols = if (side == DrawerSide.BOTTOM) maxOf(3, (maxWidth / 132.dp).toInt()) else 2
        val gap = 7.dp; val pad = if (side == DrawerSide.BOTTOM) 14.dp else 10.dp; val rail = 20.dp
        val cell = (maxWidth - pad - rail - gap * (cols - 1)) / cols
        val step = with(density) { (cell + gap).toPx() }; val one = with(density) { cell.toPx() }; val left = with(density) { pad.toPx() }; val top = with(density) { 4.dp.toPx() }
        fun scrolled() = (grid.firstVisibleItemIndex / cols) * step + grid.firstVisibleItemScrollOffset
        fun box(i: Int) = PaperBox(left + (i % cols) * step, top + (i / cols) * step, one, one)
        fun at(q: Offset): Int? { val x = q.x; val y = q.y + scrolled(); return now.indices.firstOrNull { i -> box(i).let { x in it.x..it.x + it.w && y in it.y..it.y + it.h } } }
        var here by remember { mutableStateOf<LayoutCoordinates?>(null) }
        fun root(q: Offset) = here?.takeIf { it.isAttached }?.localToRoot(q) ?: q
        val low = with(density) { 46.dp.toPx() }; val up = with(density) { 30.dp.toPx() }
        LazyVerticalGrid(GridCells.Fixed(cols), Modifier.fillMaxSize().onGloballyPositioned { here = it }.pointerInput(cols, step, grid) {
            awaitEachGesture {
                val down = awaitFirstDown(false, PointerEventPass.Initial); val pen = down.isPen(); if (pen) { d.penSeen = true; down.consume() }
                if (down.position.x > size.width - rail.toPx()) return@awaitEachGesture
                val i = at(down.position); val x = i?.let { now.getOrNull(it) }; var last = down.position; var how = 0
                // 1 떼었다, 2 움직였다, 3 그만두었다. 시간이 다 되면 0
                withTimeoutOrNull(if (pen) 330L else 380L) {
                    while (how == 0) {
                        val e = awaitPointerEvent(PointerEventPass.Initial); val c = e.changes.find { it.id == down.id }
                        if (c == null || c.changedToUpIgnoreConsumed() && c.isConsumed || !pen && e.changes.count { it.pressed } > 1) { how = 3; break }
                        last = c.position; val far = (last - down.position).getDistance() > viewConfiguration.touchSlop
                        if (pen) c.consume()
                        if (!c.pressed) { how = 1; c.consume() } else if (far) how = 2
                    }
                }
                val picked = x != null && d.picks.any { it.id == x.id }
                fun load() = if (picked) d.picks.map { Shot(it) } else listOf(Shot(x!!))
                if (how == 1) { if (x != null) d.tap(x); return@awaitEachGesture }
                if (how == 3) return@awaitEachGesture
                if (how == 0) {
                    if (x == null || spot.one) return@awaitEachGesture
                    view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                    carry(d, down.id, load(), root(last), under, up, ::root); return@awaitEachGesture
                }
                if (!pen || spot.one) return@awaitEachGesture
                if (picked) { carry(d, down.id, load(), root(last), under, up, ::root); return@awaitEachGesture }
                // 두르기. 위나 아래 끝에 대고 있으면 목록이 넘어간다
                val loop = arrayListOf(down.position.let { InkPoint(it.x, it.y + scrolled()) }, InkPoint(last.x, last.y + scrolled())); var ok = false
                fun draw() { val s = scrolled(); d.rope = loop.map { root(Offset(it.x, it.y - s)) } }
                try {
                    while (true) {
                        val e = withTimeoutOrNull(16) { awaitPointerEvent(PointerEventPass.Initial) }
                        if (e != null) {
                            val c = e.changes.find { it.id == down.id }; val gone = c == null || c.changedToUpIgnoreConsumed() && c.isConsumed
                            e.changes.forEach { it.consume() }; if (gone) break
                            last = c!!.position; loop += InkPoint(last.x, last.y + scrolled()); if (!c.pressed) { ok = true; break }
                        }
                        val v = if (last.y > size.height - low) 4.dp.toPx() else if (last.y < 14.dp.toPx()) -4.dp.toPx() else 0f
                        if (v != 0f && grid.dispatchRawDelta(v) != 0f) loop += InkPoint(last.x, last.y + scrolled())
                        draw()
                    }
                } finally { d.rope = emptyList() }
                if (ok) for (k in roped(loop, now.indices.map(::box))) { val y = now[k]; if (d.picks.none { it.id == y.id }) d.picks += y }
            }
        }.semantics { contentDescription = "사진 목록" }, grid, PaddingValues(start = pad, end = rail, top = 4.dp, bottom = 90.dp), horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(gap)) {
            items(l.size, { l[it].id }) { i ->
                val x = l[i]; val n = d.picks.indexOfFirst { it.id == x.id }; val on = n >= 0; val has = to.has(x); val lifted = d.carry?.shots?.any { it.cut == null && it.photo.id == x.id } == true
                Box(Modifier.size(cell).semantics(mergeDescendants = true) { contentDescription = x.name + if (has) ", 넣음" else ""; selected = on; onClick { d.tap(x); true } }.graphicsLayer { alpha = if (lifted) .35f else 1f }
                    .then(if (on) Modifier.border(3.dp, p.note, RoundedCornerShape(12.dp)).padding(6.dp) else Modifier)) {
                    Thumb(d, x, Modifier.fillMaxSize().clip(RoundedCornerShape(9.dp)))
                    if (on) Box(Modifier.align(Alignment.TopEnd).padding(5.dp).size(23.dp).background(p.note, CircleShape), Alignment.Center) { T("${n + 1}", 13.sp, color = p.onAccent, weight = FontWeight.Bold) }
                    if (has) T("넣음", 11.sp, Modifier.align(Alignment.BottomStart).padding(5.dp).background(Color(0xEEFFFFFF), RoundedCornerShape(9.dp)).padding(horizontal = 6.dp, vertical = 2.dp), Color(0xFF5A3A1E), lines = 1)
                }
            }
        }
        // 펜은 이 막대로 넘긴다
        val rows = (l.size + cols - 1) / cols; val whole = with(density) { rows * step + 94.dp.toPx() }; val seen = constraints.maxHeight.toFloat()
        if (whole > seen + 2) {
            val bar = maxOf(with(density) { 48.dp.toPx() }, seen * seen / whole)
            Box(Modifier.align(Alignment.TopEnd).width(rail).fillMaxHeight().offset { IntOffset(0, ((seen - bar) * (scrolled() / (whole - seen)).coerceIn(0f, 1f)).roundToInt()) }.height(with(density) { bar.toDp() })
                .draggable(rememberDraggableState { grid.dispatchRawDelta(it * (whole - seen) / (seen - bar)) }, Orientation.Vertical, startDragImmediately = true).semantics { contentDescription = "목록 넘기기" }, Alignment.Center) {
                Box(Modifier.fillMaxHeight().padding(vertical = 4.dp).width(6.dp).background(p.mut.copy(alpha = .5f), CircleShape))
            }
        }
        if (d.picks.isNotEmpty()) Foot("${d.picks.size}장 엮음", "풀기", { d.picks.clear(); d.many = false }, "한꺼번에 넣기") { d.put(d.picks.map { Shot(it) }, null) }
    }
}

@Composable
private fun BoxScope.Foot(say: String, other: String?, undo: () -> Unit, main: String, go: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.align(Alignment.BottomCenter).padding(12.dp).fillMaxWidth().shadow(8.dp, RoundedCornerShape(18.dp)).background(p.sf).hold().padding(start = 16.dp, top = 5.dp, bottom = 5.dp, end = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        T(say, 14.sp, Modifier.weight(1f), lines = 2)
        if (other != null) TextTap(other, onClick = undo)
        Box(Modifier.padding(start = 4.dp).height(44.dp).clip(RoundedCornerShape(14.dp)).background(p.note).tap(onClick = go).padding(horizontal = 16.dp), Alignment.Center) { T(main, 15.sp, color = p.onAccent, weight = FontWeight.Bold, lines = 1) }
    }
}

@Composable
private fun RowScope.BigHead(d: PhotoDrawer, x: ShelfPhoto) {
    val p = LocalPalette.current
    IconTap(Glyph.BACK, "사진 목록으로", box = 44.dp) { d.big = null; d.cut = null }
    val c = LocalContext.current
    T(x.name, 15.sp, Modifier.weight(1f), weight = FontWeight.Bold, lines = 1)
    if (x.id != 0L) IconTap(Glyph.PICTURE, "갤러리에서 보기", size = 20.dp, box = 44.dp) { if (!openGallery(c, x.uri)) d.say("갤러리를 열지 못했어요") }
    Row(Modifier.clip(CircleShape).background(p.s2).padding(3.dp).selectableGroup()) {
        for ((k, t) in listOf(false to "모양대로", true to "네모")) { val on = d.box == k
            Box(Modifier.height(38.dp).clip(CircleShape).background(if (on) p.sf else Color.Transparent).tap(role = Role.Tab) { d.box = k; d.cut = null }.semantics { selected = on }.padding(horizontal = 12.dp), Alignment.Center) { T(t, 14.sp, color = if (on) p.note else p.mut, weight = if (on) FontWeight.Bold else FontWeight.Normal, lines = 1) } }
    }
}

/** 크게 본 사진. 두른 만큼 오린다 */
@Composable
private fun Cutting(d: PhotoDrawer, x: ShelfPhoto, side: DrawerSide) {
    val p = LocalPalette.current; val view = LocalView.current; val density = LocalDensity.current; val under by rememberUpdatedState(side == DrawerSide.BOTTOM)
    val source by produceState<android.graphics.Bitmap?>(null, x.id) { value = d.shelf.full(x, 1600) }
    var spin by remember(x.id) { mutableStateOf(kr.ocrnote.core.note.Spin()) }; val image = remember(source, spin) { source?.spun(spin) }; val turned by rememberUpdatedState(spin)
    var line by remember(x.id) { mutableStateOf<List<InkPoint>>(emptyList()) }
    var here by remember { mutableStateOf<LayoutCoordinates?>(null) }; fun root(q: Offset) = here?.takeIf { it.isAttached }?.localToRoot(q) ?: q
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val b = image
        // 돌리기 단추는 그림 오른쪽에 세로로 둔다. 낮으면 두 줄이다
        val ratio = if (b == null) (if (spin.side) 1 / x.ratio else x.ratio) else b.width.toFloat() / b.height; val roomH = (maxHeight - 90.dp).coerceAtLeast(40.dp); val stand = roomH >= 188.dp; val aside = if (stand) 50.dp else 96.dp; val roomW = maxWidth - 24.dp - aside
        val w = minOf(roomW, roomH * ratio); val h = w / ratio
        val seen by rememberUpdatedState(with(density) { Rect(Offset((maxWidth - aside - w).toPx() / 2, (4.dp + (roomH - h) / 2).toPx()), androidx.compose.ui.geometry.Size(w.toPx(), h.toPx())) })
        val up = with(density) { 30.dp.toPx() }
        Box(Modifier.fillMaxSize().padding(bottom = 82.dp).onGloballyPositioned { here = it }.pointerInput(x.id) {
            fun local(q: Offset) = InkPoint(((q.x - seen.left) / seen.width).coerceIn(0f, 1f), ((q.y - seen.top) / seen.height).coerceIn(0f, 1f))
            awaitEachGesture {
                val down = awaitFirstDown(false, PointerEventPass.Initial); val pen = down.isPen(); if (pen) d.penSeen = true; down.consume()
                // 펜을 쓰는 동안 손바닥이 닿아도 오려지지 않는다
                val draws = pen || !d.penSeen; val start = local(down.position); val cut = d.cut?.takeIf { seen.contains(down.position) && within(start, it) }
                val pts = arrayListOf(start); var moved = false; var last = down.position
                while (true) {
                    val e = if (!moved && cut == null) withTimeoutOrNull(420) { awaitPointerEvent(PointerEventPass.Initial) } else awaitPointerEvent(PointerEventPass.Initial)
                    if (e == null) { if (!seen.contains(last)) continue
                        // 가만히 누르고 있으면 통째로 든다
                        view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); line = emptyList(); carry(d, down.id, listOf(Shot(x, spin = turned)), root(last), under, up, ::root); return@awaitEachGesture }
                    val c = e.changes.find { it.id == down.id }; val gone = c == null || c.changedToUpIgnoreConsumed() && c.isConsumed; e.changes.forEach { it.consume() }
                    if (gone) { line = emptyList(); return@awaitEachGesture }
                    last = c!!.position; if (!moved && (last - down.position).getDistance() > viewConfiguration.touchSlop) { moved = true
                        if (cut != null) { carry(d, down.id, listOf(Shot(x, cut, d.box, turned)), root(last), under, up, ::root); return@awaitEachGesture }
                        if (draws) d.cut = null else d.say("오리기는 펜으로 두릅니다") }
                    if (moved && draws) { val q = local(last)
                        if (d.box) { pts.clear(); pts += listOf(start, InkPoint(q.x, start.y), q, InkPoint(start.x, q.y)) } else pts += c.trail().map(::local)
                        line = pts.toList() }
                    if (!c.pressed) { if (moved && draws && pts.size > 3 && area(pts) > .006f) d.cut = pts.toList(); line = emptyList(); return@awaitEachGesture }
                }
            }
        }.semantics { contentDescription = "크게 본 ${x.name}" })
        Box(Modifier.offset { IntOffset(seen.left.roundToInt(), seen.top.roundToInt()) }.size(w, h).clip(RoundedCornerShape(6.dp)).background(p.s2)) {
            if (b != null) Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
            Canvas(Modifier.fillMaxSize()) {
                val l = line.ifEmpty { d.cut.orEmpty() }; if (l.size < 2) return@Canvas
                val path = Path().apply { l.forEachIndexed { i, q -> if (i == 0) moveTo(q.x * size.width, q.y * size.height) else lineTo(q.x * size.width, q.y * size.height) }; if (line.isEmpty() || d.box) close() }
                if (line.isEmpty()) { val out = Path().apply { fillType = PathFillType.EvenOdd; addRect(Rect(Offset.Zero, size)); addPath(path) }; drawPath(out, Color(0xAB15120D)) }
                drawPath(path, Color.White, style = Stroke(4.dp.toPx(), join = StrokeJoin.Round)); drawPath(path, Color(0xFF8A5024), style = Stroke(2.6.dp.toPx(), join = StrokeJoin.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 5.dp.toPx()))))
            }
        }
        Column(Modifier.align(Alignment.TopEnd).padding(end = 4.dp).height(roomH + 4.dp), Arrangement.Center) { for (l in kr.itda.ui.SPINS.chunked(if (stand) 1 else 2)) Row { for ((g, name, s) in l) IconTap(g, name, size = 21.dp, box = 46.dp) { spin = spin.then(s); d.cut = null } } }
        if (d.cut != null) Foot("오린 것을 끌어 놓아도 됩니다", "다시", { d.cut = null }, "넣기") { d.put(listOf(Shot(x, d.cut, d.box, spin)), null) }
        else Foot("두르면 그만큼 오립니다", null, {}, "통째로") { d.put(listOf(Shot(x, spin = spin)), null) }
    }
}

/**
 * 한 장만 고르는 창. 표지, 속지처럼 다른 창 위에서 사진을 고를 때 쓴다. 고르면 닫힌다.
 * 서랍이 없는 화면에서는 휴대폰의 사진 창을 연다.
 */
@Composable
fun rememberOnePhoto(got: (Uri) -> Unit): () -> Unit {
    val main = LocalPhotoDrawer.current; val take by rememberUpdatedState(got)
    val system = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let(take) }
    var open by remember { mutableStateOf(false) }
    if (open && main != null) Dialog({ open = false }, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val d = remember { PhotoDrawer(main.shelf) }
        val window = (LocalView.current.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
        SideEffect { window?.setDimAmount(0f) }
        LaunchedEffect(d) { d.show(DrawerPlace("one", one = true) { l, _ -> open = false; take(l[0].photo.uri); true }); snapshotFlow { d.open }.collect { if (!it) { delay(200); open = false } } }
        DrawerHost(d, Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) { Box(Modifier.fillMaxSize().tap("닫기") { open = false }) }
    }
    return { if (main == null) try { system.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) } catch (_: Exception) { } else open = true }
}
