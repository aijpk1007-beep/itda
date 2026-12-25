package kr.ocrnote.ui.note

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kr.ocrnote.scan.decodePage

/** 사진을 고르거나 카메라로 찍는다. 사진 권한 없이 고른 것만 받는다 */
class PhotoPick(val gallery: () -> Unit, val scan: () -> Unit)

@Composable
fun rememberPhotoPick(fail: (String) -> Unit, got: (List<Uri>) -> Unit): PhotoPick {
    val activity = LocalActivity.current
    val take by rememberUpdatedState(got); val say by rememberUpdatedState(fail)
    val photos = rememberLauncherForActivityResult(PickMultipleVisualMedia(10)) { if (it.isNotEmpty()) take(it) }
    val scanner = rememberLauncherForActivityResult(StartIntentSenderForResult()) { r ->
        GmsDocumentScanningResult.fromActivityResultIntent(r.data)?.pages?.map { it.imageUri }?.takeIf { it.isNotEmpty() }?.let { take(it) }
    }
    return remember(activity, photos, scanner) {
        PhotoPick({
            try { photos.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) } catch (_: Exception) { say("사진 고르기를 열지 못했어요") }
        }) {
            val problem = "스캐너를 열지 못했어요. Google Play 서비스를 확인해 주세요"
            val options = GmsDocumentScannerOptions.Builder().setPageLimit(10).setGalleryImportAllowed(false)
                .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG).setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL).build()
            if (activity == null) say(problem) else try {
                GmsDocumentScanning.getClient(options).getStartScanIntent(activity).addOnCompleteListener { t ->
                    if (activity.isDestroyed) return@addOnCompleteListener
                    try { scanner.launch(IntentSenderRequest.Builder(checkNotNull(t.result)).build()) } catch (_: Exception) { say(problem) }
                }
            } catch (_: Exception) { say(problem) }
        }
    }
}

/** [uri]의 사진을 바로 세워 [file]에 담는다. 새로 저장하므로 찍은 곳 같은 정보는 따라오지 않는다. 원본은 그대로다 */
suspend fun savePhoto(context: Context, uri: Uri, file: File, limit: Int = 2400): Boolean = withContext(Dispatchers.IO) {
    file.parentFile?.mkdirs()
    val temp = File(context.cacheDir, "photo-${UUID.randomUUID()}")
    try {
        checkNotNull(context.contentResolver.openInputStream(uri)).use { from -> temp.outputStream().use { from.copyTo(it) } }
        val image = upright(temp, limit)
        temp.outputStream().use { check(image.compress(Bitmap.CompressFormat.JPEG, 88, it)) }
        image.recycle()
        // 다 쓴 다음에 제자리에 놓는다. 쓰다 만 사진이 남지 않는다
        val part = File(file.path + ".part")
        temp.copyTo(part, true); check(part.renameTo(file)); true
    } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { false } catch (_: OutOfMemoryError) { false } finally { temp.delete(); File(file.path + ".part").delete() }
}

/** [uri]의 사진을 바로 세워 [limit]까지 줄여 읽는다 */
internal fun uprightPhoto(context: Context, uri: Uri, limit: Int): Bitmap {
    val temp = File(context.cacheDir, "photo-${UUID.randomUUID()}")
    try { checkNotNull(context.contentResolver.openInputStream(uri)).use { from -> temp.outputStream().use { from.copyTo(it) } }; return upright(temp, limit) } finally { temp.delete() }
}

/** 이미 만든 그림을 [file]에 담는다. 뚫린 곳이 있으면 그대로 뚫려 있다 */
suspend fun savePhoto(image: java.io.InputStream, file: File): Boolean = withContext(Dispatchers.IO) {
    file.parentFile?.mkdirs(); val part = File(file.path + ".part")
    try { image.use { from -> part.outputStream().use { from.copyTo(it) } }; check(part.renameTo(file)); true } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { false } finally { part.delete() }
}

private fun upright(file: File, limit: Int): Bitmap {
    if (Build.VERSION.SDK_INT >= 28) return ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { d, info, _ ->
        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val k = limit.toFloat() / maxOf(info.size.width, info.size.height)
        if (k < 1) d.setTargetSize((info.size.width * k).toInt().coerceAtLeast(1), (info.size.height * k).toInt().coerceAtLeast(1))
    }
    val turn = when (ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90f; ExifInterface.ORIENTATION_ROTATE_180 -> 180f; ExifInterface.ORIENTATION_ROTATE_270 -> 270f; else -> 0f
    }
    val image = decodePage(file, limit)
    return if (turn == 0f) image else Bitmap.createBitmap(image, 0, 0, image.width, image.height, Matrix().apply { postRotate(turn) }, true)
}
