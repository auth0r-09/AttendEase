package com.foss.attendease.utils

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.*
import kotlinx.coroutines.launch
import com.foss.attendease.MainActivity
import com.foss.attendease.data.AppDatabase
import com.foss.attendease.data.AttendanceStatus
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale
import java.util.concurrent.TimeUnit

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
            val channelId = "attendease_daily_log"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                mgr.createNotificationChannel(
                    NotificationChannel(
                        channelId,
                        "Smart Attendance Briefings",
                        NotificationManager.IMPORTANCE_DEFAULT
                    )
                )
            }

            val intent = Intent(context, MainActivity::class.java)
            val pi = PendingIntent.getActivity(context, mode.hashCode(), intent, PendingIntent.FLAG_IMMUTABLE)

            if (mode == "MORNING") {
                val atRiskNames = todaySlots.mapNotNull { slot ->
                    val sub = subjectMap[slot.subjectId] ?: return@mapNotNull null
                    val sLogs = allLogs.filter { it.subjectId == sub.id }
                    val att = sLogs.filter {
                        it.status == AttendanceStatus.PRESENT || it.status == AttendanceStatus.LATE || it.status == AttendanceStatus.SUBSTITUTE
                    }.sumOf { it.weight }
                    val cond = sLogs.filter { it.status != AttendanceStatus.CANCELLED }.sumOf { it.weight }
                    val pct = if (cond > 0) (att * 100f / cond) else 100f
                    if (cond > 0 && pct < sub.targetPercentage + 2f) {
                        "${sub.name} (${String.format(Locale.ENGLISH, "%.0f%%", pct)})"
                    } else null
                }.distinct()

                val firstSlot = todaySlots.firstOrNull()
                val firstSub = firstSlot?.let { subjectMap[it.subjectId]?.name } ?: "Classes"
                val title = if (todaySlots.isEmpty()) {
                    "AttendEase Morning Briefing"
                } else {
                    "Today: ${todaySlots.size} ${if (todaySlots.size == 1) "class" else "classes"} • Starts ${firstSlot?.startTime}"
                }
                val body = when {
                    atRiskNames.isNotEmpty() -> "⚠️ Watch target: ${atRiskNames.joinToString(", ")}. First up: $firstSub."
                    firstSlot != null -> "First up: $firstSub at ${firstSlot.startTime}${if (firstSlot.roomOrLab.isNotBlank()) " (${firstSlot.roomOrLab})" else ""}. All subjects safe!"
                    else -> "No classes scheduled today. Enjoy your off-day!"
                }

                val notif = NotificationCompat.Builder(context, channelId)
                    .setSmallIcon(android.R.drawable.ic_menu_today)
                    .setContentTitle(title)
                    .setContentText(body)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                    .setContentIntent(pi)
                    .setAutoCancel(true)
                    .build()
                mgr.notify(102, notif)
            } else {
                // EVENING: Only alert if unmarked slots remain today (unless previewed)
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
                    "${unmarkedSlots.size} unmarked ${if (unmarkedSlots.size == 1) "class" else "classes"} today"
                } else {
                    "All classes logged for today!"
                }
                val body = if (names.isNotEmpty()) {
                    "Pending: ${names.joinToString(", ")}. Tap to mark before midnight lock."
                } else {
                    "Zero pending logs — your attendance record is completely up to date."
                }

                val builder = NotificationCompat.Builder(context, channelId)
                    .setSmallIcon(android.R.drawable.ic_menu_today)
                    .setContentTitle(title)
                    .setContentText(body)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                    .setContentIntent(pi)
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
                    builder.addAction(0, "✓ Mark All Present", markAllPi)
                }

                mgr.notify(101, builder.build())
            }
        }

        fun scheduleAllReminders(context: Context, forceUpdate: Boolean = false) {
            val prefs = context.getSharedPreferences("attendease_prefs", Context.MODE_PRIVATE)
            val mHour = prefs.getInt("morning_hour", 8)
            val mMin = prefs.getInt("morning_minute", 0)
            val eHour = prefs.getInt("evening_hour", 19)
            val eMin = prefs.getInt("evening_minute", 0)
            scheduleAt(context, "MORNING", mHour, mMin, "daily_morning_briefing", forceUpdate)
            scheduleAt(context, "EVENING", eHour, eMin, "daily_attendance_reminder", forceUpdate)
        }

        private fun scheduleAt(context: Context, mode: String, hour: Int, minute: Int, uniqueName: String, forceUpdate: Boolean) {
            val now = LocalDateTime.now()
            var target = now.withHour(hour).withMinute(minute).withSecond(0)
            if (now.isAfter(target)) target = target.plusDays(1)
            val delay = Duration.between(now, target).toMinutes()

            val req = PeriodicWorkRequestBuilder<DailyReminderWorker>(24, TimeUnit.HOURS)
                .setInitialDelay(delay, TimeUnit.MINUTES)
                .setInputData(workDataOf("mode" to mode))
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                uniqueName,
                if (forceUpdate) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP,
                req
            )
        }
    }
}
