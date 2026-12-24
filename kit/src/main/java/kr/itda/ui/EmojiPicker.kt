package kr.itda.ui

import android.content.Context
import android.graphics.Paint
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private class Emoji(val kind: Int, val face: String, val words: String) { val flat = words.replace(" ", "") }

private val KINDS = listOf("최근", "사람", "동물", "음식", "여행", "활동", "물건", "기호", "국기")
/** 아직 고른 적이 없을 때 최근 칸에 보이는 것 */
private val FIRST = listOf("📚", "⚡", "🧯", "✈️", "🎂", "🩺", "🏠", "🛠️", "💊", "🚗", "💰", "📝", "🏃", "🍚", "☕", "❤️")

private object Emojis {
    private var all: List<Emoji>? = null
    /** 이 기기가 그릴 수 있는 것만. 처음 한 번 읽어 둔다 */
    @Synchronized fun read(c: Context): List<Emoji> = all ?: Paint().let { paint ->
        c.assets.open("emoji.txt").bufferedReader().readLines().mapNotNull { l -> l.split('\t').takeIf { it.size == 3 && paint.hasGlyph(it[1]) }?.let { Emoji(it[0].toInt(), it[1], it[2]) } }
    }.also { all = it }
    private fun prefs(c: Context) = c.getSharedPreferences("emoji", Context.MODE_PRIVATE)
    fun recent(c: Context) = prefs(c).getString("recent", "")!!.split(' ').filter { it.isNotEmpty() }.let { r -> r + (FIRST - r.toSet()).take((16 - r.size).coerceAtLeast(0)) }
    fun used(c: Context, e: String) { val old = prefs(c).getString("recent", "")!!.split(' ').filter { it.isNotEmpty() && it != e }; prefs(c).edit().putString("recent", (listOf(e) + old).take(24).joinToString(" ")).apply() }
}

/** 이모지 고르기. 기기에 있는 그림을 쓰고 한국어 이름으로 찾는다. 빈 글을 고르면 떼는 것이다 */
@Composable
fun EmojiPicker(now: String, modifier: Modifier = Modifier, pick: (String) -> Unit) {
    val p = LocalPalette.current; val c = LocalContext.current
    val all by produceState(emptyList<Emoji>()) { value = withContext(Dispatchers.IO) { Emojis.read(c) } }
    val recent = remember { Emojis.recent(c) }
    var kind by rememberSaveable { mutableIntStateOf(0) }
    var word by rememberSaveable { mutableStateOf("") }
    val key = word.replace(" ", "")
    val shown = remember(all, kind, key) { if (key.isNotEmpty()) all.filter { key in it.flat || it.face == key } else if (kind == 0) recent.map { f -> all.find { it.face == f } ?: Emoji(0, f, f) } else all.filter { it.kind == kind } }
    val grid = rememberLazyGridState()
    LaunchedEffect(kind, key) { grid.scrollToItem(0) }
    fun choose(e: String) { if (e.isNotEmpty()) Emojis.used(c, e); pick(e) }
    Column(modifier) {
        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            T("이모지 고르기", 20.sp, Modifier.weight(1f), weight = FontWeight.Bold)
            if (now.isNotEmpty()) Box(Modifier.height(48.dp).tap { choose("") }.padding(horizontal = 8.dp), Alignment.Center) { T("떼기", 15.sp, color = p.mut) }
        }
        Row(Modifier.padding(top = 4.dp, bottom = 6.dp).fillMaxWidth().height(46.dp).clip(RoundedCornerShape(14.dp)).background(p.sf).padding(horizontal = 14.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Icon(Glyph.FIND, 18.dp, p.mut)
            BasicTextField(word, { word = it.take(20) }, Modifier.weight(1f).semantics { contentDescription = "이모지 찾기" }, textStyle = TextStyle(p.ink, 16.sp), singleLine = true, cursorBrush = SolidColor(p.ink)) { inner ->
                Box { if (word.isEmpty()) T("생일, 약, 자동차처럼 찾기", 16.sp, color = p.mut, lines = 1); inner() }
            }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            KINDS.forEachIndexed { i, k -> val on = key.isEmpty() && kind == i
                Box(Modifier.height(44.dp).tap { word = ""; kind = i }.semantics { selected = on }.padding(horizontal = 11.dp), Alignment.Center) { T(k, 14.sp, color = if (on) p.ink else p.mut, weight = if (on) FontWeight.Bold else FontWeight.Normal) } }
        }
        LazyVerticalGrid(GridCells.Adaptive(44.dp), Modifier.fillMaxWidth().height(330.dp), grid) {
            if (shown.isEmpty() && all.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { T("비슷한 말로 찾아보세요.", 14.sp, Modifier.padding(vertical = 40.dp), p.mut, align = androidx.compose.ui.text.style.TextAlign.Center) }
            items(shown, key = { it.face }) { e ->
                Box(Modifier.height(46.dp).tap { choose(e.face) }.semantics(mergeDescendants = true) { contentDescription = "이모지 " + e.words.substringBefore(' ') }, Alignment.Center) { T(e.face, 25.sp, height = 1.1.em) }
            }
        }
    }
}
