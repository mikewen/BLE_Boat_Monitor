package com.boatmonitor.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.boatmonitor.MainViewModel

private val NavyDeep = Color(0xFF0A1628)
private val NavyMid  = Color(0xFF112240)
private val Cyan     = Color(0xFF00D4FF)
private val TextDim  = Color(0xFF7AADCF)

sealed class Screen(val route: String, val label: String, val icon: ImageVector) {
    object Scan      : Screen("scan",      "Scan",      Icons.Filled.Bluetooth)
    object Dashboard : Screen("dashboard", "Dashboard", Icons.Filled.Speed)
    object Motor     : Screen("motor",     "Motor",     Icons.Filled.Tune)
    object Logs      : Screen("logs",      "Logs",      Icons.Filled.List)
}

private val SCREENS = listOf(Screen.Scan, Screen.Dashboard, Screen.Motor, Screen.Logs)

@Composable
fun AppNavHost(vm: MainViewModel) {
    var current by remember { mutableStateOf<Screen>(Screen.Scan) }

    Scaffold(
        containerColor = NavyDeep,
        bottomBar = {
            NavigationBar(containerColor = NavyMid) {
                SCREENS.forEach { screen ->
                    NavigationBarItem(
                        selected = current == screen,
                        onClick  = { current = screen },
                        icon     = { Icon(screen.icon, contentDescription = screen.label) },
                        label    = { Text(screen.label) },
                        colors   = NavigationBarItemDefaults.colors(
                            selectedIconColor   = Cyan,
                            selectedTextColor   = Cyan,
                            unselectedIconColor = TextDim,
                            unselectedTextColor = TextDim,
                            indicatorColor      = NavyDeep,
                        )
                    )
                }
            }
        }
    ) { _ ->
        when (current) {
            Screen.Scan      -> ScanScreen(vm)
            Screen.Dashboard -> MainScreen(vm)
            Screen.Motor     -> MotorControlScreen(vm)
            Screen.Logs      -> LogViewerScreen(vm, onBack = { current = Screen.Scan })
        }
    }
}
