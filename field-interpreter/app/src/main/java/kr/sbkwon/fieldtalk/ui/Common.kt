package kr.sbkwon.fieldtalk.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object C {
    val bg = Color(0xFF10141A)
    val card = Color(0xFF1A212B)
    val raised = Color(0xFF263140)
    val line = Color(0xFF364354)
    val text = Color(0xFFF2F5F8)
    val dim = Color(0xFFA3B0BF)
    val accent = Color(0xFFFFC857)
    val onAccent = Color(0xFF241A00)
    val bad = Color(0xFFFF8A80)
    val stop = Color(0xFFC62828)
    val barRtt = Color(0xFF3987E5)
    val barFirst = Color(0xFF199E70)
    val stageStt = Color(0xFF338CED)
    val stageLlm = Color(0xFFE76624)
    val stageTts = Color(0xFF00A888)
}

@Composable
fun FieldTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = darkColorScheme(
        primary = C.accent, onPrimary = C.onAccent, background = C.bg, onBackground = C.text,
        surface = C.bg, onSurface = C.text, onSurfaceVariant = C.dim, surfaceVariant = C.card,
        surfaceContainer = C.card, surfaceContainerHigh = C.card, surfaceContainerHighest = C.raised,
        secondaryContainer = C.raised, onSecondaryContainer = C.text, outline = C.line, error = C.bad,
    ),
    content = content,
)

@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Column(
    modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.card).padding(14.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp), content = content,
)

@Composable
fun Title(text: String) = Text(text, color = C.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)

@Composable
fun Note(text: String, color: Color = C.dim) = Text(text, color = color, fontSize = 13.sp, lineHeight = 18.sp)

/** 하나만 고르는 버튼 묶음. */
@Composable
fun <T> Segments(options: List<T>, selected: T, label: (T) -> String, describe: String, modifier: Modifier = Modifier, onPick: (T) -> Unit) =
    Row(modifier.clip(RoundedCornerShape(10.dp)).background(C.card).padding(3.dp)) {
        options.forEach { o ->
            val on = o == selected
            Box(
                Modifier.weight(1f).heightIn(min = 40.dp).clip(RoundedCornerShape(8.dp))
                    .background(if (on) C.accent else Color.Transparent)
                    .selectable(on, role = Role.RadioButton) { onPick(o) }
                    .semantics { contentDescription = "$describe ${label(o)}" },
                contentAlignment = Alignment.Center,
            ) {
                Text(label(o), color = if (on) C.onAccent else C.dim, fontSize = 13.sp, maxLines = 1, textAlign = TextAlign.Center,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }

@Composable
fun <T> Dropdown(value: T, options: List<T>, label: (T) -> String, modifier: Modifier = Modifier, describe: String = "", onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Surface(
            onClick = { open = true }, color = C.raised, shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, C.line),
            modifier = Modifier.fillMaxWidth().semantics { if (describe.isNotEmpty()) contentDescription = "$describe ${label(value)}" },
        ) {
            Row(Modifier.heightIn(min = 46.dp).padding(start = 12.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(label(value), Modifier.weight(1f), color = C.text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(Icons.Filled.ArrowDropDown, null, tint = C.dim)
            }
        }
        DropdownMenu(open, { open = false }, containerColor = C.raised) {
            options.forEach { o -> DropdownMenuItem({ Text(label(o), color = C.text) }, { open = false; onPick(o) }) }
        }
    }
}

@Composable
fun Pill(text: String, color: Color = C.dim, bg: Color = C.raised, onClick: (() -> Unit)? = null) = Text(
    text, color = color, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
    modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(bg)
        .let { if (onClick != null) it.clickable(onClick = onClick) else it }.padding(horizontal = 7.dp, vertical = 3.dp),
)

@Composable
fun Labeled(label: String, content: @Composable RowScope.() -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    Text(label, Modifier.padding(end = 8.dp), color = C.dim, fontSize = 13.sp)
    content()
}

fun presetLabel(p: String) = when (p) {
    "footwear_material" -> "신발 소재"
    "mold_cnc" -> "금형 / CNC"
    "general" -> "일반"
    else -> p
}
