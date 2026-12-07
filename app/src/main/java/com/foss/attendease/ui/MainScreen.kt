package com.foss.attendease.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.Icons
import androidx.compose.ui.draw.rotate
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

@Composable
fun MainScreen(viewModel: AcademicViewModel, themeMode: Int = 0, onThemeChange: (Int) -> Unit = {}) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var showSettings by remember { mutableStateOf(false) }
    var detailSubjectId by remember { mutableStateOf<Int?>(null) }
    val currentSem by viewModel.selectedSemester.collectAsState()
    var semMenuOpen by remember { mutableStateOf(false) }
    val stateHolder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()

    if (showSettings) {
        SettingsScreen(viewModel = viewModel, themeMode = themeMode, onThemeChange = onThemeChange, onBack = { showSettings = false })
        return
    }
    if (detailSubjectId != null) {
        val analytics by viewModel.subjectAnalytics.collectAsState()
        val detailItem = analytics.find { it.subject.id == detailSubjectId }
        if (detailItem != null) {
            SubjectDetailScreen(item = detailItem, viewModel = viewModel, onBack = { detailSubjectId = null })
            return
        }
    }

    Scaffold(
        containerColor = AppThemeColors.bgPure,
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(AppThemeColors.bgPure)
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF8B85FF))
                    )
                    Text(
                        "AttendEase",
                        color = AppThemeColors.textPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }

                // Translucent Liquid-Glass Semester Pill + Stacked Floating Capsules
                val semHaptics = androidx.compose.ui.platform.LocalHapticFeedback.current
                val density = androidx.compose.ui.platform.LocalDensity.current
                Box {
                    Surface(
                        modifier = Modifier
                            .width(92.dp)
                            .clip(CircleShape)
                            .border(
                                width = 1.dp,
                                brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                                    listOf(
                                        Color.White.copy(alpha = 0.24f),
                                        Color.White.copy(alpha = 0.05f)
                                    )
                                ),
                                shape = CircleShape
                            )
                            .clickable {
                                semHaptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                semMenuOpen = !semMenuOpen
                            },
                        shape = CircleShape,
                        color = AppThemeColors.glassSurface,
                        shadowElevation = 8.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text(
                                "Sem $currentSem",
                                color = AppThemeColors.textPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            val chevronRotation by animateFloatAsState(
                                targetValue = if (semMenuOpen) 180f else 0f,
                                label = "semChevron"
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "Select semester",
                                tint = Color(0xFF938FFF),
                                modifier = Modifier
                                    .size(16.dp)
                                    .rotate(chevronRotation)
                            )
                        }
                    }

                    if (semMenuOpen) {
                        androidx.compose.ui.window.Popup(
                            alignment = Alignment.TopEnd,
                            offset = androidx.compose.ui.unit.IntOffset(
                                x = 0,
                                y = with(density) { 42.dp.roundToPx() }
                            ),
                            onDismissRequest = { semMenuOpen = false },
                            properties = androidx.compose.ui.window.PopupProperties(focusable = true)
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                horizontalAlignment = Alignment.End
                            ) {
                                (1..8).forEach { s ->
                                    val selected = currentSem == s
                                    Surface(
                                        modifier = Modifier
                                            .width(92.dp)
                                            .clip(CircleShape)
                                            .border(
                                                width = 1.dp,
                                                brush = if (selected) {
                                                    androidx.compose.ui.graphics.Brush.verticalGradient(
                                                        listOf(
                                                            Color(0xFFA5B4FC).copy(alpha = 0.75f),
                                                            Color(0xFF6366F1).copy(alpha = 0.30f)
                                                        )
                                                    )
                                                } else {
                                                    androidx.compose.ui.graphics.Brush.verticalGradient(
                                                        listOf(
                                                            Color.White.copy(alpha = 0.24f),
                                                            Color.White.copy(alpha = 0.05f)
                                                        )
                                                    )
                                                },
                                                shape = CircleShape
                                            )
                                            .clickable {
                                                semHaptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                                viewModel.setSemester(s)
                                                semMenuOpen = false
                                            },
                                        shape = CircleShape,
                                        color = if (selected) AppThemeColors.accentIndigo.copy(alpha = 0.16f) else AppThemeColors.glassSurface,
                                        shadowElevation = 8.dp
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(
                                                    if (selected) Color(0xFF6366F1).copy(alpha = 0.22f)
                                                    else Color.Transparent
                                                )
                                                .padding(horizontal = 12.dp, vertical = 7.dp),
                                            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                "Sem $s",
                                                color = if (selected) AppThemeColors.accentLavender else AppThemeColors.textPrimary,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            if (selected) {
                                                Text(
                                                    "✓",
                                                    color = Color(0xFFA5B4FC),
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        bottomBar = {
            val navItems = listOf(
                Triple(0, Icons.Default.Home, "Home"),
                Triple(1, Icons.Default.School, "Subjects"),
                Triple(2, Icons.Default.Schedule, "Timetable"),
                Triple(3, Icons.Default.AutoGraph, "Stats")
            )
            val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            0.45f to AppThemeColors.navFadeMid,
                            1.0f to AppThemeColors.navFadeEnd
                        )
                    )
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(62.dp)
                        .border(
                            width = 1.dp,
                            brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                                listOf(
                                    Color.White.copy(alpha = 0.24f),
                                    Color.White.copy(alpha = 0.05f)
                                )
                            ),
                            shape = CircleShape
                        ),
                    shape = CircleShape,
                    color = AppThemeColors.glassNav,
                    shadowElevation = 14.dp
                ) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(5.dp)
                    ) {
                        val slotWidth = maxWidth / navItems.size
                        val pillOffset by androidx.compose.animation.core.animateDpAsState(
                            targetValue = slotWidth * selectedTab,
                            animationSpec = androidx.compose.animation.core.spring(
                                dampingRatio = 0.78f,
                                stiffness = 420f
                            ),
                            label = "navPillOffset"
                        )
                        // Sliding glass active indicator
                        Box(
                            modifier = Modifier
                                .offset(x = pillOffset)
                                .width(slotWidth)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(Color(0xFF6366F1).copy(alpha = 0.24f))
                                .border(
                                    0.6.dp,
                                    Color(0xFF818CF8).copy(alpha = 0.45f),
                                    CircleShape
                                )
                        )
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            navItems.forEach { (idx, iconVec, desc) ->
                                val isSelected = selectedTab == idx
                                val iconTint by androidx.compose.animation.animateColorAsState(
                                    targetValue = if (isSelected) AppThemeColors.accentIndigo else AppThemeColors.textSecondary,
                                    label = "navIconTint"
                                )
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .clip(CircleShape)
                                        .clickable(
                                            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                            indication = null
                                        ) {
                                            if (selectedTab != idx) {
                                                haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                                selectedTab = idx
                                            }
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = iconVec,
                                        contentDescription = desc,
                                        tint = iconTint,
                                        modifier = Modifier.size(23.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    ) { inner ->
        val topOnlyMod = Modifier.padding(top = inner.calculateTopPadding())
        stateHolder.SaveableStateProvider(selectedTab) {
            when (selectedTab) {
                0 -> TodayScreen(viewModel, topOnlyMod, onOpenSettings = { showSettings = true }, onOpenSubject = { detailSubjectId = it })
                1 -> SubjectsScreen(viewModel, topOnlyMod, onOpenSubject = { detailSubjectId = it })
                2 -> TimetableScreen(viewModel, topOnlyMod)
                3 -> AcademicsScreen(viewModel, topOnlyMod)
            }
        }
    }
}
