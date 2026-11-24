package com.foss.attendease.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.view.View
import android.widget.RemoteViews
import com.foss.attendease.MainActivity
import com.foss.attendease.R
import com.foss.attendease.data.AppDatabase
import com.foss.attendease.data.AttendanceLog
import com.foss.attendease.data.AttendanceStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

class AttendEaseWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                updateWidgets(context, appWidgetManager, appWidgetIds)
            } finally {
                pending.finish()
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_REFRESH -> {
                val pending = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        refreshAllWidgets(context)
                    } finally {
                        pending.finish()
                    }
                }
            }
            ACTION_QUICK_MARK -> {
                val subjectId = intent.getIntExtra("subjectId", -1)
                val timeSlot = intent.getStringExtra("timeSlot") ?: return
                val weight = intent.getIntExtra("weight", 1)
                val statusName = intent.getStringExtra("status") ?: return
                if (subjectId == -1) return

                val lockMode = context.getSharedPreferences("attendease_security", Context.MODE_PRIVATE)
                    .getInt("attendance_lock_mode", 0)
                if (lockMode == 3) return // Respect Full Sem Freeze

                val status = runCatching { AttendanceStatus.valueOf(statusName) }.getOrNull() ?: return
                val pending = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val dao = AppDatabase.getDatabase(context).academicDao()
                        val todayEpoch = LocalDate.now().toEpochDay()
                        val baseStart = timeSlot.substringBefore(" -").trim()
                        val existing = dao.getAllLogsOnce().filter {
                            it.subjectId == subjectId && it.dateEpochDay == todayEpoch &&
                                it.timeSlot.substringBefore(" -").trim() == baseStart
                        }
                        val keepId = existing.firstOrNull()?.id ?: 0
                        existing.drop(1).forEach { dao.deleteLog(it) }
                        dao.insertLog(
                            AttendanceLog(
                                id = keepId,
                                subjectId = subjectId,
                                dateEpochDay = todayEpoch,
                                timeSlot = baseStart,
                                status = status,
                                weight = weight
                            )
                        )
                        refreshAllWidgets(context)
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }

    companion object {
        const val ACTION_REFRESH = "com.foss.attendease.widget.ACTION_REFRESH"
        const val ACTION_QUICK_MARK = "com.foss.attendease.widget.ACTION_QUICK_MARK"

        fun triggerRefreshBroadcast(context: Context) {
            val intent = Intent(context, AttendEaseWidgetProvider::class.java).apply {
                action = ACTION_REFRESH
            }
            context.sendBroadcast(intent)
        }

        suspend fun refreshAllWidgets(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, AttendEaseWidgetProvider::class.java))
            if (ids.isNotEmpty()) {
                updateWidgets(context, mgr, ids)
            }
        }

        private suspend fun updateWidgets(context: Context, mgr: AppWidgetManager, appWidgetIds: IntArray) {
            val dao = AppDatabase.getDatabase(context).academicDao()
            val today = LocalDate.now()
            val todayEpoch = today.toEpochDay()
            val dow = today.dayOfWeek.value

            val activeSem = context.getSharedPreferences("attendease_prefs", Context.MODE_PRIVATE).getInt("selected_semester", 5)
            val subjects = dao.getAllSubjectsOnce().filter { it.semester == activeSem }
            val subjectMap = subjects.associateBy { it.id }
            val allLogs = dao.getAllLogsOnce()
            val todayLogs = allLogs.filter { it.dateEpochDay == todayEpoch }

            val isHoliday = todayLogs.isNotEmpty() && todayLogs.all {
                it.status == AttendanceStatus.CANCELLED && it.note.startsWith("Holiday")
            }

            val todaySlots = dao.getAllSlotsOnce()
                .filter { it.dayOfWeek == dow && subjectMap.containsKey(it.subjectId) }
                .sortedBy { it.startTime }

            val unmarkedSlots = if (isHoliday) emptyList() else todaySlots.filter { sl ->
                val baseStart = sl.startTime.substringBefore(" -").trim()
                todayLogs.none {
                    it.subjectId == sl.subjectId &&
                        (it.timeSlot == sl.startTime || it.timeSlot.startsWith(baseStart))
                }
            }

            val nextSlot = unmarkedSlots.firstOrNull()
            val nextSub = nextSlot?.let { subjectMap[it.subjectId] }

            val openAppIntent = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val refreshIntent = PendingIntent.getBroadcast(
                context,
                1,
                Intent(context, AttendEaseWidgetProvider::class.java).apply { action = ACTION_REFRESH },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            for (appWidgetId in appWidgetIds) {
                val views = RemoteViews(context.packageName, R.layout.widget_attendease)
                views.setOnClickPendingIntent(R.id.widget_root, openAppIntent)
                views.setOnClickPendingIntent(R.id.widget_refresh_btn, refreshIntent)

                if (nextSlot != null && nextSub != null) {
                    val sLogs = allLogs.filter { it.subjectId == nextSub.id }
                    val att = sLogs.filter {
                        it.status == AttendanceStatus.PRESENT || it.status == AttendanceStatus.LATE || it.status == AttendanceStatus.SUBSTITUTE
                    }.sumOf { it.weight }
                    val cond = sLogs.filter { it.status != AttendanceStatus.CANCELLED }.sumOf { it.weight }
                    val pct = if (cond > 0) (att * 100f / cond) else 100f
                    val pctStr = String.format(Locale.ENGLISH, "%.0f%%", pct)

                    val slotRange = if (nextSlot.endTime.isNotBlank()) "${nextSlot.startTime}–${nextSlot.endTime}" else nextSlot.startTime
                    val roomPart = if (nextSlot.roomOrLab.isNotBlank()) " • ${nextSlot.roomOrLab}" else ""
                    val remText = if (unmarkedSlots.size > 1) " (${unmarkedSlots.size} left today)" else ""

                    views.setTextViewText(R.id.widget_header, "NEXT CLASS$remText")
                    views.setTextViewText(R.id.widget_subject_title, nextSub.name)
                    views.setTextViewText(R.id.widget_slot_meta, "$slotRange$roomPart")
                    views.setTextViewText(R.id.widget_pct_badge, "$pctStr • Tgt ${nextSub.targetPercentage}%")
                    views.setTextColor(
                        R.id.widget_pct_badge,
                        if (cond == 0 || pct >= nextSub.targetPercentage) Color.parseColor("#34D399") else Color.parseColor("#F87171")
                    )

                    views.setViewVisibility(R.id.widget_action_row, View.VISIBLE)

                    fun markPi(status: AttendanceStatus, reqOffset: Int): PendingIntent {
                        val i = Intent(context, AttendEaseWidgetProvider::class.java).apply {
                            action = ACTION_QUICK_MARK
                            putExtra("subjectId", nextSub.id)
                            putExtra("timeSlot", nextSlot.startTime)
                            putExtra("weight", 1)
                            putExtra("status", status.name)
                        }
                        return PendingIntent.getBroadcast(
                            context,
                            appWidgetId * 10 + reqOffset,
                            i,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                    }

                    views.setOnClickPendingIntent(R.id.widget_btn_present, markPi(AttendanceStatus.PRESENT, 2))
                    views.setOnClickPendingIntent(R.id.widget_btn_absent, markPi(AttendanceStatus.ABSENT, 3))
                } else {
                    val dateLabel = today.format(DateTimeFormatter.ofPattern("EEE, dd MMM", Locale.ENGLISH))
                    views.setTextViewText(R.id.widget_header, "ATTENDEASE • $dateLabel")
                    views.setTextViewText(
                        R.id.widget_subject_title,
                        when {
                            subjects.isEmpty() -> "No subjects added yet"
                            isHoliday -> "Holiday Declared Today"
                            todaySlots.isEmpty() -> "No classes scheduled today"
                            else -> "All ${todaySlots.size} classes logged!"
                        }
                    )
                    views.setTextViewText(
                        R.id.widget_slot_meta,
                        when {
                            subjects.isEmpty() -> "Tap to set up your semester timetable"
                            isHoliday -> "Enjoy your day off • Attendance unaffected"
                            todaySlots.isEmpty() -> "Rest up or review your semester planner"
                            else -> "Zero unmarked slots left for today"
                        }
                    )
                    views.setTextViewText(R.id.widget_pct_badge, "UP TO DATE")
                    views.setTextColor(R.id.widget_pct_badge, Color.parseColor("#34D399"))
                    views.setViewVisibility(R.id.widget_action_row, View.GONE)
                }

                mgr.updateAppWidget(appWidgetId, views)
            }
        }
    }
}
