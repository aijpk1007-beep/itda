package kr.itda.ui.cal

import android.content.Context
import android.graphics.BitmapFactory
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.itda.core.Event
import kr.itda.core.Memo
import kr.itda.core.Tie
import kr.ocrnote.ui.note.called
import kr.itda.core.Tied
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.ocrnote.data.Note
import kr.ocrnote.ui.note.NotesModel
import kr.ocrnote.ui.note.PagePicture

/** 일정 쪽에서 보는 서재. [all]이 null이면 아직 읽는 중이다 */
class Books(val model: NotesModel, val all: Map<String, Note>?, /** 이름 없는 노트의 첫 글 */ val words: Map<String, String>, val texts: Set<String>, val open: (Tie) -> Unit, /** 여러 곳에 이은 메모 */ val memo: (String?) -> Memo? = { null }, /** 모아 둔 링크 */ val link: (String?) -> kr.itda.core.Link? = { null }, val write: (Event) -> Unit) {
    /** 이을 수 있는 공책과 교재. 최근 것이 앞이다 */
    val live = all.orEmpty().values.filter { !it.trashed }.sortedByDescending { it.updatedAt }
    fun lost(x: Tie) = !x.photo && x.memoId == null && x.linkId == null && all != null && all[x.noteId].let { it == null || it.trashed }
    fun name(b: Note) = b.called(words[b.id])
    /** 이름을 바꿨으면 지금 이름으로 보인다 */
    fun title(x: Tie) = memo(x.memoId)?.title ?: link(x.linkId)?.name ?: (all?.get(x.noteId)?.let { x.copy(name = name(it)) } ?: x).title
}
val LocalBooks = compositionLocalOf<Books?> { null }

@Composable
fun tiedTitle(x: Tied) = if (x is Tie) LocalBooks.current?.title(x) ?: x.title else x.title

/** 이음 하나의 작은 그림. 메모는 쪽지, 공책과 교재는 그 쪽 그대로다 */
@Composable
fun TieCard(x: Tied, modifier: Modifier, /** 쪽 전체를 보인다. 자리를 골라 오릴 때와 크게 볼 때 */ whole: Boolean = false) {
    val p = LocalPalette.current
    if (x is Memo) return SlipCard(x, modifier)
    x as Tie
    if (x.photo) return PhotoCard(x, modifier)
    if (x.linkId != null) return LinkFace(LocalBooks.current?.link?.invoke(x.linkId) ?: kr.itda.core.Link("", x.name, ""), modifier)
    val books = LocalBooks.current; val shape = RoundedCornerShape(8.dp)
    if (x.memoId != null) { val m = books?.memo?.invoke(x.memoId); return if (m != null) SlipCard(m, modifier) else Box(modifier.clip(shape).background(p.slip)) }
    val trashed = books?.all?.get(x.noteId)?.trashed == true
    Box(modifier.clip(shape).background(p.sf).border(1.dp, p.ln, shape)) {
        when {
            books == null || books.all == null -> {}
            books.lost(x) -> { val why = if (trashed) "휴지통에 있음" else "원본 없음"; if (x.area == null) Lost(why) else Kept(x, why) }
            else -> PagePicture(books.model, x.noteId, x.pageId, books.all[x.noteId]?.updatedAt, Modifier.fillMaxSize(), x.area, whole) { if (x.area == null) Lost("원본 없음") else Kept(x, "원본 없음") }
        }
    }
}

/** 이은 사진을 두는 곳 */
private const val PHOTOS = "photos"

