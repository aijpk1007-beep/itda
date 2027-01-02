package kr.itda

import kr.itda.ui.LocalBarBack
import kr.itda.ui.BackTile
import kr.itda.ui.spot
import kr.itda.ui.Spot
import kr.itda.ui.Trail
import androidx.compose.foundation.layout.offset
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
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.isImeVisible
import kr.ocrnote.ui.note.folds
import kr.ocrnote.ui.note.typing
import androidx.compose.ui.platform.LocalDensity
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.withContext
import kr.itda.data.CalendarBackup
import kr.itda.data.Reminders
import kr.itda.data.Saver
import kr.itda.data.Whole
import kr.itda.ui.cal.Change
import kr.itda.data.Store
import kr.itda.data.ViewPrefs
import kr.itda.data.row
import kr.itda.ui.BottomSheet
import kr.itda.ui.Ease
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.IconTap
import kr.itda.ui.ItdaTheme
import kr.itda.ui.showFound
import kr.itda.ui.LocalPalette
import kr.itda.ui.MainBar
import kr.itda.ui.T
import kr.itda.ui.hold
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.SetTab
import kr.itda.ui.cal.CalendarScreen
import kr.itda.ui.cal.EventSheet
import kr.itda.ui.cal.Mode
import kr.itda.ui.cal.NoticeBar
import kr.itda.ui.cal.Timeline
import kr.itda.ui.home.HomeScreen
import kr.itda.ui.home.NoteDoors
import kr.itda.ui.LocalBarOpen
import kr.itda.ui.LocalBarRoom
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kr.itda.ui.cal.Books
import kr.itda.ui.cal.BookFinder
import kr.itda.ui.cal.LocalBooks
import kr.itda.ui.cal.Sheet
import kr.itda.ui.cal.picture
import kr.ocrnote.ui.note.both
import kr.ocrnote.ui.note.displayTitle
import kr.itda.ui.ieum.spread
import kr.ocrnote.ui.note.rememberPhotoPick
import kr.ocrnote.ui.photo.DrawerHost
import kr.ocrnote.ui.photo.DrawerPlace
import kr.ocrnote.ui.photo.PhotoDrawer
import kr.ocrnote.ui.photo.PhotoOrigins
import kr.ocrnote.ui.photo.bytes
import kr.ocrnote.ui.photo.rememberPhotoDrawer
import kr.ocrnote.ui.note.savePart
import kr.ocrnote.ui.note.seen
import kr.ocrnote.ui.note.warm
import kr.ocrnote.ui.note.savePhoto
import androidx.compose.runtime.rememberCoroutineScope
import kr.itda.ui.cal.tie
import kr.ocrnote.ui.note.LocalOutside
import kr.ocrnote.ui.note.Outside
import kr.ocrnote.ui.note.Tied
import kr.ocrnote.ui.note.written
import kr.ocrnote.data.REVIEW_ACTION
import kr.ocrnote.ui.note.HoverButton
import kr.ocrnote.ui.note.LocalHover
import kr.ocrnote.ui.note.NotesModel
import kr.ocrnote.ui.note.NotesScreen
import kr.ocrnote.ui.theme.OcrNoteTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.SideEffect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kr.itda.data.row
import androidx.lifecycle.viewmodel.compose.viewModel
import android.view.MotionEvent
import kr.itda.ui.home.SheetBody
import kr.itda.ui.tap

class CalModel(app: Application) : AndroidViewModel(app) {
    private val dao = Store.get(app).events()
    private val saver: Saver<Change> = Saver(viewModelScope, failed = { state.notice = kr.itda.ui.cal.Notice("저장하지 못했어요. 저장 공간이 넉넉한지 봐 주세요", go = "다시 저장" to { retry() }) }, reload = { val w = dao.whole(); { show(w) } }) { c ->
        withContext(Dispatchers.IO) {
            dao.change(c.put.map { it.row() }, c.remove, c.memos.map { it.row() }, c.memosGone, c.ties.map { it.row() }, c.tiesGone, c.boards.map { it.row() }, c.todos.map { it.row() }, c.todosGone, c.records.map { it.row() }, c.recordsGone, c.urls.map { it.row() }, c.urlsGone)
            // 저장은 끝났다. 알림이나 위젯이 잘못돼도 저장하지 못한 것으로 보지 않는다
            runCatching { Reminders.refresh(app) }
        }
    }
    val state: CalState = CalState(ViewPrefs.load(app), LocalDateTime.now(), { it.save(app); viewModelScope.launch(Dispatchers.IO) { Reminders.refresh(app) } }) { saver.save(it) }
    private val ieums: Saver<Pair<List<kr.itda.core.Ieum>, List<String>>> = Saver(viewModelScope, failed = { state.notice = kr.itda.ui.cal.Notice("저장하지 못했어요. 저장 공간이 넉넉한지 봐 주세요", go = "다시 저장" to { retry() }) }, reload = { val l = dao.ieums().first().map { it.ieum() }; { ieum.show(l) } }) { (put, gone) ->
        withContext(Dispatchers.IO) { dao.changeIeums(put.map { it.row() }, gone) }
    }
    val ieum = kr.itda.ui.ieum.IeumState(state) { put, gone -> ieums.save(put to gone) }
    /** 저장하지 못한 것이 있으면 다시 저장한다 */
    fun retry() { saver.retry(); ieums.retry(); views.retry() }
    /** 날씨. 켜기 전에는 아무것도 하지 않는다 */
    val weather = kr.itda.data.Weather(app, viewModelScope, kr.itda.sync.DeviceLocker("itda-weather"), mine = { sights.nearby }, nests = kr.itda.data.Nests(app))
    /** 풍경첩: 가본 곳, 가고 싶은 곳, 내 명소 */
    val sights: kr.itda.data.Sights = kr.itda.data.Sights(app, { put, gone -> views.save { dao.changeTrips(put.map { it.row() }, gone) } }) { put, gone -> views.save { dao.changeSights(put, gone) } }
    /** 사진에서 다녀온 명소 찾기. 누르기 전에는 아무것도 읽지 않는다 */
    val finder = kr.itda.data.Finder(app, viewModelScope, kr.ocrnote.ui.photo.DeviceShelf(app))
    private val views: Saver<suspend () -> Unit> = Saver(viewModelScope, failed = { state.notice = kr.itda.ui.cal.Notice("저장하지 못했어요. 저장 공간이 넉넉한지 봐 주세요", go = "다시 저장" to { retry() }) }, reload = { val l = dao.sights().first(); val t = dao.trips().first().map { it.trip() }; { sights.show(l); sights.showTrips(t) } }) { write ->
        withContext(Dispatchers.IO) { write() }
    }
    /** 다른 기기와 맞추기. 켜기 전에는 아무것도 하지 않는다 */
    val sync: kr.itda.sync.Sync = kr.itda.sync.GoogleAccess(app).let { g -> kr.itda.sync.Sync(app, viewModelScope, { kr.itda.sync.Rows(app) }, g, kr.itda.sync.Drive(g), kr.itda.sync.DeviceLocker(), settle = { ieum.pad.flush(); while (saver.busy || ieums.busy || views.busy) delay(30) }, after = { out ->
        // 보던 창과 알림 띠는 그대로 두고 설정만 새로 읽는다
        if ("view" in out.tables) state.landed(ViewPrefs.load(app))
        ieum.landed(out.rows.filter { it.startsWith("ieum|") }.mapTo(HashSet()) { it.substringAfter('|') })
        withContext(Dispatchers.IO) { runCatching { Reminders.refresh(app) } }
    }) }
    /** 담아 둔 링크를 다 읽었다. 그 전에는 이미 담은 것인지 알 수 없다 */
    private val read = kotlinx.coroutines.CompletableDeferred<Unit>(); private var urlsReady = false
    private fun ready() { if (urlsReady && ieum.ready) read.complete(Unit) }
    /** 0.1.78까지 공유로 받아 `모은 것`에 둔 링크를 링크 모음으로 한 번만 옮긴다. 판에 놓은 것은 그대로 둔다 */
    private suspend fun moveLinks() { val once = getApplication<Application>().getSharedPreferences("once", 0); if (once.getBoolean("links", false)) return
        read.await()
        val l = ieum.waiting.filter { it.kind == kr.itda.core.ThingKind.WEB && kr.itda.core.Links.allowed(it.ref) }
        if (l.isNotEmpty()) { l.reversed().forEach { state.keepUrl(it.text, it.ref!!) }; ieum.unbox(l) }
        once.edit().putBoolean("links", true).apply() }
    /** 다른 앱에서 공유한 글. 주소가 있으면 링크에 담고, 없으면 `모은 것`에 둔다 */
    suspend fun receive(text: String?, title: String?) { read.await()
        val l = kr.itda.core.Links.split(text.orEmpty().take(4000), title)
        if (l != null) { state.sheet = Sheet.LinkKept(state.keepUrl(l.first, l.second).id, true); return }
        kr.itda.ui.ieum.shared(text, title, ieum.newId())?.let { t -> ieum.gather(listOf(t)); state.sheet = null; state.setting = null; ieum.close(); ieum.going = false; ieum.linking = false; state.tab = 4 } }
    private fun show(w: Whole) {
        state.events = w.events.map { it.event() }; state.memos = w.memos.map { it.memo() }; state.links = w.ties.map { it.tie() }
        state.boards = w.boards.map { it.board() }; state.records = w.records.mapNotNull { it.record() }; state.todos = w.todos.map { it.todo() }; state.urls = w.urls.map { it.link() }; state.roll()
    }

