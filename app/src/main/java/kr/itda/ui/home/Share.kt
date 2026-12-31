package kr.itda.ui.home

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kr.itda.core.Memo
import kr.itda.core.Thing
import kr.itda.core.ThingKind
import kr.itda.core.Tie
import kr.itda.ui.Glyph
import kr.itda.ui.Hand
import kr.itda.ui.HandText
import kr.itda.ui.Icon
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.LocalBooks
import kr.itda.ui.cal.Target
import kr.itda.ui.cal.picture
import kr.itda.ui.ieum.IeumState
import kr.itda.ui.ieum.LocalIeum
import kr.itda.ui.ieum.ratioOf
import kr.itda.ui.tap
import kr.ocrnote.data.Note
import kr.ocrnote.data.Paper
import kr.ocrnote.ui.note.savePhoto
import kr.ocrnote.ui.photo.LocalPhotoDrawer
import kr.ocrnote.ui.photo.PhotoOrigins
import kr.ocrnote.ui.photo.ShelfPhoto

/** 한 번에 받는 사진의 수 */ private const val MOST = 30
/** 다른 앱이 공유한 사진. 사진이 아니거나 우리 앱의 파일을 가리키는 것은 받지 않는다 */
@Suppress("DEPRECATION")
fun sharedPhotos(i: Intent, own: String): List<Uri> { if (i.type?.startsWith("image/") != true) return emptyList()
    val l = when (i.action) { Intent.ACTION_SEND -> listOfNotNull(i.getParcelableExtra<android.os.Parcelable>(Intent.EXTRA_STREAM) as? Uri); Intent.ACTION_SEND_MULTIPLE -> i.getParcelableArrayListExtra<android.os.Parcelable>(Intent.EXTRA_STREAM).orEmpty().filterIsInstance<Uri>(); else -> emptyList() }
    return l.filter { it.scheme == ContentResolver.SCHEME_CONTENT && it.authority?.substringAfter('@')?.startsWith(own) == false }.distinct().take(MOST) }

/** 앱에 베껴 넣는다. 원본은 그대로 둔다 */
private suspend fun copy(c: Context, x: ShelfPhoto, name: String, order: Long): Tie? { val t = Tie(UUID.randomUUID().toString(), Tie.PHOTO + UUID.randomUUID(), null, 0, name, false, order); return t.takeIf { savePhoto(c, x.uri, t.picture(c)) }?.also { PhotoOrigins(c).put(it.noteId, x) } }

