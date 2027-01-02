package kr.itda.ui.settings

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.itda.core.Past
import kr.itda.core.Show
import kr.itda.data.Bright
import kr.itda.data.HomeKind
import kr.itda.data.HomePart
import androidx.compose.ui.platform.LocalConfiguration
import kr.itda.data.TiePrefs
import kr.itda.ui.BackTile
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.LocalPalette
import kr.itda.ui.home.LocalWeather
import kr.itda.ui.Segments
import kr.itda.ui.T
import kr.itda.ui.TabIcon
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.SetTab
import kr.itda.ui.cal.Sheet
import kr.itda.ui.hold
import kr.itda.ui.ieum.Find
import kr.itda.ui.ieum.IeumState
import kr.itda.ui.ieum.TieAt
import kr.itda.ui.ieum.TieChoice
import kr.itda.ui.tap
import kr.ocrnote.ui.note.NotesModel
import kr.ocrnote.ui.note.SettingItem
import kr.ocrnote.ui.note.noteSettings
import kr.ocrnote.ui.note.openBackup
import kr.ocrnote.ui.note.readSettings

/** 이름이 왼쪽, 고르는 것이 오른쪽. 좁으면 아래로 내려간다 */
@Composable
private fun One(name: String, choice: @Composable () -> Unit) = Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) { T(name, 15.sp, Modifier.padding(bottom = 6.dp), weight = FontWeight.Medium); choice() }
@Composable
internal fun Go(name: String, now: String = "", onClick: () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).tap(onClick = onClick), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { val p = LocalPalette.current
    T(name, 15.sp, Modifier.weight(1f), weight = FontWeight.Medium, lines = 2); if (now.isNotEmpty()) T(now, 14.sp, color = p.mut, lines = 1); Icon(Glyph.RIGHT, 16.dp, p.mut) }
@Composable
internal fun Flip(name: String, on: Boolean, hint: String? = null, change: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).tap { change(!on) }.semantics(mergeDescendants = true) { role = Role.Switch; stateDescription = if (on) "켬" else "끔" }, Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
    val p = LocalPalette.current; Column(Modifier.weight(1f)) { T(name, 15.sp, weight = FontWeight.Medium); if (hint != null) T(hint, 12.sp, color = p.mut) }
    Box(Modifier.size(48.dp, 28.dp).clip(CircleShape).background(if (on) p.home else p.mut.copy(alpha = .4f)).padding(3.dp), if (on) Alignment.CenterEnd else Alignment.CenterStart) { Box(Modifier.size(22.dp).clip(CircleShape).background(p.bg)) }
}

