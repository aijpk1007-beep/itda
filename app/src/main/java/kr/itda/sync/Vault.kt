package kr.itda.sync

import java.io.DataInputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.Normalizer
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import org.json.JSONObject

/** 비밀번호가 다르거나 파일이 바뀌었다 */
class Locked(why: String) : GeneralSecurityException(why)

/**
 * 드라이브에 올리는 것을 잠그고 여는 열쇠. 자료는 무작위 열쇠로 잠그고, 그 열쇠를 비밀번호로 한 번 더 잠가 [Head]에 둔다.
 * 비밀번호는 어디에도 남기지 않는다. 잊으면 올려 둔 것을 열 수 없다. 기기 안의 자료는 그대로다.
 */
class Vault(val id: String, private val key: ByteArray) {
    init { require(key.size == 32) }
    /** 기기에 넣어 둘 때만 쓴다. 휴대폰의 열쇠 보관함으로 한 번 더 잠근다 */
    internal fun raw() = key.copyOf()

    /** 이름에서 노트 제목이나 파일 이름이 드러나지 않게 한다. 같은 것은 늘 같은 이름이다 */
    fun name(of: String): String = Base64.getUrlEncoder().withoutPadding().encodeToString(hmac(key, "name:$of".toByteArray()).copyOf(18))

    /** [name]으로 올릴 파일을 잠근다. [head]는 앞부분만 받아도 읽을 수 있다 */
    fun seal(name: String, head: ByteArray, body: InputStream, out: OutputStream) {
        require(head.size <= FRAME)
        val salt = ByteArray(16).also(random::nextBytes); out.write(MAGIC); out.write(salt)
        val k = SecretKeySpec(hmac(key, "file:".toByteArray() + salt), "AES"); val aad = "$id/$name".toByteArray(); var at = 0
        fun put(b: ByteArray, n: Int, last: Boolean) { val c = cipher(Cipher.ENCRYPT_MODE, k, at++, last, aad).doFinal(b, 0, n); out.write(byteArrayOf((c.size ushr 24).toByte(), (c.size ushr 16).toByte(), (c.size ushr 8).toByte(), c.size.toByte())); out.write(c) }
        put(head, head.size, false)
        var now = ByteArray(FRAME); var next = ByteArray(FRAME); var n = body.fill(now)
        // 끝 조각에는 끝이라고 적는다. 뒤가 잘린 파일은 열리지 않는다
        while (true) { val m = if (n < FRAME) 0 else body.fill(next); if (m == 0) { put(now, n, true); return }; put(now, n, false); val t = now; now = next; next = t; n = m }
    }

    /** 머리말만 연다. [from]은 파일의 앞부분이면 된다 */
    fun head(name: String, from: InputStream): ByteArray = Opened(name, from).one(false)

    /** 잠근 파일을 풀어 [out]에 쓰고 머리말을 돌려준다. 하나라도 어긋나면 [Locked]다. 다 끝나기 전의 [out]은 믿지 않는다 */
    fun open(name: String, from: InputStream, out: OutputStream): ByteArray {
        val o = Opened(name, from); val head = o.one(false)
        while (true) { val last = o.next(out); if (last) return head }
    }

    private inner class Opened(name: String, from: InputStream) {
        private val data = DataInputStream(from.buffered()); private val aad = "$id/$name".toByteArray(); private var at = 0; private val k: SecretKeySpec
        init { val b = ByteArray(20); read(b); if (!b.copyOf(4).contentEquals(MAGIC)) throw Locked("it:da 파일이 아니다"); k = SecretKeySpec(hmac(key, "file:".toByteArray() + b.copyOfRange(4, 20)), "AES") }
        private fun read(b: ByteArray) = try { data.readFully(b) } catch (e: EOFException) { throw Locked("파일이 잘렸다") }
        private fun frame(): ByteArray { val l = ByteArray(4); read(l); val n = l.fold(0) { a, b -> a shl 8 or (b.toInt() and 255) }; if (n !in 16..FRAME + 16) throw Locked("파일이 상했다"); return ByteArray(n).also(::read) }
        fun one(last: Boolean): ByteArray = try { cipher(Cipher.DECRYPT_MODE, k, at, last, aad).doFinal(frame()).also { at++ } } catch (e: Locked) { throw e } catch (e: GeneralSecurityException) { throw Locked("열쇠가 맞지 않다") }
        fun next(out: OutputStream): Boolean {
            val c = frame(); data.mark(1); val last = data.read() < 0; if (!last) data.reset()
            out.write(try { cipher(Cipher.DECRYPT_MODE, k, at++, last, aad).doFinal(c) } catch (e: GeneralSecurityException) { throw Locked("열쇠가 맞지 않다") }); return last
        }
    }

