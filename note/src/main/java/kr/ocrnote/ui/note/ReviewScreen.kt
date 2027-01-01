package kr.ocrnote.ui.note

import android.Manifest
import kr.ocrnote.ui.penDown
import kr.ocrnote.ui.outsideDismiss
import android.app.NotificationManager
import android.app.TimePickerDialog
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import kr.ocrnote.core.note.PaperBox
import kr.ocrnote.core.note.around
import kr.ocrnote.core.note.Recall
import kr.ocrnote.core.note.nextInterval
import kr.ocrnote.data.*
import kr.ocrnote.ui.*

/** [mark]가 있으면 문서에서 칠한 글이다 */
internal data class ReviewContent(val sheet: Sheet, val spot: Flash?, val title: String, val mark: kr.ocrnote.data.Highlight? = null)
internal data class TapeReview(val id: String, val revealed: Boolean)

@Composable
private fun reviewCards(model: NotesModel): List<ReviewCard>? {
    val cards by remember(model, model.autoReview) {
        model.reviews(model.autoReview)
    }.collectAsStateWithLifecycle(null)
    return cards
}

@Composable
internal fun dueReviews(model: NotesModel): List<ReviewCard> {
    var today by remember { mutableLongStateOf(LocalDate.now().toEpochDay()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { today = LocalDate.now().toEpochDay() }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(60_000)
            today = LocalDate.now().toEpochDay()
        }
    }
    return reviewCards(model).orEmpty().filter { it.due <= today }
}

/** 오늘 복습할 것의 수 */
@Composable
fun dueCount(model: NotesModel): Int = dueReviews(model).size

@Composable
internal fun ReviewChoice(model: NotesModel, id: String, dismiss: () -> Unit) {
    val cards = reviewCards(model)
    val selected = cards?.any { it.id == id } == true
    SmallAction(if (selected) "복습에서 빼기" else "복습에 넣기", cards != null && !model.busy) {
        model.reviewAction { it.select(id, !selected) }
        dismiss()
    }
}

@Composable
internal fun ReviewSettings(model: NotesModel) {
    val context = LocalContext.current
    val prefs = context.reviewPrefs
    var minute by remember { mutableIntStateOf(context.reviewMinute) }
    var enabled by remember { mutableStateOf(prefs.getBoolean("notify", false)) }
    val manager = context.getSystemService(NotificationManager::class.java)
    fun setAlarm(on: Boolean) {
        enabled = on
        prefs.edit().putBoolean("notify", on).apply()
        context.scheduleReview()
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { setAlarm(it) }
    SectionTitle("복습 알림")
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(model.autoReview, {
            model.autoReview = it
            prefs.edit().putBoolean("auto", it).apply()
        })
        Text("오답 태그 발췌 자동 등록")
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Switch(enabled, { on ->
            if (on && Build.VERSION.SDK_INT >= 33 && manager?.areNotificationsEnabled() != true)
                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            else setAlarm(on)
        })
        SmallAction("매일 %02d:%02d".format(minute / 60, minute % 60)) {
            object : TimePickerDialog(context, { _, hour, min ->
                minute = hour * 60 + min
                prefs.edit().putInt("minute", minute).apply()
                context.scheduleReview()
            }, minute / 60, minute % 60, true) {
                override fun onTouchEvent(event: android.view.MotionEvent): Boolean =
                    outsideDismiss(event.penDown()) && super.onTouchEvent(event)
            }.show()
        }
    }
    if (!enabled || manager?.areNotificationsEnabled() != true) Muted("책장에만 복습 개수를 표시합니다.")
}

@Composable
internal fun ReviewScreen(model: NotesModel, due: List<ReviewCard>, close: () -> Unit) {
    BackHandler(onBack = close); val outside = LocalOutside.current
    AppBar("오늘 복습 ${due.size}", back = close)
    val card = due.firstOrNull()
    if (card == null) {
        Muted("오늘 남은 복습이 없습니다.", Modifier.padding(16.dp))
        return
    }
    key(card.id) {
        var revealed by rememberSaveable { mutableStateOf(false) }
        val content by produceState<ReviewContent?>(null) { value = model.reviewContent(card) }
        val sheet = content?.sheet
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionTitle(content?.title ?: "복습", 1)
            Panel(Modifier.fillMaxWidth().clickable(enabled = sheet != null) { revealed = !revealed }) {
                BoxWithConstraints(Modifier.fillMaxWidth().heightIn(min = 160.dp).padding(12.dp),
                    contentAlignment = Alignment.Center) {
                    if (sheet == null) Muted("불러오는 중")
                    else if (card.snapshot != null && !revealed) SectionTitle("눌러서 답 보기")
                    else if (content?.mark != null) Around(model, sheet, content!!.mark!!, minOf(maxWidth, 640.dp), revealed)
                    else {
                        val width = minOf(maxWidth, 420.dp * (sheet.page.width / sheet.page.height))
                        PaperSheet(sheet, model, width, preview = true, review = TapeReview(card.id, revealed))
                    }
                }
            }
            if (!revealed && card.snapshot == null && sheet != null) SmallAction("눌러서 답 보기") { revealed = true }
            if (revealed && sheet != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Recall.entries.forEach { recall ->
                        ReviewButton(recall, nextInterval(card.days, recall), !model.busy) {
                            val day = LocalDate.now().toEpochDay()
                            model.reviewAction { it.rate(card.id, day, recall) }
                            outside?.say?.invoke("${nextInterval(card.days, recall)}일 뒤에 다시 나와요", null) { model.reviewAction { it.undo(card) } }
                        }
                    }
                }
            }
            if (card.note != null) SmallAction("원래 자리로", sheet != null && !model.busy) {
                val mark = content?.mark
                if (mark != null) outside?.read?.invoke(card.note, card.page, mark.area) else model.go(card.note, card.page, content?.spot)
            } else Muted("원본 없음")
        }
    }
}

/** 칠한 글과 그 둘레. 칠한 글만 가린다 */
@Composable
private fun Around(model: NotesModel, sheet: Sheet, mark: kr.ocrnote.data.Highlight, width: Dp, revealed: Boolean) {
    val page = sheet.page; val b = mark.boxes.around(); val more = page.width * .24f
    val top = (b.y - more).coerceAtLeast(0f); val low = (b.y + b.h + more).coerceAtMost(page.height); val k = width / page.width; val px = with(LocalDensity.current) { k.toPx() }
    Box(Modifier.size(width, k * (low - top)).clipToBounds()) {
        Box(Modifier.wrapContentSize(Alignment.TopStart, true).offset(y = -k * top)) { CompositionLocalProvider(LocalSharp provides PaperBox(0f, top, page.width, low - top)) { PaperSheet(sheet, model, width, preview = true, review = TapeReview(mark.id, false)) } }
        if (!revealed) androidx.compose.foundation.Canvas(Modifier.matchParentSize()) { cover(mark.boxes.map { it.copy(y = it.y - top) }, px, page.width / 360f * px) }
    }
}
