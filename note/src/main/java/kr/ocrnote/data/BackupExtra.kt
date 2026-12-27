package kr.ocrnote.data

import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** 노트가 아닌 자료(일정, 할 일, 이음)를 전체 백업에 함께 넣고 되돌린다. 노트 모듈은 그 속을 모른다 */
interface BackupExtra {
    /** 넣은 조각 수를 돌려준다 */
    fun save(zip: ZipOutputStream, tick: () -> Unit): Int
    /** 읽은 조각 수를 돌려준다. 중간에 실패하면 아무것도 바꾸지 않고 던진다 */
    fun load(zip: ZipFile, replace: Boolean, tick: () -> Unit): Int
    /** "일정 12개, 할 일 3개"처럼 무엇이 들었는지. 들어 있지 않으면 빈 글 */
    fun describe(zip: ZipFile): String

    companion object {
        /** 앱이 켜질 때 정한다. 자동 백업은 화면 없이 돌기 때문에 여기서 찾는다 */
        @Volatile var installed: BackupExtra? = null
    }
}
