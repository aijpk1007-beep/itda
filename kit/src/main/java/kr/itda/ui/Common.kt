package kr.itda.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/** 도구 아이콘. 시안과 같은 24 칸의 선 그림이다 */
enum class Glyph(val d: String, val dot: String? = null) {
    TABLE("M4 5h16v14H4zM4 10h16M4 14.5h16M10 5v14M15 5v14"),
    FITWIDE("M6.5 3.5h11a3 3 0 0 1 3 3v11a3 3 0 0 1-3 3h-11a3 3 0 0 1-3-3v-11a3 3 0 0 1 3-3zM8 12h8M10 9.5L7.5 12l2.5 2.5M14 9.5l2.5 2.5-2.5 2.5"),
    ENLARGE("M6.5 3.5h11a3 3 0 0 1 3 3v11a3 3 0 0 1-3 3h-11a3 3 0 0 1-3-3v-11a3 3 0 0 1 3-3zM12 8v8M8 12h8"),
    RETURN("M19 5v6a3 3 0 0 1-3 3H5M9 9.500l-4.500 4.500 4.500 4.500"),
    LOCK("M7.5 10.500h9a2 2 0 0 1 2 2v5.500a2 2 0 0 1-2 2h-9a2 2 0 0 1-2-2V12.500a2 2 0 0 1 2-2zM8.500 10.500V8a3.500 3.500 0 0 1 7 0v2.500"),
    ALIGN_LEFT("M4 6h16M4 12h10M4 18h13"), ALIGN_MID("M4 6h16M7 12h10M5.500 18h13"), ALIGN_RIGHT("M4 6h16M10 12h10M7 18h13"),
    SPACING("M10 6h10M10 12h10M10 18h10M5 5v14M3 7l2-2 2 2M3 17l2 2 2-2"),
    INDENT("M4 5h16M11 10h9M11 14h9M4 19h16M4 9l3 3-3 3"), OUTDENT("M4 5h16M11 10h9M11 14h9M4 19h16M7 9l-3 3 3 3"),
    BACKSPACE("M9 5.500h9a2.500 2.500 0 0 1 2.500 2.500v8a2.500 2.500 0 0 1-2.500 2.500H9L3.500 12zM11.500 9.500l5 5M16.500 9.500l-5 5"),
    TAG("M4 12.5V5.5A1.5 1.5 0 0 1 5.5 4h7L20 11.5 12.5 19z", "M8.5 8.5h.01"),
    CLOCK("M20.5 12a8.5 8.5 0 1 1-17 0a8.5 8.5 0 1 1 17 0M12 7v5l3.5 2"),
    CALENDAR("M4 8.5A3 3 0 0 1 7 5.5H17A3 3 0 0 1 20 8.5V17A3 3 0 0 1 17 20H7A3 3 0 0 1 4 17ZM4 10h16M8.5 3.5v4M15.5 3.5v4"),
    CLOSE("M6.5 6.5l11 11M17.5 6.5l-11 11"), OK("M5 12.5l4.5 4.5L19 7.5"), ADD("M12 5v14M5 12h14"),
    FACE("M20.5 12a8.5 8.5 0 1 1-17 0a8.5 8.5 0 1 1 17 0M8.7 14.2a4.2 4.2 0 0 0 6.6 0", "M9 9.8h.01M15 9.8h.01"),
    HOUSE("M4 11.500L12 4.500l8 7M6.500 9.500V19h11V9.500M10 19v-5h4v5"), LEFT("M15 5l-7 7 7 7"), BACK("M20 12H4.5M11 5l-7 7 7 7"), RIGHT("M9 5l7 7-7 7"), DOWN("M5 9l7 7 7-7"),
    TRASH("M4.5 7h15M9.5 7V4.5h5V7M6.5 7l1 13h9l1-13M10 11v5M14 11v5"),
    GEAR("M15 12a3 3 0 1 1-6 0a3 3 0 1 1 6 0M12 3.5v2.5M12 18v2.5M3.5 12H6M18 12h2.5M6 6l1.8 1.8M16.2 16.2L18 18M18 6l-1.8 1.8M7.8 16.2L6 18"),
    WRENCH("M14.5 6.5a4 4 0 0 1 5-1.2l-2.7 2.7 1.6 1.7 2.6-2.6a4.2 4.2 0 0 1-5.7 5.2L8.8 19a2.2 2.2 0 0 1-3.1-3.1l6.6-6.6a4 4 0 0 1 2.2-2.8z"),
    CUP("M4 11h16a8 8 0 0 1-5 7.4V20H9v-1.6A8 8 0 0 1 4 11zM9 7.5c0-1.5 1.5-1.5 1.5-3M13.5 7.5c0-1.5 1.5-1.5 1.5-3"),
    PEOPLE("M12 9a3 3 0 1 1-6 0a3 3 0 1 1 6 0M3.5 19c.3-3.3 2.400-5 5.5-5s5.2 1.7 5.5 5M15.5 6.3a3 3 0 0 1 0 5.4M17.500 14.500c1.900 .7 2.900 2.200 3 4.500"),
    TIE("M9.5 14.5l5-5M10.500 6.800l1.700-1.700a4.500 4.500 0 0 1 6.400 6.400l-1.700 1.700M13.500 17.200l-1.700 1.700a4.500 4.500 0 0 1 -6.400-6.400l1.700-1.700"),
    GRIP("M5 9.5h14M5 14.5h14"), FLOW("M8 6.500a2 2 0 1 1-4 0a2 2 0 1 1 4 0M8 17.500a2 2 0 1 1-4 0a2 2 0 1 1 4 0M6 8.500v7M12 6.500h8M12 17.500h8"),
    BOOK("M12 6.500C10 5 7 4.700 4 5v13c3 -.3 6 0 8 1.500 2 -1.500 5 -1.800 8 -1.500V5c-3 -.3 -6 0 -8 1.500zM12 6.500v13"),
    // Note
    PLAY("M8 5.500v13l10.500-6.500z"),
    CASE("M5.500 20V9L8 4l2.500 5v11zM5.500 16.500h5M13.500 20V9.500h5V20zM14.500 9.500V6l3-1.800v5.300M13.500 16.500h5"),
    UNDO("M8 5L4 9l4 4M4 9h10a5.5 5.5 0 0 1 0 11H9"),
    REDO("M16 5l4 4-4 4M20 9H10a5.5 5.5 0 0 0 0 11h5"),
    MORE("", "M5 12h.01M12 12h.01M19 12h.01"),
    PEN("M4 20l1.2-4.6L16.5 4.1a2 2 0 0 1 2.9 0l.5.5a2 2 0 0 1 0 2.9L8.6 18.8zM14.5 6.2l3.4 3.4"),
    ERASER("M9 19l-5-5a1.6 1.6 0 0 1 0 -2.3L12.700 3.500a1.600 1.600 0 0 1 2.300 0L20.500 9a1.600 1.600 0 0 1 0 2.300L13 19zM8 8.200l7.700 7.700M9 19h11"),
    LASSO("M12 4.500q1.600 0 3 .4M17.800 6.300q1.700 1.200 2.100 3M19.600 12.200q-.9 1.700-2.600 2.700M14.200 16.100q-1.500 .4-3.200 .3M8 15.700q-1.700-.6-2.900-1.900M4 11.200q-.1-2 1.300-3.600M7.700 5.800q1.100-.7 2.400-1M9.300 16.300a1.700 1.700 0 1 0-1.600 2.200M7.800 18.400q-.3 1.800-2.300 2.100"),
    SHAPE("M8 3.500l4.500 7.500h-9zM11 17a3.5 3.5 0 1 1 -7 0a3.5 3.5 0 1 1 7 0M15.5 13h4a1.5 1.5 0 0 1 1.5 1.5v4.5a1.5 1.5 0 0 1 -1.5 1.5h-4a1.5 1.5 0 0 1 -1.5 -1.5v-4.5a1.5 1.5 0 0 1 1.5 -1.5z"),
    TEXT("M6.5 4.5h11a3 3 0 0 1 3 3v9a3 3 0 0 1 -3 3h-11a3 3 0 0 1 -3 -3v-9a3 3 0 0 1 3 -3zM8 9h8M12 9v7"),
    PICTURE("M6.5 4.5h11a3 3 0 0 1 3 3v9a3 3 0 0 1 -3 3h-11a3 3 0 0 1 -3 -3v-9a3 3 0 0 1 3 -3zM10 9.5a1.5 1.5 0 1 1 -3 0a1.5 1.5 0 1 1 3 0M4 17l5-4 3.500 3 3-2.500 5 4"),
    FIND("M17 10.5a6.5 6.5 0 1 1 -13 0a6.5 6.5 0 1 1 13 0M15.500 15.500L21 21"),
    LAYER("M12 4l8.500 4.500L12 13 3.500 8.500zM4 13l8 4.300L20 13"),
    TREE("M6.5 4.5h11a3 3 0 0 1 3 3v9a3 3 0 0 1 -3 3h-11a3 3 0 0 1 -3 -3v-9a3 3 0 0 1 3 -3zM9.5 4.500v15M5.800 8.500h1.400M5.800 12h1.400"),
    SIDE("M6.5 4.5h11a3 3 0 0 1 3 3v9a3 3 0 0 1 -3 3h-11a3 3 0 0 1 -3 -3v-9a3 3 0 0 1 3 -3zM14 4.500v15M16.800 9h1.200M16.800 12h1.200M16.800 15h1.200"),
    PAGES("M5.8 4h3.4a1.8 1.8 0 0 1 1.8 1.8v3.4a1.8 1.8 0 0 1 -1.8 1.8h-3.4a1.8 1.8 0 0 1 -1.8 -1.8v-3.4a1.8 1.8 0 0 1 1.8 -1.8zM14.8 4h3.4a1.8 1.8 0 0 1 1.8 1.8v3.4a1.8 1.8 0 0 1 -1.8 1.8h-3.4a1.8 1.8 0 0 1 -1.8 -1.8v-3.4a1.8 1.8 0 0 1 1.8 -1.8zM5.8 13h3.4a1.8 1.8 0 0 1 1.8 1.8v3.4a1.8 1.8 0 0 1 -1.8 1.8h-3.4a1.8 1.8 0 0 1 -1.8 -1.8v-3.4a1.8 1.8 0 0 1 1.8 -1.8zM14.8 13h3.4a1.8 1.8 0 0 1 1.8 1.8v3.4a1.8 1.8 0 0 1 -1.8 1.8h-3.4a1.8 1.8 0 0 1 -1.8 -1.8v-3.4a1.8 1.8 0 0 1 1.8 -1.8z"),
    CAMERA("M4 8.500A1.500 1.500 0 0 1 5.500 7H8l1.500-2.500h5L16 7h2.500A1.500 1.500 0 0 1 20 8.500v9a1.500 1.500 0 0 1 -1.500 1.500h-13A1.500 1.500 0 0 1 4 17.500zM15.5 13a3.5 3.5 0 1 1 -7 0a3.5 3.5 0 1 1 7 0"),
    MIC("M12 3h0a3 3 0 0 1 3 3v5a3 3 0 0 1 -3 3h0a3 3 0 0 1 -3 -3v-5a3 3 0 0 1 3 -3zM5.500 11.500a6.500 6.500 0 0 0 13 0M12 18v3"),
    NEW_PAGE("M7.5 3.5h9a2.5 2.5 0 0 1 2.5 2.5v12a2.5 2.5 0 0 1 -2.5 2.5h-9a2.5 2.5 0 0 1 -2.5 -2.5v-12a2.5 2.5 0 0 1 2.5 -2.5zM12 9v6M9 12h6"),
    PDF("M6 3.500h8l5 5v12H6zM14 3.500v5h5M9 13h7M9 16.500h5"),
    PRINT("M7 9V4h10v5M7 17H4V10.500A1.500 1.500 0 0 1 5.500 9h13a1.500 1.500 0 0 1 1.500 1.500V17h-3M7 14h10v6.5h-10z"),
    SHARE("M12 15V4M8 7.500L12 3.500l4 4M6 11.500H5v9h14v-9h-1"),
    SAVE("M4 7c0-1.700 3.600-3 8-3s8 1.300 8 3v10c0 1.700-3.600 3-8 3s-8-1.300-8-3zM4 7c0 1.700 3.600 3 8 3s8-1.300 8-3M4 12c0 1.700 3.600 3 8 3s8-1.300 8-3"),
    HEADING("M6 5v14M18 5v14M6 12h12"),
    NUMBERS("M10 6.500h10M10 12h10M10 17.500h10M4 5l1.500-.8v4.600M3.800 15.700c.4-1.300 2.700-1.200 2.500.2-.1.900-1.500 1.700-2.500 3h2.700"),
    DOTS("M10 6.500h10M10 12h10M10 17.500h10", "M5 6.500h.01M5 12h.01M5 17.500h.01"),
    CHECKS("M5.1 4h2.8a1.6 1.6 0 0 1 1.6 1.6v2.8a1.6 1.6 0 0 1 -1.6 1.6h-2.8a1.6 1.6 0 0 1 -1.6 -1.6v-2.8a1.6 1.6 0 0 1 1.6 -1.6zM5.1 14h2.8a1.6 1.6 0 0 1 1.6 1.6v2.8a1.6 1.6 0 0 1 -1.6 1.6h-2.8a1.6 1.6 0 0 1 -1.6 -1.6v-2.8a1.6 1.6 0 0 1 1.6 -1.6zM5 7l1.200 1.200L8.300 6M13 7h7M13 17h7"),
    GO("M7 17L17 7M9 7h8v8"),
    STAR("M12 3.800l2.500 5.200 5.700.8-4.100 4 1 5.700-5.100-2.700-5.100 2.700 1-5.700-4.100-4 5.700-.8z"),
    FOLDER("M3.500 7.500A2 2 0 0 1 5.500 5.500H9l2.200 2.500h7.300a2 2 0 0 1 2 2v7a2 2 0 0 1 -2 2h-13a2 2 0 0 1 -2 -2z"),
    SORT("M4 7h16M4 12h11M4 17h6"),
    COPY("M11 8.5h6a2.5 2.5 0 0 1 2.5 2.5v6.5a2.5 2.5 0 0 1 -2.5 2.5h-6a2.5 2.5 0 0 1 -2.5 -2.5v-6.5a2.5 2.5 0 0 1 2.5 -2.5zM15.500 5.500A1.500 1.500 0 0 0 14 4H6a2 2 0 0 0 -2 2v8.500A1.500 1.500 0 0 0 5.500 16"),
    NOTE("M8.5 4h8a2.5 2.5 0 0 1 2.5 2.5v11a2.5 2.5 0 0 1 -2.5 2.5h-8a2.5 2.5 0 0 1 -2.5 -2.5v-11a2.5 2.5 0 0 1 2.5 -2.5zM9.500 4v16M4.500 8H7M4.500 12H7M4.500 16H7"),
    HAND("M8 12.500V6.300a1.500 1.500 0 0 1 3 0V11M11 10.500V4.800a1.500 1.500 0 0 1 3 0V11M14 10.800V6.300a1.500 1.500 0 0 1 3 0v7.200c0 4-2.300 6.500-5.500 6.500-2.700 0-4-1.200-5.300-3.300L4.300 13.500a1.500 1.500 0 0 1 2.500 -1.600L8 13.500"),
    FULL("M4.500 9V4.500H9M15 4.500h4.500V9M19.500 15v4.500H15M9 19.500H4.500V15"),
    WINDOW("M10.500 18H6a2 2 0 0 1 -2 -2V7a2 2 0 0 1 2 -2h12a2 2 0 0 1 2 2v3M14.1 12.5h4.8a1.6 1.6 0 0 1 1.6 1.6v3.8a1.6 1.6 0 0 1 -1.6 1.6h-4.8a1.6 1.6 0 0 1 -1.6 -1.6v-3.8a1.6 1.6 0 0 1 1.6 -1.6z"),
    MEMO("M5 6.500A1.500 1.500 0 0 1 6.500 5h11A1.500 1.500 0 0 1 19 6.500v8L14.500 19h-8A1.500 1.500 0 0 1 5 17.500zM8.500 9.500h7M8.500 13h4"),
    UP("M7 14.500l5-5 5 5"), EYE("M3 12s3.300-6 9-6 9 6 9 6-3.300 6-9 6-9-6-9-6zM14.6 12a2.6 2.6 0 1 1 -5.2 0a2.6 2.6 0 1 1 5.2 0"),
    LOOP("M19 8.500A8 8 0 0 0 4.500 10M5 15.500A8 8 0 0 0 19.500 14M19.500 4v4.500H15M4.500 20v-4.500H9"),
    MARKER("M8 14l7.500-9.500 4 3.200L12 17zM8 14l-1.500 4H12l0-1M4 21h16"), LESS("M5 12h14"),
    CUT("M7 4h10a3 3 0 0 1 3 3v10a3 3 0 0 1 -3 3h-10a3 3 0 0 1 -3 -3v-10a3 3 0 0 1 3 -3zM8 10h8M8 14h5"),
    // 이음판에서 여러 개를 고른 뒤
    GROUPING("M4 8V4h4M16 4h4v4M20 16v4h-4M8 20H4v-4M8 8h5v5H8zM13 11h3v5h-5v-3"), UNGROUP("M4 8V4h4M16 4h4v4M20 16v4h-4M8 20H4v-4M9 9l6 6M15 9l-6 6"),
    WIRE("M4 18C10 18 9 6 20 6"), UNWIRE("M4 18C7 18 8 16 9 13.500M20 6C17 6 16 8 15 10.500M9 7l6 10"), STARRED("M12 12L5 5M12 12l7-7M12 12l-7 7M12 12l7 7M14.200 12a2.200 2.200 0 1 1-4.400 0a2.200 2.200 0 1 1 4.400 0"),
    CHAINED("M3.500 5h4.500v4.500H3.500zM9.800 14.500h4.500V19H9.800zM16 5h4.500v4.500H16zM5.800 9.500v7.300h4M14.300 16.800h4V9.500"), BRIDGED("M3 7h6v10H3zM15 7h6v10h-6zM9 12h6"),
    NEAT("M4 5h7v5H4zM4 14h7v5H4zM14 5h6v5h-6zM14 14h6v5h-6z"), SIDE_LEFT("M4 4v16M8 6.500h11v4H8zM8 13.500h7v4H8z"), SIDE_MID("M12 3.500v3M12 10.500v3M12 17.500v3M6 6.500h12v4H6zM8.500 13.500h7v4h-7z"), SIDE_TOP("M4 4h16M6.500 8h4v11h-4zM13.500 8h4v7h-4z"), EVEN_GAP("M4 4h16M4 20h16M7 8.500h10v7H7z"),
    WIDTH("M4 12h16M7 9l-3 3 3 3M17 9l3 3-3 3M4 5v2M20 5v2M4 17v2M20 17v2"), SAME("M4 6h7v12H4zM13.500 6h6.500v12h-6.500z"),
    QUEUE("M5 4.500h14v4H5zM5 11h14v4H5zM12 17.500v3.500M10 19l2 2 2-2"), SHUT("M4 12h16M12 3v5.500M9.500 6L12 8.500 14.500 6M12 21v-5.500M9.500 18l2.500-2.500 2.500 2.500"), UNSHUT("M4 12h16M12 9V3.500M9.500 6L12 3.500 14.500 6M12 15v5.500M9.500 18l2.500 2.500 2.500-2.500"),
    SPREAD("M9 9L4.500 4.500M4.500 8.500v-4h4M15 9l4.500-4.500M15.500 4.500h4v4M9 15l-4.500 4.500M4.500 15.500v4h4M15 15l4.500 4.500M19.500 15.500v4h-4"), GATHER("M4 4l5 5M9 5v4H5M20 4l-5 5M15 5v4h4M4 20l5-5M9 19v-4H5M20 20l-5-5M15 19v-4h4"),
    // 이음
    PIN("M12 20.500s6.500-5.700 6.500-10.500a6.500 6.500 0 1 0-13 0c0 4.800 6.500 10.500 6.500 10.500zM14.300 10a2.300 2.300 0 1 1-4.600 0a2.300 2.300 0 1 1 4.600 0"),
    BOX("M7.500 4.500h9a3 3 0 0 1 3 3v9a3 3 0 0 1-3 3h-9a3 3 0 0 1-3-3v-9a3 3 0 0 1 3-3z"), BOX_DONE("M7.500 4.500h9a3 3 0 0 1 3 3v9a3 3 0 0 1-3 3h-9a3 3 0 0 1-3-3v-9a3 3 0 0 1 3-3zM8 12.300l2.800 2.800L16 9.500"),
    WEB("M20 12a8 8 0 1 1-16 0a8 8 0 1 1 16 0M4 12h16M12 4c-5 5-5 11 0 16M12 4c5 5 5 11 0 16"), JOIN("M4 4.500h6v6H4zM14 13.500h6v6h-6zM10 7.500h4a3 3 0 0 1 3 3v3"),
    TOWARD("M15.500 12a3.500 3.500 0 1 1-7 0a3.500 3.500 0 1 1 7 0M12 3v3M12 18v3M3 12h3M18 12h3"), TRAY_IN("M9 4.500h10.500V15H9zM4.500 9v10.500H15M14.250 7.250v5M11.750 9.750h5"),
    TRAY("M4 13l3-8h10l3 8v6H4zM4 13h5c0 4 6 4 6 0h5"), BRANCH("M4 9h6v6H4zM15 4h5v5h-5zM15 15h5v5h-5zM10 12c3 0 2-5.500 5-5.500M10 12c3 0 2 5.500 5 5.500"),
    // 펜 줄과 표
    SMART("M4 19h2M9 19h2M14 19h2M19 19h1M6 14l4-9 4 9M7.500 11h5"), LINE_UP("M4 18h16M6 14V7h4v7M14 14V9h4v5"), EVEN("M4 6h16M4 18h16M7 14v-4h3v4M14 14v-4h3v4"),
    ORDER("M8 6h12M8 12h12M8 18h12", "M4 6h.01M4 12h.01M4 18h.01"), TABLE_LOOK("M4 5h16v14H4zM4 10h16M12 10v9"), FILL("M5 12l7-7 7 7-7 7zM19 16c1 2 2 3 0 4c-2-1-1-2 0-4M8 12h11"),
    BOLD("M8 5h5a3.500 3.500 0 0 1 0 7H8zM8 12h6a3.500 3.500 0 0 1 0 7H8z"), MERGE("M4 5h16v14H4zM8 12h8M8 12l2-2M8 12l2 2M16 12l-2-2M16 12l-2 2"), SPLIT("M4 5h16v14H4zM12 5v14M4 12h16"),
    SAME_WIDE("M4 5v14M20 5v14M12 5v14M6 12h4M14 12h4"), SAME_HIGH("M5 4h14M5 20h14M5 12h14M12 6v4M12 14v4"), ROW_IN("M4 5h16v6H4zM12 14v6M9 17h6"), COL_IN("M5 4v16h6V4zM14 12h6M17 9v6"),
    ROW_OUT("M4 5h16v6H4zM9 17h6"), COL_OUT("M5 4v16h6V4zM14 12h6"), RESIZE("M8 16L16 8M11 8h5v5M13 16H8v-5"),
    // 고른 것의 메뉴
    COLOR("M12 3.500c3.500 4 6 6.800 6 10a6 6 0 0 1-12 0c0-3.200 2.500-6 6-10zM9 14a3 3 0 0 0 3 3"), WEIGHT("M4 6h16M4 11.500h16M4 12.500h16M4 17h16M4 18h16M4 19h16"), DASHES("M4 7h16M4 12h4M10 12h4M16 12h4M4 17h.8M8 17h.8M12 17h.8M16 17h.8M19.500 17h.5"),
    TURN_LEFT("M4.500 12a7.500 7.500 0 1 0 2.300-5.400M6.500 2.800v4.200h4.200"), TURN_RIGHT("M19.500 12a7.500 7.500 0 1 1-2.300-5.400M17.500 2.800v4.200h-4.200"),
    FLIP_ACROSS("M12 3.500v17M9 7.500v9.500H3.500zM15 7.500v9.500h5.500z"), FLIP_DOWN("M3.500 12h17M7.500 9H17V3.500zM7.500 15H17v5.500z"),
    CROP("M7 3v14h14M3 7h14v14"), RATIO("M4 5h16v14H4zM7.500 12V8.500H11M16.500 12v3.500H13"), READ("M4 8V4.500h3.500M16.500 4.500H20V8M20 16v3.500h-3.500M7.500 19.500H4V16M8 9h8M12 9v7"), CLIP("M7 4h10v16l-5-4-5 4z"),
    // 낙서장과 정렬
    PAD("M5 4h14v11l-5 5H5zM14 20v-5h5M8 8h8M8 12h5"), PICK("M4 5h9v9H4zM17 8h3v12H8v-3M6.500 9.500l2 2 3-4"), GRID("M4 4h4v4H4zM10 4h4v4h-4zM16 4h4v4h-4zM4 10h4v4H4zM10 10h4v4h-4zM16 10h4v4h-4zM4 16h4v4H4zM10 16h4v4h-4z"), INROW("M3 9h5v6H3zM9.500 9h5v6h-5zM16 9h5v6h-5z"), INCOL("M8 3h8v5H8zM8 9.500h8v5H8zM8 16h8v5H8z"), RING("M10 10h4v4h-4zM10.500 3h3v3h-3zM10.500 18h3v3h-3zM3 10.500h3v3H3zM18 10.500h3v3h-3z"), LANES("M4 4h4v4H4zM4 10h4v4H4zM4 16h4v4H4zM10 4h4v4h-4zM16 4h4v4h-4zM16 10h4v4h-4z"), SIDE_RIGHT("M20 4v16M5 6h11v4H5zM9 14h7v4H9z"), SIDE_CENTER("M3 12h18M6 6h4v12H6zM14 8h4v8h-4z"), SIDE_BOTTOM("M4 20h16M6 5h4v11H6zM14 9h4v7h-4z"), GAP_X("M4 4v16M20 4v16M9 8h6v8H9z"), GAP_Y("M4 4h16M4 20h16M8 9h8v6H8z"), WHOLE("M4 9V4h5M15 4h5v5M20 15v5h-5M9 20H4v-5"), SEND("M4 12L20 5l-5 15-4-6zM11 14l9-9"), FOLD("M6 17h12"),
    GRIP6("", "M9 6h.01M15 6h.01M9 12h.01M15 12h.01M9 18h.01M15 18h.01"),
}

