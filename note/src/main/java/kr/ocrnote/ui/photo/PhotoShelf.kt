package kr.ocrnote.ui.photo

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kr.ocrnote.core.note.InkPoint
import kr.ocrnote.core.note.PaperBox
import kr.ocrnote.core.note.PhotoShape
import kr.ocrnote.core.note.Spin
import kr.ocrnote.core.note.inkBounds
import kr.ocrnote.ui.note.uprightPhoto

/** 사진첩의 사진 한 장. [width]와 [height]는 바로 세운 크기이고, 모르면 0이다. [key]는 넣은 사진을 알아보는 표시다 */
data class ShelfPhoto(val id: Long, val uri: Uri, val name: String, val width: Int, val height: Int, val album: String, val key: String) {
    val ratio get() = if (width > 0 && height > 0) width.toFloat() / height else 1f
}

/** 넣을 것. [cut]은 오린 모양(0–1)이고 없으면 통째다. [box]면 네모로 오린다 */
data class Shot(val photo: ShelfPhoto, val cut: List<InkPoint>? = null, val box: Boolean = false, /** 먼저 이렇게 돌리고 오린다. 90도씩만 쓴다 */ val spin: Spin = Spin()) {
    /** 원본 그대로 넣으면 되는 것 */
    val whole get() = cut == null && spin.plain
    private val part: PaperBox get() = cut?.let(::inkBounds) ?: PaperBox(0f, 0f, 1f, 1f)
    val shape get() = PhotoShape((if (spin.side) 1 / photo.ratio else photo.ratio) * part.w / part.h.coerceAtLeast(.001f), ((if (spin.side) photo.height else photo.width) * part.w).toInt())
}

enum class Access { NONE, SOME, ALL }

const val RECENT = "최근"

/** 사진첩 읽기. 읽기만 하고 원본은 고치지 않는다 */
interface PhotoShelf {
    fun access(): Access
    /** 새 사진부터 */
    suspend fun list(): List<ShelfPhoto>
    suspend fun thumb(p: ShelfPhoto): Bitmap?
    /** 바로 세운 그림. 긴 쪽이 [limit]을 넘지 않는다 */
    suspend fun full(p: ShelfPhoto, limit: Int): Bitmap?
    fun stream(p: ShelfPhoto): InputStream?
    /** 사진첩이 바뀌면 부른다. 돌려준 것을 부르면 그만 듣는다 */
    fun watch(changed: () -> Unit): () -> Unit = { }
}

/** 권한 이름. 안드로이드 14부터 고른 사진만 허용할 수 있다 */
val PHOTO_PERMISSIONS: Array<String> = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
    Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

class DeviceShelf(private val context: Context) : PhotoShelf {
    private val images = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    private fun has(p: String) = context.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    override fun access() = when {
        has(if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE) -> Access.ALL
        Build.VERSION.SDK_INT >= 34 && has(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> Access.SOME
        else -> Access.NONE
    }

    override suspend fun list(): List<ShelfPhoto> = withContext(Dispatchers.IO) {
        val m = MediaStore.Images.Media.DATE_ADDED
        val place = if (Build.VERSION.SDK_INT >= 29) MediaStore.Images.Media.RELATIVE_PATH else @Suppress("DEPRECATION") MediaStore.Images.Media.DATA
        val out = ArrayList<ShelfPhoto>()
        try {
            context.contentResolver.query(images, arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME, MediaStore.Images.Media.WIDTH, MediaStore.Images.Media.HEIGHT,
                MediaStore.Images.Media.ORIENTATION, MediaStore.Images.Media.BUCKET_DISPLAY_NAME, m, place), null, null, "$m DESC, ${MediaStore.Images.Media._ID} DESC")?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0); val turned = c.getInt(4) % 180 != 0; val w = c.getInt(2); val h = c.getInt(3)
                    out += ShelfPhoto(id, ContentUris.withAppendedId(images, id), c.getString(1) ?: "사진", if (turned) h else w, if (turned) w else h, albumOf(c.getString(5), c.getString(7)), "$id-${c.getLong(6)}")
                }
            }
        } catch (_: SecurityException) { }
        out
    }

    private val seen = object : LruCache<Long, Bitmap>((Runtime.getRuntime().maxMemory() / 1024 / 10).toInt()) { override fun sizeOf(key: Long, value: Bitmap) = value.byteCount / 1024 }
    override suspend fun thumb(p: ShelfPhoto): Bitmap? = seen.get(p.id).takeIf { p.id != 0L } ?: withContext(Dispatchers.IO) {
        try {
            val b = if (Build.VERSION.SDK_INT >= 29) context.contentResolver.loadThumbnail(p.uri, Size(320, 320), null) else uprightPhoto(context, p.uri, 320)
            if (p.id != 0L) seen.put(p.id, b); b
        } catch (e: CancellationException) { throw e } catch (_: Exception) { null } catch (_: OutOfMemoryError) { null }
    }
    override suspend fun full(p: ShelfPhoto, limit: Int): Bitmap? = withContext(Dispatchers.IO) {
        try { uprightPhoto(context, p.uri, limit) } catch (e: CancellationException) { throw e } catch (_: Exception) { null } catch (_: OutOfMemoryError) { null }
    }
    override fun stream(p: ShelfPhoto): InputStream? = context.contentResolver.openInputStream(p.uri)

    override fun watch(changed: () -> Unit): () -> Unit {
        val o = object : ContentObserver(Handler(Looper.getMainLooper())) { override fun onChange(self: Boolean) = changed() }
        context.contentResolver.registerContentObserver(images, true, o)
        return { context.contentResolver.unregisterContentObserver(o) }
    }
}

