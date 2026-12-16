package com.example.student_task_manager.fitur

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.result.ActivityResultLauncher
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.student_task_manager.BerandaActivity
import com.example.student_task_manager.DetailTugasActivity
import com.example.student_task_manager.R
import com.example.student_task_manager.model.NotificationItem
import com.example.student_task_manager.model.TaskStatus
import com.example.student_task_manager.network.ApiClient
import com.example.student_task_manager.network.CreateNotificationRequest
import com.example.student_task_manager.network.toDomain
import com.example.student_task_manager.util.DateFormatterHelper
import com.example.student_task_manager.util.PermissionHelper
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * ============================================================================
 * FITUR NOTIFIKASI (IZIN, POP-UP SISTEM, DIALOG LONCENG, & SINKRONISASI API)
 * ============================================================================
 *
 * File ini mengurus semua aspek tampilan & riwayat notifikasi (berpasangan dengan
 * `Reminder.kt` yang bertugas menjadwalkan waktunya):
 *
 * 1. Izin Runtime (`POST_NOTIFICATIONS` pada Android 13+ / API 33+):
 *    - `requestNotificationWithRationale()` menampilkan dialog alasan sebelum dialog sistem.
 *    - Jika ditolak, `handleNotificationDenied()` menawarkan buka Pengaturan Notifikasi,
 *      tetapi aplikasi tetap berjalan dan riwayat pengingat tetap tercatat di server.
 *
 * 2. Notifikasi Sistem (`showTaskReminderNotification`):
 *    - Membuat NotificationChannel `"deadline_reminders_channel"` (Android 8+).
 *    - Memasang `PendingIntent` agar saat notifikasi diketuk langsung membuka `DetailTugasActivity`
 *      untuk tugas yang bersangkutan (atau `BerandaActivity` bila pengingat ringkasan umum).
 *
 * 3. Dialog Ikon Lonceng & Sinkronisasi MySQL:
 *    - `showNotificationsDialog()` menampilkan riwayat notifikasi dari server dan daftar
 *      deadline terdekat saat ikon lonceng ditekan di header.
 *    - `fetchNotifications()`, `markAllNotificationsRead()`, dan `recordTriggeredNotificationBlocking()`
 *      terhubung ke `NotificationController.php` (`/notifications`).
 */
object Notifikasi {

    const val CHANNEL_ID = "deadline_reminders_channel"
    private const val CHANNEL_NAME = "Pengingat Deadline Tugas"
    private const val CHANNEL_DESC = "Notifikasi pengingat batas waktu dan ringkasan tugas kuliah"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // =========================================================================
    // 1. IZIN NOTIFIKASI (ANDROID 13+)
    // =========================================================================

    fun hasNotificationPermission(activity: AppCompatActivity): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            activity,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    /** Meminta izin notifikasi dengan dialog penjelasan kegunaan terlebih dahulu. */
    fun requestNotificationWithRationale(
        activity: AppCompatActivity,
        launcher: ActivityResultLauncher<String>,
        onAlreadyGranted: () -> Unit,
        onContinueWithoutPermission: (() -> Unit)? = null
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || hasNotificationPermission(activity)) {
            onAlreadyGranted()
            return
        }

        MaterialAlertDialogBuilder(activity)
            .setTitle("Izin Notifikasi Diperlukan")
            .setMessage(
                "Notifikasi dipakai oleh pengingat latar belakang (WorkManager) untuk mengingatkan " +
                    "tenggat waktu tugas kuliahmu tepat waktu. Jika ditolak, data tugas tetap tersimpan normal."
            )
            .setPositiveButton("Izinkan Notifikasi") { _, _ ->
                launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            .setNegativeButton("Tetap Lanjut") { _, _ ->
                onContinueWithoutPermission?.invoke()
            }
            .show()
    }

    /** Menangani penolakan izin notifikasi tanpa menghentikan fungsi utama aplikasi. */
    fun handleNotificationDenied(
        activity: AppCompatActivity,
        onContinueWithoutPermission: (() -> Unit)? = null
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            onContinueWithoutPermission?.invoke()
            return
        }

        val canAskAgain = ActivityCompat.shouldShowRequestPermissionRationale(
            activity,
            Manifest.permission.POST_NOTIFICATIONS
        )
        val message = if (canAskAgain) {
            "Izin notifikasi ditolak. Pengingat tetap disimpan ke server dan riwayat notifikasi bisa dilihat di ikon lonceng."
        } else {
            "Izin notifikasi dimatikan di sistem. Aktifkan melalui Pengaturan agar notifikasi pengingat deadline dapat muncul."
        }

