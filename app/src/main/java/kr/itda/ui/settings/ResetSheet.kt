package kr.itda.ui.settings

import android.app.ActivityManager
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kr.itda.ui.Glyph
import kr.itda.ui.cal.CalState
import kr.itda.ui.cal.Notice
import kr.itda.ui.cal.Sheet
import kr.itda.ui.cal.Wide
import kr.itda.ui.home.CLEARS
import kr.itda.ui.home.Help
import kr.itda.ui.home.LocalFinder
import kr.itda.ui.home.LocalSights
import kr.itda.ui.home.Next
import kr.itda.ui.home.Title

private enum class Part { PICK, SIGHTS, ALL }

/** 처음부터 다시 쓰기: 풍경첩의 사진 기록만 비우거나 앱을 처음 설치한 때로 돌린다 */
@Composable
fun ColumnScope.ResetSheet(s: CalState, backup: () -> Unit) { var part by remember { mutableStateOf(Part.PICK) }; val v = LocalSights.current; val f = LocalFinder.current; val c = LocalContext.current
    when (part) {
        Part.PICK -> { Title("처음부터 다시 쓰기"); Help("무엇을 비울지 고르세요. 바로 지워지지 않고 한 번 더 물어봐요.")
            if (v != null && f != null) Next("풍경첩에서 사진으로 찾은 기록만") { part = Part.SIGHTS }
            Next("앱 전체") { part = Part.ALL } }
        Part.SIGHTS -> { Title("사진으로 찾은 기록을 비울까요?"); Help(CLEARS); Next("그대로 두기", Glyph.LEFT) { part = Part.PICK }
            Next("비우기", Glyph.TRASH) { f!!.reset(v!!) { undo -> s.sheet = null; s.notice = Notice("찾은 기록을 비웠어요", undo = undo) } } }
        Part.ALL -> { var sure by remember { mutableStateOf(false) }; val on = LocalSync.current?.on == true
            Title("앱을 처음부터 다시 쓸까요?"); Help("일정, 할 일, 메모, 근무, 노트, 문서, 이음, 풍경첩, 설정이 이 기기에서 모두 지워져요. 휴지통에도 남지 않고 되돌릴 수 없어요. 앱이 꺼지고, 다시 열면 처음 설치한 모습이에요.")
            Help("갤러리의 사진, 휴대폰에 저장한 백업 파일은 그대로 남아요. 풍경 그림은 지워지니 풍경 묶음을 다시 넣어 주세요.")
            if (on) Help("동기화를 켜 두셨어요. 드라이브와 다른 기기의 자료는 지워지지 않아서, 다시 동기화를 켜면 돌아와요. 드라이브까지 비우려면 먼저 동기화에서 드라이브의 자료를 지우세요.")
            Next("먼저 백업하기", Glyph.RIGHT, backup); if (on) Next("동기화 열기") { s.sheet = Sheet.Sync }; Next("그대로 두기", Glyph.LEFT) { part = Part.PICK }
            Flip("모두 지워지는 것을 알고 있어요", sure) { sure = it }; Spacer(Modifier.height(8.dp))
            if (sure) Wide("모두 지우고 처음부터", Glyph.TRASH, true, solid = true) { c.getSystemService(ActivityManager::class.java).clearApplicationUserData() } }
    } }
