package com.foss.attendease

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.viewmodel.compose.viewModel
import com.foss.attendease.ui.AcademicViewModel
import com.foss.attendease.ui.DarkAttendEaseColors
import com.foss.attendease.ui.LightAttendEaseColors
import com.foss.attendease.ui.LocalAppColors
import com.foss.attendease.ui.MainScreen
import com.foss.attendease.utils.DailyReminderWorker
import com.foss.attendease.widget.AttendEaseWidgetProvider

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val themePrefs = getSharedPreferences("attendease_prefs", MODE_PRIVATE)
        val initialMode = runCatching { themePrefs.getInt("theme_mode", 0) }.getOrDefault(0)
        val initialDark = initialMode != 1
        if (initialDark) {
            enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
                navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
            )
        } else {
            enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
                navigationBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
            )
        }
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
                    .launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        runCatching { DailyReminderWorker.scheduleAllReminders(this) }

        setContent {
            val context = LocalContext.current
            var themeMode by remember { mutableIntStateOf(initialMode) }
            val darkTheme = when (themeMode) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }

            SideEffect {
                runCatching {
                    if (darkTheme) {
                        enableEdgeToEdge(
                            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
                            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                        )
                    } else {
                        enableEdgeToEdge(
                            statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
                            navigationBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                        )
                    }
                }
            }

            val colorScheme = if (darkTheme) {
                darkColorScheme(
                    primary = Color(0xFF6366F1),
                    onPrimary = Color.White,
                    secondary = Color(0xFFA5B4FC),
                    background = Color(0xFF0B0E14),
                    surface = Color(0xFF131822),
                    surfaceVariant = Color(0xFF1B2230),
                    onBackground = Color(0xFFF1F5F9),
                    onSurface = Color(0xFFF1F5F9),
                    onSurfaceVariant = Color(0xFF94A3B8),
                    outline = Color(0xFF2A3344)
                )
            } else {
                lightColorScheme(
                    primary = Color(0xFF4F46E5),
                    onPrimary = Color.White,
                    secondary = Color(0xFF6366F1),
                    background = Color(0xFFF4F6FA),
                    surface = Color(0xFFFFFFFF),
                    surfaceVariant = Color(0xFFE9EEF6),
                    onBackground = Color(0xFF0F172A),
                    onSurface = Color(0xFF0F172A),
                    onSurfaceVariant = Color(0xFF475569),
                    outline = Color(0xFFCBD5E1)
                )
            }
            val appColors = if (darkTheme) DarkAttendEaseColors else LightAttendEaseColors

            CompositionLocalProvider(LocalAppColors provides appColors) {
                MaterialTheme(colorScheme = colorScheme) {
                    val vm: AcademicViewModel = viewModel()
                    MainScreen(viewModel = vm, themeMode = themeMode, onThemeChange = {
                        themeMode = it
                        themePrefs.edit().putInt("theme_mode", it).apply()
                        runCatching { AttendEaseWidgetProvider.triggerRefreshBroadcast(context) }
                    })
                }
            }
        }
    }
}
