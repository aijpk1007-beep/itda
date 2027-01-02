package kr.itda.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlin.math.roundToInt
import kr.itda.core.Links

/** 글 속의 링크를 담는 곳. 앱이 준다. 없으면 열기와 복사만 된다 */
interface LinkShelf {
    fun has(url: String): Boolean
    /** 담는다. 이미 담았으면 그 링크를 보인다 */
    fun keep(url: String, name: String)
}
val LocalLinkShelf = staticCompositionLocalOf<LinkShelf?> { null }

/** 브라우저로 연다. 웹 주소가 아니면 열지 않는다. 앱은 그 사이트에 들어가지 않고 주소만 넘긴다 */
fun openLink(c: Context, url: String): Boolean {
    if (!Links.allowed(url)) return false
    val ok = try { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true } catch (_: ActivityNotFoundException) { false } catch (_: SecurityException) { false }
    if (!ok) Toast.makeText(c, "링크를 열 브라우저가 없어요", Toast.LENGTH_SHORT).show()
    return ok
}
fun copyLink(c: Context, url: String) {
    c.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("링크", url))
    // 안드로이드 13부터는 복사했다고 기기가 알려 준다
    if (Build.VERSION.SDK_INT < 33) Toast.makeText(c, "주소를 복사했어요", Toast.LENGTH_SHORT).show()
}

/** 누른 링크 하나와 그 자리. 작은 창이 떠 있는 동안만 있다 */
@Stable
class LinkTap {
    internal class At(val spot: Links.Spot, val name: String, val area: IntRect)
    internal var at by mutableStateOf<At?>(null)
    val open get() = at != null
    /** [area]는 이 창을 그리는 곳에서 잰 주소의 자리다 */
    fun show(text: String, spot: Links.Spot, area: IntRect) { at = At(spot, Links.near(text, spot), area) }
    fun close() { at = null }
}
@Composable fun rememberLinkTap() = remember { LinkTap() }

/** 주소에 색과 밑줄을 넣는다 */
fun AnnotatedString.withLinks(color: Color): AnnotatedString { val l = Links.find(text); if (l.isEmpty()) return this
    return AnnotatedString.Builder(this).apply { l.forEach { addStyle(linkStyle(color), it.from, it.to) } }.toAnnotatedString() }
private fun linkStyle(c: Color) = SpanStyle(color = c, textDecoration = TextDecoration.Underline)
@Composable fun linked(text: String): AnnotatedString { val c = LocalPalette.current.home; return remember(text, c) { AnnotatedString(text).withLinks(c) } }

private fun TextLayoutResult.spot(text: String, at: Offset): Pair<Links.Spot, IntRect>? {
    if (!Links.may(text) || layoutInput.text.length != text.length || at.y < 0 || at.y > size.height) return null
    val line = getLineForVerticalPosition(at.y); if (at.x < getLineLeft(line) - 6 || at.x > getLineRight(line) + 6) return null
    val n = getOffsetForPosition(at); val s = Links.at(text, n) ?: Links.at(text, n - 1) ?: return null
    return s to area(s, line)
}
/** 글에서 주소가 시작하는 줄의 자리 */
fun TextLayoutResult.linkArea(s: Links.Spot) = area(s, getLineForOffset(s.from))
private fun TextLayoutResult.area(s: Links.Spot, line: Int): IntRect {
    val a = maxOf(s.from, getLineStart(line)); val b = (minOf(s.to, getLineEnd(line, true)) - 1).coerceAtLeast(a); val l = getBoundingBox(a); val r = getBoundingBox(b)
    return IntRect(minOf(l.left, r.left).roundToInt(), getLineTop(line).roundToInt(), maxOf(l.right, r.right).roundToInt(), getLineBottom(line).roundToInt())
}

/**
 * 글 위에서 주소를 누르면 [tap]의 창을 띄운다. [whole]이면 누름을 가져가고, 아니면 글 칸이 커서를 옮기게 그대로 흘린다.
 * [pad]는 이 칸의 왼쪽 위에서 글까지의 거리다
 */
