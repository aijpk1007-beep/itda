package kr.itda.ui.ieum

import kr.ocrnote.core.note.InkPoint
import kr.ocrnote.ui.note.lassoLine
import kr.ocrnote.ui.note.trail
import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Canvas as Page
import android.net.Uri
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kr.itda.core.Thing
import kr.itda.data.Seek
import kr.itda.ui.cal.SetTab
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.size
import kr.itda.core.ThingKind
import kr.itda.ui.Glyph
import kr.itda.ui.IconTap
import kr.itda.ui.LocalPalette
import kr.itda.ui.T

/** 적은 것이 주소면 그 주소, 아니면 찾기 주소. http는 https로 올린다 */
fun webAddress(text: String, seek: Seek = Seek.NAVER): String? {
    val t = text.trim(); if (t.isEmpty()) return null
    val url = Regex("^https?://\\S+$", RegexOption.IGNORE_CASE); val bare = Regex("^[\\w-]+(\\.[\\w-]+)+(:\\d+)?(/\\S*)?$")
    return when { url.matches(t) -> "https://" + t.substringAfter("://"); bare.matches(t) && !t.first().isDigit() -> "https://$t"; else -> seek.url + Uri.encode(t) }
}
/** 찾은 결과를 보는 쪽인지. 주소 대신 찾은 말을 그대로 둔다 */
private fun found(url: String) = Seek.entries.any { url.startsWith(it.url.substringBefore('?')) }
/** 홈으로 삼을 주소. 주소가 아닌 말이면 없다 */
fun webHome(text: String): String? = webAddress(text)?.takeIf { !it.startsWith(Seek.NAVER.url) }
/** 웹 화면이 갈 수 있는 곳. 다른 앱을 여는 주소와 기기 안의 파일은 막는다 */
fun webAllowed(url: String?) = url != null && url.startsWith("https://", true)
fun webHost(url: String) = Uri.parse(url).host.orEmpty().removePrefix("www.").removePrefix("m.")

