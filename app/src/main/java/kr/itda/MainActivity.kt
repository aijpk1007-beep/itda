package kr.itda

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kr.itda.data.Reminders
import kr.itda.data.Store
import kr.itda.data.ViewPrefs
import kr.itda.data.row
import kr.itda.ui.BottomSheet
import kr.itda.ui.Ease
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.IconTap
import kr.itda.ui.ItdaTheme
import kr.itda.ui.LocalPalette
import kr.itda.ui.MainBar
import kr.itda.ui.T
import kr.itda.ui.hold
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.CalendarScreen
import kr.itda.ui.cal.EventSheet
import kr.itda.ui.cal.Mode
import kr.itda.ui.cal.NoticeBar
import kr.itda.ui.cal.Timeline
import kr.itda.ui.home.HomeScreen
import kr.itda.ui.home.SheetBody
import kr.itda.ui.tap

class CalModel(app: Application) : AndroidViewModel(app) {
    private val dao = Store.get(app).events()
    /** 바꾼 순서대로 저장한다 */
    private val order = Mutex()
    private var writing = 0
    val state: CalState = CalState(ViewPrefs.load(app), LocalDateTime.now(), { it.save(app) }) { c ->
        writing++
        viewModelScope.launch {
            order.withLock { withContext(Dispatchers.IO) { dao.change(c.put.map { it.row() }, c.remove, c.memos.map { it.row() }, c.memosGone); Reminders.schedule(app) } }
            writing--
        }
    }

    init {
        viewModelScope.launch {
            // 저장하는 중에는 화면에 먼저 보인 것을 덮어쓰지 않는다
            dao.all().collect { rows -> if (writing == 0) state.events = rows.map { it.event() } }
        }
        viewModelScope.launch { dao.memos().collect { rows -> if (writing == 0) state.memos = rows.map { it.memo() } } }
        viewModelScope.launch(Dispatchers.IO) { Reminders.schedule(app) }
    }
}

class MainActivity : ComponentActivity() {
    private val model: CalModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) openDay(intent)
        setContent { ItdaTheme { App(model.state) } }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); openDay(intent) }
    /** 알림을 누르면 그날을 연다 */
    private fun openDay(intent: Intent) { if (intent.hasExtra("day")) { model.state.tab = 1; model.state.mode = Mode.MONTH; model.state.openDay(LocalDate.ofEpochDay(intent.getLongExtra("day", 0)), true) } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun App(s: CalState, time: () -> LocalDateTime = LocalDateTime::now) {
    val p = LocalPalette.current
    val tab = s.tab
    var open by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (!ok) s.notice = kr.itda.ui.cal.Notice("휴대폰 설정에서 it:da 알림을 켜야 알림이 와요") }
    LifecycleResumeEffect(Unit) { s.tick(time()); onPauseOrDispose { } }
    LaunchedEffect(Unit) { while (true) { delay(60_000 - System.currentTimeMillis() % 60_000); s.tick(time()) } }
    LaunchedEffect(s.notice) { if (s.notice != null) { delay(5000); s.notice = null } }
    BackHandler(open || s.sheet != null || s.draft != null || s.timeline || tab == 1 && (s.settingsOpen || s.dayOpen || s.mode == Mode.YEAR)) { if (open) open = false else s.back() }

    BoxWithConstraints(Modifier.fillMaxSize().background(p.bg).windowInsetsPadding(WindowInsets.safeDrawing)) {
        val wide = maxWidth >= 600.dp
        Box(Modifier.padding(top = 64.dp).fillMaxSize().then(if (open && !wide) Modifier.pointerInput(Unit) {
            // 펼친 메인탭 바깥을 누르면 접기만 한다
            awaitPointerEventScope { while (true) { val e = awaitPointerEvent(PointerEventPass.Initial); if (e.changes.any { it.changedToDown() }) open = false; e.changes.forEach { it.consume() } } }
        } else Modifier)) {
            when (tab) { 0 -> HomeScreen(s); 1 -> CalendarScreen(s); else -> Later(tab) }
            AnimatedVisibility(s.timeline, enter = slideInHorizontally(tween(300, easing = Ease)) { it }, exit = slideOutHorizontally(tween(300, easing = Ease)) { it }) { Timeline(s) }
        }
        MainBar(tab, open, wide, s.today, { open = it }, { s.timeline = false; s.tab = it }) {
            if (tab == 0 && !(open && !wide)) Box(Modifier.padding(end = 6.dp).size(48.dp).clip(RoundedCornerShape(15.dp)).background(p.homeB).tap { s.create() }.semantics { contentDescription = "일정 넣기" }, Alignment.Center) { Icon(Glyph.ADD, 24.dp, p.home) }
            if (tab == 1 && !(open && !wide)) {
                Box(Modifier.height(48.dp).tap { s.goToday() }.padding(horizontal = 12.dp), Alignment.Center) { T("오늘", 14.sp, color = p.cal, weight = FontWeight.Medium) }
                IconTap(Glyph.GEAR, "보기 설정") { s.settingsOpen = !s.settingsOpen }
            }
        }
        // 일정 창
        var last by remember { mutableStateOf(s.draft) }
        s.draft?.let { last = it }
        if (wide && s.draft != null) Box(Modifier.fillMaxSize().background(Color(0x55000000)).tap("닫기") { s.draft = null })
        AnimatedVisibility(s.draft != null, Modifier.align(Alignment.Center), slideInVertically(tween(350, easing = Ease)) { it }, slideOutVertically(tween(280, easing = Ease)) { it }) {
            val d = last ?: return@AnimatedVisibility
            Box(if (wide) Modifier.widthIn(max = 460.dp).heightIn(max = 760.dp).padding(vertical = 16.dp).clip(RoundedCornerShape(24.dp)).hold() else Modifier.fillMaxSize()) {
                EventSheet(s, d, WindowInsets.isImeVisible) {
                    if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
        // 내려가는 동안에도 내용이 남아 있어야 한다
        var sheet by remember { mutableStateOf(s.sheet) }
        s.sheet?.let { sheet = it }
        BottomSheet(s.sheet != null, { s.sheet = null }) { sheet?.let { x -> key(x) { SheetBody(s, x) } } }
        NoticeBar(s)
    }
}

/** 아직 만들지 않은 화면. 있는 척하지 않고 그대로 알린다 */
@Composable
private fun Later(tab: Int) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxSize().padding(32.dp), androidx.compose.foundation.layout.Arrangement.Center, Alignment.CenterHorizontally) {
        T(if (tab == 2) "Note는 다음 차례예요" else "Viewer는 Note 다음이에요", 20.sp, color = p.tabs[tab], weight = FontWeight.Bold, align = TextAlign.Center)
        T("지금은 Home과 Calendar를 쓸 수 있어요.", 15.sp, Modifier.fillMaxWidth().padding(top = 8.dp), p.mut, align = TextAlign.Center)
    }
}