/** 갤러리에서 공유한 사진을 어디에 넣을지 고른다. 넣거나 닫으면 보던 갤러리로 돌아간다 */
@Composable
fun ShareSheet(s: CalState, l: List<Uri>) { val p = LocalPalette.current; val c = LocalContext.current; val activity = LocalActivity.current; val scope = rememberCoroutineScope(); val i = LocalIeum.current; val books = LocalBooks.current; val shelf = LocalPhotoDrawer.current?.shelf
    var step by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { if (activity?.isChangingConfigurations == false && !activity.isFinishing) activity.moveTaskToBack(true) } }
    suspend fun photos() = l.map { shelf?.find(it) ?: ShelfPhoto(0, it, "사진", 0, 0, "", "") }
    fun done(say: String) { Toast.makeText(c, say, Toast.LENGTH_SHORT).show(); s.sheet = null }
    fun told(n: Int, to: String) = done(if (n == 0) "사진을 넣지 못했어요" else if (n < l.size) "${l.size}장 가운데 ${n}장만 넣었어요" else "$to 사진 ${n}장을 넣었어요")
    fun work(f: suspend () -> Unit) { if (busy) return; busy = true; scope.launch(Dispatchers.Main) { f() } }
    fun board(to: String, put: (IeumState, List<Thing>) -> Unit) { if (i != null) work { while (!i.ready) delay(30); val made = photos().mapNotNull { x -> copy(c, x, "", 0) }.map { t -> Thing("photo:${t.id}", ThingKind.PHOTO, "", t.noteId, ratio = withContext(Dispatchers.IO) { ratioOf(t.picture(c)) }) }; if (made.isNotEmpty()) put(i, made); told(made.size, to) } }
    fun note(id: String?) { val d = s.today; if (books != null) work { books.model.receive(photos(), id, Note(title = "${d.monthValue}월 ${d.dayOfMonth}일 사진", paper = Paper.LINED, cover = "none"), { _, t, n, _ -> told(n, "$t 노트에") }) { done("사진을 넣지 못했어요") } } }
    if (busy) { Title("넣고 있어요"); Help("사진 ${l.size}장을 옮겨 담는 중이에요. 원본은 그대로 있어요."); return }
    Title(when (step) { "board" -> "어느 이음판에 넣을까요?"; "note" -> "어느 노트에 넣을까요?"; "day" -> "오늘 어디에 넣을까요?"; else -> "어디에 넣을까요?" })
    Row(Modifier.padding(bottom = 10.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) { l.take(4).forEach { u -> val b by produceState<ImageBitmap?>(null, u) { value = shelf?.thumb(ShelfPhoto(0, u, "", 0, 0, "", ""))?.asImageBitmap() }; Box(Modifier.size(62.dp).clip(RoundedCornerShape(11.dp)).background(p.s2)) { b?.let { Image(it, "공유한 사진", Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } } }; T("사진 ${l.size}장", 14.sp, Modifier.padding(start = 4.dp), p.mut, lines = 1) }
    when (step) {
        "" -> { Next("이음판", Glyph.BRANCH) { step = "board" }; Next("노트", Glyph.NOTE) { step = "note" }; Next("오늘 일정이나 메모", Glyph.CALENDAR) { step = "day" }; Next("나중에 정하기", Glyph.TRAY) { board("모은 것에") { i, t -> i.gather(t, false) } } }
        "board" -> { Next("새 이음", Glyph.ADD) { board("새 이음판에") { i, t -> i.into(i.make("${s.today.monthValue}월 ${s.today.dayOfMonth}일 사진").id, t) } }; i?.live.orEmpty().forEach { x -> Next(x.name) { board("${x.name}에") { i, t -> i.into(x.id, t) } } } }
        "note" -> { Next("새 노트", Glyph.ADD) { note(null) }; books?.live.orEmpty().filter { it.id !in books!!.texts && it.formId == null }.take(20).forEach { b -> Next(books!!.name(b)) { note(b.id) } } }
        "day" -> { var text by remember { mutableStateOf("") }
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp).heightIn(min = 52.dp).clip(RoundedCornerShape(14.dp)).background(p.slip).padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) { BasicTextField(text, { text = it.take(500) }, Modifier.weight(1f).semantics { contentDescription = "함께 남길 메모" }, textStyle = TextStyle(p.ink, 20.sp, fontFamily = Hand), cursorBrush = SolidColor(p.note)) { inner -> Box { if (text.isEmpty()) HandText("함께 남길 메모 (안 써도 돼요)", 20.sp, color = p.slipMut); inner() } }; Icon(Glyph.PEN, 18.dp, p.slipMut) }
            fun put(t: Target, to: String) = work { val now = System.currentTimeMillis(); val made = photos().mapIndexedNotNull { k, x -> copy(c, x, "${s.today.monthValue}월 ${s.today.dayOfMonth}일에 넣은 사진", now + k) }; if (made.isNotEmpty()) s.takePhotos(made, t, text.trim().ifEmpty { null }?.let { Memo(UUID.randomUUID().toString(), it, s.today, now, t.eventId, t.day) }); told(made.size, to) }
            Next("오늘 날짜에", Glyph.CALENDAR) { put(Target(day = s.today), "오늘에") }; s.on(s.today).forEach { e -> Next(listOfNotNull(e.start?.let { kr.itda.core.clock(it) }, e.name.ifBlank { "이름 없는 일정" }).joinToString(" ")) { put(Target(e.id), "${e.name.ifBlank { "일정" }}에") } } }
    } }
