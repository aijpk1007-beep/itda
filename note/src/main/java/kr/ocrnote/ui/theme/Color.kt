package kr.ocrnote.ui.theme

import androidx.compose.material3.*
import androidx.compose.ui.graphics.Color
import kr.itda.ui.Dark
import kr.itda.ui.Light
import kr.itda.ui.Palette

/** it:da의 색을 노트 화면의 색 이름으로 옮긴다. 강조색은 Note 탭의 갈색이다 */
private fun ColorScheme.with(p: Palette) = copy(
    primary = p.note, onPrimary = p.onAccent, primaryContainer = p.noteB, onPrimaryContainer = p.note,
    secondary = p.note, onSecondary = p.onAccent, secondaryContainer = p.noteB, onSecondaryContainer = p.note,
    background = p.bg, surface = p.bg, onBackground = p.ink, onSurface = p.ink,
    surfaceContainer = p.wd, surfaceContainerLow = p.wd, surfaceContainerHigh = p.sf, surfaceContainerHighest = p.s2,
    surfaceContainerLowest = p.sf, surfaceVariant = p.s2, onSurfaceVariant = p.mut, outline = p.mut.copy(alpha = .55f), outlineVariant = p.ln,
    surfaceTint = p.note, inversePrimary = p.noteB, error = p.sun, onError = p.onAccent, errorContainer = p.sunB, onErrorContainer = p.sun,
)

internal val Paper = lightColorScheme().with(Light)
internal val Night = darkColorScheme().with(Dark)

internal val ColorScheme.chipText get() = onSurfaceVariant
internal val ColorScheme.createCard get() = background
internal val ColorScheme.pressed get() = primary
internal val softShadow = Color.Black.copy(alpha = .08f)
internal val searchHighlight = Color(0xFFFFC107)
internal val searchBorder = Color(0xFFFF8F00)
internal val reviewForgot = Color(0xFFFFDAD6)
internal val reviewUnsure = Color(0xFFFFEDB3)
internal val reviewKnown = Color(0xFFC6EFD6)
