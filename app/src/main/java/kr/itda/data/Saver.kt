package kr.itda.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 화면에 먼저 보인 것을 순서대로 저장한다. 화면과 같은 스레드에서만 부른다.
 * 저장하는 동안 다른 곳(위젯, 알림)에서 바뀐 것은 저장이 끝난 뒤 [reload]로 다시 읽는다.
 * 저장하지 못한 것은 버리지 않고 들고 있다가 다음 저장이나 [retry] 때 먼저 저장한다.
 */
class Saver<T>(private val scope: CoroutineScope, private val pauses: List<Long> = listOf(150, 600), private val failed: () -> Unit, private val reload: suspend () -> (() -> Unit), private val write: suspend (T) -> Unit) {
    private val order = Mutex()
    private val left = ArrayDeque<T>()
    private var running = 0
    private var missed = false
    /** 아직 저장하지 못한 것이 있는지. 이때는 저장된 것으로 화면을 덮지 않는다 */
    val busy get() = running > 0 || left.isNotEmpty()

    fun save(x: T) { left += x; run() }
    fun retry() { if (left.isNotEmpty()) run() }
    /** 저장된 것이 바뀌었다는 소식. 저장하는 중이면 끝나고 다시 읽는다 */
    fun seen(show: () -> Unit) { if (busy) missed = true else show() }

    private fun run() {
        running++
        scope.launch {
            var ok = true
            try { withContext(NonCancellable) { order.withLock { while (ok && left.isNotEmpty()) { ok = tried(left.first()); if (ok) left.removeFirst() } } } }
            finally { running-- }
            if (!ok) failed()
            while (missed && !busy) { missed = false; val show = reload(); if (busy) missed = true else show() }
        }
    }
    private suspend fun tried(x: T): Boolean {
        for (i in 0..pauses.size) {
            try { write(x); return true } catch (e: CancellationException) { throw e } catch (_: Exception) { if (i < pauses.size) delay(pauses[i]) }
        }
        return false
    }
}
