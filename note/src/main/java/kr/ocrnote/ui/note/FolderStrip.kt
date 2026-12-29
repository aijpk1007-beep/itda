package kr.ocrnote.ui.note

import android.content.SharedPreferences
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kr.itda.core.emojiOf
import kr.itda.core.withEmoji
import kr.itda.core.withoutEmoji
import kr.itda.ui.EmojiPicker
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.IconTap
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.tap
import kr.ocrnote.core.note.naturalNames
import kr.ocrnote.data.*

// 폴더를 보이고 고르는 것. Note와 Viewer가 함께 쓴다

/** 폴더 일을 한 번 한다. 글과 함께 넘기면 되돌리기까지 붙여서 알린다 */
internal typealias Shelve = (say: String, plan: ShelfPlan) -> Unit

@Composable
internal fun shelver(model: NotesModel): Shelve {
    val outside = LocalOutside.current
    return { say, plan -> model.shelve(plan) { undo -> outside?.say?.invoke(say, null) { model.shelve(undo) } } }
}

internal fun library(context: android.content.Context): SharedPreferences = context.getSharedPreferences("library", 0)
private fun recentKey(viewer: Boolean) = if (viewer) "viewer.folders.recent" else "folders.recent"
/** 최근에 무언가를 넣은 폴더 */
internal fun SharedPreferences.recentFolders(viewer: Boolean) = getString(recentKey(viewer), "").orEmpty().split('\n').filter(String::isNotEmpty)
internal fun SharedPreferences.usedFolder(viewer: Boolean, id: String?) { if (id != null) edit().putString(recentKey(viewer), (listOf(id) + recentFolders(viewer).filter { it != id }).take(6).joinToString("\n")).apply() }

/** 폴더마다 안에 든 노트의 수. 안쪽 폴더에 든 것까지 센다 */
internal fun FolderTree.totals(notes: List<Note>, viewer: Boolean): Map<String, Int> {
    val sum = HashMap<String, Int>()
    for ((id, n) in notes.groupingBy { it.shelf(viewer) }.eachCount()) if (id != null) for (f in way(id)) sum[f.id] = (sum[f.id] ?: 0) + n
    return sum
}

private fun path(d: String) = PathParser().parsePathString(d).toPath()
private val back: Path by lazy { path("M0 6q0-5 5-5h13q3 0 4.5 2.5L24 6h19q5 0 5 5v14H0z") }
private val sheet: Path by lazy { path("M4 12q0-2 2-2h36q2 0 2 2v10H4z") }
private val front: Path by lazy { path("M0 18q0-4 4-4h40q4 0 4 4v17q0 5-5 5H5q-5 0-5-5z") }

/** 작게 놓는 폴더 */
@Composable
internal fun SmallFolder(name: String, tint: Color, width: Dp, modifier: Modifier = Modifier, over: Boolean = false, accent: Color = LocalPalette.current.note) =
    Box(modifier.size(width, width * .84f).drawBehind {
        scale(size.width / 48f, size.height / 40f, Offset.Zero) {
            drawPath(back, tint); drawPath(back, Color.Black.copy(alpha = .13f)); drawPath(sheet, Color(0xFFEEF2F6)); drawPath(front, tint)
            if (over) { drawPath(back, accent, style = Stroke(2f)); drawPath(front, accent.copy(alpha = .35f)); drawPath(front, accent, style = Stroke(2f)) }
        }
    }) {
        val e = emojiOf(name)
        if (e.isNotEmpty()) Box(Modifier.padding(top = width * .28f).fillMaxSize(), Alignment.Center) { T(e, with(LocalDensity.current) { (width * .3f).toSp() }, lines = 1) }
    }

/** 정렬한 폴더들. 고정한 것이 먼저다. 맨 바깥에서는 깊이 있는 고정 폴더도 함께 놓는다 */
internal fun FolderTree.shown(at: String?, compare: Comparator<Folder>?, reversed: Boolean = false): List<Folder> {
    val here = of(at).let { l -> if (compare == null) l else l.sortedWith(compare).let { if (reversed) it.reversed() else it } }
    val pins = if (at == null) all.filter { it.pinned }.sortedBy { way(it.id).size } else here.filter { it.pinned }
    return pins + here.filter { !it.pinned }
}
internal val byName = compareBy<Folder, String>(naturalNames) { it.plainName }

private val CELL = 76.dp
private val GAP = 4.dp
/** 한 줄에 다 들어가는 수 */
internal fun fitting(room: Dp) = ((room + GAP) / (CELL + GAP)).toInt()