/** 인터넷. [kr.itda.data.TiePrefs.web]을 켜기 전에는 웹 화면을 만들지도 않는다 */
@Composable
fun IeumWeb(i: IeumState, wide: Boolean) {
    val p = LocalPalette.current; val s = i.s
    if (!s.prefs.ties.web) { Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 14.dp)) {
        T("인터넷을 켤까요", 20.sp, weight = FontWeight.Bold)
        T("여는 쪽의 주소와 찾는 말만 그 사이트로 나가요. 노트, 일정, 이음판의 내용은 나가지 않아요.", 15.sp, Modifier.padding(vertical = 12.dp))
        Go(Glyph.WEB, "켜기") { s.set(s.prefs.copy(ties = s.prefs.ties.copy(web = true))) }
        T("켜지 않아도 돼요. 쓰던 브라우저에서 공유를 누르고 it:da를 고르면 ‘모은 것’에 들어와요.", 14.sp, Modifier.padding(top = 14.dp), p.mut)
    }; return }
    var word by remember { mutableStateOf((i.url ?: s.prefs.ties.site).let { if (found(it)) "" else webHost(it) }) }; var view by remember { mutableStateOf<WebView?>(null) }; var url by remember { mutableStateOf(i.url ?: s.prefs.ties.site.takeIf(::webAllowed)) }; var fore by remember { mutableStateOf(false) }; var title by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }; var bad by remember { mutableStateOf<String?>(null) }; var cut by remember { mutableStateOf(false) }; var take by remember { mutableStateOf(false) }; var sel by remember { mutableStateOf<Rect?>(null) }; var free by remember { mutableStateOf(false) }; var live by remember { mutableStateOf(false) }; var loop by remember { mutableStateOf(emptyList<Offset>()) }; val scope = rememberCoroutineScope(); val context = LocalContext.current
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    LaunchedEffect(Unit) { if (i.url == null) i.url = url }
    fun go(t: String) { val a = webAddress(t, s.prefs.ties.seek) ?: return; focus.clearFocus(); bad = null; url = a; i.url = a; view?.loadUrl(a) }
    fun blank() { url = null; i.url = null; word = ""; fore = false; view?.loadUrl("about:blank"); view?.clearHistory() }
    /** 정해 둔 홈으로 간다. 정하지 않았으면 빈 화면이다 */
    fun home() { val h = s.prefs.ties.site; focus.clearFocus(); if (webAllowed(h)) { word = webHost(h); go(h) } else blank() }
    /** 지금 보는 곳을 홈으로 삼는다 */
    fun settle() { val was = s.prefs.ties.site; val u = url ?: return; s.set(s.prefs.copy(ties = s.prefs.ties.copy(site = u))); s.notice = kr.itda.ui.cal.Notice("지금 보는 곳을 홈으로 정했어요") { s.set(s.prefs.copy(ties = s.prefs.ties.copy(site = was))) } }
    fun thing(kind: ThingKind) = Thing.web(i.newId(), url!!, title.ifBlank { webHost(url!!) }, webHost(url!!)).copy(kind = kind)
    DisposableEffect(Unit) { val f = { if (cut) { cut = false; sel = null; true } else if (take) { take = false; true } else if (url != null && view?.canGoBack() == true) { view?.goBack(); true } else false }; i.webBack = f; onDispose { if (i.webBack === f) i.webBack = null; i.away = false } }
    LaunchedEffect(url, cut, take, bad, i.full) { i.away = false }
    val root = androidx.compose.ui.platform.LocalView.current
    /** 웹의 글 제목이나 사진을 꾹 눌러 든 것 */
    val lift = remember(i) { WebLift(i, context, scope, root) }
    /** 넓은 전체 화면에서는 주소와 단추를 한 줄에 모은다 */
    val solo = i.full && url != null; val one = solo && androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 640
    val acts: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
            if (cut) { kr.itda.ui.Segments(kr.ocrnote.ui.note.CutShapes, free, Modifier.weight(1f)) { free = it; sel = null; loop = emptyList() }; Quiet("그만") { cut = false; sel = null; loop = emptyList() }
                IconTap(Glyph.COPY, "그림 복사", size = 19.dp, box = 42.dp) { val v = view; val r = sel ?: v?.let { Rect(0f, 0f, it.width.toFloat(), it.height.toFloat()) }?.takeIf { it.width > 0 && it.height > 0 }; val b = if (v != null && r != null) shoot(v, r, if (free) loop else emptyList()) else null
                    cut = false; sel = null; loop = emptyList(); scope.launch { s.copied(b != null && kr.ocrnote.ui.note.PictureClip.put(context, b)); b?.recycle() } }
                val all = sel == null; Go(null, if (all) "화면 통째로" else "조각 놓기") { val v = view; val r = sel ?: v?.let { Rect(0f, 0f, it.width.toFloat(), it.height.toFloat()) }?.takeIf { it.width > 0 && it.height > 0 }; if (v != null && r != null) { val t = thing(ThingKind.CLIP).copy(ratio = r.width / r.height); val b = shoot(v, r, if (free) loop else emptyList()); cut = false; sel = null; loop = emptyList()
                    scope.launch { if (t.keep(context, b)) i.place(listOf(t)) else s.notice = kr.itda.ui.cal.Notice("조각을 가져오지 못했어요") } } } }
            else { Quiet("주소", soft = true) { take = false; i.place(listOf(thing(ThingKind.WEB))) }
                Quiet("고른 글", soft = true) { take = false; view?.evaluateJavascript("window.getSelection().toString()") { j -> val t = runCatching { org.json.JSONTokener(j).nextValue() as? String }.getOrNull()?.trim().orEmpty().take(1500); if (t.isEmpty()) s.notice = kr.itda.ui.cal.Notice("화면의 글을 꾹 눌러 고른 뒤 눌러 주세요") else i.place(listOf(thing(ThingKind.QUOTE).copy(text = t))) } }
                Quiet("오려 오기", soft = true) { take = false; cut = true; if (!wide) i.tall = true }; if (!one) Spacer(Modifier.weight(1f)); if (busy) T("여는 중", 12.sp, color = p.mut) }
    }
    Column(Modifier.fillMaxSize()) {
        // 한 줄이다. 가져오기를 누르거나 오리는 동안에는 이 줄이 그 단추들로 바뀐다
        Yield(i, 1) { Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = if (url == null) 14.dp else 4.dp, end = 10.dp), Arrangement.spacedBy(if (one) 4.dp else 0.dp), Alignment.CenterVertically) {
            if (url != null && !solo && (cut || take)) Row(Modifier.weight(1f).padding(start = 8.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) { acts(); if (!cut) IconTap(Glyph.CLOSE, "가져오기 접기", size = 16.dp, box = 42.dp) { take = false } }
            else if (!(one && cut)) {
            if (url != null) IconTap(Glyph.LEFT, "앞 화면", size = 18.dp, box = 38.dp) { if (view?.canGoBack() == true) view?.goBack() else blank() }
            if (url != null && fore) IconTap(Glyph.RIGHT, "다음 화면", size = 18.dp, box = 38.dp) { view?.goForward() }
            if (url != null) Home(::home, ::settle)
            val kept = url?.let { if (found(it)) null else webHost(it) }
            Find(word, "찾을 말이나 주소", Modifier.weight(1f), { go(word) }, url != null, if (url == null) null else ({ if (word.isNotEmpty() && kept != null && word != kept) IconTap(Glyph.CLOSE, "지우기", size = 14.dp, box = 36.dp) { word = "" }
                else IconTap(Glyph.LOOP, if (busy) "여는 중" else "새로 고침", size = 17.dp, box = 36.dp, color = if (busy) p.tabs[4] else p.ink) { bad = null; view?.reload() } })) { word = it }
            if (url != null && !solo) Quiet("가져오기", Modifier.padding(start = 6.dp), soft = true) { focus.clearFocus(); take = true }
            }
            if (one) acts(); if (solo) FullTap(i, wide)
        } }
        if (url == null) Column(Modifier.padding(horizontal = 18.dp)) { Say("찾는 말은 ${s.prefs.ties.seek.label}에서 찾아요. 주소를 적으면 그 사이트로 바로 가요."); Say("글 제목이나 사진을 꾹 눌러 끌면 판에 놓여요."); Say("쓰던 브라우저에서 공유를 누르고 it:da를 골라도 ‘모은 것’에 들어와요."); Quiet("홈 화면과 찾는 곳 정하기", soft = true) { s.setting = SetTab.TIE } }
        Box(Modifier.weight(1f).fillMaxWidth().steady(i, LocalBig.current)) {
            // 다른 탭에 가 있는 동안에는 웹 화면을 돌리지 않는다
            if (url != null && s.tab == 4) Browser({ view = it; it?.loadUrl(url!!) }, { u, t -> if (webAllowed(u)) { url = u; i.url = u; word = if (found(u!!)) word else webHost(u) }; if (t != null) title = t; fore = view?.canGoForward() == true }, { busy = it }, { i.away = it }, lift) { bad = it }
            if (bad != null) Box(Modifier.fillMaxSize().background(p.bg).padding(24.dp), Alignment.TopCenter) { T(bad!!, 15.sp, color = p.mut) }
            if (cut) Box(Modifier.fillMaxSize().semantics { contentDescription = "오려 올 화면" }.pointerInput(Unit) { awaitEachGesture { val d = awaitFirstDown(); d.consume(); val o = d.position; sel = null; loop = listOf(o); live = true
                while (true) { val c = awaitPointerEvent().changes.firstOrNull { it.id == d.id } ?: break; c.consume(); val t = Offset(c.position.x.coerceIn(0f, size.width.toFloat()), c.position.y.coerceIn(0f, size.height.toFloat())); if (free) loop = loop + c.trail().map { Offset(it.x.coerceIn(0f, size.width.toFloat()), it.y.coerceIn(0f, size.height.toFloat())) }; sel = (if (free) Rect(loop.minOf { it.x }, loop.minOf { it.y }, loop.maxOf { it.x }, loop.maxOf { it.y }) else Rect(minOf(o.x, t.x), minOf(o.y, t.y), maxOf(o.x, t.x), maxOf(o.y, t.y))).takeIf { it.width > 40 && it.height > 40 }; if (!c.pressed) break }; live = false } }
                .drawBehind { drawRect(p.ink.copy(alpha = .12f)); if (free) { lassoLine(loop.map { InkPoint(it.x, it.y) }, 1f, p.tabs[4], live) } else sel?.let { drawRect(p.tabs[4].copy(alpha = .16f), it.topLeft, it.size); drawRect(p.tabs[4], it.topLeft, it.size, style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 4.dp.toPx())))) } })
        }
        // 휴대폰의 전체 화면에서는 단추를 손가락이 닿는 아래에 둔다
        if (solo && !one) Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically, acts)
    }
}
/** 홈. 꾹 누르면 지금 보는 곳이 홈이 된다 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun Home(go: () -> Unit, keep: () -> Unit) { val view = androidx.compose.ui.platform.LocalView.current
    Box(Modifier.size(38.dp).combinedClickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, onLongClickLabel = "지금 보는 곳을 홈으로", onLongClick = { view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); keep() }, onClick = go).semantics { contentDescription = "인터넷 홈" }, Alignment.Center) { kr.itda.ui.Icon(Glyph.HOUSE, 19.dp) } }

/**
 * 아래로 읽으면 줄을 비키고, 위로 올리거나 맨 위에 닿으면 돌려놓는다. 손가락이 닿아 있거나 화면이 미끄러지는 동안에는 바꾸지 않는다.
 * 그때 바꾸면 화면이 손가락 밑에서 움직여 글이 떨린다
 */
