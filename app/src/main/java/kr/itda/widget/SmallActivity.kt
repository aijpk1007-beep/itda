package kr.itda.widget

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.concurrent.thread
import kr.itda.core.Later
import kr.itda.core.Todo
import kr.itda.core.TodoText
import kr.itda.core.clock
import kr.itda.data.Quick
import kr.itda.data.Reminders
import kr.itda.ui.Glyph
import kr.itda.ui.ItdaTheme
import kr.itda.ui.LocalPalette
import kr.itda.ui.T
import kr.itda.ui.cal.Heard
import kr.itda.ui.cal.Input
import kr.itda.ui.cal.PickRow
import kr.itda.ui.cal.TimeWheel
import kr.itda.core.DAY_MINUTES
import kr.itda.ui.cal.Wide
import kr.itda.ui.cal.todo
import kr.itda.ui.hold
import kr.itda.ui.home.Choice
import kr.itda.ui.home.Title
import kr.itda.ui.tap

/** 앱을 다 열지 않고 뜨는 작은 창. 위젯의 할 일 적기, 알림의 다른 시간, 크게 울리는 알림 */
class SmallActivity : ComponentActivity() {
    companion object { fun intent(c: Context, what: String, id: String): Intent = Intent(c, SmallActivity::class.java).setAction(what).setData(Uri.fromParts("itda", id, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
    private var at by mutableStateOf<Pair<String, String>?>(null)
    private val ask = registerForActivityResult(ActivityResultContracts.RequestPermission()) { finish() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); enableEdgeToEdge(); read(intent)
        setContent { ItdaTheme { at?.let { (what, id) -> Small(what, id) } } }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); read(intent) }
    private fun read(i: Intent) {
        at = i.action.orEmpty() to i.data?.schemeSpecificPart.orEmpty()
        val loud = i.action == "loud"
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(loud); setTurnScreenOn(loud) } else if (loud) @Suppress("DEPRECATION") window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or android.view.WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
    }
    /** 저장은 뒤에서 하고 창은 바로 닫는다 */
    private fun leave(askFirst: Boolean = false, new: String? = null, f: (Quick) -> Unit) {
        val app = applicationContext
        thread {
            f(Quick(app)); if (new != null) Widgets.added(app, new)
            Reminders.refresh(app)
            // 짚어 준 바탕을 치운다
            if (new != null && Widgets.any(app)) { Thread.sleep(Widgets.NEW + 200); Widgets.update(app) }
        }
        if (askFirst && Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else finish()
    }

    @Composable
    private fun Small(what: String, id: String) {
        val p = LocalPalette.current
        var q by remember(what, id) { mutableStateOf<Quick?>(null) }; var t by remember(what, id) { mutableStateOf<Todo?>(null) }; var often by remember { mutableStateOf(emptyList<String>()) }
        LaunchedEffect(what, id) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val x = Quick(applicationContext); x.book; val all = x.todos(LocalDateTime.of(2000, 1, 1, 0, 0)); t = all.firstOrNull { it.id == id }
                often = all.filter { it.from == null }.groupingBy { it.name }.eachCount().filter { it.value > 1 }.entries.sortedByDescending { it.value }.map { it.key }.take(6); q = x
            }
        }
        if (what == "day") { Day(id); return }
        val x = q ?: return
        if (what == "loud") { Loud(t ?: return finish()); return }
        Box(Modifier.fillMaxSize().tap("닫기") { finish() }.windowInsetsPadding(WindowInsets.safeDrawing), Alignment.BottomCenter) {
            Column(Modifier.widthIn(max = 520.dp).padding(12.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(p.bg).hold().verticalScroll(rememberScrollState()).padding(18.dp)) {
                if (what == "add") Add(x, often, runCatching { LocalDate.parse(id) }.getOrNull()) else Again(x, t ?: return@Column finish())
            }
        }
    }

