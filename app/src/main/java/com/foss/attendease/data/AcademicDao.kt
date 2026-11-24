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

    @Query("DELETE FROM subjects") suspend fun clear_subjects()

    @Transaction
    suspend fun wipeAllSemesterData() {
        clear_subjects()
    }
}