@SuppressLint("ClickableViewAccessibility")
private fun WebView.yieldTo(away: (Boolean) -> Unit, lift: WebLift) {
    val d = resources.displayMetrics.density; var finger = false; var sum = 0; var rest = 0L; var now = false
    lateinit var calm: Runnable
    fun judge() {
        val t = android.os.SystemClock.uptimeMillis(); if (t < rest) { sum = 0; return }
        val to = if (scrollY < 4 * d) false else if (sum > 24 * d) true else if (sum < -24 * d) false else return
        sum = 0; if (to == now || to && contentHeight * d < height + 400 * d) return
        // 줄이 비키면 화면 높이가 바뀌어 한 번 더 움직인다. 그것은 세지 않는다
        now = to; rest = t + 450; away(to)
    }
    // 줄이 비키면 쪽을 다시 짠다. 미끄러지는 중에 하면 뚝 끊기므로 멎은 뒤에 한다
    calm = Runnable { if (!finger) judge() }
    setOnLongClickListener { lift.take(this) }
    setOnTouchListener { _, e -> if (lift.follow(this, e)) return@setOnTouchListener true; when (e.actionMasked) { android.view.MotionEvent.ACTION_DOWN -> { finger = true; sum = 0; removeCallbacks(calm) }; android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> { finger = false; postDelayed(calm, STILL) } }; false }
    setOnScrollChangeListener { _, _, y, _, old -> sum += y - old; if (!finger) { removeCallbacks(calm); postDelayed(calm, STILL) } }
}

