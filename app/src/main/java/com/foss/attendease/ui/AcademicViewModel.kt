package com.foss.attendease.ui

import android.app.Application
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.foss.attendease.data.*
import com.foss.attendease.utils.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate

class AcademicViewModel(application: Application) : AndroidViewModel(application) {

    // --- Attendance Lock State (0=Off, 1=Past Days, 2=Older than 7d, 3=Freeze All) ---
    private val lockPrefs by lazy {
        getApplication<android.app.Application>().getSharedPreferences("attendease_security", android.content.Context.MODE_PRIVATE)
    }
    private val _lockMode = kotlinx.coroutines.flow.MutableStateFlow(0)
    val lockMode: kotlinx.coroutines.flow.StateFlow<Int> = _lockMode

    private val _tempUnlockUntilMs = kotlinx.coroutines.flow.MutableStateFlow(0L)
    val tempUnlockUntilMs: kotlinx.coroutines.flow.StateFlow<Long> = _tempUnlockUntilMs

    private val _lockFeedback = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    val lockFeedback: kotlinx.coroutines.flow.StateFlow<String?> = _lockFeedback

    init {
        _lockMode.value = lockPrefs.getInt("attendance_lock_mode", 0)
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val all = dao.getAllLogsOnce()
            val subMap = dao.getAllSubjectsOnce().associate { it.id to it.name }
            val activeNonSubs = all.filter {
                it.status != AttendanceStatus.CANCELLED && it.status != AttendanceStatus.SUBSTITUTE
            }
            all.filter { it.status == AttendanceStatus.SUBSTITUTE }.forEach { subLog ->
                val subBase = subLog.timeSlot.removePrefix("Swap (").removeSuffix(")").substringBefore(" -").trim()
                val collides = activeNonSubs.any { orig ->
                    val origBase = orig.timeSlot.substringBefore(" -").trim()
                    val origName = subMap[orig.subjectId]
                    orig.dateEpochDay == subLog.dateEpochDay &&
                        origBase == subBase &&
                        (origName == null || subLog.note == "Sub for $origName" || subLog.note == "Swapped from $origName")
                }
                if (collides) dao.deleteLog(subLog)
            }
        }
    }

    fun setAttendanceLockMode(mode: Int) {
        _lockMode.value = mode
        lockPrefs.edit().putInt("attendance_lock_mode", mode).apply()
        if (mode == 0) _tempUnlockUntilMs.value = 0L
    }

    fun grantTemporaryUnlock(minutes: Int = 10) {
        _tempUnlockUntilMs.value = System.currentTimeMillis() + minutes * 60_000L
    }

    fun revokeTemporaryUnlock() {
        _tempUnlockUntilMs.value = 0L
    }

    fun clearLockFeedback() {
        _lockFeedback.value = null
    }

    fun setSemesterEndDate(date: LocalDate) {
        val epoch = date.toEpochDay()
        prefs.edit().putLong("semester_end_epoch_day", epoch).apply()
        _semesterEndEpochDay.value = epoch
    }

    fun applyPortalBaseline(subjectId: Int, attendedHours: Int, conductedHours: Int, onDone: (String) -> Unit = {}) = viewModelScope.launch {
        val cleanCond = conductedHours.coerceAtLeast(0)
        val cleanAtt = attendedHours.coerceIn(0, cleanCond)
        val missed = (cleanCond - cleanAtt).coerceAtLeast(0)

        // Remove any prior Portal Baseline logs for this subject so recalibrating is idempotent
        dao.getAllLogsOnce()
            .filter { it.subjectId == subjectId && it.note == "Portal Baseline" }
            .forEach { dao.deleteLog(it) }

        val baselineEpoch = LocalDate.now().minusDays(1).toEpochDay()
        if (cleanAtt > 0) {
            dao.insertLog(
                AttendanceLog(
                    subjectId = subjectId,
                    dateEpochDay = baselineEpoch,
                    timeSlot = "Baseline",
                    status = AttendanceStatus.PRESENT,
                    weight = cleanAtt,
                    note = "Portal Baseline"
                )
            )
        }
        if (missed > 0) {
            dao.insertLog(
                AttendanceLog(
                    subjectId = subjectId,
                    dateEpochDay = baselineEpoch,
                    timeSlot = "Baseline",
                    status = AttendanceStatus.ABSENT,
                    weight = missed,
                    note = "Portal Baseline"
                )
            )
        }
        triggerAutoLocalBackup()
        onDone("Baseline calibrated: $cleanAtt / $cleanCond sessions")
    }

    private val oneTimeVerifiedCredits = java.util.concurrent.atomic.AtomicInteger(0)

    fun allowOneTimeVerifiedEdit(credits: Int = 1) {
        oneTimeVerifiedCredits.set(credits)
    }

    fun isEpochLocked(epochDay: Long): Boolean {
        val mode = _lockMode.value
        if (mode == 0) return false
        if (System.currentTimeMillis() < _tempUnlockUntilMs.value) return false
        val todayEpoch = java.time.LocalDate.now().toEpochDay()
        return when (mode) {
            1 -> epochDay < todayEpoch
            2 -> epochDay < (todayEpoch - 7L)
            3 -> true
            else -> false
        }
    }

    fun isDateLocked(date: java.time.LocalDate): Boolean = isEpochLocked(date.toEpochDay())

    private fun checkOrNotifyLocked(epochDay: Long): Boolean {
        if (oneTimeVerifiedCredits.getAndUpdate { if (it > 0) it - 1 else 0 } > 0) return false
        if (isEpochLocked(epochDay)) {
            val label = when (_lockMode.value) {
                1 -> "Past days are locked"
                2 -> "Records older than 7 days are locked"
                3 -> "Semester attendance is frozen"
                else -> "Attendance is locked"
            }
            _lockFeedback.value = "$label • Unlock in Settings"
            android.widget.Toast.makeText(
                getApplication(),
                "$label. Unlock in Settings to edit.",
                android.widget.Toast.LENGTH_SHORT
            ).show()
            return true
        }
        return false
    }

    private val dao = AppDatabase.getDatabase(application).academicDao()
    private val prefs = application.getSharedPreferences("attendease_prefs", Context.MODE_PRIVATE)

    private val _semesterEndEpochDay = MutableStateFlow(
        prefs.getLong("semester_end_epoch_day", LocalDate.now().plusMonths(4).toEpochDay())
    )
    val semesterEndEpochDay: StateFlow<Long> = _semesterEndEpochDay.asStateFlow()

    private val _selectedSemester = MutableStateFlow(prefs.getInt("selected_semester", 5))
    val selectedSemester: StateFlow<Int> = _selectedSemester.asStateFlow()

    fun setSemester(sem: Int) {
        _selectedSemester.value = sem
        prefs.edit().putInt("selected_semester", sem).apply()
    }

    val latePenaltyRatio = MutableStateFlow(prefs.getInt("late_penalty_ratio", 0))

    val allSubjects: StateFlow<List<Subject>> = dao.getAllSubjects()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val subjects: StateFlow<List<Subject>> = combine(allSubjects, selectedSemester) { list, sem ->
        list.filter { it.semester == sem }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val logs: StateFlow<List<AttendanceLog>> = combine(dao.getAllLogs(), subjects) { list, subs ->
        val ids = subs.map { it.id }.toSet()
        list.filter { it.subjectId in ids }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allScores: StateFlow<List<ExamScore>> = dao.getAllScores()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val scores: StateFlow<List<ExamScore>> = combine(allScores, subjects) { list, subs ->
        val ids = subs.map { it.id }.toSet()
        list.filter { it.subjectId in ids }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allSlots: StateFlow<List<TimetableSlot>> = combine(dao.getAllSlotsFlow(), subjects) { list, subs ->
        val ids = subs.map { it.id }.toSet()
        list.filter { it.subjectId in ids }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val rawChecklist: StateFlow<List<ChecklistItem>> = dao.getAllChecklist().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val checklist: StateFlow<List<ChecklistItem>> = combine(dao.getAllChecklist(), subjects) { list, subs ->
        val ids = subs.map { it.id }.toSet()
        list.filter { it.subjectId in ids }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val selectedDate = MutableStateFlow(LocalDate.now())
    val selectedDay = MutableStateFlow(LocalDate.now().dayOfWeek.value)

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val daySlots: StateFlow<List<TimetableSlot>> = combine(
        selectedDay.flatMapLatest { dao.getSlotsForDay(it) },
        subjects
    ) { list, subs ->
        val ids = subs.map { it.id }.toSet()
        list.filter { it.subjectId in ids }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val subjectAnalytics: StateFlow<List<SubjectAnalytics>> = combine(subjects, logs, allSlots, latePenaltyRatio) { s, l, sl, ratio ->
        s.map { AnalyticsEngine.computeSubjectAnalytics(it, l, sl, ratio) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val homeReport = combine(subjectAnalytics, logs) { an, lg ->
        AnalyticsEngine.computeHomeReport(an, lg)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeReport(100f, 0, 0, 0, 0, 0, "None"))

    val dayHeatMap = logs.map { AnalyticsEngine.getDayHeatMap(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap<Long, DayHeatStatus>())

        init {
        viewModelScope.launch {
            val practicalIds = dao.getAllSubjectsOnce()
                .filter { it.type == SubjectType.PRACTICAL }
                .map { it.id }
                .toSet()
            dao.getAllSlotsOnce()
                .filter { it.weight > 1 || it.subjectId in practicalIds }
                .forEach { if (it.weight != 1) dao.insertSlot(it.copy(weight = 1)) }
            dao.getAllLogsOnce()
                .filter { it.weight > 1 && it.note != "Portal Baseline" && !it.timeSlot.startsWith("Extra") }
                .forEach { dao.insertLog(it.copy(weight = 1)) }
        }
        viewModelScope.launch {
            runCatching {
                // Clean duplicate attendance logs for same (subjectId, dateEpochDay, baseStartTime)
                val allLogs = dao.getAllLogsOnce()
                allLogs.groupBy { Triple(it.subjectId, it.dateEpochDay, it.timeSlot.substringBefore(" -").trim()) }
                    .values.forEach { group ->
                        if (group.size > 1) {
                            // Keep the non-cancelled log if one exists, else the latest id
                            val keep = group.firstOrNull { it.status != AttendanceStatus.CANCELLED } ?: group.maxBy { it.id }
                            group.filter { it.id != keep.id }.forEach { dao.deleteLog(it) }
                        }
                    }
                // Clean duplicate exam scores with same (subjectId, examName)
                val allScores = dao.getAllScoresOnce()
                allScores.groupBy { it.subjectId to it.examName.trim().lowercase() }
                    .values.forEach { group ->
                        if (group.size > 1) {
                            val keep = group.maxBy { it.id }
                            group.filter { it.id != keep.id }.forEach { dao.deleteScore(it) }
                        }
                    }
            }
        }
        triggerAutoLocalBackup()
    }

    fun setLatePenaltyRatio(ratio: Int) {
        prefs.edit().putInt("late_penalty_ratio", ratio).apply()
        latePenaltyRatio.value = ratio
    }

    private var autoBackupJob: kotlinx.coroutines.Job? = null

    private fun triggerAutoLocalBackup() {
        autoBackupJob?.cancel()
        autoBackupJob = viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            kotlinx.coroutines.delay(2000L)
            runCatching {
                val subs = dao.getAllSubjectsOnce()
                if (subs.isNotEmpty()) {
                    val json = BackupManager.exportToJson(subs, dao.getAllSlotsOnce(), dao.getAllLogsOnce(), dao.getAllScoresOnce())
                    File(getApplication<Application>().filesDir, "auto_backup_latest.json").writeText(json)
                    com.foss.attendease.widget.AttendEaseWidgetProvider.triggerRefreshBroadcast(getApplication())
                }
            }
        }
    }

    fun restoreAutoLocalBackup(onComplete: (String) -> Unit) = viewModelScope.launch {
        try {
            val file = File(getApplication<Application>().filesDir, "auto_backup_latest.json")
            if (!file.exists()) {
                onComplete("No automated local snapshot found yet.")
                return@launch
            }
            BackupManager.importFromJson(file.readText(), dao)
            onComplete("Restored from automated local snapshot!")
        } catch (e: Exception) {
            onComplete("Auto-restore failed: ${e.message}")
        }
    }

    fun setDate(date: LocalDate) {
        selectedDate.value = date
        selectedDay.value = date.dayOfWeek.value
    }

    fun markWholeDay(slots: List<TimetableSlot>, existingLogs: List<AttendanceLog>, status: AttendanceStatus) = viewModelScope.launch {
        val epoch = selectedDate.value.toEpochDay()
        slots.forEach { sl ->
            val range = "${sl.startTime} - ${sl.endTime}"
            if (existingLogs.none { it.subjectId == sl.subjectId && it.timeSlot == range }) {
                dao.insertLog(AttendanceLog(subjectId = sl.subjectId, dateEpochDay = epoch, timeSlot = range, status = status, weight = sl.weight))
            }
        }
        triggerAutoLocalBackup()
    }

    fun swapClassSession(
        originalSubject: Subject,
        replacementSubject: Subject,
        timeSlot: String,
        weight: Int
    ) = viewModelScope.launch {
        val epoch = selectedDate.value.toEpochDay()
        val existing = dao.getAllLogsOnce().filter { it.dateEpochDay == epoch }
        if (existing.any { it.subjectId == originalSubject.id && it.timeSlot == timeSlot }) return@launch
        if (existing.any { it.subjectId == replacementSubject.id && it.timeSlot == "Swap ($timeSlot)" }) return@launch

        dao.insertLog(
            AttendanceLog(
                subjectId = originalSubject.id,
                dateEpochDay = epoch,
                timeSlot = timeSlot,
                status = AttendanceStatus.CANCELLED,
                weight = weight,
                note = "Swapped with ${replacementSubject.name}"
            )
        )
        dao.insertLog(
            AttendanceLog(
                subjectId = replacementSubject.id,
                dateEpochDay = epoch,
                timeSlot = "Swap ($timeSlot)",
                status = AttendanceStatus.SUBSTITUTE,
                weight = weight,
                note = "Swapped from ${originalSubject.name}"
            )
        )
        triggerAutoLocalBackup()
    }

    fun addSubject(name: String, code: String, type: SubjectType, target: Int, credits: Int = 3) {
        if (name.isNotBlank()) viewModelScope.launch {
            dao.insertSubject(Subject(name = name.trim(), semester = _selectedSemester.value, code = code.trim(), type = type, targetPercentage = target, credits = credits))
            triggerAutoLocalBackup()
        }
    }

    fun deleteSubject(subject: Subject) = viewModelScope.launch { dao.deleteSubject(subject) }

    fun addTimetableSlot(subjectId: Int, day: Int, start: String, end: String, room: String, weight: Int = 1) = viewModelScope.launch {
        dao.insertSlot(TimetableSlot(subjectId = subjectId, dayOfWeek = day, startTime = start, endTime = end, roomOrLab = room, weight = weight))
        DailyReminderWorker.scheduleTodaysLectureReminders(getApplication())
        triggerAutoLocalBackup()
    }

    fun deleteSlot(slot: TimetableSlot) = viewModelScope.launch {
        dao.deleteSlot(slot)
        DailyReminderWorker.scheduleTodaysLectureReminders(getApplication())
        triggerAutoLocalBackup()
    }

    fun logAttendance(subjectId: Int, timeSlot: String, status: AttendanceStatus, weight: Int = 1, note: String = "", date: LocalDate = selectedDate.value) = viewModelScope.launch {
        if (checkOrNotifyLocked(date.toEpochDay())) return@launch
        dao.insertLog(AttendanceLog(subjectId = subjectId, dateEpochDay = date.toEpochDay(), timeSlot = timeSlot, status = status, weight = weight, note = note))
        triggerAutoLocalBackup()
    }

    fun deleteLog(log: AttendanceLog) = viewModelScope.launch {
        if (checkOrNotifyLocked(log.dateEpochDay)) return@launch
        dao.deleteLog(log)
        if (log.note.startsWith("Swapped with ")) {
            val pairedSlot = "Swap (${log.timeSlot})"
            dao.getAllLogsOnce()
                .filter { it.dateEpochDay == log.dateEpochDay && it.timeSlot == pairedSlot }
                .forEach { dao.deleteLog(it) }
        } else if (log.note.startsWith("Swapped from ")) {
            val origSlot = log.timeSlot.removePrefix("Swap (").removeSuffix(")")
            dao.getAllLogsOnce()
                .filter { it.dateEpochDay == log.dateEpochDay && it.timeSlot == origSlot && it.status == AttendanceStatus.CANCELLED }
                .forEach { dao.deleteLog(it) }
        }
        triggerAutoLocalBackup()
    }

    fun addExamScore(subjectId: Int, examName: String, obtained: Float, max: Float, onDone: (String) -> Unit = {}) = viewModelScope.launch {
        if (max <= 0f || obtained < 0f || obtained > max) {
            onDone("Invalid marks: obtained cannot exceed max")
            return@launch
        }
        val cleanName = examName.trim()
        val existing = dao.getAllScoresOnce().filter {
            it.subjectId == subjectId && it.examName.equals(cleanName, ignoreCase = true)
        }
        val keepId = existing.firstOrNull()?.id ?: 0
        existing.drop(1).forEach { dao.deleteScore(it) }
        dao.insertScore(
            ExamScore(
                id = keepId,
                subjectId = subjectId,
                examName = cleanName,
                marksObtained = obtained,
                maxMarks = max
            )
        )
        triggerAutoLocalBackup()
    }

    fun logSlot(subjectId: Int, timeSlot: String, status: AttendanceStatus, weight: Int = 1, note: String = "") = viewModelScope.launch {
        if (checkOrNotifyLocked(selectedDate.value.toEpochDay())) return@launch
        val epoch = selectedDate.value.toEpochDay()
        val baseStart = timeSlot.substringBefore(" -").trim()
        val dupes = logs.value.filter {
            it.subjectId == subjectId && it.dateEpochDay == epoch &&
                (it.timeSlot == timeSlot || it.timeSlot.substringBefore(" -").trim() == baseStart)
        }
        if (status != AttendanceStatus.CANCELLED && status != AttendanceStatus.SUBSTITUTE) {
            val origSubName = subjects.value.find { it.id == subjectId }?.name
            val orphanSubs = logs.value.filter {
                it.dateEpochDay == epoch &&
                    it.status == AttendanceStatus.SUBSTITUTE &&
                    (it.timeSlot.substringBefore(" -").trim() == baseStart || it.timeSlot == "Swap ($timeSlot)") &&
                    (origSubName == null || it.note == "Sub for $origSubName" || it.note == "Swapped from $origSubName")
            }
            orphanSubs.forEach { dao.deleteLog(it) }
        }
        val keepId = dupes.firstOrNull()?.id ?: 0
        dupes.drop(1).forEach { dao.deleteLog(it) }
        dao.insertLog(
            AttendanceLog(
                id = keepId,
                subjectId = subjectId,
                dateEpochDay = epoch,
                timeSlot = baseStart,
                status = status,
                weight = weight,
                note = note
            )
        )
        triggerAutoLocalBackup()
    }

    fun updateSubject(subject: Subject) = viewModelScope.launch {
        dao.updateSubject(subject)
        triggerAutoLocalBackup()
    }

    fun updateAllTargets(newTarget: Int, onDone: (String) -> Unit = {}) = viewModelScope.launch {
        dao.getAllSubjectsOnce().forEach { sub ->
            dao.updateSubject(sub.copy(targetPercentage = newTarget))
        }
        triggerAutoLocalBackup()
        onDone("All subject targets updated to $newTarget%")
    }

    fun updateHolidayNote(date: LocalDate, customNote: String) = viewModelScope.launch {
        if (checkOrNotifyLocked(date.toEpochDay())) return@launch
        val epoch = date.toEpochDay()
        val existing = dao.getAllLogsOnce().filter {
            it.dateEpochDay == epoch && it.status == AttendanceStatus.CANCELLED && it.note.startsWith("Holiday")
        }
        val clean = customNote.trim()
        val formattedNote = if (clean.isNotEmpty()) "Holiday: $clean" else "Holiday"
        existing.forEach { log ->
            dao.insertLog(log.copy(note = formattedNote))
        }
        triggerAutoLocalBackup()
    }

    fun toggleDayHoliday(date: LocalDate, customNote: String = "") = viewModelScope.launch {
        if (checkOrNotifyLocked(date.toEpochDay())) return@launch
        val epoch = date.toEpochDay()
        val existing = dao.getAllLogsOnce().filter { it.dateEpochDay == epoch }
        val isHoliday = existing.isNotEmpty() && existing.all {
            it.status == AttendanceStatus.CANCELLED && it.note.startsWith("Holiday")
        }
        val activeSem = _selectedSemester.value
        val semSubIds = dao.getAllSubjectsOnce().filter { it.semester == activeSem }.map { it.id }.toSet()
        val semExisting = existing.filter { it.subjectId in semSubIds && it.note != "Portal Baseline" }
        val isSemHoliday = semExisting.isNotEmpty() && semExisting.all {
            it.status == AttendanceStatus.CANCELLED && it.note.startsWith("Holiday")
        }
        if (isSemHoliday) {
            semExisting.forEach { dao.deleteLog(it) }
        } else {
            val clean = customNote.trim()
            val formattedNote = if (clean.isNotEmpty()) "Holiday: $clean" else "Holiday"
            val slots = dao.getAllSlotsOnce().filter { it.dayOfWeek == date.dayOfWeek.value && it.subjectId in semSubIds }
            val unmarkedSlots = slots.filter { sl ->
                val baseStart = sl.startTime.substringBefore(" -").trim()
                semExisting.none { it.subjectId == sl.subjectId && it.timeSlot.substringBefore(" -").trim() == baseStart }
            }
            if (unmarkedSlots.isNotEmpty()) {
                unmarkedSlots.forEach { sl ->
                    dao.insertLog(
                        AttendanceLog(
                            subjectId = sl.subjectId,
                            dateEpochDay = epoch,
                            timeSlot = sl.startTime.substringBefore(" -").trim(),
                            status = AttendanceStatus.CANCELLED,
                            weight = 1,
                            note = formattedNote
                        )
                    )
                }
            } else if (slots.isEmpty()) {
                val firstSub = dao.getAllSubjectsOnce().firstOrNull { it.semester == activeSem }
                if (firstSub != null) {
                    dao.insertLog(
                        AttendanceLog(
                            subjectId = firstSub.id,
                            dateEpochDay = epoch,
                            timeSlot = "All Day",
                            status = AttendanceStatus.CANCELLED,
                            weight = 0,
                            note = formattedNote
                        )
                    )
                }
            }
        }
        triggerAutoLocalBackup()
    }

    fun addChecklist(subjectId: Int, title: String) = viewModelScope.launch {
        dao.insertChecklist(ChecklistItem(subjectId = subjectId, title = title.trim()))
        triggerAutoLocalBackup()
    }

    fun toggleChecklist(item: ChecklistItem) = viewModelScope.launch {
        dao.updateChecklist(item.copy(isCompleted = !item.isCompleted))
        triggerAutoLocalBackup()
    }

    fun deleteChecklist(item: ChecklistItem) = viewModelScope.launch {
        dao.deleteChecklist(item)
        triggerAutoLocalBackup()
    }

    fun exportBackup(uri: Uri, onDone: (String) -> Unit) = viewModelScope.launch {
        runCatching {
            val json = BackupManager.exportToJson(
                dao.getAllSubjectsOnce(),
                dao.getAllSlotsOnce(),
                dao.getAllLogsOnce(),
                dao.getAllScoresOnce()
            )
            getApplication<Application>().contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
        }.onSuccess { onDone("Backup exported successfully") }.onFailure { onDone("Export failed: ${it.message}") }
    }

    fun importBackup(uri: Uri, onDone: (String) -> Unit) = viewModelScope.launch {
        runCatching {
            val json = getApplication<Application>().contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
            BackupManager.importFromJson(json, dao)
            triggerAutoLocalBackup()
            "Backup imported successfully"
        }.onSuccess { onDone(it) }.onFailure { onDone("Import failed: ${it.message}") }
    }

    fun exportPdfReport(uri: Uri, onDone: (String) -> Unit) = viewModelScope.launch {
        runCatching {
            val subjects = dao.getAllSubjectsOnce().filter { it.semester == _selectedSemester.value }
            val allLogsList = dao.getAllLogsOnce()
            val subjectMap = subjects.associateBy { it.id }
            val semLogs = allLogsList.filter { subjectMap.containsKey(it.subjectId) }
                .sortedByDescending { it.dateEpochDay }

            val doc = android.graphics.pdf.PdfDocument()
            val pageWidth = 595   // A4 width at 72 dpi
            val pageHeight = 842  // A4 height at 72 dpi
            var pageNum = 1
            var pageInfo = android.graphics.pdf.PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create()
            var page = doc.startPage(pageInfo)
            var canvas = page.canvas

            val titlePaint = android.graphics.Paint().apply {
                color = android.graphics.Color.rgb(24, 24, 36)
                textSize = 20f
                isFakeBoldText = true
                isAntiAlias = true
            }
            val subTitlePaint = android.graphics.Paint().apply {
                color = android.graphics.Color.rgb(90, 100, 120)
                textSize = 11f
                isAntiAlias = true
            }
            val sectionPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.rgb(67, 56, 202)
                textSize = 13f
                isFakeBoldText = true
                isAntiAlias = true
            }
            val headerBgPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.rgb(238, 242, 255)
            }
            val thPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.rgb(30, 41, 59)
                textSize = 10f
                isFakeBoldText = true
                isAntiAlias = true
            }
            val rowPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.rgb(30, 41, 59)
                textSize = 10f
                isAntiAlias = true
            }
            val safePaint = android.graphics.Paint().apply {
                color = android.graphics.Color.rgb(5, 150, 105)
                textSize = 10f
                isFakeBoldText = true
                isAntiAlias = true
            }
            val riskPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.rgb(220, 38, 38)
                textSize = 10f
                isFakeBoldText = true
                isAntiAlias = true
            }
            val linePaint = android.graphics.Paint().apply {
                color = android.graphics.Color.rgb(226, 232, 240)
                strokeWidth = 1f
            }

            var y = 48f
            val left = 40f
            val right = pageWidth - 40f

            // Report Title
            canvas.drawText("AttendEase — Semester ${_selectedSemester.value} Report", left, y, titlePaint)
            y += 18f
            val generatedAt = java.time.LocalDateTime.now()
                .format(java.time.format.DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a", java.util.Locale.ENGLISH))
            canvas.drawText("Generated on $generatedAt • Offline Academic Attendance Record", left, y, subTitlePaint)
            y += 14f
            canvas.drawLine(left, y, right, y, linePaint)
            y += 22f

            // Overall Summary Box
            val totalAtt = semLogs.filter {
                it.status == AttendanceStatus.PRESENT || it.status == AttendanceStatus.LATE || it.status == AttendanceStatus.SUBSTITUTE
            }.sumOf { it.weight }
            val totalCond = semLogs.filter { it.status != AttendanceStatus.CANCELLED }.sumOf { it.weight }
            val overallPct = if (totalCond > 0) (totalAtt * 100f / totalCond) else 0f

            canvas.drawRect(left, y - 14f, right, y + 24f, headerBgPaint)
            canvas.drawText(
                String.format(
                    java.util.Locale.ENGLISH,
                    "Overall Attendance: %.1f%%   |   Attended: %d   |   Conducted: %d   |   Subjects: %d",
                    overallPct, totalAtt, totalCond, subjects.size
                ),
                left + 10f,
                y + 9f,
                thPaint
            )
            y += 44f

            // Subject Summary Table
            canvas.drawText("1. Subject-Wise Attendance Summary", left, y, sectionPaint)
            y += 14f
            canvas.drawRect(left, y, right, y + 20f, headerBgPaint)
            canvas.drawText("Subject", left + 6f, y + 14f, thPaint)
            canvas.drawText("Type", left + 225f, y + 14f, thPaint)
            canvas.drawText("Hours", left + 285f, y + 14f, thPaint)
            canvas.drawText("Target", left + 350f, y + 14f, thPaint)
            canvas.drawText("Current %", left + 405f, y + 14f, thPaint)
            canvas.drawText("Status", left + 470f, y + 14f, thPaint)
            y += 28f

            subjects.forEach { sub ->
                if (y > pageHeight - 60f) {
                    doc.finishPage(page)
                    pageNum++
                    pageInfo = android.graphics.pdf.PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create()
                    page = doc.startPage(pageInfo)
                    canvas = page.canvas
                    y = 48f
                }
                val sLogs = semLogs.filter { it.subjectId == sub.id }
                val att = sLogs.filter {
                    it.status == AttendanceStatus.PRESENT || it.status == AttendanceStatus.LATE || it.status == AttendanceStatus.SUBSTITUTE
                }.sumOf { it.weight }
                val cond = sLogs.filter { it.status != AttendanceStatus.CANCELLED }.sumOf { it.weight }
                val pct = if (cond > 0) (att * 100f / cond) else 100f
                val isSafe = cond == 0 || pct >= sub.targetPercentage

                val shortName = if (sub.name.length > 34) sub.name.take(31) + "..." else sub.name
                canvas.drawText(shortName, left + 6f, y, rowPaint)
                canvas.drawText(sub.type.name.take(6), left + 225f, y, rowPaint)
                canvas.drawText("$att / $cond", left + 285f, y, rowPaint)
                canvas.drawText("${sub.targetPercentage}%", left + 350f, y, rowPaint)
                canvas.drawText(
                    if (cond > 0) String.format(java.util.Locale.ENGLISH, "%.1f%%", pct) else "—",
                    left + 405f,
                    y,
                    if (isSafe) safePaint else riskPaint
                )
                canvas.drawText(
                    if (cond == 0) "NO LOGS" else if (isSafe) "SAFE" else "LOW",
                    left + 470f,
                    y,
                    if (isSafe) safePaint else riskPaint
                )
                y += 8f
                canvas.drawLine(left, y, right, y, linePaint)
                y += 14f
            }

            y += 14f
            if (y > pageHeight - 90f) {
                doc.finishPage(page)
                pageNum++
                pageInfo = android.graphics.pdf.PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create()
                page = doc.startPage(pageInfo)
                canvas = page.canvas
                y = 48f
            }

            // Detailed Attendance & Holiday Logs
            canvas.drawText("2. Attendance & Holiday History (${semLogs.size} entries)", left, y, sectionPaint)
            y += 14f
            canvas.drawRect(left, y, right, y + 20f, headerBgPaint)
            canvas.drawText("Date", left + 6f, y + 14f, thPaint)
            canvas.drawText("Subject", left + 82f, y + 14f, thPaint)
            canvas.drawText("Status", left + 255f, y + 14f, thPaint)
            canvas.drawText("Hrs", left + 335f, y + 14f, thPaint)
            canvas.drawText("Note / Holiday Reason", left + 370f, y + 14f, thPaint)
            y += 28f

            val dateFmt = java.time.format.DateTimeFormatter.ofPattern("dd MMM yy", java.util.Locale.ENGLISH)
            semLogs.forEach { lg ->
                if (y > pageHeight - 48f) {
                    doc.finishPage(page)
                    pageNum++
                    pageInfo = android.graphics.pdf.PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create()
                    page = doc.startPage(pageInfo)
                    canvas = page.canvas
                    y = 48f
                }
                val dStr = java.time.LocalDate.ofEpochDay(lg.dateEpochDay).format(dateFmt)
                val sName = subjectMap[lg.subjectId]?.name ?: "Subject"
                val shortSub = if (sName.length > 26) sName.take(23) + "..." else sName
                val shortNote = if (lg.note.length > 26) lg.note.take(23) + "..." else lg.note
                val stPaint = when (lg.status) {
                    AttendanceStatus.PRESENT, AttendanceStatus.SUBSTITUTE -> safePaint
                    AttendanceStatus.ABSENT -> riskPaint
                    else -> rowPaint
                }
                canvas.drawText(dStr, left + 6f, y, rowPaint)
                canvas.drawText(shortSub, left + 82f, y, rowPaint)
                canvas.drawText(lg.status.label, left + 255f, y, stPaint)
                canvas.drawText("${lg.weight}h", left + 335f, y, rowPaint)
                canvas.drawText(if (shortNote.isNotBlank()) shortNote else "—", left + 370f, y, rowPaint)
                y += 7f
                canvas.drawLine(left, y, right, y, linePaint)
                y += 13f
            }

            doc.finishPage(page)
            getApplication<Application>().contentResolver.openOutputStream(uri)?.use { out ->
                doc.writeTo(out)
            }
            doc.close()
        }.onSuccess { onDone("PDF Attendance Report exported!") }.onFailure { onDone("PDF export failed: ${it.message}") }
    }

    fun exportCsvMuster(uri: Uri, onDone: (String) -> Unit) = viewModelScope.launch {
        runCatching {
            val csv = CsvMusterExporter.buildCsvReport(subjectAnalytics.value); getApplication<Application>().contentResolver.openOutputStream(uri)?.use { it.write(csv.toByteArray()) }
        }.onSuccess { onDone("CSV Muster exported") }.onFailure { onDone("CSV export failed: ${it.message}") }
    }

    fun loadMuSem6Preset(onDone: (String) -> Unit = {}) = viewModelScope.launch {
        val existingSem6 = dao.getAllSubjectsOnce().filter { it.semester == 6 }
        if (existingSem6.isNotEmpty()) {
            setSemester(6)
            onDone("Switched to Sem 6 (${existingSem6.size} subjects already configured)")
            return@launch
        }
        val sem6Subjects = listOf(
            Subject(name = "Network & System Security", code = "CSC601", type = SubjectType.THEORY, targetPercentage = 75, credits = 3, semester = 6),
            Subject(name = "Blockchain Technology", code = "CSC602", type = SubjectType.THEORY, targetPercentage = 75, credits = 3, semester = 6),
            Subject(name = "IoT Architecture & Protocols", code = "CSC603", type = SubjectType.THEORY, targetPercentage = 75, credits = 3, semester = 6),
            Subject(name = "Program Elective - II", code = "CSDLO601", type = SubjectType.THEORY, targetPercentage = 75, credits = 3, semester = 6),
            Subject(name = "Open Elective - I", code = "ILO601", type = SubjectType.THEORY, targetPercentage = 75, credits = 3, semester = 6),
            Subject(name = "Cyber Security & Blockchain Lab", code = "CSL601", type = SubjectType.PRACTICAL, targetPercentage = 75, credits = 1, semester = 6),
            Subject(name = "IoT & Cloud Computing Lab", code = "CSL602", type = SubjectType.PRACTICAL, targetPercentage = 75, credits = 1, semester = 6),
            Subject(name = "Mini Project - 2B", code = "CSM601", type = SubjectType.PRACTICAL, targetPercentage = 75, credits = 2, semester = 6)
        )
        sem6Subjects.forEach { dao.insertSubject(it) }
        setSemester(6)
        triggerAutoLocalBackup()
        onDone("Loaded ${sem6Subjects.size} MU Sem 6 subjects!")
    }

    fun resetSemester(onDone: (String) -> Unit = {}) = viewModelScope.launch {
        val targetSem = _selectedSemester.value
        val semSubjects = dao.getAllSubjectsOnce().filter { it.semester == targetSem }
        val semIds = semSubjects.map { it.id }.toSet()
        dao.getAllLogsOnce().filter { it.subjectId in semIds }.forEach { dao.deleteLog(it) }
        dao.getAllScoresOnce().filter { it.subjectId in semIds }.forEach { dao.deleteScore(it) }
        dao.getAllSlotsOnce().filter { it.subjectId in semIds }.forEach { dao.deleteSlot(it) }
        semSubjects.forEach { dao.deleteSubject(it) }
        triggerAutoLocalBackup()
        onDone("Semester $targetSem data cleared")
    }

    fun addLabTask(subjectId: Int, category: String, title: String, stage: Int = 0) = viewModelScope.launch {
        val clean = title.trim()
        if (clean.isNotEmpty()) {
            dao.insertChecklist(
                ChecklistItem(
                    subjectId = subjectId,
                    title = "[$category|$stage] $clean",
                    isCompleted = (stage >= 3)
                )
            )
            triggerAutoLocalBackup()
        }
    }

    fun batchAddLabTasks(subjectId: Int, category: String, count: Int) = viewModelScope.launch {
        val prefix = if (category == "EXP") "Experiment" else "Assignment"
        for (i in 1..count) {
            dao.insertChecklist(
                ChecklistItem(
                    subjectId = subjectId,
                    title = "[$category|0] $prefix $i",
                    isCompleted = false
                )
            )
        }
        triggerAutoLocalBackup()
    }

    fun setLabTaskStage(item: ChecklistItem, newStage: Int) = viewModelScope.launch {
        val clamped = newStage.coerceIn(0, 3)
        val rawTitle = item.title.trim()
        val cat = when {
            rawTitle.startsWith("[ASN|") -> "ASN"
            else -> "EXP"
        }
        val cleanTitle = if (rawTitle.startsWith("[") && "] " in rawTitle) {
            rawTitle.substringAfter("] ").trim()
        } else {
            rawTitle
        }
        dao.updateChecklist(
            item.copy(
                title = "[$cat|$clamped] $cleanTitle",
                isCompleted = (clamped >= 3)
            )
        )
        triggerAutoLocalBackup()
    }

}
