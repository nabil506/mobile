package com.example.student_task_manager.worker

import android.content.Context
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.example.student_task_manager.data.TaskRepository
import com.example.student_task_manager.model.TaskItem
import com.example.student_task_manager.model.TaskStatus
import com.example.student_task_manager.network.reminderMinutesFromLabel
import com.example.student_task_manager.util.NotificationHelper
import java.time.Duration
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

object ReminderScheduler {

    private const val DAILY_SUMMARY_WORK_NAME = "daily_deadline_summary_work"
    private const val TASK_WORK_PREFIX = "task_reminder_"
    private const val TEST_WORK_NAME = "task_reminder_instant_test"

    fun syncAll(context: Context) {
        val appContext = context.applicationContext
        NotificationHelper.ensureChannel(appContext)
        val workManager = WorkManager.getInstance(appContext)
        val prefs = TaskRepository.getAppPreferences()
        val defaultOffsetMinutes = reminderMinutesFromLabel(prefs.reminderInterval)

        if (prefs.dailySummary) {
            val summaryData = Data.Builder()
                .putBoolean(DeadlineReminderWorker.KEY_IS_SUMMARY, true)
                .build()
            val periodic = PeriodicWorkRequestBuilder<DeadlineReminderWorker>(12, TimeUnit.HOURS)
                .setInputData(summaryData)
                .setInitialDelay(12, TimeUnit.HOURS)
                .build()
            workManager.enqueueUniquePeriodicWork(
                DAILY_SUMMARY_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                periodic
            )
        } else {
            workManager.cancelUniqueWork(DAILY_SUMMARY_WORK_NAME)
        }

        val tasks = TaskRepository.getAllTasks()
        tasks.forEach { task ->
            if (prefs.deadlineReminder && task.reminderEnabled && task.status != TaskStatus.COMPLETED) {
                scheduleTaskReminder(appContext, task, defaultOffsetMinutes)
            } else {
                cancelTaskReminder(appContext, task.id)
            }
        }
    }

    fun scheduleTaskReminder(
        context: Context,
        task: TaskItem,
        defaultOffsetMinutes: Int = 1440
    ) {
        val appContext = context.applicationContext
        NotificationHelper.ensureChannel(appContext)
        val workManager = WorkManager.getInstance(appContext)

        if (task.status == TaskStatus.COMPLETED || !task.reminderEnabled) {
            cancelTaskReminder(appContext, task.id)
            return
        }

        val offsetMinutes = (task.reminderOffsetMinutes ?: defaultOffsetMinutes).coerceAtLeast(1)
        val delayMillis = calculateReminderDelayMillis(
            dueDateTime = combineDueDateTime(task),
            offsetMinutes = offsetMinutes,
            now = LocalDateTime.now()
        ) ?: run {
            cancelTaskReminder(appContext, task.id)
            return
        }

        val data = Data.Builder()
            .putString(DeadlineReminderWorker.KEY_TASK_ID, task.id)
            .putBoolean(DeadlineReminderWorker.KEY_IS_TEST, false)
            .build()

        val request = OneTimeWorkRequestBuilder<DeadlineReminderWorker>()
            .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
            .setInputData(data)
            .build()

        workManager.enqueueUniqueWork(
            "$TASK_WORK_PREFIX${task.id}",
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun cancelTaskReminder(context: Context, taskId: String) {
        WorkManager.getInstance(context.applicationContext)
            .cancelUniqueWork("$TASK_WORK_PREFIX$taskId")
    }

    fun scheduleInstantTestReminder(context: Context, taskId: String? = null) {
        val appContext = context.applicationContext
        NotificationHelper.ensureChannel(appContext)

        val builder = Data.Builder()
            .putBoolean(DeadlineReminderWorker.KEY_IS_TEST, true)
        if (!taskId.isNullOrBlank()) {
            builder.putString(DeadlineReminderWorker.KEY_TASK_ID, taskId)
        } else {
            builder.putBoolean(DeadlineReminderWorker.KEY_IS_SUMMARY, true)
        }

        val request = OneTimeWorkRequestBuilder<DeadlineReminderWorker>()
            .setInitialDelay(2, TimeUnit.SECONDS)
            .setInputData(builder.build())
            .build()

        WorkManager.getInstance(appContext).enqueueUniqueWork(
            TEST_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    internal fun calculateReminderDelayMillis(
        dueDateTime: LocalDateTime,
        offsetMinutes: Int,
        now: LocalDateTime
    ): Long? {
        // Jangan jadwalkan pengingat otomatis untuk deadline yang sudah lewat lebih dari 24 jam
        if (dueDateTime.plusHours(24).isBefore(now)) {
            return null
        }
        val triggerAt = dueDateTime.minusMinutes(offsetMinutes.toLong())
        val diffMillis = Duration.between(now, triggerAt).toMillis()
        return if (diffMillis > 5_000L) diffMillis else 5_000L
    }

    private fun combineDueDateTime(task: TaskItem): LocalDateTime {
        val parts = task.dueTime.trim().split(":")
        val hour = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: 23
        val minute = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: 59
        return task.dueDate.atTime(hour, minute)
    }
}
