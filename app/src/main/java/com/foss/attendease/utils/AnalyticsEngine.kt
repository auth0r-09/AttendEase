package com.foss.attendease.utils

import com.foss.attendease.data.*
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor

data class SubjectAnalytics(
    val subject: Subject,
    val attended: Int,
    val totalConducted: Int,
    val lateCount: Int,
    val cancelledCount: Int,
    val percentage: Float,
    val isBelowTarget: Boolean,
    val isBorderline: Boolean,
    val advisoryText: String,
    val recoveryDateText: String?
)

data class HomeReport(
    val overallPercentage: Float,
    val totalAttendedHrs: Int,
    val totalConductedHrs: Int,
    val totalSafeBunkHrs: Int,
    val recoveryHrsNeeded: Int = 0,
    val currentStreak: Int,
    val weakestDayLabel: String
)

data class WeekTrendPoint(val label: String, val percentage: Float, val attended: Int, val total: Int)

enum class DayHeatStatus { NONE, ALL_PRESENT, PARTIAL, ALL_ABSENT, CANCELLED }

object AnalyticsEngine {
    /**
     * Deterministic, division-by-zero safe calculation engine.
     * @param latePenaltyRatio 0 = Late counts as Present; N (e.g., 3) = every N Lates deduct 1 attended unit.
     */
    fun computeSubjectAnalytics(
        subject: Subject,
        logs: List<AttendanceLog>,
        slots: List<TimetableSlot>,
        latePenaltyRatio: Int = 0
    ): SubjectAnalytics {
        val subjectLogs = logs.filter { it.subjectId == subject.id }
        val rawAttended = subjectLogs.filter { it.status.countsAsPresent }.sumOf { it.weight.coerceAtLeast(1) }
        val lateSessions = subjectLogs.filter { it.status == AttendanceStatus.LATE }.sumOf { it.weight.coerceAtLeast(1) }
        val latePenalty = if (latePenaltyRatio > 0) lateSessions / latePenaltyRatio else 0
        val attended = (rawAttended - latePenalty).coerceAtLeast(0)

        val totalConducted = subjectLogs.filter { it.status.countsInTotal }.sumOf { it.weight.coerceAtLeast(1) }
        val cancelled = subjectLogs.filter { !it.status.countsInTotal }.sumOf { it.weight.coerceAtLeast(0) }
        val percentage = if (totalConducted == 0) 100f else (attended.toFloat() / totalConducted) * 100f

        val targetVal = subject.targetPercentage.toFloat()
        val isBelow = totalConducted > 0 && percentage < targetVal
        val isBorderline = totalConducted > 0 && !isBelow && percentage <= (targetVal + 3f)

        var recoveryDateStr: String? = null
        val advisory = if (totalConducted == 0) {
            "No classes logged yet"
        } else {
            val target = (subject.targetPercentage.coerceIn(1, 100)) / 100.0
            val ratio = attended.toDouble() / totalConducted.toDouble()
            if (ratio >= target) {
                val safeToSkip = floor(((attended - target * totalConducted) / target) + 1e-9).toInt().coerceAtLeast(0)
                if (safeToSkip > 0) "You can safely miss $safeToSkip upcoming ${if (safeToSkip == 1) "class" else "classes"}"
                else if (percentage >= 99.9f) "Perfect • 100% attendance intact"
                else if (isBorderline) "Borderline • Attend next class"
                else "On track • Attend next class for buffer"
            } else if (target >= 1.0) {
                "100% target cannot be recovered after an absence"
            } else {
                val mustAttend = ceil(((target * totalConducted - attended) / (1.0 - target)) - 1e-9).toInt().coerceAtLeast(1)
                val holidayEpochs = logs.filter { it.status == AttendanceStatus.CANCELLED && it.note.startsWith("Holiday") }.map { it.dateEpochDay }.toSet()
                recoveryDateStr = predictRecoveryDate(subject.id, attended, totalConducted, target, slots, holidayEpochs)
                "Attend next $mustAttend ${if (mustAttend == 1) "class" else "classes"} continuously for ${subject.targetPercentage}%"
            }
        }
        return SubjectAnalytics(
            subject, attended, totalConducted, lateSessions, cancelled,
            percentage, isBelow, isBorderline, advisory, recoveryDateStr
        )
    }

