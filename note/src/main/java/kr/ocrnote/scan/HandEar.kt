package kr.ocrnote.scan

import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognition
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModel
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModelIdentifier
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizerOptions
import com.google.mlkit.vision.digitalink.recognition.Ink
import com.google.mlkit.vision.digitalink.recognition.RecognitionContext
import com.google.mlkit.vision.digitalink.recognition.WritingArea
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kr.ocrnote.core.note.InkPoint

/** 손글씨를 읽는 것. 읽기는 기기 안에서만 하고, 인터넷은 [fetch]로 한국어 자료를 받을 때만 쓴다 */
interface HandEar {
    suspend fun have(): Boolean
    suspend fun fetch()
    /** 한 줄을 쓴 차례대로 읽는다. 그럴듯한 것부터 다섯까지 준다 */
    suspend fun read(ink: List<List<InkPoint>>, width: Float, height: Float): List<String>
}

internal class MlKitEar : HandEar {
    private val model by lazy { DigitalInkRecognitionModel.builder(DigitalInkRecognitionModelIdentifier.fromLanguageTag("ko")!!).build() }
    private val recognizer by lazy { DigitalInkRecognition.getClient(DigitalInkRecognizerOptions.builder(model).setMaxResultCount(5).build()) }
    override suspend fun have() = RemoteModelManager.getInstance().isModelDownloaded(model).result()
    override suspend fun fetch() { RemoteModelManager.getInstance().download(model, DownloadConditions.Builder().build()).result() }
    override suspend fun read(ink: List<List<InkPoint>>, width: Float, height: Float): List<String> {
        val whole = Ink.builder(); var at = 0L
        for (s in ink) {
            val line = Ink.Stroke.builder()
            // 예전 획에는 시각이 없을 수 있다. 그때는 고르게 그은 것으로 본다
            val timed = s.any { it.dt > 0 }
            for (p in s) { at += if (timed) p.dt.coerceIn(0, 1000).toLong() else 8; line.addPoint(Ink.Point.create(p.x, p.y, at)) }
            whole.addStroke(line.build()); at += 150
        }
        val hint = RecognitionContext.builder().setPreContext("").setWritingArea(WritingArea(width.coerceAtLeast(1f), height.coerceAtLeast(1f))).build()
        return recognizer.recognize(whole.build(), hint).result().candidates.map { it.text }
    }
}

private suspend fun <T> Task<T>.result(): T = suspendCancellableCoroutine { c ->
    addOnSuccessListener { if (c.isActive) c.resume(it) }.addOnFailureListener { if (c.isActive) c.resumeWithException(it) }.addOnCanceledListener { c.cancel() }
}
