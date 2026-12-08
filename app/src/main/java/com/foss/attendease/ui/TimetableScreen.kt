package com.foss.attendease.ui

import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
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
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foss.attendease.data.SubjectType
import com.foss.attendease.data.TimetableSlot
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter

private val OledBg @Composable get() = AppThemeColors.bgPrimary
private val SurfaceCard @Composable get() = AppThemeColors.surfaceCard
private val ElevatedPill @Composable get() = AppThemeColors.surfaceElevated
private val HairlineBorder @Composable get() = AppThemeColors.borderHairline
private val IndigoAccent = Color(0xFF6366F1)
private val EmeraldLab = Color(0xFF10B981)
private val AmberWarn = Color(0xFFF59E0B)
private val CoralDel = Color(0xFFEF4444)

private fun addHoursToTimeStr(start: String, hours: Int): String {
    val parsed = runCatching { LocalTime.parse(start.trim().padStart(5, '0')) }.getOrNull() ?: return start
    return parsed.plusHours(hours.toLong()).format(DateTimeFormatter.ofPattern("HH:mm"))
}

private fun nextStartSkippingBreak(lastEnd: String): String {
    val clean = lastEnd.trim().padStart(5, '0')
    return if (clean == "13:30") "14:00" else clean
}

private fun parseTimeToMinutes(raw: String): Int? {
    val clean = raw.trim()
    val parts = clean.split(":")
    if (parts.size != 2) return null
    val h = parts[0].trim().toIntOrNull() ?: return null
    val m = parts[1].trim().take(2).toIntOrNull() ?: return null
    if (h !in 0..23 || m !in 0..59) return null
    return h * 60 + m
}

private fun slotsOverlap(startA: String, endA: String, startB: String, endB: String): Boolean {
    val a1 = parseTimeToMinutes(startA) ?: return startA.trim() == startB.trim()
    val a2 = parseTimeToMinutes(endA) ?: (a1 + 60)
    val b1 = parseTimeToMinutes(startB) ?: return startA.trim() == startB.trim()
    val b2 = parseTimeToMinutes(endB) ?: (b1 + 60)
    return a1 < b2 && a2 > b1
}

