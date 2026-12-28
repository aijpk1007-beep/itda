package kr.itda.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kr.itda.sync.Halt
import kr.itda.sync.Overlap
import kr.itda.sync.Step
import kr.itda.sync.Sync
import kr.itda.sync.Vault
import kr.itda.ui.Glyph
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Wide
import kr.itda.ui.home.Help
import kr.itda.ui.home.Next
import kr.itda.ui.home.Sub
import kr.itda.ui.home.Title
import kr.itda.ui.tap

val LocalSync = staticCompositionLocalOf<Sync?> { null }
private enum class Look { MAIN, CLASH, PASS, WIPE }

/** 다른 기기와 맞추기. 켜기, 비밀번호, 지금 어떤지, 겹친 것, 끄기 */
@Composable
fun ColumnScope.SyncSheet(s: CalState) {
    val y = LocalSync.current ?: return; val p = LocalPalette.current
    val ask = rememberLauncherForActivityResult(StartIntentSenderForResult()) { r -> y.back(r.data) }
    fun go(f: ((android.app.PendingIntent) -> Unit) -> Unit) = f { ask.launch(IntentSenderRequest.Builder(it.intentSender).build()) }
    var look by remember { mutableStateOf(Look.MAIN) }
    @Composable fun Trouble() { y.trouble?.let { T(it, 14.sp, Modifier.padding(vertical = 6.dp), p.cal, FontWeight.Bold) } }
    when (y.step) {
        Step.OFF, Step.LOOK -> {
            Title("동기화")
            Help("휴대폰과 태블릿의 일정, 할 일, 메모, 노트, 문서, 이음을 똑같이 맞춰요.")
            Help("이 기기에서 비밀번호로 잠근 뒤 내 구글 드라이브에만 올려요. 구글도 다른 사람도 내용을 볼 수 없어요. 켜기 전에는 아무것도 나가지 않아요.")
            Trouble()
            Wide(if (y.step == Step.LOOK) "드라이브를 보는 중" else "내 구글 드라이브로 켜기", Glyph.TIE, true, solid = y.step == Step.OFF) { if (y.step == Step.OFF) go(y::connect) }
        }
        Step.NEW -> { Title("동기화 비밀번호 정하기"); NewWord(y, "켜기") { y.make(it) }; Trouble(); if (y.doing.isEmpty()) Next("그만두기", Glyph.CLOSE) { y.cancel() } }
        Step.ENTER -> { var word by remember { mutableStateOf("") }
            Title("동기화 비밀번호 넣기"); Help("다른 기기에서 정한 비밀번호를 넣으면 그 기기와 자료를 합쳐요. 이 기기의 자료는 지워지지 않아요.")
            Word(word, "비밀번호") { word = it }; Trouble()
            Wide(y.doing.ifEmpty { "켜기" }, Glyph.OK, y.doing.isEmpty(), solid = word.isNotEmpty() && y.doing.isEmpty()) { if (word.isNotEmpty() && y.doing.isEmpty()) y.enter(word) }
            if (y.doing.isEmpty()) Next("그만두기", Glyph.CLOSE) { y.cancel() } }
        Step.ON -> when (look) {
            Look.MAIN -> {
                Title("동기화")
                val halt = y.halt
                Column(Modifier.fillMaxWidth().padding(bottom = 6.dp), Arrangement.spacedBy(3.dp)) {
                    T(if (halt != null) halt.say else y.doing.ifEmpty { if (y.last == 0L) "곧 맞춰요" else "모두 맞췄어요" }, 16.sp, color = if (halt?.fix == true) p.cal else p.ink, weight = FontWeight.Bold)
                    T(listOfNotNull(y.mail.ifEmpty { null }, if (y.last > 0) "마지막 ${ago(y.last)}" else null).joinToString(", "), 13.sp, color = p.mut)
                    if (y.waiting > 0) T("사진과 문서 ${y.waiting}개는 와이파이에서 오가요", 13.sp, color = p.mut)
                }
                Wide(when (halt) { Halt.LOGIN, Halt.SETUP -> "다시 허락하기"; Halt.KEY -> "비밀번호 넣기"; Halt.WIPED -> "다시 켜기"; Halt.NEWER, Halt.FULL -> "다시 해 보기"; else -> "지금 맞추기" }, Glyph.LOOP, true, solid = halt?.fix == true) { if (halt?.fix == true) go(y::retry) else y.soon() }
                Flip("사진과 문서는 와이파이에서만", y.onlyWifi, "일정과 필기는 늘 바로 맞춰요") { y.onlyWifi = it }
                if (y.clashes > 0) Next("두 기기에서 함께 고친 것 ${y.clashes}개") { look = Look.CLASH }
                Next("비밀번호 바꾸기") { y.trouble = null; look = Look.PASS }
                Next("끄기", Glyph.CLOSE) { y.stop() }
                Next("드라이브의 자료 지우기", Glyph.TRASH) { y.trouble = null; look = Look.WIPE }
                Help("앱을 열어 두면 몇 초에서 30초 사이에 맞춰져요. 닫혀 있던 기기는 열 때 맞춰요. 펜 설정, 화면 밝기, 글자 크기는 기기마다 따로 둬요.")
            }
            Look.CLASH -> { Title("함께 고친 것"); Clashes(y) { look = Look.MAIN } }
            Look.PASS -> { Title("비밀번호 바꾸기"); NewWord(y, "바꾸기") { w -> y.change(w) { look = Look.MAIN } }; Trouble(); if (y.doing.isEmpty()) Next("돌아가기", Glyph.LEFT) { look = Look.MAIN } }
            Look.WIPE -> { Title("드라이브의 자료를 지울까요?"); Help("드라이브에 올려 둔 동기화 자료를 모두 지우고 동기화를 꺼요. 이 기기와 다른 기기에 있는 자료는 그대로 남아요."); Trouble()
                if (y.doing.isNotEmpty()) Help(y.doing) else { Next("그대로 두기", Glyph.LEFT) { look = Look.MAIN }; Next("드라이브에서 지우기", Glyph.TRASH) { y.wipe() } } }
        }
    }
}