    init {
        // 저장하는 중에는 화면에 먼저 보인 것을 덮어쓰지 않고, 끝난 뒤에 다시 읽는다
        viewModelScope.launch { dao.all().collect { rows -> saver.seen { state.events = rows.map { it.event() } } } }
        viewModelScope.launch { dao.memos().collect { rows -> saver.seen { state.memos = rows.map { it.memo() } } } }
        viewModelScope.launch { dao.ties().collect { rows -> saver.seen { state.links = rows.map { it.tie() } } } }
        viewModelScope.launch { withContext(Dispatchers.IO) { dao.sweepBoards() }; dao.boards().collect { rows -> saver.seen { state.boards = rows.map { it.board() } } } }
        viewModelScope.launch { dao.records().collect { rows -> saver.seen { state.records = rows.mapNotNull { it.record() } } } }
        viewModelScope.launch { dao.todos().collect { rows -> saver.seen { state.todos = rows.map { it.todo() }; state.roll() } } }
        viewModelScope.launch { dao.urls().collect { rows -> saver.seen { state.urls = rows.map { it.link() }; urlsReady = true; ready() } } }
        viewModelScope.launch { moveLinks() }
        viewModelScope.launch { dao.ieums().map { l -> l.map { it.ieum() } }.flowOn(Dispatchers.Default).collect { l -> ieums.seen { ieum.show(l); ready() } } }
        viewModelScope.launch { dao.sights().collect { l -> views.seen { sights.show(l) } } }
        viewModelScope.launch { dao.trips().collect { l -> views.seen { sights.showTrips(l.map { it.trip() }) } } }
        // 백업을 되돌리면 설정도 새로 읽고, 되돌리기 전의 "되돌리기" 단추는 없앤다
        viewModelScope.launch { CalendarBackup.restored.drop(1).collect { state.renewed(ViewPrefs.load(app)); withContext(Dispatchers.IO) { runCatching { Reminders.refresh(app) } } } }
        viewModelScope.launch(Dispatchers.IO) { Reminders.refresh(app) }
        viewModelScope.launch(Dispatchers.IO) { val l = dao.ieums().first().map { it.ieum() }; kr.itda.ui.cal.sweepPhotos(app, dao.tiedNotes().toSet() + kr.itda.ui.ieum.usedPhotos(l)); kr.itda.ui.ieum.sweepClips(app, l); kr.itda.data.sweepSights(app, dao.sights().first()); weather.nests?.sweep() }
    }
}

