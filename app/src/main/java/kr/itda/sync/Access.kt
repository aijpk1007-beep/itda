package kr.itda.sync

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import java.security.KeyStore
import java.util.Base64
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** 구글의 허락을 받는 곳. 화면이 필요하면 [permit]이 그 창을 준다. 표는 메모리에만 둔다 */
interface Access : Pass {
    /** 이미 허락했으면 null, 창을 띄워야 하면 그 창 */ fun permit(): PendingIntent?
    /** 창에서 돌아왔다. 허락했으면 true */ fun back(result: Intent?): Boolean
    fun forget()
}

/** 앱이 만든 파일만 보는 드라이브 앱 전용 폴더 하나만 허락받는다. 모두 뒤에서 부른다 */
class GoogleAccess(context: Context) : Access {
    private val client by lazy { Identity.getAuthorizationClient(context) }
    private val ask = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope("https://www.googleapis.com/auth/drive.appdata"))).build()
    @Volatile private var kept: Pair<String, Long>? = null
    private fun <T> wait(t: Task<T>): T = try { Tasks.await(t, 40, TimeUnit.SECONDS) } catch (e: TimeoutException) { throw Refused.Later(0) } catch (e: ExecutionException) {
        throw when ((e.cause as? ApiException)?.statusCode) { CommonStatusCodes.DEVELOPER_ERROR -> Refused.Setup(); CommonStatusCodes.NETWORK_ERROR, CommonStatusCodes.TIMEOUT, CommonStatusCodes.INTERRUPTED -> Refused.Later(0); CommonStatusCodes.SIGN_IN_REQUIRED, CommonStatusCodes.INVALID_ACCOUNT, CommonStatusCodes.CANCELED -> Refused.Login(); else -> Refused.Later(1) } }
    private fun keep(t: String?) = t?.also { kept = it to android.os.SystemClock.elapsedRealtime() }
    override fun permit(): PendingIntent? { val r = wait(client.authorize(ask)); if (r.hasResolution()) return r.pendingIntent; keep(r.accessToken); return null }
    override fun back(result: Intent?): Boolean = try { keep(client.getAuthorizationResultFromIntent(result).accessToken) != null } catch (e: ApiException) { if (e.statusCode == CommonStatusCodes.DEVELOPER_ERROR) throw Refused.Setup(); false }
    override fun token(fresh: Boolean): String {
        val old = kept; if (!fresh && old != null && android.os.SystemClock.elapsedRealtime() - old.second < 45 * 60_000) return old.first
        if (fresh && old != null) runCatching { wait(client.clearToken(ClearTokenRequest.builder().setToken(old.first).build())) }
        kept = null; val r = wait(client.authorize(ask)); return keep(r.accessToken.takeIf { !r.hasResolution() }) ?: throw Refused.Login()
    }
    override fun forget() { kept = null }
}

/** 보관함의 열쇠를 이 기기에 둘 때 한 번 더 잠근다 */
interface Locker { fun lock(key: ByteArray): String; /** 풀 수 없으면 null이고, 그때는 비밀번호를 다시 묻는다 */ fun unlock(text: String): ByteArray? }

/** 안드로이드의 열쇠 보관소. 열쇠는 이 기기 밖으로 나오지 않는다 */
class DeviceLocker : Locker {
    private fun key(): SecretKey { val s = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }; (s.getKey(NAME, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(KeyGenParameterSpec.Builder(NAME, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build()) }.generateKey() }
    override fun lock(key: ByteArray): String { val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }; val b = Base64.getEncoder(); return b.encodeToString(c.iv) + "." + b.encodeToString(c.doFinal(key)) }
    override fun unlock(text: String): ByteArray? = try { val (iv, body) = text.split('.').map { Base64.getDecoder().decode(it) }; Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv)) }.doFinal(body) } catch (_: Exception) { null }
    private companion object { const val NAME = "itda-sync" }
}