@Composable
fun Icon(g: Glyph, size: Dp = 22.dp, color: Color = LocalContentColor.current, width: Float = 1.8f) {
    val path = remember(g) { PathParser().parsePathString(g.d).toPath() }
    val dot = remember(g) { g.dot?.let { PathParser().parsePathString(it).toPath() } }
    Box(Modifier.size(size).drawBehind {
        scale(this.size.width / 24f, androidx.compose.ui.geometry.Offset.Zero) {
            drawPath(path, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
            dot?.let { drawPath(it, color, style = Stroke(3f, cap = StrokeCap.Round)) }
        }
    })
}

/** 글자. 한글은 낱말 단위로 줄을 바꾼다 */
@Composable
fun T(
    text: String, size: TextUnit, modifier: Modifier = Modifier, color: Color = LocalPalette.current.ink, weight: FontWeight = FontWeight.Normal,
    lines: Int = Int.MAX_VALUE, align: TextAlign = TextAlign.Start, height: TextUnit = 1.35.em, tight: Boolean = false, strike: Boolean = false,
) = Text(
    text, modifier, color, size, null, weight, null, if (tight) (-.03).em else TextUnit.Unspecified,
    if (strike) androidx.compose.ui.text.style.TextDecoration.LineThrough else null, align, height, TextOverflow.Ellipsis, true, lines,
    style = TextStyle(lineBreak = LineBreak.Paragraph.copy(wordBreak = LineBreak.WordBreak.Phrase), fontFeatureSettings = "tnum"),
)

/** 손으로 쓴 듯한 글자. 메모에만 쓴다 */
val Hand = androidx.compose.ui.text.font.FontFamily(androidx.compose.ui.text.font.Font(kr.itda.kit.R.font.nanum_pen))

@Composable
fun HandText(text: String, size: TextUnit, modifier: Modifier = Modifier, color: Color = LocalPalette.current.ink, lines: Int = Int.MAX_VALUE) =
    Text(linked(text), modifier, color, size, fontFamily = Hand, lineHeight = 1.15.em, maxLines = lines, overflow = TextOverflow.Ellipsis)

/** 좁은 칸에서도 한글을 낱말 가운데에서 끊지 않게 글자 사이를 붙인다. 낱말이 칸보다 길 때만 끊긴다 */
fun keepWords(text: String): String = buildString {
    text.forEachIndexed { i, c -> if (i > 0 && !c.isWhitespace() && !text[i - 1].isWhitespace()) append('\u2060'); append(c) }
}

/** 물결 없이 누르는 영역 */
@Composable
fun Modifier.tap(label: String? = null, role: Role = Role.Button, onClick: () -> Unit): Modifier =
    clickable(remember { MutableInteractionSource() }, null, true, label, role, onClick)

/** 뒤로 눌림이 새지 않게 막는다. 창 안의 것들은 따로따로 읽힌다 */
fun Modifier.hold(): Modifier = pointerInput(Unit) { detectTapGestures { } }

@Composable
fun IconTap(g: Glyph, label: String, modifier: Modifier = Modifier, size: Dp = 22.dp, box: Dp = 48.dp, color: Color = LocalPalette.current.ink, onClick: () -> Unit) =
    Box(modifier.size(box).tap(onClick = onClick).semantics { contentDescription = label }, Alignment.Center) { Icon(g, size, color) }

/** 뒤로 가기. 어디서나 같은 굵은 화살표다. [to]가 있으면 돌아갈 탭의 이름을 함께 적는다 */
@Composable
fun BackTile(label: String, color: Color, soft: Color, modifier: Modifier = Modifier, to: String? = null, enabled: Boolean = true, glyph: Glyph = Glyph.BACK, onClick: () -> Unit) =
    Box(modifier.height(48.dp).widthIn(min = 48.dp).tap { if (enabled) onClick() }.semantics { contentDescription = label }, Alignment.Center) {
        Row(Modifier.height(38.dp).clip(RoundedCornerShape(12.dp)).background(soft).padding(horizontal = if (to == null) 6.dp else 9.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
            Icon(glyph, 26.dp, color, 2.5f)
            if (to != null) T(to, 14.sp, color = color, weight = FontWeight.Bold, lines = 1)
        }
    }

/** 화면을 바꾸는 토글. 알약 모양이고 고른 쪽을 지금 탭의 색으로 채운다 */
@Composable
fun <X> Pill(items: List<Pair<X, String>>, value: X, accent: Color, modifier: Modifier = Modifier, pad: Dp = 13.dp, fill: Boolean = false, onPick: (X) -> Unit) {
    val p = LocalPalette.current
    Row(modifier.height(48.dp).clip(CircleShape).background(p.sf).border(1.5.dp, accent.copy(alpha = .45f), CircleShape).padding(3.dp).selectableGroup()) {
        items.forEach { (k, t) ->
            val on = k == value
            val back by animateColorAsState(if (on) accent else Color.Transparent, tween(200), label = "pill")
            Box((if (fill) Modifier.weight(1f) else Modifier).height(42.dp).widthIn(min = 42.dp).clip(CircleShape).background(back).selectable(on, remember { MutableInteractionSource() }, null, role = Role.Tab) { onPick(k) }.padding(horizontal = pad), Alignment.Center) {
                T(t, 14.sp, color = if (on) p.onAccent else p.mut, weight = if (on) FontWeight.Bold else FontWeight.Normal, lines = 1)
            }
        }
    }
}

/** 문서와 노트처럼 함께 보는 짝. 테두리 없이 고른 쪽만 떠오른다 */
@Composable
fun <X> Pair2(items: List<Pair<X, String>>, value: X, accent: Color, modifier: Modifier = Modifier, fill: Boolean = false, onPick: (X) -> Unit) {
    val p = LocalPalette.current
    Row(modifier.height(48.dp).padding(vertical = 3.dp).clip(RoundedCornerShape(13.dp)).background(if (p.dark) p.s2 else p.wd).padding(3.dp).selectableGroup()) {
        items.forEach { (k, t) ->
            val on = k == value
            Box((if (fill) Modifier.weight(1f) else Modifier).height(36.dp).clip(RoundedCornerShape(10.dp)).background(if (!on) Color.Transparent else if (p.dark) p.bg else p.sf).selectable(on, remember { MutableInteractionSource() }, null, role = Role.Tab) { onPick(k) }.padding(horizontal = 12.dp), Alignment.Center) {
                T(t, 14.sp, color = if (on) accent else p.mut, weight = if (on) FontWeight.Bold else FontWeight.Normal, lines = 1)
            }
        }
    }
}

/** 설정과 거르기의 회색 칸 */
@Composable
fun <X> Segments(items: List<Pair<X, String>>, value: X?, modifier: Modifier = Modifier, fill: Boolean = false, onPick: (X) -> Unit) {
    val p = LocalPalette.current
    Row(modifier.clip(RoundedCornerShape(13.dp)).background(p.s2).padding(3.dp).selectableGroup()) {
        items.forEach { (k, t) ->
            val on = k == value
            Box((if (fill) Modifier.weight(1f) else Modifier).height(42.dp).widthIn(min = 46.dp).clip(RoundedCornerShape(10.dp)).background(if (on) p.sf else Color.Transparent).selectable(on, remember { MutableInteractionSource() }, null, role = Role.RadioButton) { onPick(k) }.padding(horizontal = 12.dp), Alignment.Center) {
                T(t, 14.sp, weight = if (on) FontWeight.Bold else FontWeight.Normal, lines = 1)
            }
        }
    }
}

/** 아래에서 올라오는 창. 손잡이를 끌어 내리거나 바깥을 누르면 닫힌다 */
@Composable
fun BoxScope.BottomSheet(open: Boolean, onClose: () -> Unit, /** 가장 넓은 폭 */ most: androidx.compose.ui.unit.Dp = 520.dp, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current
    AnimatedVisibility(open, Modifier.matchParentSize(), fadeIn(tween(200)), fadeOut(tween(200))) {
        Box(Modifier.fillMaxSize().background(Color(0x55000000)).tap("닫기", onClick = onClose))
    }
    AnimatedVisibility(open, Modifier.align(Alignment.BottomCenter), slideInVertically(tween(300, easing = Ease)) { it }, slideOutVertically(tween(240, easing = Ease)) { it }) {
        var drag by remember { mutableFloatStateOf(0f) }
        BoxWithConstraints(contentAlignment = Alignment.BottomCenter) {
            val far = with(androidx.compose.ui.platform.LocalDensity.current) { 70.dp.toPx() }
            Column(
                Modifier.offset { IntOffset(0, drag.roundToInt()) }.widthIn(max = most).fillMaxWidth().heightIn(max = maxHeight * if (LocalSpace.current.let { it.short || it.low }) .98f else .88f)
                    .shadow(16.dp, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)).background(p.bg).hold().padding(horizontal = 18.dp),
            ) {
                Box(
                    Modifier.fillMaxWidth().height(28.dp).pulls(true, stop = { if (drag > far) onClose() else drag = 0f }) { drag = (drag + it).coerceAtLeast(0f) },
                    Alignment.Center,
                ) { Box(Modifier.size(42.dp, 5.dp).clip(CircleShape).background(p.mut.copy(alpha = .45f))) }
                content()
            }
        }
    }
}