private const val STILL = 120L

/**
 * 웹을 보는 동안 화면을 기기가 낼 수 있는 가장 빠른 주사율로 돌린다. 따로 말하지 않으면 손을 뗀 뒤 미끄러질 때 60으로 떨어지는 기기가 있다.
 * 해상도는 그대로 두고, 화면을 닫으면 돌려놓는다. 휴대폰 설정에서 60으로 묶어 두었으면 그것을 따른다
 */
@Composable
private fun FastScreen() { val view = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(view) { val w = (generateSequence(view.context) { (it as? android.content.ContextWrapper)?.baseContext }.firstOrNull { it is android.app.Activity } as? android.app.Activity)?.window; val d = view.display
        val best = d?.let { fastest(it.mode, it.supportedModes.toList()) }
        if (w != null && best != null) w.attributes = w.attributes.apply { preferredDisplayModeId = best.modeId }
        onDispose { if (w != null && best != null) w.attributes = w.attributes.apply { preferredDisplayModeId = 0 } } } }
/** 지금과 해상도가 같은 것 가운데 가장 빠른 것 */
internal fun fastest(now: android.view.Display.Mode, all: List<android.view.Display.Mode>) = all.filter { it.physicalWidth == now.physicalWidth && it.physicalHeight == now.physicalHeight }.maxByOrNull { it.refreshRate }