    fun computeHomeReport(analyticsList: List<SubjectAnalytics>, logs: List<AttendanceLog>): HomeReport {
        val totAtt = analyticsList.sumOf { it.attended }
        val totCond = analyticsList.sumOf { it.totalConducted }
        val overallPct = if (totCond == 0) 100f else (totAtt.toFloat() / totCond) * 100f
        val overallTarget = 0.75
        val safeBudget = if (totCond == 0 || overallPct < 75f) {
            0
        } else {
            floor(((totAtt - overallTarget * totCond) / overallTarget) + 1e-9).toInt().coerceAtLeast(0)
        }
        val recoveryNeeded = if (totCond > 0 && overallPct < 75f) {
            ceil(((overallTarget * totCond - totAtt) / (1.0 - overallTarget)) - 1e-9).toInt().coerceAtLeast(1)
        } else {
            0
        }
        val validLogs = logs.filter { it.status.countsInTotal && it.note != "Portal Baseline" }
            .sortedWith(compareByDescending<AttendanceLog> { it.dateEpochDay }.thenByDescending { it.id })
        var streak = 0
        for (lg in validLogs) {
            if (lg.status.countsAsPresent) streak++ else break
        }

        val byDay = logs.filter { it.status.countsInTotal && it.note != "Portal Baseline" }
            .groupBy { LocalDate.ofEpochDay(it.dateEpochDay).dayOfWeek }
        val weakest = byDay.mapValues { (_, list) ->
            val a = list.filter { it.status.countsAsPresent }.sumOf { it.weight.coerceAtLeast(1) }.toFloat()
            val t = list.sumOf { it.weight.coerceAtLeast(1) }.toFloat()
            if (t == 0f) 100f else (a / t) * 100f
        }.minByOrNull { it.value }
        val weakLabel = if (weakest != null && weakest.value < 100f) {
            "${weakest.key.getDisplayName(TextStyle.SHORT, Locale.US)} (${String.format(Locale.US, "%.0f", weakest.value)}%)"
        } else "None"
        return HomeReport(overallPct, totAtt, totCond, safeBudget, recoveryNeeded, streak, weakLabel)
    }

    fun getDayHeatMap(logs: List<AttendanceLog>): Map<Long, DayHeatStatus> {
        return logs.filter { it.note != "Portal Baseline" }.groupBy { it.dateEpochDay }.mapValues { (_, dayLogs) ->
            val active = dayLogs.filter { it.status.countsInTotal }
            when {
                active.isEmpty() -> DayHeatStatus.CANCELLED
                active.all { it.status.countsAsPresent } -> DayHeatStatus.ALL_PRESENT
                active.none { it.status.countsAsPresent } -> DayHeatStatus.ALL_ABSENT
                else -> DayHeatStatus.PARTIAL
            }
        }
    }

    fun compute8WeekTrend(logs: List<AttendanceLog>): List<WeekTrendPoint> {
        val today = LocalDate.now()
        val mon = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val fmt = DateTimeFormatter.ofPattern("d\nMMM")
        return (7 downTo 0).map { w ->
            val start = mon.minusWeeks(w.toLong())
            val end = start.plusDays(6)
            val wk = logs.filter {
                val d = LocalDate.ofEpochDay(it.dateEpochDay)
                !d.isBefore(start) && !d.isAfter(end) && it.status.countsInTotal
            }
            val att = wk.count { it.status.countsAsPresent }
            val tot = wk.size
            val pct = if (tot == 0) 0f else (att.toFloat() / tot) * 100f
            val lbl = if (w == 0) "This\nweek" else start.format(fmt)
            WeekTrendPoint(lbl, pct, att, tot)
        }
    }

