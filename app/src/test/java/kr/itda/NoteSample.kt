package kr.itda

import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kr.ocrnote.core.note.InkPoint
import kr.ocrnote.core.note.InkPoints
import kr.ocrnote.core.note.Nib
import kr.ocrnote.data.BlockType
import kr.ocrnote.data.Document
import kr.ocrnote.data.Element
import kr.ocrnote.data.Folder
import kr.ocrnote.data.InkTool
import kr.ocrnote.data.Note
import kr.ocrnote.data.Page
import kr.ocrnote.data.Paper
import kr.ocrnote.data.Sheet
import kr.ocrnote.data.Stroke
import kr.ocrnote.ui.note.NotesModel

/** 시안과 같은 예시 공책. 실제 자료가 아니다 */
object NoteSample {
    private fun at(day: Int, hour: Int = 9) = LocalDateTime.of(2026, 12, day, hour, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val study = Note(id = "study", title = "전기 공부", cover = "stripe", updatedAt = at(22, 9), createdAt = at(1), paper = Paper.LINED, folderId = "f1")
    private fun wave(layer: String, z: Int, x: Float, y: Float, n: Int, color: Int) = Stroke(layerId = layer, z = z, tool = InkTool.PEN, color = color, width = 2.4f,
        points = InkPoints(List(60) { i -> InkPoint(x + i * n / 60f, y + 7 * sin(i / 2.4f) + 3 * sin(i / 1.1f), .5f, 4) }, nib = Nib.FOUNTAIN))
    private fun page(note: Note, i: Int, vararg lines: String): Sheet {
        val base = Sheet(Page(noteId = note.id, position = i, paper = note.paper))
        return base.copy(
            elements = lines.mapIndexed { k, t -> Element(layerId = base.activeId, z = k, type = BlockType.TEXT, x = 36f, y = 40f + 44 * k, w = 420f, h = 36f, text = t) },
            strokes = if (lines.isEmpty()) emptyList() else listOf(wave(base.activeId, 20, 40f, 250f, 220, 0xff245bc4.toInt()), wave(base.activeId, 21, 40f, 290f, 160, 0xff202632.toInt())),
        )
    }
    fun fill(model: NotesModel) = runBlocking(Dispatchers.IO) {
        model.putFolder(Folder(id = "f1", name = "공부", position = 0)); model.putFolder(Folder(id = "f2", name = "업무", position = 1))
        fun save(n: Note, vararg pages: Sheet) = model.store.save(Document(n, pages.toList().ifEmpty { listOf(page(n, 0, n.title)) }))
        save(study, page(study, 0, "직렬 회로"), page(study, 1, "저항", "길수록 크고 굵을수록 작다"), page(study, 2, "옴의 법칙", "V = I × R", "저항이 2배면 전류는 절반!"), page(study, 3))
        listOf(Triple("메모", "sand", 21), Triple("업무 회의", "grid", 15), Triple("여행 계획", "rose", 2), Triple("전기설비 점검", "moss", 1), Triple("오답 정리", "orange", 1)).forEachIndexed { i, (t, c, d) ->
            save(Note(id = "b$i", title = t, cover = c, updatedAt = at(d, 8 - i.coerceAtMost(7)), createdAt = at(1), folderId = if (i in listOf(1, 3)) "f2" else null, paper = Paper.LINED))
        }
    }
}