/** 사진이 든 모음의 이름. 카메라, 스크린샷, 문서가 아니면 폴더 이름 그대로다 */
internal fun albumOf(bucket: String?, path: String?): String {
    val b = bucket.orEmpty(); val at = "${path.orEmpty()}/$b"
    fun has(vararg words: String) = words.any { at.contains(it, true) }
    return when {
        has("screenshot", "스크린샷") -> "스크린샷"
        has("/document", "documents/", "scan", "문서", "스캔") -> "문서"
        b.equals("Camera", true) || has("DCIM/Camera") -> "카메라"
        else -> b.ifBlank { "그 밖" }
    }
}

/** 있는 모음만. 카메라, 스크린샷, 문서가 앞에 오고 나머지는 새 사진이 있는 순서다 */
internal fun albums(l: List<ShelfPhoto>): List<String> {
    val all = l.mapTo(LinkedHashSet()) { it.album }; val first = listOf("카메라", "스크린샷", "문서").filter { it in all }
    return listOf(RECENT) + first + (all - first.toSet())
}

/** 돌리고 뒤집은 새 그림 */
internal fun Bitmap.spun(s: Spin): Bitmap = if (s.plain) this else Bitmap.createBitmap(this, 0, 0, width, height, android.graphics.Matrix().apply { if (s.flip) setScale(-1f, 1f); postRotate(s.angle) }, false)
/** [of]를 [shot]처럼 돌린 다음 오린 부분만 새 그림으로 만든다 */
internal fun cutOut(of: Bitmap, shot: Shot): Bitmap {
    val src = of.spun(shot.spin); val loop = shot.cut ?: return src; val b = inkBounds(loop)
    val x = (b.x * src.width).toInt().coerceIn(0, src.width - 1); val y = (b.y * src.height).toInt().coerceIn(0, src.height - 1)
    val w = (b.w * src.width).toInt().coerceIn(1, src.width - x); val h = (b.h * src.height).toInt().coerceIn(1, src.height - y)
    if (shot.box) return Bitmap.createBitmap(src, x, y, w, h)
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val path = Path().apply { loop.forEachIndexed { i, p -> if (i == 0) moveTo(p.x * src.width - x, p.y * src.height - y) else lineTo(p.x * src.width - x, p.y * src.height - y) }; close() }
    Canvas(out).run { val q = Paint(Paint.ANTI_ALIAS_FLAG); drawPath(path, q); q.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN); drawBitmap(src, -x.toFloat(), -y.toFloat(), q) }
    return out
}

/** 앱에 담을 복사본. 통째면 원본 그대로이고, 오린 것은 새 그림이다 */
suspend fun PhotoShelf.bytes(shot: Shot): InputStream = withContext(Dispatchers.IO) {
    if (shot.whole) return@withContext checkNotNull(stream(shot.photo))
    val part = cutOut(checkNotNull(full(shot.photo, 3000)), shot)
    val out = ByteArrayOutputStream(); check(part.compress(if (shot.box || shot.cut == null && !part.hasAlpha()) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG, 92, out))
    ByteArrayInputStream(out.toByteArray())
}

/** 어느 사진에서 온 그림인지 적어 둔다. 넣은 사진 표시에만 쓰고 이 기기에만 남는다 */
class PhotoOrigins(context: Context) {
    private val prefs = context.getSharedPreferences("photo_origins", 0)
    fun put(copy: String, photo: ShelfPhoto) { if (photo.key.isNotEmpty()) prefs.edit().putString(copy, photo.key).apply() }
    /** 자른 그림도 같은 사진이다 */
    fun same(copy: String, from: String) { of(from)?.let { prefs.edit().putString(copy, it).apply() } }
    fun of(copy: String): String? = prefs.getString(copy, null)
}
