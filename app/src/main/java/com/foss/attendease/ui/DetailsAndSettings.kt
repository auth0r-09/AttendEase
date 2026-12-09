package com.foss.attendease.ui

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PlaylistAddCheck
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foss.attendease.data.AttendanceStatus
import com.foss.attendease.utils.AttendanceActionReceiver
import com.foss.attendease.utils.SubjectAnalytics
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val BgDark @Composable get() = AppThemeColors.bgPrimary
private val CardDark @Composable get() = AppThemeColors.surfaceCard
private val ElevatedPill @Composable get() = AppThemeColors.surfaceElevated
private val CardBorder @Composable get() = AppThemeColors.borderHairline
private val GreenOk = Color(0xFF10B981)
private val AmberWarn = Color(0xFFF59E0B)
private val RedMiss = Color(0xFFEF4444)
private val AccentPurple = Color(0xFF8B8BFF)
private val SwapPurple = Color(0xFFA855F7)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubjectDetailScreen(item: SubjectAnalytics, viewModel: AcademicViewModel, onBack: () -> Unit) {
    val sdContext = androidx.compose.ui.platform.LocalContext.current
    var pendingDeleteLog by remember { mutableStateOf<com.foss.attendease.data.AttendanceLog?>(null) }
    val sdAuthLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            pendingDeleteLog?.let { targetLog ->
                viewModel.allowOneTimeVerifiedEdit()
                viewModel.deleteLog(targetLog)
            }
        } else {
            android.widget.Toast.makeText(sdContext, "Fingerprint verification required", android.widget.Toast.LENGTH_SHORT).show()
        }
        pendingDeleteLog = null
    }

    val allLogs by viewModel.logs.collectAsState()
    val allSlots by viewModel.allSlots.collectAsState()
    val allScores by viewModel.scores.collectAsState()
    val allChecklist by viewModel.rawChecklist.collectAsState()

    val subLogs = remember(allLogs, item.subject.id) { allLogs.filter { it.subjectId == item.subject.id } }
    val subSlots = remember(allSlots, item.subject.id) { allSlots.filter { it.subjectId == item.subject.id } }
    val subScores = remember(allScores, item.subject.id) { allScores.filter { it.subjectId == item.subject.id } }
    val subTasks = remember(allChecklist, item.subject.id) { allChecklist.filter { it.subjectId == item.subject.id } }

    var nextClasses by remember { mutableIntStateOf(5) }
    var showSubCalendar by remember { mutableStateOf(false) }
    var showLabTracker by remember { mutableStateOf(false) }
    var subHistoryFilter by remember { mutableStateOf<String?>(null) }
    var subCalMonth by remember { mutableStateOf(YearMonth.now()) }
    var subCalDate by remember { mutableStateOf<LocalDate?>(null) }

    val missedHrs = (item.totalConducted - item.attended).coerceAtLeast(0)
    val statusColor = when {
        item.isBelowTarget -> RedMiss
        item.isBorderline -> AmberWarn
        else -> GreenOk
    }

    fun isExtraOrManualLog(lg: com.foss.attendease.data.AttendanceLog): Boolean {
        if (lg.timeSlot == "Manual") return true
        val logDow = LocalDate.ofEpochDay(lg.dateEpochDay).dayOfWeek.value
        val logBase = lg.timeSlot.removePrefix("Swap (").removeSuffix(")").substringBefore(" -").trim()
        val isSwapLog = lg.status == AttendanceStatus.SUBSTITUTE || lg.note.startsWith("Swapped") || lg.note.startsWith("Sub for")
        if (isSwapLog) return false
        val matchesTimetable = subSlots.any { it.dayOfWeek == logDow && it.startTime.substringBefore(" -").trim() == logBase }
        return lg.note.contains("Extra", ignoreCase = true) ||
            lg.note.contains("Makeup", ignoreCase = true) ||
            lg.note.contains("Workshop", ignoreCase = true) ||
            lg.note.contains("Guest", ignoreCase = true) ||
            lg.note.contains("Remedial", ignoreCase = true) ||
            (subSlots.isNotEmpty() && !matchesTimetable)
    }
    val timetableAtt = subLogs.filter { !isExtraOrManualLog(it) && it.status.countsAsPresent }.sumOf { it.weight }
    val timetableTot = subLogs.filter { !isExtraOrManualLog(it) && it.status.countsInTotal }.sumOf { it.weight }
    val manualAtt = subLogs.filter { isExtraOrManualLog(it) && it.status.countsAsPresent }.sumOf { it.weight }
    val manualTot = subLogs.filter { isExtraOrManualLog(it) && it.status.countsInTotal }.sumOf { it.weight }

    val upcomingDates = remember(subSlots, subLogs) {
        val list = mutableListOf<Pair<LocalDate, String>>()
        val today = LocalDate.now()
        val nowTime = LocalTime.now()
        var cursor = today
        for (i in 0..14) {
            subSlots.filter { it.dayOfWeek == cursor.dayOfWeek.value }.forEach { sl ->
                val range = "${sl.startTime} - ${sl.endTime}"
                val baseStart = sl.startTime.substringBefore(" -").trim()
                val alreadyLogged = subLogs.any {
                    it.dateEpochDay == cursor.toEpochDay() &&
                        (it.timeSlot == range || it.timeSlot.substringBefore(" -").trim() == baseStart)
                }
                val startParsed = runCatching { LocalTime.parse(sl.startTime.padStart(5, '0')) }.getOrNull()
                val isPastToday = (cursor == today && startParsed != null && startParsed.isBefore(nowTime))
                if (!alreadyLogged && !isPastToday) list.add(cursor to range)
            }
            cursor = cursor.plusDays(1)
        }
        list.take(4)
    }

    Scaffold(
        containerColor = BgDark,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = BgDark, titleContentColor = AppThemeColors.textPrimary, navigationIconContentColor = AppThemeColors.textPrimary),
                title = {
                    Column {
                        Text(item.subject.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        if (item.subject.code.isNotBlank()) Text("${item.subject.code} • ${item.subject.type.name}", fontSize = 11.sp, color = AppThemeColors.textSecondary)
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    IconButton(onClick = { showLabTracker = !showLabTracker }) {
                        Icon(
                            Icons.Outlined.AssignmentTurnedIn,
                            "Experiments & Assignments",
                            tint = if (showLabTracker) Color(0xFF06B6D4) else AppThemeColors.textPrimary
                        )
                    }
                    IconButton(onClick = { showSubCalendar = !showSubCalendar }) {
                        Icon(Icons.Outlined.CalendarMonth, "Subject Calendar", tint = if (showSubCalendar) AccentPurple else AppThemeColors.textPrimary)
                    }
                }
            )
        }
    ) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad).background(BgDark),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
                if (showLabTracker) {
                    item(key = "lab_work_tracker_${item.subject.id}") {
                        LabWorkTrackerSection(
                            subjectId = item.subject.id,
                            tasks = subTasks,
                            viewModel = viewModel
                        )
                    }
                }
            item {
                Surface(Modifier.fillMaxWidth().border(0.5.dp, CardBorder, RoundedCornerShape(24.dp)), shape = RoundedCornerShape(24.dp), color = CardDark) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(84.dp)) {
                                val sweep = (item.percentage / 100f).coerceIn(0f, 1f) * 360f
                                Canvas(Modifier.fillMaxSize()) {
                                    drawArc(statusColor.copy(alpha = 0.18f), -90f, 360f, false, style = Stroke(8.dp.toPx(), cap = StrokeCap.Round))
                                    drawArc(statusColor, -90f, sweep, false, style = Stroke(8.dp.toPx(), cap = StrokeCap.Round))
                                }
                                Icon(if (item.isBelowTarget) Icons.Default.Warning else Icons.Default.Check, null, tint = statusColor, modifier = Modifier.size(28.dp))
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Surface(shape = CircleShape, color = statusColor.copy(alpha = 0.16f)) {
                                    Text(if (item.isBelowTarget) "Below target" else "On track", modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = statusColor)
                                }
                                Text("${String.format(Locale.US, "%.2f", item.percentage)}%", style = TextStyle(fontFeatureSettings = "tnum"), fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, color = AppThemeColors.textPrimary)
                                Text("Target ${item.subject.targetPercentage}% • ${item.subject.credits} Credits", fontSize = 12.sp, color = AppThemeColors.textSecondary)
                            }
                        }
                        Text(item.recoveryDateText ?: item.advisoryText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = statusColor)
                        HorizontalDivider(color = CardBorder)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(
                                modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { subHistoryFilter = "ATTENDED" },
                                shape = RoundedCornerShape(12.dp),
                                color = GreenOk.copy(alpha = 0.08f)
                            ) {
                                Column(Modifier.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("${item.attended}", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = GreenOk)
                                    Text("Attended", fontSize = 11.sp, color = AppThemeColors.textSecondary)
                                }
                            }
                            Surface(
                                modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { subHistoryFilter = "MISSED" },
                                shape = RoundedCornerShape(12.dp),
                                color = RedMiss.copy(alpha = 0.08f)
                            ) {
                                Column(Modifier.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("$missedHrs", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = RedMiss)
                                    Text("Missed", fontSize = 11.sp, color = AppThemeColors.textSecondary)
                                }
                            }
                            Surface(
                                modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { subHistoryFilter = "ALL" },
                                shape = RoundedCornerShape(12.dp),
                                color = AppThemeColors.textPrimary.copy(alpha = 0.05f)
                            ) {
                                Column(Modifier.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("${item.totalConducted}", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = AppThemeColors.textPrimary)
                                    Text("Total", fontSize = 11.sp, color = AppThemeColors.textSecondary)
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(Modifier.weight(1f), shape = RoundedCornerShape(12.dp), color = ElevatedPill) {
                                Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) { Text("Timetable", fontSize = 11.sp, color = AppThemeColors.textSecondary); Text("$timetableAtt/$timetableTot", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = AppThemeColors.textPrimary) }
                            }
                            Surface(Modifier.weight(1f), shape = RoundedCornerShape(12.dp), color = ElevatedPill) {
                                Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) { Text("Manual/Extra", fontSize = 11.sp, color = AppThemeColors.textSecondary); Text("$manualAtt/$manualTot", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = AppThemeColors.textPrimary) }
                            }
                        }
                    }
                }
            }

            if (showSubCalendar) {
                item {
                    Surface(Modifier.fillMaxWidth().border(0.5.dp, CardBorder, RoundedCornerShape(22.dp)), shape = RoundedCornerShape(22.dp), color = CardDark) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { subCalMonth = subCalMonth.minusMonths(1) }) { Icon(Icons.Default.ChevronLeft, null, tint = AppThemeColors.textPrimary) }
                                Text(subCalMonth.format(DateTimeFormatter.ofPattern("MMMM yyyy")), fontWeight = FontWeight.Bold, color = AppThemeColors.textPrimary)
                                IconButton(onClick = { subCalMonth = subCalMonth.plusMonths(1) }) { Icon(Icons.Default.ChevronRight, null, tint = AppThemeColors.textPrimary) }
                            }

                            Row(Modifier.fillMaxWidth()) {
                                listOf("S", "M", "T", "W", "T", "F", "S").forEachIndexed { colIdx, d ->
                                    val isSun = colIdx == 0
                                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                        Text(
                                            d,
                                            fontSize = 11.sp,
                                            fontWeight = if (isSun) FontWeight.Bold else FontWeight.SemiBold,
                                            color = if (isSun) Color(0xFFFB7185) else AppThemeColors.textSecondary
                                        )
                                    }
                                }
                            }

                            val firstDay = subCalMonth.atDay(1)
                            val offset = firstDay.dayOfWeek.value % 7
                            val cells = (0 until offset).map { null } + (1..subCalMonth.lengthOfMonth()).map { subCalMonth.atDay(it) }
                            cells.chunked(7).forEach { week ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    for (i in 0 until 7) {
                                        val d = week.getOrNull(i)
                                        if (d == null) {
                                            Spacer(Modifier.weight(1f).height(36.dp))
                                        } else {
                                            val dayEntries = subLogs.filter { it.dateEpochDay == d.toEpochDay() }
                                            val hasSwap = dayEntries.any { it.status == AttendanceStatus.SUBSTITUTE || it.note.contains("Swap", ignoreCase = true) }
                                            val hasPres = dayEntries.any { it.status == AttendanceStatus.PRESENT || it.status == AttendanceStatus.DUTY_LEAVE }
                                            val hasAbs = dayEntries.any { it.status == AttendanceStatus.ABSENT }

                                            val ringCol = when {
                                                dayEntries.isEmpty() -> Color.Transparent
                                                hasSwap -> SwapPurple
                                                hasPres && hasAbs -> AmberWarn
                                                hasPres -> GreenOk
                                                hasAbs -> RedMiss
                                                else -> AppThemeColors.textMuted
                                            }
                                            val isSel = subCalDate == d

                                            Box(
                                                Modifier
                                                    .weight(1f)
                                                    .height(36.dp)
                                                    .clip(CircleShape)
                                                    .background(if (isSel) AccentPurple.copy(alpha = 0.28f) else Color.Transparent)
                                                    .border(if (ringCol != Color.Transparent) 1.8.dp else 0.dp, ringCol, CircleShape)
                                                    .clickable { subCalDate = if (isSel) null else d },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    "${d.dayOfMonth}",
                                                    fontSize = 12.sp,
                                                    fontWeight = if (ringCol != Color.Transparent) FontWeight.Bold else FontWeight.Normal,
                                                    color = AppThemeColors.textPrimary
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                                listOf(GreenOk to "Present", RedMiss to "Absent", SwapPurple to "Swapped").forEach { (col, lbl) ->
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Box(Modifier.size(8.dp).border(1.8.dp, col, CircleShape))
                                        Text(lbl, fontSize = 11.sp, color = AppThemeColors.textSecondary)
                                    }
                                }
                            }

                            val monthSwaps = subLogs.filter {
                                val ld = LocalDate.ofEpochDay(it.dateEpochDay)
                                ld.year == subCalMonth.year && ld.month == subCalMonth.month &&
                                    (it.status == AttendanceStatus.SUBSTITUTE || it.note.contains("Swap", ignoreCase = true))
                            }
                            if (monthSwaps.isNotEmpty()) {
                                Surface(shape = RoundedCornerShape(12.dp), color = SwapPurple.copy(alpha = 0.12f)) {
                                    Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Text("Swaps in ${subCalMonth.format(DateTimeFormatter.ofPattern("MMMM"))}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFFD8B4FE))
                                        monthSwaps.forEach { sw ->
                                            val dStr = LocalDate.ofEpochDay(sw.dateEpochDay).format(DateTimeFormatter.ofPattern("d MMM"))
                                            val desc = when {
                                                sw.status == AttendanceStatus.SUBSTITUTE || sw.note.startsWith("Swapped from", ignoreCase = true) ->
                                                    "Substitute (+1 • ${sw.note})"
                                                sw.note.startsWith("Swapped with", ignoreCase = true) ->
                                                    "Slot Replaced (${sw.note})"
                                                else -> sw.note.ifBlank { sw.status.label }
                                            }
                                            Text("• $dStr (${sw.timeSlot}) — $desc", fontSize = 12.sp, color = AppThemeColors.textPrimary)
                                        }
                                    }
                                }
                            }

                            subCalDate?.let { selDate ->
                                val selLogs = subLogs.filter { it.dateEpochDay == selDate.toEpochDay() }
                                Surface(shape = RoundedCornerShape(12.dp), color = ElevatedPill) {
                                    Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(selDate.format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy")), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = AppThemeColors.textPrimary)
                                        if (selLogs.isEmpty()) {
                                            Text("No class recorded on this date.", fontSize = 11.sp, color = AppThemeColors.textSecondary)
                                        } else {
                                            selLogs.forEach { lg ->
                                                val isExtraSwap = lg.status == AttendanceStatus.SUBSTITUTE || lg.note.startsWith("Swapped from", ignoreCase = true)
                                                val tag = when {
                                                    isExtraSwap -> "Substitute (+1 • ${lg.note})"
                                                    lg.note.startsWith("Swapped with", ignoreCase = true) -> "Cancelled (${lg.note})"
                                                    else -> "${lg.status.label} (${if (item.subject.type == com.foss.attendease.data.SubjectType.PRACTICAL || item.subject.name.contains("Lab", ignoreCase = true)) "2h Lab" else "1h"})"
                                                }
                                                val extraBadge = if (isExtraOrManualLog(lg)) "  ★ Extra" else ""
                                                Text("• ${lg.timeSlot} — $tag$extraBadge", fontSize = 12.sp, color = if (isExtraOrManualLog(lg)) Color(0xFF38BDF8) else AppThemeColors.textPrimary)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("What if...", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = AppThemeColors.textPrimary)
                    Surface(Modifier.fillMaxWidth().border(0.5.dp, CardBorder, RoundedCornerShape(22.dp)), shape = RoundedCornerShape(22.dp), color = CardDark) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Next classes", color = AppThemeColors.textPrimary, fontWeight = FontWeight.SemiBold)
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    FilledTonalIconButton(onClick = { if (nextClasses > 1) nextClasses-- }, modifier = Modifier.size(32.dp)) { Text("-", fontWeight = FontWeight.Bold) }
                                    Text("$nextClasses", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = AppThemeColors.textPrimary)
                                    FilledTonalIconButton(onClick = { if (nextClasses < 20) nextClasses++ }, modifier = Modifier.size(32.dp)) { Text("+", fontWeight = FontWeight.Bold) }
                                }
                            }
                            val halfAtt = nextClasses / 2
                            listOf("Attend all $nextClasses" to nextClasses, "Attend ${nextClasses - 1}, miss 1" to (nextClasses - 1).coerceAtLeast(0), "Attend half ($halfAtt)" to halfAtt, "Miss all $nextClasses" to 0).forEach { (label, addAtt) ->
                                val newTot = item.totalConducted + nextClasses
                                val newPct = if (newTot == 0) 100f else ((item.attended + addAtt).toFloat() / newTot) * 100f
                                val scColor = when { newPct >= item.subject.targetPercentage -> GreenOk; newPct >= item.subject.targetPercentage - 10 -> AmberWarn; else -> RedMiss }
                                Surface(shape = RoundedCornerShape(12.dp), color = scColor.copy(alpha = 0.12f)) {
                                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(label, color = AppThemeColors.textPrimary, fontSize = 14.sp)
                                        Text("${String.format(Locale.US, "%.1f", newPct)}%", style = TextStyle(fontFeatureSettings = "tnum"), color = scColor, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (subScores.isNotEmpty() || subTasks.isNotEmpty()) {
                item {
                    Surface(Modifier.fillMaxWidth().border(0.5.dp, CardBorder, RoundedCornerShape(20.dp)), shape = RoundedCornerShape(20.dp), color = CardDark) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Assessments & Syllabus", fontWeight = FontWeight.Bold, color = AppThemeColors.textPrimary)
                            subScores.forEach { sc ->
                                val pct = if (sc.maxMarks <= 0f) 0f else (sc.marksObtained / sc.maxMarks) * 100f
                                val obtStr = if (sc.marksObtained % 1f == 0f) sc.marksObtained.toInt().toString() else sc.marksObtained.toString()
                                val maxStr = if (sc.maxMarks % 1f == 0f) sc.maxMarks.toInt().toString() else sc.maxMarks.toString()
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(sc.examName, fontSize = 13.sp, color = AppThemeColors.textSecondary)
                                    Text("$obtStr/$maxStr (${String.format(Locale.US, "%.0f", pct)}%)", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (pct >= 40f) GreenOk else RedMiss)
                                }
                            }
                        }
                    }
                }
            }

            if (upcomingDates.isNotEmpty()) {
                item {
                    Surface(Modifier.fillMaxWidth().border(0.5.dp, CardBorder, RoundedCornerShape(20.dp)), shape = RoundedCornerShape(20.dp), color = CardDark) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Upcoming classes", fontWeight = FontWeight.Bold, color = AppThemeColors.textPrimary)
                            upcomingDates.forEach { (d, time) -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text(d.format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy")), fontSize = 13.sp, color = AppThemeColors.textPrimary); Text(time, fontSize = 13.sp, color = AppThemeColors.textSecondary) } }
                        }
                    }
                }
            }

            if (subLogs.isNotEmpty()) {
                item { Text("Recent activity (${subLogs.size})", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = AppThemeColors.textPrimary) }
                items(subLogs, key = { "det_log_${it.id}" }) { lg ->
                    val c = when (lg.status) { AttendanceStatus.CANCELLED -> Color.Gray; AttendanceStatus.ABSENT -> RedMiss; else -> GreenOk }
                    val logDow = LocalDate.ofEpochDay(lg.dateEpochDay).dayOfWeek.value
                    val logBase = lg.timeSlot.removePrefix("Swap (").removeSuffix(")").substringBefore(" -").trim()
                    val isSwapLog = lg.status == AttendanceStatus.SUBSTITUTE || lg.note.startsWith("Swapped") || lg.note.startsWith("Sub for")
                    val matchesTimetable = subSlots.any { it.dayOfWeek == logDow && it.startTime.substringBefore(" -").trim() == logBase }
                    val isExtraLog = !isSwapLog && (
                        lg.note.contains("Extra", ignoreCase = true) ||
                        lg.note.contains("Makeup", ignoreCase = true) ||
                        lg.note.contains("Workshop", ignoreCase = true) ||
                        lg.note.contains("Guest", ignoreCase = true) ||
                        lg.note.contains("Remedial", ignoreCase = true) ||
                        (subSlots.isNotEmpty() && lg.timeSlot != "Manual" && !matchesTimetable)
                    )
                    Surface(Modifier.fillMaxWidth().border(0.5.dp, if (isExtraLog) Color(0xFF38BDF8).copy(alpha = 0.45f) else CardBorder, RoundedCornerShape(14.dp)), shape = RoundedCornerShape(14.dp), color = CardDark) {
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(LocalDate.ofEpochDay(lg.dateEpochDay).format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy")), color = AppThemeColors.textPrimary, fontWeight = FontWeight.Medium)
                                    if (isExtraLog) {
                                        Surface(shape = CircleShape, color = Color(0xFF38BDF8).copy(alpha = 0.16f)) {
                                            Text("★ Extra", modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF38BDF8))
                                        }
                                    }
                                }
                                val durLabel = if (item.subject.type == com.foss.attendease.data.SubjectType.PRACTICAL || item.subject.name.contains("Lab", ignoreCase = true)) "2h Lab" else "1h"
                                val slotPrefix = if (lg.timeSlot.equals("Extra Class", ignoreCase = true)) "" else "${lg.timeSlot} • "
                                Text("$slotPrefix$durLabel${if (lg.note.isNotBlank()) " • ${lg.note}" else ""}", fontSize = 11.sp, color = AppThemeColors.textSecondary)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(lg.status.label, color = c, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                IconButton(onClick = {
                            if (viewModel.isEpochLocked(lg.dateEpochDay)) {
                                var curCtx: android.content.Context? = sdContext
                                var hostActivity: androidx.fragment.app.FragmentActivity? = null
                                while (curCtx is android.content.ContextWrapper) {
                                    if (curCtx is androidx.fragment.app.FragmentActivity) {
                                        hostActivity = curCtx
                                        break
                                    }
                                    curCtx = curCtx.baseContext
                                }
                                if (hostActivity == null) {
                                    viewModel.allowOneTimeVerifiedEdit()
                                    viewModel.deleteLog(lg)
                                } else {
                                    try {
                                        val authFlags = androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG or
                                            androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK or
                                            androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
                                        val bm = androidx.biometric.BiometricManager.from(hostActivity)
                                        if (bm.canAuthenticate(authFlags) != androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS) {
                                            viewModel.allowOneTimeVerifiedEdit()
                                            viewModel.deleteLog(lg)
                                        } else {
                                            val exec = androidx.core.content.ContextCompat.getMainExecutor(hostActivity)
                                            val prompt = androidx.biometric.BiometricPrompt(
                                                hostActivity,
                                                exec,
                                                object : androidx.biometric.BiometricPrompt.AuthenticationCallback() {
                                                    override fun onAuthenticationSucceeded(result: androidx.biometric.BiometricPrompt.AuthenticationResult) {
                                                        super.onAuthenticationSucceeded(result)
                                                        viewModel.allowOneTimeVerifiedEdit()
                                                        viewModel.deleteLog(lg)
                                                    }
                                                }
                                            )
                                            val info = androidx.biometric.BiometricPrompt.PromptInfo.Builder()
                                                .setTitle("Attendance Locked")
                                                .setSubtitle("Verify fingerprint to delete attendance record")
                                                .setAllowedAuthenticators(authFlags)
                                                .build()
                                            prompt.authenticate(info)
                                        }
                                    } catch (e: Exception) {
                                        viewModel.allowOneTimeVerifiedEdit()
                                        viewModel.deleteLog(lg)
                                    }
                                }
                            } else {
                                viewModel.deleteLog(lg)
                            }
                        }, modifier = Modifier.size(28.dp)) { Icon(Icons.Outlined.Delete, "Delete", tint = AppThemeColors.textSecondary, modifier = Modifier.size(16.dp)) }
                            }
                        }
                    }
                }
            }
        }
    }
    val activeSubFilter = subHistoryFilter
    if (activeSubFilter != null) {
        val filteredSubLogs = remember(subLogs, activeSubFilter) {
            subLogs.filter { lg ->
                when (activeSubFilter) {
                    "ATTENDED" -> lg.status.countsAsPresent
                    "MISSED" -> lg.status == AttendanceStatus.ABSENT
                    else -> lg.status.countsInTotal
                }
            }.sortedByDescending { it.dateEpochDay }
        }
        val sdDateFmt = remember { DateTimeFormatter.ofPattern("EEE, dd MMM yyyy", Locale.ENGLISH) }
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { subHistoryFilter = null },
            properties = androidx.compose.ui.window.DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false
            )
        ) {
            Surface(modifier = Modifier.fillMaxSize(), color = BgDark) {
                val totalHrs = filteredSubLogs.sumOf { it.weight }
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            IconButton(
                                onClick = { subHistoryFilter = null },
                                modifier = Modifier.size(36.dp).clip(CircleShape).background(CardDark)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Close", tint = AppThemeColors.textPrimary, modifier = Modifier.size(17.dp))
                            }
                            Text(item.subject.name, color = AppThemeColors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Surface(
                            shape = CircleShape,
                            color = CardDark,
                            border = androidx.compose.foundation.BorderStroke(0.8.dp, CardBorder)
                        ) {
                            Text(
                                "$totalHrs ${if (totalHrs == 1) "class" else "classes"}",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AccentPurple,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }

                    // Unified Segmented Control
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = CardDark,
                        border = androidx.compose.foundation.BorderStroke(0.6.dp, CardBorder)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            listOf("ATTENDED" to "Attended", "MISSED" to "Missed", "ALL" to "Total").forEach { (key, lbl) ->
                                val selected = activeSubFilter == key
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { subHistoryFilter = key },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (selected) Color(0xFF232C40) else Color.Transparent
                                ) {
                                    Box(Modifier.padding(vertical = 7.dp), contentAlignment = Alignment.Center) {
                                        Text(
                                            lbl,
                                            fontSize = 12.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (selected) AppThemeColors.textPrimary else AppThemeColors.textMuted
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (filteredSubLogs.isEmpty()) {
                        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                            Text("No classes found for this filter.", color = AppThemeColors.textSecondary, fontSize = 13.sp)
                        }
                    } else {
                        Surface(
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            shape = RoundedCornerShape(18.dp),
                            color = CardDark,
                            border = androidx.compose.foundation.BorderStroke(0.6.dp, CardBorder)
                        ) {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(top = 4.dp, bottom = 64.dp)
                            ) {
                                items(filteredSubLogs.size, key = { idx ->
                                    val lg = filteredSubLogs[idx]
                                    "sd_hist_${lg.id}_${lg.dateEpochDay}_${lg.timeSlot}_$idx"
                                }) { idx ->
                                    val lg = filteredSubLogs[idx]
                                    val isPres = lg.status.countsAsPresent
                                    val pillCol = if (isPres) GreenOk else RedMiss
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 11.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(3.dp)
                                                .height(30.dp)
                                                .clip(CircleShape)
                                                .background(pillCol)
                                        )
                                        Column(Modifier.weight(1f)) {
                                            Text(LocalDate.ofEpochDay(lg.dateEpochDay).format(sdDateFmt), fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = AppThemeColors.textPrimary)
                                            Text("${lg.timeSlot}${if (lg.note.isNotBlank()) "  •  ${lg.note}" else ""}", fontSize = 11.5.sp, color = AppThemeColors.textMuted, maxLines = 1)
                                        }
                                        Text(
                                            lg.status.label,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = pillCol,
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(pillCol.copy(alpha = 0.14f))
                                                .padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                    if (idx < filteredSubLogs.lastIndex) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(start = 29.dp),
                                            thickness = 0.5.dp,
                                            color = CardBorder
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
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(viewModel: AcademicViewModel, themeMode: Int, onThemeChange: (Int) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val analytics by viewModel.subjectAnalytics.collectAsState()
    val allSlots by viewModel.allSlots.collectAsState()
    val allLogs by viewModel.logs.collectAsState()

    var defaultTarget by remember { mutableIntStateOf(analytics.firstOrNull()?.subject?.targetPercentage ?: 75) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var confirmReset by remember { mutableStateOf(false) }

    fun runWithDeviceAuth(title: String, subtitle: String, action: () -> Unit) {
        var ctx: android.content.Context? = context
        while (ctx is android.content.ContextWrapper && ctx !is androidx.fragment.app.FragmentActivity) {
            ctx = ctx.baseContext
        }
        val activity = ctx as? androidx.fragment.app.FragmentActivity
        val authenticators = androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG or
            androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL

        if (activity != null &&
            androidx.biometric.BiometricManager.from(activity).canAuthenticate(authenticators) ==
            androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS
        ) {
            val executor = androidx.core.content.ContextCompat.getMainExecutor(activity)
            val prompt = androidx.biometric.BiometricPrompt(
                activity,
                executor,
                object : androidx.biometric.BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: androidx.biometric.BiometricPrompt.AuthenticationResult) {
                        action()
                    }
                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        statusMsg = "Verification cancelled — changes not applied"
                    }
                }
            )
            val promptInfo = androidx.biometric.BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setAllowedAuthenticators(authenticators)
                .build()
            prompt.authenticate(promptInfo)
        } else {
            statusMsg = "Set up a screen lock or fingerprint in Android Settings first"
        }
    }


    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> if (uri != null) viewModel.exportBackup(uri) { statusMsg = it } }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) viewModel.importBackup(uri) { statusMsg = it } }
    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri -> if (uri != null) viewModel.exportCsvMuster(uri) { statusMsg = it } }
    val pdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri -> if (uri != null) viewModel.exportPdfReport(uri) { statusMsg = it } }

    Scaffold(
        containerColor = BgDark,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = BgDark, titleContentColor = AppThemeColors.textPrimary, navigationIconContentColor = AppThemeColors.textPrimary),
                title = { Text("Settings", fontWeight = FontWeight.Bold) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }
            )
        }
    ) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad).background(BgDark),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (statusMsg != null) {
                item {
                    Surface(Modifier.fillMaxWidth().border(0.5.dp, GreenOk.copy(alpha = 0.4f), RoundedCornerShape(14.dp)), shape = RoundedCornerShape(14.dp), color = GreenOk.copy(alpha = 0.14f)) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.CheckCircle, null, tint = GreenOk, modifier = Modifier.size(18.dp))
                            Text(statusMsg.orEmpty(), color = GreenOk, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            item { Text("Attendance & Semester", color = AccentPurple, fontWeight = FontWeight.Bold, fontSize = 13.sp) }
            item {
                Surface(Modifier.fillMaxWidth().border(0.5.dp, CardBorder, RoundedCornerShape(20.dp)), shape = RoundedCornerShape(20.dp), color = CardDark) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Minimum Attendance Target", color = AppThemeColors.textPrimary, fontWeight = FontWeight.SemiBold)
                            Text("Applies across all ${analytics.size} subjects (MU standard: 75%)", fontSize = 12.sp, color = AppThemeColors.textSecondary)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(75, 80, 85, 90).forEach { tgt ->
                                FilterChip(
                                    selected = defaultTarget == tgt,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        defaultTarget = tgt
                                        viewModel.updateAllTargets(tgt) { statusMsg = it }
                                    },
                                    label = { Text("$tgt%") },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        HorizontalDivider(color = CardBorder)
                        SettingsActionRow(Icons.Outlined.School, RedMiss, "Start new semester", "Clear current semester subjects, slots & logs to start fresh") { confirmReset = true }
                    }
                }
            }

            item { Text("Attendance Protection", color = AccentPurple, fontWeight = FontWeight.Bold, fontSize = 13.sp) }
        item {
            val lockMode by viewModel.lockMode.collectAsState()
            val tempUnlockUntil by viewModel.tempUnlockUntilMs.collectAsState()
            val isTempUnlocked = System.currentTimeMillis() < tempUnlockUntil

            Surface(
                Modifier.fillMaxWidth().border(0.5.dp, CardBorder, RoundedCornerShape(20.dp)),
                shape = RoundedCornerShape(20.dp),
                color = CardDark
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Past Lecture Lock", color = AppThemeColors.textPrimary, fontWeight = FontWeight.SemiBold)
                            Text(
                                when {
                                    isTempUnlocked -> "Temporarily unlocked for 10 min admin edits"
                                    lockMode == 1 -> "Today is editable • Yesterday & older are locked"
                                    lockMode == 2 -> "Last 7 days editable • Older records are locked"
                                    lockMode == 3 -> "Entire semester frozen • No edits allowed"
                                    else -> "Off • Anyone can edit past or today's records"
                                },
                                fontSize = 12.sp,
                                color = if (lockMode > 0 && !isTempUnlocked) Color(0xFF10B981) else AppThemeColors.textSecondary
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = (if (lockMode > 0 && !isTempUnlocked) Color(0xFF10B981) else AppThemeColors.textMuted).copy(alpha = 0.16f)
                        ) {
                            Text(
                                if (isTempUnlocked) "TEMP OPEN" else if (lockMode > 0) "PROTECTED" else "OFF",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (lockMode > 0 && !isTempUnlocked) Color(0xFF10B981) else AppThemeColors.textSecondary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            0 to "Off",
                            1 to "Past Days",
                            2 to ">7 Days",
                            3 to "Full Sem"
                        ).forEach { (modeVal, modeLabel) ->
                            FilterChip(
                                selected = lockMode == modeVal,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    if (modeVal != lockMode) {
                                        runWithDeviceAuth(
                                            "Verify Identity",
                                            "Confirm fingerprint or PIN to change attendance lock mode"
                                        ) {
                                            viewModel.setAttendanceLockMode(modeVal)
                                            statusMsg = if (modeVal == 0) "Attendance lock turned off" else "Lock updated to $modeLabel"
                                        }
                                    } else {
                                        viewModel.setAttendanceLockMode(modeVal)
                                        statusMsg = if (modeVal == 0) "Attendance lock turned off" else "Lock enabled: $modeLabel"
                                    }
                                },
                                label = { Text(modeLabel, fontSize = 11.sp, maxLines = 1) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    HorizontalDivider(color = CardBorder)
                    val structureLocked by viewModel.structureLocked.collectAsState()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Lock Subjects & Timetable", color = AppThemeColors.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(
                                "Require fingerprint/PIN before adding, editing, or deleting subjects & slots",
                                fontSize = 12.sp,
                                color = if (structureLocked) Color(0xFF10B981) else AppThemeColors.textSecondary
                            )
                        }
                        Switch(
                            checked = structureLocked,
                            onCheckedChange = { wantLock ->
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                runWithDeviceAuth(
                                    if (wantLock) "Enable Structure Lock" else "Unlock Subjects & Timetable",
                                    "Verify fingerprint or PIN to change subject & timetable protection"
                                ) {
                                    viewModel.setStructureLocked(wantLock)
                                    statusMsg = if (wantLock) "Subjects & Timetable locked" else "Subjects & Timetable unlocked"
                                }
                            }
                        )
                    }

                    if (lockMode > 0) {
                        HorizontalDivider(color = CardBorder)
                        if (isTempUnlocked) {
                            SettingsActionRow(
                                Icons.Outlined.Lock,
                                Color(0xFF10B981),
                                "Re-lock immediately",
                                "End temporary 10-minute edit class now"
                            ) {
                                viewModel.revokeTemporaryUnlock()
                                statusMsg = "Attendance lock re-enabled"
                            }
                        } else {
                            SettingsActionRow(
                                Icons.Outlined.LockOpen,
                                AccentPurple,
                                "10-Minute Admin Unlock",
                                "Verify PIN/fingerprint to fix an older entry, then auto-relock"
                            ) {
                                runWithDeviceAuth(
                                    "Admin Unlock (10 Min)",
                                    "Verify fingerprint or PIN to edit locked attendance"
                                ) {
                                    viewModel.grantTemporaryUnlock(10)
                                    statusMsg = "Unlocked for 10 minutes • Auto-relocks after"
                                }
                            }
                        }
                    }
                }
            }
        }

        item { Text("Appearance", color = AccentPurple, fontWeight = FontWeight.Bold, fontSize = 13.sp) }
            item {
                Surface(Modifier.fillMaxWidth().border(0.5.dp, CardBorder, RoundedCornerShape(20.dp)), shape = RoundedCornerShape(20.dp), color = CardDark) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("App Theme", color = AppThemeColors.textPrimary, fontWeight = FontWeight.SemiBold)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(1 to "Light", 2 to "Dark", 0 to "System").forEach { (mode, label) ->
                                FilterChip(selected = themeMode == mode, onClick = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onThemeChange(mode) }, label = { Text(label) }, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            item { Text("Smart Reminders & Notifications", color = AccentPurple, fontWeight = FontWeight.Bold, fontSize = 13.sp) }
            item {
                val prefs = remember { context.getSharedPreferences("attendease_prefs", android.content.Context.MODE_PRIVATE) }
                var morningEnabled by remember { mutableStateOf(prefs.getBoolean("morning_briefing_enabled", true)) }
                var eveningEnabled by remember { mutableStateOf(prefs.getBoolean("evening_reminder_enabled", true)) }
                var mHour by remember { mutableIntStateOf(prefs.getInt("morning_hour", 8)) }
                var mMin by remember { mutableIntStateOf(prefs.getInt("morning_minute", 0)) }
                var eHour by remember { mutableIntStateOf(prefs.getInt("evening_hour", 19)) }
                var eMin by remember { mutableIntStateOf(prefs.getInt("evening_minute", 0)) }
                val scope = rememberCoroutineScope()

                fun fmt12h(h: Int, m: Int): String {
                    val amPm = if (h < 12) "AM" else "PM"
                    val h12 = when {
                        h == 0 -> 12
                        h > 12 -> h - 12
                        else -> h
                    }
                    return String.format(Locale.ENGLISH, "%d:%02d %s", h12, m, amPm)
                }

                Surface(Modifier.fillMaxWidth().border(0.5.dp, CardBorder, RoundedCornerShape(20.dp)), shape = RoundedCornerShape(20.dp), color = CardDark) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text("Morning Briefing (${fmt12h(mHour, mMin)})", color = AppThemeColors.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                    Text("Summarizes today's classes & warns if any subject is near 75%", fontSize = 12.sp, color = AppThemeColors.textSecondary)
                                }
                                Switch(checked = morningEnabled, onCheckedChange = {
                                    morningEnabled = it
                                    prefs.edit().putBoolean("morning_briefing_enabled", it).apply()
                                    com.foss.attendease.utils.DailyReminderWorker.scheduleAllReminders(context, forceUpdate = true)
                                })
                            }
                            if (morningEnabled) {
                                val morningPresets = listOf(7 to 0, 7 to 30, 8 to 0)
                                val isCustomMorning = morningPresets.none { it.first == mHour && it.second == mMin }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    morningPresets.forEach { (h, m) ->
                                        val sel = mHour == h && mMin == m
                                        FilterChip(
                                            selected = sel,
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                mHour = h
                                                mMin = m
                                                prefs.edit().putInt("morning_hour", h).putInt("morning_minute", m).apply()
                                                com.foss.attendease.utils.DailyReminderWorker.scheduleAllReminders(context, forceUpdate = true)
                                                statusMsg = "Morning Glance set for ${fmt12h(h, m)}"
                                            },
                                            label = { Text(fmt12h(h, m), fontSize = 10.5.sp, maxLines = 1) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    FilterChip(
                                        selected = isCustomMorning,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            android.app.TimePickerDialog(
                                                context,
                                                { _, pickedH, pickedM ->
                                                    mHour = pickedH
                                                    mMin = pickedM
                                                    prefs.edit().putInt("morning_hour", pickedH).putInt("morning_minute", pickedM).apply()
                                                    com.foss.attendease.utils.DailyReminderWorker.scheduleAllReminders(context, forceUpdate = true)
                                                    statusMsg = "Morning Glance set for ${fmt12h(pickedH, pickedM)}"
                                                },
                                                mHour,
                                                mMin,
                                                false
                                            ).show()
                                        },
                                        label = {
                                            Text(
                                                if (isCustomMorning) fmt12h(mHour, mMin) else "Custom",
                                                fontSize = 10.5.sp,
                                                maxLines = 1
                                            )
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = CardBorder)

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text("Evening Wrap-Up (${fmt12h(eHour, eMin)})", color = AppThemeColors.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                    Text("Alerts with one-tap Mark All Present if classes are unmarked", fontSize = 12.sp, color = AppThemeColors.textSecondary)
                                }
                                Switch(checked = eveningEnabled, onCheckedChange = {
                                    eveningEnabled = it
                                    prefs.edit().putBoolean("evening_reminder_enabled", it).apply()
                                    com.foss.attendease.utils.DailyReminderWorker.scheduleAllReminders(context, forceUpdate = true)
                                })
                            }
                            if (eveningEnabled) {
                                val eveningPresets = listOf(18 to 0, 19 to 0, 20 to 0)
                                val isCustomEvening = eveningPresets.none { it.first == eHour && it.second == eMin }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    eveningPresets.forEach { (h, m) ->
                                        val sel = eHour == h && eMin == m
                                        FilterChip(
                                            selected = sel,
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                eHour = h
                                                eMin = m
                                                prefs.edit().putInt("evening_hour", h).putInt("evening_minute", m).apply()
                                                com.foss.attendease.utils.DailyReminderWorker.scheduleAllReminders(context, forceUpdate = true)
                                                statusMsg = "Evening Check-In set for ${fmt12h(h, m)}"
                                            },
                                            label = { Text(fmt12h(h, m), fontSize = 10.5.sp, maxLines = 1) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    FilterChip(
                                        selected = isCustomEvening,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            android.app.TimePickerDialog(
                                                context,
                                                { _, pickedH, pickedM ->
                                                    eHour = pickedH
                                                    eMin = pickedM
                                                    prefs.edit().putInt("evening_hour", pickedH).putInt("evening_minute", pickedM).apply()
                                                    com.foss.attendease.utils.DailyReminderWorker.scheduleAllReminders(context, forceUpdate = true)
                                                    statusMsg = "Evening Check-In set for ${fmt12h(pickedH, pickedM)}"
                                                },
                                                eHour,
                                                eMin,
                                                false
                                            ).show()
                                        },
                                        label = {
                                            Text(
                                                if (isCustomEvening) fmt12h(eHour, eMin) else "Custom",
                                                fontSize = 10.5.sp,
                                                maxLines = 1
                                            )
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = CardBorder)
                        SettingsActionRow(Icons.Outlined.NotificationsActive, AccentPurple, "Preview Morning Briefing Now", "Send today's live schedule & target alert to status bar") {
                            scope.launch {
                                com.foss.attendease.utils.DailyReminderWorker.sendSmartNotification(context, "MORNING", isPreview = true)
                                statusMsg = "Morning Briefing sent to your status bar!"
                            }
                        }
                        HorizontalDivider(color = CardBorder)
                        SettingsActionRow(Icons.Outlined.DoneAll, GreenOk, "Preview Evening Wrap-Up Now", "Test Evening Wrap-Up with one-tap Mark All Present button") {
                            scope.launch {
                                com.foss.attendease.utils.DailyReminderWorker.sendSmartNotification(context, "EVENING", isPreview = true)
                                statusMsg = "Evening Wrap-Up sent to your status bar!"
                            }
                        }
                        HorizontalDivider(color = CardBorder)
                        SettingsActionRow(Icons.Outlined.Settings, AppThemeColors.textSecondary, "System Notification Settings", "Allow reminders & evening alerts in Android settings") {
                            context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply { putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName) })
                        }
                    }
                }
            }

            item { Text("Your Data & Auto-Backup", color = AccentPurple, fontWeight = FontWeight.Bold, fontSize = 13.sp) }
            item {
                Surface(Modifier.fillMaxWidth().border(0.5.dp, CardBorder, RoundedCornerShape(20.dp)), shape = RoundedCornerShape(20.dp), color = CardDark) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val autoBackupSubtitle = remember(allLogs.size, analytics.size) {
                            val f = java.io.File(context.filesDir, "auto_backup_latest.json")
                            if (f.exists()) {
                                val ts = java.time.Instant.ofEpochMilli(f.lastModified())
                                    .atZone(java.time.ZoneId.systemDefault())
                                    .format(java.time.format.DateTimeFormatter.ofPattern("dd MMM, hh:mm a", java.util.Locale.ENGLISH))
                                "Last saved: $ts • Tap to restore"
                            } else {
                                "Recover from the latest automatic local backup"
                            }
                        }
                        SettingsActionRow(Icons.Outlined.History, GreenOk, "Restore Auto-Saved Snapshot", autoBackupSubtitle) { viewModel.restoreAutoLocalBackup { statusMsg = it } }
                        HorizontalDivider(color = CardBorder)
                        SettingsActionRow(Icons.Outlined.PictureAsPdf, Color(0xFFF43F5E), "Export as PDF Report", "Formatted A4 semester summary & attendance log") { pdfLauncher.launch("attendease_report.pdf") }
                        HorizontalDivider(color = CardBorder)
                        SettingsActionRow(Icons.Outlined.Description, AccentPurple, "Export as CSV", "Attendance muster sheet for Excel / Google Sheets") { csvLauncher.launch("attendease_muster.csv") }
                        HorizontalDivider(color = CardBorder)
                        SettingsActionRow(Icons.Outlined.CloudUpload, AccentPurple, "Export as JSON", "Full portable backup to move to another phone") { exportLauncher.launch("attendease_backup.json") }
                        HorizontalDivider(color = CardBorder)
                        SettingsActionRow(Icons.Outlined.Restore, AccentPurple, "Restore from JSON Backup", "Replace current records with an exported JSON file") { importLauncher.launch(arrayOf("application/json")) }
                    }
                }
            }
        }
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            icon = { Icon(Icons.Outlined.WarningAmber, null, tint = RedMiss, modifier = Modifier.size(30.dp)) },
            title = { Text("Start New Semester?", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("You are about to permanently wipe all data for the current semester:")
                    Surface(shape = RoundedCornerShape(12.dp), color = ElevatedPill) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("• ${analytics.size} Subject(s) & Syllabi", fontSize = 13.sp, color = AppThemeColors.textPrimary)
                            Text("• ${allSlots.size} Weekly Timetable Slot(s)", fontSize = 13.sp, color = AppThemeColors.textPrimary)
                            Text("• ${allLogs.size} Logged Attendance Record(s)", fontSize = 13.sp, color = AppThemeColors.textPrimary)
                        }
                    }
                    Text("Tip: Export a JSON backup first if you want to archive this semester's records.", fontSize = 12.sp, color = AppThemeColors.textSecondary)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    runWithDeviceAuth(
                        "Confirm Semester Reset",
                        "Verify fingerprint or PIN to permanently wipe all semester data"
                    ) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.resetSemester { msg -> statusMsg = msg }
                    }
                }) { Text("Yes, Reset Everything", color = RedMiss, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun SettingsActionRow(icon: ImageVector, iconTint: Color, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(iconTint.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) { Icon(icon, null, tint = iconTint, modifier = Modifier.size(18.dp)) }
        Column(Modifier.weight(1f)) {
            Text(title, color = AppThemeColors.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(subtitle, color = AppThemeColors.textSecondary, fontSize = 12.sp)
        }
        Icon(Icons.Default.ChevronRight, null, tint = AppThemeColors.textSecondary)
    }
}

private data class ParsedLabTask(
    val raw: com.foss.attendease.data.ChecklistItem,
    val category: String,
    val stage: Int,
    val cleanTitle: String
)

private fun parseLabTask(item: com.foss.attendease.data.ChecklistItem): ParsedLabTask {
    val rawTitle = item.title.trim()
    return if (rawTitle.startsWith("[") && "|" in rawTitle && "] " in rawTitle) {
        val header = rawTitle.substringAfter("[").substringBefore("]")
        val cat = header.substringBefore("|").let { if (it == "ASN") "ASN" else "EXP" }
        val stg = header.substringAfter("|").toIntOrNull() ?: if (item.isCompleted) 3 else 0
        val clean = rawTitle.substringAfter("] ").trim()
        ParsedLabTask(raw = item, category = cat, stage = stg.coerceIn(0, 3), cleanTitle = clean)
    } else {
        ParsedLabTask(
            raw = item,
            category = "EXP",
            stage = if (item.isCompleted) 3 else 0,
            cleanTitle = rawTitle
        )
    }
}

@Composable
private fun LabWorkTrackerSection(
    subjectId: Int,
    tasks: List<com.foss.attendease.data.ChecklistItem>,
    viewModel: AcademicViewModel
) {
    var filterTab by remember { mutableStateOf("ALL") }
    var showAddDialog by remember { mutableStateOf(false) }
    var revertPrompt by remember { mutableStateOf<Triple<ParsedLabTask, Int, String>?>(null) }
    var deletePrompt by remember { mutableStateOf<ParsedLabTask?>(null) }

    val parsed = remember(tasks) { tasks.map { parseLabTask(it) } }
    val expList = remember(parsed) { parsed.filter { it.category == "EXP" } }
    val asnList = remember(parsed) { parsed.filter { it.category == "ASN" } }
    val visibleList = when (filterTab) {
        "EXP" -> expList
        "ASN" -> asnList
        else -> parsed
    }
    val checkedTotal = parsed.count { it.stage >= 3 }
    val completionRatio = if (parsed.isEmpty()) 0f else checkedTotal.toFloat() / parsed.size.toFloat()

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = CardDark,
        modifier = Modifier
            .fillMaxWidth()
            .border(0.5.dp, CardBorder, RoundedCornerShape(20.dp))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Experiments & Assignments",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = AppThemeColors.textPrimary
                    )
                    Text(
                        "$checkedTotal of ${parsed.size} Checked",
                        fontSize = 11.sp,
                        color = AppThemeColors.textSecondary
                    )
                }
                FilledTonalButton(
                    onClick = { showAddDialog = true },
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = AppThemeColors.surfaceElevated,
                        contentColor = Color(0xFFA5B4FC)
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Add", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            if (parsed.isNotEmpty()) {
                val perfCount = parsed.count { it.stage >= 1 }
                val writCount = parsed.count { it.stage >= 2 }
                val chkdCount = parsed.count { it.stage >= 3 }
                val totalF = parsed.size.toFloat()

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    // Segmented 3-Color Track Record Bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(50))
                            .background(AppThemeColors.surfaceElevated),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        val onlyPerf = (perfCount - writCount).coerceAtLeast(0)
                        val onlyWrit = (writCount - chkdCount).coerceAtLeast(0)
                        if (chkdCount > 0) {
                            Box(Modifier.weight(chkdCount / totalF).fillMaxHeight().background(Color(0xFF10B981)))
                        }
                        if (onlyWrit > 0) {
                            Box(Modifier.weight(onlyWrit / totalF).fillMaxHeight().background(Color(0xFFF59E0B)))
                        }
                        if (onlyPerf > 0) {
                            Box(Modifier.weight(onlyPerf / totalF).fillMaxHeight().background(Color(0xFF6366F1)))
                        }
                        val pendingCount = (parsed.size - perfCount).coerceAtLeast(0)
                        if (pendingCount > 0) {
                            Box(Modifier.weight(pendingCount / totalF).fillMaxHeight().background(Color.Transparent))
                        }
                    }

                    // Track Record Summary Pills
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Performed: $perfCount/${parsed.size}", fontSize = 11.sp, color = Color(0xFFA5B4FC), fontWeight = FontWeight.Medium)
                        Text("Written: $writCount/${parsed.size}", fontSize = 11.sp, color = Color(0xFFFBBF24), fontWeight = FontWeight.Medium)
                        Text("Checked: $chkdCount/${parsed.size}", fontSize = 11.sp, color = Color(0xFF34D399), fontWeight = FontWeight.Bold)
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    Triple("ALL", "All (${parsed.size})", Color(0xFF6366F1)),
                    Triple("EXP", "Experiments (${expList.size})", Color(0xFF06B6D4)),
                    Triple("ASN", "Assignments (${asnList.size})", Color(0xFFA855F7))
                ).forEach { (key, label, accent) ->
                    val selected = filterTab == key
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable { filterTab = key },
                        shape = RoundedCornerShape(50),
                        color = if (selected) accent.copy(alpha = 0.25f) else AppThemeColors.surfaceElevated
                    ) {
                        Text(
                            label,
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) AppThemeColors.textPrimary else AppThemeColors.textSecondary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            if (visibleList.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = AppThemeColors.surfaceElevated.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "No items yet. Tap + Add to track experiments or assignments.",
                        fontSize = 12.sp,
                        color = AppThemeColors.textSecondary,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            } else {
                visibleList.forEach { task ->
                    val badgeColor = if (task.category == "EXP") Color(0xFF06B6D4) else Color(0xFFA855F7)
                    val badgeLabel = if (task.category == "EXP") "EXP" else "ASN"
                    val cardBorder = when (task.stage) {
                        3 -> Color(0xFF10B981).copy(alpha = 0.55f)
                        2 -> Color(0xFFF59E0B).copy(alpha = 0.4f)
                        1 -> Color(0xFF6366F1).copy(alpha = 0.4f)
                        else -> AppThemeColors.borderHairline
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = AppThemeColors.surfaceElevated,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(0.85.dp, cardBorder, RoundedCornerShape(14.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        badgeLabel,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = badgeColor,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(badgeColor.copy(alpha = 0.16f))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                    Text(
                                        task.cleanTitle,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (task.stage >= 3) AppThemeColors.textSecondary else AppThemeColors.textPrimary
                                    )
                                }
                                IconButton(
                                    onClick = { deletePrompt = task },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        Icons.Default.DeleteOutline,
                                        contentDescription = "Delete",
                                        tint = Color(0xFFEF4444).copy(alpha = 0.85f),
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(
                                    Triple(1, "1. Performed", Color(0xFF6366F1)),
                                    Triple(2, "2. Written", Color(0xFFF59E0B)),
                                    Triple(3, "3. Checked", Color(0xFF10B981))
                                ).forEach { (stepNum, stepLabel, stepColor) ->
                                    val completed = task.stage >= stepNum
                                    val isNextStep = task.stage + 1 == stepNum
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (completed) stepColor.copy(alpha = 0.24f) else AppThemeColors.surfaceCard)
                                            .border(
                                                width = if (isNextStep) 1.dp else 0.dp,
                                                color = if (isNextStep) stepColor.copy(alpha = 0.6f) else Color.Transparent,
                                                shape = RoundedCornerShape(8.dp)
                                            )
                                            .clickable {
                                                if (stepNum > task.stage) {
                                                    viewModel.setLabTaskStage(task.raw, stepNum)
                                                } else {
                                                    val targetStage = stepNum - 1
                                                    val targetName = when (targetStage) {
                                                        0 -> "Pending (Unperformed)"
                                                        1 -> "Performed only"
                                                        2 -> "Written (Unchecked)"
                                                        else -> "Pending"
                                                    }
                                                    revertPrompt = Triple(task, targetStage, targetName)
                                                }
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(vertical = 7.dp, horizontal = 4.dp),
                                            horizontalArrangement = Arrangement.Center,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                if (completed) "✓ ${stepLabel.substringAfter(". ")}" else stepLabel,
                                                fontSize = 11.sp,
                                                fontWeight = if (completed || isNextStep) FontWeight.Bold else FontWeight.Normal,
                                                color = when {
                                                    completed -> stepColor
                                                    isNextStep -> AppThemeColors.textPrimary
                                                    else -> AppThemeColors.textMuted
                                                },
                                                maxLines = 1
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
    }

    revertPrompt?.let { (task, targetStage, targetName) ->
        AlertDialog(
            onDismissRequest = { revertPrompt = null },
            containerColor = CardDark,
            title = {
                Text("Revert Progress?", color = AppThemeColors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            },
            text = {
                Text(
                    "Revert '${task.cleanTitle}' back to $targetName?",
                    fontSize = 13.sp,
                    color = AppThemeColors.textSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.setLabTaskStage(task.raw, targetStage)
                        revertPrompt = null
                    }
                ) {
                    Text("Yes, Revert", color = Color(0xFFF59E0B), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { revertPrompt = null }) {
                    Text("Cancel", color = AppThemeColors.textSecondary)
                }
            }
        )
    }

    deletePrompt?.let { task ->
        AlertDialog(
            onDismissRequest = { deletePrompt = null },
            containerColor = CardDark,
            title = {
                Text("Delete Item?", color = AppThemeColors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            },
            text = {
                Text(
                    "Are you sure you want to delete '${task.cleanTitle}'? This cannot be undone.",
                    fontSize = 13.sp,
                    color = AppThemeColors.textSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteChecklist(task.raw)
                        deletePrompt = null
                    }
                ) {
                    Text("Delete", color = Color(0xFFEF4444), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletePrompt = null }) {
                    Text("Cancel", color = AppThemeColors.textSecondary)
                }
            }
        )
    }

    if (showAddDialog) {
        var cat by remember { mutableStateOf("EXP") }
        val nextIndex = if (cat == "EXP") expList.size + 1 else asnList.size + 1
        var titleInput by remember(cat, nextIndex) {
            mutableStateOf(if (cat == "EXP") "Experiment $nextIndex" else "Assignment $nextIndex")
        }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            containerColor = CardDark,
            title = {
                Text(
                    if (cat == "EXP") "New Experiment" else "New Assignment",
                    color = AppThemeColors.textPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("EXP" to "Experiment", "ASN" to "Assignment").forEach { (key, label) ->
                            val active = cat == key
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { cat = key },
                                shape = RoundedCornerShape(12.dp),
                                color = if (active) Color(0xFF6366F1) else AppThemeColors.surfaceElevated
                            ) {
                                Box(
                                    modifier = Modifier.padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        label,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (active) AppThemeColors.textPrimary else AppThemeColors.textSecondary
                                    )
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = titleInput,
                        onValueChange = { titleInput = it },
                        singleLine = true,
                        label = { Text("Title", fontSize = 12.sp) },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(5, 8, 10).forEach { count ->
                            FilledTonalButton(
                                onClick = {
                                    viewModel.batchAddLabTasks(subjectId, cat, count)
                                    showAddDialog = false
                                },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = AppThemeColors.surfaceElevated,
                                    contentColor = Color(0xFFA5B4FC)
                                ),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp)
                            ) {
                                Text("+ 1–$count", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (titleInput.isNotBlank()) {
                            viewModel.addLabTask(subjectId, cat, titleInput, 0)
                            showAddDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6366F1))
                ) {
                    Text("Add", color = AppThemeColors.textPrimary, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) {
                    Text("Cancel", color = AppThemeColors.textSecondary)
                }
            }
        )
    }
}
