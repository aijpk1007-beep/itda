package kr.ocrnote.core.note

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.io.File
import java.util.zip.*

class BackupTest {
    @Test fun stableKeysAndVersionChecks() {
        val ids = BackupIds { table, _ -> table == "Note" }
        assertEquals("a", ids.map("Page", "a"))
        assertNotEquals("a", ids.map("Note", "a"))
        assertEquals(ids.map("Note", "a"), ids.map("Note", "a"))
        assertEquals(ids.map("Note", "a"), ids.reference("src_bookId", "a"))
        assertEquals("a", ids.reference("src_pageId", "a"))
        assertEquals(0, BackupInfo(0, 1, 1).migrationDefaults("Page")["rightMargin"])
        assertTrue(BackupInfo(0, 1).migrationDefaults("Page").isEmpty())
        assertEquals(null, BackupInfo(0, 1, 2).migrationDefaults("Stroke")["recordingId"])
        assertTrue(BackupInfo(0, 1, 2).migrationDefaults("Stroke").containsKey("recordingId"))
        assertEquals(mapOf("paperData" to null, "paperColor" to -1), BackupInfo(0, 1, 2).migrationDefaults("Page"))
        assertEquals(0, BackupInfo(0, 1, 1).migrationDefaults("Element")["recordingMs"])
        assertEquals(mapOf("cell" to null), BackupInfo(0, 1, 3).migrationDefaults("Stroke"))
        assertEquals(mapOf("parentId" to null, "pinned" to 0, "viewer" to 0), BackupInfo(0, 1, 8).migrationDefaults("Folder"))
        assertEquals("k", ids.reference("parentId", "k"))
        assertEquals(ids.map("Note", "a"), ids.reference("noteId", "a"))
        assertEquals("r", ids.reference("recordingId", "r"))
        val file = File.createTempFile("test", ".zip")
        try {
            for (version in 1..11) {
                val info = BackupInfo(123, 4, version)
                ZipOutputStream(file.outputStream()).use { zip ->
                    zip.header(info)
                    zip.part("rows.jsonl") {}
                    zip.part("end") {}
                }
                ZipFile(file).use { zip ->
                    if (version <= 10) assertEquals(info, zip.preview())
                    else assertThrows(IllegalArgumentException::class.java) { zip.preview() }
                }
            }
        } finally { file.delete() }
    }
}