    private fun predictRecoveryDate(subjectId: Int, curAtt: Int, curTot: Int, target: Double, slots: List<TimetableSlot>, holidayEpochs: Set<Long> = emptySet()): String? {
        val subSlots = slots.filter { it.subjectId == subjectId }
        if (subSlots.isEmpty()) return null
        var att = curAtt; var tot = curTot; var cursor = LocalDate.now().plusDays(1)
        for (i in 1..120) {
            if (cursor.toEpochDay() in holidayEpochs) {
                cursor = cursor.plusDays(1)
                continue
            }
            val dayWeight = subSlots.count { it.dayOfWeek == cursor.dayOfWeek.value }
            if (dayWeight > 0) {
                att += dayWeight; tot += dayWeight
                if (att.toDouble() / tot >= target) {
                    return "Safe by ${cursor.format(DateTimeFormatter.ofPattern("EEE, dd MMM"))}"
                }
            }
            cursor = cursor.plusDays(1)
        }
        return null
    }

    fun simulateTrip(daysOff: Int, analytics: List<SubjectAnalytics>, slots: List<TimetableSlot>): List<Pair<String, Float>> {
        return simulateTripDetailed(daysOff, analytics, slots, collegeDaysOnly = false)
            .map { (item, newPct, _) -> item.subject.name to (newPct ?: -1f) }
    }

    data class TripSimResult(
        val item: SubjectAnalytics,
        val currentPct: Float?,
        val projectedPct: Float?,
        val addedMissedHrs: Int,
        val postSafeBunkOrNeed: String
    )

    fun simulateTripDetailed(
        daysOff: Int,
        analytics: List<SubjectAnalytics>,
        slots: List<TimetableSlot>,
        collegeDaysOnly: Boolean = true
    ): List<TripSimResult> {
        val addedMissed = mutableMapOf<Int, Int>()
        var cursor = LocalDate.now().plusDays(1)
        var counted = 0
        var guard = 0
        while (counted < daysOff && guard < 60) {
            val dow = cursor.dayOfWeek.value
            val daySlots = slots.filter { it.dayOfWeek == dow }
            if (!collegeDaysOnly || daySlots.isNotEmpty()) {
                daySlots.forEach { sl ->
                    addedMissed[sl.subjectId] = (addedMissed[sl.subjectId] ?: 0) + 1
                }
                counted++
            }
            cursor = cursor.plusDays(1)
            guard++
        }

        return analytics.map { item ->
            val missed = addedMissed[item.subject.id] ?: 0
            val curPct = if (item.totalConducted == 0) null else item.percentage
            val newTot = item.totalConducted + missed
            val projPct = if (newTot == 0) null else (item.attended.toFloat() / newTot.toFloat()) * 100f

            val target = (item.subject.targetPercentage.coerceIn(1, 100)) / 100.0
            val postStatus = if (newTot == 0) {
                "No classes scheduled"
            } else if ((projPct ?: 0f) >= item.subject.targetPercentage.toFloat()) {
                val canSkip = floor(((item.attended - target * newTot) / target) + 1e-9).toInt().coerceAtLeast(0)
                if (canSkip == 0) "On edge (0 buffer)" else "Safe buffer: $canSkip ${if (canSkip == 1) "class" else "classes"}"
            } else if (target >= 1.0) {
                "100% target unreachable"
            } else {
                val need = ceil(((target * newTot - item.attended) / (1.0 - target)) - 1e-9).toInt().coerceAtLeast(1)
                "Must attend next $need ${if (need == 1) "class" else "classes"}"
            }

            TripSimResult(
                item = item,
                currentPct = curPct,
                projectedPct = projPct,
                addedMissedHrs = missed,
                postSafeBunkOrNeed = postStatus
            )
        }
    }
}
