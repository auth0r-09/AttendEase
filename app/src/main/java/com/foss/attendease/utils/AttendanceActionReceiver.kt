package com.foss.attendease.utils

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.foss.attendease.MainActivity
import com.foss.attendease.data.AppDatabase
import com.foss.attendease.data.AttendanceLog
import com.foss.attendease.data.AttendanceStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate

class AttendanceActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_MARK_ALL_TODAY) {
            val notifId = intent.getIntExtra("notifId", 101)
            val lockMode = context.getSharedPreferences("attendease_security", Context.MODE_PRIVATE)
                .getInt("attendance_lock_mode", 0)
            if (lockMode == 3) return
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val dao = AppDatabase.getDatabase(context).academicDao()
                    val activeSem = context.getSharedPreferences("attendease_prefs", Context.MODE_PRIVATE)
                        .getInt("selected_semester", 5)
                    val today = LocalDate.now()
                    val todayEpoch = today.toEpochDay()
                    val dow = today.dayOfWeek.value

                    val semSubIds = dao.getAllSubjectsOnce()
                        .filter { it.semester == activeSem }
                        .map { it.id }
                        .toSet()
                    val todaySlots = dao.getAllSlotsOnce()
                        .filter { it.dayOfWeek == dow && it.subjectId in semSubIds }
                    val todayLogs = dao.getAllLogsOnce()
                        .filter { it.dateEpochDay == todayEpoch }

                    val isHoliday = todayLogs.isNotEmpty() && todayLogs.all {
                        it.status == AttendanceStatus.CANCELLED && it.note.startsWith("Holiday")
                    }
                    if (!isHoliday) {
                        todaySlots.forEach { sl ->
                            val baseStart = sl.startTime.substringBefore(" -").trim()
                            val alreadyMarked = todayLogs.any {
                                it.subjectId == sl.subjectId &&
                                    (it.timeSlot == sl.startTime || it.timeSlot.substringBefore(" -").trim() == baseStart)
                            }
                            if (!alreadyMarked) {
                                dao.insertLog(
                                    AttendanceLog(
                                        subjectId = sl.subjectId,
                                        dateEpochDay = todayEpoch,
                                        timeSlot = baseStart,
                                        status = AttendanceStatus.PRESENT,
                                        weight = 1
                                    )
                                )
                            }
                        }
                    }
                    val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    mgr.cancel(notifId)
                    com.foss.attendease.widget.AttendEaseWidgetProvider.refreshAllWidgets(context)
                } finally {
                    pending.finish()
                }
            }
            return
        }

        val subjectId = intent.getIntExtra("subjectId", -1)
        val timeSlot = intent.getStringExtra("timeSlot") ?: "Notification"
        val weight = intent.getIntExtra("weight", 1)
        val statusName = intent.getStringExtra("status") ?: return
        val notifId = intent.getIntExtra("notifId", 200)
        if (subjectId == -1) return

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
                val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                mgr.cancel(notifId)
                com.foss.attendease.widget.AttendEaseWidgetProvider.refreshAllWidgets(context)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_MARK_ALL_TODAY = "com.foss.attendease.ACTION_MARK_ALL_TODAY"

        fun sendInteractiveClassNotification(
            context: Context,
            subjectId: Int,
            subjectName: String,
            timeSlot: String,
            advisory: String,
            weight: Int = 1
        ) {
            val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channelId = "attendease_class_actions"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                mgr.createNotificationChannel(
                    NotificationChannel(channelId, "Interactive Class Reminders", NotificationManager.IMPORTANCE_HIGH)
                )
            }
            val notifId = 200 + subjectId
            fun actionPi(status: AttendanceStatus, reqCode: Int): PendingIntent {
                val i = Intent(context, AttendanceActionReceiver::class.java).apply {
                    putExtra("subjectId", subjectId)
                    putExtra("timeSlot", timeSlot)
                    putExtra("weight", weight)
                    putExtra("status", status.name)
                    putExtra("notifId", notifId)
                }
                return PendingIntent.getBroadcast(context, reqCode, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            }

            val openIntent = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            val notif = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(android.R.drawable.ic_menu_today)
                .setContentTitle("$subjectName ($timeSlot)")
                .setContentText(advisory)
                .setContentIntent(openIntent)
                .addAction(0, "Cancelled", actionPi(AttendanceStatus.CANCELLED, notifId * 10 + 1))
                .addAction(0, "Absent", actionPi(AttendanceStatus.ABSENT, notifId * 10 + 2))
                .addAction(0, "Present", actionPi(AttendanceStatus.PRESENT, notifId * 10 + 3))
                .setAutoCancel(true)
                .build()
            mgr.notify(notifId, notif)
        }
    }
}
