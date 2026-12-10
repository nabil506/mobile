package com.example.student_task_manager

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.os.Bundle
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.example.student_task_manager.data.TaskRepository
import com.example.student_task_manager.databinding.ActivityAddEditTaskBinding
import com.example.student_task_manager.model.CourseOption
import com.example.student_task_manager.model.TaskItem
import com.example.student_task_manager.model.TaskPriority
import com.example.student_task_manager.model.TaskStatus
import com.example.student_task_manager.util.DateFormatterHelper
import com.example.student_task_manager.util.NavigationHelper
import com.example.student_task_manager.util.PermissionHelper
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.time.LocalDate

class TambahTugasActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAddEditTaskBinding
    private var editingTask: TaskItem? = null

    private var selectedCourse: CourseOption = TaskRepository.courseOptions.first()
    private var selectedDate: LocalDate = LocalDate.now().plusDays(4)
    private var selectedHour: Int = 23
    private var selectedMinute: Int = 59
    private var selectedPriority: TaskPriority = TaskPriority.HIGH
    private var initializingReminderSwitch: Boolean = false
    private var pendingSaveAfterPermission: Boolean = false
    private var askedNotificationInSession: Boolean = false

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val shouldContinueSave = pendingSaveAfterPermission
        pendingSaveAfterPermission = false
        if (granted) {
            if (shouldContinueSave) saveTask()
        } else {
            PermissionHelper.handleNotificationDenied(this) {
                if (shouldContinueSave) saveTask()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        TaskRepository.init(applicationContext)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityAddEditTaskBinding.inflate(layoutInflater)
        setContentView(binding.root)

        NavigationHelper.applySystemBarInsets(binding.rootAddEdit)

        val taskId = intent.getStringExtra(EXTRA_TASK_ID)
        if (!taskId.isNullOrBlank()) {
            editingTask = TaskRepository.getTaskById(taskId)
        }

        populateInitialData()
        setupListeners()
    }

    private fun populateInitialData() {
        val task = editingTask
        if (task != null) {
            binding.tvTopTitle.text = getString(R.string.title_edit_tugas)
            binding.tvBannerTitle.text = "Perbarui Detail Tugas"
            binding.btnSaveTask.text = "Perbarui Tugas"
            binding.etTaskTitle.setText(task.title)
            binding.etTaskDescription.setText(task.description)
            selectedCourse = TaskRepository.courseOptions.firstOrNull { it.id == task.courseId }
                ?: TaskRepository.courseOptions.firstOrNull {
                    it.code == task.courseCode || it.name == task.courseName
                }
                ?: CourseOption(task.courseCode, task.courseName, task.lecturer, task.courseId)
            selectedDate = task.dueDate
            val parts = task.dueTime.split(":")
            selectedHour = parts.getOrNull(0)?.toIntOrNull() ?: 23
            selectedMinute = parts.getOrNull(1)?.toIntOrNull() ?: 59
            selectedPriority = task.priority
            initializingReminderSwitch = true
            binding.switchReminder.isChecked = task.reminderEnabled
            initializingReminderSwitch = false
        }

        binding.tvSelectedCourse.text = selectedCourse.name
        updateDateTimeLabels()
        updatePrioritySelection()
    }

    private fun setupListeners() {
        binding.btnBack.setOnClickListener { finish() }
        binding.btnCancelTask.setOnClickListener { finish() }

        binding.btnSelectCourse.setOnClickListener {
            val labels = TaskRepository.courseOptions.map { "${it.code} • ${it.name}" }.toTypedArray()
            MaterialAlertDialogBuilder(this)
                .setTitle("Pilih Mata Kuliah")
                .setItems(labels) { _, which ->
                    selectedCourse = TaskRepository.courseOptions[which]
                    binding.tvSelectedCourse.text = selectedCourse.name
                }
                .show()
        }

        binding.btnPickDateTime.setOnClickListener {
            openDateAndTimePickers()
        }

        binding.btnPriorityLow.setOnClickListener {
            selectedPriority = TaskPriority.LOW
            updatePrioritySelection()
        }
        binding.btnPriorityMedium.setOnClickListener {
            selectedPriority = TaskPriority.MEDIUM
            updatePrioritySelection()
        }
        binding.btnPriorityHigh.setOnClickListener {
            selectedPriority = TaskPriority.HIGH
            updatePrioritySelection()
        }

        binding.switchReminder.setOnCheckedChangeListener { _, isChecked ->
            if (initializingReminderSwitch) return@setOnCheckedChangeListener
            if (isChecked && !PermissionHelper.hasNotificationPermission(this)) {
                askedNotificationInSession = true
                PermissionHelper.requestNotificationWithRationale(
                    activity = this,
                    launcher = notificationPermissionLauncher,
                    onAlreadyGranted = {}
                )
            }
        }

        binding.btnSaveTask.setOnClickListener {
            val title = binding.etTaskTitle.text?.toString()?.trim().orEmpty()
            if (title.isEmpty()) {
                binding.etTaskTitle.error = "Nama tugas wajib diisi"
                binding.etTaskTitle.requestFocus()
                return@setOnClickListener
            }
            if (binding.switchReminder.isChecked &&
                !PermissionHelper.hasNotificationPermission(this) &&
                !askedNotificationInSession
            ) {
                askedNotificationInSession = true
                pendingSaveAfterPermission = true
                PermissionHelper.requestNotificationWithRationale(
                    activity = this,
                    launcher = notificationPermissionLauncher,
                    onAlreadyGranted = {
                        pendingSaveAfterPermission = false
                        saveTask()
                    },
                    onContinueWithoutPermission = {
                        pendingSaveAfterPermission = false
                        saveTask()
                    }
                )
            } else {
                saveTask()
            }
        }
    }

    private fun openDateAndTimePickers() {
        DatePickerDialog(
            this,
            { _, year, month, dayOfMonth ->
                selectedDate = LocalDate.of(year, month + 1, dayOfMonth)
                TimePickerDialog(
                    this,
                    { _, hourOfDay, minute ->
                        selectedHour = hourOfDay
                        selectedMinute = minute
                        updateDateTimeLabels()
                    },
                    selectedHour,
                    selectedMinute,
                    true
                ).show()
                updateDateTimeLabels()
            },
            selectedDate.year,
            selectedDate.monthValue - 1,
            selectedDate.dayOfMonth
        ).show()
    }

    private fun updateDateTimeLabels() {
        val timeFormatted = String.format("%02d:%02d", selectedHour, selectedMinute)
        binding.tvPickedDate.text = DateFormatterHelper.formatFullDate(selectedDate)
        binding.tvPickedTime.text = "$timeFormatted WIB"
        binding.tvPickedCountdown.text = "• ${DateFormatterHelper.formatCountdownLong(selectedDate)}"
    }

    private fun updatePrioritySelection() {
        val primaryText = ContextCompat.getColor(this, R.color.text_primary)
        val mutedText = ContextCompat.getColor(this, R.color.text_muted)

        binding.btnPriorityLow.setBackgroundResource(
            if (selectedPriority == TaskPriority.LOW) R.drawable.bg_priority_low_selected else R.drawable.bg_card_rounded
        )
        binding.tvPriorityLowTitle.setTextColor(
            if (selectedPriority == TaskPriority.LOW) ContextCompat.getColor(this, R.color.success_green) else primaryText
        )
        binding.tvPriorityLowSub.setTextColor(
            if (selectedPriority == TaskPriority.LOW) ContextCompat.getColor(this, R.color.success_green) else mutedText
        )

        binding.btnPriorityMedium.setBackgroundResource(
            if (selectedPriority == TaskPriority.MEDIUM) R.drawable.bg_priority_medium_selected else R.drawable.bg_card_rounded
        )
        binding.tvPriorityMediumTitle.setTextColor(
            if (selectedPriority == TaskPriority.MEDIUM) ContextCompat.getColor(this, R.color.warning_amber) else primaryText
        )
        binding.tvPriorityMediumSub.setTextColor(
            if (selectedPriority == TaskPriority.MEDIUM) ContextCompat.getColor(this, R.color.warning_amber) else mutedText
        )

        binding.btnPriorityHigh.setBackgroundResource(
            if (selectedPriority == TaskPriority.HIGH) R.drawable.bg_priority_high_selected else R.drawable.bg_card_rounded
        )
        binding.tvPriorityHighTitle.setTextColor(
            if (selectedPriority == TaskPriority.HIGH) ContextCompat.getColor(this, R.color.danger_red) else primaryText
        )
        binding.tvPriorityHighSub.setTextColor(
            if (selectedPriority == TaskPriority.HIGH) ContextCompat.getColor(this, R.color.danger_red) else mutedText
        )
    }

    private fun saveTask() {
        val title = binding.etTaskTitle.text?.toString()?.trim().orEmpty()
        if (title.isEmpty()) {
            binding.etTaskTitle.error = "Nama tugas wajib diisi"
            binding.etTaskTitle.requestFocus()
            return
        }

        val description = binding.etTaskDescription.text?.toString()?.trim().orEmpty()
        val timeFormatted = String.format("%02d:%02d", selectedHour, selectedMinute)
        val profileSemester = TaskRepository.getUserProfile().semester

        val existing = editingTask
        binding.btnSaveTask.isEnabled = false
        if (existing != null) {
            val updated = existing.copy(
                title = title,
                courseCode = selectedCourse.code,
                courseName = selectedCourse.name,
                lecturer = selectedCourse.lecturer,
                description = description,
                dueDate = selectedDate,
                dueTime = timeFormatted,
                priority = selectedPriority,
                reminderEnabled = binding.switchReminder.isChecked,
                courseId = selectedCourse.id
            )
            TaskRepository.updateTask(updated) { result ->
                result.onSuccess {
                    Toast.makeText(this, "Tugas berhasil diperbarui", Toast.LENGTH_SHORT).show()
                    finish()
                }.onFailure { err ->
                    binding.btnSaveTask.isEnabled = true
                    Toast.makeText(
                        this,
                        err.message ?: "Gagal memperbarui tugas",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        } else {
            val newTask = TaskItem(
                title = title,
                courseCode = selectedCourse.code,
                courseName = selectedCourse.name,
                semesterLabel = profileSemester,
                lecturer = selectedCourse.lecturer,
                description = description.ifBlank { "Instruksi tugas untuk mata kuliah ${selectedCourse.name}." },
                dueDate = selectedDate,
                dueTime = timeFormatted,
                createdDate = LocalDate.now(),
                priority = selectedPriority,
                status = TaskStatus.NOT_STARTED,
                reminderEnabled = binding.switchReminder.isChecked,
                courseId = selectedCourse.id
            )
            TaskRepository.addTask(newTask) { result ->
                result.onSuccess {
                    Toast.makeText(this, "Tugas baru berhasil disimpan", Toast.LENGTH_SHORT).show()
                    finish()
                }.onFailure { err ->
                    binding.btnSaveTask.isEnabled = true
                    Toast.makeText(
                        this,
                        err.message ?: "Gagal menyimpan tugas",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    companion object {
        const val EXTRA_TASK_ID = "extra_task_id"
    }
}
