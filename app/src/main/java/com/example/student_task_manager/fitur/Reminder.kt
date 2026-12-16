package com.example.student_task_manager.fitur

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.student_task_manager.model.TaskItem
import com.example.student_task_manager.model.TaskStatus
import com.example.student_task_manager.network.reminderMinutesFromLabel
import com.example.student_task_manager.util.DateFormatterHelper
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/**
 * ============================================================================
 * FITUR REMINDER (PENJADWALAN & WORKER LATAR BELAKANG)
 * ============================================================================
 *
 * Berisi penjadwal (`Reminder`) dan pekerja latar belakang (`DeadlineReminderWorker`).
 *
 * Cara Kerja Fitur Reminder:
 * 1. Penjadwalan (`Reminder.syncAll` & `Reminder.scheduleTaskReminder`):
 *    - Setiap kali data tugas disinkronkan, diubah, atau preferensi pengingat disimpan,
 *      `Reminder` menghitung waktu tunda = `(deadline - offsetMenit) - waktuSekarang`.
 *    - Memasang `OneTimeWorkRequest` unik per tugas (`task_reminder_<id>`) dengan kebijakan
 *      `REPLACE` sehingga jadwal lama otomatis tergantikan saat deadline diubah.
 *    - Juga memasang `PeriodicWorkRequest` setiap 12 jam untuk ringkasan tugas harian.
 *    - Fitur uji coba cepat (`scheduleInstantTestReminder`) menjadwalkan pengingat dalam 2 detik.
 *
 * 2. Eksekusi Latar Belakang (`DeadlineReminderWorker.doWork`):
 *    - Berjalan di latar belakang melalui `WorkManager` meskipun aplikasi sudah ditutup.
 *    - Memastikan `Memory.init(applicationContext)` berjalan dulu agar data lokal & token siap.
 *    - Mengecek status tugas dan preferensi, lalu memanggil `Notifikasi.showTaskReminderNotification()`
 *      dan mencatat log ke MySQL lewat `Notifikasi.recordTriggeredNotificationBlocking()`.
 */
object Reminder {

    private const val DAILY_SUMMARY_WORK_NAME = "daily_deadline_summary_work"
    private const val TASK_WORK_PREFIX = "task_reminder_"
    private const val TEST_WORK_NAME = "task_reminder_instant_test"

    /** Menyelaraskan seluruh jadwal pengingat (ringkasan harian + semua tugas aktif). */
    fun syncAll(context: Context) {
        val appContext = context.applicationContext
        Notifikasi.ensureChannel(appContext)
        val workManager = WorkManager.getInstance(appContext)
        val prefs = Memory.getAppPreferences()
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

        val tasks = Memory.getAllTasks()
        tasks.forEach { task ->
            if (prefs.deadlineReminder && task.reminderEnabled && task.status != TaskStatus.COMPLETED) {
                scheduleTaskReminder(appContext, task, defaultOffsetMinutes)
            } else {
                cancelTaskReminder(appContext, task.id)
            }
        }
    }

    /** Menjadwalkan pengingat satu tugas berdasarkan deadline dan offset pengingatnya. */
    fun scheduleTaskReminder(
        context: Context,
        task: TaskItem,
        defaultOffsetMinutes: Int = 1440
    ) {
        val appContext = context.applicationContext
        Notifikasi.ensureChannel(appContext)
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

    /** Menjadwalkan pengingat uji coba instan (delay 2 detik) untuk demo dari Detail Tugas / Pengaturan. */
    fun scheduleInstantTestReminder(context: Context, taskId: String? = null) {
        val appContext = context.applicationContext
        Notifikasi.ensureChannel(appContext)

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

    /** Menghitung selisih milidetik menuju waktu pemicu; mengembalikan null bila deadline lewat > 24 jam. */
    internal fun calculateReminderDelayMillis(
        dueDateTime: LocalDateTime,
        offsetMinutes: Int,
        now: LocalDateTime
    ): Long? {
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

/**
 * Worker latar belakang WorkManager yang bangun saat jadwal pengingat tiba,
 * menampilkan notifikasi Android, dan mencatat riwayat ke server PHP/MySQL.
 */
class DeadlineReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        Memory.init(applicationContext)

        val isSummary = inputData.getBoolean(KEY_IS_SUMMARY, false)
        val isTest = inputData.getBoolean(KEY_IS_TEST, false)
        val taskId = inputData.getString(KEY_TASK_ID)
        val prefs = Memory.getAppPreferences()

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
        val task = Memory.getTaskById(taskId) ?: return
        if (!isTest && (task.status == TaskStatus.COMPLETED || !task.reminderEnabled)) {
            return
        }
        val prefs = Memory.getAppPreferences()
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
        Notifikasi.showTaskReminderNotification(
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
        Notifikasi.recordTriggeredNotificationBlocking(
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
        val activeTasks = Memory.getAllTasks()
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

        Notifikasi.showTaskReminderNotification(
            context = applicationContext,
            taskId = firstTask?.id,
            title = title,
            message = message,
            notificationId = SUMMARY_NOTIFICATION_ID
        )

        val nowStr = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
        Notifikasi.recordTriggeredNotificationBlocking(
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