    /** 드라이브에 두는 열쇠 파일. 비밀번호 없이는 쓸모가 없다 */
    data class Head(val id: String, val salt: ByteArray, val rounds: Int, val key: ByteArray) {
        fun json() = JSONObject().put("v", 1).put("id", id).put("salt", salt.b64()).put("rounds", rounds).put("key", key.b64()).toString()
        companion object { fun of(text: String): Head { val o = JSONObject(text); if (o.getInt("v") > 1) throw Newer(); return Head(o.getString("id"), o.getString("salt").un(), o.getInt("rounds"), o.getString("key").un()) } }
    }
    /** 새 앱이 만든 것이다. 앱을 먼저 업데이트해야 한다 */
    class Newer : Exception()

    companion object {
        private val MAGIC = "ITD1".toByteArray()
        internal const val FRAME = 64 * 1024
        const val ROUNDS = 600_000
        const val LEAST = 8
        private val random = SecureRandom()

        fun make(password: String, rounds: Int = ROUNDS): Pair<Vault, Head> {
            val v = Vault(ByteArray(12).also(random::nextBytes).let { Base64.getUrlEncoder().withoutPadding().encodeToString(it) }, ByteArray(32).also(random::nextBytes))
            return v to v.under(password, rounds)
        }
        /** 비밀번호가 다르면 [Locked]다 */
        fun open(head: Head, password: String): Vault {
            // 누가 바꿔 놓은 파일이 앱을 끝없이 붙잡거나 약하게 만들지 못하게 한다
            if (head.rounds !in 1..5_000_000 || head.key.size != 60) throw Locked("열쇠 파일이 상했다")
            val k = stretch(password, head.salt, head.rounds)
            return Vault(head.id, try { Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, head.key, 0, 12)); updateAAD(head.id.toByteArray()) }.doFinal(head.key, 12, 48) } catch (e: GeneralSecurityException) { throw Locked("비밀번호가 다르다") })
        }
        private fun stretch(password: String, salt: ByteArray, rounds: Int): SecretKeySpec {
            // 한글을 풀어 적는 자판에서도 같은 비밀번호가 되게 한다
            val spec = PBEKeySpec(Normalizer.normalize(password, Normalizer.Form.NFC).toCharArray(), salt, rounds, 256)
            try { return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES") } finally { spec.clearPassword() }
        }
        private fun Vault.under(password: String, rounds: Int): Head {
            val salt = ByteArray(16).also(random::nextBytes); val iv = ByteArray(12).also(random::nextBytes)
            return Head(id, salt, rounds, iv + Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, stretch(password, salt, rounds), GCMParameterSpec(128, iv)); updateAAD(id.toByteArray()) }.doFinal(raw()))
        }
        /** 자료를 다시 올리지 않고 비밀번호만 바꾼다 */
        fun again(vault: Vault, password: String, rounds: Int = ROUNDS) = vault.under(password, rounds)

        // 파일마다 열쇠가 다르므로 차례만으로 겹치지 않는다
        private fun cipher(mode: Int, k: SecretKeySpec, at: Int, last: Boolean, aad: ByteArray) = Cipher.getInstance("AES/GCM/NoPadding").apply {
            val iv = ByteArray(12); for (i in 0..3) iv[7 + i] = (at ushr (24 - i * 8)).toByte(); iv[11] = if (last) 1 else 0
            init(mode, k, GCMParameterSpec(128, iv)); updateAAD(aad) }
        private fun hmac(key: ByteArray, of: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }.doFinal(of)
        private fun InputStream.fill(b: ByteArray): Int { var n = 0; while (n < b.size) { val r = read(b, n, b.size - n); if (r < 0) break; n += r }; return n }
        private fun ByteArray.b64(): String = Base64.getEncoder().encodeToString(this)
        private fun String.un(): ByteArray = Base64.getDecoder().decode(this)
    }
}
internal fun ByteArray.sha(): String = MessageDigest.getInstance("SHA-256").digest(this).joinToString("") { "%02x".format(it) }
