package com.example.student_task_manager.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.student_task_manager.data.TaskRepository
import com.example.student_task_manager.model.TaskStatus
import com.example.student_task_manager.util.DateFormatterHelper
import com.example.student_task_manager.util.NotificationHelper
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

class DeadlineReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        TaskRepository.init(applicationContext)

        val isSummary = inputData.getBoolean(KEY_IS_SUMMARY, false)
        val isTest = inputData.getBoolean(KEY_IS_TEST, false)
        val taskId = inputData.getString(KEY_TASK_ID)
        val prefs = TaskRepository.getAppPreferences()

        if (isSummary) {
            if (!prefs.dailySummary && !isTest) return Result.success()
            handleSummaryReminder(isTest)
            return Result.success()
        }

        if (!taskId.isNullOrBlank()) {
            handleSingleTaskReminder(taskId, isTest)
            return Result.success()
        }

        handleSummaryReminder(isTest)
        return Result.success()
    }

    private suspend fun handleSingleTaskReminder(taskId: String, isTest: Boolean) {
        val task = TaskRepository.getTaskById(taskId) ?: return
        if (!isTest && (task.status == TaskStatus.COMPLETED || !task.reminderEnabled)) {
            return
        }
        val prefs = TaskRepository.getAppPreferences()
        if (!isTest && !prefs.deadlineReminder) {
            return
        }

        val today = LocalDate.now()
        val countdown = DateFormatterHelper.formatCountdownBadge(task.dueDate, today)
        val title = if (isTest) {
            "Pengingat Tugas • ${task.courseCode}"
        } else {
            "Deadline $countdown • ${task.courseCode}"
        }
        val message = "${task.title} (${task.courseName}) jatuh tempo pada " +
            "${DateFormatterHelper.formatShortDate(task.dueDate)} pukul ${task.dueTime} WIB."

        val notifId = task.id.hashCode() and 0x7FFFFFFF
        NotificationHelper.showTaskReminderNotification(
            context = applicationContext,
            taskId = task.id,
            title = title,
            message = message,
            notificationId = notifId
        )

        val tipe = when (task.effectiveReminderMinutes) {
            180 -> "deadline_3jam"
            1440 -> "deadline_h1"
            else -> "deadline_custom"
        }
        val nowStr = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
        TaskRepository.recordTriggeredNotificationBlocking(
            taskId = task.id.toIntOrNull(),
            type = tipe,
            title = title,
            message = message,
            scheduledAt = nowStr,
            sentAt = nowStr
        )
    }

    private suspend fun handleSummaryReminder(isTest: Boolean) {
        val today = LocalDate.now()
        val activeTasks = TaskRepository.getAllTasks()
            .filter { it.status != TaskStatus.COMPLETED }
            .sortedBy { it.dueDate }

        if (activeTasks.isEmpty() && !isTest) return

        val urgentCount = activeTasks.count { !it.dueDate.isAfter(today.plusDays(2)) }
        val firstTask = activeTasks.firstOrNull()
        val title = if (activeTasks.isEmpty()) {
            "Ringkasan Harian Tugas Kuliah"
        } else {
            "${activeTasks.size} Tugas Aktif ($urgentCount Mendesak)"
        }
        val message = if (firstTask != null) {
            "Terdekat: ${firstTask.title} (${firstTask.courseName}) — " +
                "${DateFormatterHelper.formatCountdownBadge(firstTask.dueDate, today)}."
        } else {
            "Semua tugasmu sudah tuntas! Tetap pertahankan ritme belajarmu."
        }

        NotificationHelper.showTaskReminderNotification(
            context = applicationContext,
            taskId = firstTask?.id,
            title = title,
            message = message,
            notificationId = SUMMARY_NOTIFICATION_ID
        )

        val nowStr = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
        TaskRepository.recordTriggeredNotificationBlocking(
            taskId = firstTask?.id?.toIntOrNull(),
            type = "ringkasan_harian",
            title = title,
            message = message,
            scheduledAt = nowStr,
            sentAt = nowStr
        )
    }

    companion object {
        const val KEY_TASK_ID = "task_id"
        const val KEY_IS_SUMMARY = "is_summary"
        const val KEY_IS_TEST = "is_test"
        private const val SUMMARY_NOTIFICATION_ID = 9001
    }
}