    /** 위젯에서 날짜를 누르면 첫 화면 위에 뜨는 하루 카드. 바깥을 누르면 한 번에 닫힌다 */
    @Composable
    private fun Day(id: String) {
        val app = applicationContext; val from = remember(id) { id.substringBefore(' ') }
        var d by remember(id) { mutableStateOf(runCatching { LocalDate.parse(id.substringAfter(' ')) }.getOrDefault(LocalDate.now())) }
        var seen by remember(id) { mutableStateOf<Pair<Quick, (LocalDate) -> kr.itda.ui.cal.DayFace?>?>(null) }; var turn by remember { mutableIntStateOf(0) }; var alarm by remember { mutableStateOf(false) }
        // 넘겨 볼 날까지 한꺼번에 읽고, 끝에 가까워지면 다시 읽는다
        val part = d.toEpochDay() / 40
        LaunchedEffect(id, turn, part) { seen = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { val q = Quick(app); q.book; q to q.faces(LocalDate.ofEpochDay(part * 40 - 45), LocalDate.ofEpochDay(part * 40 + 85)) } }
        // 위젯도 고른 날에 테두리를 두른다
        LaunchedEffect(d) { if (from != "0") kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Widgets.pick(app, "$from $d") } }
        val (q, face) = seen ?: return
        /** 저장하고 카드와 위젯을 새로 그린다 */
        fun work(f: (Quick) -> Unit) { thread { f(Quick(app)); runOnUiThread { turn++ }; Reminders.refresh(app) } }
        fun leave() { if (alarm && Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else finish() }
        fun go(i: Intent) { startActivity(i); finish() }
        kr.itda.ui.cal.DayCard(d, q.today, LocalDateTime.now(), q.prefs, face, "앱에서 보기", kr.itda.ui.cal.DayHand({ d = it }, ::leave, { go(Widgets.open(app, 1, it)) },
            { t -> work { x -> val open = x.todo(t.id)?.done == null; val trip = x.finish(t.id); if (open) Reminders.clear(app, t.id); if (trip != null) Reminders.askTrip(app, trip) } },
            { t -> if (t.time != null) alarm = true; work { it.put(t) } }, { go(Widgets.open(app, 1, it.day)) }, { go(Widgets.open(app, 0, null, it.id)) }),
            { text, late -> TodoText.read(text, LocalDateTime.now(), q.prefs.cuts, q.book, late) }, false)
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun Add(q: Quick, often: List<String>, /** 위젯에서 고른 날 */ day: LocalDate?) {
        var text by remember { mutableStateOf("") }; var late by remember { mutableStateOf<Boolean?>(null) }; val focus = remember { FocusRequester() }
        val g = TodoText.read(text, LocalDateTime.now(), q.prefs.cuts, q.book, late)
        fun add() { if (g.name.isNotBlank()) { val t = g.todo(day); leave(t.time != null, t.id) { it.put(t) } } }
        Title("할 일"); Input(text, "모레 아침 8시 퇴근", "할 일 적기", focus = focus, onDone = ::add) { if (TodoText.read(it, LocalDateTime.now()).time != TodoText.read(text, LocalDateTime.now()).time) late = null; text = it }
        Heard(g, day, q.today) { late = it }
        FlowRow(Modifier.padding(bottom = 10.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) { often.filter { it != g.name }.forEach { n -> Choice(n) { text = if (g.name.isEmpty()) "$text $n".trim() else text.replace(g.name, n) } } }
        Wide("넣기", Glyph.OK, false, Modifier, true) { add() }
        LaunchedEffect(Unit) { focus.requestFocus() }
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun Again(q: Quick, t: Todo) {
        val now = remember { LocalDateTime.now() }; val from = now.hour * 60 + now.minute; /** 오늘 0시부터 센 분 */ var own by remember { mutableIntStateOf(0) }
        Title(t.name); T("언제 다시 알릴까요", 14.sp, Modifier.padding(bottom = 10.dp), LocalPalette.current.mut)
        FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
            Later.entries.forEach { l -> Choice(l.label, on = l == q.prefs.later) { Reminders.clear(this@SmallActivity, t.id); leave { it.later(t.id, l) } } }
            Choice("직접", on = own > 0) { own = (from + 120) / 5 * 5 }
        }
        if (own > 0) {
            val at = now.toLocalDate().atStartOfDay().plusMinutes(own.toLong())
            PickRow("시각", (if (at.toLocalDate() != now.toLocalDate()) "내일 " else "") + clock(at.hour * 60 + at.minute), true, {}) { TimeWheel(own, from + 1..from + DAY_MINUTES - 1, "시각") { own = it } }
            Wide("이때 알리기", Glyph.OK, false, Modifier, true) { Reminders.clear(this@SmallActivity, t.id); leave { it.at(t.id, at) } }
        }
    }

    @Composable
    private fun Loud(t: Todo) {
        val p = LocalPalette.current; val now = LocalDateTime.now()
        Column(Modifier.fillMaxSize().background(p.bg).windowInsetsPadding(WindowInsets.safeDrawing).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.weight(1f))
            T(clock(now.hour * 60 + now.minute), 72.sp, color = p.cal, weight = FontWeight.Bold, lines = 1)
            T(t.name, 28.sp, Modifier.padding(top = 10.dp), weight = FontWeight.Bold, lines = 3, align = TextAlign.Center)
            Spacer(Modifier.weight(1f))
            Column(Modifier.widthIn(max = 460.dp), Arrangement.spacedBy(12.dp)) {
                fun act(f: (Quick) -> Unit) { Reminders.clear(this@SmallActivity, t.id); leave(f = f) }
                Huge("완료", p.cal, p.bg) { act { q -> q.finish(t.id)?.let { Reminders.askTrip(applicationContext, it) } } }
                Huge("5분 뒤", p.calB, p.cal) { act { it.later(t.id, Later.FIVE) } }
            }
        }
    }
    @Composable
    private fun Huge(t: String, back: Color, ink: Color, onClick: () -> Unit) = Box(Modifier.fillMaxWidth().heightIn(min = 84.dp).clip(RoundedCornerShape(24.dp)).background(back).tap(onClick = onClick), Alignment.Center) { T(t, 24.sp, color = ink, weight = FontWeight.Bold) }
}