/** 오린 그림을 저장한다 */
private suspend fun Thing.keep(context: android.content.Context, b: Bitmap?): Boolean { if (b == null) return false
    val ok = withContext(Dispatchers.IO) { runCatching { val f = file(context); f.parentFile?.mkdirs(); val part = File(f.path + ".part"); part.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 95, it) }; part.renameTo(f) }.getOrDefault(false) }; b.recycle(); return ok }

/**
 * 웹에서 꾹 눌러 드는 것. 사진은 보이는 그대로 오리고, 글 제목이나 링크는 그 글의 제목과 주소로 든다.
 * 끌어다 놓으면 그 자리에, 그냥 떼면 판의 빈 곳에 놓인다. 그림을 따로 내려받지 않으므로 새로 나가는 것은 없다
 */
internal class WebLift(val i: IeumState, val context: android.content.Context, val scope: kotlinx.coroutines.CoroutineScope, val root: android.view.View) {
    private var x = 0f; private var y = 0f; private var at = Offset.Zero; private var from = Offset.Zero
    private var got: kotlinx.coroutines.CompletableDeferred<Thing?>? = null; private var shown: Thing? = null; private var moved = false; private var told = false
    private fun on(e: android.view.MotionEvent): Offset { val o = IntArray(2); root.getLocationOnScreen(o); return Offset(e.rawX - o[0], e.rawY - o[1]) }

    fun take(v: WebView): Boolean {
        val hit = v.hitTestResult; val page = v.url?.takeIf(::webAllowed) ?: return false
        val picture = hit.type == WebView.HitTestResult.IMAGE_TYPE || hit.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE
        // 그냥 글을 누르면 웹이 하던 대로 글을 고르게 둔다
        if (!picture && hit.type != WebView.HitTestResult.SRC_ANCHOR_TYPE) return false
        val id = i.newId(); val name = v.title.orEmpty(); val wait = kotlinx.coroutines.CompletableDeferred<Thing?>(); got = wait; moved = false; told = false; from = at
        val first = link(if (hit.type == WebView.HitTestResult.SRC_ANCHOR_TYPE) hit.extra else null, page, "", name, id); shown = first; i.hover(listOf(first), at)
        v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        v.evaluateJavascript(lookup(x / v.width, y / v.height)) { j ->
            val o = runCatching { org.json.JSONObject(org.json.JSONTokener(j).nextValue() as String) }.getOrNull()
            val t = link(o?.optString("href"), page, o?.optString("text").orEmpty(), name, id); val r = o?.optJSONArray("box")?.let { b -> webBox(List(4) { b.optDouble(it, 0.0).toFloat() }, v.width.toFloat(), v.height.toFloat()) }
            if (picture && r != null) { val clip = t.copy(kind = ThingKind.CLIP, ratio = r.width / r.height); val b = shoot(v, r); show(clip); scope.launch { wait.complete(if (clip.keep(context, b)) clip else t) } } else { show(t); wait.complete(t) }
        }
        return true
    }
    private fun show(t: Thing) { shown = t; if (got != null) i.hover(listOf(t), at) }

