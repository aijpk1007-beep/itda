package kr.itda

import android.app.Application
import kotlinx.coroutines.runBlocking
import kr.itda.data.PlaceFind
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PlaceFindTest {
    @Test fun `이름만 보내고 1초에 한 번만 묻는다`() { val sent = ArrayList<Pair<Long, String>>()
        val f = PlaceFind { sent += System.currentTimeMillis() to it; """[{"lat":"35.0477","lon":"128.9652","name":"다대포 해변공원","display_name":"다대포 해변공원, 다대동, 사하구, 부산, 49526, 대한민국"},{"lat":"x","lon":"1","display_name":"나쁜 줄"}]""" }
        val l = runBlocking { f.find("  다대포 해변공원 "); f.find("다대포") }; assertEquals(1, l.size); assertEquals("부산 사하구 다대동", l[0].address); assertEquals(35.0477, l[0].lat, 1e-6)
        assertEquals(2, sent.size); assertTrue(sent[1].first - sent[0].first >= 1000); assertTrue(sent[0].second.startsWith("https://nominatim.openstreetmap.org/search?")); assertTrue(java.net.URLDecoder.decode(sent[0].second, "UTF-8").endsWith("&q=다대포 해변공원"))
        runBlocking { assertTrue(f.find(" ").isEmpty()) }; assertEquals(2, sent.size) }
}
