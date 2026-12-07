package com.foss.attendease.ui

import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.foss.attendease.data.Subject
import com.foss.attendease.data.SubjectType
import java.util.Locale

private val OledBg @Composable get() = AppThemeColors.bgPrimary
private val SurfaceCard @Composable get() = AppThemeColors.surfaceCard
private val HairlineBorder @Composable get() = AppThemeColors.borderHairline
private val IndigoAccent = Color(0xFF6366F1)
private val EmeraldSafe = Color(0xFF10B981)
private val AmberWarn = Color(0xFFF59E0B)
private val CoralRisk = Color(0xFFEF4444)

@Composable
fun SubjectsScreen(
    viewModel: AcademicViewModel,
    modifier: Modifier = Modifier,
    onOpenSubject: (Int) -> Unit = {}
) {
    val context = LocalContext.current
    val analytics by viewModel.subjectAnalytics.collectAsState()
    val structureLocked by viewModel.structureLocked.collectAsState()
    val haptic = LocalHapticFeedback.current

    fun runWithStructureAuth(reason: String, action: () -> Unit) {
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
                    .setTitle("Subjects & Timetable Locked")
                    .setSubtitle(reason)
                    .setAllowedAuthenticators(authFlags)
                    .build()
            )
        } else {
            viewModel.allowOneTimeStructureEdit()
            action()
        }
    }

    var filterTab by remember { mutableIntStateOf(0) }
    var showAddDialog by remember { mutableStateOf(false) }
    var editingSubject by remember { mutableStateOf<Subject?>(null) }
    var subjectToDelete by remember { mutableStateOf<Subject?>(null) }

    val filtered = remember(analytics, filterTab) {
        when (filterTab) {
            1 -> analytics.filter { it.subject.type == SubjectType.THEORY }
            2 -> analytics.filter { it.subject.type == SubjectType.PRACTICAL }
            3 -> analytics.filter { it.isBelowTarget || it.isBorderline }
            else -> analytics
        }
    }

    val totalCredits = analytics.sumOf { it.subject.credits }
    val theoryCount = analytics.count { it.subject.type == SubjectType.THEORY }
    val labCount = analytics.count { it.subject.type == SubjectType.PRACTICAL }

    Scaffold(
        modifier = modifier,
        containerColor = OledBg,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            FloatingActionButton(
                modifier = Modifier.navigationBarsPadding().padding(bottom = 84.dp),
                onClick = { showAddDialog = true },
                containerColor = IndigoAccent,
                contentColor = Color.White,
                shape = CircleShape
            ) { Icon(Icons.Default.Add, "Add Subject") }
        }
    ) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad).background(OledBg),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 160.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Subjects", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = AppThemeColors.textPrimary, letterSpacing = (-0.5).sp)
                    Text("$totalCredits Total Credits • $theoryCount Theory, $labCount Labs", fontSize = 13.sp, color = AppThemeColors.textSecondary)
                }
            }

            item {
                val atRiskCount = analytics.count { it.isBelowTarget || it.isBorderline }
                val tabs = listOf("All (${analytics.size})", "Theory ($theoryCount)", "Labs ($labCount)", "At Risk ($atRiskCount)")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(tabs.size) { idx ->
                        val selected = filterTab == idx
                        Surface(
                            modifier = Modifier.clip(CircleShape).clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                filterTab = idx
                            },
                            color = if (selected) IndigoAccent else SurfaceCard,
                            shape = CircleShape
                        ) {
                            Text(
                                tabs[idx],
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) AppThemeColors.textPrimary else AppThemeColors.textSecondary
                            )
                        }
                    }
                }
            }

            if (filtered.isEmpty()) {
                item {
                    Surface(Modifier.fillMaxWidth().border(0.5.dp, HairlineBorder, RoundedCornerShape(22.dp)), shape = RoundedCornerShape(22.dp), color = SurfaceCard) {
                        Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Outlined.School, null, tint = Color(0xFFA5B4FC), modifier = Modifier.size(36.dp))
                            Text(if (analytics.isEmpty()) "No subjects added yet" else "No subjects match this filter", fontWeight = FontWeight.Bold, color = AppThemeColors.textPrimary)
                            Text("Tap + below to add a subject or load the MU Sem 6 preset from Stats.", fontSize = 13.sp, color = AppThemeColors.textSecondary)
                        }
                    }
                }
            } else {
                items(filtered, key = { it.subject.id }) { item ->
                    val statusCol = when {
                        item.isBelowTarget -> CoralRisk
                        item.isBorderline -> AmberWarn
                        else -> EmeraldSafe
                    }
                    val animPct by animateFloatAsState(targetValue = item.percentage.coerceIn(0f, 100f), animationSpec = tween(550), label = "ring")

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .border(0.5.dp, HairlineBorder, RoundedCornerShape(22.dp))
                            .clickable { onOpenSubject(item.subject.id) },
                        shape = RoundedCornerShape(22.dp),
                        color = SurfaceCard
                    ) {
                        Row(
                            Modifier.padding(16.dp).fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(54.dp)) {
                                Canvas(Modifier.fillMaxSize()) {
                                    drawArc(statusCol.copy(alpha = 0.18f), -90f, 360f, false, style = Stroke(5.dp.toPx(), cap = StrokeCap.Round))
                                    drawArc(statusCol, -90f, (animPct / 100f) * 360f, false, style = Stroke(5.dp.toPx(), cap = StrokeCap.Round))
                                }
                                Text(
                                    "${String.format(Locale.US, "%.0f", animPct)}%",
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = AppThemeColors.textPrimary
                                )
                            }

                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(item.subject.name, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = AppThemeColors.textPrimary, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    if (item.subject.code.isNotBlank()) {
                                        Text(item.subject.code, fontSize = 11.sp, color = Color(0xFFA5B4FC), fontWeight = FontWeight.SemiBold)
                                        Text("•", fontSize = 11.sp, color = AppThemeColors.textSecondary)
                                    }
                                    Text("${if (item.subject.type == SubjectType.PRACTICAL) "Lab" else "Theory"} • ${item.subject.credits} Cr", fontSize = 12.sp, color = AppThemeColors.textSecondary)
                                }
                                Text(
                                    "${item.attended}/${item.totalConducted} classes • ${item.recoveryDateText ?: item.advisoryText}",
                                    fontSize = 12.sp,
                                    color = statusCol,
                                    maxLines = 1
                                )
                            }

                            IconButton(onClick = { runWithStructureAuth("Verify fingerprint or PIN to edit subject") { editingSubject = item.subject } }, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Outlined.Edit, "Edit Subject", tint = AppThemeColors.textSecondary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        SubjectEditorDialog(
            title = "New Subject",
            initial = null,
            onDismiss = { showAddDialog = false },
            onSave = { name, code, type, target, credits ->
                Toast.makeText(context, "✓ Subject added", Toast.LENGTH_SHORT).show(); viewModel.addSubject(name, code, type, target, credits)
                showAddDialog = false
            }
        )
    }

    editingSubject?.let { sub ->
        SubjectEditorDialog(
            title = "Edit Subject",
            initial = sub,
            onDismiss = { editingSubject = null },
            onRequestDelete = {
                editingSubject = null
                subjectToDelete = sub
            },
            onSave = { name, code, type, target, credits ->
                Toast.makeText(context, "✓ Subject updated", Toast.LENGTH_SHORT).show(); viewModel.updateSubject(sub.copy(name = name, code = code, type = type, targetPercentage = target, credits = credits))
                editingSubject = null
            }
        )
    }

    // CONSEQUENCE-AWARE SUBJECT DELETE CONFIRMATION DIALOG
    subjectToDelete?.let { sub ->
        val subStat = analytics.find { it.subject.id == sub.id }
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
            onDismissRequest = { subjectToDelete = null },
            icon = { Icon(Icons.Outlined.WarningAmber, null, tint = CoralRisk, modifier = Modifier.size(28.dp)) },
            title = { Text("Delete ${sub.name}?", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("This will permanently remove ${sub.name}${if (sub.code.isNotBlank()) " (${sub.code})" else ""} along with its timetable slots and ${subStat?.totalConducted ?: 0} logged class(s).")
                    Text("This action cannot be undone unless you have a JSON backup.", fontSize = 12.sp, color = AppThemeColors.textSecondary)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    runWithStructureAuth("Verify fingerprint or PIN to delete ${sub.name}") {
                        viewModel.deleteSubject(sub)
                        subjectToDelete = null
                    }
                }) { Text("Delete Permanently", color = CoralRisk, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { subjectToDelete = null }) { Text("Keep Subject") }
            }
        )
    }
}

