package com.checkcam.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import com.checkcam.app.model.DetectionLogEntry
import com.checkcam.app.ui.screens.CameraScannerScreen
import com.checkcam.app.ui.screens.GuideLogScreen
import com.checkcam.app.ui.screens.MagnetometerScreen
import com.checkcam.app.ui.screens.WifiScannerScreen
import com.checkcam.app.ui.theme.CardDark
import com.checkcam.app.ui.theme.CheckCamTheme
import com.checkcam.app.ui.theme.CyberCyan
import com.checkcam.app.ui.theme.ObsidianBg
import com.checkcam.app.ui.theme.SurfaceDark
import com.checkcam.app.ui.theme.TextSecondary

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            CheckCamTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    CheckCamApp()
                }
            }
        }
    }
}

private data class NavTab(
    val title: String,
    val icon: ImageVector
)

@Composable
fun CheckCamApp() {
    var selectedTab by remember { mutableIntStateOf(0) }
    val logs = remember { mutableStateListOf<DetectionLogEntry>() }

    val tabs = listOf(
        NavTab("الكاميرا", Icons.Default.CameraAlt),
        NavTab("الواي فاي", Icons.Default.Wifi),
        NavTab("المغناطيسي", Icons.Default.Explore),
        NavTab("الدليل", Icons.Default.MenuBook)
    )

    Scaffold(
        containerColor = ObsidianBg,
        bottomBar = {
            NavigationBar(
                containerColor = SurfaceDark
            ) {
                tabs.forEachIndexed { index, tab ->
                    NavigationBarItem(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        icon = {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.title
                            )
                        },
                        label = {
                            Text(text = tab.title, fontSize = 11.sp)
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = CyberCyan,
                            selectedTextColor = CyberCyan,
                            indicatorColor = CardDark,
                            unselectedIconColor = TextSecondary,
                            unselectedTextColor = TextSecondary
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (selectedTab) {
                0 -> CameraScannerScreen(
                    onNewLogEntry = { entry ->
                        logs.add(entry)
                        if (logs.size > 60) logs.removeAt(0)
                    }
                )
                1 -> WifiScannerScreen(
                    onNewLogEntry = { entry ->
                        logs.add(entry)
                        if (logs.size > 60) logs.removeAt(0)
                    }
                )
                2 -> MagnetometerScreen()
                3 -> GuideLogScreen(
                    logs = logs,
                    onClearLogs = { logs.clear() }
                )
            }
        }
    }
}