private fun items(tab: SetTab, s: CalState, i: IeumState, notes: NotesModel): List<SettingItem> { val o = s.prefs; val t = o.ties; fun tie(x: TiePrefs) { s.set(s.prefs.copy(ties = x)) }; fun shut(f: () -> Unit) { s.setting = null; f() }
    return when (tab) {
        SetTab.ALL -> listOf(
            SettingItem("화면 밝기", "어둡게 다크 모드") { One("화면 밝기") { Segments(Bright.entries.map { it to it.label }, o.bright, Modifier.fillMaxWidth(), true) { s.set(o.copy(bright = it)) } } },
            SettingItem("글자 크기", "크게") { One("글자 크기") { Segments(listOf(false to "기기 설정대로", true to "더 크게"), o.large, Modifier.fillMaxWidth(), true) { s.set(o.copy(large = it)) } } },
            SettingItem("색 정하기", "일정 근무 파스텔") { Go("색 정하기") { s.sheet = Sheet.Colors } },
            SettingItem("알림", "할 일 소리 기본 시각") { Go("할 일과 알림") { s.sheet = Sheet.TodoSettings } },
            SettingItem("탭 순서", "메인탭 차례 바꾸기 옮기기") { TabOrder(o.order) { s.set(s.prefs.copy(order = it)) } },
            SettingItem("엄지 버튼", "메인탭 한 손 부채꼴 오른쪽 왼쪽 끄기") { One("엄지 버튼") { Segments(kr.itda.data.Thumb.entries.map { it to it.label }, o.thumb, Modifier.fillMaxWidth(), true) { s.set(o.copy(thumb = it)) } }; T("누른 채 가려는 탭 쪽으로 밀고 떼면 옮겨 가요. 이 기기에만 적용돼요.", 13.sp, color = LocalPalette.current.mut) },
            SettingItem("위젯", "홈 화면 투명도") { One("위젯") { T("홈 화면의 빈 곳을 꾹 누르고 위젯에서 it:da를 고르세요. 크기, 밝기, 투명도는 놓은 위젯을 꾹 눌러 바꿔요.", 14.sp, color = LocalPalette.current.mut) } },
            SettingItem("동기화", "기기 구글 드라이브 휴대폰 태블릿 맞추기 비밀번호") { val y = LocalSync.current; Go("동기화", if (y?.on != true) "꺼짐" else if (y.halt?.fix == true) "멈춤" else "켜짐") { s.sheet = Sheet.Sync } },
            SettingItem("백업과 복원", "저장 옮기기 자동") { Go("백업과 복원") { shut { s.tab = 2; notes.close(); notes.openBackup() } } },
            SettingItem("휴지통", "지운 이음 노트 되살리기") { Go("이음 휴지통", "${i.gone.size}") { s.sheet = Sheet.IeumTrash }; T("노트와 문서의 휴지통은 Note와 Viewer 책장의 ⋯에 있어요.", 13.sp, color = LocalPalette.current.mut) },
            SettingItem("처음부터 다시 쓰기", "초기화 리셋 모두 지우기 비우기 풍경첩") { Go("처음부터 다시 쓰기") { s.sheet = Sheet.Reset { shut { s.sheet = null; s.tab = 2; notes.close(); notes.openBackup() } } } },
            SettingItem("권한", "알림 사진 마이크 허용") { val c = LocalContext.current; Go("권한", "휴대폰 설정") { runCatching { c.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${c.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } } },
            SettingItem("앱 버전", "정보") { val c = LocalContext.current; val v = remember(c) { runCatching { c.packageManager.getPackageInfo(c.packageName, 0).versionName }.getOrNull() }; Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) { T("앱 버전", 15.sp, Modifier.weight(1f), weight = FontWeight.Medium); T(v ?: "알 수 없음", 14.sp, color = LocalPalette.current.mut, lines = 1) } },
        )
        SetTab.HOME -> listOf(SettingItem("날씨", "기상청 온도 비 눈 예보 인증키 동네") { val w = LocalWeather.current; Go("날씨", if (w?.on != true) "꺼짐" else w.spot?.name ?: "동네 정하기") { s.sheet = Sheet.WeatherSet } }, SettingItem("Home 꾸미기", "칸 옮기기 빼기 넣기 틀 " + HomePart.entries.joinToString(" ") { it.label } + HomeKind.entries.joinToString("") { " " + it.label }) { val wide = LocalConfiguration.current.screenWidthDp >= 600; Go("Home 꾸미기", (if (wide) o.homeWide else o.homePhone).kind?.label ?: "내 모양") { shut { s.tab = 0; s.homeEdit = true } } })
        SetTab.CAL -> listOf(
            SettingItem("근무", "당번 비번 근무표 교대") { Go("근무", s.book.planOn(s.today)?.name ?: "안 씀") { shut { s.tab = 1; s.workOpen = true } } },
            SettingItem("휴대폰 달력 가져오기", "삼성 구글 캘린더 일정 불러오기") { Go("휴대폰 달력 가져오기") { s.sheet = Sheet.PhoneCal } },
            SettingItem("달력에 나오는 날", "공휴일 절기 24절기 기념일 세시풍속 음력 단오 초복 식목일") {
                Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { val p = LocalPalette.current; Column(Modifier.weight(1f)) { T("공휴일", 15.sp, weight = FontWeight.Medium); T("법정공휴일과 대체공휴일", 12.sp, color = p.mut) }; T("늘 보여요", 14.sp, color = p.mut) }
                kr.itda.core.Almanac.entries.forEach { a -> Flip(a.label, a in o.almanac, a.hint) { on -> s.set(s.prefs.copy(almanac = if (on) s.prefs.almanac + a else s.prefs.almanac - a)) } }
            },
            SettingItem("휴가 이름", "연가 육아시간 복무") { Go("휴가 이름") { s.sheet = Sheet.Cuts } },
            SettingItem("할 일과 알림", "") { Go("할 일과 알림") { s.sheet = Sheet.TodoSettings } },
            SettingItem("색 정하기", "일정 근무") { Go("색 정하기") { s.sheet = Sheet.Colors } },
            SettingItem("근무 모양", "파스텔 글자 그림") { One("근무 모양") { Segments(listOf(false to "글자만", true to "파스텔 바탕"), o.pastel) { s.set(o.copy(pastel = it)) } }; if (o.pastel) One("근무 앞 그림") { Segments(listOf(true to "넣기", false to "빼기"), o.pictures) { s.set(o.copy(pictures = it)) } } },
            SettingItem("볼 것", "일정 근무") { One("볼 것") { Segments(Show.entries.map { it to it.label }, o.show) { s.set(o.copy(show = it)) } } },
            SettingItem("일정 이름", "줄 수") { One("일정 이름") { Segments(listOf(1 to "한 줄", 2 to "두 줄"), o.lines) { s.set(o.copy(lines = it)) } } },
            SettingItem("일정 색", "옅게 진하게") { One("일정 색") { Segments(listOf(false to "옅게", true to "진하게"), o.solid) { s.set(o.copy(solid = it)) } } },
            SettingItem("지난 일정", "흐리게") { One("지난 일정") { Segments(Past.entries.map { it to it.label }, o.past) { s.set(o.copy(past = it)) } } },
            SettingItem("메모", "숨김") { One("메모") { Segments(listOf(true to "보임", false to "숨김"), o.memos) { s.set(o.copy(memos = it)) } } },
            SettingItem("한 주의 시작", "일요일 월요일") { One("한 주의 시작") { Segments(listOf(false to "일", true to "월"), o.mondayFirst) { s.set(o.copy(mondayFirst = it)) } } },
            look(i, TieAt.CAL),
        )
        SetTab.NOTE -> noteSettings(notes) + look(i, TieAt.NOTE)
        SetTab.VIEW -> readSettings(notes) + look(i, TieAt.VIEW)
        SetTab.TIE -> listOf(
            SettingItem("이음판 카드를 누르면", "크게 보기 고르기") { One("이음판 카드를 누르면") { Segments(listOf(true to "크게 보기", false to "고르기만"), t.big, Modifier.fillMaxWidth(), true) { tie(t.copy(big = it)) } } },
            SettingItem("이음판에서 쓴 메모", "메모장 Home") { One("이음판에서 쓴 메모") { Segments(listOf(false to "이음판에만", true to "Home에도 보이기"), t.memoHome, Modifier.fillMaxWidth(), true) { tie(t.copy(memoHome = it)) } } },
            SettingItem("넣기 자리", "가져오기 패널 왼쪽 오른쪽") { One("넣기 자리 (태블릿)") { Segments(listOf(true to "왼쪽", false to "오른쪽"), t.left, Modifier.fillMaxWidth(), true) { tie(t.copy(left = it)) } } },
            SettingItem("인터넷", "브라우저 웹") { Flip("인터넷", t.web, "여는 쪽의 주소와 찾는 말만 그 사이트로 나가요. 노트와 일정은 그 사이트로 나가지 않아요") { tie(t.copy(web = it)) } },
            SettingItem("인터넷 홈 화면", "홈페이지 네이버 구글 다음 주소 브라우저") { One("인터넷 홈 화면") { WebHome(t.site, i.url) { tie(t.copy(site = it)) } } },
            SettingItem("인터넷에서 찾는 곳", "검색 네이버 구글 다음 브라우저") { One("인터넷에서 찾는 곳") { Segments(kr.itda.data.Seek.entries.map { it to it.label }, t.seek, Modifier.fillMaxWidth(), true) { tie(t.copy(seek = it)) } } },
            SettingItem("이음을 열면", "처음 화면 판 마인드맵") { One("이음을 열면") { Segments(listOf(false to "판", true to "마인드맵"), t.mapFirst, Modifier.fillMaxWidth(), true) { tie(t.copy(mapFirst = it)) } } },
            SettingItem("주제가 여러 개면", "마인드맵 하나로") { One("주제가 여러 개면") { Segments(listOf(true to "주제마다 따로", false to "하나로 모으기"), t.apart, Modifier.fillMaxWidth(), true) { tie(t.copy(apart = it)) } } },
            SettingItem("휴대폰은 전체 크기로 열기", "확대") { Flip("휴대폰은 전체 크기로 열기", t.fit, "끄면 마지막에 만지던 카드를 읽을 수 있는 크기로 열어요") { tie(t.copy(fit = it)) } },
        )
    }
}
/** 인터넷을 펴면 먼저 열 곳. 잘 쓰는 곳에서 고르거나 주소를 적는다 */
@Composable
private fun WebHome(site: String, seen: String?, set: (String) -> Unit) { val p = LocalPalette.current; val known = kr.itda.data.Seek.entries.map { it.home }
    var own by remember { mutableStateOf(site.isNotEmpty() && site !in known) }; var word by remember(site) { mutableStateOf(if (site in known) "" else site.removePrefix("https://")) }; val good = kr.itda.ui.ieum.webHome(word)
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
        Segments(listOf("" to "없음") + kr.itda.data.Seek.entries.map { it.home to it.label } + listOf("own" to "직접"), if (own) "own" else site, Modifier.fillMaxWidth(), true) { own = it == "own"; if (!own) set(it) }
        if (own) { kr.itda.ui.ieum.Find(word, "홈으로 쓸 주소", done = { good?.let(set) }) { word = it }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { kr.itda.ui.ieum.Quiet(if (good != null && good == site) "정했어요" else "이 주소로 정하기", soft = good != null) { good?.let(set) }
                if (seen != null && seen != site) kr.itda.ui.ieum.Quiet("지금 보던 곳", soft = true) { set(seen) } } }
        T("인터넷에서 집 단추를 누르면 이곳으로 가요. 집 단추를 꾹 누르면 보고 있는 곳이 홈이 돼요.", 13.sp, color = p.mut)
    } }
