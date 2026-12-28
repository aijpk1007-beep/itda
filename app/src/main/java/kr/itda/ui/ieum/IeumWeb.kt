package kr.itda.ui.ieum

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import kr.itda.core.ThingKind
import kr.itda.ui.Glyph
import kr.itda.ui.IconTap
import kr.itda.ui.LocalPalette
import kr.itda.ui.T

/** 적은 것이 주소면 그 주소, 아니면 찾기 주소. http는 https로 올린다 */
fun webAddress(text: String): String? {
    val t = text.trim(); if (t.isEmpty()) return null
    val url = Regex("^https?://\\S+$", RegexOption.IGNORE_CASE); val bare = Regex("^[\\w-]+(\\.[\\w-]+)+(:\\d+)?(/\\S*)?$")
    return when { url.matches(t) -> "https://" + t.substringAfter("://"); bare.matches(t) && !t.first().isDigit() -> "https://$t"; else -> "https://m.search.naver.com/search.naver?query=" + Uri.encode(t) }
}
/** 웹 화면이 갈 수 있는 곳. 다른 앱을 여는 주소와 기기 안의 파일은 막는다 */
fun webAllowed(url: String?) = url != null && url.startsWith("https://", true)
/** 쓰던 브라우저에서 연다. 그 앱이 없으면 휴대폰이 정한 브라우저에서 연다. 아무것도 없으면 false */
fun openOutside(c: android.content.Context, url: String, app: String?): Boolean {
    fun go(to: String?) = runCatching { c.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(url)).setPackage(to).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    return webAllowed(url) && (app != null && go(app) || go(null))
}
fun webHost(url: String) = Uri.parse(url).host.orEmpty().removePrefix("www.").removePrefix("m.")

