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

    fun hasCameraPermission(activity: AppCompatActivity): Boolean {
        return ContextCompat.checkSelfPermission(
            activity,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasNotificationPermission(activity: AppCompatActivity): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            activity,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun requestCameraWithRationale(
        activity: AppCompatActivity,
        launcher: ActivityResultLauncher<String>,
        onAlreadyGranted: () -> Unit,
        onCancelled: (() -> Unit)? = null
    ) {
        if (hasCameraPermission(activity)) {
            onAlreadyGranted()
            return
        }

        if (ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.CAMERA)) {
            MaterialAlertDialogBuilder(activity)
                .setTitle("Izin Kamera Diperlukan")
                .setMessage(
                    "Kamera digunakan untuk memfoto catatan kuliah, papan tulis, atau bukti tugas " +
                        "agar langsung terlampir pada tugas ini. Kamu tetap dapat menggunakan Galeri atau " +
                        "fitur lain bila izin ditolak."
                )
                .setPositiveButton("Izinkan Kamera") { _, _ ->
                    launcher.launch(Manifest.permission.CAMERA)
                }
                .setNegativeButton("Nanti") { _, _ ->
                    onCancelled?.invoke()
                }
                .show()
        } else {
            launcher.launch(Manifest.permission.CAMERA)
        }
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

        if (ActivityCompat.shouldShowRequestPermissionRationale(
                activity,
                Manifest.permission.POST_NOTIFICATIONS
            )
        ) {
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
        } else {
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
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
