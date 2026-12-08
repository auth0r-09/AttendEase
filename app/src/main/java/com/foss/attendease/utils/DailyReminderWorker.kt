package com.foss.attendease.utils

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.foss.attendease.MainActivity
import com.foss.attendease.R
import com.foss.attendease.data.AppDatabase
import com.foss.attendease.data.AttendanceStatus
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

class DailyReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val mode = inputData.getString("mode") ?: "EVENING"
        val prefs = applicationContext.getSharedPreferences("attendease_prefs", Context.MODE_PRIVATE)
        if (mode == "MORNING" && !prefs.getBoolean("morning_briefing_enabled", true)) return Result.success()
        if (mode == "EVENING" && !prefs.getBoolean("evening_reminder_enabled", true)) return Result.success()

        sendSmartNotification(applicationContext, mode)
        return Result.success()
    }

    companion object {
        const val ACTION_EXACT_REMINDER = "com.foss.attendease.ACTION_EXACT_REMINDER"
        private const val REQ_MORNING = 4101
        private const val REQ_EVENING = 4102

        suspend fun sendSmartNotification(context: Context, mode: String, isPreview: Boolean = false) {
            val dao = AppDatabase.getDatabase(context).academicDao()
            val today = LocalDate.now()
            val todayEpoch = today.toEpochDay()
            val dow = today.dayOfWeek.value

            val activeSem = context.getSharedPreferences("attendease_prefs", Context.MODE_PRIVATE).getInt("selected_semester", 5)
            val subjects = dao.getAllSubjectsOnce().filter { it.semester == activeSem }
            if (subjects.isEmpty()) return
            val subjectMap = subjects.associateBy { it.id }

            val todaySlots = dao.getAllSlotsOnce()
                .filter { it.dayOfWeek == dow && subjectMap.containsKey(it.subjectId) }
                .sortedBy { it.startTime }

            val allLogs = dao.getAllLogsOnce()
            val todayLogs = allLogs.filter { it.dateEpochDay == todayEpoch }
            val isHoliday = todayLogs.isNotEmpty() && todayLogs.all {
                it.status == AttendanceStatus.CANCELLED && it.note.startsWith("Holiday")
            }

            if (!isPreview && (todaySlots.isEmpty() || isHoliday)) return

            val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channelId = "attendease_daily_checkin"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                mgr.createNotificationChannel(
                    NotificationChannel(
                        channelId,
                        "Daily Attendance Check-In",
                        NotificationManager.IMPORTANCE_DEFAULT
                    ).apply {
                        description = "Calm morning glance and evening attendance wrap-up"
                    }
                )
            }

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openPi = PendingIntent.getActivity(
                context,
                mode.hashCode(),
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            if (mode == "MORNING") {
                val borderlineNames = todaySlots.mapNotNull { slot ->
                    val sub = subjectMap[slot.subjectId] ?: return@mapNotNull null
                    val sLogs = allLogs.filter { it.subjectId == sub.id }
                    val att = sLogs.filter { it.status.countsAsPresent }.sumOf { it.weight }
                    val cond = sLogs.filter { it.status.countsInTotal }.sumOf { it.weight }
                    val pct = if (cond > 0) (att * 100f / cond) else 100f
                    if (cond > 0 && pct < sub.targetPercentage + 2f) {
                        "${sub.name} (${String.format(Locale.ENGLISH, "%.0f%%", pct)})"
                    } else null
                }.distinct()

                val firstSlot = todaySlots.firstOrNull()
                val title = if (todaySlots.isEmpty()) {
                    "Morning Glance"
                } else {
                    "Today • ${todaySlots.size} ${if (todaySlots.size == 1) "class" else "classes"} (Starts ${firstSlot?.startTime})"
                }
                val subjectNames = todaySlots.mapNotNull { subjectMap[it.subjectId]?.name }.distinct()
                val body = when {
                    todaySlots.isEmpty() -> "No classes scheduled today — enjoy your off-day."
                    borderlineNames.isNotEmpty() -> "${subjectNames.joinToString(", ")}. Keep an eye on ${borderlineNames.joinToString(", ")}."
                    else -> "${subjectNames.joinToString(", ")}. Everything is safely above target — have a good day."
                }

                val notif = NotificationCompat.Builder(context, channelId)
                    .setSmallIcon(R.mipmap.ic_launcher_round)
                    .setColor(0xFF6366F1.toInt())
                    .setContentTitle(title)
                    .setContentText(body)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                    .setContentIntent(openPi)
                    .setAutoCancel(true)
                    .build()
                mgr.notify(102, notif)
            } else {
                val unmarkedSlots = todaySlots.filter { sl ->
                    val baseStart = sl.startTime.substringBefore(" -").trim()
                    todayLogs.none {
                        it.subjectId == sl.subjectId &&
                            (it.timeSlot == sl.startTime || it.timeSlot.startsWith(baseStart))
                    }
                }
                if (!isPreview && unmarkedSlots.isEmpty()) return

                val names = unmarkedSlots.mapNotNull { subjectMap[it.subjectId]?.name }.distinct()
                val title = if (unmarkedSlots.isNotEmpty()) {
                    "${unmarkedSlots.size} ${if (unmarkedSlots.size == 1) "class" else "classes"} left unmarked today"
                } else {
                    "All classes logged for today"
                }
                val body = if (names.isNotEmpty()) {
                    "${names.joinToString(", ")} • Tap below to wrap up in one second."
                } else {
                    "Zero pending logs — your attendance is completely up to date."
                }

                val builder = NotificationCompat.Builder(context, channelId)
                    .setSmallIcon(R.mipmap.ic_launcher_round)
                    .setColor(0xFF6366F1.toInt())
                    .setContentTitle(title)
                    .setContentText(body)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                    .setContentIntent(openPi)
                    .setAutoCancel(true)

                if (unmarkedSlots.isNotEmpty()) {
                    val markAllIntent = Intent(context, AttendanceActionReceiver::class.java).apply {
                        action = AttendanceActionReceiver.ACTION_MARK_ALL_TODAY
                        putExtra("notifId", 101)
                    }
                    val markAllPi = PendingIntent.getBroadcast(
                        context,
                        10199,
                        markAllIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    builder.addAction(0, "✓ Attended All", markAllPi)
                    builder.addAction(0, "Review", openPi)
                }

                mgr.notify(101, builder.build())
            }
        }

        fun scheduleAllReminders(context: Context, forceUpdate: Boolean = false) {
            // Cancel legacy WorkManager periodic jobs so only exact AlarmManager runs
            runCatching {
                val wm = androidx.work.WorkManager.getInstance(context)
                wm.cancelUniqueWork("daily_morning_briefing")
                wm.cancelUniqueWork("daily_attendance_reminder")
            }
            val prefs = context.getSharedPreferences("attendease_prefs", Context.MODE_PRIVATE)
            val morningEnabled = prefs.getBoolean("morning_briefing_enabled", true)
            val eveningEnabled = prefs.getBoolean("evening_reminder_enabled", true)
            val mHour = prefs.getInt("morning_hour", 8)
            val mMin = prefs.getInt("morning_minute", 0)
            val eHour = prefs.getInt("evening_hour", 19)
            val eMin = prefs.getInt("evening_minute", 0)

            if (morningEnabled) scheduleExactAlarm(context, "MORNING", mHour, mMin, REQ_MORNING)
            else cancelExactAlarm(context, "MORNING", REQ_MORNING)

            if (eveningEnabled) scheduleExactAlarm(context, "EVENING", eHour, eMin, REQ_EVENING)
            else cancelExactAlarm(context, "EVENING", REQ_EVENING)
        }

        private fun buildAlarmPendingIntent(context: Context, mode: String, reqCode: Int): PendingIntent {
            val intent = Intent(context, AttendanceActionReceiver::class.java).apply {
                action = ACTION_EXACT_REMINDER
                putExtra("mode", mode)
            }
            return PendingIntent.getBroadcast(
                context,
                reqCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        fun cancelExactAlarm(context: Context, mode: String, reqCode: Int) {
            val alarmMgr = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            alarmMgr.cancel(buildAlarmPendingIntent(context, mode, reqCode))
        }

        fun hasExactAlarmPermission(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
            val alarmMgr = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            return alarmMgr.canScheduleExactAlarms()
        }

        private fun scheduleExactAlarm(context: Context, mode: String, hour: Int, minute: Int, reqCode: Int) {
            runCatching {
                val alarmMgr = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
                val now = ZonedDateTime.now(ZoneId.systemDefault())
                var target = now.withHour(hour).withMinute(minute).withSecond(0).withNano(0)
                if (!now.isBefore(target)) target = target.plusDays(1)
                val triggerAtMillis = target.toInstant().toEpochMilli()
                val pi = buildAlarmPendingIntent(context, mode, reqCode)

                if (hasExactAlarmPermission(context)) {
                    val showIntent = Intent(context, MainActivity::class.java)
                    val showPi = PendingIntent.getActivity(
                        context,
                        reqCode + 50,
                        showIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    alarmMgr.setAlarmClock(AlarmManager.AlarmClockInfo(triggerAtMillis, showPi), pi)
                } else {
                    alarmMgr.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
                }
            }
        }
    }
}
