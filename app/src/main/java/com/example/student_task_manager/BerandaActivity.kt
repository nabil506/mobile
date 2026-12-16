package com.example.student_task_manager

import android.graphics.Typeface
import android.os.Bundle
import android.os.CountDownTimer
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.View
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.example.student_task_manager.data.TaskRepository
import com.example.student_task_manager.databinding.ActivityBerandaBinding
import com.example.student_task_manager.databinding.DialogPomodoroBinding
import com.example.student_task_manager.databinding.ItemHomeDeadlineBinding
import com.example.student_task_manager.model.TaskItem
import com.example.student_task_manager.model.TaskPriority
import com.example.student_task_manager.model.TaskStatus
import com.example.student_task_manager.util.DateFormatterHelper
import com.example.student_task_manager.util.NavigationHelper
import com.example.student_task_manager.util.PermissionHelper
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.time.LocalDate
import java.time.temporal.ChronoUnit

class BerandaActivity : AppCompatActivity() {

    private lateinit var binding: ActivityBerandaBinding
    private var localNetworkPrompted = false

    private val localNetworkPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            TaskRepository.syncFromServer()
        } else {
            PermissionHelper.handleLocalNetworkDenied(this)
        }
    }

    private val repoListener: () -> Unit = {
        renderDashboard()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        TaskRepository.init(applicationContext)
        NavigationHelper.applySavedTheme(TaskRepository.getAppPreferences().themeMode)

        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityBerandaBinding.inflate(layoutInflater)
        setContentView(binding.root)

        NavigationHelper.applySystemBarInsets(binding.rootBeranda)
        NavigationHelper.setupBottomNavigation(this, R.id.nav_beranda)

        val content = binding.contentBeranda
        content.btnNotifications.setOnClickListener {
            NavigationHelper.showNotificationsDialog(this)
        }
        content.imgAvatar.setOnClickListener {
            NavigationHelper.openPengaturan(this)
        }
        content.tvSeeAllDeadlines.setOnClickListener {
            NavigationHelper.openDaftarTugas(this, null)
        }
        content.cardStatusNotStarted.setOnClickListener {
            NavigationHelper.openDaftarTugas(this, TaskStatus.NOT_STARTED)
        }
        content.cardStatusInProgress.setOnClickListener {
            NavigationHelper.openDaftarTugas(this, TaskStatus.IN_PROGRESS)
        }
        content.cardStatusCompleted.setOnClickListener {
            NavigationHelper.openDaftarTugas(this, TaskStatus.COMPLETED)
        }
        content.cardModulKuliah.setOnClickListener {
            showModulDialog()
        }
        content.cardPomodoro.setOnClickListener {
            showPomodoroDialog()
        }

        TaskRepository.addListener(repoListener)
        renderDashboard()
    }

    override fun onResume() {
        super.onResume()
        findViewById<BottomNavigationView>(R.id.bottomNavigation).selectedItemId = R.id.nav_beranda
        renderDashboard()
        if (PermissionHelper.hasLocalNetworkPermission(this)) {
            TaskRepository.syncFromServer()
        } else if (!localNetworkPrompted) {
            localNetworkPrompted = true
            PermissionHelper.requestLocalNetworkWithRationale(
                activity = this,
                launcher = localNetworkPermissionLauncher,
                onAlreadyGranted = { TaskRepository.syncFromServer() }
            )
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        TaskRepository.removeListener(repoListener)
    }

    private fun renderDashboard() {
        val content = binding.contentBeranda
        val today = LocalDate.now()
        val allTasks = TaskRepository.getAllTasks()
        val profile = TaskRepository.getUserProfile()

        content.tvTodayDate.text = DateFormatterHelper.formatFullDateWithDay(today)
        content.tvSemesterPill.text = "Semester Ganjil"

        val firstName = profile.name.substringBefore(" ").ifBlank { "Mahasiswa" }
        content.tvGreeting.text = "Halo, $firstName! 👋"

        val dueThisWeek = allTasks.count { task ->
            task.status != TaskStatus.COMPLETED &&
                !task.dueDate.isBefore(today) &&
                ChronoUnit.DAYS.between(today, task.dueDate) <= 7
        }
        val highlightWord = "$dueThisWeek tugas"
        val fullSub = "Kamu memiliki $highlightWord dengan deadline minggu ini. Semangat belajar!"
        val spannable = SpannableString(fullSub)
        val startIdx = fullSub.indexOf(highlightWord)
        if (startIdx >= 0) {
            spannable.setSpan(
                ForegroundColorSpan(ContextCompat.getColor(this, R.color.primary_blue)),
                startIdx,
                startIdx + highlightWord.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            spannable.setSpan(
                StyleSpan(Typeface.BOLD),
                startIdx,
                startIdx + highlightWord.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        content.tvGreetingSub.text = spannable

        val total = allTasks.size
        val notStarted = allTasks.count { it.status == TaskStatus.NOT_STARTED }
        val inProgress = allTasks.count { it.status == TaskStatus.IN_PROGRESS }
        val completed = allTasks.count { it.status == TaskStatus.COMPLETED }
        val percent = if (total == 0) 0 else ((completed * 100f) / total).toInt()

        content.tvHeroTotalCount.text = total.toString()
        content.tvHeroPercent.text = "$percent% Tuntas"
        content.tvHeroProgressLabel.text = "$completed dari $total Tugas Terselesaikan"
        content.progressHero.progress = percent

        content.tvCountNotStarted.text = notStarted.toString()
        content.tvCountInProgress.text = inProgress.toString()
        content.tvCountCompleted.text = completed.toString()

        renderDeadlineCards(allTasks, today)
    }

    private fun renderDeadlineCards(allTasks: List<TaskItem>, today: LocalDate) {
        val container = binding.contentBeranda.containerDeadlines
        container.removeAllViews()

        val upcoming = allTasks
            .filter { it.status != TaskStatus.COMPLETED }
            .sortedBy { it.dueDate }
            .take(3)

        if (upcoming.isEmpty()) {
            val emptyBinding = ItemHomeDeadlineBinding.inflate(layoutInflater, container, false)
            emptyBinding.tvCourseBadge.text = "Semua Tuntas"
            emptyBinding.tvCountdownBadge.visibility = View.GONE
            emptyBinding.btnCheckToggle.visibility = View.GONE
            emptyBinding.tvTaskTitle.text = "Tidak ada deadline aktif saat ini"
            emptyBinding.tvTaskDescription.text = "Tekan tombol + di kanan bawah untuk menambahkan tugas kuliah baru."
            emptyBinding.tvDueDate.text = "Santai sejenak"
            emptyBinding.tvDueDate.setTextColor(ContextCompat.getColor(this, R.color.success_green))
            emptyBinding.imgDueIcon.setColorFilter(ContextCompat.getColor(this, R.color.success_green))
            emptyBinding.tvPriorityBadge.visibility = View.GONE
            emptyBinding.tvStatusBadge.visibility = View.GONE
            emptyBinding.viewAccentStripe.setBackgroundColor(ContextCompat.getColor(this, R.color.success_green))
            container.addView(emptyBinding.root)
            return
        }

        upcoming.forEach { task ->
            val itemBinding = ItemHomeDeadlineBinding.inflate(layoutInflater, container, false)
            itemBinding.tvCourseBadge.text = task.courseName
            itemBinding.tvTaskTitle.text = task.title
            itemBinding.tvTaskDescription.text = task.description.ifBlank { "Tidak ada deskripsi tambahan." }

            val daysLeft = ChronoUnit.DAYS.between(today, task.dueDate)
            itemBinding.tvCountdownBadge.text = DateFormatterHelper.formatCountdownBadge(task.dueDate, today)
            if (daysLeft <= 1) {
                itemBinding.tvCountdownBadge.setBackgroundResource(R.drawable.bg_pill_red)
                itemBinding.tvCountdownBadge.setTextColor(ContextCompat.getColor(this, R.color.danger_red))
                itemBinding.tvDueDate.setTextColor(ContextCompat.getColor(this, R.color.danger_red))
                itemBinding.imgDueIcon.setColorFilter(ContextCompat.getColor(this, R.color.danger_red))
                itemBinding.imgDueIcon.setImageResource(R.drawable.ic_clock)
            } else {
                itemBinding.tvCountdownBadge.setBackgroundResource(R.drawable.bg_pill_neutral)
                itemBinding.tvCountdownBadge.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
                itemBinding.tvDueDate.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
                itemBinding.imgDueIcon.setColorFilter(ContextCompat.getColor(this, R.color.text_muted))
                itemBinding.imgDueIcon.setImageResource(R.drawable.ic_nav_calendar)
            }

            itemBinding.tvDueDate.text = DateFormatterHelper.formatDueDisplayHome(task.dueDate, task.dueTime, today)

            val stripeColor = when (task.priority) {
                TaskPriority.HIGH -> R.color.danger_red
                TaskPriority.MEDIUM -> R.color.indigo_accent
                TaskPriority.LOW -> R.color.primary_blue
            }
            itemBinding.viewAccentStripe.setBackgroundColor(ContextCompat.getColor(this, stripeColor))

            itemBinding.tvPriorityBadge.text = task.priority.label
            when (task.priority) {
                TaskPriority.HIGH -> {
                    itemBinding.tvPriorityBadge.setBackgroundResource(R.drawable.bg_pill_red)
                    itemBinding.tvPriorityBadge.setTextColor(ContextCompat.getColor(this, R.color.danger_red))
                }
                TaskPriority.MEDIUM -> {
                    itemBinding.tvPriorityBadge.setBackgroundResource(R.drawable.bg_pill_indigo)
                    itemBinding.tvPriorityBadge.setTextColor(ContextCompat.getColor(this, R.color.indigo_accent))
                }
                TaskPriority.LOW -> {
                    itemBinding.tvPriorityBadge.setBackgroundResource(R.drawable.bg_pill_green)
                    itemBinding.tvPriorityBadge.setTextColor(ContextCompat.getColor(this, R.color.success_green))
                }
            }

            itemBinding.tvStatusBadge.text = task.status.label
            when (task.status) {
                TaskStatus.IN_PROGRESS -> {
                    itemBinding.tvStatusBadge.setBackgroundResource(R.drawable.bg_pill_blue)
                    itemBinding.tvStatusBadge.setTextColor(ContextCompat.getColor(this, R.color.status_in_progress_text))
                }
                TaskStatus.NOT_STARTED -> {
                    itemBinding.tvStatusBadge.setBackgroundResource(R.drawable.bg_pill_neutral)
                    itemBinding.tvStatusBadge.setTextColor(ContextCompat.getColor(this, R.color.status_not_started_text))
                }
                TaskStatus.COMPLETED -> {
                    itemBinding.tvStatusBadge.setBackgroundResource(R.drawable.bg_pill_green)
                    itemBinding.tvStatusBadge.setTextColor(ContextCompat.getColor(this, R.color.success_green))
                }
            }

            itemBinding.btnCheckToggle.setOnClickListener {
                TaskRepository.toggleTaskCompleted(task.id) { result ->
                    result.onFailure { err ->
                        Toast.makeText(
                            this,
                            err.message ?: "Gagal memperbarui status tugas",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
            itemBinding.root.setOnClickListener {
                NavigationHelper.openDetailTugas(this, task.id)
            }

            container.addView(itemBinding.root)
        }
    }

    private fun showModulDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Modul Kuliah • Sistem Cerdas & AI")
            .setMessage(
                "Daftar Materi Minggu Ini:\n\n" +
                    "1. Pencarian Heuristik (A* & Greedy)\n" +
                    "2. Logika Fuzzy & Sistem Pakar\n" +
                    "3. Pengantar Neural Network & Backpropagation\n\n" +
                    "Dosen: Dr. Sari Wulandari, M.Kom."
            )
            .setPositiveButton("Mengerti", null)
            .show()
    }

    private fun showPomodoroDialog() {
        val dialogBinding = DialogPomodoroBinding.inflate(layoutInflater)
        var remainingMillis = 25L * 60L * 1000L
        var timer: CountDownTimer? = null
        var running = false

        fun updateClock(ms: Long) {
            val totalSeconds = ms / 1000
            val minutes = totalSeconds / 60
            val seconds = totalSeconds % 60
            dialogBinding.tvPomodoroTime.text = String.format("%02d:%02d", minutes, seconds)
        }

        updateClock(remainingMillis)

        dialogBinding.btnPomodoroToggle.setOnClickListener {
            if (running) {
                timer?.cancel()
                running = false
                dialogBinding.btnPomodoroToggle.text = "Lanjut"
            } else {
                running = true
                dialogBinding.btnPomodoroToggle.text = "Jeda"
                timer = object : CountDownTimer(remainingMillis, 1000L) {
                    override fun onTick(millisUntilFinished: Long) {
                        remainingMillis = millisUntilFinished
                        updateClock(millisUntilFinished)
                    }

                    override fun onFinish() {
                        running = false
                        remainingMillis = 0L
                        updateClock(0L)
                        dialogBinding.btnPomodoroToggle.text = "Selesai!"
                    }
                }.start()
            }
        }

        dialogBinding.btnPomodoroReset.setOnClickListener {
            timer?.cancel()
            running = false
            remainingMillis = 25L * 60L * 1000L
            updateClock(remainingMillis)
            dialogBinding.btnPomodoroToggle.text = "Mulai"
        }

        val dialog = MaterialAlertDialogBuilder(this)
            .setView(dialogBinding.root)
            .setNegativeButton("Tutup", null)
            .create()

        dialog.setOnDismissListener {
            timer?.cancel()
        }
        dialog.show()
    }
}
