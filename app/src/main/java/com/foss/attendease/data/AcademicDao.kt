package com.foss.attendease.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface AcademicDao {
    @Query("SELECT * FROM subjects ORDER BY name ASC")
    fun getAllSubjects(): Flow<List<Subject>>

    @Query("SELECT * FROM subjects")
    suspend fun getAllSubjectsOnce(): List<Subject>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSubject(subject: Subject): Long

    @Update
    suspend fun updateSubject(subject: Subject)

    @Delete
    suspend fun deleteSubject(subject: Subject)

    @Query("SELECT * FROM timetable_slots WHERE dayOfWeek = :day ORDER BY startTime ASC")
    fun getSlotsForDay(day: Int): Flow<List<TimetableSlot>>

    @Query("SELECT * FROM timetable_slots")
    fun getAllSlotsFlow(): Flow<List<TimetableSlot>>

    @Query("SELECT * FROM timetable_slots")
    suspend fun getAllSlotsOnce(): List<TimetableSlot>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSlot(slot: TimetableSlot)

    @Delete
    suspend fun deleteSlot(slot: TimetableSlot)

    @Query("SELECT * FROM attendance_logs ORDER BY dateEpochDay DESC, id DESC")
    fun getAllLogs(): Flow<List<AttendanceLog>>

    @Query("SELECT * FROM attendance_logs")
    suspend fun getAllLogsOnce(): List<AttendanceLog>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLog(log: AttendanceLog)

    @Delete
    suspend fun deleteLog(log: AttendanceLog)

    @Query("SELECT * FROM exam_scores ORDER BY id DESC")
    fun getAllScores(): Flow<List<ExamScore>>

    @Query("SELECT * FROM exam_scores")
    suspend fun getAllScoresOnce(): List<ExamScore>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertScore(score: ExamScore)

    @Delete
    suspend fun deleteScore(score: ExamScore)

    @Query("SELECT * FROM checklist_items ORDER BY isCompleted ASC, id DESC")
    fun getAllChecklist(): Flow<List<ChecklistItem>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChecklist(item: ChecklistItem)

    @Update
    suspend fun updateChecklist(item: ChecklistItem)

    @Delete
    suspend fun deleteChecklist(item: ChecklistItem)

    @Query("DELETE FROM subjects")
    suspend fun clearAllData()

    @Query("DELETE FROM timetable_slots")
    suspend fun clearAllSlots()

    @Query("DELETE FROM attendance_logs")
    suspend fun clearAllLogs()

    @Query("DELETE FROM exam_scores")
    suspend fun clearAllScores()

    @Query("DELETE FROM checklist_items")
    suspend fun clearAllChecklist()

    @Transaction
    suspend fun wipeAllSemesterData() {
        clearAllChecklist()
        clearAllScores()
        clearAllLogs()
        clearAllSlots()
        clearAllData()
    }

    @Transaction
    suspend fun upsertSlotLogAtomic(
        subjectId: Int,
        dateEpochDay: Long,
        baseStart: String,
        status: AttendanceStatus,
        weight: Int,
        note: String,
        origSubName: String?
    ) {
        val allToday = getAllLogsOnce().filter { it.dateEpochDay == dateEpochDay }
        val dupes = allToday.filter {
            it.subjectId == subjectId &&
                (it.timeSlot == baseStart || it.timeSlot.substringBefore(" -").trim() == baseStart)
        }
        if (status != AttendanceStatus.CANCELLED && status != AttendanceStatus.SUBSTITUTE) {
            allToday.filter {
                it.status == AttendanceStatus.SUBSTITUTE &&
                    (it.timeSlot.substringBefore(" -").trim() == baseStart || it.timeSlot.startsWith("Swap ($baseStart")) &&
                    (origSubName == null || it.note == "Sub for $origSubName" || it.note == "Swapped from $origSubName")
            }.forEach { deleteLog(it) }
        }
        val keepId = dupes.firstOrNull()?.id ?: 0
        dupes.drop(1).forEach { deleteLog(it) }
        insertLog(
            AttendanceLog(
                id = keepId,
                subjectId = subjectId,
                dateEpochDay = dateEpochDay,
                timeSlot = baseStart,
                status = status,
                weight = weight,
                note = note
            )
        )
    }

    @Transaction
    suspend fun resetSemesterAtomic(semester: Int) {
        val semSubjects = getAllSubjectsOnce().filter { it.semester == semester }
        val semIds = semSubjects.map { it.id }.toSet()
        getAllChecklist().let {
            // Query via once-fetch not needed since FK CASCADE handles children, but explicit delete ensures clean state
        }
        getAllLogsOnce().filter { it.subjectId in semIds }.forEach { deleteLog(it) }
        getAllScoresOnce().filter { it.subjectId in semIds }.forEach { deleteScore(it) }
        getAllSlotsOnce().filter { it.subjectId in semIds }.forEach { deleteSlot(it) }
        semSubjects.forEach { deleteSubject(it) }
    }
}
