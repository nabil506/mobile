package com.example.student_task_manager.util

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.student_task_manager.BerandaActivity
import com.example.student_task_manager.DaftarTugasActivity
import com.example.student_task_manager.DetailTugasActivity
import com.example.student_task_manager.KalenderActivity
import com.example.student_task_manager.LoginActivity
import com.example.student_task_manager.PengaturanActivity
import com.example.student_task_manager.R
import com.example.student_task_manager.TambahTugasActivity
import com.example.student_task_manager.data.TaskRepository
import com.example.student_task_manager.model.AppThemeMode
import com.example.student_task_manager.model.TaskStatus
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.floatingactionbutton.FloatingActionButton
import java.time.LocalDate

object NavigationHelper {

    fun applySavedTheme(mode: AppThemeMode) {
        val nightMode = when (mode) {
            AppThemeMode.LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
            AppThemeMode.DARK -> AppCompatDelegate.MODE_NIGHT_YES
            AppThemeMode.SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }
        if (AppCompatDelegate.getDefaultNightMode() != nightMode) {
            AppCompatDelegate.setDefaultNightMode(nightMode)
        }
    }

    fun applySystemBarInsets(rootView: View) {
        ViewCompat.setOnApplyWindowInsetsListener(rootView) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }
    }

    fun setupBottomNavigation(
        activity: AppCompatActivity,
        currentMenuId: Int
    ) {
        val bottomNav = activity.findViewById<BottomNavigationView>(R.id.bottomNavigation)
        val fabAddTask = activity.findViewById<FloatingActionButton>(R.id.fabAddTask)
        bottomNav.selectedItemId = currentMenuId
        bottomNav.setOnItemSelectedListener { item ->
            if (item.itemId == currentMenuId) return@setOnItemSelectedListener true
            val targetClass = when (item.itemId) {
                R.id.nav_beranda -> BerandaActivity::class.java
                R.id.nav_tugas -> DaftarTugasActivity::class.java
                R.id.nav_kalender -> KalenderActivity::class.java
                R.id.nav_pengaturan -> PengaturanActivity::class.java
                else -> return@setOnItemSelectedListener false
            }
            val intent = Intent(activity, targetClass).apply {
                addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            }
            activity.startActivity(intent)
            disableTransition(activity)
            true
        }

        fabAddTask.setOnClickListener {
            openTambahTugas(activity)
        }
    }

    fun openBeranda(activity: Activity) {
        val intent = Intent(activity, BerandaActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        }
        activity.startActivity(intent)
        disableTransition(activity)
    }

    fun openBerandaFresh(activity: Activity) {
        val intent = Intent(activity, BerandaActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        activity.startActivity(intent)
    }

    fun openLoginFresh(activity: Activity) {
        val intent = Intent(activity, LoginActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        activity.startActivity(intent)
    }

    fun openDaftarTugas(activity: Activity, statusFilter: TaskStatus? = null) {
        val intent = Intent(activity, DaftarTugasActivity::class.java).apply {
            if (statusFilter != null) {
                putExtra(DaftarTugasActivity.EXTRA_STATUS_FILTER, statusFilter.name)
            }
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        }
        activity.startActivity(intent)
        disableTransition(activity)
    }

    fun openPengaturan(activity: Activity) {
        val intent = Intent(activity, PengaturanActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        }
        activity.startActivity(intent)
        disableTransition(activity)
    }

    fun openTambahTugas(context: Context) {
        context.startActivity(Intent(context, TambahTugasActivity::class.java))
    }

    fun openEditTugas(context: Context, taskId: String) {
        val intent = Intent(context, TambahTugasActivity::class.java).apply {
            putExtra(TambahTugasActivity.EXTRA_TASK_ID, taskId)
        }
        context.startActivity(intent)
    }

    fun openDetailTugas(context: Context, taskId: String) {
        val intent = Intent(context, DetailTugasActivity::class.java).apply {
            putExtra(DetailTugasActivity.EXTRA_TASK_ID, taskId)
        }
        context.startActivity(intent)
    }

    fun showNotificationsDialog(context: Context) {
        val today = LocalDate.now()
        val upcoming = TaskRepository.getAllTasks()
            .filter { it.status != TaskStatus.COMPLETED && !it.dueDate.isBefore(today) }
            .sortedBy { it.dueDate }
            .take(4)

        val message = if (upcoming.isEmpty()) {
            "Semua tugasmu sudah tuntas! Tidak ada pengingat mendesak saat ini."
        } else {
            upcoming.joinToString("\n\n") { task ->
                val badge = DateFormatterHelper.formatCountdownBadge(task.dueDate, today)
                "• ${task.title}\n  ${task.courseName} — $badge (${task.dueTime} WIB)"
            }
        }

        MaterialAlertDialogBuilder(context)
            .setTitle("Pengingat Deadline")
            .setMessage(message)
            .setPositiveButton("Tutup", null)
            .show()
    }

    fun hasLocalNetworkPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.CINNAMON_BUN) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_LOCAL_NETWORK
        ) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * Registers a reusable runtime permission gate for Android 17+ local network access.
     */
    fun registerLocalNetworkGate(
        activity: AppCompatActivity
    ): ((() -> Unit) -> Unit) {
        var pendingAction: (() -> Unit)? = null
        val launcher = activity.registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            val action = pendingAction
            pendingAction = null
            if (granted) {
                action?.invoke()
            } else {
                Toast.makeText(
                    activity,
                    "Izin akses jaringan lokal diperlukan untuk terhubung ke server API lokal.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
        return { action ->
            if (hasLocalNetworkPermission(activity)) {
                action()
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN) {
                pendingAction = action
                launcher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
            } else {
                action()
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun disableTransition(activity: Activity) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            activity.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_OPEN, 0, 0)
        } else {
            activity.overridePendingTransition(0, 0)
        }
    }
}
