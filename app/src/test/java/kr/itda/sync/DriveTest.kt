package kr.itda.sync

import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import kotlin.concurrent.thread
import java.util.Random
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 한 번 묻고 한 번 답하는 작은 서버 */
private class Asked(val method: String, val uri: URI, val heads: Map<String, String>, val body: ByteArray, private val out: java.io.OutputStream) { private val more = StringBuilder()
    fun reply(k: String, v: String) { more.append("$k: $v\r\n") }
    fun answer(code: Int, b: ByteArray) { out.write("HTTP/1.1 $code x\r\nContent-Length: ${b.size}\r\nConnection: close\r\n$more\r\n".toByteArray()); out.write(b); out.flush() } }
private class Server(private val serve: (Asked) -> Unit) { private val at = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1")); val port get() = at.localPort
    init { thread(isDaemon = true) { while (true) { val s = try { at.accept() } catch (_: java.io.IOException) { break }; thread(isDaemon = true) { s.use(::one) } } } }
    private fun one(s: Socket) { val i = s.getInputStream().buffered(); fun line(): String { val b = java.io.ByteArrayOutputStream(); while (true) { val c = i.read(); if (c < 0 || c == 10) break; if (c != 13) b.write(c) }; return b.toString("ISO-8859-1") }
        val (m, u) = line().split(' ').also { if (it.size < 2) return }; val h = generateSequence { line().ifEmpty { null } }.associate { it.substringBefore(':').lowercase() to it.substringAfter(':').trim() }; val b = ByteArray(h["content-length"]?.toInt() ?: 0); var n = 0; while (n < b.size) { val r = i.read(b, n, b.size - n); if (r < 0) break; n += r }
        serve(Asked(m, URI(u), h, b, s.getOutputStream())) }
    fun stop() = at.close() }

/** 드라이브의 답을 흉내 낸 서버와 이야기한다 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class DriveTest {
    private val files = LinkedHashMap<String, Pair<JSONObject, ByteArray>>(); private val calls = ArrayList<String>(); private var refuse: Pair<Int, String>? = null; private var stale = false; private var part = java.io.ByteArrayOutputStream(); private var about = JSONObject()
    private val server = Server { serve(it) }
    private val drive = Drive({ fresh -> if (fresh) "new" else "old" }, "http://127.0.0.1:${server.port}")
    @After fun stop() = server.stop()
    private fun Asked.say(code: Int, body: ByteArray = ByteArray(0)) = answer(code, body)
    private fun serve(x: Asked) { val body = x.body; val path = x.uri.path; val q = x.uri.query.orEmpty(); synchronized(calls) { calls += "${x.method} $path" }
        if (stale && x.heads["authorization"] == "Bearer old") return x.say(401, "{}".toByteArray())
        refuse?.let { return x.say(it.first, "{\"error\":{\"errors\":[{\"reason\":\"${it.second}\"}]}}".toByteArray()) }
        fun add(m: JSONObject, b: ByteArray): ByteArray { val id = "id${files.size}"; val o = JSONObject().put("id", id).put("name", m.getString("name")).put("size", "${b.size}").put("createdTime", "2026-12-28T00:00:${"%02d".format(files.size)}.000Z").put("k", m.getJSONObject("appProperties").getString("k")); assertEquals("appDataFolder", m.getJSONArray("parents").getString(0)); files[id] = o to b; return o.toString().toByteArray() }
        when {
            path.startsWith("/upload") && x.method == "POST" && "resumable" in q -> { about = JSONObject(String(body)); part.reset(); x.reply("Location", "http://127.0.0.1:${server.port}/upload/go?id=1"); x.say(200) }
            path.startsWith("/upload") && x.method == "POST" -> { val raw = String(body, Charsets.ISO_8859_1); val b = raw.substringBefore("\r\n"); val p = raw.split(b); val m = p[1].substringAfter("\r\n\r\n").trim(); val d = p[2].substringAfter("\r\n\r\n").removeSuffix("\r\n"); x.say(200, add(JSONObject(String(m.toByteArray(Charsets.ISO_8859_1))), d.toByteArray(Charsets.ISO_8859_1))) }
            path.startsWith("/upload") -> { part.write(body); val total = x.heads.getValue("content-range").substringAfter('/').toInt(); if (part.size() < total) { x.reply("Range", "bytes=0-${part.size() - 1}"); x.say(308) } else x.say(200, add(about, part.toByteArray())) }
            path == "/drive/v3/files" -> { assertTrue("spaces=appDataFolder" in q); val k = q.substringAfter("value='").substringBefore("'"); val l = files.values.map { it.first }.filter { it.getString("k") == k }; val from = if ("pageToken=2" in q) 2 else 0
                x.say(200, JSONObject().put("files", JSONArray(l.drop(from).take(2))).apply { if (l.size > from + 2) put("nextPageToken", "2") }.toString().toByteArray()) }
            path == "/drive/v3/about" -> x.say(200, "{\"user\":{\"emailAddress\":\"sample@example.com\"},\"storageQuota\":{\"usage\":\"5\",\"limit\":\"9\"}}".toByteArray())
            else -> { val id = path.substringAfterLast('/'); val f = files[id] ?: return x.say(404, "{}".toByteArray()); if (x.method == "DELETE") { files.remove(id); x.say(204) } else x.say(200, f.second) }
        } }
    private fun file(n: Int) = File.createTempFile("itda", "part").apply { writeBytes(ByteArray(n).also(Random(1)::nextBytes)); deleteOnExit() }

    @Test fun `올리고 찾고 받고 지운다`() { val f = file(70_000); val b = drive.put(Kind.ROWS, "r-1", f); drive.put(Kind.FILE, "f-1", file(10)); drive.put(Kind.ROWS, "r-2", file(20)); drive.put(Kind.ROWS, "r-3", file(30))
        assertEquals(listOf("r-1", "r-2", "r-3"), drive.list(Kind.ROWS).map { it.name }); val to = file(0); drive.get(b, to); assertArrayEquals(f.readBytes(), to.readBytes()); drive.remove(b); assertEquals(2, drive.list(Kind.ROWS).size); assertEquals("sample@example.com", drive.owner()!!.mail)
        drive.remove(b) }
    @Test fun `큰 파일은 나눠 올린다`() { val f = file(19 * 1024 * 1024); val b = drive.put(Kind.FILE, "f-big", f); assertTrue(calls.count { it.startsWith("PUT") } >= 3); assertArrayEquals(f.readBytes(), files[b.id]!!.second) }
    @Test fun `허락이 오래됐으면 새로 받아 다시 한다`() { stale = true; drive.put(Kind.ROWS, "r-1", file(10)); assertEquals(1, drive.list(Kind.ROWS).size) }
    @Test fun `거절한 까닭을 나눈다`() {
        fun why(code: Int, s: String): Refused { refuse = code to s; try { drive.list(Kind.ROWS) } catch (e: Refused) { return e }; error("거절해야 한다") }
        assertTrue(why(403, "storageQuotaExceeded") is Refused.Full); assertTrue(why(403, "accessNotConfigured") is Refused.Setup); assertTrue(why(403, "insufficientPermissions") is Refused.Login); assertTrue(why(429, "rateLimitExceeded") is Refused.Later); assertTrue(why(500, "x") is Refused.Later); assertTrue(why(401, "x") is Refused.Login) }
}