class MainActivity : ComponentActivity() {
    private val model: CalModel by viewModels()
    private val notes: NotesModel by viewModels()
    /** S펜 단추로 여는 빠른 메뉴 */
    private val button = HoverButton()

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean { button.observe(ev); return super.dispatchGenericMotionEvent(ev) }
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean { button.observe(ev); model.sync.touch(ev.actionMasked != MotionEvent.ACTION_UP && ev.actionMasked != MotionEvent.ACTION_CANCEL); return super.dispatchTouchEvent(ev) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // 안드로이드 15부터는 말하지 않으면 전기를 아끼려고 넘길 때 주사율을 낮춘다. 멈춰 있을 때는 그대로 낮아진다
        if (android.os.Build.VERSION.SDK_INT >= 35) window.isFrameRatePowerSavingsBalanced = false
        model.sync.attach(kr.ocrnote.ui.note.NoteSync(notes))
        lifecycleScope.launch { repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) { model.sync.loop() } }
        if (savedInstanceState == null) openDay(intent)
        if (!asked(intent)) resume()
        setContent {
            val o = model.state.prefs; val d = androidx.compose.ui.platform.LocalDensity.current
            ItdaTheme(when (o.bright) { kr.itda.data.Bright.AUTO -> androidx.compose.foundation.isSystemInDarkTheme(); kr.itda.data.Bright.LIGHT -> false; kr.itda.data.Bright.DARK -> true }) {
                CompositionLocalProvider(LocalHover provides button, kr.itda.ui.settings.LocalSync provides model.sync, kr.itda.ui.home.LocalWeather provides model.weather, kr.itda.ui.home.LocalSights provides model.sights, kr.itda.ui.home.LocalFinder provides model.finder, androidx.compose.ui.platform.LocalDensity provides if (o.large) androidx.compose.ui.unit.Density(d.density, d.fontScale * 1.15f) else d) { App(model.state, notes, trail, { moveTaskToBack(true) }, ie = model.ieum) }
            }
        }
    }

    private val trail = Trail()
    private val kept by lazy { getSharedPreferences("screen", MODE_PRIVATE) }
    private fun asked(i: Intent) = i.action == REVIEW_ACTION || i.action == Intent.ACTION_VIEW || i.hasExtra("day") || i.hasExtra("todo") || i.hasExtra("trip") || i.action == Intent.ACTION_SEND || i.action == Intent.ACTION_SEND_MULTIPLE
    /** 세 시간 안에 돌아오면 보던 화면, 지났으면 Home의 오늘이다. 쓰던 일정이 있으면 그대로 둔다 */
    private fun resume(alive: Boolean = false) {
        val left = kept.getLong("at", 0); val s = model.state
        if (System.currentTimeMillis() - left in 0..3 * 3_600_000L) { if (!alive && s.tab == 0) kept.getString("spot", null)?.let(Spot::decode)?.let { kr.itda.ui.restore(it, s, notes, model.ieum) } }
        else if (left != 0L && !s.writing) { trail.restart(); s.sheet = null; s.find = null; s.timeline = false; s.workOpen = false; s.board = null; s.dayOpen = false; s.dayCard = false; s.setting = null; s.tab = 0; s.select(s.today) }
        kept.getLong("gone", 0).let { if (it != 0L) s.returned(System.currentTimeMillis() - it) }
    }
    override fun onStop() { super.onStop(); model.ieum.pad.flush(); model.retry(); model.sync.leave(); kept.edit().putLong("gone", System.currentTimeMillis()).apply(); kr.itda.ui.spot(model.state, notes, model.ieum)?.let { kept.edit().putLong("at", System.currentTimeMillis()).putString("spot", it.encode()).apply() } }
    override fun onRestart() { super.onRestart(); model.state.tick(LocalDateTime.now()); resume(true) }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); openDay(intent) }
    /** 알림을 누르면 그날이나 복습을 열고, 공책 백업 파일을 열면 서재로 간다 */
    private fun openDay(intent: Intent) {
        if (asked(intent)) model.state.find = null
        if (intent.action == REVIEW_ACTION) { model.state.tab = 2; notes.reviewing = true }
        if (intent.action == Intent.ACTION_VIEW) { model.state.tab = 2; notes.arrived++ }
        // 다른 앱의 공유로 온 글이나 주소. 주소는 링크에 담고 글은 모은 것에 넣는다
        // 갤러리에서 공유한 사진. 어디에 넣을지 묻고, 끝나면 갤러리로 돌아간다. 쓰던 화면은 그대로 둔다
        val pictures = kr.itda.ui.home.sharedPhotos(intent, packageName); if (pictures.isNotEmpty()) model.state.sheet = Sheet.Share(pictures)
        else if (intent.action == Intent.ACTION_SEND) { val t = intent.getStringExtra(Intent.EXTRA_TEXT); val n = intent.getStringExtra(Intent.EXTRA_SUBJECT) ?: intent.getStringExtra(Intent.EXTRA_TITLE); model.viewModelScope.launch { model.receive(t, n) } }
        intent.getStringExtra("todo")?.let { model.state.open(it) }
        intent.getStringExtra("trip")?.let { model.state.sheet = Sheet.TripEnd(it) }
        if (intent.hasExtra("day")) { model.state.tab = 1; model.state.mode = Mode.MONTH; model.state.openDay(LocalDate.ofEpochDay(intent.getLongExtra("day", 0)), true) }
    }
}