/** 폴더와 `모두 보기`가 있는 제목줄 */
@Composable
internal fun StripHead(count: Int, open: Boolean, all: Boolean?, accent: Color, toggle: () -> Unit, list: Boolean = false, spread: () -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    ShelfHead("폴더", count, open, toggle, list = list); Spacer(Modifier.weight(1f))
    if (open && all != null) Box((if (list) Modifier else Modifier.headRow()).height(40.dp).tap(onClick = spread).padding(start = 16.dp), Alignment.CenterEnd) { T(if (all) "한 줄로" else "모두 보기", 14.sp, color = accent, weight = FontWeight.SemiBold, lines = 1) }
}

/** 폴더 한 줄. 옆으로 밀고, [all]이면 여러 줄로 펼친다. 끌고 있는 것([hold])이 끝에 닿으면 저절로 밀린다 */
@Composable
internal fun FolderStrip(list: List<Folder>, count: (Folder) -> String, all: Boolean, accent: Color, over: String? = null, fresh: String? = null, spots: MutableMap<String, Rect>? = null, hold: (() -> Offset?)? = null, open: (Folder) -> Unit, menu: (Folder) -> Unit) {
    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    fun cell(f: Folder, i: Int, modifier: Modifier) {
        val p = LocalPalette.current
        if (spots != null) DisposableEffect(f.id) { onDispose { spots.remove(f.id) } }
        Column(modifier.then(if (spots != null) Modifier.onGloballyPositioned { spots[f.id] = it.boundsInRoot() } else Modifier).combinedClickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, onLongClickLabel = "폴더 메뉴", onLongClick = { menu(f) }) { open(f) }
            .semantics { contentDescription = "폴더 ${f.plainName}, ${count(f)}" }.padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            SmallFolder(f.name, f.tint, 58.dp, over = over == f.id || fresh == f.id, accent = accent)
            T(f.plainName, 13.sp, Modifier.padding(top = 5.dp).fillMaxWidth(), weight = FontWeight.Medium, lines = 2, align = TextAlign.Center)
            Row(Modifier.padding(top = 1.dp), Arrangement.spacedBy(3.dp), Alignment.CenterVertically) { if (f.pinned) Box(Modifier.semantics { contentDescription = "고정한 폴더" }) { Icon(Glyph.UP, 11.dp, accent, 2.6f) }; if (f.favorite) Box(Modifier.semantics { contentDescription = "즐겨찾는 폴더" }) { StarMark(true, 13.dp) }; T(count(f), 12.sp, color = p.mut, lines = 1) }
        }
    }
    if (all) BoxWithConstraints(Modifier.fillMaxWidth()) {
        val n = fitting(maxWidth).coerceAtLeast(4)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { list.chunked(n).forEachIndexed { r, row -> Row(horizontalArrangement = Arrangement.spacedBy(GAP)) { row.forEachIndexed { i, f -> key(f.id) { cell(f, r * n + i, Modifier.weight(1f)) } }; repeat(n - row.size) { Spacer(Modifier.weight(1f)) } } } }
    } else {
        val state = rememberLazyListState(); var box by remember { mutableStateOf(Rect.Zero) }; val edge = with(LocalDensity.current) { 44.dp.toPx() }
        LaunchedEffect(fresh, list) { val i = list.indexOfFirst { it.id == fresh }; if (i >= 0) state.animateScrollToItem(i) }
        if (hold != null) LaunchedEffect(Unit) { while (true) {
            val o = hold(); if (o != null && o.y in box.top..box.bottom) { val go = if (o.x < box.left + edge) -1 else if (o.x > box.right - edge) 1 else 0; if (go != 0) state.scrollBy(go * edge / 6) }
            delay(16)
        } }
        // 줄은 화면 끝까지 닿아서 다음 폴더가 조금 보인다
        LazyRow(Modifier.layoutWide(20.dp).onGloballyPositioned { box = it.boundsInRoot() }, state, PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(GAP)) {
            itemsIndexed(list, { _, f -> f.id }) { i, f -> cell(f, i, Modifier.width(CELL)) }
        }
    }
}

/** 양옆의 여백까지 넓혀 놓는다 */
private fun Modifier.layoutWide(side: Dp) = this then Modifier.layoutBy(side)
private fun Modifier.layoutBy(side: Dp) = androidx.compose.ui.Modifier.then(object : androidx.compose.ui.layout.LayoutModifier {
    override fun androidx.compose.ui.layout.MeasureScope.measure(measurable: androidx.compose.ui.layout.Measurable, constraints: androidx.compose.ui.unit.Constraints): androidx.compose.ui.layout.MeasureResult {
        val w = constraints.maxWidth; val s = side.roundToPx(); val box = measurable.measure(constraints.copy(minWidth = w + 2 * s, maxWidth = w + 2 * s))
        return layout(w, box.height) { box.place(-s, 0) }
    }
})

