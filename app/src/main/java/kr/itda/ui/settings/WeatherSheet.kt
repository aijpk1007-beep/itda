package kr.itda.ui.settings

import android.Manifest
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.itda.core.clock
import kr.itda.data.Weather
import kr.itda.ui.Glyph
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Wide
import kr.itda.ui.home.Help
import kr.itda.ui.home.LocalWeather
import kr.itda.ui.home.Next
import kr.itda.ui.home.Sub
import kr.itda.ui.home.Title
import kr.itda.ui.ieum.Find

/** 날씨 켜기: 기상청 인증키, 동네, 끄기 */
@Composable
fun ColumnScope.WeatherSheet(s: CalState) {
    val w = LocalWeather.current ?: return; val p = LocalPalette.current; val c = LocalContext.current; var again by remember { mutableStateOf(false) }; var moving by remember { mutableStateOf(false) }
    LaunchedEffect(w.hasKey, w.on) { if (w.on) again = false }
    @Composable fun Trouble() { w.trouble?.let { T(it, 14.sp, Modifier.padding(vertical = 6.dp), p.cal, FontWeight.Bold) } }
    @Composable fun Busy(t: String, go: () -> Unit) = Wide(w.doing.ifEmpty { t }, Glyph.OK, w.doing.isEmpty(), solid = w.doing.isEmpty()) { if (w.doing.isEmpty()) go() }
    if (!w.hasKey || again) {
        Title("날씨"); Help("Home의 날짜 옆에 지금 온도와 그림을 보여 줘요. 기상청에서 바로 받고, 5km 칸의 번호만 보내요. 켜기 전에는 아무것도 나가지 않아요.")
        Sub("기상청 인증키 받기 (무료)")
        listOf("기상청 API허브에 가입하고 로그인해요.", "아래 네 가지를 찾아 `활용신청`을 눌러요. 바로 승인돼요.", "마이페이지의 인증키를 복사해 여기에 붙여 넣어요.").forEachIndexed { i, t -> Step(i + 1, t) { if (i == 1) listOf(Weather.STATION, Weather.MINUTE, Weather.AHEAD, Weather.NEAR).forEach { T(it, 14.sp, Modifier.padding(top = 3.dp), weight = FontWeight.Bold) } } }
        Help("같이 신청하면 좋은 것: 특보는 '${Weather.ALERT}', 열흘 예보는 '${Weather.FAR_HEAT}'와 '${Weather.FAR_SKY}'. 없어도 날씨는 나와요.")
        Next("기상청 API허브 열기") { runCatching { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Weather.HOST)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
        var key by remember { mutableStateOf("") }; Find(key, "인증키 붙여 넣기", slim = true, done = { w.start(key) }) { key = it.trim().take(200) }
        Trouble(); Busy("켜기") { w.start(key) }; Help("인증키는 이 기기에만 잠가 두고 동기화와 백업에 넣지 않아요. 다른 기기에서는 다시 넣어 주세요.")
        if (again) Next("돌아가기", Glyph.LEFT) { again = false; w.trouble = null }
    } else if (w.on && (w.spot == null || moving)) {
        PlacePick(w, if (moving) ({ moving = false }) else null)
    } else {
        Title("날씨"); Flip("Home에 날씨 보이기", w.on, "Home이 보일 때만 받아요") { if (it) w.resume() else w.stop() }
        if (w.on) { Trouble(); Go("동네", w.spot?.name.orEmpty()) { w.trouble = null; moving = true }
            val m = w.measured; if (m != null) T("마지막으로 받은 때 ${clock(m.at.hour * 60 + m.at.minute)}, ${w.station?.name} 관측소", 13.sp, Modifier.padding(vertical = 8.dp), p.mut); Next("지금 다시 받기", Glyph.LOOP) { w.again() }
            if (w.wanting.isNotEmpty()) { Sub("신청하면 더 나와요"); w.wanting.forEach { T(it, 14.sp, Modifier.padding(top = 3.dp), weight = FontWeight.Bold) }; Help("기상청 API허브에서 같은 이름을 찾아 활용신청을 하고 '지금 다시 받기'를 눌러 주세요. 특보와 열흘 예보에 쓰여요."); Next("기상청 API허브 열기") { runCatching { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Weather.HOST)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } } } }
        Next("인증키 바꾸기") { w.trouble = null; again = true }; Next("인증키와 받은 날씨 지우기", Glyph.TRASH) { w.wipe() }
    }
}
/** 동네 고르기. 설정과 날씨 창에서 같이 쓴다. [done]이 있으면 고르거나 그대로 둘 때 닫는다 */
@Composable
fun ColumnScope.PlacePick(w: Weather, done: (() -> Unit)?) { val p = LocalPalette.current
    fun go() { w.here(); done?.invoke() }
    val ask = rememberLauncherForActivityResult(RequestMultiplePermissions()) { if (w.allowed()) go() else w.trouble = "위치를 허용하지 않았어요. 아래에서 동네를 골라 주세요." }; var word by remember { mutableStateOf("") }
    fun pick(x: kr.itda.core.Town) { w.pick(x); done?.invoke() }
    Title("어느 동네를 볼까요?"); Wide(w.doing.ifEmpty { "지금 있는 곳" }, Glyph.OK, w.doing.isEmpty(), solid = w.doing.isEmpty()) { if (w.doing.isEmpty()) { if (w.sharp()) go() else ask.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) } }
    Help("정확한 위치를 허용하면 가까운 명소의 그림이 맞게 나와요. 정확한 자리는 저장하거나 보내지 않아요."); w.trouble?.let { T(it, 14.sp, Modifier.padding(vertical = 6.dp), p.cal, FontWeight.Bold) }
    if (w.recent.isNotEmpty() && word.isBlank()) { Sub("최근에 본 동네"); w.recent.forEach { x -> Next(x.full) { pick(x) } } }
    Find(word, "동네 찾기 (물금읍, 해운대구)") { word = it }
    val found = remember(word) { w.places(word) }; found.forEach { x -> Next(x.full) { pick(x) } }
    if (word.isNotBlank() && found.isEmpty()) Help("그 이름의 동네가 없어요. 읍, 면, 동이나 시, 군, 구 이름으로 찾아 보세요.")
    Help("동네 이름은 앱에 들어 있어요. 통계청 SGIS 행정동 경계를 vuski/admdongkor가 가공한 자료(CC BY 4.0)에서 가운데 자리를 뽑았어요. 도시, 강, 산 같은 땅 모양은 ESA WorldCover 2020(CC BY 4.0)과 © OpenStreetMap 기여자의 자료예요.")
    if (done != null) Next("그대로 두기", Glyph.LEFT) { w.trouble = null; done() }
}
@Composable
private fun Step(n: Int, t: String, more: @Composable ColumnScope.() -> Unit = {}) { val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(10.dp)) { Box(Modifier.size(24.dp).clip(CircleShape).background(p.homeB), Alignment.Center) { T("$n", 13.sp, color = p.home, weight = FontWeight.Bold) }; Column(Modifier.weight(1f)) { T(t.replace("`", "'"), 15.sp); more() } } }
