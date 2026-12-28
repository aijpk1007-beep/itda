package kr.itda.sync

import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONObject

/** 올려 둔 것의 종류: 바뀐 줄, 파일, 열쇠 */
enum class Kind(val mark: String) { ROWS("r"), FILE("f"), HEAD("v") }
/** 올려 둔 파일 하나. [made]는 올린 때다 */
class Blob(val id: String, val name: String, val size: Long, val made: Long)
class Owner(val mail: String, val used: Long, val limit: Long?)

/** 자료를 두는 곳. 이미 올린 것은 고치지 않고 새로 올리거나 지우기만 한다 */
interface Cloud {
    fun list(kind: Kind): List<Blob>
    fun get(blob: Blob, to: File)
    fun put(kind: Kind, name: String, from: File): Blob
    fun remove(blob: Blob)
    fun owner(): Owner?
}

/** 드라이브가 거절한 까닭 */
sealed class Refused(why: String) : IOException(why) {
    /** 다시 허락을 받아야 한다 */ class Login : Refused("login")
    /** 저장 공간이 가득 찼다 */ class Full : Refused("full")
    /** 앱이 구글에 등록되지 않았거나 드라이브 기능이 꺼져 있다 */ class Setup : Refused("setup")
    /** 다른 기기가 먼저 지웠다 */ class Gone : Refused("gone")
    /** 잠깐 뒤에 다시 하면 된다 */ class Later(code: Int) : Refused("later $code")
}

/** 드라이브를 쓸 표를 받는 곳. [fresh]면 앞서 받은 것은 못 쓴다 */
fun interface Pass { fun token(fresh: Boolean): String }

/** 구글 드라이브의 앱 전용 폴더. 다른 파일은 보지도 만지지도 못한다. 자료의 내용이나 이름을 기록에 남기지 않는다 */
class Drive(private val pass: Pass, private val api: String = "https://www.googleapis.com") : Cloud {
    private fun <T> call(method: String, url: String, headers: Map<String, String> = emptyMap(), size: Long = -1, body: ((OutputStream) -> Unit)? = null, read: (HttpURLConnection) -> T): T {
        var fresh = false
        while (true) {
            val c = (URL(url).openConnection() as HttpURLConnection).apply { requestMethod = method; connectTimeout = 15_000; readTimeout = 60_000; instanceFollowRedirects = true; useCaches = false; setRequestProperty("Authorization", "Bearer " + pass.token(fresh)); headers.forEach(::setRequestProperty) }
            try {
                if (body != null) { c.doOutput = true; c.setFixedLengthStreamingMode(size); try { c.outputStream.use(body) } catch (e: IOException) { if (runCatching { c.responseCode }.getOrDefault(-1) !in 400..599) throw e } }
                val code = c.responseCode
                if (code in 200..299) return read(c)
                val why = c.errorStream?.use { String(it.readBytes().let { b -> if (b.size > 20_000) b.copyOf(20_000) else b }) }.orEmpty()
                if (code == 401) { if (fresh) throw Refused.Login(); fresh = true; continue }
                throw when {
                    code == 404 -> Refused.Gone()
                    "storageQuotaExceeded" in why -> Refused.Full()
                    "accessNotConfigured" in why || "SERVICE_DISABLED" in why -> Refused.Setup()
                    "insufficientPermissions" in why || "ACCESS_TOKEN_SCOPE_INSUFFICIENT" in why || "insufficientFilePermissions" in why -> Refused.Login()
                    else -> Refused.Later(code)
                }
            } finally { c.disconnect() }
        }
    }
    private fun HttpURLConnection.json() = JSONObject(inputStream.use { String(it.readBytes()) })
    private fun blob(o: JSONObject) = Blob(o.getString("id"), o.getString("name"), o.optString("size", "0").toLongOrNull() ?: 0, runCatching { java.time.Instant.parse(o.getString("createdTime")).toEpochMilli() }.getOrDefault(0))
    private fun String.url() = URLEncoder.encode(this, "UTF-8")

    override fun list(kind: Kind): List<Blob> {
        val out = ArrayList<Blob>(); var next = ""
        do {
            val q = "appProperties has { key='k' and value='${kind.mark}' } and trashed = false"
            val o = call("GET", "$api/drive/v3/files?spaces=appDataFolder&pageSize=1000&q=${q.url()}&fields=${"nextPageToken,files(id,name,size,createdTime)".url()}" + if (next.isEmpty()) "" else "&pageToken=${next.url()}") { it.json() }
            val l = o.optJSONArray("files"); if (l != null) for (i in 0 until l.length()) out += blob(l.getJSONObject(i))
            next = o.optString("nextPageToken")
        } while (next.isNotEmpty())
        return out.sortedWith(compareBy({ it.made }, { it.id }))
    }