/** 인터넷. [kr.itda.data.TiePrefs.web]을 켜기 전에는 웹 화면을 만들지도 않는다 */
@Composable
fun IeumWeb(i: IeumState, wide: Boolean) {
    val p = LocalPalette.current; val s = i.s; val place = s.prefs.ties.browser
    if (place != kr.itda.data.WebIn.APP) { var word by remember { mutableStateOf("") }; val c = LocalContext.current
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp)) { Find(word, "찾을 말이나 주소", Modifier.weight(1f), { webAddress(word)?.let { if (!openOutside(c, it, place.app)) s.notice = kr.itda.ui.cal.Notice("브라우저를 열지 못했어요") } }) { word = it } }
            WebPlaces(i); T("찾기를 누르면 ${place.label}에서 열려요. 마음에 드는 쪽에서 공유를 누르고 it:da를 고르면 ‘모은 것’에 들어와요.", 14.sp, Modifier.padding(horizontal = 18.dp, vertical = 8.dp), p.mut) }
        return }
    if (!s.prefs.ties.web) { Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 14.dp)) {
        T("인터넷을 켤까요", 20.sp, weight = FontWeight.Bold)
        T("여는 쪽의 주소와 찾는 말만 그 사이트로 나가요. 노트, 일정, 이음판의 내용은 나가지 않아요.", 15.sp, Modifier.padding(vertical = 12.dp))
        Go(Glyph.WEB, "켜기") { s.set(s.prefs.copy(ties = s.prefs.ties.copy(web = true))) }
        WebPlaces(i)
        T("켜지 않아도 돼요. 쓰던 브라우저에서 공유를 누르고 it:da를 고르면 ‘모은 것’에 들어와요.", 14.sp, Modifier.padding(top = 14.dp), p.mut)
    }; return }
    var word by remember { mutableStateOf(i.url?.let { if ("search.naver.com" in it) "" else webHost(it) }.orEmpty()) }; var view by remember { mutableStateOf<WebView?>(null) }; var url by remember { mutableStateOf(i.url) }; var title by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }; var bad by remember { mutableStateOf<String?>(null) }; var cut by remember { mutableStateOf(false) }; var sel by remember { mutableStateOf<Rect?>(null) }; var free by remember { mutableStateOf(false) }; var loop by remember { mutableStateOf(emptyList<Offset>()) }; val scope = rememberCoroutineScope(); val context = LocalContext.current
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    fun go(t: String) { val a = webAddress(t) ?: return; focus.clearFocus(); bad = null; url = a; i.url = a; view?.loadUrl(a) }
    fun thing(kind: ThingKind) = Thing.web(i.newId(), url!!, title.ifBlank { webHost(url!!) }, webHost(url!!)).copy(kind = kind)
    DisposableEffect(Unit) { val f = { if (cut) { cut = false; sel = null; true } else if (url != null && view?.canGoBack() == true) { view?.goBack(); true } else false }; i.webBack = f; onDispose { if (i.webBack === f) i.webBack = null } }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = if (url == null) 14.dp else 4.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (url != null) IconTap(Glyph.LEFT, "앞 화면", size = 18.dp, box = 42.dp) { if (view?.canGoBack() == true) view?.goBack() else { url = null; i.url = null; word = ""; view?.loadUrl("about:blank"); view?.clearHistory() } }
            Find(word, "찾을 말이나 주소", Modifier.weight(1f), { go(word) }) { word = it }
            if (url != null) IconTap(Glyph.LOOP, "새로 고침", size = 18.dp, box = 42.dp) { bad = null; view?.reload() }
        }
        if (url == null) Column(Modifier.padding(horizontal = 18.dp)) { WebPlaces(i); Say("찾는 말은 네이버로 나가요. 주소를 적으면 그 사이트로 바로 가요."); Say("쓰던 브라우저에서 공유를 누르고 it:da를 골라도 ‘모은 것’에 들어와요.") }
        else Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
            if (cut) { kr.itda.ui.Segments(kr.ocrnote.ui.note.CutShapes, free, Modifier.weight(1f)) { free = it; sel = null; loop = emptyList() }; Quiet("그만") { cut = false; sel = null; loop = emptyList() }
                val all = sel == null; Go(null, if (all) "화면 통째로" else "조각 놓기") { val v = view; val r = sel ?: v?.let { Rect(0f, 0f, it.width.toFloat(), it.height.toFloat()) }?.takeIf { it.width > 0 && it.height > 0 }; if (v != null && r != null) { val t = thing(ThingKind.CLIP).copy(ratio = r.width / r.height); val b = shoot(v, r, if (free) loop else emptyList()); cut = false; sel = null; loop = emptyList()
                    scope.launch { val ok = b != null && withContext(Dispatchers.IO) { runCatching { val f = t.file(context); f.parentFile?.mkdirs(); val part = File(f.path + ".part"); part.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }; part.renameTo(f) }.getOrDefault(false) }; b?.recycle(); if (ok) i.place(listOf(t)) else s.notice = kr.itda.ui.cal.Notice("조각을 가져오지 못했어요") } } } }
            else { Quiet("주소", soft = true) { i.place(listOf(thing(ThingKind.WEB))) }
                Quiet("고른 글", soft = true) { view?.evaluateJavascript("window.getSelection().toString()") { j -> val t = runCatching { org.json.JSONTokener(j).nextValue() as? String }.getOrNull()?.trim().orEmpty().take(1500); if (t.isEmpty()) s.notice = kr.itda.ui.cal.Notice("화면의 글을 꾹 눌러 고른 뒤 눌러 주세요") else i.place(listOf(thing(ThingKind.QUOTE).copy(text = t))) } }
                Quiet("오려 오기", soft = true) { cut = true; if (!wide) i.tall = true }; Spacer(Modifier.weight(1f)); if (busy) T("여는 중", 12.sp, color = p.mut) }
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(top = 6.dp)) {
            // 다른 탭에 가 있는 동안에는 웹 화면을 돌리지 않는다
            if (url != null && s.tab == 4) Browser({ view = it; it?.loadUrl(url!!) }, { u, t -> if (webAllowed(u)) { url = u; i.url = u; word = if ("search.naver.com" in u!!) word else webHost(u) }; if (t != null) title = t }, { busy = it }) { bad = it }
            if (bad != null) Box(Modifier.fillMaxSize().background(p.bg).padding(24.dp), Alignment.TopCenter) { T(bad!!, 15.sp, color = p.mut) }
            if (cut) Box(Modifier.fillMaxSize().semantics { contentDescription = "오려 올 화면" }.pointerInput(Unit) { awaitEachGesture { val d = awaitFirstDown(); d.consume(); val o = d.position; sel = null; loop = listOf(o)
                while (true) { val c = awaitPointerEvent().changes.firstOrNull { it.id == d.id } ?: break; c.consume(); val t = Offset(c.position.x.coerceIn(0f, size.width.toFloat()), c.position.y.coerceIn(0f, size.height.toFloat())); if (free) loop = loop + t; sel = (if (free) Rect(loop.minOf { it.x }, loop.minOf { it.y }, loop.maxOf { it.x }, loop.maxOf { it.y }) else Rect(minOf(o.x, t.x), minOf(o.y, t.y), maxOf(o.x, t.x), maxOf(o.y, t.y))).takeIf { it.width > 40 && it.height > 40 }; if (!c.pressed) break } } }
                .drawBehind { drawRect(p.ink.copy(alpha = .12f)); if (free) { if (loop.size > 1) { val l = androidx.compose.ui.graphics.Path().apply { moveTo(loop[0].x, loop[0].y); loop.drop(1).forEach { lineTo(it.x, it.y) }; if (sel != null) close() }; drawPath(l, p.tabs[4].copy(alpha = .16f)); drawPath(l, p.tabs[4], style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 4.dp.toPx())))) } } else sel?.let { drawRect(p.tabs[4].copy(alpha = .16f), it.topLeft, it.size); drawRect(p.tabs[4], it.topLeft, it.size, style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 4.dp.toPx())))) } })
        }
    }
}
/** 인터넷을 어디서 열지 */
@Composable
private fun WebPlaces(i: IeumState) = Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) { val t = i.s.prefs.ties
    T("어디서 열까요", 13.sp, Modifier.padding(start = 4.dp, bottom = 4.dp), LocalPalette.current.mut)
    kr.itda.ui.Segments(kr.itda.data.WebIn.entries.map { it to it.label }, t.browser, Modifier.fillMaxWidth(), true) { i.s.set(i.s.prefs.copy(ties = t.copy(browser = it))) } }

/** 보이는 화면에서 고른 곳만 그림으로 뜬다. 올가미로 둘렀으면 그 밖은 희게 둔다 */
private fun shoot(v: WebView, r: Rect, loop: List<Offset> = emptyList()): Bitmap? = runCatching {
    val b = Bitmap.createBitmap(r.width.toInt(), r.height.toInt(), Bitmap.Config.RGB_565); val c = Page(b); c.drawColor(-1); if (loop.size > 2) c.clipPath(android.graphics.Path().apply { moveTo(loop[0].x - r.left, loop[0].y - r.top); loop.drop(1).forEach { lineTo(it.x - r.left, it.y - r.top) }; close() }); c.translate(-r.left - v.scrollX, -r.top - v.scrollY); v.draw(c); b
}.getOrNull()

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun Browser(ready: (WebView?) -> Unit, now: (String?, String?) -> Unit, busy: (Boolean) -> Unit, bad: (String?) -> Unit) {
    val held = remember { arrayOfNulls<WebView>(1) }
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
        ready(this)
    } }, Modifier.fillMaxSize())
    DisposableEffect(Unit) { onDispose { ready(null); held[0]?.apply { stopLoading(); destroy() } } }
}