    /** 든 동안의 손가락. 들고 있으면 웹에는 보내지 않는다 */
    fun follow(v: WebView, e: android.view.MotionEvent): Boolean {
        val wait = got; at = on(e)
        if (wait == null) { if (e.actionMasked == android.view.MotionEvent.ACTION_DOWN) { x = e.x; y = e.y }; return false }
        // 웹에는 손을 거둔 것으로 알려 누른 채로 남지 않게 한다
        if (!told) { told = true; val off = android.view.MotionEvent.obtain(e); off.action = android.view.MotionEvent.ACTION_CANCEL; v.onTouchEvent(off); off.recycle() }
        if ((at - from).getDistance() > 12 * v.resources.displayMetrics.density) moved = true
        when (e.actionMasked) {
            android.view.MotionEvent.ACTION_UP -> { got = null; val end = at; val far = moved; val now = shown; i.held = null; i.over = null
                scope.launch { val t = kotlinx.coroutines.withTimeoutOrNull(3000) { wait.await() } ?: now?.takeIf { it.kind == ThingKind.WEB }; if (t == null) i.s.notice = kr.itda.ui.cal.Notice("가져오지 못했어요") else if (far) { i.hover(listOf(t), end); i.drop() } else i.place(listOf(t)) } }
            android.view.MotionEvent.ACTION_CANCEL -> { got = null; i.held = null; i.over = null }
            else -> shown?.let { i.hover(listOf(it), at) }
        }
        return true
    }
    private fun link(href: String?, page: String, text: String, name: String, id: String): Thing { val u = href?.let { if (it.startsWith("http", true)) webAddress(it) else null } ?: page; return Thing.web(id, u, text.trim().take(200).ifEmpty { if (u == page) name.ifBlank { webHost(u) } else webHost(u) }, webHost(u)) }
}
/** 누른 자리(0~1)에 있는 링크의 주소와 제목, 그림의 자리를 찾는 글. 쪽을 바꾸지 않고 읽기만 한다 */
internal fun lookup(x: Float, y: Float) = """(function(){var v=window.visualViewport||{width:innerWidth,height:innerHeight,offsetLeft:0,offsetTop:0};
var x=$x*v.width+v.offsetLeft,y=$y*v.height+v.offsetTop,a=null,m=null;document.elementsFromPoint(x,y).forEach(function(e){if(!a&&e.closest)a=e.closest('a[href]');if(!m&&(e.tagName=='IMG'||e.tagName=='VIDEO'))m=e;});
var t='';if(a){(a.innerText||a.getAttribute('aria-label')||'').split('\n').forEach(function(s){s=s.trim();if(s.length>t.length)t=s;});}if(!t&&m)t=m.alt||'';
var b=null;if(m){var r=m.getBoundingClientRect();b=[(r.left-v.offsetLeft)/v.width,(r.top-v.offsetTop)/v.height,(r.right-v.offsetLeft)/v.width,(r.bottom-v.offsetTop)/v.height];}
return JSON.stringify({href:a?a.href:'',text:t.slice(0,200),box:b});})()"""
/** 그림의 자리를 보이는 화면 안으로 자른다. 너무 작으면 그림으로 치지 않는다 */
internal fun webBox(b: List<Float>, w: Float, h: Float): Rect? { val r = Rect((b[0] * w).coerceIn(0f, w), (b[1] * h).coerceIn(0f, h), (b[2] * w).coerceIn(0f, w), (b[3] * h).coerceIn(0f, h)); return r.takeIf { it.width >= 40 && it.height >= 40 } }