    override fun get(blob: Blob, to: File) = call("GET", "$api/drive/v3/files/${blob.id.url()}?alt=media") { c -> c.inputStream.use { i -> to.outputStream().use { i.copyTo(it) } }; Unit }

    override fun put(kind: Kind, name: String, from: File): Blob {
        val about = JSONObject().put("name", name).put("mimeType", "application/octet-stream").put("parents", org.json.JSONArray().put("appDataFolder")).put("appProperties", JSONObject().put("k", kind.mark)).toString().toByteArray()
        val fields = "fields=${"id,name,size,createdTime".url()}"
        // 이름과 내용을 따로 보낸다. 큰 파일은 끊기면 이어서 보낸다
        val to = call("POST", "$api/upload/drive/v3/files?uploadType=resumable&$fields", mapOf("Content-Type" to "application/json; charset=UTF-8", "X-Upload-Content-Type" to "application/octet-stream", "X-Upload-Content-Length" to "${from.length()}"), about.size.toLong(), { it.write(about) }) { it.getHeaderField("Location") } ?: throw Refused.Later(0)
        require(to.startsWith("$api/")) { "다른 곳으로 보내지 않는다" }
        val all = from.length(); var at = 0L
        while (true) {
            val size = if (all <= CHUNK) all else minOf(CHUNK, all - at);
            val done = send(to, from, at, size, all); if (done.first != null) return done.first!!
            at = done.second
        }
    }
    /** 한 조각을 보낸다. 다 갔으면 파일을, 남았으면 어디까지 갔는지 돌려준다 */
    private fun send(to: String, from: File, at: Long, size: Long, all: Long, fresh: Boolean = false): Pair<Blob?, Long> {
        val c = (URL(to).openConnection() as HttpURLConnection).apply { requestMethod = "PUT"; connectTimeout = 15_000; readTimeout = 120_000; doOutput = true; instanceFollowRedirects = false; useCaches = false; setFixedLengthStreamingMode(size)
            setRequestProperty("Authorization", "Bearer " + pass.token(fresh)); setRequestProperty("Content-Range", if (all == 0L) "bytes */0" else "bytes $at-${at + size - 1}/$all") }
        try {
            // 서버가 다 받기 전에 거절하면 끊긴다. 그때도 까닭을 읽는다
            try { c.outputStream.use { o -> RandomAccessFile(from, "r").use { f -> f.seek(at); val b = ByteArray(64 * 1024); var left = size; while (left > 0) { val n = f.read(b, 0, minOf(b.size.toLong(), left).toInt()); if (n < 0) break; o.write(b, 0, n); left -= n } } } } catch (e: IOException) { if (runCatching { c.responseCode }.getOrDefault(-1) !in 400..599) throw e }
            return when (val code = c.responseCode) {
                401 -> if (fresh) throw Refused.Login() else send(to, from, at, size, all, true)
                in 200..299 -> blob(c.json()) to all
                308 -> null to (c.getHeaderField("Range")?.substringAfter('-')?.toLongOrNull()?.plus(1) ?: 0L).also { if (it <= at) throw Refused.Later(308) }
                else -> { val why = c.errorStream?.use { String(it.readBytes()) }.orEmpty(); throw if ("storageQuotaExceeded" in why) Refused.Full() else Refused.Later(code) }
            }
        } finally { c.disconnect() }
    }

    override fun remove(blob: Blob) { try { call("DELETE", "$api/drive/v3/files/${blob.id.url()}") { } } catch (_: Refused.Gone) { } }
    override fun owner(): Owner = call("GET", "$api/drive/v3/about?fields=${"user(emailAddress),storageQuota(limit,usage)".url()}") { it.json() }.let { o -> val q = o.optJSONObject("storageQuota"); Owner(o.optJSONObject("user")?.optString("emailAddress").orEmpty(), q?.optString("usage")?.toLongOrNull() ?: 0, q?.optString("limit")?.toLongOrNull()) }

    private companion object { const val CHUNK = 8L * 1024 * 1024 }
}