/** 이은 사진. [whole]이면 잘라 내지 않고 사진의 비율대로 보인다 */
@Composable
fun PhotoCard(x: Tie, modifier: Modifier, whole: Boolean = false, large: Boolean = false) {
    val p = LocalPalette.current; val context = LocalContext.current; val shape = RoundedCornerShape(8.dp)
    val image by produceState<Pair<Boolean, ImageBitmap?>>(false to null, x.noteId, large) { value = true to withContext(Dispatchers.IO) { runCatching { small(x.picture(context), if (large) 2400 else 700)?.asImageBitmap() }.getOrNull() } }
    val i = image.second
    val box = if (whole) modifier.aspectRatio(i?.let { (it.width.toFloat() / it.height).coerceIn(.6f, 2.4f) } ?: 1.45f) else modifier
    Box(box.clip(shape).background(p.sf).border(1.dp, p.ln, shape)) {
        if (i != null) Image(i, null, Modifier.fillMaxSize(), contentScale = if (whole || large) ContentScale.Fit else ContentScale.Crop) else if (image.first) Lost("사진 없음")
    }
}
private fun small(f: File, limit: Int): android.graphics.Bitmap? {
    if (!f.exists()) return null
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f.path, o)
    var k = 1; while (maxOf(o.outWidth, o.outHeight) / (k * 2) >= limit) k *= 2
    return BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = k })
}

/** 어디에도 이어져 있지 않은 사진을 치운다. 되돌릴 수 없게 된 뒤(앱을 새로 열 때)에만 부른다. [used]는 이어진 noteId다 */
fun sweepPhotos(context: Context, used: Set<String>, now: Long = System.currentTimeMillis()) {
    File(context.filesDir, PHOTOS).listFiles()?.forEach { f -> if (Tie.PHOTO + f.name.substringBefore('.') !in used && now - f.lastModified() > 86_400_000) f.delete() }
}

/** 사진을 잇는 창을 연다. 뒤의 값이 참이면 카메라로 찍는다 */
val LocalPhotos = compositionLocalOf<((Target, Boolean) -> Unit)?> { null }

/** 부분을 이을 때 함께 저장하는 그림. 같은 부분을 여러 곳에 이어도 하나다 */
fun Tie.picture(context: Context) = if (photo) File(context.filesDir, "$PHOTOS/${noteId.removePrefix(Tie.PHOTO)}.jpg") else File(context.filesDir, "ties/" + MessageDigest.getInstance("SHA-256").digest("$noteId|$pageId|$area".toByteArray()).joinToString("") { "%02x".format(it) } + ".webp")

@Composable
private fun Kept(x: Tie, why: String) {
    val p = LocalPalette.current; val context = LocalContext.current
    val image by produceState<Pair<Boolean, ImageBitmap?>>(false to null, x.noteId, x.pageId, x.area) { value = true to withContext(Dispatchers.IO) { x.picture(context).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }?.asImageBitmap() } }
    val i = image.second
    if (i != null) Box(Modifier.fillMaxSize()) {
        Image(i, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        T(why, 12.sp, Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(p.sf.copy(alpha = .92f)).padding(vertical = 2.dp), p.mut, lines = 1, align = TextAlign.Center)
    } else if (image.first) Lost(why)
}

@Composable
private fun Lost(t: String) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) { Icon(Glyph.TIE, 16.dp, p.mut); T(t, 12.sp, color = p.mut, lines = 1) }
}

/** 아직 어디에도 잇지 않은 이음을 만든다 */
fun kr.ocrnote.ui.note.Material.tie() = Tie(java.util.UUID.randomUUID().toString(), noteId, pageId, page, title, textbook, System.currentTimeMillis(), area = area)

/** 이은 링크의 작은 그림: 첫 글자와 사이트 이름 */
@Composable
private fun LinkFace(x: kr.itda.core.Link, modifier: Modifier) { val p = LocalPalette.current
    Column(modifier.clip(RoundedCornerShape(8.dp)).background(p.homeB), Arrangement.Center, Alignment.CenterHorizontally) { Icon(Glyph.WEB, 22.dp, p.home); if (x.host.isNotEmpty()) T(x.host, 12.sp, Modifier.padding(horizontal = 6.dp, vertical = 3.dp), p.home, androidx.compose.ui.text.font.FontWeight.SemiBold, 1) } }