/** 보이는 화면에서 고른 곳만 그림으로 뜬다. 올가미로 둘렀으면 그 밖은 희게 둔다 */
private fun shoot(v: WebView, r: Rect, loop: List<Offset> = emptyList()): Bitmap? = runCatching {
    // 화면보다 크게 그린다. 원본이 더 큰 사진과 글자가 또렷하게 남는다. 너무 커지지 않게 600만 점까지다
    val k = kotlin.math.sqrt(6_000_000f / (r.width * r.height)).coerceIn(1f, 2f)
    val b = Bitmap.createBitmap((r.width * k).toInt(), (r.height * k).toInt(), Bitmap.Config.ARGB_8888); val c = Page(b); c.drawColor(-1); c.scale(k, k); if (loop.size > 2) c.clipPath(android.graphics.Path().apply { moveTo(loop[0].x - r.left, loop[0].y - r.top); loop.drop(1).forEach { lineTo(it.x - r.left, it.y - r.top) }; close() }); c.translate(-r.left - v.scrollX, -r.top - v.scrollY); v.draw(c); b
}.getOrNull()

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun Browser(ready: (WebView?) -> Unit, now: (String?, String?) -> Unit, busy: (Boolean) -> Unit, away: (Boolean) -> Unit, lift: WebLift, bad: (String?) -> Unit) {
    val held = remember { arrayOfNulls<WebView>(1) }
    FastScreen()
    AndroidView({ c -> WebView(c).apply {
        layoutParams = ViewGroup.LayoutParams(-1, -1); held[0] = this
        settings.apply { javaScriptEnabled = true; domStorageEnabled = true; allowFileAccess = false; allowContentAccess = false; setGeolocationEnabled(false); mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW; javaScriptCanOpenWindowsAutomatically = false; setSupportMultipleWindows(false); saveFormData = false; builtInZoomControls = true; displayZoomControls = false; useWideViewPort = true; loadWithOverviewMode = true
            // 약속대로 여는 사이트에만 닿게 한다. 주소를 구글에 물어보는 기능도 끈다
            if (android.os.Build.VERSION.SDK_INT >= 26) safeBrowsingEnabled = false }
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, q: WebResourceRequest): Boolean { val u = q.url.toString(); if (webAllowed(u)) return false; if (u.startsWith("http://", true) && q.isForMainFrame) v.loadUrl("https://" + u.substringAfter("://")); return true }
            override fun onPageStarted(v: WebView, u: String?, b: Bitmap?) { bad(null); busy(true); now(u, null) }
            override fun onPageFinished(v: WebView, u: String?) { busy(false); now(u, v.title) }
            override fun doUpdateVisitedHistory(v: WebView, u: String?, again: Boolean) = now(u, v.title)
            override fun onReceivedError(v: WebView, q: WebResourceRequest, e: android.webkit.WebResourceError) { if (q.isForMainFrame) { busy(false); bad("열지 못했어요. 인터넷 연결과 주소를 확인해 주세요.") } }
            override fun onReceivedSslError(v: WebView, h: android.webkit.SslErrorHandler, e: android.net.http.SslError) { h.cancel(); busy(false); bad("안전하지 않은 사이트라 열지 않았어요.") }
        }
        // 위치, 카메라, 마이크를 달라는 요청은 모두 거절한다
        webChromeClient = object : WebChromeClient() { override fun onPermissionRequest(q: android.webkit.PermissionRequest) = q.deny(); override fun onReceivedTitle(v: WebView, t: String?) = now(v.url, t) }
        if (android.os.Build.VERSION.SDK_INT >= 35) requestedFrameRate = android.view.View.REQUESTED_FRAME_RATE_CATEGORY_HIGH
        yieldTo(away, lift)
        ready(this)
    } }, Modifier.fillMaxSize())
    DisposableEffect(Unit) { onDispose { ready(null); held[0]?.apply { stopLoading(); destroy() } } }
}
