package com.example.student_task_manager.util

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.result.ActivityResultLauncher
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder

object PermissionHelper {

    // Disimpan di memori proses: otomatis reset saat aplikasi ditutup / HP restart,
    // sehingga setiap sesi baru aplikasi akan meminta konfirmasi izin lagi.
    private val sessionGrantedPermissions = mutableSetOf<String>()

    private fun hasSystemPermission(activity: AppCompatActivity, permission: String): Boolean {
        return ContextCompat.checkSelfPermission(
            activity,
            permission
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasCameraPermission(activity: AppCompatActivity): Boolean {
        return hasSystemPermission(activity, Manifest.permission.CAMERA) &&
            sessionGrantedPermissions.contains(Manifest.permission.CAMERA)
    }

    fun hasNotificationPermission(activity: AppCompatActivity): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return hasSystemPermission(activity, Manifest.permission.POST_NOTIFICATIONS) &&
            sessionGrantedPermissions.contains(Manifest.permission.POST_NOTIFICATIONS)
    }

    fun storageMediaPermission(): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_IMAGES
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
    }

    fun hasStorageMediaPermission(activity: AppCompatActivity): Boolean {
        val permission = storageMediaPermission()
        return hasSystemPermission(activity, permission) &&
            sessionGrantedPermissions.contains(permission)
    }

    private fun requestWithSessionRationale(
        activity: AppCompatActivity,
        permission: String,
        title: String,
        message: String,
        positiveLabel: String,
        negativeLabel: String,
        launcher: ActivityResultLauncher<String>,
        onAlreadyGranted: () -> Unit,
        onCancelled: (() -> Unit)? = null
    ) {
        val systemGranted = hasSystemPermission(activity, permission)
        if (systemGranted && sessionGrantedPermissions.contains(permission)) {
            onAlreadyGranted()
            return
        }

        MaterialAlertDialogBuilder(activity)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton(positiveLabel) { _, _ ->
                sessionGrantedPermissions.add(permission)
                if (systemGranted) {
                    onAlreadyGranted()
                } else {
                    launcher.launch(permission)
                }
            }
            .setNegativeButton(negativeLabel) { _, _ ->
                onCancelled?.invoke()
            }
            .show()
    }

    fun requestCameraWithRationale(
        activity: AppCompatActivity,
        launcher: ActivityResultLauncher<String>,
        onAlreadyGranted: () -> Unit,
        onCancelled: (() -> Unit)? = null
    ) {
        requestWithSessionRationale(
            activity = activity,
            permission = Manifest.permission.CAMERA,
            title = "Izin Kamera Diperlukan",
            message = "Kamera digunakan untuk memfoto catatan kuliah, papan tulis, atau bukti tugas " +
                "agar langsung terlampir pada tugas ini. Kamu tetap dapat menggunakan Galeri atau " +
                "fitur lain bila izin ditolak.",
            positiveLabel = "Izinkan Kamera",
            negativeLabel = "Nanti",
            launcher = launcher,
            onAlreadyGranted = onAlreadyGranted,
            onCancelled = onCancelled
        )
    }

    fun handleCameraDenied(
        activity: AppCompatActivity,
        onContinueWithoutCamera: (() -> Unit)? = null
    ) {
        val canAskAgain = ActivityCompat.shouldShowRequestPermissionRationale(
            activity,
            Manifest.permission.CAMERA
        )
        val message = if (canAskAgain) {
            "Izin kamera ditolak. Aplikasi tetap berjalan normal — kamu bisa memilih foto dari Galeri atau mengizinkan kamera nanti."
        } else {
            "Izin kamera ditolak permanen. Buka Pengaturan aplikasi untuk mengaktifkan akses Kamera, atau gunakan Galeri sebagai alternatif."
        }

        MaterialAlertDialogBuilder(activity)
            .setTitle("Akses Kamera Tidak Aktif")
            .setMessage(message)
            .setPositiveButton("Buka Pengaturan") { _, _ ->
                openAppSettings(activity)
            }
            .setNegativeButton("Lanjutkan Tanpa Kamera") { _, _ ->
                onContinueWithoutCamera?.invoke()
            }
            .show()
    }

    fun requestStorageMediaWithRationale(
        activity: AppCompatActivity,
        launcher: ActivityResultLauncher<String>,
        onAlreadyGranted: () -> Unit,
        onCancelled: (() -> Unit)? = null
    ) {
        requestWithSessionRationale(
            activity = activity,
            permission = storageMediaPermission(),
            title = "Izin Penyimpanan / Galeri Diperlukan",
            message = "Aplikasi membutuhkan izin akses memori/galeri untuk memilih foto dari perangkat Anda.",
            positiveLabel = "Izinkan",
            negativeLabel = "Nanti",
            launcher = launcher,
            onAlreadyGranted = onAlreadyGranted,
            onCancelled = onCancelled
        )
    }

    fun handleStorageMediaDenied(
        activity: AppCompatActivity,
        onContinueWithoutStorage: (() -> Unit)? = null
    ) {
        val canAskAgain = ActivityCompat.shouldShowRequestPermissionRationale(
            activity,
            storageMediaPermission()
        )
        val message = if (canAskAgain) {
            "Izin akses memori/galeri ditolak. Anda dapat mencoba lagi atau menggunakan kamera."
        } else {
            "Izin akses memori/galeri ditolak permanen. Buka Pengaturan aplikasi untuk mengaktifkan izin Foto/Penyimpanan."
        }

        MaterialAlertDialogBuilder(activity)
            .setTitle("Akses Memori / Galeri Tidak Aktif")
            .setMessage(message)
            .setPositiveButton("Buka Pengaturan") { _, _ ->
                openAppSettings(activity)
            }
            .setNegativeButton("Tutup") { _, _ ->
                onContinueWithoutStorage?.invoke()
            }
            .show()
    }

    fun requestNotificationWithRationale(
        activity: AppCompatActivity,
        launcher: ActivityResultLauncher<String>,
        onAlreadyGranted: () -> Unit,
        onContinueWithoutPermission: (() -> Unit)? = null
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            onAlreadyGranted()
            return
        }

        requestWithSessionRationale(
            activity = activity,
            permission = Manifest.permission.POST_NOTIFICATIONS,
            title = "Izin Notifikasi Diperlukan",
            message = "Notifikasi dipakai oleh pengingat latar belakang (WorkManager) untuk mengingatkan " +
                "tenggat waktu tugas kuliahmu tepat waktu. Jika ditolak, data tugas tetap tersimpan normal.",
            positiveLabel = "Izinkan Notifikasi",
            negativeLabel = "Tetap Lanjut",
            launcher = launcher,
            onAlreadyGranted = onAlreadyGranted,
            onCancelled = onContinueWithoutPermission
        )
    }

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
                openNotificationSettings(activity)
            }
            .setNegativeButton("Lanjutkan") { _, _ ->
                onContinueWithoutPermission?.invoke()
            }
            .show()
    }

    fun openAppSettings(activity: AppCompatActivity) {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", activity.packageName, null)
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        activity.startActivity(intent)
    }

    fun openNotificationSettings(activity: AppCompatActivity) {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName)
            }
        } else {
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", activity.packageName, null)
            )
        }
        activity.startActivity(intent)
    }
}