@Composable
private fun SubjectEditorDialog(
    title: String,
    initial: Subject?,
    onDismiss: () -> Unit,
    onRequestDelete: (() -> Unit)? = null,
    onSave: (String, String, SubjectType, Int, Int) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var code by remember { mutableStateOf(initial?.code ?: "") }
    var type by remember { mutableStateOf(initial?.type ?: SubjectType.THEORY) }
    var target by remember { mutableIntStateOf(initial?.targetPercentage ?: 75) }
    var credits by remember { mutableIntStateOf(initial?.credits ?: 3) }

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
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Subject Name") }, singleLine = true)
                OutlinedTextField(value = code, onValueChange = { code = it }, label = { Text("Course Code (e.g. 2156111)") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SubjectType.entries.forEach { t ->
                        FilterChip(
                            selected = type == t,
                            onClick = { type = t; if (initial == null) credits = if (t == SubjectType.PRACTICAL) 1 else 3 },
                            label = { Text(if (t == SubjectType.THEORY) "Theory" else "Practical/Lab") }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1, 2, 3, 4).forEach { c -> FilterChip(selected = credits == c, onClick = { credits = c }, label = { Text("$c Cr") }) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(75, 80, 85, 90).forEach { tgt -> FilterChip(selected = target == tgt, onClick = { target = tgt }, label = { Text("$tgt%") }) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name.trim(), code.trim(), type, target, credits) }, enabled = name.isNotBlank()) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (onRequestDelete != null) TextButton(onClick = onRequestDelete) { Text("Delete", color = CoralRisk) }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}
