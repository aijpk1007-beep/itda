package kr.ocrnote.ui.photo

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PhotoShelfTest {
    private val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    /** 휴대폰 사진첩 흉내. 예시 이름만 쓴다 */
    private class Media : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, columns: Array<String>?, a: String?, b: Array<String>?, order: String?): Cursor = MatrixCursor(columns).apply {
            assertTrue(order!!.startsWith("date_added DESC"))
            fun row(id: Long, name: String, w: Int, h: Int, turn: Int, bucket: String?, path: String) = addRow(columns!!.map { when (it) { "_id" -> id; "_display_name" -> name; "width" -> w; "height" -> h; "orientation" -> turn; "bucket_display_name" -> bucket; "date_added" -> 100 + id; "datetaken" -> if (id == 5L) 1_700_000_000_000L else null; else -> path } })
            row(5, "a.jpg", 4000, 3000, 90, "Camera", "DCIM/Camera/"); row(4, "b.png", 1080, 2340, 0, "Screenshots", "DCIM/Screenshots/"); row(3, "c.jpg", 800, 600, 0, "여행", "Pictures/여행/"); row(2, "d.jpg", 0, 0, 0, null, "Documents/스캔/"); row(1, "e.jpg", 10, 10, 0, "Download", "Download/")
        }
        override fun getType(uri: Uri) = null
        override fun insert(uri: Uri, values: ContentValues?) = null
        override fun delete(uri: Uri, a: String?, b: Array<String>?) = error("원본을 지우면 안 된다")
        override fun update(uri: Uri, v: ContentValues?, a: String?, b: Array<String>?) = error("원본을 고치면 안 된다")
    }

    @Test fun `사진첩을 새 것부터 읽고 모음을 나눈다`() {
        ShadowContentResolver.registerProviderInternal("media", Media()); val l = runBlocking { DeviceShelf(app).list() }
        assertEquals(listOf(5L, 4L, 3L, 2L, 1L), l.map { it.id }); assertEquals(3000 to 4000, l[0].width to l[0].height); assertEquals(1f, l[3].ratio)
        assertEquals(listOf("카메라", "스크린샷", "여행", "문서", "Download"), l.map { it.album }); assertEquals(listOf("최근", "카메라", "스크린샷", "문서", "여행", "Download"), albums(l)); assertEquals("5-105", l[0].key)
    }

    @Test fun `허용한 만큼만 본다`() {
        val s = DeviceShelf(app); assertEquals(Access.NONE, s.access())
        shadowOf(app).grantPermissions(android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED); assertEquals(Access.SOME, s.access())
        shadowOf(app).grantPermissions(android.Manifest.permission.READ_MEDIA_IMAGES); assertEquals(Access.ALL, s.access())
    }

    @Test fun `자른 그림도 같은 사진으로 안다`() {
        val o = PhotoOrigins(app); o.put("note-images/a", ShelfPhoto(5, Uri.EMPTY, "a", 1, 1, "카메라", "5-105")); o.same("note-images/b", "note-images/a"); o.same("note-images/c", "없음")
        assertEquals("5-105", PhotoOrigins(app).of("note-images/b")); assertNull(o.of("note-images/c"))
    }
}
