package kr.itda.inktest

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognition
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModel
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModelIdentifier
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizerOptions
import com.google.mlkit.vision.digitalink.recognition.Ink
import com.google.mlkit.vision.digitalink.recognition.RecognitionContext
import com.google.mlkit.vision.digitalink.recognition.WritingArea
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions

internal class Dot(val x: Float, val y: Float, val t: Long)
/** 읽은 것. [all]의 맨 앞이 가장 그럴듯한 것이고, 실패하면 [error]에 까닭이 있다 */
internal class Heard(val all: List<String>, val ms: Long, val error: String? = null)

internal interface Reader {
    /** 준비가 끝나면 null, 안 되면 까닭을 알려 준다 */
    fun prepare(done: (String?) -> Unit)
    fun read(strokes: List<List<Dot>>, width: Float, height: Float, done: (Heard) -> Unit)
}

/** 획의 순서와 움직임으로 읽는다. 처음 한 번 한국어 자료를 받아야 한다 */
internal class InkReader : Reader {
    private val model = DigitalInkRecognitionModel.builder(DigitalInkRecognitionModelIdentifier.fromLanguageTag("ko")!!).build()
    private val recognizer by lazy { DigitalInkRecognition.getClient(DigitalInkRecognizerOptions.builder(model).setMaxResultCount(5).build()) }
    override fun prepare(done: (String?) -> Unit) {
        val manager = RemoteModelManager.getInstance()
        manager.isModelDownloaded(model).addOnCompleteListener { have ->
            if (have.isSuccessful && have.result == true) done(null)
            else manager.download(model, DownloadConditions.Builder().build()).addOnSuccessListener { done(null) }.addOnFailureListener { done(it.message ?: it.toString()) }
        }
    }
    override fun read(strokes: List<List<Dot>>, width: Float, height: Float, done: (Heard) -> Unit) {
        val ink = Ink.builder().apply { for (s in strokes) addStroke(Ink.Stroke.builder().apply { for (d in s) addPoint(Ink.Point.create(d.x, d.y, d.t)) }.build()) }.build()
        val at = System.nanoTime(); fun ms() = (System.nanoTime() - at) / 1_000_000
        // 쓰는 자리의 높이는 종이 전체가 아니라 한 줄로 알려 준다
        val tall = strokes.flatten().let { l -> l.maxOf { it.y } - l.minOf { it.y } }.coerceIn(height * .1f, height)
        val hint = RecognitionContext.builder().setPreContext("").setWritingArea(WritingArea(width, tall)).build()
        recognizer.recognize(ink, hint).addOnSuccessListener { r -> done(Heard(r.candidates.map { it.text }, ms())) }.addOnFailureListener { done(Heard(emptyList(), ms(), it.message ?: it.toString())) }
    }
}

/** it:da가 스캔한 글을 읽는 것과 같은 방법이다. 쓴 것을 그림으로 만들어 읽는다 */
internal class PhotoReader : Reader {
    private val recognizer by lazy { TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build()) }
    override fun prepare(done: (String?) -> Unit) = done(null)
    override fun read(strokes: List<List<Dot>>, width: Float, height: Float, done: (Heard) -> Unit) {
        val at = System.nanoTime(); fun ms() = (System.nanoTime() - at) / 1_000_000
        recognizer.process(InputImage.fromBitmap(picture(strokes), 0))
            .addOnSuccessListener { r -> done(Heard(listOf(r.textBlocks.flatMap { it.lines }.joinToString(" ") { it.text }).filter { it.isNotBlank() }, ms())) }
            .addOnFailureListener { done(Heard(emptyList(), ms(), it.message ?: it.toString())) }
    }
}

/** 쓴 자리만 흰 바탕에 검은 글씨로 옮긴다. 글씨 높이를 160쯤으로 맞춘다 */
internal fun picture(strokes: List<List<Dot>>): Bitmap {
    val all = strokes.flatten(); val l = all.minOf { it.x }; val t = all.minOf { it.y }; val w = all.maxOf { it.x } - l; val h = all.maxOf { it.y } - t
    val k = minOf(160f / h.coerceAtLeast(1f), 2000f / w.coerceAtLeast(1f), 4f); val pad = 48f
    val out = Bitmap.createBitmap((w * k + pad * 2).toInt().coerceAtLeast(160), (h * k + pad * 2).toInt().coerceAtLeast(160), Bitmap.Config.ARGB_8888)
    val c = Canvas(out); c.drawColor(Color.WHITE); c.translate(pad - l * k, pad - t * k); c.scale(k, k)
    val paint = pen(Color.BLACK, 7f / k); for (s in strokes) c.drawPath(line(s), paint)
    return out
}
internal fun pen(color: Int, width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; strokeWidth = width; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
internal fun line(s: List<Dot>) = Path().apply {
    moveTo(s[0].x, s[0].y); if (s.size == 1) lineTo(s[0].x + .1f, s[0].y)
    for (i in 1 until s.size) quadTo(s[i - 1].x, s[i - 1].y, (s[i - 1].x + s[i].x) / 2, (s[i - 1].y + s[i].y) / 2)
    if (s.size > 1) lineTo(s.last().x, s.last().y)
}
