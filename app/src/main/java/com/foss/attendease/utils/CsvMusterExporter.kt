package com.foss.attendease.utils

import java.time.LocalDate
import java.util.Locale

object CsvMusterExporter {
    fun buildCsvReport(analytics: List<SubjectAnalytics>): String {
        val sb = StringBuilder()
        sb.appendLine("AttendEase Official Attendance Muster Report,Generated: ${LocalDate.now()}")
        sb.appendLine("Subject Name,Code,Type,Credits,Attended Hrs,Conducted Hrs,Cancelled,Attendance %,Target %,Status,Advisory")
        analytics.forEach { a ->
            val pct = String.format(Locale.US, "%.2f", a.percentage)
            val status = if (a.isBelowTarget) "DEFAULTER RISK" else "SAFE"
            val nameSafe = a.subject.name.replace(",", " ")
            val codeSafe = a.subject.code.replace(",", " ")
            val advSafe = a.advisoryText.replace(",", " ")
            sb.appendLine("$nameSafe,$codeSafe,${a.subject.type.name},${a.subject.credits},${a.attended},${a.totalConducted},${a.cancelledCount},$pct%,${a.subject.targetPercentage}%,$status,$advSafe")
        }
        return sb.toString()
    }
}