@Composable
fun TimetableScreen(viewModel: AcademicViewModel, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val subjects by viewModel.subjects.collectAsState()
    val allSlots by viewModel.allSlots.collectAsState()
    val structureLocked by viewModel.structureLocked.collectAsState()
    val haptic = LocalHapticFeedback.current

    fun runWithTimetableAuth(reason: String, action: () -> Unit) {
        if (!structureLocked) {
            viewModel.allowOneTimeStructureEdit()
            action()
            return
        }
        var cur: android.content.Context? = context
        var host: androidx.fragment.app.FragmentActivity? = null
        while (cur is android.content.ContextWrapper) {
            if (cur is androidx.fragment.app.FragmentActivity) { host = cur; break }
            cur = cur.baseContext
        }
        val authFlags = androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG or
            androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK or
            androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
        if (host != null && androidx.biometric.BiometricManager.from(host).canAuthenticate(authFlags) == androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS) {
            val prompt = androidx.biometric.BiometricPrompt(
                host,
                androidx.core.content.ContextCompat.getMainExecutor(host),
                object : androidx.biometric.BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: androidx.biometric.BiometricPrompt.AuthenticationResult) {
                        viewModel.allowOneTimeStructureEdit()
                        action()
                    }
                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        if (errorCode != androidx.biometric.BiometricPrompt.ERROR_USER_CANCELED &&
                            errorCode != androidx.biometric.BiometricPrompt.ERROR_NEGATIVE_BUTTON &&
                            errorCode != androidx.biometric.BiometricPrompt.ERROR_CANCELED) {
                            Toast.makeText(context, errString, Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            )
            prompt.authenticate(
                androidx.biometric.BiometricPrompt.PromptInfo.Builder()
                    .setTitle("Timetable Locked")
                    .setSubtitle(reason)
                    .setAllowedAuthenticators(authFlags)
                    .build()
            )
        } else {
            viewModel.allowOneTimeStructureEdit()
            action()
        }
    }

    var selectedDay by remember { mutableIntStateOf(LocalDate.now().dayOfWeek.value.coerceIn(1, 6)) }
    var showCalendarView by remember { mutableStateOf(false) }
    var calendarDate by remember { mutableStateOf(LocalDate.now()) }
    var calendarMonth by remember { mutableStateOf(YearMonth.now()) }

    var showAddSlot by remember { mutableStateOf(false) }
    var slotToDelete by remember { mutableStateOf<TimetableSlot?>(null) }

    val dayNames = listOf(1 to "Mon", 2 to "Tue", 3 to "Wed", 4 to "Thu", 5 to "Fri", 6 to "Sat")
    val activeWeekday = if (showCalendarView) calendarDate.dayOfWeek.value else selectedDay
    val daySlots = remember(allSlots, activeWeekday) {
        allSlots.filter { it.dayOfWeek == activeWeekday }.sortedBy { it.startTime }
    }
    val dayHours = daySlots.sumOf { sl ->
        val s = subjects.firstOrNull { it.id == sl.subjectId }
        if (s?.type == com.foss.attendease.data.SubjectType.PRACTICAL || s?.name?.contains("Lab", ignoreCase = true) == true) 2 else sl.weight
    }
    val weeklyHours = allSlots.sumOf { sl ->
        val s = subjects.firstOrNull { it.id == sl.subjectId }
        if (s?.type == com.foss.attendease.data.SubjectType.PRACTICAL || s?.name?.contains("Lab", ignoreCase = true) == true) 2 else sl.weight
    }

    Scaffold(
        modifier = modifier,
        containerColor = OledBg,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            if (subjects.isNotEmpty() && activeWeekday in 1..6) {
                FloatingActionButton(
                    modifier = Modifier.navigationBarsPadding().padding(bottom = 84.dp),
                    onClick = {
                        runWithTimetableAuth("Verify fingerprint or PIN to add a class slot") {
                            selectedDay = activeWeekday
                            showAddSlot = true
                        }
                    },
                    containerColor = IndigoAccent,
                    contentColor = Color.White,
                    shape = CircleShape
                ) { Icon(Icons.Default.Add, "Add Slot") }
            }
        }
    ) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad).background(OledBg),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 160.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. MINIMAL HEADER WITH CALENDAR TOGGLE PILL
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text("Timetable", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = AppThemeColors.textPrimary, letterSpacing = (-0.5).sp)
                        Text("${daySlots.size} classes ($dayHours hrs) • $weeklyHours hrs/week", fontSize = 13.sp, color = AppThemeColors.textSecondary)
                    }
                    Surface(
                        modifier = Modifier
                            .clip(CircleShape)
                            .border(0.5.dp, if (showCalendarView) IndigoAccent else HairlineBorder, CircleShape)
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showCalendarView = !showCalendarView
                            },
                        color = if (showCalendarView) IndigoAccent else ElevatedPill,
                        shape = CircleShape
                    ) {
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(if (showCalendarView) Icons.Outlined.ViewWeek else Icons.Outlined.CalendarMonth, null, tint = AppThemeColors.textPrimary, modifier = Modifier.size(16.dp))
                            Text(if (showCalendarView) "Weekly" else "Calendar", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = AppThemeColors.textPrimary)
                        }
                    }
                }
            }

            // 2. EITHER MONTHLY SCHEDULE CALENDAR OR MON-SAT DAY SELECTOR
            if (showCalendarView) {
                item {
                    Surface(Modifier.fillMaxWidth().border(0.5.dp, HairlineBorder, RoundedCornerShape(22.dp)), shape = RoundedCornerShape(22.dp), color = SurfaceCard) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { calendarMonth = calendarMonth.minusMonths(1) }) { Icon(Icons.Default.ChevronLeft, null, tint = AppThemeColors.textPrimary) }
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(calendarMonth.format(DateTimeFormatter.ofPattern("MMMM yyyy")), fontWeight = FontWeight.Bold, color = AppThemeColors.textPrimary)
                                    Text(calendarDate.format(DateTimeFormatter.ofPattern("EEEE, d MMM")), fontSize = 11.sp, color = Color(0xFFA5B4FC))
                                }
                                IconButton(onClick = { calendarMonth = calendarMonth.plusMonths(1) }) { Icon(Icons.Default.ChevronRight, null, tint = AppThemeColors.textPrimary) }
                            }

                            Row(Modifier.fillMaxWidth()) {
                                listOf("S", "M", "T", "W", "T", "F", "S").forEachIndexed { colIdx, d ->
                                    val isSun = colIdx == 0
                                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                        Text(
                                            d,
                                            fontSize = 11.sp,
                                            fontWeight = if (isSun) FontWeight.Bold else FontWeight.SemiBold,
                                            color = if (isSun) Color(0xFFF87171) else AppThemeColors.textSecondary
                                        )
                                    }
                                }
                            }

                            val firstDay = calendarMonth.atDay(1)
                            val offset = firstDay.dayOfWeek.value % 7
                            val cells = (0 until offset).map { null } + (1..calendarMonth.lengthOfMonth()).map { calendarMonth.atDay(it) }
                            cells.chunked(7).forEach { week ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    for (i in 0 until 7) {
                                        val d = week.getOrNull(i)
                                        if (d == null) Spacer(Modifier.weight(1f).height(40.dp))
                                        else {
                                            val slotsForDate = allSlots.filter { it.dayOfWeek == d.dayOfWeek.value }
                                            val isSelected = d == calendarDate
                                            Column(
                                                Modifier
                                                    .weight(1f)
                                                    .height(40.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(if (isSelected) IndigoAccent else Color.Transparent)
                                                    .clickable {
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        calendarDate = d
                                                    },
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.Center
                                            ) {
                                                Text("${d.dayOfMonth}", fontSize = 12.sp, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal, color = AppThemeColors.textPrimary)
                                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    slotsForDate.take(3).forEach { sl ->
                                                        val dotCol = if (isSelected) AppThemeColors.textPrimary else if (sl.weight >= 2) EmeraldLab else IndigoAccent
                                                        Box(Modifier.size(4.dp).clip(CircleShape).background(dotCol))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        dayNames.forEach { (dayNum, label) ->
                            val isSel = selectedDay == dayNum
                            val hasClasses = allSlots.any { it.dayOfWeek == dayNum }
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .border(0.5.dp, if (isSel) IndigoAccent else HairlineBorder, RoundedCornerShape(14.dp))
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        selectedDay = dayNum
                                    },
                                color = if (isSel) IndigoAccent else SurfaceCard,
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Column(
                                    Modifier.padding(vertical = 10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(label, fontSize = 13.sp, fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium, color = if (isSel) AppThemeColors.textPrimary else AppThemeColors.textSecondary)
                                    Box(
                                        Modifier.size(4.dp).clip(CircleShape).background(
                                            when {
                                                isSel && hasClasses -> AppThemeColors.textPrimary
                                                hasClasses -> IndigoAccent
                                                else -> Color.Transparent
                                            }
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. LECTURE TIMELINE CARDS FOR SELECTED DAY / DATE
            if (daySlots.isEmpty()) {
                item {
                    Surface(Modifier.fillMaxWidth().border(0.5.dp, HairlineBorder, RoundedCornerShape(22.dp)), shape = RoundedCornerShape(22.dp), color = SurfaceCard) {
                        Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Outlined.EventAvailable, null, tint = Color(0xFFA5B4FC), modifier = Modifier.size(34.dp))
                            Text(
                                if (activeWeekday == 7) "Sunday • Holiday" else "No lectures scheduled",
                                fontWeight = FontWeight.Bold,
                                color = AppThemeColors.textPrimary
                            )
                            Text(
                                if (subjects.isEmpty()) "Add your subjects first, then build your schedule."
                                else if (activeWeekday == 7) "Enjoy your weekend!"
                                else "Tap + below to add lectures or 2-hour labs (starts at 09:30).",
                                fontSize = 13.sp,
                                color = AppThemeColors.textSecondary
                            )
                        }
                    }
                }
            } else {
                items(daySlots, key = { it.id }) { slot ->
                    val subj = subjects.find { it.id == slot.subjectId }
                    val isLab = slot.weight >= 2 || subj?.type == SubjectType.PRACTICAL || subj?.name?.contains("Lab", ignoreCase = true) == true
                    val accentCol = if (isLab) EmeraldLab else IndigoAccent
                    val hasClash = daySlots.any { it.id != slot.id && slotsOverlap(slot.startTime, slot.endTime, it.startTime, it.endTime) }

                    Surface(
                        Modifier.fillMaxWidth().border(0.5.dp, if (hasClash) AmberWarn else HairlineBorder, RoundedCornerShape(20.dp)),
                        shape = RoundedCornerShape(20.dp),
                        color = SurfaceCard
                    ) {
                        Row(
                            Modifier.padding(14.dp).fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(52.dp)) {
                                Text(slot.startTime, style = TextStyle(fontFeatureSettings = "tnum"), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = AppThemeColors.textPrimary)
                                Text(slot.endTime, style = TextStyle(fontFeatureSettings = "tnum"), fontSize = 11.sp, color = AppThemeColors.textSecondary)
                            }

                            Box(Modifier.width(3.dp).height(40.dp).clip(CircleShape).background(accentCol))

                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(subj?.name ?: "Subject", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = AppThemeColors.textPrimary, maxLines = 1)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Surface(shape = CircleShape, color = accentCol.copy(alpha = 0.16f)) {
                                        Text(
                                            if (isLab) "Lab • 2h" else "Lecture • ${slot.weight}h",
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = accentCol
                                        )
                                    }
                                    if (slot.roomOrLab.isNotBlank()) Text(slot.roomOrLab, fontSize = 12.sp, color = AppThemeColors.textSecondary)
                                    if (hasClash) Text("• Time Clash", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AmberWarn)
                                }
                            }

                            IconButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    slotToDelete = slot
                                },
                                modifier = Modifier.size(34.dp)
                            ) { Icon(Icons.Outlined.Delete, "Delete Slot", tint = AppThemeColors.textSecondary, modifier = Modifier.size(18.dp)) }
                        }
                    }
                }
            }
        }
    }

    // IMPROVED TIMETABLE SLOT DELETE CONFIRMATION DIALOG
    slotToDelete?.let { sl ->
        val subj = subjects.find { it.id == sl.subjectId }
        val subjName = subj?.name ?: "this class"
        val dayLabel = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday").getOrElse(sl.dayOfWeek - 1) { "this day" }
        val kind = if (sl.weight >= 2 || subj?.type == SubjectType.PRACTICAL || subj?.name?.contains("Lab", ignoreCase = true) == true) "Lab" else "Lecture"

        AlertDialog(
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
            onDismissRequest = { slotToDelete = null },
            icon = { Icon(Icons.Outlined.EventBusy, null, tint = CoralDel, modifier = Modifier.size(28.dp)) },
            title = { Text("Remove $kind Slot?", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Remove $subjName ($kind • ${sl.startTime} – ${sl.endTime}) from $dayLabel's weekly schedule?")
                    Text("Your past attendance records for this subject remain completely safe.", fontSize = 12.sp, color = AppThemeColors.textSecondary)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    runWithTimetableAuth("Verify fingerprint or PIN to remove $subjName slot") {
                        viewModel.deleteSlot(sl)
                        slotToDelete = null
                    }
                }) { Text("Remove Slot", color = CoralDel, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { slotToDelete = null }) { Text("Keep Slot") }
            }
        )
    }

    // ADD CLASS DIALOG
    if (showAddSlot && subjects.isNotEmpty()) {
        val rawLastEnd = daySlots.maxByOrNull { it.endTime }?.endTime
        val initialStart = if (rawLastEnd == null) "09:30" else nextStartSkippingBreak(rawLastEnd)
        val scheduledIdsToday = remember(daySlots) { daySlots.map { it.subjectId }.toSet() }
        val firstUnscheduled = subjects.firstOrNull { it.id !in scheduledIdsToday } ?: subjects.first()

        val initialIsLab = firstUnscheduled.type == SubjectType.PRACTICAL || firstUnscheduled.name.contains("Lab", ignoreCase = true)
        var chosenSub by remember { mutableStateOf(firstUnscheduled) }
        var weight by remember { mutableIntStateOf(if (initialIsLab) 2 else 1) }
        var start by remember { mutableStateOf(initialStart) }
        var end by remember { mutableStateOf(addHoursToTimeStr(initialStart, if (initialIsLab) 2 else 1)) }
        var room by remember { mutableStateOf("") }
        val overlappingSlot = daySlots.firstOrNull { slotsOverlap(start, end, it.startTime, it.endTime) }
        val overlappingSubName = overlappingSlot?.let { ov -> subjects.find { it.id == ov.subjectId }?.name ?: "another class" }

        val quickStarts = listOf("09:30", "10:30", "11:30", "12:30", "14:00", "15:00", "16:00")

        AlertDialog(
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
            onDismissRequest = { showAddSlot = false },
            title = {
                Column {
                    Text("Add ${dayNames.find { it.first == selectedDay }?.second} Class")
                    Text("Blue = Selected • Green = Added • Break: 13:30–14:00", fontSize = 11.sp, color = AppThemeColors.textSecondary)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(subjects) { s ->
                            val alreadyAdded = s.id in scheduledIdsToday
                            val isSelected = chosenSub.id == s.id
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    chosenSub = s
                                    val isLabSub = s.type == SubjectType.PRACTICAL || s.name.contains("Lab", ignoreCase = true)
                                    val autoHrs = if (isLabSub) 2 else 1
                                    weight = autoHrs
                                    end = addHoursToTimeStr(start, autoHrs)
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = if (alreadyAdded) EmeraldLab.copy(alpha = 0.16f) else Color.Transparent,
                                    labelColor = if (alreadyAdded) EmeraldLab else Color.Unspecified,
                                    selectedContainerColor = if (alreadyAdded) EmeraldLab.copy(alpha = 0.32f) else IndigoAccent,
                                    selectedLabelColor = AppThemeColors.textPrimary
                                ),
                                label = { Text(if (alreadyAdded) "✓ ${s.name}" else s.name) }
                            )
                        }
                    }

                    Text("Quick Start Time", fontSize = 11.sp, color = AppThemeColors.textSecondary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(quickStarts) { t ->
                            FilterChip(
                                selected = start == t,
                                onClick = {
                                    start = t
                                    end = addHoursToTimeStr(t, weight)
                                },
                                label = { Text(t) }
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = start,
                            onValueChange = { start = it; end = addHoursToTimeStr(it, weight) },
                            label = { Text("Start") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = end,
                            onValueChange = { end = it },
                            label = { Text("End") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1 to "1 Hr (Lecture)", 2 to "2 Hrs (Lab)").forEach { (w, lbl) ->
                            FilterChip(
                                selected = weight == w,
                                onClick = {
                                    weight = w
                                    end = addHoursToTimeStr(start, w)
                                },
                                label = { Text(lbl) }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = room,
                        onValueChange = { room = it },
                        label = { Text("Room / Lab No. (Optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (overlappingSlot != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = AmberWarn.copy(alpha = 0.14f),
                            modifier = Modifier.fillMaxWidth().border(0.5.dp, AmberWarn.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                        ) {
                            Text(
                                "Overlaps with $overlappingSubName (${overlappingSlot.startTime}–${overlappingSlot.endTime}). Pick a free time slot.",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = AmberWarn,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = overlappingSlot == null && start.isNotBlank() && end.isNotBlank(),
                    onClick = {
                        viewModel.addTimetableSlot(chosenSub.id, selectedDay, start.trim(), end.trim(), room.trim(), weight)
                        showAddSlot = false
                    }
                ) { Text("Add") }
            },
            dismissButton = { TextButton(onClick = { showAddSlot = false }) { Text("Cancel") } }
        )
    }
}