private fun look(i: IeumState, at: TieAt) = SettingItem("이음 보이기", "표시 옆에 숨기기") { One("이음 보이기") { Column { TieChoice(i, at) } } }

/** 메인탭의 차례. 그림을 옆으로 끌면 비켜나고, 손을 떼면 그대로 놓인다 */
@Composable
private fun TabOrder(order: List<Int>, set: (List<Int>) -> Unit) {
    val p = LocalPalette.current; val view = LocalView.current; val base = kr.itda.data.ViewPrefs.TABS
    var live by remember(order) { mutableStateOf(order) }; var held by remember { mutableStateOf<Int?>(null) }; var x by remember { mutableFloatStateOf(0f) }
    val now by rememberUpdatedState(set)
    Row(Modifier.fillMaxWidth().padding(top = 6.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { T("탭 순서", 15.sp, weight = FontWeight.Medium); T("그림을 끌어서 옮기세요", 13.sp, color = p.mut) }
        if (live != base) Box(Modifier.clip(RoundedCornerShape(12.dp)).tap { set(base) }.heightIn(min = 44.dp).padding(horizontal = 10.dp), Alignment.Center) { T("처음 순서로", 14.sp, color = p.home, weight = FontWeight.Medium) }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 8.dp).height(76.dp)) {
        val cell = maxWidth / base.size; val step = with(LocalDensity.current) { cell.toPx() }
        base.forEach { i -> key(i) {
            val at = live.indexOf(i); val on = held == i
            val slide by animateFloatAsState(at * step, if (on) snap() else tween(220), label = "tab")
            fun move(by: Int) { val l = live.toMutableList(); val to = at + by; if (to in l.indices) { l.remove(i); l.add(to, i); set(l) } }
            Column(Modifier.zIndex(if (on) 1f else 0f).offset { IntOffset((if (on) x else slide).roundToInt(), 0) }.width(cell).fillMaxHeight()
                .pointerInput(i, step, order) {
                    detectHorizontalDragGestures(onDragStart = { x = live.indexOf(i) * step; held = i; view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) },
                        onDragEnd = { held = null; now(live) }, onDragCancel = { held = null; live = order }) { c, d ->
                        c.consume(); x = (x + d).coerceIn(0f, step * (base.size - 1)); val to = (x / step).roundToInt()
                        if (live.indexOf(i) != to) { live = (live - i).toMutableList().apply { add(to, i) }; view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
                    }
                }
                .semantics(mergeDescendants = true) { contentDescription = "${kr.itda.ui.TabNames[i]} 자리"; stateDescription = "${at + 1}번째"; customActions = listOf(CustomAccessibilityAction("앞으로 옮기기") { move(-1); true }, CustomAccessibilityAction("뒤로 옮기기") { move(1); true }) },
                Arrangement.spacedBy(5.dp), Alignment.CenterHorizontally) {
                Box(Modifier.size(48.dp).shadow(if (on) 8.dp else 0.dp, RoundedCornerShape(14.dp)).clip(RoundedCornerShape(14.dp)).background(p.tabsB[i]).padding(6.dp)) { TabIcon(i) }
                T(kr.itda.ui.TabNames[i], 12.sp, color = p.mut, lines = 1, tight = true)
            }
        } }
    }
}