fun Modifier.linkTaps(tap: LinkTap, text: () -> String, layout: () -> TextLayoutResult?, pad: Offset = Offset.Zero, whole: Boolean = false): Modifier = composed {
    val t by rememberUpdatedState(text); val l by rememberUpdatedState(layout)
    pointerInput(tap, pad, whole) { awaitEachGesture {
        val down = awaitFirstDown(false, PointerEventPass.Initial); val hit = l()?.spot(t(), down.position - pad)
        if (hit == null) return@awaitEachGesture
        if (whole) down.consume()
        while (true) { val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
            if ((c.position - down.position).getDistance() > viewConfiguration.touchSlop || c.uptimeMillis - down.uptimeMillis > viewConfiguration.longPressTimeoutMillis) return@awaitEachGesture
            if (c.changedToUp()) { if (whole) c.consume(); tap.show(t(), hit.first, hit.second.translate(pad.x.roundToInt(), pad.y.roundToInt())); return@awaitEachGesture } }
    } }
}

/** 누른 링크의 작은 창: 열기, 복사, 링크에 담기. 글과 같은 칸 안에 둔다 */
@Composable
fun LinkWindow(tap: LinkTap) {
    val a = tap.at ?: return; val p = LocalPalette.current; val c = LocalContext.current; val shelf = LocalLinkShelf.current
    val place = remember(a) { object : PopupPositionProvider {
        override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
            val top = anchorBounds.top + a.area.top; val low = anchorBounds.top + a.area.bottom; val y = if (low + popupContentSize.height > windowSize.height) top - popupContentSize.height else low
            return IntOffset((anchorBounds.left + a.area.left).coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)), y.coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0))) }
    } }
    Popup(place, { tap.close() }, PopupProperties(focusable = false)) { Box(Modifier.padding(horizontal = 8.dp, vertical = 7.dp)) {
        Column(Modifier.width(IntrinsicSize.Max).widthIn(max = 330.dp).shadow(10.dp, RoundedCornerShape(16.dp)).clip(RoundedCornerShape(16.dp)).background(p.bg).border(1.dp, p.ln, RoundedCornerShape(16.dp)).semantics { paneTitle = "링크" }.padding(4.dp)) {
            T(a.name, 13.sp, Modifier.widthIn(max = 300.dp).padding(start = 10.dp, end = 10.dp, top = 6.dp), p.mut, lines = 1)
            Row { Act(Glyph.GO, "열기") { tap.close(); openLink(c, a.spot.url) }; Act(Glyph.COPY, "복사") { tap.close(); copyLink(c, a.spot.url) }
                if (shelf != null) { val had = shelf.has(a.spot.url); Act(if (had) Glyph.STAR else Glyph.ADD, if (had) "담은 링크" else "링크에 담기") { tap.close(); shelf.keep(a.spot.url, a.name) } } }
        } } }
}
@Composable
private fun Act(g: Glyph, t: String, go: () -> Unit) = Row(Modifier.height(48.dp).clip(RoundedCornerShape(12.dp)).tap(onClick = go).semantics(mergeDescendants = true) {}.padding(horizontal = 10.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
    Icon(g, 18.dp, LocalPalette.current.home); T(t, 15.sp, weight = FontWeight.SemiBold, lines = 1) }

/** 보기만 하는 글. 주소가 있으면 색과 밑줄이 있고 눌러서 연다. 주소가 없으면 [T]와 같다 */
@Composable
fun LinkT(text: String, size: TextUnit, modifier: Modifier = Modifier, color: Color = LocalPalette.current.ink, weight: FontWeight = FontWeight.Normal, lines: Int = Int.MAX_VALUE, height: TextUnit = 1.35.em, strike: Boolean = false, hand: Boolean = false) {
    if (!Links.may(text)) { if (hand) HandText(text, size, modifier, color, lines) else T(text, size, modifier, color, weight, lines, height = height, strike = strike); return }
    val tap = rememberLinkTap(); var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Box(modifier) {
        Text(linked(text), Modifier.linkTaps(tap, { text }, { layout }, whole = true), color, size, fontWeight = weight, fontFamily = if (hand) Hand else null, textDecoration = if (strike) TextDecoration.LineThrough else null, lineHeight = if (hand) 1.15.em else height, overflow = TextOverflow.Ellipsis, maxLines = lines,
            onTextLayout = { layout = it }, style = if (hand) TextStyle.Default else TextStyle(lineBreak = LineBreak.Paragraph.copy(wordBreak = LineBreak.WordBreak.Phrase), fontFeatureSettings = "tnum"))
        LinkWindow(tap)
    }
}
