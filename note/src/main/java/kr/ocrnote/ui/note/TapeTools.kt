package kr.ocrnote.ui.note

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlin.math.roundToInt
import kr.itda.ui.*
import kr.ocrnote.core.note.*
import kr.ocrnote.data.*
import kr.ocrnote.ui.PaperColors

/** 꾹 누른 가리개 고치기: 색, 무늬, 복습, 지우기 */
@Composable
internal fun TapeTools(model: NotesModel, sheet: Sheet, tape: Stroke, modifier: Modifier) {
    val p = LocalPalette.current
    fun change(next: Stroke) { if (next != tape) model.changeTape(sheet.page.id, tape, next) }
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(p.sf).pointerInput(Unit) { detectDragGestures { _, _ -> } }.padding(8.dp)) {
        Colors(model.ink, PaperColors.tape, tape.color) { change(tape.copy(color = it)) }
        Washis(tape.points.cover, tape.color) { change(tape.copy(points = tape.points.copy(cover = it))) }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            ReviewChoice(model, tape.id) {}
            TextTap("지우기", Modifier, Glyph.TRASH, color = p.sun) { model.tapeMenu = null; model.changeTape(sheet.page.id, tape, null) }
            TextTap("닫기", Modifier) { model.tapeMenu = null }
        }
        T("양 끝을 끌면 길이가, 가운데를 끌면 자리가 바뀌어요", 12.sp, Modifier.padding(horizontal = 6.dp, vertical = 2.dp), p.mut)
    }
}

/** 고치는 가리개의 테두리와 손잡이. 양 끝은 길이, 가운데는 자리 */
@Composable
internal fun TapeHandles(model: NotesModel, sheet: Sheet, saved: Stroke, scale: PageScale) {
    val p = LocalPalette.current
    val density = LocalDensity.current
    val now by rememberUpdatedState(saved)
    val shown = model.tapeShown?.takeIf { it.id == saved.id } ?: saved
    val b = shown.points.tapeBox(shown.width)
    DisposableEffect(saved.id) { onDispose { model.tapeShown = null } }
    fun dp(v: Float) = with(density) { scale.screen(v).toDp() }
    Box(Modifier.offset { IntOffset(scale.screen(b.x).roundToInt(), scale.screen(b.y).roundToInt()) }.size(dp(b.w), dp(b.h)).border(1.5.dp, p.note, RoundedCornerShape(3.dp)))
    // -1 왼쪽 끝, 0 가운데, 1 오른쪽 끝
    for (side in listOf(0, -1, 1)) key(side) {
        val touch = 44.dp
        val wide = if (side == 0) maxOf(dp(b.w) - 20.dp, 20.dp) else touch
        val high = if (side == 0) maxOf(dp(b.h), touch) else touch
        Box(Modifier.offset {
            val x = scale.screen(when (side) { -1 -> b.x; 1 -> b.x + b.w; else -> b.x + b.w / 2 })
            IntOffset((x - wide.toPx() / 2 + side * 8.dp.toPx()).roundToInt(), (scale.screen(b.y + b.h / 2) - high.toPx() / 2).roundToInt())
        }.size(wide, high).semantics { contentDescription = when (side) { -1 -> "가리개 왼쪽 끝"; 1 -> "가리개 오른쪽 끝"; else -> "가리개 옮기기" } }
            .pointerInput(saved.id, side, scale) {
                var dx = 0f; var dy = 0f
                fun next(): Stroke {
                    val o = now.points.tapeBox(now.width)
                    val page = sheet.page
                    val y = o.y + o.h / 2
                    val points = when (side) {
                        -1 -> now.points.spanTape((o.x + dx).coerceIn(0f, maxOf(0f, o.x + o.w - MIN_TAPE * 2)), o.x + o.w, y)
                        1 -> now.points.spanTape(o.x, (o.x + o.w + dx).coerceIn(o.x + MIN_TAPE * 2, maxOf(page.width, o.x + MIN_TAPE * 2)), y)
                        else -> {
                            val x = (o.x + dx).coerceIn(0f, maxOf(0f, page.width - o.w))
                            now.points.spanTape(x, x + o.w, (y + dy).coerceIn(o.h / 2, maxOf(o.h / 2, page.height - o.h / 2)))
                        }
                    }
                    return now.copy(points = points)
                }
                detectDragGestures(onDragStart = { dx = 0f; dy = 0f }, onDragCancel = { model.tapeShown = null }, onDragEnd = {
                    model.changeTape(sheet.page.id, now, next()); model.tapeShown = null
                }) { change, by ->
                    change.consume()
                    dx += scale.points(by.x); dy += scale.points(by.y)
                    model.tapeShown = next()
                }
            }, Alignment.Center) {
            if (side != 0) Box(Modifier.offset(x = (-side * 8).dp).size(18.dp).background(Color.White, CircleShape).border(2.5.dp, p.note, CircleShape))
        }
    }
}
