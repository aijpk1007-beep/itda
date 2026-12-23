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
import kr.ocrnote.ui.note.displayTitle
import kr.itda.core.Tied
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.ocrnote.data.Note
import kr.ocrnote.ui.note.NotesModel
import kr.ocrnote.ui.note.PagePicture

/** 일정 쪽에서 보는 서재. [all]이 null이면 아직 읽는 중이다 */
class Books(val model: NotesModel, val all: Map<String, Note>?, val texts: Set<String>, val open: (Tie) -> Unit, val write: (Event) -> Unit) {
    /** 이을 수 있는 공책과 교재. 최근 것이 앞이다 */
    val live = all.orEmpty().values.filter { !it.trashed }.sortedByDescending { it.updatedAt }
    fun lost(x: Tie) = all != null && all[x.noteId].let { it == null || it.trashed }
    /** 이름을 바꿨으면 지금 이름으로 보인다 */
    fun title(x: Tie) = (all?.get(x.noteId)?.let { x.copy(name = it.displayTitle) } ?: x).title
}
val LocalBooks = compositionLocalOf<Books?> { null }

@Composable
fun tiedTitle(x: Tied) = if (x is Tie) LocalBooks.current?.title(x) ?: x.title else x.title

/** 이음 하나의 작은 그림. 메모는 쪽지, 공책과 교재는 그 쪽 그대로다 */
@Composable
fun TieCard(x: Tied, modifier: Modifier) {
    val p = LocalPalette.current
    if (x is Memo) return SlipCard(x, modifier)
    x as Tie
    val books = LocalBooks.current; val shape = RoundedCornerShape(8.dp)
    val trashed = books?.all?.get(x.noteId)?.trashed == true
    Box(modifier.clip(shape).background(p.sf).border(1.dp, p.ln, shape)) {
        when {
            books == null || books.all == null -> {}
            books.lost(x) -> { val why = if (trashed) "휴지통에 있음" else "원본 없음"; if (x.area == null) Lost(why) else Kept(x, why) }
            else -> PagePicture(books.model, x.noteId, x.pageId, books.all[x.noteId]?.updatedAt, Modifier.fillMaxSize(), x.area) { if (x.area == null) Lost("원본 없음") else Kept(x, "원본 없음") }
        }
    }
}

/** 부분을 이을 때 함께 저장하는 그림. 같은 부분을 여러 곳에 이어도 하나다 */
fun Tie.picture(context: Context) = File(context.filesDir, "ties/" + MessageDigest.getInstance("SHA-256").digest("$noteId|$pageId|$area".toByteArray()).joinToString("") { "%02x".format(it) } + ".webp")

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