/** 지나온 길. 길면 가운데를 줄이고, `…`을 누르면 모두 보인다. [last]를 주면 마지막 이름도 누를 수 있다 */
@Composable
internal fun WayBar(tree: FolderTree, at: String?, root: String, modifier: Modifier = Modifier, last: (() -> Unit)? = null, spot: @Composable (String?) -> Modifier = { Modifier }, go: (String?) -> Unit) {
    val p = LocalPalette.current; val way = tree.way(at); var whole by remember { mutableStateOf(false) }
    @Composable
    fun word(t: String, on: Boolean, m: Modifier, tap: (() -> Unit)?) = Row(m.height(44.dp).then(if (tap == null) Modifier else Modifier.tap(onClick = tap)).padding(horizontal = 6.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        T(t, 14.sp, Modifier.widthIn(max = 150.dp), if (on) p.ink else p.mut, if (on) FontWeight.Bold else FontWeight.Normal, 1); if (on && tap != null) Icon(Glyph.DOWN, 13.dp, p.ink)
    }
    Row(modifier.horizontalScroll(rememberScrollState(), reverseScrolling = true), verticalAlignment = Alignment.CenterVertically) {
        word(root, way.isEmpty(), spot(null), if (way.isEmpty()) null else ({ go(null) }))
        val shown: List<Folder?> = if (way.size > 3) listOf(way.first(), null) + way.takeLast(2) else way
        for (f in shown) {
            Icon(Glyph.RIGHT, 11.dp, p.mut)
            if (f == null) Box(Modifier.size(40.dp, 44.dp).tap { whole = true }.semantics { contentDescription = "지나온 길 모두 보기" }, Alignment.Center) { T("…", 16.sp, color = p.mut) }
            else if (f.id == at) word(f.plainName, true, Modifier, last) else word(f.plainName, false, spot(f.id)) { go(f.id) }
        }
    }
    if (whole) ShelfSheet("지나온 길", { whole = false }) { way.forEachIndexed { i, f -> FolderRow(f, "", Modifier.padding(start = 12.dp * minOf(i, 8)), f.id == at) { whole = false; go(f.id) } } }
}

/** 창 안의 폴더 한 줄 */
@Composable
internal fun FolderRow(f: Folder, sub: String, modifier: Modifier = Modifier, on: Boolean = false, tail: @Composable RowScope.() -> Unit = {}, go: () -> Unit) {
    val p = LocalPalette.current
    Row(modifier.fillMaxWidth().heightIn(min = 54.dp).clip(RoundedCornerShape(12.dp)).background(if (on) p.sf else Color.Transparent).tap(onClick = go).semantics(mergeDescendants = true) { }.padding(horizontal = 8.dp, vertical = 5.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        SmallFolder(f.name, f.tint, 34.dp)
        Column(Modifier.weight(1f)) { T(f.plainName, 16.sp, weight = if (on) FontWeight.Bold else FontWeight.Medium, lines = 1); if (sub.isNotEmpty()) T(sub, 13.sp, color = p.mut, lines = 1) }
        tail()
    }
}

@Composable
internal fun FindField(value: String, hint: String, modifier: Modifier = Modifier, change: (String) -> Unit) {
    val p = LocalPalette.current
    Row(modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(14.dp)).background(p.sf).padding(horizontal = 14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Icon(Glyph.FIND, 18.dp, p.mut)
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) T(hint, 16.sp, color = p.mut, lines = 1)
            BasicTextField(value, change, Modifier.fillMaxWidth().semantics { contentDescription = hint }, singleLine = true, textStyle = LocalTextStyle16().copy(color = p.ink), cursorBrush = SolidColor(p.ink))
        }
    }
}
@Composable private fun LocalTextStyle16() = androidx.compose.material3.LocalTextStyle.current.merge(TextStyle(fontSize = 16.sp))

/** 이름이 맞는 폴더. 똑같은 것, 그 말로 시작하는 것, 들어 있는 것 차례다 */
internal fun FolderTree.search(q: String): List<Folder> = q.trim().let { k -> all.filter { it.name.contains(k, true) }.sortedWith(compareBy({ f -> f.plainName.let { if (it.equals(k, true)) 0 else if (it.startsWith(k, true)) 1 else 2 } }, { way(it.id).size }, { it.position })) }