private fun ago(at: Long): String { val z = ZoneId.systemDefault(); val t = Instant.ofEpochMilli(at).atZone(z); return if (System.currentTimeMillis() - at < 60_000) "방금" else DateTimeFormatter.ofPattern(if (t.toLocalDate() == java.time.LocalDate.now(z)) "H:mm" else "M월 d일 H:mm").format(t) }

@Composable
private fun NewWord(y: Sync, go: String, done: (String) -> Unit) { val p = LocalPalette.current
    var a by remember { mutableStateOf("") }; var b by remember { mutableStateOf("") }; val ok = a.length >= Vault.LEAST && a == b
    Help("${Vault.LEAST}자 이상으로 정하고 다른 기기에서도 똑같이 넣어요.")
    T("잊으면 아무도 찾아 줄 수 없어요. 꼭 적어 두세요. 잊어도 기기에 있는 자료는 그대로 있어요.", 13.sp, Modifier.padding(bottom = 8.dp), p.cal, FontWeight.Medium)
    Word(a, "새 비밀번호") { a = it }; Word(b, "한 번 더") { b = it }
    if (b.isNotEmpty() && a != b) Help("두 비밀번호가 달라요.")
    Wide(y.doing.ifEmpty { go }, Glyph.OK, y.doing.isEmpty(), solid = ok && y.doing.isEmpty()) { if (ok && y.doing.isEmpty()) done(a) }
}
@Composable
private fun Word(v: String, hint: String, change: (String) -> Unit) { val p = LocalPalette.current; var see by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).heightIn(min = 50.dp).clip(RoundedCornerShape(13.dp)).background(p.s2).padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f), Alignment.CenterStart) { if (v.isEmpty()) T(hint, 15.sp, color = p.mut, lines = 1)
            BasicTextField(v, { change(it.take(100)) }, Modifier.fillMaxWidth().semantics { contentDescription = hint }, textStyle = TextStyle(p.ink, 15.sp), singleLine = true, cursorBrush = SolidColor(p.cal), visualTransformation = if (see) VisualTransformation.None else PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)) }
        Box(Modifier.tap { see = !see }.heightIn(min = 48.dp).padding(horizontal = 14.dp), Alignment.Center) { T(if (see) "가리기" else "보기", 14.sp, color = p.mut, weight = FontWeight.Medium) }
    }
}

@Composable
private fun Clashes(y: Sync, back: () -> Unit) { val p = LocalPalette.current; var turn by remember { mutableIntStateOf(0) }
    val l by produceState<List<Overlap>?>(null, turn) { value = y.overlaps() }
    Help("같은 것을 두 기기에서 함께 고치면 나중에 고친 쪽을 두고, 다른 쪽은 여기에 남겨요.")
    l?.forEach { o -> Sub(listOf(o.kind, o.title).filter { it.isNotEmpty() }.joinToString(", "))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.s2).padding(14.dp), Arrangement.spacedBy(6.dp)) {
            if (o.parts.isEmpty()) T("모양이나 자리만 달라요", 14.sp, color = p.mut)
            o.parts.forEach { (name, now, other) -> T("$name, 지금", 12.sp, color = p.mut); T(now.ifEmpty { "비어 있음" }, 15.sp, lines = 4); T("$name, 다른 쪽", 12.sp, color = p.mut); T(other.ifEmpty { "비어 있음" }, 15.sp, lines = 4) }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { Wide("다른 쪽으로 바꾸기", Glyph.LOOP, false, Modifier.weight(1f)) { y.swap(o) { turn++ } }; Wide("지금 것 두기", Glyph.OK, false, Modifier.weight(1f)) { y.dismiss(o) { turn++ } } }
        } }
    if (l?.isEmpty() == true) Help("남은 것이 없어요.")
    Next("돌아가기", Glyph.LEFT, back)
}
