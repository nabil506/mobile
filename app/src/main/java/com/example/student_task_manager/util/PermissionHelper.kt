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

/**
 * Helper izin jaringan lokal (Android 17+) dan pembuka halaman Pengaturan sistem.
 * (Izin kamera ada di `fitur/Kamera.kt`, izin notifikasi ada di `fitur/Notifikasi.kt`.)
 */
object PermissionHelper {

    fun hasLocalNetworkPermission(activity: AppCompatActivity): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.CINNAMON_BUN) return true
        return ContextCompat.checkSelfPermission(
            activity,
            Manifest.permission.ACCESS_LOCAL_NETWORK
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun requestLocalNetworkWithRationale(
        activity: AppCompatActivity,
        launcher: ActivityResultLauncher<String>,
        onAlreadyGranted: () -> Unit,
        onCancelled: (() -> Unit)? = null
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.CINNAMON_BUN || hasLocalNetworkPermission(activity)) {
            onAlreadyGranted()
            return
        }

        MaterialAlertDialogBuilder(activity)
            .setTitle("Izin Jaringan Lokal Diperlukan")
            .setMessage(
                "Android 17 membatasi koneksi ke server lokal (seperti 10.0.2.2 atau IP Wi-Fi lokal) " +
                    "secara default. Izinkan akses jaringan lokal agar aplikasi dapat terhubung ke server API."
            )
            .setPositiveButton("Izinkan") { _, _ ->
                launcher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
            }
            .setNegativeButton("Batal") { _, _ ->
                onCancelled?.invoke()
            }
            .setOnCancelListener {
                onCancelled?.invoke()
            }
            .show()
    }

    fun handleLocalNetworkDenied(
        activity: AppCompatActivity,
        onDismiss: (() -> Unit)? = null
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.CINNAMON_BUN) {
            onDismiss?.invoke()
            return
        }

        val canAskAgain = ActivityCompat.shouldShowRequestPermissionRationale(
            activity,
            Manifest.permission.ACCESS_LOCAL_NETWORK
        )
        val message = if (canAskAgain) {
            "Izin jaringan lokal ditolak. Tanpa izin ini, aplikasi tidak dapat menghubungi server API lokal."
        } else {
            "Izin jaringan lokal ditolak permanen. Aktifkan izin melalui Pengaturan aplikasi agar aplikasi dapat terhubung ke server API."
        }

        MaterialAlertDialogBuilder(activity)
            .setTitle("Akses Jaringan Lokal Ditolak")
            .setMessage(message)
            .setPositiveButton("Buka Pengaturan") { _, _ ->
                openAppSettings(activity)
                onDismiss?.invoke()
            }
            .setNegativeButton("Tutup") { _, _ ->
                onDismiss?.invoke()
            }
            .setOnCancelListener {
                onDismiss?.invoke()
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