/** 탭마다의 설정과 전체 설정. 휴대폰은 위에서 탭을 고르고 태블릿은 왼쪽에 늘어놓는다 */
@Composable
fun SettingsScreen(s: CalState, i: IeumState, notes: NotesModel) {
    val p = LocalPalette.current; var tab by remember { mutableStateOf(s.setting ?: SetTab.ALL) }; s.setting?.let { tab = it }; var word by remember { mutableStateOf("") }
    BoxWithConstraints(Modifier.fillMaxSize().background(p.bg).hold()) { val wide = maxWidth >= 600.dp; val row = listOf(SetTab.ALL) + s.prefs.order.map { SetTab.entries[it + 1] }
        @Composable fun mark(x: SetTab) = Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(if (x == SetTab.ALL) p.s2 else p.tabsB[x.ordinal - 1]).padding(if (x == SetTab.ALL) 0.dp else 4.dp), Alignment.Center) { if (x == SetTab.ALL) Icon(Glyph.GEAR, 20.dp, p.ink) else TabIcon(x.ordinal - 1) }
        @Composable fun page(modifier: Modifier) = Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 60.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            @Composable fun group(x: SetTab, l: List<SettingItem>) { if (l.isNotEmpty()) Column(Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
                T(x.label, 19.sp, Modifier.padding(top = 12.dp, bottom = 8.dp), if (x == SetTab.ALL) p.ink else p.tabs[x.ordinal - 1], FontWeight.Bold)
                l.forEach { item -> key(x, item.name) { Column(Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(16.dp)).background(p.sf).border(1.dp, p.ln, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 2.dp)) { item.body(this) } } } } }
            val w = word.trim()
            if (w.isEmpty()) group(tab, items(tab, s, i, notes)) else { val found = SetTab.entries.map { x -> x to items(x, s, i, notes).filter { w in it.name || w in it.words || w in x.label } }; found.forEach { (x, l) -> group(x, l) }; if (found.all { it.second.isEmpty() }) T("찾는 설정이 없어요", 15.sp, Modifier.padding(24.dp), p.mut) }
        }
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { BackTile("설정 닫기", p.home, p.homeB) { s.setting = null }; T("설정", 21.sp, weight = FontWeight.Bold) }
            if (wide) Row(Modifier.weight(1f)) {
                Column(Modifier.width(230.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) { Find(word, "설정 찾기") { word = it }
                    row.forEach { x -> val on = x == tab && word.isBlank(); Row(Modifier.fillMaxWidth().padding(vertical = 2.dp).heightIn(min = 52.dp).clip(RoundedCornerShape(14.dp)).background(if (on) p.s2 else Color.Transparent).tap { word = ""; s.setting = x; tab = x }.padding(horizontal = 10.dp), Arrangement.spacedBy(11.dp), Alignment.CenterVertically) { mark(x); T(x.label, 15.sp, weight = if (on) FontWeight.Bold else FontWeight.Medium, lines = 1) } } }
                Box(Modifier.width(1.dp).fillMaxHeight().background(p.ln)); key(tab) { page(Modifier.weight(1f).fillMaxHeight()) }
            } else {
                Find(word, "설정 찾기", Modifier.padding(horizontal = 16.dp)) { word = it }
                Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp)) { row.forEach { x -> val on = x == tab && word.isBlank(); Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(if (on) p.s2 else Color.Transparent).tap { word = ""; s.setting = x; tab = x }.padding(vertical = 6.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(3.dp), Alignment.CenterHorizontally) { mark(x); T(x.label, 11.5.sp, weight = if (on) FontWeight.Bold else FontWeight.Normal, lines = 1, tight = true) } } }
                key(tab) { page(Modifier.weight(1f).fillMaxWidth()) }
            }
        }
    }
}
