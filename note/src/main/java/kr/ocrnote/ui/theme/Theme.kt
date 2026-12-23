package kr.ocrnote.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import kr.itda.ui.Dark
import kr.itda.ui.Light
import kr.itda.ui.LocalPalette

@Composable
fun OcrNoteTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalPalette provides if (dark) Dark else Light) { MaterialTheme(if (dark) Night else Paper, NoteShapes, NoteType, content) }
}
