@file:OptIn(ExperimentalMaterial3Api::class)

package com.foss.attendease.ui

import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Functions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foss.attendease.data.*
import com.foss.attendease.utils.AnalyticsEngine
import com.foss.attendease.utils.SubjectAnalytics
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

private val CardDark @Composable get() = AppThemeColors.surfaceCard
private val CardBorder @Composable get() = AppThemeColors.borderHairline
private val AccentLavender = Color(0xFF9B95FF)
private val SafeGreen = Color(0xFF22C55E)
private val DangerRed = Color(0xFFEF4444)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AcademicsScreen(
    viewModel: AcademicViewModel,
    modifier: Modifier = Modifier,
    onSubjectClick: (Int) -> Unit = {}
) {
    val context = LocalContext.current
    val subjects by viewModel.subjects.collectAsState()
    val analytics by viewModel.subjectAnalytics.collectAsState()
    val logs by viewModel.logs.collectAsState()
    val allSlots by viewModel.allSlots.collectAsState()
    val scores by viewModel.scores.collectAsState()
    val allSubjects by viewModel.allSubjects.collectAsState()
    val allScores by viewModel.allScores.collectAsState()
    val currentSem by viewModel.selectedSemester.collectAsState()

    var showAddScore by remember { mutableStateOf(false) }
    var historyFilter by remember { mutableStateOf<String?>(null) } // "ATTENDED", "MISSED", "ALL"
    var showAddTask by remember { mutableStateOf(false) }
    var selectedWeekIdx by remember { mutableIntStateOf(7) }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        uri?.let { viewModel.exportBackup(it) { msg -> Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() } }
    }
    val importBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let { viewModel.importBackup(it) { msg -> Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() } }
    }
    val exportCsvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri: Uri? ->
        uri?.let { viewModel.exportCsvMuster(it) { msg -> Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() } }
    }

    val exportPdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri: Uri? ->
        uri?.let { targetUri ->
            try {
                val pdf = PdfDocument()
                val pageWidth = 595   // A4 width in PostScript points (72 dpi)
                val pageHeight = 842  // A4 height in PostScript points
                val margin = 40f
                var pageNum = 1
                var page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
                var canvas = page.canvas
                var y = 48f

                val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.rgb(17, 24, 39)
                    textSize = 18f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                }
                val subTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.rgb(79, 70, 229)
                    textSize = 11f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                }
                val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.rgb(30, 41, 59)
                    textSize = 13f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                }
                val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.rgb(71, 85, 105)
                    textSize = 9.5f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                }
                val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.rgb(15, 23, 42)
                    textSize = 10f
                }
                val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.rgb(100, 116, 139)
                    textSize = 9f
                }
                val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.rgb(203, 213, 225)
                    strokeWidth = 0.8f
                }
                val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.rgb(241, 245, 249)
                }

                fun ensureSpace(needed: Float) {
                    if (y + needed > pageHeight - 44f) {
                        pdf.finishPage(page)
                        pageNum++
                        page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
                        canvas = page.canvas
                        y = 48f
                    }
                }

                // Header
                canvas.drawText("AttendEase — Semester $currentSem Academic Report", margin, y, titlePaint)
                y += 16f
                val dateLabel = LocalDate.now().format(DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH))
                canvas.drawText("Generated on $dateLabel • MU NEP 2020 Attendance & Assessment Summary", margin, y, mutedPaint)
                y += 18f

                // Summary Strip
                val totAttNow = analytics.sumOf { it.attended }
                val totCondNow = analytics.sumOf { it.totalConducted }
                val ovPctNow = if (totCondNow == 0) 100f else (totAttNow * 100f / totCondNow)
                canvas.drawRoundRect(margin, y, pageWidth - margin, y + 42f, 8f, 8f, boxPaint)
                canvas.drawText(
                    String.format(Locale.US, "Overall Attendance: %.1f%% (%d / %d classes)", ovPctNow, totAttNow, totCondNow),
                    margin + 12f,
                    y + 17f,
                    subTitlePaint
                )
                canvas.drawText(
                    String.format(Locale.US, "Subjects: %d   •   Total Credits: %d", subjects.size, subjects.sumOf { it.credits }),
                    margin + 12f,
                    y + 32f,
                    mutedPaint
                )
                y += 60f

                // Section 1: Subject-wise Attendance Table
                canvas.drawText("1. Subject-Wise Attendance Breakdown", margin, y, sectionPaint)
                y += 16f
                canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
                y += 14f
                canvas.drawText("SUBJECT", margin, y, headerPaint)
                canvas.drawText("TYPE / CR", margin + 210f, y, headerPaint)
                canvas.drawText("ATT / COND", margin + 295f, y, headerPaint)
                canvas.drawText("ATTENDANCE", margin + 375f, y, headerPaint)
                canvas.drawText("STATUS", margin + 455f, y, headerPaint)
                y += 8f
                canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
                y += 15f

                if (analytics.isEmpty()) {
                    canvas.drawText("No subjects configured for Semester $currentSem.", margin, y, mutedPaint)
                    y += 18f
                } else {
                    analytics.forEach { item ->
                        ensureSpace(34f)
                        val subTitle = if (item.subject.code.isNotBlank()) "${item.subject.name} (${item.subject.code})" else item.subject.name
                        val shortTitle = if (subTitle.length > 34) subTitle.take(33) + "…" else subTitle
                        val typeStr = if (item.subject.type == SubjectType.PRACTICAL) "Lab • ${item.subject.credits} Cr" else "Theory • ${item.subject.credits} Cr"
                        val pctColor = if (item.isBelowTarget) android.graphics.Color.rgb(220, 38, 38) else android.graphics.Color.rgb(22, 163, 74)
                        val statusPaint = Paint(bodyPaint).apply {
                            color = pctColor
                            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                        }
                        canvas.drawText(shortTitle, margin, y, bodyPaint)
                        canvas.drawText(typeStr, margin + 210f, y, mutedPaint)
                        canvas.drawText("${item.attended} / ${item.totalConducted} sess", margin + 295f, y, bodyPaint)
                        canvas.drawText(String.format(Locale.US, "%.1f%%", item.percentage), margin + 375f, y, statusPaint)
                        canvas.drawText(if (item.isBelowTarget) "Below ${item.subject.targetPercentage}%" else "Safe", margin + 455f, y, statusPaint)
                        y += 13f
                        val advShort = if (item.advisoryText.length > 82) item.advisoryText.take(81) + "…" else item.advisoryText
                        canvas.drawText(advShort, margin + 6f, y, mutedPaint)
                        y += 14f
                    }
                }

                y += 14f
                ensureSpace(60f)

                // Section 2: Internal & Exam Assessment Marks
                canvas.drawText("2. Assessment & CIA Marks Summary", margin, y, sectionPaint)
                y += 16f
                canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
                y += 14f
                canvas.drawText("SUBJECT", margin, y, headerPaint)
                canvas.drawText("COMPONENT", margin + 210f, y, headerPaint)
                canvas.drawText("SCORE", margin + 345f, y, headerPaint)
                canvas.drawText("PERCENTAGE", margin + 435f, y, headerPaint)
                y += 8f
                canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
                y += 15f

                if (scores.isEmpty()) {
                    canvas.drawText("No assessment marks logged yet for Semester $currentSem.", margin, y, mutedPaint)
                    y += 18f
                } else {
                    val subLookup = subjects.associateBy { it.id }
                    scores.sortedWith(compareBy({ subLookup[it.subjectId]?.name ?: "" }, { it.examName })).forEach { sc ->
                        ensureSpace(22f)
                        val sName = subLookup[sc.subjectId]?.name ?: "Subject #${sc.subjectId}"
                        val shortSub = if (sName.length > 32) sName.take(31) + "…" else sName
                        val scPct = if (sc.maxMarks > 0f) (sc.marksObtained * 100f / sc.maxMarks) else 0f
                        canvas.drawText(shortSub, margin, y, bodyPaint)
                        canvas.drawText(sc.examName, margin + 210f, y, bodyPaint)
                        canvas.drawText(String.format(Locale.US, "%.1f / %.1f", sc.marksObtained, sc.maxMarks), margin + 345f, y, bodyPaint)
                        canvas.drawText(String.format(Locale.US, "%.1f%%", scPct), margin + 435f, y, bodyPaint)
                        y += 16f
                    }
                }

                pdf.finishPage(page)
                context.contentResolver.openOutputStream(targetUri)?.use { out ->
                    pdf.writeTo(out)
                }
                pdf.close()
                Toast.makeText(context, "PDF Academic Report saved!", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, "PDF export failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    val totAtt = analytics.sumOf { it.attended }
    val totCond = analytics.sumOf { it.totalConducted }
    val totMissed = (totCond - totAtt).coerceAtLeast(0)
    val overallPct = if (totCond == 0) 100f else (totAtt * 100f / totCond)

    // Average only active subjects with >= 1 conducted hour so unlogged 0/0 subjects don't inflate %
    val activeAnalytics = analytics.filter { it.totalConducted > 0 }
    val subjectAvgPct = if (activeAnalytics.isEmpty()) 0f else activeAnalytics.map { it.percentage }.average().toFloat()

    val today = LocalDate.now()
    val monthStartEpoch = today.withDayOfMonth(1).toEpochDay()
    val monthLogs = logs.filter { it.dateEpochDay >= monthStartEpoch && it.status != AttendanceStatus.CANCELLED }
    val monthAtt = monthLogs.filter { it.status.countsAsPresent }.sumOf { it.weight }
    val monthCond = monthLogs.sumOf { it.weight }
    val monthPct = if (monthCond == 0) 0 else ((monthAtt * 100f) / monthCond).toInt()

    // Last 8 weeks (Sunday -> Saturday)
    val thisSunday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))
    val weekFmt = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
    data class WeekStat(val label: String, val attended: Int, val total: Int, val pct: Float)
    val weeklyStats = (7 downTo 0).map { offset ->
        val start = thisSunday.minusWeeks(offset.toLong())
        val end = start.plusDays(6)
        val wLogs = logs.filter {
            it.dateEpochDay in start.toEpochDay()..end.toEpochDay() && it.status != AttendanceStatus.CANCELLED
        }
        val wAtt = wLogs.filter { it.status.countsAsPresent }.sumOf { it.weight }
        val wTot = wLogs.sumOf { it.weight }
        val pct = if (wTot == 0) 0f else (wAtt * 100f / wTot)
        val lbl = if (offset == 0) "This\nweek" else start.format(weekFmt).replace(" ", "\n")
        WeekStat(lbl, wAtt, wTot, pct)
    }
    val focusedWeek = weeklyStats.getOrElse(selectedWeekIdx) { weeklyStats.last() }

    val cgpa: Float = remember(allSubjects, allScores) {
        val graded = allSubjects.mapNotNull { sub ->
            val subScores = allScores.filter { it.subjectId == sub.id && it.maxMarks > 0f }
            if (subScores.isEmpty()) null
            else {
                val maxSum = subScores.sumOf { it.maxMarks.toDouble() }; val pct = if (maxSum <= 0.0) 0f else (subScores.sumOf { it.marksObtained.toDouble() } / maxSum * 100.0).toFloat()
                val gp = when {
                    pct >= 80f -> 10f
                    pct >= 75f -> 9f
                    pct >= 70f -> 8f
                    pct >= 60f -> 7f
                    pct >= 50f -> 6f
                    pct >= 45f -> 5f
                    pct >= 40f -> 4f
                    else -> 0f
                }
                gp * sub.credits to sub.credits
            }
        }
        val totalCredits = graded.sumOf { it.second }
        if (totalCredits == 0) 0f else (graded.sumOf { it.first.toDouble() } / totalCredits).toFloat()
    }

    val sgpa: Float = remember(subjects, scores) {
        val graded = subjects.mapNotNull { sub ->
            val subScores = scores.filter { it.subjectId == sub.id && it.maxMarks > 0f }
            if (subScores.isEmpty()) null
            else {
                val maxSum = subScores.sumOf { it.maxMarks.toDouble() }; val pct = if (maxSum <= 0.0) 0f else (subScores.sumOf { it.marksObtained.toDouble() } / maxSum * 100.0).toFloat()
                val gp = when {
                    pct >= 80f -> 10f
                    pct >= 75f -> 9f
                    pct >= 70f -> 8f
                    pct >= 60f -> 7f
                    pct >= 50f -> 6f
                    pct >= 45f -> 5f
                    pct >= 40f -> 4f
                    else -> 0f
                }
                gp * sub.credits to sub.credits
            }
        }
        val totalCredits = graded.sumOf { it.second }
        if (totalCredits == 0) 0f else (graded.sumOf { it.first.toDouble() } / totalCredits).toFloat()
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(AppThemeColors.bgPure)
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 16.dp, bottom = 136.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("Statistics", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = AppThemeColors.textPrimary)
        }

        // Top 3 Counter Cards
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                ClickableStatCounterBox(
                    icon = Icons.Outlined.CheckCircle,
                    tint = SafeGreen,
                    value = "$totAtt",
                    label = "Attended",
                    modifier = Modifier.weight(1f),
                    onClick = { historyFilter = "ATTENDED" }
                )
                ClickableStatCounterBox(
                    icon = Icons.Outlined.Cancel,
                    tint = DangerRed,
                    value = "$totMissed",
                    label = "Missed",
                    modifier = Modifier.weight(1f),
                    onClick = { historyFilter = "MISSED" }
                )
                ClickableStatCounterBox(
                    icon = Icons.Outlined.Functions,
                    tint = AccentLavender,
                    value = "$totCond",
                    label = "Total",
                    modifier = Modifier.weight(1f),
                    onClick = { historyFilter = "ALL" }
                )
            }
        }

        // Subject Average & This Month Cards
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .border(1.dp, CardBorder, RoundedCornerShape(18.dp)),
                    shape = RoundedCornerShape(18.dp),
                    color = CardDark
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Active avg", fontSize = 12.sp, color = AppThemeColors.textSecondary)
                        Text(
                            if (activeAnalytics.isEmpty()) "—" else "${subjectAvgPct.toInt()}%",
                            fontSize = 24.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = AppThemeColors.textPrimary
                        )
                        Text(
                            "All classes: ${overallPct.toInt()}%",
                            fontSize = 11.sp,
                            color = AppThemeColors.textMuted
                        )
                    }
                }
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .border(1.dp, CardBorder, RoundedCornerShape(18.dp)),
                    shape = RoundedCornerShape(18.dp),
                    color = CardDark
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("This month", fontSize = 12.sp, color = AppThemeColors.textSecondary)
                        Text(
                            "$monthPct%",
                            fontSize = 24.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = AppThemeColors.textPrimary
                        )
                        Text(
                            "$monthAtt of $monthCond class${if (monthCond == 1) "" else "es"}",
                            fontSize = 11.sp,
                            color = AppThemeColors.textMuted
                        )
                    }
                }
            }
        }

        // Weekly / Monthly Trend Card with interactive bars + 75% dashed line
        item {
            var trendMode by remember { mutableStateOf("WEEKLY") } // "WEEKLY" or "MONTHLY"
            var selectedMonthIdx by remember { mutableIntStateOf(5) }

            data class TrendBucket(
                val label: String,
                val fullTitle: String,
                val attended: Int,
                val total: Int,
                val pct: Float
            )

            val monthlyStats = remember(logs, subjects) {
                val activeIds = subjects.map { it.id }.toSet()
                val semLogs = logs.filter { it.subjectId in activeIds }
                val today = LocalDate.now()
                val fmt = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)
                val fullFmt = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)
                (5 downTo 0).map { offset ->
                    val targetYm = today.minusMonths(offset.toLong())
                    val mLogs = semLogs.filter {
                        val d = LocalDate.ofEpochDay(it.dateEpochDay)
                        d.year == targetYm.year && d.monthValue == targetYm.monthValue
                    }
                    val att = mLogs.filter { it.status.countsAsPresent }.sumOf { it.weight }
                    val tot = mLogs.filter { it.status.countsInTotal }.sumOf { it.weight }
                    val pct = if (tot > 0) (att * 100f) / tot else 0f
                    TrendBucket(
                        label = if (offset == 0) "This\nmo" else targetYm.format(fmt),
                        fullTitle = if (offset == 0) "This month (${targetYm.format(fmt)})" else targetYm.format(fullFmt),
                        attended = att,
                        total = tot,
                        pct = pct
                    )
                }
            }

            val buckets = remember(trendMode, weeklyStats, monthlyStats) {
                if (trendMode == "WEEKLY") {
                    weeklyStats.mapIndexed { idx, w ->
                        TrendBucket(
                            label = w.label,
                            fullTitle = if (idx == weeklyStats.lastIndex) "Current week" else w.label.replace("\n", " "),
                            attended = w.attended,
                            total = w.total,
                            pct = w.pct
                        )
                    }
                } else {
                    monthlyStats
                }
            }

            val activeIdx = if (trendMode == "WEEKLY") selectedWeekIdx.coerceIn(0, (buckets.size - 1).coerceAtLeast(0))
            else selectedMonthIdx.coerceIn(0, (buckets.size - 1).coerceAtLeast(0))
            val focusedBucket = buckets.getOrNull(activeIdx) ?: TrendBucket("-", "-", 0, 0, 0f)

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            if (trendMode == "WEEKLY") "Weekly trend" else "Monthly trend",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = AppThemeColors.textPrimary
                        )
                        Text(
                            if (trendMode == "WEEKLY") "Tap a bar to inspect • Last 8 weeks"
                            else "Tap a bar to inspect • Last 6 months",
                            fontSize = 12.sp,
                            color = AppThemeColors.textSecondary
                        )
                    }

                    // Segmented Weekly / Monthly Switcher
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = AppThemeColors.surfaceElevated,
                        border = androidx.compose.foundation.BorderStroke(1.dp, CardBorder)
                    ) {
                        Row(modifier = Modifier.padding(3.dp)) {
                            listOf("WEEKLY" to "Weekly", "MONTHLY" to "Monthly").forEach { (mode, title) ->
                                val active = trendMode == mode
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(if (active) AccentLavender else Color.Transparent)
                                        .clickable { trendMode = mode }
                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Text(
                                        title,
                                        fontSize = 11.sp,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                        color = if (active) Color(0xFF0F131A) else AppThemeColors.textSecondary
                                    )
                                }
                            }
                        }
                    }
                }

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, CardBorder, RoundedCornerShape(18.dp)),
                    shape = RoundedCornerShape(18.dp),
                    color = CardDark
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Column {
                                Text(
                                    focusedBucket.fullTitle,
                                    fontSize = 12.sp,
                                    color = AppThemeColors.textSecondary
                                )
                                Text(
                                    "${focusedBucket.pct.toInt()}%",
                                    fontSize = 26.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = AppThemeColors.textPrimary
                                )
                            }
                            Text(
                                "${focusedBucket.attended} of ${focusedBucket.total} class${if (focusedBucket.total == 1) "" else "es"}",
                                fontSize = 12.sp,
                                color = AppThemeColors.textSecondary
                            )
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(110.dp)
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val targetY = size.height * (1f - 0.75f)
                                drawLine(
                                    color = Color(0xFF475569),
                                    start = Offset(0f, targetY),
                                    end = Offset(size.width, targetY),
                                    strokeWidth = 2f,
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Bottom
                            ) {
                                buckets.forEachIndexed { idx, b ->
                                    val barFraction = if (b.total == 0) 0.04f else (b.pct / 100f).coerceIn(0.08f, 1f)
                                    val isSelected = idx == activeIdx
                                    val barColor = when {
                                        b.total == 0 -> Color(0xFF232A3A)
                                        isSelected -> AccentLavender
                                        b.pct >= 75f -> SafeGreen.copy(alpha = 0.75f)
                                        else -> DangerRed.copy(alpha = 0.8f)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight(barFraction)
                                            .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                                            .background(barColor)
                                            .clickable {
                                                if (trendMode == "WEEKLY") selectedWeekIdx = idx
                                                else selectedMonthIdx = idx
                                            }
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            buckets.forEachIndexed { idx, b ->
                                Text(
                                    text = b.label,
                                    fontSize = 10.sp,
                                    lineHeight = 12.sp,
                                    color = if (idx == activeIdx) AppThemeColors.textPrimary else AppThemeColors.textMuted,
                                    fontWeight = if (idx == activeIdx) FontWeight.Bold else FontWeight.Normal,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        Text("--- Target 75%", fontSize = 11.sp, color = AppThemeColors.textMuted)
                    }
                }
            }
        }

        // By Subject Breakdown (Lowest attendance first, active subjects first)
        item {
            val loggedSubjectIds = remember(scores) { scores.map { it.subjectId }.toSet() }
            val sgpaColor = when {
                sgpa >= 8.5 -> Color(0xFF10B981)
                sgpa >= 7.0 -> Color(0xFFA5B4FC)
                sgpa > 0.0 -> Color(0xFFF59E0B)
                else -> AppThemeColors.textSecondary
            }
            val standingLabel = when {
                sgpa >= 9.0 -> "Outstanding (O)"
                sgpa >= 8.0 -> "First Class Distinction"
                sgpa >= 7.0 -> "First Class"
                sgpa > 0.0 -> "In Progress"
                else -> "Add marks to calculate"
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(0.6.dp, AppThemeColors.borderHairline, RoundedCornerShape(22.dp)),
                shape = RoundedCornerShape(22.dp),
                color = AppThemeColors.surfaceCard
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Header: SGPA Readout + Primary "+ Log Marks" Pill
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                "MU NEP 2020 SGPA",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = AppThemeColors.textSecondary,
                                letterSpacing = 0.6.sp
                            )
                            Row(
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    String.format(java.util.Locale.US, "%.2f", sgpa),
                                    fontSize = 28.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = sgpaColor
                                )
                                Text(
                                    "/ 10.0",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = AppThemeColors.textMuted,
                                    modifier = Modifier.padding(bottom = 4.dp)
                                )
                            }
                            Text(
                                standingLabel,
                                fontSize = 11.sp,
                                color = sgpaColor.copy(alpha = 0.9f),
                                fontWeight = FontWeight.Medium
                            )
                        }

                        Button(
                            onClick = { showAddScore = true },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF6366F1),
                                contentColor = Color.White
                            ),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                        ) {
                            Icon(
                                Icons.Default.Add,
                                contentDescription = "Log Marks",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Log Marks", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    // Emerald-Green Subject Status Chips for Entered Marks
                    if (subjects.isNotEmpty()) {
                        val loggedSubs = subjects.filter { it.id in loggedSubjectIds }
                        if (loggedSubs.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    "MARKS ENTERED (${loggedSubs.size}/${subjects.size})",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF34D399),
                                    letterSpacing = 0.5.sp
                                )
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(loggedSubs, key = { "logged_${it.id}" }) { sub ->
                                        val subScores = scores.filter { it.subjectId == sub.id }
                                        val summary = subScores.joinToString(" • ") { sc ->
                                            val obtStr = if (sc.marksObtained % 1f == 0f) sc.marksObtained.toInt().toString() else sc.marksObtained.toString()
                                            val maxStr = if (sc.maxMarks % 1f == 0f) sc.maxMarks.toInt().toString() else sc.maxMarks.toString()
                                            "${sc.examName}: $obtStr/$maxStr"
                                        }
                                        Surface(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(12.dp))
                                                .border(
                                                    0.8.dp,
                                                    Color(0xFF10B981).copy(alpha = 0.45f),
                                                    RoundedCornerShape(12.dp)
                                                )
                                                .clickable { showAddScore = true },
                                            shape = RoundedCornerShape(12.dp),
                                            color = Color(0xFF10B981).copy(alpha = 0.14f)
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                                                verticalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Text(
                                                        "✓",
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.ExtraBold,
                                                        color = Color(0xFF34D399)
                                                    )
                                                    Text(
                                                        sub.name,
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = Color(0xFFECFDF5),
                                                        maxLines = 1
                                                    )
                                                }
                                                Text(
                                                    summary,
                                                    fontSize = 10.sp,
                                                    color = Color(0xFF6EE7B7)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = AppThemeColors.textPrimary.copy(alpha = 0.07f))

                    // Clean 3-Column Data Vault Row (Backup / Restore / CSV)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { exportBackupLauncher.launch("attendease_backup.json") },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            border = androidx.compose.foundation.BorderStroke(0.75.dp, AppThemeColors.textPrimary.copy(alpha = 0.14f)),
                            contentPadding = PaddingValues(vertical = 9.dp)
                        ) {
                            Text("Backup", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = AppThemeColors.textPrimary)
                        }
                        OutlinedButton(
                            onClick = { importBackupLauncher.launch(arrayOf("application/json", "*/*")) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            border = androidx.compose.foundation.BorderStroke(0.75.dp, AppThemeColors.textPrimary.copy(alpha = 0.14f)),
                            contentPadding = PaddingValues(vertical = 9.dp)
                        ) {
                            Text("Restore", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = AppThemeColors.textPrimary)
                        }
                        OutlinedButton(
                            onClick = { exportCsvLauncher.launch("attendease_report.csv") },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            border = androidx.compose.foundation.BorderStroke(0.75.dp, AppThemeColors.textPrimary.copy(alpha = 0.14f)),
                            contentPadding = PaddingValues(vertical = 9.dp)
                        ) {
                            Text("CSV", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = AppThemeColors.textPrimary)
                        }
                        OutlinedButton(
                            onClick = { exportPdfLauncher.launch("attendease_sem${currentSem}_report.pdf") },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            border = androidx.compose.foundation.BorderStroke(0.85.dp, Color(0xFF818CF8).copy(alpha = 0.55f)),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = Color(0xFF6366F1).copy(alpha = 0.16f)
                            ),
                            contentPadding = PaddingValues(vertical = 9.dp)
                        ) {
                            Text("PDF", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFFA5B4FC))
                        }
                    }
                }
            }
        }
    }

    // Interactive Attended / Missed / All History ModalBottomSheet
    val activeFilter = historyFilter
    if (activeFilter != null) {
        var selectedSubjectId by remember(activeFilter) { mutableStateOf<Int?>(null) }
        val subjectMap = remember(subjects) { subjects.associateBy { it.id } }
        val activeIds = subjectMap.keys

        fun shortSubName(full: String): String {
            val trimmed = full.trim()
            if (trimmed.contains("Multidisciplinary", ignoreCase = true)) return "MDM"
            val beforeParen = trimmed.substringBefore("(").trim()
            if (beforeParen.length <= 12) return beforeParen
            val words = beforeParen.split(" ").filter { it.isNotBlank() }
            return if (words.size >= 2) {
                val isLab = words.last().equals("Lab", ignoreCase = true)
                val initials = words.dropLast(if (isLab) 1 else 0).joinToString("") { it.first().uppercase() }
                if (isLab) "$initials Lab" else initials
            } else {
                beforeParen.take(10) + "…"
            }
        }

        fun formatSlotRange(slot: String, weight: Int): String {
            val s = slot.trim()
            if ("-" in s || "–" in s) return s
            val parts = s.split(":")
            val h = parts.getOrNull(0)?.toIntOrNull() ?: return s
            val m = parts.getOrNull(1)?.toIntOrNull() ?: return s
            val endTotal = h * 60 + m + (weight * 60)
            return String.format(Locale.US, "%02d:%02d–%02d:%02d", h, m, (endTotal / 60) % 24, endTotal % 60)
        }

        val statusLogs = remember(logs, activeFilter, activeIds) {
            logs.filter { it.subjectId in activeIds }
                .filter { log ->
                    val isSwap = log.status == AttendanceStatus.SUBSTITUTE ||
                        log.note.startsWith("Swapped") ||
                        log.note.startsWith("Sub for")
                    when (activeFilter) {
                        "ATTENDED" -> log.status.countsAsPresent
                        "MISSED" -> log.status == AttendanceStatus.ABSENT
                        "DUTY_LEAVE" -> log.status == AttendanceStatus.DUTY_LEAVE
                        "SWAPPED" -> isSwap
                        else -> log.status.countsInTotal || isSwap
                    }
                }
                .sortedWith(compareByDescending<AttendanceLog> { it.dateEpochDay }.thenByDescending { it.timeSlot })
        }

        val perSubjectCounts = remember(statusLogs, subjectMap) {
            statusLogs.groupBy { it.subjectId }
                .mapNotNull { (subId, subLogs) ->
                    val sub = subjectMap[subId] ?: return@mapNotNull null
                    Triple(subId, shortSubName(sub.name), subLogs.sumOf { it.weight })
                }
                .sortedByDescending { it.third }
        }

        val visibleLogs = remember(statusLogs, selectedSubjectId) {
            if (selectedSubjectId == null) statusLogs
            else statusLogs.filter { it.subjectId == selectedSubjectId }
        }

        val groupedByDate = remember(visibleLogs) {
            visibleLogs.groupBy { it.dateEpochDay }.toList()
        }

        val dateFmt = remember { DateTimeFormatter.ofPattern("EEE, dd MMM", Locale.ENGLISH) }

        androidx.compose.ui.window.Dialog(
            onDismissRequest = { historyFilter = null },
            properties = androidx.compose.ui.window.DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false
            )
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = AppThemeColors.bgPrimary
            ) {
                val totalHrs = visibleLogs.sumOf { it.weight }
                val totalSessions = visibleLogs.size
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // 1. Clean Minimal Top Bar (No filler subtitle)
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
                                onClick = { historyFilter = null },
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF141924))
                            ) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Close",
                                    tint = AppThemeColors.textPrimary,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                            Text(
                                when (activeFilter) {
                                    "ATTENDED" -> "Attended"
                                    "MISSED" -> "Missed"
                                    "DUTY_LEAVE" -> "Events"
                                    "SWAPPED" -> "Swapped"
                                    else -> "All Classes"
                                },
                                color = AppThemeColors.textPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 20.sp
                            )
                        }
                        Surface(
                            shape = CircleShape,
                            color = Color(0xFF151B27),
                            border = androidx.compose.foundation.BorderStroke(0.8.dp, AppThemeColors.borderHairline)
                        ) {
                            Text(
                                "$totalHrs ${if (totalHrs == 1) "class" else "classes"}",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AccentLavender,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }

                    // 2. Unified Segmented Pill Control for Primary Status
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = AppThemeColors.surfaceCard,
                        border = androidx.compose.foundation.BorderStroke(0.6.dp, AppThemeColors.textPrimary.copy(alpha = 0.07f))
                    ) {
                        LazyRow(
                            modifier = Modifier.padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            items(
                                listOf(
                                    "ATTENDED" to "Attended",
                                    "MISSED" to "Missed",
                                    "DUTY_LEAVE" to "Events",
                                    "SWAPPED" to "Swapped",
                                    "ALL" to "All"
                                )
                            ) { (key, lbl) ->
                                val selected = activeFilter == key
                                Surface(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { historyFilter = key },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (selected) Color(0xFF232C40) else Color.Transparent
                                ) {
                                    Text(
                                        lbl,
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) AppThemeColors.textPrimary else AppThemeColors.textMuted,
                                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp)
                                    )
                                }
                            }
                        }
                    }

                    // 3. Lightweight Borderless Subject Filter Pills
                    if (perSubjectCounts.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item {
                                val allSel = selectedSubjectId == null
                                Surface(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable { selectedSubjectId = null },
                                    shape = CircleShape,
                                    color = if (allSel) AccentLavender.copy(alpha = 0.20f) else AppThemeColors.surfaceCard
                                ) {
                                    Text(
                                        "All  ${statusLogs.sumOf { it.weight }}",
                                        fontSize = 11.5.sp,
                                        fontWeight = if (allSel) FontWeight.Bold else FontWeight.Medium,
                                        color = if (allSel) AccentLavender else AppThemeColors.textSecondary,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }
                            items(perSubjectCounts, key = { "cnt_${it.first}" }) { (subId, shortLbl, cnt) ->
                                val isSel = selectedSubjectId == subId
                                Surface(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable {
                                            selectedSubjectId = if (selectedSubjectId == subId) null else subId
                                        },
                                    shape = CircleShape,
                                    color = if (isSel) AccentLavender.copy(alpha = 0.20f) else AppThemeColors.surfaceCard
                                ) {
                                    Text(
                                        "$shortLbl  $cnt",
                                        fontSize = 11.5.sp,
                                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSel) AccentLavender else AppThemeColors.textSecondary,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }

                    // 4. Unified Day-Grouped Timeline Cards
                    if (groupedByDate.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                when (activeFilter) {
                                    "ATTENDED" -> "No attended classes found."
                                    "MISSED" -> "Zero missed classes — clean record!"
                                    "SWAPPED" -> "No lecture swaps recorded."
                                    else -> "No classes found."
                                },
                                color = AppThemeColors.textSecondary,
                                fontSize = 13.sp
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentPadding = PaddingValues(bottom = 72.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            items(groupedByDate, key = { it.first }) { (epochDay, dayLogs) ->
                                val dateHeader = LocalDate.ofEpochDay(epochDay).format(dateFmt)
                                val dayHours = dayLogs.sumOf { it.weight }
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 4.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            dateHeader.uppercase(Locale.ENGLISH),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 0.6.sp,
                                            color = AppThemeColors.textMuted
                                        )
                                        Text(
                                            "$dayHours ${if (dayHours == 1) "class" else "classes"}",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = AppThemeColors.textMuted
                                        )
                                    }

                                    // Single sleek container holding all sessions for this day
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(18.dp),
                                        color = AppThemeColors.surfaceCard,
                                        border = androidx.compose.foundation.BorderStroke(0.6.dp, AppThemeColors.textPrimary.copy(alpha = 0.07f))
                                    ) {
                                        Column {
                                            dayLogs.forEachIndexed { idx, log ->
                                                val sub = subjectMap[log.subjectId]
                                                val isSwapped = log.status == AttendanceStatus.SUBSTITUTE ||
                                                    log.note.startsWith("Swapped") ||
                                                    log.note.startsWith("Sub for")
                                                val isEvent = log.status == AttendanceStatus.DUTY_LEAVE
                                                val isPresent = log.status.countsAsPresent
                                                val swapPurple = Color(0xFFA855F7)
                                                val eventCyan = Color(0xFF38BDF8)
                                                val accentCol = when {
                                                    isSwapped -> swapPurple
                                                    isEvent -> eventCyan
                                                    isPresent -> SafeGreen
                                                    else -> DangerRed
                                                }
                                                val badgeLabel = when {
                                                    log.status == AttendanceStatus.SUBSTITUTE -> "Swapped In"
                                                    log.note.startsWith("Swapped with") -> "Swapped Out"
                                                    isEvent -> "Event"
                                                    log.status == AttendanceStatus.LATE -> "Late"
                                                    isPresent -> "Present"
                                                    else -> "Missed"
                                                }
                                                val isLabEntry = sub?.type == SubjectType.PRACTICAL || sub?.name?.contains("Lab", ignoreCase = true) == true
                                                val slotRange = formatSlotRange(log.timeSlot, if (isLabEntry) 2 else log.weight)
                                                val logDow = LocalDate.ofEpochDay(log.dateEpochDay).dayOfWeek.value
                                                val logBase = log.timeSlot.removePrefix("Swap (").removeSuffix(")").substringBefore(" -").trim()
                                                val subSlotsForLog = allSlots.filter { it.subjectId == log.subjectId }
                                                val matchesTimetable = subSlotsForLog.any { it.dayOfWeek == logDow && it.startTime.substringBefore(" -").trim() == logBase }
                                                val isExtraEntry = !isSwapped && (
                                                    log.note.contains("Extra", ignoreCase = true) ||
                                                    log.note.contains("Makeup", ignoreCase = true) ||
                                                    log.note.contains("Workshop", ignoreCase = true) ||
                                                    log.note.contains("Guest", ignoreCase = true) ||
                                                    log.note.contains("Remedial", ignoreCase = true) ||
                                                    (subSlotsForLog.isNotEmpty() && log.timeSlot != "Manual" && !matchesTimetable)
                                                )

                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable {
                                                            historyFilter = null
                                                            onSubjectClick(log.subjectId)
                                                        }
                                                        .padding(horizontal = 14.dp, vertical = 11.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                                ) {
                                                    // Slim vertical status bar
                                                    Box(
                                                        modifier = Modifier
                                                            .width(3.dp)
                                                            .height(32.dp)
                                                            .clip(CircleShape)
                                                            .background(accentCol)
                                                    )

                                                    Column(
                                                        modifier = Modifier.weight(1f),
                                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                                    ) {
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                        ) {
                                                            Text(
                                                                sub?.name ?: "Subject",
                                                                fontSize = 14.sp,
                                                                fontWeight = FontWeight.SemiBold,
                                                                color = AppThemeColors.textPrimary,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                            if (isLabEntry) {
                                                                Text(
                                                                    "• 2h Lab",
                                                                    fontSize = 11.sp,
                                                                    fontWeight = FontWeight.Medium,
                                                                    color = AccentLavender
                                                                )
                                                            } else if (isExtraEntry) {
                                                                Text(
                                                                    "• Extra",
                                                                    fontSize = 11.sp,
                                                                    fontWeight = FontWeight.Medium,
                                                                    color = eventCyan
                                                                )
                                                            }
                                                        }

                                                        val cleanNote = log.note.takeIf { it.isNotBlank() && !it.startsWith("Holiday") }
                                                        Text(
                                                            if (cleanNote != null) "$slotRange  •  $cleanNote" else slotRange,
                                                            fontSize = 11.5.sp,
                                                            color = if (isSwapped) Color(0xFFD8B4FE) else AppThemeColors.textMuted,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }

                                                    Text(
                                                        badgeLabel,
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (isSwapped) Color(0xFFD8B4FE) else accentCol,
                                                        modifier = Modifier
                                                            .clip(CircleShape)
                                                            .background(accentCol.copy(alpha = 0.14f))
                                                            .padding(horizontal = 10.dp, vertical = 4.dp)
                                                    )
                                                }

                                                if (idx < dayLogs.lastIndex) {
                                                    HorizontalDivider(
                                                        modifier = Modifier.padding(start = 29.dp),
                                                        thickness = 0.5.dp,
                                                        color = AppThemeColors.textPrimary.copy(alpha = 0.06f)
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
        }
    }

    // MU NEP 2020 Marks Dialog (All Subjects + Auto-Max-Marks + Emerald Indicator)
    if (showAddScore) {
        val loggedSubjectIds = remember(scores) { scores.map { it.subjectId }.toSet() }
        var selectedSub by remember(subjects) {
            mutableStateOf(subjects.firstOrNull { it.id in loggedSubjectIds } ?: subjects.firstOrNull())
        }
        var subMenuExpanded by remember { mutableStateOf(false) }
        var examType by remember { mutableStateOf("IA-1") }
        var maxMarksText by remember { mutableStateOf("20") }

        val existingScore = remember(selectedSub, examType, scores) {
            scores.find {
                it.subjectId == selectedSub?.id &&
                    (it.examName.equals(examType, ignoreCase = true) ||
                        (examType == "IA-1" && it.examName.equals("IAT-1", ignoreCase = true)) ||
                        (examType == "IA-2" && it.examName.equals("IAT-2", ignoreCase = true)) ||
                        (examType == "ESE" && it.examName.equals("End-Sem", ignoreCase = true)))
            }
        }
        var obtainedText by remember(selectedSub, examType, existingScore) {
            mutableStateOf(
                existingScore?.marksObtained?.let {
                    if (it % 1f == 0f) it.toInt().toString() else it.toString()
                } ?: ""
            )
        }

        LaunchedEffect(existingScore) {
            if (existingScore != null) {
                maxMarksText = if (existingScore.maxMarks % 1f == 0f) existingScore.maxMarks.toInt().toString() else existingScore.maxMarks.toString()
            }
        }

        val muAssessments = listOf(
            "IA-1" to "20",
            "IA-2" to "20",
            "ESE" to "80",
            "Term Work" to "25",
            "Oral / Practical" to "25"
        )

        var isEditUnlocked by remember(selectedSub, examType, existingScore) {
            mutableStateOf(existingScore == null)
        }
        val parsedObt = obtainedText.toFloatOrNull()
        val parsedMax = maxMarksText.toFloatOrNull()
        val exceedsMax = parsedObt != null && parsedMax != null && parsedMax > 0f && parsedObt > parsedMax
        val isNegative = parsedObt != null && parsedObt < 0f
        val isScoreValid = selectedSub != null &&
            parsedObt != null &&
            parsedMax != null &&
            parsedMax > 0f &&
            !exceedsMax &&
            !isNegative

        AlertDialog(
            onDismissRequest = { showAddScore = false },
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
                    Text(
                        "MU NEP 2020 Assessment Marks",
                        color = AppThemeColors.textPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    )
                    Text(
                        "Theory & Practical • Auto-updates existing score",
                        color = AppThemeColors.textSecondary,
                        fontSize = 11.sp
                    )
                }
            },
            text = {
                if (subjects.isEmpty()) {
                    Text(
                        "No subjects found. Add subjects in the Subjects tab first.",
                        color = Color(0xFFF59E0B),
                        fontSize = 13.sp
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        // Subject Dropdown with Emerald Indicator for Logged Subjects
                        val isSelectedLogged = selectedSub?.id in loggedSubjectIds
                        Box(Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = { subMenuExpanded = true },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    if (isSelectedLogged) Color(0xFF10B981).copy(alpha = 0.65f) else AppThemeColors.textPrimary.copy(alpha = 0.2f)
                                ),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = if (isSelectedLogged) Color(0xFF10B981).copy(alpha = 0.12f) else Color.Transparent
                                )
                            ) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (isSelectedLogged) {
                                            Text("✓", color = Color(0xFF34D399), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                        }
                                        Text(
                                            selectedSub?.name ?: "Select Subject",
                                            color = if (isSelectedLogged) Color(0xFFECFDF5) else AppThemeColors.textPrimary,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1
                                        )
                                    }
                                    Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = AppThemeColors.textPrimary)
                                }
                            }

                            DropdownMenu(
                                expanded = subMenuExpanded,
                                onDismissRequest = { subMenuExpanded = false },
                                modifier = Modifier.background(AppThemeColors.surfaceCard)
                            ) {
                                subjects.forEach { s ->
                                    val hasMarks = s.id in loggedSubjectIds
                                    DropdownMenuItem(
                                        text = {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    s.name,
                                                    color = if (hasMarks) Color(0xFF34D399) else AppThemeColors.textPrimary,
                                                    fontWeight = if (hasMarks) FontWeight.Bold else FontWeight.Normal,
                                                    fontSize = 13.sp
                                                )
                                                if (hasMarks) {
                                                    Text(
                                                        "✓ Entered",
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = Color(0xFF10B981),
                                                        modifier = Modifier
                                                            .padding(start = 8.dp)
                                                            .clip(RoundedCornerShape(6.dp))
                                                            .background(Color(0xFF10B981).copy(alpha = 0.16f))
                                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        },
                                        onClick = {
                                            selectedSub = s
                                            subMenuExpanded = false
                                        }
                                    )
                                }
                            }
                        }

                        // MU NEP 2020 Assessment Component Chips (2 neat rows)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                muAssessments.take(3).forEach { (term, defaultMax) ->
                                    FilterChip(
                                        selected = examType == term,
                                        onClick = {
                                            examType = term
                                            maxMarksText = defaultMax
                                        },
                                        label = { Text(term, fontSize = 12.sp) }
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                muAssessments.drop(3).forEach { (term, defaultMax) ->
                                    FilterChip(
                                        selected = examType == term,
                                        onClick = {
                                            examType = term
                                            maxMarksText = defaultMax
                                        },
                                        label = { Text(term, fontSize = 12.sp) }
                                    )
                                }
                            }
                        }

                        if (existingScore != null) {
                            val obtStr = if (existingScore.marksObtained % 1f == 0f) existingScore.marksObtained.toInt().toString() else existingScore.marksObtained.toString()
                            val maxStr = if (existingScore.maxMarks % 1f == 0f) existingScore.maxMarks.toInt().toString() else existingScore.maxMarks.toString()
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .border(
                                        0.75.dp,
                                        if (isEditUnlocked) Color(0xFF34D399).copy(alpha = 0.45f) else Color(0xFFF59E0B).copy(alpha = 0.45f),
                                        RoundedCornerShape(12.dp)
                                    )
                                    .clickable {
                                        if (isEditUnlocked) {
                                            isEditUnlocked = false
                                        } else {
                                            var cur: android.content.Context? = context
                                            var hostActivity: androidx.fragment.app.FragmentActivity? = null
                                            while (cur is android.content.ContextWrapper) {
                                                if (cur is androidx.fragment.app.FragmentActivity) {
                                                    hostActivity = cur
                                                    break
                                                }
                                                cur = cur.baseContext
                                            }
                                            if (hostActivity == null) {
                                                isEditUnlocked = true
                                            } else {
                                                try {
                                                    val authenticators = androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG or
                                                        androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK or
                                                        androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
                                                    val bm = androidx.biometric.BiometricManager.from(hostActivity)
                                                    if (bm.canAuthenticate(authenticators) != androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS) {
                                                        isEditUnlocked = true
                                                    } else {
                                                        val executor = androidx.core.content.ContextCompat.getMainExecutor(hostActivity)
                                                        val prompt = androidx.biometric.BiometricPrompt(
                                                            hostActivity,
                                                            executor,
                                                            object : androidx.biometric.BiometricPrompt.AuthenticationCallback() {
                                                                override fun onAuthenticationSucceeded(result: androidx.biometric.BiometricPrompt.AuthenticationResult) {
                                                                    super.onAuthenticationSucceeded(result)
                                                                    isEditUnlocked = true
                                                                }
                                                                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                                                                    super.onAuthenticationError(errorCode, errString)
                                                                    if (errorCode != androidx.biometric.BiometricPrompt.ERROR_USER_CANCELED &&
                                                                        errorCode != androidx.biometric.BiometricPrompt.ERROR_NEGATIVE_BUTTON &&
                                                                        errorCode != androidx.biometric.BiometricPrompt.ERROR_CANCELED) {
                                                                        Toast.makeText(context, errString, Toast.LENGTH_SHORT).show()
                                                                    }
                                                                }
                                                            }
                                                        )
                                                        val info = androidx.biometric.BiometricPrompt.PromptInfo.Builder()
                                                            .setTitle("Assessment Marks Locked")
                                                            .setSubtitle("Verify fingerprint or PIN to edit saved marks")
                                                            .setAllowedAuthenticators(authenticators)
                                                            .build()
                                                        prompt.authenticate(info)
                                                    }
                                                } catch (_: Exception) {
                                                    isEditUnlocked = true
                                                }
                                            }
                                        }
                                    },
                                shape = RoundedCornerShape(12.dp),
                                color = if (isEditUnlocked) Color(0xFF34D399).copy(alpha = 0.12f) else Color(0xFFF59E0B).copy(alpha = 0.12f)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        if (isEditUnlocked) "🔓 Unlocked ($obtStr / $maxStr)" else "🔒 Saved: $obtStr / $maxStr",
                                        fontSize = 11.5.sp,
                                        color = if (isEditUnlocked) Color(0xFF34D399) else Color(0xFFFBBF24),
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        if (isEditUnlocked) "Lock" else "Tap to Edit",
                                        fontSize = 11.sp,
                                        color = AppThemeColors.textPrimary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = obtainedText,
                                onValueChange = { if (isEditUnlocked) obtainedText = it },
                                enabled = isEditUnlocked,
                                isError = exceedsMax || isNegative,
                                label = { Text("Obtained") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = maxMarksText,
                                onValueChange = { if (isEditUnlocked) maxMarksText = it },
                                enabled = isEditUnlocked,
                                label = { Text("Max") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        if (exceedsMax) {
                            Text(
                                "Obtained marks cannot exceed Max marks (${maxMarksText.ifBlank { "0" }}).",
                                fontSize = 11.sp,
                                color = Color(0xFFF87171),
                                fontWeight = FontWeight.Medium
                            )
                        } else if (isNegative) {
                            Text(
                                "Obtained marks cannot be negative.",
                                fontSize = 11.sp,
                                color = Color(0xFFF87171),
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = isEditUnlocked && isScoreValid,
                    onClick = {
                        val sub = selectedSub ?: return@TextButton
                        val obt = parsedObt ?: return@TextButton
                        val max = parsedMax ?: return@TextButton
                        viewModel.addExamScore(sub.id, examType, obt, max) { msg ->
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                        showAddScore = false
                    }
                ) {
                    Text(
                        when {
                            existingScore != null && !isEditUnlocked -> "Locked"
                            existingScore != null -> "Update"
                            else -> "Save"
                        },
                        fontWeight = FontWeight.Bold,
                        color = if (isEditUnlocked && isScoreValid) Color(0xFFA5B4FC) else AppThemeColors.textMuted
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddScore = false }) {
                    Text("Cancel", color = AppThemeColors.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun ClickableStatCounterBox(
    icon: ImageVector,
    tint: Color,
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    Surface(
        onClick = { onClick?.invoke() },
        enabled = onClick != null,
        modifier = modifier.border(1.dp, CardBorder, RoundedCornerShape(18.dp)),
        shape = RoundedCornerShape(18.dp),
        color = CardDark
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(tint.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
            }
            Text(
                value,
                fontSize = 22.sp,
                fontWeight = FontWeight.ExtraBold,
                color = AppThemeColors.textPrimary
            )
            Text(
                label,
                fontSize = 12.sp,
                color = AppThemeColors.textSecondary
            )
        }
    }
}
