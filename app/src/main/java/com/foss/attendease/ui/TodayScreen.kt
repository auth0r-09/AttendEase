package com.foss.attendease.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foss.attendease.data.*
import com.foss.attendease.utils.AnalyticsEngine
import com.foss.attendease.utils.DayHeatStatus
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val OledBg @Composable get() = AppThemeColors.bgPrimary
private val SurfaceCard @Composable get() = AppThemeColors.surfaceCard
private val ElevatedPill @Composable get() = AppThemeColors.surfaceElevated
private val HairlineBorder @Composable get() = AppThemeColors.borderHairline
private val IndigoAccent = Color(0xFF6366F1)
private val EmeraldSafe = Color(0xFF10B981)
private val CoralRisk = Color(0xFFEF4444)
private val AmberWarn = Color(0xFFF59E0B)
private val SwapPurple = Color(0xFFA855F7)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayScreen(
    viewModel: AcademicViewModel,
    modifier: Modifier = Modifier,
    onOpenSettings: () -> Unit = {},
    onOpenSubject: (Int) -> Unit = {}
) {
    val haptic = LocalHapticFeedback.current
    val activeDate by viewModel.selectedDate.collectAsState()
    val subjects by viewModel.subjects.collectAsState()
    val allSlots by viewModel.allSlots.collectAsState()
    val allLogs by viewModel.logs.collectAsState()
    val analytics by viewModel.subjectAnalytics.collectAsState()
    val checklistItems by viewModel.checklist.collectAsState()
    val report by viewModel.homeReport.collectAsState()
    val heatMap by viewModel.dayHeatMap.collectAsState()

    var showCalendar by remember { mutableStateOf(false) }
    var showHolidayDialog by remember { mutableStateOf(false) }
    var visibleMonth by remember(activeDate) { mutableStateOf(YearMonth.from(activeDate)) }
    var showPlanner by remember { mutableStateOf(false) }
    var showExtraClassDialog by remember { mutableStateOf(false) }
    var showHolidayExtraPrompt by remember { mutableStateOf(false) }
    var showHolidaySlots by remember(activeDate) { mutableStateOf(false) }
    var swapSource by remember { mutableStateOf<Pair<TimetableSlot, Subject>?>(null) }

    val tsContext = androidx.compose.ui.platform.LocalContext.current

    fun findFragmentActivity(ctx: android.content.Context): androidx.fragment.app.FragmentActivity? {
        var cur: android.content.Context? = ctx
        while (cur is android.content.ContextWrapper) {
            if (cur is androidx.fragment.app.FragmentActivity) return cur
            cur = cur.baseContext
        }
        return null
    }

    fun runWithAttendanceLock(targetDate: LocalDate, reason: String, action: () -> Unit) {
        if (!viewModel.isDateLocked(targetDate)) {
            action()
            return
        }
        val activity = findFragmentActivity(tsContext)
        if (activity == null) {
            viewModel.allowOneTimeVerifiedEdit()
            action()
            return
        }
        try {
            val authenticators = androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG or
                androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK or
                androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
            val bm = androidx.biometric.BiometricManager.from(activity)
            if (bm.canAuthenticate(authenticators) != androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS) {
                viewModel.allowOneTimeVerifiedEdit()
                action()
                return
            }
            val executor = androidx.core.content.ContextCompat.getMainExecutor(activity)
            val prompt = androidx.biometric.BiometricPrompt(
                activity,
                executor,
                object : androidx.biometric.BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: androidx.biometric.BiometricPrompt.AuthenticationResult) {
                        super.onAuthenticationSucceeded(result)
                        viewModel.allowOneTimeVerifiedEdit()
                        action()
                    }
                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        super.onAuthenticationError(errorCode, errString)
                        if (errorCode != androidx.biometric.BiometricPrompt.ERROR_USER_CANCELED &&
                            errorCode != androidx.biometric.BiometricPrompt.ERROR_NEGATIVE_BUTTON &&
                            errorCode != androidx.biometric.BiometricPrompt.ERROR_CANCELED) {
                            android.widget.Toast.makeText(tsContext, errString, android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            )
            val info = androidx.biometric.BiometricPrompt.PromptInfo.Builder()
                .setTitle("Attendance Locked")
                .setSubtitle(reason)
                .setAllowedAuthenticators(authenticators)
                .build()
            prompt.authenticate(info)
        } catch (e: Exception) {
            viewModel.allowOneTimeVerifiedEdit()
            action()
        }
    }

    val daySlots = remember(allSlots, activeDate) {
        allSlots.filter { it.dayOfWeek == activeDate.dayOfWeek.value }.sortedBy { it.startTime }
    }
    val dateLogs = remember(allLogs, activeDate) {
        allLogs.filter { it.dateEpochDay == activeDate.toEpochDay() }
    }
    val allMarked = remember(daySlots, dateLogs) {
        daySlots.isNotEmpty() && daySlots.all { sl ->
            dateLogs.any { it.subjectId == sl.subjectId && it.timeSlot.substringBefore(" -").trim() == sl.startTime }
        }
    }

    val subjectById = remember(subjects) { subjects.associateBy { it.id } }
    val logBySlotKey = remember(dateLogs) {
        dateLogs.associateBy { it.subjectId to it.timeSlot.substringBefore(" -").trim() }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().background(OledBg),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 128.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // 1. HEADER
        item {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("AttendEase", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = AppThemeColors.textPrimary)
                    Text(
                        activeDate.format(DateTimeFormatter.ofPattern("EEEE, d MMM yyyy")),
                        fontSize = 13.sp,
                        color = AppThemeColors.textSecondary
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (activeDate != LocalDate.now()) {
                        FilledTonalButton(
                            onClick = {
                                viewModel.selectedDate.value = LocalDate.now()
                                viewModel.selectedDay.value = LocalDate.now().dayOfWeek.value
                            },
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = ElevatedPill,
                                contentColor = Color(0xFFA5B4FC)
                            )
                        ) {
                            Text("Today", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.size(38.dp).clip(CircleShape).background(SurfaceCard)
                    ) {
                        Icon(Icons.Outlined.Settings, "Settings", tint = AppThemeColors.textSecondary, modifier = Modifier.size(19.dp))
                    }
                }
            }
        }

        // 2. OVERALL HERO CARD
        item {
            val pct = report.overallPercentage
            val isSafe = pct >= 75f
            val accent = if (isSafe) EmeraldSafe else CoralRisk
            Surface(
                Modifier.fillMaxWidth().border(0.5.dp, HairlineBorder, RoundedCornerShape(24.dp)),
                shape = RoundedCornerShape(24.dp),
                color = SurfaceCard
            ) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("OVERALL ATTENDANCE", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = AppThemeColors.textSecondary)
                            Text(
                                String.format(Locale.US, "%.1f%%", pct),
                                fontSize = 34.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = accent
                            )
                            Text(
                                "${report.totalAttendedHrs} / ${report.totalConductedHrs} classes • ${if (isSafe) "On Track (75%+)" else "Below 75% Target"}",
                                fontSize = 12.sp,
                                color = AppThemeColors.textSecondary
                            )
                        }
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(64.dp)) {
                            CircularProgressIndicator(
                                progress = { (pct / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxSize(),
                                color = accent,
                                trackColor = ElevatedPill,
                                strokeWidth = 6.dp
                            )
                            Icon(
                                if (isSafe) Icons.Default.CheckCircle else Icons.Default.Warning,
                                null,
                                tint = accent,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (isSafe) {
                            StatChip("Safe Bunk", "${report.totalSafeBunkHrs} lec", EmeraldSafe, Modifier.weight(1f))
                        } else {
                            StatChip("Need Attn", "${report.recoveryHrsNeeded} lec", Color(0xFFF87171), Modifier.weight(1f))
                        }
                        val epochNow = activeDate.toEpochDay()
                        val isHolidayDay = heatMap[epochNow]?.name == "CANCELLED" || allLogs.any { it.dateEpochDay == epochNow && it.status == AttendanceStatus.CANCELLED && it.note.startsWith("Holiday") }
                        val schedSlotsForDay = allSlots.filter { it.dayOfWeek == activeDate.dayOfWeek.value }
                        val logsForDay = allLogs.filter { it.dateEpochDay == epochNow && it.note != "Portal Baseline" }
                        val cancelledSlotStarts = logsForDay
                            .filter { it.status == AttendanceStatus.CANCELLED }
                            .map { it.timeSlot.substringBefore(" -").trim() }
                            .toSet()
                        val activeSchedCount = schedSlotsForDay.count {
                            it.startTime.substringBefore(" -").trim() !in cancelledSlotStarts
                        }
                        val extraOrSubCount = logsForDay.count { lg ->
                            lg.status != AttendanceStatus.CANCELLED && (
                                lg.status == AttendanceStatus.SUBSTITUTE ||
                                schedSlotsForDay.none { sl ->
                                    sl.subjectId == lg.subjectId &&
                                        sl.startTime.substringBefore(" -").trim() == lg.timeSlot.substringBefore(" -").trim()
                                }
                            )
                        }
                        val dayTotalSessions = if (isHolidayDay) 0 else activeSchedCount + extraOrSubCount
                        val dayAttendedSessions = if (isHolidayDay) 0 else logsForDay.count { it.status.countsAsPresent }
                        val dayLabel = if (activeDate == LocalDate.now()) "Today" else "Day Prog"
                        val dayValue = when {
                            isHolidayDay -> "Holiday"
                            dayTotalSessions == 0 -> "—"
                            else -> "$dayAttendedSessions/$dayTotalSessions"
                        }
                        val dayColor = when {
                            isHolidayDay || dayTotalSessions == 0 -> IndigoAccent
                            dayAttendedSessions >= dayTotalSessions -> EmeraldSafe
                            dayAttendedSessions == 0 && logsForDay.any { it.status == AttendanceStatus.ABSENT } -> Color(0xFFF87171)
                            else -> AmberWarn
                        }
                        StatChip(dayLabel, dayValue, dayColor, Modifier.weight(1f))
                        StatChip("Weakest", report.weakestDayLabel, AmberWarn, Modifier.weight(1f))
                    }
                }
            }
        }

        // 3. QUICK TOOLS
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(18.dp))
                        .border(0.5.dp, if (showCalendar) IndigoAccent else HairlineBorder, RoundedCornerShape(18.dp))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            showCalendar = !showCalendar
                        },
                    shape = RoundedCornerShape(18.dp),
                    color = SurfaceCard
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.size(34.dp).clip(CircleShape).background(ElevatedPill), contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.CalendarMonth, null, tint = Color(0xFFA5B4FC), modifier = Modifier.size(18.dp))
                        }
                        Column {
                            Text("Calendar", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = AppThemeColors.textPrimary)
                            Text(if (showCalendar) "Hide grid" else "Edit past days", fontSize = 11.sp, color = AppThemeColors.textSecondary)
                        }
                    }
                }

                Surface(
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(18.dp))
                        .border(0.5.dp, HairlineBorder, RoundedCornerShape(18.dp))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            showPlanner = true
                        },
                    shape = RoundedCornerShape(18.dp),
                    color = SurfaceCard
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.size(34.dp).clip(CircleShape).background(ElevatedPill), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.QueryStats, null, tint = Color(0xFFA5B4FC), modifier = Modifier.size(18.dp))
                        }
                        Column {
                            Text("Planner", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = AppThemeColors.textPrimary)
                            Text("What if I skip?", fontSize = 11.sp, color = AppThemeColors.textSecondary)
                        }
                    }
                }
            }
        }

        // 4. COLOR-RING CALENDAR
        if (showCalendar) {
            item {
                val isHoliday = (heatMap[activeDate.toEpochDay()] == DayHeatStatus.CANCELLED || dateLogs.any { it.status == AttendanceStatus.CANCELLED && it.note.startsWith("Holiday") })
                Surface(
                    Modifier.fillMaxWidth().border(0.5.dp, HairlineBorder, RoundedCornerShape(20.dp)),
                    shape = RoundedCornerShape(20.dp),
                    color = SurfaceCard
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { val m = visibleMonth.minusMonths(1); visibleMonth = m; val d = if (m == java.time.YearMonth.now()) LocalDate.now() else m.atDay(1); viewModel.selectedDate.value = d; viewModel.selectedDay.value = d.dayOfWeek.value }, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Default.ChevronLeft, "Previous Month", tint = AppThemeColors.textSecondary, modifier = Modifier.size(18.dp))
                            }
                            Text(
                                visibleMonth.format(DateTimeFormatter.ofPattern("MMMM yyyy")),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AppThemeColors.textPrimary
                            )
                            IconButton(onClick = { val m = visibleMonth.plusMonths(1); visibleMonth = m; val d = if (m == java.time.YearMonth.now()) LocalDate.now() else m.atDay(1); viewModel.selectedDate.value = d; viewModel.selectedDay.value = d.dayOfWeek.value }, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Default.ChevronRight, "Next Month", tint = AppThemeColors.textSecondary, modifier = Modifier.size(18.dp))
                            }
                        }

                        Row(Modifier.fillMaxWidth()) {
                            listOf("S", "M", "T", "W", "T", "F", "S").forEachIndexed { colIdx, d ->
                                val isSun = colIdx == 0
                                Text(
                                    d,
                                    modifier = Modifier.weight(1f),
                                    textAlign = TextAlign.Center,
                                    fontSize = 11.sp,
                                    fontWeight = if (isSun) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isSun) Color(0xFFFB7185) else AppThemeColors.textMuted
                                )
                            }
                        }

                        val firstDay = visibleMonth.atDay(1)
                        val offset = firstDay.dayOfWeek.value % 7
                        val daysInMonth = visibleMonth.lengthOfMonth()
                        val totalCells = ((offset + daysInMonth + 6) / 7) * 7

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (row in 0 until (totalCells / 7)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    for (col in 0 until 7) {
                                        val idx = row * 7 + col
                                        val dayNum = idx - offset + 1
                                        if (dayNum in 1..daysInMonth) {
                                            val cellDate = visibleMonth.atDay(dayNum)
                                            val isSelected = cellDate == activeDate
                                            val isToday = cellDate == LocalDate.now()
                                            val heat = heatMap[cellDate.toEpochDay()] ?: DayHeatStatus.NONE
                                            val ringColor = when (heat) {
                                                DayHeatStatus.ALL_PRESENT -> EmeraldSafe
                                                DayHeatStatus.PARTIAL -> AmberWarn
                                                DayHeatStatus.ALL_ABSENT -> CoralRisk
                                                DayHeatStatus.CANCELLED -> AppThemeColors.textSecondary
                                                DayHeatStatus.NONE -> Color.Transparent
                                            }
                                            val bgFill = when {
                                                isSelected -> IndigoAccent
                                                heat != DayHeatStatus.NONE -> ringColor.copy(alpha = 0.14f)
                                                else -> Color.Transparent
                                            }
                                            val borderStroke = when {
                                                isSelected && heat != DayHeatStatus.NONE -> ringColor
                                                isSelected -> AppThemeColors.textPrimary.copy(alpha = 0.35f)
                                                heat != DayHeatStatus.NONE -> ringColor
                                                isToday -> IndigoAccent.copy(alpha = 0.6f)
                                                else -> Color.Transparent
                                            }
                                            Box(
                                                modifier = Modifier.weight(1f).aspectRatio(1f),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(34.dp)
                                                        .clip(CircleShape)
                                                        .background(bgFill)
                                                        .border(
                                                            width = if (borderStroke != Color.Transparent) 1.75.dp else 0.dp,
                                                            color = borderStroke,
                                                            shape = CircleShape
                                                        )
                                                        .clickable {
                                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            viewModel.selectedDate.value = cellDate
                                                            viewModel.selectedDay.value = cellDate.dayOfWeek.value
                                                        },
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        "$dayNum",
                                                        fontSize = 12.sp,
                                                        fontWeight = if (isSelected || heat != DayHeatStatus.NONE) FontWeight.Bold else FontWeight.Normal,
                                                        color = if (isSelected) Color.White else AppThemeColors.textPrimary
                                                    )
                                                }
                                            }
                                        } else {
                                            Spacer(Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }

                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            LegendRing("Present", EmeraldSafe)
                            LegendRing("Mixed", AmberWarn)
                            LegendRing("Absent", CoralRisk)
                            LegendRing("Holiday", AppThemeColors.textSecondary)
                        }

                        HorizontalDivider(color = HairlineBorder, thickness = 0.5.dp)

                        val allHolidayLogs by viewModel.logs.collectAsState()
                        val dayHolidayNote = remember(allHolidayLogs, activeDate) {
                            allHolidayLogs.firstOrNull {
                                it.dateEpochDay == activeDate.toEpochDay() &&
                                    it.status == AttendanceStatus.CANCELLED &&
                                    it.note.startsWith("Holiday:")
                            }?.note?.removePrefix("Holiday:")?.trim()
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    activeDate.format(DateTimeFormatter.ofPattern("d MMM")),
                                    fontSize = 12.sp,
                                    color = AppThemeColors.textSecondary
                                )
                                if (isHoliday && !dayHolidayNote.isNullOrBlank()) {
                                    Text(
                                        dayHolidayNote,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color(0xFFA5B4FC),
                                        maxLines = 1,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Surface(
                                modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    runWithAttendanceLock(activeDate, "Verify fingerprint to edit holiday") {
                                        showHolidayDialog = true
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = if (isHoliday) Color(0xFF334155) else ElevatedPill
                            ) {
                                Text(
                                    if (isHoliday) "✓ Holiday (Edit / Undo)" else "+ Mark Date as Holiday",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (isHoliday) AppThemeColors.textPrimary else Color(0xFFA5B4FC),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 5. TODAY HEADER + EXTRA CLASS BUTTON
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("Classes", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = AppThemeColors.textPrimary)
                    Text("✓ Present • ✕ Absent • ⇄ Swap", fontSize = 11.sp, color = AppThemeColors.textSecondary)
                }
                if (subjects.isNotEmpty()) {
                    val isCurrentlyHoliday = heatMap[activeDate.toEpochDay()] == DayHeatStatus.CANCELLED ||
                        dateLogs.any { it.status == AttendanceStatus.CANCELLED && it.note.startsWith("Holiday") }
                    FilledTonalButton(
                        onClick = {
                            if (isCurrentlyHoliday) showHolidayExtraPrompt = true
                            else showExtraClassDialog = true
                        },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = ElevatedPill,
                            contentColor = Color(0xFFA5B4FC)
                        )
                    ) {
                        Icon(Icons.Default.Add, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Extra Class", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // 6. SCHEDULED SLOTS (COLLAPSED ON HOLIDAY)
        val isDayHoliday = heatMap[activeDate.toEpochDay()] == DayHeatStatus.CANCELLED ||
            dateLogs.any { it.status == AttendanceStatus.CANCELLED && it.note.startsWith("Holiday") }

        if (isDayHoliday && !showHolidaySlots) {
            item {
                val activeHolidayNote = remember(allLogs, activeDate) {
                    allLogs.firstOrNull {
                        it.dateEpochDay == activeDate.toEpochDay() &&
                            it.status == AttendanceStatus.CANCELLED &&
                            it.note.startsWith("Holiday:")
                    }?.note?.removePrefix("Holiday:")?.trim()
                }
                val holidayTitle = if (!activeHolidayNote.isNullOrBlank()) activeHolidayNote else "College Holiday"
                val warmGold = Color(0xFFFBBF24)
                val softLavender = Color(0xFFC4B5FD)

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(
                            androidx.compose.ui.graphics.Brush.linearGradient(
                                listOf(
                                    Color(0xFF231D3B),
                                    Color(0xFF171E31),
                                    Color(0xFF241E2C)
                                )
                            )
                        )
                        .border(
                            width = 1.dp,
                            brush = androidx.compose.ui.graphics.Brush.linearGradient(
                                listOf(
                                    warmGold.copy(alpha = 0.45f),
                                    softLavender.copy(alpha = 0.35f),
                                    AppThemeColors.borderHairline
                                )
                            ),
                            shape = RoundedCornerShape(24.dp)
                        )
                        .padding(20.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(
                                            androidx.compose.ui.graphics.Brush.radialGradient(
                                                listOf(
                                                    warmGold.copy(alpha = 0.28f),
                                                    softLavender.copy(alpha = 0.14f)
                                                )
                                            )
                                        )
                                        .border(1.dp, warmGold.copy(alpha = 0.35f), RoundedCornerShape(16.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("🌴", fontSize = 22.sp)
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        "OFF-DAY VIBES • NO CLASSES",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = warmGold,
                                        letterSpacing = 0.9.sp
                                    )
                                    Text(
                                        holidayTitle,
                                        fontSize = 19.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = AppThemeColors.textPrimary
                                    )
                                    Text(
                                        "Recharge & relax — your attendance streak is safe",
                                        fontSize = 12.sp,
                                        color = AppThemeColors.textSecondary
                                    )
                                }
                            }
                        }

                        // Status Pills Row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                                color = AppThemeColors.textPrimary.copy(alpha = 0.06f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text("🛡️", fontSize = 12.sp)
                                    Text(
                                        "0% Impact",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = EmeraldSafe
                                    )
                                }
                            }
                            Surface(
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                                color = AppThemeColors.textPrimary.copy(alpha = 0.06f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text("⏸️", fontSize = 12.sp)
                                    Text(
                                        if (daySlots.isEmpty()) "Free Day"
                                        else "${daySlots.size} ${if (daySlots.size == 1) "Class" else "Classes"} Paused",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = softLavender
                                    )
                                }
                            }
                        }

                        // Action Footer: Edit / Undo Holiday + Optional Show Schedule
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .border(0.8.dp, warmGold.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                                    .clickable {
                                        runWithAttendanceLock(activeDate, "Verify fingerprint to edit holiday") {
                                            showHolidayDialog = true
                                        }
                                    },
                                shape = RoundedCornerShape(12.dp),
                                color = warmGold.copy(alpha = 0.14f)
                            ) {
                                Box(
                                    modifier = Modifier.padding(vertical = 9.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        "Edit / Undo Holiday",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = warmGold
                                    )
                                }
                            }
                            if (daySlots.isNotEmpty()) {
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .border(0.8.dp, AppThemeColors.textPrimary.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
                                        .clickable { showHolidaySlots = true },
                                    shape = RoundedCornerShape(12.dp),
                                    color = AppThemeColors.textPrimary.copy(alpha = 0.06f)
                                ) {
                                    Box(
                                        modifier = Modifier.padding(vertical = 9.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            "View Schedule",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = AppThemeColors.textPrimary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else if (daySlots.isEmpty()) {
            item {
                Surface(
                    Modifier.fillMaxWidth().border(0.5.dp, HairlineBorder, RoundedCornerShape(20.dp)),
                    shape = RoundedCornerShape(20.dp),
                    color = SurfaceCard
                ) {
                    Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("No scheduled classes on this day", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = AppThemeColors.textPrimary)
                        Text("Tap + Extra Class above to log an ad-hoc class", fontSize = 12.sp, color = AppThemeColors.textSecondary)
                    }
                }
            }
        } else {
            if (isDayHoliday && showHolidaySlots) {
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { showHolidaySlots = false }) {
                            Text("Hide scheduled slots", fontSize = 12.sp, color = Color(0xFFA5B4FC))
                        }
                    }
                }
            }
            items(daySlots, key = { "${it.id}_${it.startTime}_${it.subjectId}" }) { slot ->
                val sub = subjectById[slot.subjectId]
                val existing = logBySlotKey[slot.subjectId to slot.startTime]
                val swappedTargetName = existing?.note
                    ?.takeIf { it.startsWith("Swapped with ") }
                    ?.removePrefix("Swapped with ")
                    ?.trim()
                val targetStatusColor = when {
                    swappedTargetName != null -> SwapPurple
                    existing?.status == AttendanceStatus.PRESENT || existing?.status == AttendanceStatus.LATE -> EmeraldSafe
                    existing?.status == AttendanceStatus.DUTY_LEAVE -> Color(0xFF38BDF8)
                    existing?.status == AttendanceStatus.ABSENT -> CoralRisk
                    existing?.status == AttendanceStatus.SUBSTITUTE -> SwapPurple
                    existing?.status == AttendanceStatus.CANCELLED -> AppThemeColors.textMuted
                    else -> HairlineBorder
                }
                val statusColor by animateColorAsState(
                    targetValue = targetStatusColor,
                    animationSpec = tween(durationMillis = 180),
                    label = "slotStatusColor"
                )

                Surface(
                    Modifier.fillMaxWidth().border(1.dp, statusColor, RoundedCornerShape(20.dp)),
                    shape = RoundedCornerShape(20.dp),
                    color = SurfaceCard
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        val isLabSlot = sub?.type == SubjectType.PRACTICAL || sub?.name?.contains("Lab", ignoreCase = true) == true
                        val displayHrs = if (isLabSlot) 2 else slot.weight
                        val liveTag = remember(activeDate, slot.startTime, displayHrs, isDayHoliday) {
                            if (isDayHoliday || activeDate != LocalDate.now()) null
                            else runCatching {
                                val rawStart = slot.startTime.substringBefore("-").substringBefore("–").trim()
                                val parts = rawStart.split(":")
                                val sh = parts[0].trim().toIntOrNull() ?: 9
                                val sm = parts.getOrNull(1)?.trim()?.take(2)?.toInt() ?: 0
                                val startMin = sh * 60 + sm
                                val endMin = startMin + (displayHrs * 60)
                                val now = java.time.LocalTime.now()
                                val nowMin = now.hour * 60 + now.minute
                                when {
                                    nowMin in startMin until endMin -> "● LIVE NOW" to EmeraldSafe
                                    nowMin in (startMin - 60) until startMin -> "UP NEXT • ${startMin - nowMin}m" to Color(0xFFA5B4FC)
                                    else -> null
                                }
                            }.getOrNull()
                        }

                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        sub?.name ?: "Subject",
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = AppThemeColors.textPrimary,
                                        maxLines = 1,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (liveTag != null) {
                                        Text(
                                            liveTag.first,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = liveTag.second,
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(liveTag.second.copy(alpha = 0.15f))
                                                .padding(horizontal = 7.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Text("${slot.startTime} • $displayHrs hr${if (displayHrs > 1) "s" else ""}", fontSize = 12.sp, color = AppThemeColors.textSecondary)
                            }
                            if (existing != null) {
                                val badgeText = if (swappedTargetName != null) {
                                    "⇄ Swapped → $swappedTargetName"
                                } else {
                                    existing.status.label
                                }
                                Text(
                                    badgeText,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = statusColor,
                                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(statusColor.copy(alpha = 0.14f)).padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            } else if (isDayHoliday) {
                                Text(
                                    "Holiday",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFFFBBF24),
                                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xFFFBBF24).copy(alpha = 0.14f)).padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                enabled = !isDayHoliday,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    runWithAttendanceLock(activeDate, "Verify fingerprint to mark Present") { viewModel.logSlot(slot.subjectId, slot.startTime, AttendanceStatus.PRESENT, 1) }
                                },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (existing?.status == AttendanceStatus.PRESENT) EmeraldSafe else ElevatedPill,
                                    contentColor = if (existing?.status == AttendanceStatus.PRESENT) Color.White else AppThemeColors.textPrimary
                                )
                            ) {
                                Text("Present", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Button(
                                enabled = !isDayHoliday,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    runWithAttendanceLock(activeDate, "Verify fingerprint to mark Absent") { viewModel.logSlot(slot.subjectId, slot.startTime, AttendanceStatus.ABSENT, 1) }
                                },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (existing?.status == AttendanceStatus.ABSENT) CoralRisk else ElevatedPill,
                                    contentColor = if (existing?.status == AttendanceStatus.ABSENT) Color.White else AppThemeColors.textPrimary
                                )
                            ) {
                                Text("Absent", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                            if (sub != null) {
                                val isSwapped = existing?.status == AttendanceStatus.SUBSTITUTE || (existing?.note?.startsWith("Swapped") == true)
                                val isEvent = existing?.status == AttendanceStatus.DUTY_LEAVE
                                val swapBorder = when {
                                    isEvent -> Color(0xFF38BDF8)
                                    isSwapped -> SwapPurple
                                    else -> SwapPurple.copy(alpha = 0.55f)
                                }
                                val swapBg = when {
                                    isEvent -> Color(0xFF38BDF8)
                                    isSwapped -> SwapPurple
                                    else -> SwapPurple.copy(alpha = 0.22f)
                                }
                                val swapFg = when {
                                    isEvent -> Color(0xFF0B1120)
                                    isSwapped -> Color.White
                                    else -> if (AppThemeColors.isDark) Color(0xFFE9D5FF) else Color(0xFF6B21A8)
                                }
                                FilledTonalButton(
                                    enabled = !isDayHoliday,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        runWithAttendanceLock(activeDate, "Verify fingerprint to swap or mark event") { swapSource = slot to sub }
                                    },
                                    modifier = Modifier.border(
                                        width = 1.dp,
                                        color = swapBorder,
                                        shape = RoundedCornerShape(50)
                                    ),
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = swapBg,
                                        contentColor = swapFg
                                    ),
                                    contentPadding = PaddingValues(horizontal = 12.dp)
                                ) {
                                    Icon(Icons.Default.SwapHoriz, "Swap", modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (isEvent) "Event" else "Swap", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
        }

        val extraDayLogs = dateLogs.filter { it.timeSlot.equals("Extra Class", ignoreCase = true) }
        if (extraDayLogs.isNotEmpty()) {
            items(extraDayLogs, key = { "today_extra_${it.id}" }) { exLog ->
                val exSub = subjects.find { it.id == exLog.subjectId }
                val exColor = when (exLog.status) {
                    AttendanceStatus.CANCELLED -> Color.Gray
                    AttendanceStatus.ABSENT -> CoralRisk
                    else -> EmeraldSafe
                }
                Surface(
                    Modifier
                        .fillMaxWidth()
                        .border(0.8.dp, Color(0xFF38BDF8).copy(alpha = 0.45f), RoundedCornerShape(20.dp)),
                    shape = RoundedCornerShape(20.dp),
                    color = SurfaceCard
                ) {
                    Row(
                        Modifier.padding(horizontal = 18.dp, vertical = 14.dp).fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    exSub?.name ?: "Extra Class",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = AppThemeColors.textPrimary
                                )
                                Surface(shape = CircleShape, color = Color(0xFF38BDF8).copy(alpha = 0.16f)) {
                                    Text(
                                        "★ Extra",
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF38BDF8)
                                    )
                                }
                            }
                            Text(
                                "${exLog.note.ifBlank { "Ad-hoc session" }} • ${if (exSub?.type == com.foss.attendease.data.SubjectType.PRACTICAL || exSub?.name?.contains("Lab", ignoreCase = true) == true) "2h Lab" else "1h"}",
                                fontSize = 12.sp,
                                color = AppThemeColors.textSecondary
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(shape = CircleShape, color = exColor.copy(alpha = 0.16f)) {
                                Text(
                                    exLog.status.label,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = exColor
                                )
                            }
                            IconButton(
                                onClick = {
                                    runWithAttendanceLock(activeDate, "Verify fingerprint to delete extra class") {
                                        viewModel.deleteLog(exLog)
                                    }
                                },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = "Delete Extra Class",
                                    tint = AppThemeColors.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 8. SUBJECT PULSE LIST
        if (analytics.isNotEmpty()) {
            item {
                Text("Subject Breakdown", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = AppThemeColors.textPrimary)
            }
            items(analytics, key = { "min_sub_${it.subject.id}" }) { item ->
                val accent = when {
                    item.isBelowTarget -> CoralRisk
                    item.isBorderline -> AmberWarn
                    else -> EmeraldSafe
                }
                Surface(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .border(0.5.dp, HairlineBorder, RoundedCornerShape(18.dp))
                        .clickable { onOpenSubject(item.subject.id) },
                    shape = RoundedCornerShape(18.dp),
                    color = SurfaceCard
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text(item.subject.name, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = AppThemeColors.textPrimary, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            Text(item.advisoryText, fontSize = 12.sp, color = AppThemeColors.textSecondary)
                        }
                        Text(
                            String.format(Locale.US, "%.1f%%", item.percentage),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = accent
                        )
                    }
                }
            }
        }
    }

    // VISUAL CLASS SWAP & EVENT DIALOG
    swapSource?.let { (slot, origSub) ->
        AlertDialog(
            onDismissRequest = { swapSource = null },
        modifier = Modifier
            .clip(RoundedCornerShape(28.dp))
            .border(
                width = 1.dp,
                brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                    listOf(AppThemeColors.textPrimary.copy(alpha = 0.24f), AppThemeColors.textPrimary.copy(alpha = 0.05f))
                ),
                shape = RoundedCornerShape(28.dp)
            ),
        shape = RoundedCornerShape(28.dp),
        containerColor = AppThemeColors.glassSurface,
            title = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.SwapHoriz, null, tint = if (AppThemeColors.isDark) Color(0xFFD8B4FE) else Color(0xFF7E22CE))
                        Text("Swap or Event", color = AppThemeColors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    }
                    Text("${origSub.name} • ${slot.startTime}", fontSize = 12.sp, color = AppThemeColors.textSecondary)
                }
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Section 1: Event (Workshop / Seminar — credits attendance to this subject)
                    Text(
                        "ATTENDING EVENT (CREDITS ${origSub.name.uppercase()})",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF38BDF8),
                        letterSpacing = 0.8.sp
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            "Workshop / Seminar",
                            "Guest Lecture",
                            "Hackathon / Tech Fest",
                            "Department Event"
                        ).forEach { reason ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFF38BDF8).copy(alpha = 0.14f))
                                    .border(1.dp, Color(0xFF38BDF8).copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        viewModel.logSlot(
                                            slot.subjectId,
                                            slot.startTime,
                                            AttendanceStatus.DUTY_LEAVE,
                                            1,
                                            reason
                                        )
                                        swapSource = null
                                    }
                                    .padding(horizontal = 12.dp, vertical = 9.dp)
                            ) {
                                Text(
                                    "★ $reason",
                                    color = Color(0xFF7DD3FC),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = Color(0xFF232B3D))

                    // Section 2: Swap with another subject
                    val baseStart = slot.startTime.substringBefore(" -").trim()
                    val existingOrigLog = allLogs.find {
                        it.subjectId == slot.subjectId &&
                            it.dateEpochDay == activeDate.toEpochDay() &&
                            it.timeSlot.substringBefore(" -").trim() == baseStart
                    }
                    val existingSubLog = allLogs.find {
                        it.dateEpochDay == activeDate.toEpochDay() &&
                            it.timeSlot.substringBefore(" -").trim() == baseStart &&
                            it.status == AttendanceStatus.SUBSTITUTE &&
                            it.note == "Sub for ${origSub.name}"
                    }
                    val currentSwappedName = existingOrigLog?.note
                        ?.takeIf { it.startsWith("Swapped with ") }
                        ?.removePrefix("Swapped with ")
                        ?.trim()

                    Text(
                        "OR SWAP WITH ANOTHER SUBJECT",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (AppThemeColors.isDark) Color(0xFFD8B4FE) else Color(0xFF7E22CE),
                        letterSpacing = 0.8.sp
                    )
                    if (!currentSwappedName.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = SwapPurple.copy(alpha = 0.16f),
                            border = androidx.compose.foundation.BorderStroke(0.8.dp, SwapPurple.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                "⇄ Currently swapped with $currentSwappedName",
                                color = Color(0xFFE9D5FF),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                    val others = subjects.filter { it.id != origSub.id }
                    if (others.isEmpty()) {
                        Text("Add at least one more subject in Subjects tab to swap.", fontSize = 12.sp, color = AmberWarn)
                    } else {
                        others.forEach { targetSub ->
                            val isSelectedSwap = (existingSubLog?.subjectId == targetSub.id) ||
                                (currentSwappedName != null && currentSwappedName.equals(targetSub.name, ignoreCase = true))
                            val subStat = analytics.find { it.subject.id == targetSub.id }
                            val pctText = subStat?.let { String.format(Locale.US, "%.0f%%", it.percentage) } ?: ""
                            val pctColor = when {
                                subStat == null -> AppThemeColors.textSecondary
                                subStat.isBelowTarget -> CoralRisk
                                else -> EmeraldSafe
                            }
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .border(
                                        if (isSelectedSwap) 1.5.dp else 0.5.dp,
                                        if (isSelectedSwap) SwapPurple else SwapPurple.copy(alpha = 0.45f),
                                        RoundedCornerShape(14.dp)
                                    )
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        val neededWrites = if (existingSubLog != null && existingSubLog.subjectId != targetSub.id) 3 else 2
                                        viewModel.allowOneTimeVerifiedEdit(neededWrites)
                                        if (existingSubLog != null && existingSubLog.subjectId != targetSub.id) {
                                            viewModel.deleteLog(existingSubLog)
                                        }
                                        viewModel.logSlot(slot.subjectId, slot.startTime, AttendanceStatus.CANCELLED, 1, "Swapped with ${targetSub.name}")
                                        viewModel.logSlot(targetSub.id, slot.startTime, AttendanceStatus.SUBSTITUTE, 1, "Sub for ${origSub.name}")
                                        swapSource = null
                                    },
                                shape = RoundedCornerShape(14.dp),
                                color = if (isSelectedSwap) SwapPurple.copy(alpha = 0.22f) else ElevatedPill
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(targetSub.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = AppThemeColors.textPrimary)
                                        if (isSelectedSwap) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = SwapPurple.copy(alpha = 0.35f)
                                            ) {
                                                Text(
                                                    "✓ Selected",
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color(0xFFF3E8FF),
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                    if (pctText.isNotEmpty()) {
                                        Text(pctText, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = pctColor)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { swapSource = null }) { Text("Cancel", color = AppThemeColors.textSecondary) } }
        )
    }

    // + EXTRA CLASS DIALOG (Redesigned Dark OLED, No Late, Live % Preview)
    if (showExtraClassDialog && subjects.isNotEmpty()) {
        val dlgCardBg = Color(0xFF121620)
        val dlgPillBg = Color(0xFF1A2030)
        val dlgBorder = Color(0xFF263042)
        val dlgPurple = Color(0xFF8B5CF6)
        val dlgGreen = Color(0xFF10B981)
        val dlgRed = Color(0xFFEF4444)

        var chosenSub by remember { mutableStateOf(subjects.first()) }
        var weight by remember {
            mutableIntStateOf(
                1
            )
        }
        var status by remember { mutableStateOf(AttendanceStatus.PRESENT) }
        var sessionTag by remember { mutableStateOf("Extra Lecture") }

        val subLogs = remember(allLogs, chosenSub.id) {
            allLogs.filter { it.subjectId == chosenSub.id }
        }
        val curAtt = remember(subLogs) {
            subLogs.filter {
                it.status == AttendanceStatus.PRESENT ||
                    it.status == AttendanceStatus.LATE ||
                    it.status == AttendanceStatus.SUBSTITUTE
            }.sumOf { it.weight }
        }
        val curCond = remember(subLogs) {
            subLogs.filter { it.status != AttendanceStatus.CANCELLED }.sumOf { it.weight }
        }
        val curPct = if (curCond > 0) (curAtt * 100f / curCond) else 100f
        val newAtt = curAtt + if (status == AttendanceStatus.PRESENT || status == AttendanceStatus.DUTY_LEAVE) weight else 0
        val newCond = curCond + weight
        val newPct = if (newCond > 0) (newAtt * 100f / newCond) else 100f
        val deltaPct = newPct - curPct
        val targetPct = chosenSub.targetPercentage.toFloat()
        val dateChipLabel = remember(activeDate) {
            activeDate.format(java.time.format.DateTimeFormatter.ofPattern("EEE, dd MMM", java.util.Locale.ENGLISH))
        }

        androidx.compose.ui.window.Dialog(onDismissRequest = { showExtraClassDialog = false }) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, dlgPurple.copy(alpha = 0.35f), RoundedCornerShape(26.dp)),
                shape = RoundedCornerShape(26.dp),
                color = dlgCardBg
            ) {
                Column(
                    modifier = Modifier
                        .padding(18.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Header with Date Badge
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(dlgPurple.copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Add, null, tint = dlgPurple, modifier = Modifier.size(20.dp))
                            }
                            Column {
                                Text("Log Extra Class", color = AppThemeColors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                                Text("Ad-hoc lecture or makeup lab", color = AppThemeColors.textSecondary, fontSize = 11.sp)
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = dlgPurple.copy(alpha = 0.16f)
                        ) {
                            Text(
                                dateChipLabel,
                                color = Color(0xFFC4B5FD),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    // 1. Subject Grid (2 Columns - Zero Text Clipping)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "SELECT SUBJECT",
                            color = AppThemeColors.textSecondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        )
                        subjects.chunked(2).forEach { rowSubs ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowSubs.forEach { s ->
                                    val isSelected = chosenSub.id == s.id
                                    val isLabSub = s.type == SubjectType.PRACTICAL || s.name.contains("Lab", ignoreCase = true)
                                    val sLogs = allLogs.filter { it.subjectId == s.id }
                                    val sAtt = sLogs.filter {
                                        it.status == AttendanceStatus.PRESENT ||
                                            it.status == AttendanceStatus.LATE ||
                                            it.status == AttendanceStatus.SUBSTITUTE
                                    }.sumOf { it.weight }
                                    val sCond = sLogs.filter { it.status != AttendanceStatus.CANCELLED }.sumOf { it.weight }
                                    val sPctStr = if (sCond > 0) {
                                        String.format(java.util.Locale.ENGLISH, "%.0f%%", sAtt * 100f / sCond)
                                    } else "New"

                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(14.dp))
                                            .border(
                                                width = if (isSelected) 1.5.dp else 0.6.dp,
                                                color = if (isSelected) dlgPurple else dlgBorder,
                                                shape = RoundedCornerShape(14.dp)
                                            )
                                            .clickable {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                chosenSub = s
                                                weight = 1
                                                sessionTag = if (isLabSub) "Makeup Lab" else "Extra Lecture"
                                            },
                                        shape = RoundedCornerShape(14.dp),
                                        color = if (isSelected) dlgPurple.copy(alpha = 0.16f) else dlgPillBg
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    if (isLabSub) "LAB" else "TH",
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = if (isLabSub) Color(0xFF38BDF8) else Color(0xFFA5B4FC)
                                                )
                                                Text(
                                                    sPctStr,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = AppThemeColors.textSecondary
                                                )
                                            }
                                            Text(
                                                s.name,
                                                color = AppThemeColors.textPrimary,
                                                fontSize = 12.sp,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                maxLines = 2,
                                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                                lineHeight = 15.sp
                                            )
                                        }
                                    }
                                }
                                if (rowSubs.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }

                    // 2. Duration Pills
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "DURATION",
                            color = AppThemeColors.textSecondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(1 to "1 Att (Std)", 2 to "2 Att", 3 to "3 Att").forEach { (hrs, lbl) ->
                                val active = weight == hrs
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .border(
                                            width = if (active) 1.2.dp else 0.6.dp,
                                            color = if (active) dlgPurple else dlgBorder,
                                            shape = RoundedCornerShape(12.dp)
                                        )
                                        .clickable {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            weight = hrs
                                        },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (active) dlgPurple.copy(alpha = 0.18f) else dlgPillBg
                                ) {
                                    Box(
                                        modifier = Modifier.padding(vertical = 9.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            lbl,
                                            color = if (active) AppThemeColors.textPrimary else AppThemeColors.textSecondary,
                                            fontSize = 12.sp,
                                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 3. Session Reason Tag
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "CLASS TYPE",
                            color = AppThemeColors.textSecondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf("Extra Lecture", "Workshop / Seminar", "Makeup Lab", "Guest Lecture", "Remedial").forEach { tag ->
                                val active = sessionTag == tag
                                Surface(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .border(
                                            width = if (active) 1.dp else 0.5.dp,
                                            color = if (active) Color(0xFF38BDF8) else dlgBorder,
                                            shape = RoundedCornerShape(10.dp)
                                        )
                                        .clickable {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            sessionTag = tag
                                        },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (active) Color(0xFF38BDF8).copy(alpha = 0.16f) else dlgPillBg
                                ) {
                                    Text(
                                        tag,
                                        color = if (active) Color(0xFF7DD3FC) else AppThemeColors.textSecondary,
                                        fontSize = 11.sp,
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }

                    // 4. Status Cards (Present / Absent Only — Late Removed)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "ATTENDANCE STATUS",
                            color = AppThemeColors.textSecondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            listOf(
                                Triple(AttendanceStatus.PRESENT, "✓ Present", dlgGreen),
                                Triple(AttendanceStatus.DUTY_LEAVE, "★ Event", Color(0xFF38BDF8)),
                                Triple(AttendanceStatus.ABSENT, "✕ Absent", dlgRed)
                            ).forEach { (st, label, accent) ->
                                val active = status == st
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .border(
                                            width = if (active) 1.5.dp else 0.6.dp,
                                            color = if (active) accent else dlgBorder,
                                            shape = RoundedCornerShape(14.dp)
                                        )
                                        .clickable {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            status = st
                                        },
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (active) accent.copy(alpha = 0.18f) else dlgPillBg
                                ) {
                                    Box(
                                        modifier = Modifier.padding(vertical = 12.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            label,
                                            color = if (active) accent else AppThemeColors.textSecondary,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 5. Live Before -> After Attendance Impact Preview
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(0.6.dp, dlgBorder, RoundedCornerShape(14.dp)),
                        shape = RoundedCornerShape(14.dp),
                        color = dlgPillBg
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("Projected Attendance", color = AppThemeColors.textSecondary, fontSize = 11.sp)
                                Text(
                                    String.format(java.util.Locale.ENGLISH, "%.1f%% → %.1f%%", curPct, newPct),
                                    color = AppThemeColors.textPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = (if (newPct >= targetPct) dlgGreen else dlgRed).copy(alpha = 0.16f)
                            ) {
                                Text(
                                    String.format(
                                        java.util.Locale.ENGLISH,
                                        "%+.1f%% • %s",
                                        deltaPct,
                                        if (newPct >= targetPct) "Safe" else "Below ${chosenSub.targetPercentage}%"
                                    ),
                                    color = if (newPct >= targetPct) dlgGreen else dlgRed,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    // 6. Action Buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            modifier = Modifier
                                .weight(0.38f)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { showExtraClassDialog = false },
                            shape = RoundedCornerShape(14.dp),
                            color = dlgPillBg
                        ) {
                            Box(
                                modifier = Modifier.padding(vertical = 13.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Cancel", color = AppThemeColors.textSecondary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            }
                        }
                        Surface(
                            modifier = Modifier
                                .weight(0.62f)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    runWithAttendanceLock(activeDate, "Verify fingerprint to add extra class") {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        viewModel.logSlot(chosenSub.id, "Extra Class", status, weight, sessionTag)
                                        showExtraClassDialog = false
                                    }
                                },
                            shape = RoundedCornerShape(14.dp),
                            color = dlgPurple
                        ) {
                            Box(
                                modifier = Modifier.padding(vertical = 13.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Save Extra Class", color = AppThemeColors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            }
                        }
                    }
                }
            }
        }
    }

    // BUNK & RECOVERY PLANNER BOTTOM SHEET
    if (showPlanner) {
        var plannerMode by remember { mutableIntStateOf(0) } // 0 = Skip, 1 = Recovery, 2 = Full Sem Budget
        var daysCount by remember { mutableIntStateOf(2) }
        var startOffsetDays by remember { mutableIntStateOf(1) } // 0 = Today, 1 = Tomorrow
        var collegeDaysOnly by remember { mutableStateOf(true) }
        val semEndEpoch by viewModel.semesterEndEpochDay.collectAsState()
        val semEndDate = remember(semEndEpoch) { LocalDate.ofEpochDay(semEndEpoch) }
        val plannerSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

        val simStartDate = remember(startOffsetDays) { LocalDate.now().plusDays(startOffsetDays.toLong()) }

        val markedHolidayEpochs = remember(allLogs) {
            allLogs.filter { it.status == AttendanceStatus.CANCELLED && it.note.startsWith("Holiday") }
                .map { it.dateEpochDay }
                .toSet()
        }

        // Compute simulated dates list (skipping marked Holidays automatically)
        val simulatedDates = remember(simStartDate, daysCount, collegeDaysOnly, allSlots, plannerMode, semEndDate, markedHolidayEpochs) {
            val result = mutableListOf<LocalDate>()
            if (plannerMode == 2) {
                var cursor = LocalDate.now().plusDays(1)
                var guard = 0
                while (!cursor.isAfter(semEndDate) && guard < 220) {
                    val isHol = cursor.toEpochDay() in markedHolidayEpochs
                    val hasClasses = allSlots.any { it.dayOfWeek == cursor.dayOfWeek.value }
                    if (hasClasses && !isHol) result.add(cursor)
                    cursor = cursor.plusDays(1)
                    guard++
                }
            } else {
                var cursor = simStartDate
                var guard = 0
                while (result.size < daysCount && guard < 60) {
                    val isHol = cursor.toEpochDay() in markedHolidayEpochs
                    val hasClasses = allSlots.any { it.dayOfWeek == cursor.dayOfWeek.value }
                    if (!isHol && (!collegeDaysOnly || hasClasses)) {
                        result.add(cursor)
                    }
                    cursor = cursor.plusDays(1)
                    guard++
                }
            }
            result
        }

        data class SimRow(
            val name: String,
            val target: Int,
            val curPct: Float?,
            val newPct: Float?,
            val simHours: Int,
            val statusText: String,
            val isSafe: Boolean
        )

        val simRows = remember(analytics, allLogs, allSlots, simulatedDates, plannerMode) {
            analytics.map { item ->
                val sub = item.subject
                val addedHrs = simulatedDates.sumOf { d ->
                    allSlots.count { it.subjectId == sub.id && it.dayOfWeek == d.dayOfWeek.value }
                }
                val subLogs = allLogs.filter { it.subjectId == sub.id }
                val curAtt = subLogs.count {
                    it.status == AttendanceStatus.PRESENT || it.status == AttendanceStatus.LATE || it.status == AttendanceStatus.SUBSTITUTE
                }
                val curTot = subLogs.count { it.status != AttendanceStatus.CANCELLED }
                val curPct = if (curTot > 0) (curAtt * 100f / curTot) else null
                val newAtt = if (plannerMode == 1 || plannerMode == 2) curAtt + addedHrs else curAtt
                val newTot = curTot + addedHrs
                val newPct = if (newTot > 0) (newAtt * 100f / newTot) else null

                val tgt = sub.targetPercentage
                val isSafe = newPct == null || newPct >= tgt
                val statusText = when {
                    newPct == null -> "No classes conducted or scheduled"
                    plannerMode == 2 -> {
                        val finalSemTotal = curTot + addedHrs
                        val maxTotalMissAllowed = kotlin.math.floor(finalSemTotal * (1.0 - tgt / 100.0)).toInt()
                        val alreadyMissed = (curTot - curAtt).coerceAtLeast(0)
                        val remainingBunkBudget = (maxTotalMissAllowed - alreadyMissed).coerceAtLeast(0)
                        if (newPct >= tgt) {
                            "Sem Bunk Budget: $remainingBunkBudget class(s) left (out of $addedHrs rem)"
                        } else {
                            "Even 100% attendance reaches ${String.format(Locale.ENGLISH, "%.1f%%", newPct)} (below $tgt%)"
                        }
                    }
                    newPct >= tgt -> {
                        val extraSkip = kotlin.math.floor((newAtt * 100.0 / tgt) - newTot).toInt().coerceAtLeast(0)
                        if (extraSkip > 0) "Safe • Can still skip $extraSkip class(s)" else "On edge • 0 skip buffer"
                    }
                    else -> {
                        val needAttend = kotlin.math.ceil(((tgt * newTot) - (100.0 * newAtt)) / (100.0 - tgt)).toInt().coerceAtLeast(1)
                        "Below $tgt% • Attend next $needAttend class(s) to recover"
                    }
                }
                SimRow(
                    name = sub.name,
                    target = tgt,
                    curPct = curPct,
                    newPct = newPct,
                    simHours = addedHrs,
                    statusText = statusText,
                    isSafe = isSafe
                )
            }.filter { it.curPct != null || it.simHours > 0 }
        }

        val safeCount = simRows.count { it.isSafe }
        val riskCount = simRows.size - safeCount
        val totalSimHours = simRows.sumOf { it.simHours }

        val overallCurPct = if (report.totalConductedHrs > 0) (report.totalAttendedHrs * 100f) / report.totalConductedHrs else 0f
        val overallNewConducted = report.totalConductedHrs + totalSimHours
        val overallNewAttended = when (plannerMode) {
            0 -> report.totalAttendedHrs
            else -> report.totalAttendedHrs + totalSimHours
        }
        val overallNewPct = if (overallNewConducted > 0) (overallNewAttended * 100f) / overallNewConducted else overallCurPct
        val overallSafe = overallNewPct >= 75f

        ModalBottomSheet(
            onDismissRequest = { showPlanner = false },
            sheetState = plannerSheetState,
            containerColor = OledBg,
            dragHandle = { BottomSheetDefaults.DragHandle(color = Color(0xFF334155)) }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 1. Minimal Header + Overall Impact Pill
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Planner", color = AppThemeColors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 22.sp)
                        Text(
                            if (simulatedDates.isNotEmpty()) {
                                val firstStr = simulatedDates.first().format(DateTimeFormatter.ofPattern("d MMM"))
                                val lastStr = simulatedDates.last().format(DateTimeFormatter.ofPattern("d MMM"))
                                val rangeStr = if (firstStr == lastStr) firstStr else "$firstStr – $lastStr"
                                "$rangeStr • $totalSimHours ${if (totalSimHours == 1) "class" else "classes"}"
                            } else "No classes in range",
                            color = AppThemeColors.textSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = (if (overallSafe) EmeraldSafe else CoralRisk).copy(alpha = 0.14f),
                        border = androidx.compose.foundation.BorderStroke(0.5.dp, (if (overallSafe) EmeraldSafe else CoralRisk).copy(alpha = 0.4f))
                    ) {
                        Text(
                            String.format(Locale.US, "%.1f%% → %.1f%%", overallCurPct, overallNewPct),
                            color = if (overallSafe) EmeraldSafe else CoralRisk,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                // 2. Clean Segmented Mode Bar
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = SurfaceCard,
                    modifier = Modifier.fillMaxWidth().border(0.5.dp, HairlineBorder, RoundedCornerShape(14.dp))
                ) {
                    Row(Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(0 to "Skip", 1 to "Attend", 2 to "Sem Budget").forEach { (mIdx, mLabel) ->
                            val active = plannerMode == mIdx
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (active) IndigoAccent else Color.Transparent)
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        plannerMode = mIdx
                                    }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    mLabel,
                                    fontSize = 12.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    color = if (active) AppThemeColors.textPrimary else AppThemeColors.textSecondary
                                )
                            }
                        }
                    }
                }

                // 3. Compact Single-Row Control Bar
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = SurfaceCard,
                    modifier = Modifier.fillMaxWidth().border(0.5.dp, HairlineBorder, RoundedCornerShape(14.dp))
                ) {
                    if (plannerMode == 2) {
                        Row(
                            Modifier.padding(horizontal = 14.dp, vertical = 10.dp).fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("Sem End", fontSize = 11.sp, color = AppThemeColors.textSecondary)
                                Text(
                                    semEndDate.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = AppThemeColors.textPrimary
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(
                                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(ElevatedPill).clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.setSemesterEndDate(semEndDate.minusWeeks(1))
                                    }.padding(horizontal = 10.dp, vertical = 6.dp)
                                ) { Text("−1w", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = AppThemeColors.textPrimary) }
                                Box(
                                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(ElevatedPill).clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.setSemesterEndDate(semEndDate.plusWeeks(1))
                                    }.padding(horizontal = 10.dp, vertical = 6.dp)
                                ) { Text("+1w", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = AppThemeColors.textPrimary) }
                            }
                        }
                    } else {
                        Row(
                            Modifier.padding(horizontal = 12.dp, vertical = 9.dp).fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(0 to "Today", 1 to "Tomorrow").forEach { (off, lbl) ->
                                    val sel = startOffsetDays == off
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (sel) ElevatedPill else Color.Transparent)
                                            .border(0.5.dp, if (sel) Color(0xFF475569) else Color.Transparent, RoundedCornerShape(8.dp))
                                            .clickable {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                startOffsetDays = off
                                            }
                                            .padding(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Text(lbl, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (sel) AppThemeColors.textPrimary else AppThemeColors.textSecondary)
                                    }
                                }
                            }

                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(
                                    modifier = Modifier.size(28.dp).clip(CircleShape).background(ElevatedPill).clickable {
                                        if (daysCount > 1) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            daysCount--
                                        }
                                    },
                                    contentAlignment = Alignment.Center
                                ) { Text("−", color = AppThemeColors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp) }

                                Text(
                                    "$daysCount ${if (daysCount == 1) "day" else "days"}",
                                    color = AppThemeColors.textPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )

                                Box(
                                    modifier = Modifier.size(28.dp).clip(CircleShape).background(ElevatedPill).clickable {
                                        if (daysCount < 14) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            daysCount++
                                        }
                                    },
                                    contentAlignment = Alignment.Center
                                ) { Text("+", color = AppThemeColors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp) }
                            }
                        }
                    }
                }

                // 4. Minimal Subject Impact List
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 36.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(max = 340.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(simRows) { row ->
                        val accent = if (row.isSafe) EmeraldSafe else CoralRisk
                        val curStr = row.curPct?.let { String.format(Locale.US, "%.0f%%", it) } ?: "—"
                        val newStr = row.newPct?.let { String.format(Locale.US, "%.1f%%", it) } ?: "—"
                        val delta = if (row.curPct != null && row.newPct != null) row.newPct - row.curPct else 0f
                        val deltaStr = when {
                            delta > 0.05f -> String.format(Locale.US, "+%.1f%%", delta)
                            delta < -0.05f -> String.format(Locale.US, "%.1f%%", delta)
                            else -> "0%"
                        }

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = SurfaceCard,
                            modifier = Modifier.fillMaxWidth().border(0.5.dp, HairlineBorder, RoundedCornerShape(14.dp))
                        ) {
                            Row(
                                Modifier.padding(horizontal = 14.dp, vertical = 12.dp).fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f).padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        row.name,
                                        color = AppThemeColors.textPrimary,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                    )
                                    Text(
                                        row.statusText,
                                        fontSize = 11.sp,
                                        color = if (row.isSafe) AppThemeColors.textSecondary else CoralRisk,
                                        maxLines = 1,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    if (row.simHours > 0) {
                                        Text(
                                            deltaStr,
                                            color = accent,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(accent.copy(alpha = 0.14f))
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    Text(
                                        "$curStr → $newStr",
                                        color = if (row.simHours > 0) accent else AppThemeColors.textSecondary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (showHolidayDialog) {
        val alreadyHoliday = (heatMap[activeDate.toEpochDay()] == DayHeatStatus.CANCELLED || dateLogs.any { it.status == AttendanceStatus.CANCELLED && it.note.startsWith("Holiday") })
        val existingNote = remember(allLogs, activeDate) {
            allLogs.firstOrNull {
                it.dateEpochDay == activeDate.toEpochDay() &&
                    it.status == AttendanceStatus.CANCELLED &&
                    it.note.startsWith("Holiday:")
            }?.note?.removePrefix("Holiday:")?.trim() ?: ""
        }
        var holidayNote by remember(activeDate, alreadyHoliday) { mutableStateOf(existingNote) }
        var holidayDays by remember(activeDate, alreadyHoliday) { mutableIntStateOf(1) }
        val presets = listOf(
            "🎉 Public Holiday",
            "🎪 College Fest",
            "📚 Exam Prep",
            "🏠 Personal",
            "🩺 Medical"
        )
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

        ModalBottomSheet(
            onDismissRequest = { showHolidayDialog = false },
            sheetState = sheetState,
            containerColor = Color(0xFF151A26),
            dragHandle = { BottomSheetDefaults.DragHandle(color = Color(0xFF475569)) }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Header with Lavender Icon Badge
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(Color(0xFFA5B4FC).copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.EventBusy,
                            contentDescription = null,
                            tint = Color(0xFFA5B4FC),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            if (alreadyHoliday) "Holiday Details" else "Mark Date as Holiday",
                            color = AppThemeColors.textPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 19.sp
                        )
                        Text(
                            activeDate.format(DateTimeFormatter.ofPattern("EEEE, dd MMM yyyy", Locale.ENGLISH)),
                            fontSize = 12.sp,
                            color = Color(0xFFA5B4FC),
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                // Styled Note Input Box with Clear Action
                OutlinedTextField(
                    value = holidayNote,
                    onValueChange = { holidayNote = it },
                    placeholder = {
                        Text(
                            "Add reason (e.g. Diwali, TechFest, Medical...)",
                            fontSize = 13.sp,
                            color = AppThemeColors.textMuted
                        )
                    },
                    trailingIcon = {
                        if (holidayNote.isNotEmpty()) {
                            IconButton(onClick = { holidayNote = "" }) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = "Clear",
                                    tint = AppThemeColors.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = Color(0xFF1C2232),
                        unfocusedContainerColor = Color(0xFF1C2232),
                        focusedBorderColor = Color(0xFFA5B4FC),
                        unfocusedBorderColor = AppThemeColors.textPrimary.copy(alpha = 0.10f),
                        focusedTextColor = AppThemeColors.textPrimary,
                        unfocusedTextColor = AppThemeColors.textPrimary,
                        cursorColor = Color(0xFFA5B4FC)
                    )
                )

                // Single-Row Horizontal Quick Chips
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "QUICK TAGS",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = AppThemeColors.textMuted,
                        letterSpacing = 0.8.sp
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(presets) { tag ->
                            val cleanTag = tag.substringAfter(" ")
                            val isSelected = holidayNote.equals(cleanTag, ignoreCase = true) || holidayNote == tag
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    holidayNote = if (isSelected) "" else cleanTag
                                },
                                label = { Text(tag, fontSize = 12.sp, fontWeight = FontWeight.Medium) },
                                shape = RoundedCornerShape(11.dp)
                            )
                        }
                    }
                }

                if (!alreadyHoliday) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "DURATION (FESTIVAL / EXAM BREAK)",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = AppThemeColors.textMuted,
                            letterSpacing = 0.8.sp
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(listOf(1 to "1 Day", 2 to "2 Days", 3 to "3 Days", 5 to "5 Days", 7 to "1 Week")) { (dVal, dLabel) ->
                                FilterChip(
                                    selected = holidayDays == dVal,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        holidayDays = dVal
                                    },
                                    label = { Text(dLabel, fontSize = 12.sp, fontWeight = FontWeight.Medium) },
                                    shape = RoundedCornerShape(11.dp)
                                )
                            }
                        }
                    }
                }

                // Balanced Action Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (alreadyHoliday) {
                        OutlinedButton(
                            onClick = {
                                viewModel.allowOneTimeVerifiedEdit()
                                viewModel.toggleDayHoliday(activeDate)
                                showHolidayDialog = false
                            },
                            modifier = Modifier.weight(1f).height(46.dp),
                            shape = RoundedCornerShape(13.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, CoralRisk.copy(alpha = 0.5f))
                        ) {
                            Text("Undo Holiday", color = CoralRisk, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        }
                    }
                    Button(
                        onClick = {
                            viewModel.allowOneTimeVerifiedEdit()
                            if (alreadyHoliday) {
                                viewModel.updateHolidayNote(activeDate, holidayNote)
                            } else {
                                viewModel.toggleDayHoliday(activeDate, holidayNote, holidayDays)
                            }
                            showHolidayDialog = false
                        },
                        modifier = Modifier.weight(1.3f).height(46.dp),
                        shape = RoundedCornerShape(13.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFA5B4FC),
                            contentColor = Color(0xFF0F172A)
                        )
                    ) {
                        Text(
                            when {
                                alreadyHoliday -> "Save Note"
                                holidayDays > 1 -> "Mark $holidayDays Days Holiday"
                                else -> "Mark Holiday"
                            },
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    }
                }
            }
        }
    }

    if (showHolidayExtraPrompt) {
        AlertDialog(
            onDismissRequest = { showHolidayExtraPrompt = false },
            containerColor = SurfaceCard,
            title = { Text("Holiday Active", color = AppThemeColors.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "This date is marked as a Holiday. Do you want to log an Extra Class while keeping regular classes marked as Holiday, or Undo Holiday first?",
                    fontSize = 13.sp,
                    color = AppThemeColors.textSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showHolidayExtraPrompt = false
                    showExtraClassDialog = true
                }) {
                    Text("Log Extra Class", color = Color(0xFFA5B4FC), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        runWithAttendanceLock(activeDate, "Verify fingerprint to undo holiday") {
                            viewModel.toggleDayHoliday(activeDate)
                        }
                        showHolidayExtraPrompt = false
                    }) {
                        Text("Undo Holiday", color = CoralRisk, fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(onClick = { showHolidayExtraPrompt = false }) {
                        Text("Cancel", color = AppThemeColors.textSecondary)
                    }
                }
            }
        )
    }
}

@Composable
private fun StatChip(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.clip(RoundedCornerShape(12.dp)).background(ElevatedPill).padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(value, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = accent, maxLines = 1)
        Text(label, fontSize = 10.sp, color = AppThemeColors.textSecondary, maxLines = 1)
    }
}

@Composable
private fun LegendRing(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(color.copy(alpha = 0.18f))
                .border(1.5.dp, color, CircleShape)
        )
        Text(label, fontSize = 10.sp, color = AppThemeColors.textSecondary)
    }
}