/** 넣을 폴더 고르기. 폴더를 누르면 바로 고르고, 화살표로 안쪽을 펼친다. 새 폴더를 만들어 바로 고를 수도 있다 */
@Composable
internal fun FolderPick(tree: FolderTree, model: NotesModel, viewer: Boolean, now: String?, marks: Boolean, without: (String) -> Boolean = { false }, none: String? = "폴더 없음", pick: (String?) -> Unit) {
    val p = LocalPalette.current; val context = LocalContext.current
    var spread by remember { mutableStateOf(tree.way(now).dropLast(1).map { it.id }.toSet()) }; var into by rememberSaveable { mutableStateOf<String?>(null) }; var q by rememberSaveable { mutableStateOf("") }; var adding by rememberSaveable { mutableStateOf(false) }
    val recent = remember { library(context).recentFolders(viewer) }.mapNotNull { tree[it] }.filter { !without(it.id) }
    fun take(id: String?) { library(context).usedFolder(viewer, id); pick(id) }
    @Composable
    fun row(f: Folder, sub: String) = FolderRow(f, sub, on = marks && now == f.id) { take(f.id) }
    @Composable
    fun branch(f: Folder, deep: Int) {
        val kids = tree.of(f.id).filter { !without(it.id) }; val open = f.id in spread
        Row(Modifier.padding(start = 18.dp * minOf(deep, 6)), verticalAlignment = Alignment.CenterVertically) {
            if (kids.isNotEmpty()) Box(Modifier.size(38.dp, 54.dp).tap { spread = if (open) spread - f.id else spread + f.id }.semantics { contentDescription = "${f.plainName} ${if (open) "접기" else "펼치기"}" }, Alignment.Center) { Icon(if (open) Glyph.DOWN else Glyph.RIGHT, 16.dp, p.mut) } else Spacer(Modifier.width(38.dp))
            FolderRow(f, "", Modifier.weight(1f), marks && now == f.id, tail = { IconTap(Glyph.ADD, "${f.plainName} 안에 새 폴더", size = 17.dp, box = 44.dp, color = p.mut) { into = f.id; adding = true } }) { take(f.id) }
        }
        if (open) for (k in kids) key(k.id) { branch(k, deep + 1) }
    }
    @Composable fun head(t: String) = T(t, 13.sp, Modifier.padding(start = 4.dp, top = 12.dp, bottom = 4.dp), p.mut, FontWeight.Medium)
    if (tree.all.size > 8) FindField(q, "폴더 이름", Modifier.padding(top = 6.dp)) { q = it }
    if (q.isNotBlank()) { val l = tree.search(q).filter { !without(it.id) }.take(30); if (l.isEmpty()) head("찾는 폴더가 없어요"); for (f in l) key(f.id) { row(f, tree.path(tree.above(f.id))) }; return }
    if (none != null) Row(Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(12.dp)).background(if (marks && now == null) p.sf else Color.Transparent).tap { take(null) }.padding(horizontal = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Box(Modifier.width(34.dp), Alignment.Center) { Icon(Glyph.FOLDER, 22.dp, p.mut) }; T(none, 16.sp, lines = 1) }
    if (recent.isNotEmpty() && (tree.all.size > 4 || recent.any { tree.above(it.id) != null })) { head("최근에 넣은 폴더"); for (f in recent.take(3)) key("r" + f.id) { row(f, tree.path(tree.above(f.id))) }; head("모든 폴더") }
    for (f in tree.of(null)) if (!without(f.id)) key(f.id) { branch(f, 0) }
    Row(Modifier.fillMaxWidth().height(54.dp).tap { into = null; adding = true }.padding(horizontal = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Box(Modifier.width(34.dp), Alignment.Center) { Icon(Glyph.ADD, 20.dp, p.ink) }; T("새 폴더", 16.sp, lines = 1) }
    if (adding) NameDialog("폴더 추가", "", { adding = false }) { name -> val f = newFolder(tree, name, into, viewer); model.shelve(ShelfPlan(listOf(f), viewer = viewer)) { take(f.id) } }
}

internal fun newFolder(tree: FolderTree, name: String, parent: String?, viewer: Boolean): Folder = tree.room(parent).let { n -> Folder(name = name, color = tree[parent]?.tint?.toArgb() ?: folderColors[n.mod(folderColors.size)].toArgb(), position = n, parentId = parent, viewer = viewer) }

/** 폴더를 꾹 눌러 여는 창 */
@Composable
internal fun FolderMenu(f: Folder, tree: FolderTree, model: NotesModel, inside: List<Note>, viewer: Boolean, act: Shelve, open: (() -> Unit)?, grab: () -> Unit, moved: (String?) -> Unit = {}, close: () -> Unit) {
    var step by rememberSaveable(f.id) { mutableStateOf("") }
    when (step) {
        "name" -> NameDialog("폴더 이름", withoutEmoji(f.name), close) { if (it.isNotBlank()) act("폴더 이름을 바꿨어요", ShelfPlan(listOf(f.copy(name = withEmoji(emojiOf(f.name), it))), viewer = viewer)) }
        "save" -> FolderSaveSheet(f, tree, model, viewer, close)
        "emoji" -> ShelfSheet("", close) { EmojiPicker(emojiOf(f.name)) { e -> withEmoji(e, f.name).takeIf(String::isNotBlank)?.let { act("폴더 이모지를 바꿨어요", ShelfPlan(listOf(f.copy(name = it)), viewer = viewer)) }; close() } }
        "in" -> NameDialog("폴더 추가", "", close) { act("'${f.plainName}' 안에 '$it' 폴더를 만들었어요", ShelfPlan(listOf(newFolder(tree, it, f.id, viewer)), viewer = viewer)) }
        "merge" -> ShelfSheet("어디에 합칠까요?", close) { FolderPick(tree, model, viewer, null, false, { tree.within(it, f.id) }, null) { to -> val t = tree[to] ?: return@FolderPick; close()
            val base = tree.room(t.id); act("'${f.plainName}' 폴더를 '${t.plainName}'에 합쳤어요", ShelfPlan(tree.of(f.id).mapIndexed { i, k -> k.copy(parentId = t.id, position = base + i) }, inside.associate { it.id to t.id }, setOf(f.id), viewer)); moved(t.id) } }
        else -> ShelfSheet("", close) {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { SmallFolder(f.name, f.tint, 58.dp); Column(Modifier.weight(1f)) { T(f.plainName, 19.sp, weight = FontWeight.Bold, lines = 2); tree.above(f.id)?.let { T(tree.path(it), 13.sp, color = LocalPalette.current.mut, lines = 1) } } }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp).horizontalScroll(rememberScrollState())) { folderColors.forEachIndexed { i, c -> ShelfDot(c, f.tint == c, "폴더 색 ${i + 1}") { act("폴더 색을 바꿨어요", ShelfPlan(listOf(f.copy(color = c.toArgb())), viewer = viewer)) } } }
            Group("", *listOfNotNull(Triple(Glyph.FACE, "이모지") { step = "emoji" }, Triple(Glyph.PEN, "이름 바꾸기") { step = "name" }, open?.let { Triple(Glyph.FOLDER, "열기") { close(); it() } },
                Triple(Glyph.STAR, if (f.favorite) "즐겨찾기 빼기" else "즐겨찾기") { close(); act("'${f.plainName}' 폴더를 즐겨찾기${if (f.favorite) "에서 뺐어요" else "에 넣었어요"}", ShelfPlan(listOf(f.copy(favorite = !f.favorite)), viewer = viewer)) },
                Triple(Glyph.UP, if (f.pinned) "고정 풀기" else "맨 앞에 고정") { close(); act(if (f.pinned) "'${f.plainName}' 폴더의 고정을 풀었어요" else "'${f.plainName}' 폴더를 맨 앞에 고정했어요", ShelfPlan(listOf(f.copy(pinned = !f.pinned)), viewer = viewer)) }).toTypedArray())
            Spacer(Modifier.height(6.dp))
            WideRow("폴더 들고 옮기기", Glyph.RIGHT) { close(); grab() }
            WideRow("안에 새 폴더", Glyph.ADD) { step = "in" }
            if (tree.of(f.id).none { it.name in months }) WideRow("안에 1월~12월 폴더 만들기", Glyph.CALENDAR) { close(); val base = tree.room(f.id); act("'${f.plainName}' 안에 1월~12월 폴더를 만들었어요", ShelfPlan(months.mapIndexed { i, m -> newFolder(tree, m, f.id, viewer).copy(position = base + i) }, viewer = viewer)) }
            if (tree.all.any { !tree.within(it.id, f.id) }) WideRow("다른 폴더와 합치기", Glyph.LAYER) { step = "merge" }
            WideRow("휴대폰에 저장", Glyph.DOWN) { step = "save" }
            WideRow("폴더만 지우기", Glyph.TRASH) { close(); val out = tree.above(f.id); act("폴더만 지웠어요. 안에 있던 것은 ${tree[out]?.let { "'${it.plainName}'에" } ?: "그대로"} 있어요", ShelfPlan(drop = setOf(f.id), viewer = viewer)); moved(out) }
        }
    }
}
private val months = (1..12).map { "${it}월" }
