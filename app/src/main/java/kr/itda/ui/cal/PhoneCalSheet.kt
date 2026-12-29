package kr.itda.ui.cal

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.itda.core.PhoneCal
import kr.itda.data.PhoneBook
import kr.itda.data.PhoneCalendar
import kr.itda.ui.Glyph
import kr.itda.ui.Icon
import kr.itda.ui.LocalPalette
import kr.itda.ui.Segments
import kr.itda.ui.T
import kr.itda.ui.home.Help
import kr.itda.ui.home.Next
import kr.itda.ui.home.Title

private enum class Span(val label: String, val back: Long, val ahead: Long) { SOON("앞으로 3달", 0, 3), YEAR("앞으로 1년", 0, 12), PAST("지난 1년도", 12, 12) }

/** 삼성 캘린더처럼 휴대폰에 있는 달력의 일정을 베껴 온다. 넣기 전에 몇 개가 들어오는지 먼저 보인다 */
@Composable
fun ColumnScope.PhoneCalSheet(s: CalState) {
    // 단추는 목록이 길어도 늘 아래에 보인다
    var take by remember { mutableStateOf<(() -> Unit)?>(null) }; var foot by remember { mutableStateOf(false) }
    Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()).padding(bottom = 10.dp)) { Pick(s, { foot = it }) { take = it } }
    if (foot) { val p = LocalPalette.current; val go = take
        Box(Modifier.fillMaxWidth().drawBehind { drawLine(p.ln, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) }.padding(top = 6.dp, bottom = 14.dp).alpha(if (go == null) .4f else 1f)) { Wide("가져오기", Glyph.DOWN, true, Modifier.semantics { if (go == null) disabled() }, solid = true) { go?.invoke() } }
    }
}

@Composable
private fun Tick(on: Boolean) { val p = LocalPalette.current; Box(Modifier.size(26.dp).clip(CircleShape).background(if (on) p.cal else p.s2), Alignment.Center) { if (on) Icon(Glyph.OK, 15.dp, p.bg) } }

@Composable
private fun Pick(s: CalState, foot: (Boolean) -> Unit, take: ((() -> Unit)?) -> Unit) {
    val p = LocalPalette.current; val context = LocalContext.current; val phone = remember { PhoneCalendar(context.applicationContext) }
    var ok by remember { mutableStateOf(phone.allowed()) }; var refused by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(RequestPermission()) { ok = it; refused = !it }
    Title("휴대폰 달력 가져오기")
    Help("삼성 캘린더나 구글 캘린더의 일정을 it:da로 베껴 와요. 휴대폰 달력은 읽기만 하고 고치지 않아요.")
    if (!ok) {
        Wide("달력 읽기 허용하기", Glyph.CALENDAR, true, solid = true) { ask.launch(Manifest.permission.READ_CALENDAR) }
        if (refused) { Help("허용하지 않아 읽지 못했어요. 창이 다시 나오지 않으면 앱 설정의 권한에서 캘린더를 허용해 주세요."); Next("앱 설정 열기") { runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }; s.sheet = null } }
        return
    }
    var broken by remember { mutableStateOf(false) }; var books by remember { mutableStateOf<List<PhoneBook>?>(null) }; var on by remember { mutableStateOf(emptySet<Long>()) }
    LaunchedEffect(Unit) { try { val l = phone.books(); on = phone.chosen?.filter { id -> l.any { it.id == id } }?.toSet() ?: l.filter { it.ready == null }.map { it.id }.toSet(); books = l } catch (_: Exception) { broken = true } }
    val l = books
    if (broken) { Help("휴대폰 달력을 읽지 못했어요. 잠시 뒤에 다시 열어 주세요."); return }
    if (l == null) { Help("달력을 읽는 중"); return }
    if (l.isEmpty()) { Help("이 휴대폰에 달력이 없어요. 삼성 캘린더에 일정이 있는지 확인해 주세요."); return }
    LaunchedEffect(Unit) { foot(true) }
    // 공휴일과 절기 달력은 전체 선택에 넣지 않는다. 하나씩 고를 수는 있다
    val own = l.filter { it.ready == null }.map { it.id }.toSet(); val every = own.isNotEmpty() && on.containsAll(own)
    if (own.size > 1) Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).drawBehind { drawLine(p.ln, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) }.toggleable(every, role = Role.Checkbox) { on = if (it) on + own else on - own }.semantics { stateDescription = "${l.size}개 중 ${on.size}개" }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        T("전체 선택", 15.sp, Modifier.weight(1f), weight = FontWeight.Bold); T("${l.size}개 중 ${on.size}개", 13.sp, color = p.mut); Tick(every)
    }
    l.forEach { b ->
        val picked = b.id in on
        Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).toggleable(picked, role = Role.Checkbox) { on = if (it) on + b.id else on - b.id }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Box(Modifier.size(14.dp).clip(CircleShape).background(Color(b.color or 0xFF000000.toInt())))
            Column(Modifier.weight(1f)) { T(b.name, 15.sp, weight = FontWeight.Medium, lines = 1); T(b.ready?.say ?: b.account, 12.sp, color = p.mut, lines = 1) }
            Tick(picked)
        }
    }
    var span by remember { mutableStateOf(Span.YEAR) }; var again by remember { mutableStateOf(false) }
    Segments(Span.entries.map { it to it.label }, span, Modifier.fillMaxWidth().padding(vertical = 8.dp), fill = true) { span = it }
    val plan by produceState<PhoneCal.Plan?>(null, on, span, again, s.events, s.links) {
        value = null; val from = s.today.minusMonths(span.back); val to = s.today.plusMonths(span.ahead)
        try { value = PhoneCal.plan(phone.events(on, from, to), s.events, phone.known, from, to, again, s::holds) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { broken = true }
    }
    val x = plan
    LaunchedEffect(x) { take(x?.takeIf { it.add.isNotEmpty() || it.change.isNotEmpty() || it.gone.isNotEmpty() }?.let { { phone.chosen = on; s.takePhone(it, phone) } }) }
    if (x == null) { Help("일정을 세는 중"); return }
    val say = listOfNotNull("새 일정 ${x.add.size}개".takeIf { x.add.isNotEmpty() }, "바뀐 일정 ${x.change.size}개".takeIf { x.change.isNotEmpty() }, "휴대폰에서 없어진 일정 ${x.gone.size}개".takeIf { x.gone.isNotEmpty() })
    Help(if (say.isEmpty()) (if (on.isEmpty()) "가져올 달력을 골라 주세요." else if (x.same > 0) "이미 모두 들어 있어요." else "이 기간에는 가져올 일정이 없어요.") else say.joinToString(", "))
    if (x.gone.isNotEmpty()) Help("없어진 일정은 it:da에서도 빼요. 메모나 노트를 이어 두었거나 직접 고친 것은 남겨요.")
    if (x.skipped.isNotEmpty() || again) Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(again, role = Role.Checkbox) { again = it }, verticalAlignment = Alignment.CenterVertically) {
        T(if (again) "it:da에서 지운 것도 다시 넣어요" else "전에 it:da에서 지운 ${x.skipped.size}개는 넣지 않아요", 13.sp, Modifier.weight(1f), p.mut); T(if (again) "빼기" else "다시 넣기", 14.sp, color = p.cal, weight = FontWeight.Bold)
    }
}
