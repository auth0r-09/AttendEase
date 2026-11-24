package com.foss.attendease.data

import androidx.compose.runtime.Immutable
import androidx.room.*

enum class SubjectType { THEORY, PRACTICAL }

enum class AttendanceStatus(
    val label: String,
    val shortCode: String,
    val countsAsPresent: Boolean,
    val countsInTotal: Boolean
) {
    PRESENT("Present", "P", true, true),
    ABSENT("Absent", "A", false, true),
    LATE("Late", "L", true, true),
    DUTY_LEAVE("Event", "EVT", true, true),
    CANCELLED("Cancelled", "CNL", false, false),
    SUBSTITUTE("Substitute", "SUB", true, true)
}

@Entity(tableName = "subjects")
@Immutable
data class Subject(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val code: String = "",
    val type: SubjectType = SubjectType.THEORY,
    val targetPercentage: Int = 75,
    val credits: Int = 3,
    val semester: Int = 5
)

@Entity(
    tableName = "timetable_slots",
    foreignKeys = [ForeignKey(entity = Subject::class, parentColumns = ["id"], childColumns = ["subjectId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("subjectId"), Index("dayOfWeek")]
)
@Immutable
data class TimetableSlot(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val subjectId: Int,
    val dayOfWeek: Int,
    val startTime: String,
    val endTime: String,
    val roomOrLab: String = "",
    val weight: Int = 1
)

@Entity(
    tableName = "attendance_logs",
    foreignKeys = [ForeignKey(entity = Subject::class, parentColumns = ["id"], childColumns = ["subjectId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("subjectId"), Index(value = ["subjectId", "dateEpochDay"])]
)
@Immutable
data class AttendanceLog(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val subjectId: Int,
    val dateEpochDay: Long,
    val timeSlot: String,
    val status: AttendanceStatus,
    val weight: Int = 1,
    val note: String = ""
)

@Entity(
    tableName = "exam_scores",
    foreignKeys = [ForeignKey(entity = Subject::class, parentColumns = ["id"], childColumns = ["subjectId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("subjectId")]
)
@Immutable
data class ExamScore(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val subjectId: Int,
    val examName: String,
    val marksObtained: Float,
    val maxMarks: Float
)

@Entity(
    tableName = "checklist_items",
    foreignKeys = [ForeignKey(entity = Subject::class, parentColumns = ["id"], childColumns = ["subjectId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("subjectId")]
)
data class ChecklistItem(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val subjectId: Int,
    val title: String,
    val isCompleted: Boolean = false
)
