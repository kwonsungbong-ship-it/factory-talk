package kr.sbkwon.fieldtalk.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.WindowInsets
import kr.sbkwon.fieldtalk.App

private class Tab(val title: String, val icon: ImageVector)
@Suppress("DEPRECATION")
private val TABS = listOf(
    Tab("통역", Icons.Filled.RecordVoiceOver), Tab("엔진", Icons.Filled.Tune),
    Tab("용어집", Icons.Filled.MenuBook), Tab("기록", Icons.Filled.History),
)

@Composable
fun AppUi(app: App, initialTab: Int = 0, onStart: () -> Unit) = FieldTheme {
    var tab by rememberSaveable { mutableIntStateOf(initialTab) }
    val holder = rememberSaveableStateHolder()
    BackHandler(tab != 0) { tab = 0 }
    Column(Modifier.fillMaxSize().background(C.bg).systemBarsPadding().imePadding()) {
        Box(Modifier.weight(1f)) {
            holder.SaveableStateProvider(tab) {
                when (tab) {
                    0 -> LiveTab(app, onStart, openEngines = { tab = 1 })
                    1 -> EnginesTab(app)
                    2 -> GlossaryTab(app)
                    else -> HistoryTab(app)
                }
            }
        }
        NavigationBar(containerColor = C.card, tonalElevation = 0.dp, windowInsets = WindowInsets(0)) {
            TABS.forEachIndexed { i, t ->
                NavigationBarItem(
                    selected = i == tab, onClick = { tab = i }, icon = { Icon(t.icon, null) }, label = { Text(t.title) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = C.onAccent, indicatorColor = C.accent, selectedTextColor = C.text,
                        unselectedIconColor = C.dim, unselectedTextColor = C.dim,
                    ),
                )
            }
        }
    }
}
