package kr.ocrnote.ui.note

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.itda.ui.LocalPalette
import kr.itda.ui.Segments
import kr.itda.ui.T
import kr.ocrnote.core.note.PenButtonMode
import kr.ocrnote.data.Paper
import kr.ocrnote.ui.theme.OcrNoteTheme

/** 설정 화면에 넣는 칸 하나. [words]로 찾는다 */
class SettingItem(val name: String, val words: String = "", val body: @Composable ColumnScope.() -> Unit)

@Composable
private fun Pick(title: String, hint: String? = null, body: @Composable () -> Unit) = Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
    T(title, 15.sp, weight = FontWeight.Medium); if (hint != null) T(hint, 12.sp, color = LocalPalette.current.mut); Column(Modifier.fillMaxWidth().padding(top = 6.dp)) { body() }
}

/** Note 탭의 설정. 쓰는 화면의 펜 창과 같은 값을 고친다 */
fun noteSettings(model: NotesModel): List<SettingItem> { val ink = model.ink; return listOf(
    SettingItem("손가락으로 쓰기", "필기 손") { Toggle("손가락으로도 쓰기", "끄면 손가락은 넘기고 키우기만 해요", ink.finger, ink::useFinger) },
    SettingItem("S펜 단추", "에어 커맨드 지우개 메뉴") { Pick("S펜 단추") { Column { PenButtonMode.entries.forEach { m -> Toggle(m.label, null, ink.penButton == m) { ink.usePenButton(m) } }; T("삼성 메뉴가 같이 뜨면 휴대폰 설정의 S펜, 에어 커맨드에서 펜 버튼으로 열기를 끄세요.", 12.sp, Modifier.padding(4.dp), kr.itda.ui.LocalPalette.current.mut) } } },
    SettingItem("노트를 열면", "글 펜 먼저") { Pick("노트를 열면") { Segments(WriteFirst.entries.map { it to it.label }, ink.opening, Modifier.fillMaxWidth(), true) { ink.openWith(it) } } },
    SettingItem("손글씨 돕기", "스마트선 줄 맞춤 크기 고르게 안내선") { HandHelpRows(ink) },
    SettingItem("도형 바로잡기", "직선 원 자동") { Toggle("도형 바로잡기", "긋고 멈추면 반듯한 도형이 돼요", ink.straighten, ink::autoShape) },
    SettingItem("새 노트 종이", "빈 줄 모눈 점") { Pick("새 노트 종이", "바로 쓰기로 만드는 노트에 써요") { Segments(listOf<Pair<Paper?, String>>(null to "기기에 맞게", Paper.BLANK to "빈 종이", Paper.LINED to "줄", Paper.GRID to "모눈", Paper.DOT to "점"), ink.paper, Modifier.fillMaxWidth(), true) { ink.usePaper(it) } } },
    SettingItem("복습", "알림 오답 시간") { OcrNoteTheme(LocalPalette.current.dark) { Column { ReviewSettings(model) } } },
) }

/** Viewer 탭의 설정 */
fun readSettings(model: NotesModel): List<SettingItem> { val r = model.reader; return listOf(
    SettingItem("넘기는 방향", "이어서 밀어서 책처럼") { Pick("넘기는 방향", "처음 여는 문서에 써요. 문서마다 ⋯에서 따로 바꿀 수 있어요") { Segments(ReadLayout.entries.map { it to it.label }, r.usual, Modifier.fillMaxWidth(), true) { r.usual(it) } } },
    SettingItem("손가락 형광펜", "단어 글자") { Pick("손가락 형광펜", "칠한 뒤 손잡이로 언제나 글자까지 고칠 수 있어요") { Segments(listOf(false to "단어씩", true to "글자씩"), r.letters, Modifier.fillMaxWidth(), true) { r.byLetter(it) } } },
    SettingItem("돋보기", "확대 글자") { Toggle("돋보기", "글을 고르는 동안 손가락 위에 크게 보여요", r.glass) { r.useGlass(it) } },
    SettingItem("표시 띠", "색 띠 칠한 곳") { Toggle("표시 띠", "오른쪽 끝에 칠한 곳을 모아 보여요", r.ribbon) { r.useRibbon(it) } },
    SettingItem("종이 밝기", "미색 어둡게") { Pick("종이 밝기") { Segments(Tone.entries.map { it to it.label }, r.tone, Modifier.fillMaxWidth(), true) { r.light(it) } } },
) }
fun NotesModel.openBackup() { backups.page = BackupPage.MENU }
