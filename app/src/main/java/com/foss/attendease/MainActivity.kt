package com.foss.attendease

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import com.foss.attendease.ui.AcademicViewModel
import com.foss.attendease.ui.MainScreen
import com.foss.attendease.utils.DailyReminderWorker

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerForActivityResult(ActivityResultContracts.RequestPermission()) {}.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        DailyReminderWorker.scheduleAllReminders(this)
        setContent {
            val context = LocalContext.current
            val themePrefs = remember { context.getSharedPreferences("attendease_prefs", android.content.Context.MODE_PRIVATE) }
            var themeMode by remember { mutableIntStateOf(themePrefs.getInt("theme_mode", 2)) } // 0=System, 1=Light, 2=Dark
            val darkTheme = when (themeMode) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
            val baseScheme = when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
                darkTheme -> darkColorScheme()
                else -> lightColorScheme()
            }
            val colorScheme = if (darkTheme) baseScheme.copy(background = Color(0xFF0E121A), surface = Color(0xFF171D29)) else baseScheme

            MaterialTheme(colorScheme = colorScheme) {
                val vm: AcademicViewModel = viewModel()
                MainScreen(viewModel = vm, themeMode = themeMode, onThemeChange = {
                    themeMode = it
                    themePrefs.edit().putInt("theme_mode", it).apply()
                })
            }
        }
    }
}
