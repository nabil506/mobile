package com.example.student_task_manager

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.example.student_task_manager.data.TaskRepository
import com.example.student_task_manager.databinding.ActivityTaskDetailBinding
import com.example.student_task_manager.databinding.ItemSubtaskBinding
import com.example.student_task_manager.model.TaskItem
import com.example.student_task_manager.model.TaskPriority
import com.example.student_task_manager.model.TaskStatus
import com.example.student_task_manager.util.DateFormatterHelper
import com.example.student_task_manager.util.NavigationHelper
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.time.LocalDate

class DetailTugasActivity : AppCompatActivity() {

    private lateinit var binding: ActivityTaskDetailBinding
    private var taskId: String = ""

    private val repoListener: () -> Unit = {
        renderTask()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        TaskRepository.init(applicationContext)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityTaskDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)

        NavigationHelper.applySystemBarInsets(binding.rootTaskDetail)

        taskId = intent.getStringExtra(EXTRA_TASK_ID).orEmpty()
        if (taskId.isBlank()) {
            finish()
            return
        }

        setupListeners()
        TaskRepository.addListener(repoListener)
        renderTask()
        TaskRepository.refreshTaskDetail(taskId)
    }

    override fun onResume() {
        super.onResume()
        renderTask()
        TaskRepository.refreshTaskDetail(taskId)
    }

    override fun onDestroy() {
        super.onDestroy()
        TaskRepository.removeListener(repoListener)
    }

    private fun setupListeners() {
        binding.btnBack.setOnClickListener { finish() }

        val openEdit = {
            NavigationHelper.openEditTugas(this, taskId)
        }
        binding.btnTopEdit.setOnClickListener { openEdit() }
        binding.btnEditTask.setOnClickListener { openEdit() }

        binding.btnTopShare.setOnClickListener {
            val task = TaskRepository.getTaskById(taskId) ?: return@setOnClickListener
            val shareText = "Tugas: ${task.title}\nMata Kuliah: ${task.courseCode} • ${task.courseName}\n" +
                "Deadline: ${DateFormatterHelper.formatFullDate(task.dueDate)} (${task.dueTime} WIB)\n\n${task.description}"
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, shareText)
            }
            startActivity(Intent.createChooser(sendIntent, "Bagikan Detail Tugas"))
        }

        binding.btnTopMore.setOnClickListener {
            val options = arrayOf("Edit Tugas", "Tambah Subtugas", "Hapus Tugas")
            MaterialAlertDialogBuilder(this)
                .setItems(options) { _, which ->
                    when (which) {
                        0 -> openEdit()
                        1 -> showAddSubTaskDialog()
                        2 -> confirmDeleteTask()
                    }
                }
                .show()
        }

        binding.btnCopyDesc.setOnClickListener {
            val task = TaskRepository.getTaskById(taskId) ?: return@setOnClickListener
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("Deskripsi Tugas", task.description))
            Toast.makeText(this, "Deskripsi tugas disalin", Toast.LENGTH_SHORT).show()
        }

        binding.chipRepoLink.setOnClickListener {
            val task = TaskRepository.getTaskById(taskId) ?: return@setOnClickListener
            Toast.makeText(this, "Tautan: ${task.repoLink}", Toast.LENGTH_SHORT).show()
        }

        binding.chipAttachment.setOnClickListener {
            val task = TaskRepository.getTaskById(taskId) ?: return@setOnClickListener
            Toast.makeText(this, "Membuka lampiran: ${task.attachmentName}", Toast.LENGTH_SHORT).show()
        }

        binding.btnAddSubTask.setOnClickListener {
            showAddSubTaskDialog()
        }

        binding.btnToggleComplete.setOnClickListener {
            TaskRepository.toggleTaskCompleted(taskId) { ok, err ->
                if (!ok && !isFinishing && !isDestroyed) {
                    Toast.makeText(this, err ?: "Gagal mengubah status tugas", Toast.LENGTH_LONG).show()
                }
            }
        }

        binding.btnDeleteTask.setOnClickListener {
            confirmDeleteTask()
        }
    }

    private fun renderTask() {
        val task = TaskRepository.getTaskById(taskId)
        if (task == null) {
            finish()
            return
        }

        val today = LocalDate.now()
        binding.tvCourseSemesterPill.text = "${task.courseCode} • ${task.semesterLabel}"
        binding.tvCourseNameBadge.text = task.courseName
        binding.tvDetailTitle.text = task.title
        binding.tvLecturer.text = "Dosen: ${task.lecturer}"

        when (task.status) {
            TaskStatus.COMPLETED -> {
                binding.tvStatusPill.text = "● Selesai"
                binding.tvStatusPill.setBackgroundResource(R.drawable.bg_pill_green)
                binding.tvStatusPill.setTextColor(ContextCompat.getColor(this, R.color.success_green))
                binding.btnToggleComplete.text = "Tandai Belum Selesai"
                binding.btnToggleComplete.backgroundTintList =
                    ContextCompat.getColorStateList(this, R.color.primary_blue)
            }
            TaskStatus.IN_PROGRESS -> {
                binding.tvStatusPill.text = "● Sedang Dikerjakan"
                binding.tvStatusPill.setBackgroundResource(R.drawable.bg_pill_indigo)
                binding.tvStatusPill.setTextColor(ContextCompat.getColor(this, R.color.indigo_accent))
                binding.btnToggleComplete.text = "Tandai Selesai"
                binding.btnToggleComplete.backgroundTintList =
                    ContextCompat.getColorStateList(this, R.color.success_green_dark)
            }
            TaskStatus.NOT_STARTED -> {
                binding.tvStatusPill.text = "● Belum Dimulai"
                binding.tvStatusPill.setBackgroundResource(R.drawable.bg_pill_neutral)
                binding.tvStatusPill.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
                binding.btnToggleComplete.text = "Tandai Selesai"
                binding.btnToggleComplete.backgroundTintList =
                    ContextCompat.getColorStateList(this, R.color.success_green_dark)
            }
        }

        val percent = task.progressPercent
        binding.progressDetail.progress = percent
        binding.tvDetailProgressText.text = if (task.subTasks.isEmpty()) {
            "$percent%"
        } else {
            "$percent% (${task.completedSubTaskCount}/${task.subTasks.size} Subtugas)"
        }

        val countdown = DateFormatterHelper.formatCountdownBadge(task.dueDate, today)
        binding.tvDueCountdownUrgent.text = if (task.status == TaskStatus.COMPLETED) "Tuntas" else "$countdown Mendesak"
        binding.tvDetailDueDate.text = DateFormatterHelper.formatShortDate(task.dueDate)
        binding.tvDetailDueTime.text = "${task.dueTime} WIB"

        binding.tvDetailPriority.text = task.priority.label
        binding.tvDetailUrgencyNote.text = task.priority.urgencyNote
        val priorityColor = when (task.priority) {
            TaskPriority.HIGH -> R.color.danger_red
            TaskPriority.MEDIUM -> R.color.warning_amber
            TaskPriority.LOW -> R.color.success_green
        }
        binding.tvDetailPriority.setTextColor(ContextCompat.getColor(this, priorityColor))
        binding.tvPriorityBadgeChip.setTextColor(ContextCompat.getColor(this, priorityColor))
        binding.tvPriorityBadgeChip.setBackgroundResource(
            when (task.priority) {
                TaskPriority.HIGH -> R.drawable.bg_pill_red
                TaskPriority.MEDIUM -> R.drawable.bg_pill_indigo
                TaskPriority.LOW -> R.drawable.bg_pill_green
            }
        )

        binding.tvDetailCreatedDate.text = DateFormatterHelper.formatShortDate(task.createdDate)
        binding.tvDetailCreatedAgo.text = DateFormatterHelper.formatRelativeCreated(task.createdDate, today)
        binding.tvDetailCategory.text = task.category
        binding.tvDetailWeight.text = task.weightLabel

        binding.tvDetailDescription.text = task.description.ifBlank { "Belum ada deskripsi untuk tugas ini." }

        if (task.repoLink.isNotBlank()) {
            binding.chipRepoLink.visibility = View.VISIBLE
            binding.tvRepoLink.text = task.repoLink
        } else {
            binding.chipRepoLink.visibility = View.GONE
        }

        if (task.attachmentName.isNotBlank()) {
            binding.chipAttachment.visibility = View.VISIBLE
            binding.tvAttachmentName.text = task.attachmentName
        } else {
            binding.chipAttachment.visibility = View.GONE
        }

        renderSubTasks(task)
    }

    private fun renderSubTasks(task: TaskItem) {
        val container = binding.containerSubTasks
        container.removeAllViews()

        if (task.subTasks.isEmpty()) {
            val emptyItem = ItemSubtaskBinding.inflate(layoutInflater, container, false)
            emptyItem.boxSubCheck.visibility = View.GONE
            emptyItem.tvSubTaskStatus.visibility = View.GONE
            emptyItem.tvSubTaskTitle.text = "Belum ada subtugas. Tekan '+ Tambah' untuk memecah pekerjaan."
            emptyItem.tvSubTaskTitle.setTextColor(ContextCompat.getColor(this, R.color.text_muted))
            container.addView(emptyItem.root)
            return
        }

        task.subTasks.forEach { sub ->
            val subBinding = ItemSubtaskBinding.inflate(layoutInflater, container, false)
            subBinding.tvSubTaskTitle.text = sub.title

            when {
                sub.isCompleted -> {
                    subBinding.boxSubCheck.setBackgroundResource(R.drawable.bg_icon_box_green)
                    subBinding.boxSubCheck.backgroundTintList =
                        ContextCompat.getColorStateList(this, R.color.success_green_dark)
                    subBinding.imgSubCheck.visibility = View.VISIBLE
                    subBinding.tvSubTaskTitle.paintFlags =
                        subBinding.tvSubTaskTitle.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                    subBinding.tvSubTaskTitle.setTextColor(ContextCompat.getColor(this, R.color.text_muted))
                    subBinding.tvSubTaskStatus.text = "Selesai"
                    subBinding.tvSubTaskStatus.setBackgroundResource(R.drawable.bg_pill_green)
                    subBinding.tvSubTaskStatus.setTextColor(ContextCompat.getColor(this, R.color.success_green))
                }
                sub.inProgress -> {
                    subBinding.boxSubCheck.setBackgroundResource(R.drawable.bg_input_field)
                    subBinding.boxSubCheck.backgroundTintList = null
                    subBinding.imgSubCheck.visibility = View.GONE
                    subBinding.tvSubTaskTitle.setTextColor(ContextCompat.getColor(this, R.color.text_primary))
                    subBinding.tvSubTaskStatus.text = "Sedang Jalan"
                    subBinding.tvSubTaskStatus.setBackgroundResource(R.drawable.bg_pill_blue)
                    subBinding.tvSubTaskStatus.setTextColor(ContextCompat.getColor(this, R.color.status_in_progress_text))
                }
                else -> {
                    subBinding.boxSubCheck.setBackgroundResource(R.drawable.bg_input_field)
                    subBinding.boxSubCheck.backgroundTintList = null
                    subBinding.imgSubCheck.visibility = View.GONE
                    subBinding.tvSubTaskTitle.setTextColor(ContextCompat.getColor(this, R.color.text_primary))
                    subBinding.tvSubTaskStatus.text = "Belum"
                    subBinding.tvSubTaskStatus.setBackgroundResource(R.drawable.bg_pill_neutral)
                    subBinding.tvSubTaskStatus.setTextColor(ContextCompat.getColor(this, R.color.text_muted))
                }
            }

            subBinding.root.setOnClickListener {
                TaskRepository.toggleSubTask(task.id, sub.id) { ok, err ->
                    if (!ok && !isFinishing && !isDestroyed) {
                        Toast.makeText(this, err ?: "Gagal memperbarui subtugas", Toast.LENGTH_LONG).show()
                    }
                }
            }
            subBinding.root.setOnLongClickListener {
                MaterialAlertDialogBuilder(this)
                    .setTitle("Hapus Subtugas?")
                    .setMessage("Hapus subtugas \"${sub.title}\"?")
                    .setPositiveButton("Hapus") { _, _ ->
                        TaskRepository.deleteSubTask(task.id, sub.id) { ok, err ->
                            if (!isFinishing && !isDestroyed) {
                                val msg = if (ok) "Subtugas dihapus" else (err ?: "Gagal menghapus subtugas")
                                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    .setNegativeButton("Batal", null)
                    .show()
                true
            }
            container.addView(subBinding.root)
        }
    }

    private fun showAddSubTaskDialog() {
        val input = EditText(this).apply {
            hint = "Contoh: Implementasi halaman profil"
            setPadding(48, 32, 48, 24)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Tambah Subtugas")
            .setView(input)
            .setPositiveButton("Tambah") { _, _ ->
                val title = input.text?.toString()?.trim().orEmpty()
                if (title.isNotEmpty()) {
                    TaskRepository.addSubTask(taskId, title) { ok, err ->
                        if (!isFinishing && !isDestroyed) {
                            if (ok) {
                                Toast.makeText(this, "Subtugas ditambahkan", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(this, err ?: "Gagal menambah subtugas", Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun confirmDeleteTask() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Hapus Tugas?")
            .setMessage("Tugas yang dihapus tidak dapat dikembalikan.")
            .setPositiveButton("Hapus") { _, _ ->
                TaskRepository.deleteTask(taskId) { ok, err ->
                    if (isFinishing || isDestroyed) return@deleteTask
                    if (ok) {
                        Toast.makeText(this, "Tugas berhasil dihapus dari database", Toast.LENGTH_SHORT).show()
                        finish()
                    } else {
                        Toast.makeText(this, err ?: "Gagal menghapus tugas", Toast.LENGTH_LONG).show()
                    }
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    companion object {
        const val EXTRA_TASK_ID = "extra_task_id"
    }
}
