package com.foss.attendease.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class AttendEaseColors(
    val isDark: Boolean,
    val bgPrimary: Color,
    val bgPure: Color,
    val surfaceCard: Color,
    val surfaceElevated: Color,
    val borderHairline: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val accentIndigo: Color,
    val accentLavender: Color,
    val safeGreen: Color,
    val warnAmber: Color,
    val dangerRed: Color,
    val glassSurface: Color,
    val glassNav: Color,
    val navFadeMid: Color,
    val navFadeEnd: Color
)

// Ergonomic Deep Obsidian Dark Palette (Zero OLED halation, 60-30-10 balance)
val DarkAttendEaseColors = AttendEaseColors(
    isDark = true,
    bgPrimary = Color(0xFF0B0E14),
    bgPure = Color(0xFF080A0F),
    surfaceCard = Color(0xFF131822),
    surfaceElevated = Color(0xFF1B2230),
    borderHairline = Color.White.copy(alpha = 0.09f),
    textPrimary = Color(0xFFF1F5F9),
    textSecondary = Color(0xFF94A3B8),
    textMuted = Color(0xFF64748B),
    accentIndigo = Color(0xFF6366F1),
    accentLavender = Color(0xFFA5B4FC),
    safeGreen = Color(0xFF10B981),
    warnAmber = Color(0xFFF59E0B),
    dangerRed = Color(0xFFF87171),
    glassSurface = Color(0xE6131822),
    glassNav = Color(0xD9131822),
    navFadeMid = Color(0xCC0B0E14),
    navFadeEnd = Color(0xF50B0E14)
)

// Crisp Daylight Light Palette (Warm slate-ivory canvas + pure white cards)
val LightAttendEaseColors = AttendEaseColors(
    isDark = false,
    bgPrimary = Color(0xFFF4F6FA),
    bgPure = Color(0xFFF4F6FA),
    surfaceCard = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFE9EEF6),
    borderHairline = Color(0xFF0F172A).copy(alpha = 0.09f),
    textPrimary = Color(0xFF0F172A),
    textSecondary = Color(0xFF475569),
    textMuted = Color(0xFF64748B),
    accentIndigo = Color(0xFF4F46E5),
    accentLavender = Color(0xFF4F46E5),
    safeGreen = Color(0xFF059669),
    warnAmber = Color(0xFFD97706),
    dangerRed = Color(0xFFDC2626),
    glassSurface = Color(0xF5FFFFFF),
    glassNav = Color(0xEBFFFFFF),
    navFadeMid = Color(0xCCF4F6FA),
    navFadeEnd = Color(0xF2F4F6FA)
)

val LocalAppColors = staticCompositionLocalOf { DarkAttendEaseColors }

val AppThemeColors: AttendEaseColors
    @Composable get() = LocalAppColors.current