        MaterialAlertDialogBuilder(activity)
            .setTitle("Notifikasi Belum Diizinkan")
            .setMessage(message)
            .setPositiveButton("Buka Pengaturan") { _, _ ->
                PermissionHelper.openNotificationSettings(activity)
            }
            .setNegativeButton("Lanjutkan") { _, _ ->
                onContinueWithoutPermission?.invoke()
            }
            .show()
    }

    // =========================================================================
    // 2. CHANNEL & TAMPILAN NOTIFIKASI ANDROID
    // =========================================================================

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = CHANNEL_DESC
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    fun canPostNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    /** Memunculkan notifikasi Android dengan PendingIntent langsung ke DetailTugasActivity. */
    fun showTaskReminderNotification(
        context: Context,
        taskId: String?,
        title: String,
        message: String,
        notificationId: Int
    ): Boolean {
        ensureChannel(context)
        if (!canPostNotifications(context)) {
            return false
        }

        val targetIntent = if (!taskId.isNullOrBlank()) {
            Intent(context, DetailTugasActivity::class.java).apply {
                putExtra(DetailTugasActivity.EXTRA_TASK_ID, taskId)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
        } else {
            Intent(context, BerandaActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            targetIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_bell)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        return try {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    // =========================================================================
    // 3. DIALOG LONCENG & SINKRONISASI KE SERVER PHP/MYSQL
    // =========================================================================

    /** Menampilkan dialog berisi riwayat notifikasi dari server dan daftar deadline terdekat. */
    fun showNotificationsDialog(context: Context) {
        fetchNotifications()

        val today = LocalDate.now()
        val serverNotifs = Memory.getNotifications().take(5)
        val upcoming = Memory.getAllTasks()
            .filter { it.status != TaskStatus.COMPLETED && !it.dueDate.isBefore(today) }
            .sortedBy { it.dueDate }
            .take(4)

        val sections = mutableListOf<String>()
        if (serverNotifs.isNotEmpty()) {
            val historyText = serverNotifs.joinToString("\n\n") { n ->
                val unreadDot = if (n.isRead) "○" else "●"
                "$unreadDot ${n.title}\n  ${n.message}"
            }
            sections.add("Riwayat Pengingat (Server):\n\n$historyText")
        }

        if (upcoming.isNotEmpty()) {
            val upcomingText = upcoming.joinToString("\n\n") { task ->
                val badge = DateFormatterHelper.formatCountdownBadge(task.dueDate, today)
                "• ${task.title}\n  ${task.courseName} — $badge (${task.dueTime} WIB)"
            }
            sections.add("Deadline Mendatang:\n\n$upcomingText")
        }

        val message = if (sections.isEmpty()) {
            "Semua tugasmu sudah tuntas! Tidak ada pengingat mendesak saat ini."
        } else {
            sections.joinToString("\n\n────────────────\n\n")
        }

        val builder = MaterialAlertDialogBuilder(context)
            .setTitle("Pengingat Deadline")
            .setMessage(message)
            .setPositiveButton("Tutup", null)

        if (serverNotifs.any { !it.isRead }) {
            builder.setNeutralButton("Tandai Dibaca") { _, _ ->
                markAllNotificationsRead()
            }
        }
        builder.show()
    }

    /** Mengambil riwayat notifikasi terbaru dari server (`GET /notifications`). */
    fun fetchNotifications(onResult: ((Result<List<NotificationItem>>) -> Unit)? = null) {
        scope.launch {
            val result = runCatching {
                val response = ApiClient.service.getNotifications(limit = 30)
                if (!response.isSuccessful) {
                    throw IllegalStateException(Token.parseApiError(response))
                }
                response.body().orEmpty().map { it.toDomain() }
            }

            withContext(Dispatchers.Main) {
                result.onSuccess { list ->
                    Memory.notifications.clear()
                    Memory.notifications.addAll(list)
                    Memory.saveNotifications()
                    Memory.notifyListeners()
                    onResult?.invoke(Result.success(list))
                }.onFailure { error ->
                    onResult?.invoke(Result.failure(error))
                }
            }
        }
    }

    /** Menandai semua notifikasi milik user sebagai sudah dibaca (`PATCH /notifications/read?id=all`). */
    fun markAllNotificationsRead(onResult: ((Result<Int>) -> Unit)? = null) {
        scope.launch {
            val result = runCatching {
                val response = ApiClient.service.markNotificationRead("all")
                if (!response.isSuccessful) {
                    throw IllegalStateException(Token.parseApiError(response))
                }
                response.body()?.jumlah_diperbarui ?: 0
            }

            withContext(Dispatchers.Main) {
                result.onSuccess { updatedCount ->
                    val updated = Memory.notifications.map { it.copy(isRead = true) }
                    Memory.notifications.clear()
                    Memory.notifications.addAll(updated)
                    Memory.saveNotifications()
                    Memory.notifyListeners()
                    onResult?.invoke(Result.success(updatedCount))
                }.onFailure { error ->
                    onResult?.invoke(Result.failure(error))
                }
            }
        }
    }

    /** Dipanggil oleh `DeadlineReminderWorker` saat pengingat berbunyi untuk mencatat log ke MySQL. */
    suspend fun recordTriggeredNotificationBlocking(
        taskId: Int?,
        type: String,
        title: String,
        message: String,
        scheduledAt: String? = null,
        sentAt: String? = null
    ) {
        if (!Login.isLoggedIn()) return
        runCatching {
            val response = ApiClient.service.createNotification(
                CreateNotificationRequest(
                    task_id = taskId,
                    tipe = type,
                    judul = title,
                    pesan = message,
                    dijadwalkan_at = scheduledAt,
                    terkirim_at = sentAt
                )
            )
            if (response.isSuccessful) {
                response.body()?.toDomain()?.let { saved ->
                    withContext(Dispatchers.Main) {
                        Memory.notifications.removeAll { it.id == saved.id }
                        Memory.notifications.add(0, saved)
                        Memory.saveNotifications()
                        Memory.notifyListeners()
                    }
                }
            }
        }
    }
}