/** 화면 위에 열려 있는 창. 뒤로는 이것부터 닫는다 */
private fun covered(s: CalState, ie: kr.itda.ui.ieum.IeumState) = s.setting != null || s.tab == 4 && s.find == null && ie.layered || s.sheet != null || s.finder != null || s.writing || s.tab < 2 && s.find == null && ((s.tab == 1 && s.dayOpen || s.dayCard || s.tab == 0 && s.homeEdit) && !s.timeline && !s.workOpen && s.board == null)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun App(s: CalState, notes: NotesModel = viewModel(), trail: Trail = remember { Trail() }, exit: () -> Unit = {}, shelfDrawer: PhotoDrawer? = null, ie: kr.itda.ui.ieum.IeumState = remember(s) { kr.itda.ui.ieum.IeumState(s).also { it.show(emptyList()) } }, time: () -> LocalDateTime = LocalDateTime::now) {
    val p = LocalPalette.current
    val tab = s.tab
    ie.sights = kr.itda.ui.home.LocalSights.current; ie.finder = kr.itda.ui.home.LocalFinder.current
    var open by remember { mutableStateOf(false) }
    /** Home에 닿은 때와 나가겠다고 한 번 누른 때 */
    val arrived = remember { longArrayOf(0, 0) }
    fun clockNow() = android.os.SystemClock.uptimeMillis()
    /** 바탕의 뒤로. 온 길이 없으면 그 탭의 첫 화면, 다음은 Home, Home에서는 두 번 눌러 나간다 */
    /** 위에 열린 것 하나를 닫는다 */
    fun shut() { if (s.sheet == null && s.finder == null && !s.writing && s.setting == null && s.tab == 4 && ie.layered) ie.back() else s.back() }
    fun goBack() {
        val moving = notes.busy && s.tab == 2 || notes.reader.busy && s.tab == 3
        if (covered(s, ie)) { shut(); return }
        if (moving) return
        if (s.tab == 1 && s.find == null && s.mode == Mode.YEAR && !s.timeline && !s.workOpen && s.board == null) { s.back(); return }
        val to = trail.pop(); val was = s.tab
        when {
            to != null -> kr.itda.ui.restore(to, s, notes, ie)
            s.back() -> trail.restart()
            s.tab == 4 && ie.back() -> trail.restart()
            s.tab == 2 && notes.editingBook -> { trail.restart(); notes.close() }
            s.tab == 3 && !notes.reader.home -> { trail.restart(); notes.reader.toHome() }
            s.tab != 0 -> { trail.restart(); s.tab = 0 }
            // 빠르게 여러 번 눌러 Home에 막 닿았으면 나가지 않는다
            clockNow() - arrived[0] < 600 -> {}
            clockNow() - arrived[1] < 2000 -> { arrived[1] = 0; s.notice = null; exit() }
            else -> { arrived[1] = clockNow(); s.notice = kr.itda.ui.cal.Notice("한 번 더 누르면 나가요") }
        }
        if (was != 0 && s.tab == 0) arrived[0] = clockNow()
    }
    // 일정 쪽에서 보는 서재와, 공책에서 일정 쪽으로 나가는 문
    val shelf by notes.books.seen(null)
    fun shelfName(id: String) = shelf?.firstOrNull { it.id == id }?.displayTitle.orEmpty()
    /** 프로젝트를 보고 있으면 노트와 문서를 그 책상에서 편다 */
    val project = tab == 4 && ie.id != null
    fun toNotes(event: String? = null, note: String? = null, go: () -> Unit) { if (s.tab == 4 && ie.id != null) { s.sheet = null; ie.turnDesk(true); if (ie.now?.desk?.doc == null || !notes.reader.both) ie.noteOnly = true; go(); return }
        s.sheet = null; s.watching = if (event != null && note != null) event to note else null; s.tab = 2; go() }
    /** 교재는 Viewer에서 연다. 닫으면 온 곳으로 돌아간다 */
    fun toViewer(note: String, page: String? = null, area: String? = null, event: String? = null) {
        if (s.tab == 4 && ie.id != null) { s.sheet = null; ie.spread(notes, note, true, shelfName(note), page, area); return }
        s.tab = 3
        s.sheet = null; s.timeline = false; if (event != null) s.reading = event to note
        notes.reader.open(note, page, area)
    }
    val editing = tab == 2 && notes.editingBook
    val viewing = tab == 3 && !notes.reader.home
    /** 책상에 편 것. 펴 둔 동안 Note와 Viewer 탭의 같은 화면은 그리지 않는다 */
    val desking = project && ie.deskOn
    val deskNote = desking && notes.editingBook; val deskDoc = desking && !notes.reader.home
    // 같은 교재를 Note와 Viewer에서 번갈아 고쳐도 나중 것이 앞의 것을 덮지 않는다
    var before by remember { mutableIntStateOf(tab) }
    val at = if (tab == 3 || desking) 3 else tab
    LaunchedEffect(at) { val was = before; before = at; if (was == 3 && at != 3) notes.reader.leaveScreen() else if (at == 3) notes.reader.arriveScreen() }
    var wasEditing by remember { mutableStateOf(false) }
    LaunchedEffect(notes.editingBook) { if (wasEditing && !notes.editingBook) { s.watching = null; s.finder = null; s.side = null; s.written = null }; wasEditing = notes.editingBook }
    LaunchedEffect(notes) { delay(700); notes.warm() }
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    LaunchedEffect(tab) { focus.clearFocus() }
    val texts by notes.textbooks.seen(emptyList())
    val doors = remember(s, notes, texts) { NoteDoors({ if (it in texts) toViewer(it) else toNotes { notes.openBook(it) } }, { e, n -> if (n in texts) toViewer(n, event = e) else toNotes(e, n) { notes.openBook(n) } }, { toNotes { notes.quickNote() } }, { toNotes { notes.creating = true } }, { viewer, id -> if (viewer) { s.tab = 3; notes.reader.toHome(); notes.reader.folder = id } else toNotes { notes.close(); notes.enter(id) } }) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val words by notes.firstWords.seen(emptyMap())
    val books = remember(shelf, texts, words, s) {
        val all = shelf?.associateBy { it.id }; val pdfs = texts.toSet()
        Books(notes, all, words, pdfs, { x ->
            if (x.photo) { s.sheet = Sheet.Photo(x); return@Books }
            if (x.linkId != null) { s.url(x.linkId)?.let { s.sheet = null; kr.itda.ui.openLink(context, it.url) } ?: run { s.notice = kr.itda.ui.cal.Notice("링크를 뺐어요") }; return@Books }
            val gone = all?.get(x.noteId).let { it == null || it.trashed }
            if (gone && x.area != null && x.picture(context).exists()) s.sheet = Sheet.Kept(x)
            else if (gone) s.notice = kr.itda.ui.cal.Notice(if (all?.get(x.noteId)?.trashed == true) "책장 휴지통에 있어요. 복원하면 다시 열려요" else "원본이 없어요")
            else if (x.noteId in pdfs) toViewer(x.noteId, x.pageId, x.area, x.eventId)
            else toNotes(x.eventId, x.noteId) { if (notes.editingBook) notes.openSoon(x.noteId, x.pageId) else notes.openBook(x.noteId, x.pageId) }
        }, { s.memo(it) }, { s.url(it) }) { e ->
            // 이어 둔 공책, 같은 이름의 공책, 새 공책 차례로 찾는다
            val tied = s.links.filter { it.eventId == e.id && !it.textbook }.mapNotNull { x -> all?.get(x.noteId)?.takeIf { !it.trashed } }.maxByOrNull { it.updatedAt }
            val same = all?.values?.filter { !it.trashed && it.title == e.name && it.id !in pdfs }?.maxByOrNull { it.updatedAt }
            val book = tied ?: same
            if (book != null) toNotes(e.id, book.id) { notes.openBook(book.id) }
            else if (all != null) toNotes(null, null) { s.watching = e.id to notes.startBook(e.name) }
        }
    }
    val leave by androidx.compose.runtime.rememberUpdatedState { goBack() }
    val outside = remember(s, notes) {
        Outside({ l, cut -> notes.keepNew(); if (l.isNotEmpty()) s.sheet = Sheet.PlaceBook(l.map { it.tie() }, cut) }, { note, page ->
            val at = s.places(note, page)
            if (at.isEmpty()) null else Tied(if (at.size > 1) "${at.size}곳" else s.placeName(at[0]), at.size) { if (at.size > 1) s.sheet = Sheet.Where(at) else s.goTo(at[0]) }
        }, { note -> s.places(note).map(s::placeName).distinct() },
            flow = { text, x -> if (text.isEmpty()) s.notice = kr.itda.ui.cal.Notice("번호나 체크 목록을 쓰면 flow로 넣을 수 있어요") else { notes.keepNew(); s.sheet = Sheet.FlowInto(text, x.tie()) } },
            day = { note, edited -> s.noteDay(note, edited) },
            calendar = { s.finder = it },
            lines = { x -> s.newLines(x).size },
            addLines = { x -> notes.keepNew(); s.page = x; s.sheet = Sheet.Lines(x.material.noteId) },
            side = { x -> kr.itda.ui.cal.NoteSide(s, x) },
            hint = { x -> val d = s.sideDay(x); val next = if (d == s.today) kr.itda.core.nextToday(s.events, s.today, s.minute) else null
                kr.ocrnote.ui.note.SideHint(s.on(d).none { !it.holiday }, next?.let { kr.itda.core.clock(it.start) }, next != null && next.start <= s.minute) },
            read = { n, page, area -> toViewer(n, page, area) },
            write = { n, page -> toNotes { notes.openSoon(n, page) } },
            say = { t, go, undo -> s.notice = kr.itda.ui.cal.Notice(t, go, undo) },
            parts = { n, page -> s.parts(n, page).map { k ->
                // 한 일정에만 이은 부분은 바로 그 일정으로 간다. 여러 곳이면 쓰는 곳들을 보인다
                val one = if (k.here == null && k.count == 1) s.mates(k.hub).firstOrNull()?.takeIf { it.to == null } else null
                kr.ocrnote.ui.note.TiedPart(k.area!!, one?.let(s::placeName) ?: "${k.count}곳", k.count) { if (one != null) s.goTo(one) else s.sheet = Sheet.Knot(k.hub, k.here?.id, k.here?.to ?: k.hub.place) } } },
            today = { s.booksToday().map { x -> kr.ocrnote.ui.note.TodayBook(x.noteId, x.pageId, x.title, s.event(x.eventId)?.let { e -> if (e.allDay) e.name else "${kr.itda.core.clock(e.start)} ${e.name}" } ?: "오늘 날짜에 이음") { toViewer(x.noteId, x.pageId, x.area, x.eventId) } } },
            leave = { leave() },
            find = { s.startFinding() },
            board = { if (s.tab == 4 && ie.id != null) { m, text -> val pl = m.tie().place; ie.place(listOf(if (text.isEmpty()) kr.itda.core.Thing.page(pl) else kr.itda.core.Thing.quote(text, pl)), ties = false); s.notice = kr.itda.ui.cal.Notice("판에 놓았어요", if (ie.tapped != null && notes.reader.both) null else "판 보기" to { ie.turnDesk(false) }) { ie.undo() } } else null },
            knots = { n -> s.knots(n).size },
            list = { n, text -> s.sheet = Sheet.Knots(n, text) },
            quick = { l ->
                val e = s.event(s.watching?.takeIf { w -> l.any { it.noteId == w.second } }?.first)
                if (e == null || s.links.any { it.eventId == e.id && it.noteId == s.watching?.second }) null
                else e.name to { notes.keepNew(); s.sheet = Sheet.PlaceBook(l.sortedBy { it.pageId == null }.map { it.tie() }, to = kr.itda.ui.cal.Target(e.id)) }
            },
            settle = { from, to -> s.settle(to.tie(), from.tie().place) },
            forms = kr.ocrnote.ui.note.Forms(s::nextUse, s::useOfCopy, s::uses, { u, form, copy -> s.tieCopy(u, form, copy.tie()) }, { copy, form -> s.untieCopy(copy, form.tie()) }))
    }
    // 사진을 고르는 동안 앱이 새로 떠도 어디에 이을지 남아 있게 한다
    var photoFor by rememberSaveable { mutableStateOf<String?>(null) }
    val saving = rememberCoroutineScope()
    val pick = rememberPhotoPick({ s.notice = kr.itda.ui.cal.Notice(it) }) { l ->
        val to = photoFor ?: return@rememberPhotoPick; photoFor = null
        val t = if (to.startsWith("d")) kr.itda.ui.cal.Target(day = LocalDate.ofEpochDay(to.drop(1).toLong())) else kr.itda.ui.cal.Target(to.drop(1))
        saving.launch {
            val now = System.currentTimeMillis()
            val made = l.mapIndexedNotNull { i, uri ->
                val x = kr.itda.core.Tie(java.util.UUID.randomUUID().toString(), kr.itda.core.Tie.PHOTO + java.util.UUID.randomUUID(), null, 0, "${s.today.monthValue}월 ${s.today.dayOfMonth}일에 넣은 사진", false, now + i)
                x.takeIf { savePhoto(context, uri, x.picture(context)) }
            }
            s.tiePhotos(made, t)
            if (made.size < l.size) s.notice = kr.itda.ui.cal.Notice(if (made.isEmpty()) "사진을 넣지 못했어요" else "${l.size}장 가운데 ${made.size}장만 넣었어요")
        }
    }
    val drawer = shelfDrawer ?: rememberPhotoDrawer(); val origins = remember { PhotoOrigins(context) }
    /** 일정이나 날에 사진을 넣는 서랍. 넣은 것은 복사본이고 서랍은 열려 있다 */
    fun gallery(t: kr.itda.ui.cal.Target) = drawer.show(DrawerPlace("tie ${t.eventId ?: t.day}", s.event(t.eventId)?.name?.ifBlank { null } ?: t.day?.let { "${it.monthValue}월 ${it.dayOfMonth}일" } ?: "일정",
        has = { x -> s.ties(t).any { it is kr.itda.core.Tie && it.photo && origins.of(it.noteId) == x.key } }) { shots, _ ->
        val now = System.currentTimeMillis()
        val made = shots.mapIndexedNotNull { i, shot ->
            val x = kr.itda.core.Tie(java.util.UUID.randomUUID().toString(), kr.itda.core.Tie.PHOTO + java.util.UUID.randomUUID(), null, 0, "${s.today.monthValue}월 ${s.today.dayOfMonth}일에 넣은 사진", false, now + i)
            val ok = if (shot.whole) savePhoto(context, shot.photo.uri, x.picture(context)) else runCatching { savePhoto(drawer.shelf.bytes(shot), x.picture(context)) }.getOrDefault(false)
            x.takeIf { ok }?.also { origins.put(it.noteId, shot.photo) }
        }
        s.tiePhotos(made, t)
        if (made.size < shots.size) s.notice = kr.itda.ui.cal.Notice(if (made.isEmpty()) "사진을 넣지 못했어요" else "${shots.size}장 가운데 ${made.size}장만 넣었어요")
        made.isNotEmpty()
    })
    /** 이음판에 사진을 놓는 서랍. 넣은 것은 복사본이다 */
    fun shoot() { ie.panel = null; ie.tall = false; ie.tying = null; ie.pick = emptyList(); drawer.show(DrawerPlace("ieum ${ie.id}", ie.now?.name ?: "이음", rail = { kr.itda.ui.ieum.SourceRail(ie, kr.itda.ui.ieum.Source.PHOTO, { x -> if (x != kr.itda.ui.ieum.Source.PHOTO) { drawer.close(); ie.panel = x } }) }, has = { x -> ie.now?.things?.values?.any { it.kind == kr.itda.core.ThingKind.PHOTO && it.ref?.let(origins::of) == x.key } == true }) { shots, _ ->
        val made = shots.mapNotNull { shot ->
            val id = java.util.UUID.randomUUID().toString(); val x = kr.itda.core.Tie(id, kr.itda.core.Tie.PHOTO + id, null, 0, "", false, 0); val f = x.picture(context)
            val ok = if (shot.whole) savePhoto(context, shot.photo.uri, f) else runCatching { savePhoto(drawer.shelf.bytes(shot), f) }.getOrDefault(false)
            if (!ok) null else { origins.put(x.noteId, shot.photo); kr.itda.core.Thing("photo:$id", kr.itda.core.ThingKind.PHOTO, "", x.noteId, ratio = withContext(Dispatchers.IO) { kr.itda.ui.ieum.ratioOf(f) }) }
        }
        ie.place(made)
        if (made.size < shots.size) s.notice = kr.itda.ui.cal.Notice(if (made.isEmpty()) "사진을 넣지 못했어요" else "${shots.size}장 가운데 ${made.size}장만 넣었어요")
        made.isNotEmpty()
    }) }
    // 넣기와 사진 서랍은 하나만 열린다
    LaunchedEffect(ie.panel) { if (ie.panel != null && drawer.place?.key?.startsWith("ieum") == true) drawer.close() }
    LaunchedEffect(tab, ie.id) { if (drawer.place?.key?.startsWith("ieum") == true && (tab != 4 || drawer.place?.key != "ieum ${ie.id}")) drawer.close() }
    SideEffect {
        ie.photoRatio = { x -> kr.itda.ui.ieum.ratioOf(x.picture(context)) }
        ie.goTo = { t -> when (t.kind) {
            kr.itda.core.ThingKind.EVENT -> if (s.event(t.ref) != null) s.sheet = Sheet.Card(t.ref!!)
            kr.itda.core.ThingKind.TODO -> s.todo(t.ref)?.let { s.sheet = Sheet.TodoEdit(it.id) }
            kr.itda.core.ThingKind.MEMO -> if (t.own) ie.naming = t.id else s.memo(t.ref)?.let { s.sheet = Sheet.MemoEdit(it.id) }
            kr.itda.core.ThingKind.SIGHT -> s.sheet = Sheet.Album(open = t.ref)
            kr.itda.core.ThingKind.DATE -> runCatching { LocalDate.parse(t.ref) }.getOrNull()?.let { s.sheet = null; s.tab = 1; s.openDay(it, true) }
            kr.itda.core.ThingKind.WORK -> s.records.firstOrNull { it.id == t.ref }?.let { s.sheet = Sheet.Work(it.day) }
            kr.itda.core.ThingKind.PHOTO, kr.itda.core.ThingKind.CLIP -> ie.see(t)
            else -> if (t.web) { val u = t.ref; s.sheet = null; s.tab = 4; if (ie.id == null) ie.live.firstOrNull { it.holds(t.id) }?.let { ie.open(it.id) }; ie.url = u; ie.mapOn = false; ie.sel = null; ie.panel = kr.itda.ui.ieum.Source.NET } else t.place?.let { books.open(it.tie()) }
        } }
    }
    val photos: (kr.itda.ui.cal.Target, Boolean) -> Unit = { t, scan -> if (scan) { photoFor = t.eventId?.let { "e$it" } ?: "d${t.day!!.toEpochDay()}"; pick.scan() } else gallery(t) }
    /** 명소에 사진을 손으로 넣는 서랍. 사진은 베끼지 않고 가리키기만 한다 */
    val sights = kr.itda.ui.home.LocalSights.current; val finder = kr.itda.ui.home.LocalFinder.current
    val sightPhotos: (kr.itda.core.Scene) -> Unit = { x -> if (sights != null && finder != null) drawer.show(DrawerPlace("sight ${x.key}", x.name, has = { finder.has(x.key, it) }) { shots, _ -> val n = finder.add(sights, x.key, shots.map { it.photo }); if (n == 0) s.notice = kr.itda.ui.cal.Notice(if (shots.all { it.photo.id == 0L }) "사진 보기를 허용해야 넣을 수 있어요" else "이미 있는 사진이에요"); n > 0 }) }
    // 부분을 이으면 그 그림도 저장한다. 원본이 없어져도 이음에 남는다. 공책은 고친 뒤 닫으면 새로 뜬다
    LaunchedEffect(s.links, shelf, editing || viewing || desking) {
        val all = shelf?.associateBy { it.id } ?: return@LaunchedEffect
        for (x in s.links.filter { it.area != null }.distinctBy { Triple(it.noteId, it.pageId, it.area) }) {
            val note = all[x.noteId]?.takeIf { !it.trashed } ?: continue
            val f = x.picture(context); val has = withContext(Dispatchers.IO) { f.lastModified() }
            if (has == 0L || has < note.updatedAt && !editing && !viewing && !desking) notes.savePart(x.noteId, x.pageId!!, x.area!!, f)
        }
    }
    LaunchedEffect(s.opening, books) { val x = s.opening ?: return@LaunchedEffect; if (books.all != null) { s.opening = null; books.open(x.tie()) } }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (!ok) s.notice = kr.itda.ui.cal.Notice("휴대폰 설정에서 it:da 알림을 켜야 알림이 와요") }
    val askNotify: () -> Unit = { if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) ask.launch(Manifest.permission.POST_NOTIFICATIONS) }
    LifecycleResumeEffect(Unit) { s.tick(time()); onPauseOrDispose { } }
    LaunchedEffect(Unit) { while (true) { delay(60_000 - System.currentTimeMillis() % 60_000); s.tick(time()) } }
    LaunchedEffect(s.notice) { if (s.notice != null) { delay(5000); s.notice = null } }
    // 어디서든 바탕의 뒤로는 온 길을 되짚는다. 열린 창이 있으면 그것부터 닫는다
    LaunchedEffect(s, notes) { androidx.compose.runtime.snapshotFlow { spot(s, notes, ie) }.collect { if (it != null) trail.seen(it) } }
    LaunchedEffect(trail.aim) { if (trail.aim != null) { delay(4000); trail.aim = null } }
    BackHandler { goBack() }
    // 창이 열릴 때마다 새로 붙어서 뒤에 있는 화면보다 먼저 듣는다
    if (open || covered(s, ie)) BackHandler { if (open) open = false else shut() }
    val deep = editing || viewing || tab == 4 && (ie.id != null || ie.going || ie.linking) || s.timeline && tab != 2 || s.workOpen && tab == 1 || tab == 2 && (notes.folder != null || notes.desk?.viewer == false) || tab == 3 && (notes.reader.folder != null || notes.desk?.viewer == true)
    val before1 = trail.past.lastOrNull()?.tab
    /** 다른 탭에서 왔으면 그 이름을 적는다. 쓰거나 읽는 화면에는 화살표만 둔다 */
    val backTo = before1?.takeIf { it != tab && !editing && !viewing && !deep }
    val canBack = deep || before1 != null
    // 휴대폰에서 문서에 쓰는 동안에는 뒤로 대신 ✓로 펜을 놓는다
    val barBack = canBack && !(viewing && notes.reader.holding)
    val backRoom = if (!barBack) 0.dp else if (backTo == null) 46.dp else 46.dp + listOf(48, 72, 38, 56, 40)[backTo].dp
    val dispatcher = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher

    // 넣던 화면을 떠나면 서랍도 닫는다
    LaunchedEffect(s.sheet) { if (s.sheet != null && s.sheet !is kr.itda.ui.cal.Sheet.Attach && drawer.place?.key?.startsWith("tie") == true) drawer.close() }
    LaunchedEffect(tab, editing, viewing) { if (drawer.place?.key?.startsWith("tie") == true) drawer.close() }
    DrawerHost(drawer, Modifier.fillMaxSize().background(p.bg).windowInsetsPadding(WindowInsets.safeDrawing)) { BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 600.dp
        // 탭 다섯을 늘 펼쳐 두기에 좁으면 휴대폰처럼 접는다
        val spacious = maxWidth >= 720.dp
        val low = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 480
        // 키보드가 올라와 세로가 좁아지면, 글을 쓰는 동안 위의 줄을 접고 쓰는 자리에 내준다
        // 오르내리는 도중에 바뀌지 않게 키보드가 다 올라왔을 때의 자리로 정한다
        val keyboard = WindowInsets.imeAnimationTarget.getBottom(LocalDensity.current)
        val short = keyboard > 0 && with(LocalDensity.current) { (androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.height - keyboard).toDp() } < if (wide && !low) 500.dp else 640.dp
        val fold = short && s.sheet == null && !s.writing && (editing && notes.typing || viewing && notes.reader.folds || project && ie.naming == null && (if (ie.deskOn) (if (ie.noteOnly) notes.typing else notes.reader.folds || ie.panel != null) else ie.panel != null))
        val space = kr.itda.ui.Space(low, short, fold)
        // 눕힌 휴대폰의 책상에서는 맨 윗줄을 책상의 줄과 합친다
        val shaping = s.homeEdit && tab == 0
        val bare = shaping || fold || low && wide && desking || low && short && project || project && !ie.deskOn && !ie.mapOn && ie.full
        val links = remember(s) { object : kr.itda.ui.LinkShelf {
            override fun has(url: String) = s.kept(url) != null
            override fun keep(url: String, name: String) { val had = s.kept(url); s.sheet = if (had != null) Sheet.LinkMenu(had.id) else Sheet.LinkKept(s.keepUrl(name, url).id) }
        } }
        CompositionLocalProvider(kr.itda.ui.LocalSpace provides space, LocalBooks provides books, LocalOutside provides outside, kr.itda.ui.home.LocalSightPhotos provides sightPhotos, LocalBarBack provides barBack, kr.itda.ui.cal.LocalPhotos provides photos, kr.itda.ui.cal.LocalAsk provides askNotify, kr.itda.ui.ieum.LocalIeum provides ie, kr.itda.ui.LocalLinkShelf provides links, kr.itda.ui.home.LocalDoors provides doors) {
        val room by androidx.compose.animation.core.animateDpAsState(if (open && !spacious) kr.itda.ui.TabsRoom else 0.dp, tween(300, easing = Ease), label = "tabs")
        val whole = desking && (if (ie.noteOnly) notes.editingBook && notes.full else !notes.reader.home && ie.now?.desk?.doc != null && notes.reader.full)
        // 엄지 버튼. 쓰거나 읽는 동안, 글자판이 올라왔을 때, 다른 창이 떠 있을 때는 숨는다
        val hide = with(LocalDensity.current) { val far = 28.dp.toPx(); remember { kr.itda.ui.ThumbHide(far) } }
        LaunchedEffect(tab, notes.folder, notes.reader.folder, s.home, s.mode, s.timeline) { hide.show() }
        Box(Modifier.padding(top = if (editing || viewing || whole || bare) 0.dp else 64.dp).fillMaxSize().nestedScroll(hide).offset { androidx.compose.ui.unit.IntOffset(0, room.roundToPx()) }.then(if (open && !spacious) Modifier.pointerInput(Unit) {
            // 펼친 메인탭 바깥을 누르면 접기만 한다
            awaitPointerEventScope { while (true) { val e = awaitPointerEvent(PointerEventPass.Initial); if (e.changes.any { it.changedToDown() }) open = false; e.changes.forEach { it.consume() } } }
        } else Modifier)) {
            // 다녀온 탭은 살려 둔다. 쓰거나 읽는 화면은 떠나면 닫는다
            val been = remember { mutableStateListOf<Int>() }
            LaunchedEffect(tab) { if (tab !in been) been += tab }
            for (i in 0..4) if (i == tab || i in been && !(i == 2 && notes.editingBook) && !(i == 3 && !notes.reader.home)) key(i) { kr.itda.ui.Kept(i == tab) { when (i) { 0 -> HomeScreen(s, notes, doors); 1 -> CalendarScreen(s); 2 -> CompositionLocalProvider(LocalBarRoom provides if (editing) (if (spacious) 302.dp else 52.dp) + backRoom else 0.dp, LocalBarOpen provides (open && !spacious)) { OcrNoteTheme(p.dark) { NotesScreen(notes) } }; 4 -> if (project && ie.deskOn) kr.itda.ui.ieum.DeskScreen(ie, notes, wide, notes.boardPen, { shoot() }, { OcrNoteTheme(p.dark) { kr.ocrnote.ui.note.ViewerScreen(notes.reader, wide) } }) { OcrNoteTheme(p.dark) { NotesScreen(notes) } } else kr.itda.ui.ieum.IeumScreen(ie, notes.boardPen) { shoot() }; else -> CompositionLocalProvider(LocalBarRoom provides (if (spacious) 302.dp else 52.dp) + backRoom, LocalBarOpen provides (open && !spacious)) { OcrNoteTheme(p.dark) { kr.ocrnote.ui.note.ViewerScreen(notes.reader, wide) } } } } }
            AnimatedVisibility(s.timeline && tab != 2, enter = slideInHorizontally(tween(300, easing = Ease)) { it }, exit = slideOutHorizontally(tween(300, easing = Ease)) { it }) { Timeline(s) }
            AnimatedVisibility(s.workOpen && tab == 1, enter = slideInHorizontally(tween(300, easing = Ease)) { it }, exit = slideOutHorizontally(tween(300, easing = Ease)) { it }) { kr.itda.ui.cal.WorkScreen(s) }
        }
        if (!(whole || bare || editing && notes.full || viewing && notes.reader.full)) MainBar(tab, s.prefs.order, open, spacious, s.today, { open = it }, { s.timeline = false; s.workOpen = false; s.board = null; trail.restart(); s.tab = it }, !editing && !viewing, title = if (tab == 4) ie.now?.let { x -> x.name to { s.sheet = ie.trip?.let { Sheet.TripEdit(it.id) } ?: kr.itda.ui.cal.Sheet.IeumName(x.id) } } else null, under = if (tab == 4 && maxWidth < 840.dp) ie.trip?.let { kr.itda.ui.ieum.tripWord(ie, it) } else null, back = if (barBack) ({ BackTile("뒤로", p.tabs[tab], p.tabsB[tab], to = backTo?.let { kr.itda.ui.TabNames[it] }) { dispatcher?.onBackPressed() } }) else null, room = backRoom) {
            if (tab == 0 && !(open && !spacious)) { IconTap(Glyph.FIND, "찾기") { s.startFinding() }; IconTap(Glyph.ADD, "추가", size = 24.dp) { s.sheet = Sheet.Add(s.home) }; IconTap(Glyph.GEAR, "설정", box = 44.dp) { s.setting = SetTab.ALL } }
            if (tab == 1 && !(open && !spacious)) {
                Box(Modifier.height(48.dp).tap { s.goToday() }.padding(horizontal = 12.dp), Alignment.Center) { T("오늘", 14.sp, color = p.cal, weight = FontWeight.Medium) }
                IconTap(Glyph.FIND, "찾기", box = 44.dp) { s.startFinding() }
                IconTap(Glyph.GEAR, "보기 설정", box = 44.dp) { s.settingsOpen = !s.settingsOpen }
            }
            if (tab == 4 && (spacious || !project) && !(open && !spacious)) IconTap(Glyph.FIND, "찾기", box = 44.dp) { s.startFinding() }
            if (project && !(open && !spacious)) {
                // 휴대폰의 판에서는 아래 줄에 책상으로 가는 단추가 있다
                if (!ie.quiet && ie.trip == null && (wide || ie.deskOn || ie.mapOn)) kr.itda.ui.Pair2(listOf(true to "책상", false to "판"), ie.deskOn, p.tabs[4], Modifier.padding(end = 4.dp)) { ie.turnDesk(it) }
                if (ie.deskOn) { IconTap(Glyph.MORE, "이음 더 보기", size = 20.dp, box = 44.dp) { s.sheet = Sheet.IeumMenu(ie.id!!) }; return@MainBar }
                if (ie.trip == null || ie.tour != kr.itda.ui.ieum.Tour.PAST) { if (spacious || ie.canUndo) IconTap(Glyph.UNDO, "되돌리기", size = 20.dp, box = 44.dp, color = if (ie.canUndo) p.ink else p.mut.copy(alpha = .4f)) { if (ie.canUndo) ie.undo() }
                if (spacious || ie.canRedo) IconTap(Glyph.REDO, "다시 하기", size = 20.dp, box = 44.dp, color = if (ie.canRedo) p.ink else p.mut.copy(alpha = .4f)) { if (ie.canRedo) ie.redo() } }
                IconTap(Glyph.MORE, "이음 더 보기", size = 20.dp, box = 44.dp) { s.sheet = Sheet.IeumMenu(ie.id!!) }
            }
            if (tab == 2 && !editing || tab == 3 && !viewing || tab == 4 && ie.id == null) { if (!(open && !spacious)) IconTap(Glyph.GEAR, "설정", box = 44.dp) { s.setting = SetTab.entries[tab + 1] } }
        }
        val go: (Int) -> Unit = { s.timeline = false; s.workOpen = false; s.board = null; trail.restart(); s.tab = it }
        if (s.prefs.thumb != kr.itda.data.Thumb.OFF) kr.itda.ui.ThumbFan(tab, s.prefs.order, s.prefs.thumb == kr.itda.data.Thumb.LEFT, !hide.hidden && keyboard == 0 && !editing && !viewing && !project && !desking && !open && s.board == null && s.find == null && s.finder == null && !shaping && !s.writing && s.setting == null && s.sheet == null && !s.dayCard && drawer.place == null, s.today, go)
        if (keyboard == 0 && (editing || viewing && !notes.reader.full)) kr.itda.ui.ieum.PageTies(ie, (if (viewing) notes.reader.bookId else notes.openId).orEmpty(), if (viewing) notes.reader.here else notes.here, if (viewing) kr.itda.ui.ieum.TieAt.VIEW else kr.itda.ui.ieum.TieAt.NOTE, wide, Modifier.align(Alignment.BottomStart).padding(start = 14.dp, end = 14.dp, bottom = if (wide) 14.dp else 84.dp))
        if (tab < 2) s.board?.let { id -> key(id) { kr.itda.ui.cal.BoardView(s, id, wide) } }
        AnimatedVisibility(s.find != null, enter = androidx.compose.animation.fadeIn(tween(160)), exit = androidx.compose.animation.fadeOut(tween(140))) {
            var from by remember { mutableIntStateOf(s.find ?: 0) }; s.find?.let { from = it }
            kr.itda.ui.FindScreen(s, books, from, { goBack() }) { x, hit, word ->
                if (x.kind == kr.itda.core.FindKind.LINK) { s.url(x.id)?.let { kr.itda.ui.openLink(context, it.url) }; return@FindScreen }
                if (x.kind != kr.itda.core.FindKind.NOTE && x.kind != kr.itda.core.FindKind.DOC) { s.showFound(x); return@FindScreen }
                s.find = null; val doc = x.id in texts; s.timeline = false; s.watching = null; s.sheet = null; s.tab = if (doc) 3 else 2
                notes.openHit(x.id, doc, hit, word)
            }
        }
        BookFinder(s, wide) { d ->
            // 만들면서 그 날짜에 잇는다. 빈 채로 닫아도 남는다
            val title = "${d.monthValue}월 ${d.dayOfMonth}일"
            toNotes { val id = notes.startBook(title); notes.keepNew(); s.written = id to d; s.side = null; s.finder = null
                s.tie(kr.itda.core.Tie(java.util.UUID.randomUUID().toString(), id, null, 0, title, false, System.currentTimeMillis()), kr.itda.ui.cal.Target(day = d)) }
        }
        if (tab < 2) kr.itda.ui.cal.DayCardHost(s)
        // 일정 창
        var last by remember { mutableStateOf<Any?>(null) }
        (s.draft ?: s.work ?: s.task)?.let { last = it }; val writing = s.writing
        if (wide && writing) Box(Modifier.fillMaxSize().background(Color(0x55000000)).tap("닫기") { s.closeDraft() })
        AnimatedVisibility(writing, Modifier.align(Alignment.Center), slideInVertically(tween(350, easing = Ease)) { it }, slideOutVertically(tween(280, easing = Ease)) { it }) {
            val d = last ?: return@AnimatedVisibility
            Box(if (wide) Modifier.widthIn(max = if (low) 860.dp else 460.dp).heightIn(max = 760.dp).padding(vertical = if (low || short) 4.dp else 16.dp).clip(RoundedCornerShape(24.dp)).hold() else Modifier.fillMaxSize()) {
                if (d is kr.itda.ui.cal.Draft) EventSheet(s, d, WindowInsets.isImeVisible, askNotify) else if (d is kr.itda.ui.cal.WorkDraft) kr.itda.ui.cal.WorkEntry(s, d, WindowInsets.isImeVisible) else if (d is kr.itda.ui.cal.TodoDraft) kr.itda.ui.cal.TodoEntry(s, d, WindowInsets.isImeVisible)
            }
        }
        AnimatedVisibility(s.setting != null, enter = slideInHorizontally(tween(260, easing = Ease)) { it }, exit = slideOutHorizontally(tween(240, easing = Ease)) { it }) { kr.itda.ui.settings.SettingsScreen(s, ie, notes) }
        if (s.setting == null && s.find == null && !s.writing) kr.itda.ui.ieum.ScratchWindow(ie, notes)
        if (ie.pad.ask != null && s.sheet == null) BackHandler { ie.pad.ask = null }
        // 내려가는 동안에도 내용이 남아 있어야 한다
        var sheet by remember { mutableStateOf(s.sheet) }
        // 여행에서 연 창을 닫으면 여행으로 돌아온다. 다른 화면으로 갔으면 돌아오지 않는다. 빈 메모를 치우며 창이 닫혀도 돌아오게 잠깐 더 둔다
        LaunchedEffect(s.sheet, s.writing) { val (at, r) = s.rest ?: return@LaunchedEffect; if (s.sheet == r) { delay(300); s.rest = null } else if (s.sheet == null) { if (s.writing || s.tab != at || s.timeline || s.board != null || s.dayOpen) s.rest = null else s.sheet = r } }
        s.sheet?.let { sheet = it }
        BottomSheet(s.sheet != null, { s.sheet = null }, if (sheet is Sheet.Album && kr.itda.ui.home.sided()) 920.dp else 520.dp) { sheet?.let { x -> key(x) { SheetBody(s, x) } } }
        NoticeBar(s, desking)
        OcrNoteTheme(p.dark) { kr.ocrnote.ui.note.FolderSaveHost(notes) }
        }
    } }
}
