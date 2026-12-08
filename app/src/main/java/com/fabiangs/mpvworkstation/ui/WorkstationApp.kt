package com.fabiangs.mpvworkstation.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.fabiangs.mpvworkstation.ui.dsp.DspScreen
import com.fabiangs.mpvworkstation.ui.player.PlayerScreen
import com.fabiangs.mpvworkstation.ui.terminal.TerminalScreen
import com.fabiangs.mpvworkstation.ui.theme.WorkstationColors

private data class Tab(val label: String, val icon: ImageVector)

private val TABS = listOf(
    Tab("PLAYER", Icons.Filled.PlayArrow),
    Tab("TERMINAL", Icons.Filled.List),
    Tab("DSP", Icons.Filled.Settings),
)

@Composable
fun WorkstationApp() {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    Scaffold(
        containerColor = WorkstationColors.Background,
        bottomBar = {
            NavigationBar(containerColor = WorkstationColors.Surface) {
                TABS.forEachIndexed { index, tab ->
                    NavigationBarItem(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = {
                            Text(tab.label, style = MaterialTheme.typography.labelSmall)
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = WorkstationColors.Accent,
                            selectedTextColor = WorkstationColors.Accent,
                            indicatorColor = WorkstationColors.SurfaceHigh,
                            unselectedIconColor = WorkstationColors.TextMuted,
                            unselectedTextColor = WorkstationColors.TextMuted,
                        ),
                    )
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when (selectedTab) {
                0 -> PlayerScreen()
                1 -> TerminalScreen()
                else -> DspScreen()
            }
        }
    }
}
