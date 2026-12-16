package com.example.student_task_manager

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.student_task_manager.data.TaskRepository
import com.example.student_task_manager.databinding.ActivityTaskDetailBinding
import com.example.student_task_manager.databinding.ItemPhotoAttachmentBinding
import com.example.student_task_manager.databinding.ItemSubtaskBinding
import com.example.student_task_manager.model.TaskAttachment
import com.example.student_task_manager.model.TaskItem
import com.example.student_task_manager.model.TaskPriority
import com.example.student_task_manager.model.TaskStatus
import com.example.student_task_manager.network.reminderIntervalLabelFromMinutes
import com.example.student_task_manager.util.DateFormatterHelper
import com.example.student_task_manager.util.ImageUploadHelper
import com.example.student_task_manager.util.NavigationHelper
import com.example.student_task_manager.util.PermissionHelper
import com.example.student_task_manager.worker.ReminderScheduler
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate

class DetailTugasActivity : AppCompatActivity() {

    private lateinit var binding: ActivityTaskDetailBinding
    private var taskId: String = ""
    private var pendingCameraUri: Uri? = null
    private var pendingCameraFile: File? = null
    private var isUploadingPhoto: Boolean = false

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchCamera()
        } else {
            PermissionHelper.handleCameraDenied(this)
        }
    }

    private val storagePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchGalleryPicker()
        } else {
            PermissionHelper.handleStorageMediaDenied(this)
        }
    }

    private val takePictureLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        // Beberapa aplikasi kamera mengembalikan RESULT_CANCELED walau foto
        // sudah tertulis ke file tujuan — cek isi file sebelum menyerah.
        val fileWritten = pendingCameraFile?.let { it.exists() && it.length() > 0 } == true
        if (uri != null && (success || fileWritten)) {
            compressAndUploadPhoto(uri, "Foto_Tugas_${System.currentTimeMillis()}.jpg")
        } else {
            pendingCameraFile?.delete()
            if (!isUploadingPhoto) {
                Toast.makeText(
                    this,
                    "Pengambilan foto dibatalkan atau kamera tidak tersedia. Kamu bisa coba lagi atau pilih dari Galeri.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
        pendingCameraFile = null
        pendingCameraUri = null
    }

    private val pickMediaLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            compressAndUploadPhoto(uri, resolveFileName(uri))
        }
    }

    private val fallbackGalleryLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            compressAndUploadPhoto(uri, resolveFileName(uri))
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            triggerTaskReminderTest(logOnlyNotice = false)
        } else {
            PermissionHelper.handleNotificationDenied(this) {
                triggerTaskReminderTest(logOnlyNotice = true)
            }
        }
    }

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

        savedInstanceState?.getString(STATE_CAMERA_URI)?.let { pendingCameraUri = Uri.parse(it) }
        savedInstanceState?.getString(STATE_CAMERA_FILE)?.let { pendingCameraFile = File(it) }

        taskId = intent.getStringExtra(EXTRA_TASK_ID).orEmpty()
        if (taskId.isBlank()) {
            finish()
            return
        }

        setupListeners()
        TaskRepository.addListener(repoListener)
        renderTask()
        TaskRepository.fetchTaskDetail(taskId)
    }

    override fun onResume() {
        super.onResume()
        renderTask()
        TaskRepository.fetchTaskDetail(taskId)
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

        binding.btnAddPhotoAttachment.setOnClickListener {
            if (!isUploadingPhoto) {
                showPhotoSourceChooser()
            }
        }

        binding.tvTaskReminderStatus.setOnClickListener {
            showReminderConfigDialog()
        }

        binding.btnTriggerTaskReminder.setOnClickListener {
            PermissionHelper.requestNotificationWithRationale(
                activity = this,
                launcher = notificationPermissionLauncher,
                onAlreadyGranted = { triggerTaskReminderTest(logOnlyNotice = false) },
                onContinueWithoutPermission = { triggerTaskReminderTest(logOnlyNotice = true) }
            )
        }

        binding.btnToggleComplete.setOnClickListener {
            TaskRepository.toggleTaskCompleted(taskId) { result ->
                result.onFailure { err ->
                    Toast.makeText(
                        this,
                        err.message ?: "Gagal memperbarui status tugas",
                        Toast.LENGTH_SHORT
                    ).show()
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

        binding.tvTaskReminderStatus.text = if (task.reminderEnabled) {
            "Aktif • ${reminderIntervalLabelFromMinutes(task.effectiveReminderMinutes)} (Ketuk untuk ubah)"
        } else {
            "Nonaktif • Ketuk untuk aktifkan pengingat"
        }

        renderPhotoAttachments(task)
        renderSubTasks(task)
    }

    private fun showPhotoSourceChooser() {
        val options = arrayOf("Ambil Foto (Kamera)", "Pilih dari Galeri")
        MaterialAlertDialogBuilder(this)
            .setTitle("Lampirkan Foto Tugas")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> PermissionHelper.requestCameraWithRationale(
                        activity = this,
                        launcher = cameraPermissionLauncher,
                        onAlreadyGranted = { launchCamera() }
                    )
                    1 -> PermissionHelper.requestStorageMediaWithRationale(
                        activity = this,
                        launcher = storagePermissionLauncher,
                        onAlreadyGranted = { launchGalleryPicker() }
                    )
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun launchCamera() {
        // Jangan hanya bergantung pada resolveActivity(): pada sebagian
        // perangkat/emulator hasilnya null walau aplikasi kamera tersedia.
        // Coba buka langsung, lalu tangani ActivityNotFoundException.
        runCatching {
            val (uri, file) = ImageUploadHelper.createCameraPhotoUri(this)
            pendingCameraUri = uri
            pendingCameraFile = file
            takePictureLauncher.launch(uri)
        }.onFailure { err ->
            pendingCameraFile?.delete()
            pendingCameraUri = null
            pendingCameraFile = null
            if (err is ActivityNotFoundException) {
                showCameraUnavailableDialog()
            } else {
                Toast.makeText(
                    this,
                    "Gagal membuka kamera: ${err.message}. Coba pilih foto dari Galeri.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun showCameraUnavailableDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Kamera Tidak Tersedia")
            .setMessage(
                "Perangkat/emulator ini tidak memiliki aplikasi kamera. " +
                    "Aplikasi tetap berjalan normal — lampirkan foto dari Galeri sebagai gantinya."
            )
            .setPositiveButton("Pilih dari Galeri") { _, _ ->
                PermissionHelper.requestStorageMediaWithRationale(
                    activity = this,
                    launcher = storagePermissionLauncher,
                    onAlreadyGranted = { launchGalleryPicker() }
                )
            }
            .setNegativeButton("Tutup", null)
            .show()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        // Uri kamera harus bertahan dari rotasi / proses dimatikan sistem
        // saat aplikasi kamera terbuka di depan.
        pendingCameraUri?.let { outState.putString(STATE_CAMERA_URI, it.toString()) }
        pendingCameraFile?.let { outState.putString(STATE_CAMERA_FILE, it.absolutePath) }
    }

    private fun launchGalleryPicker() {
        runCatching {
            pickMediaLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        }.onFailure {
            fallbackGalleryLauncher.launch("image/*")
        }
    }

    private fun compressAndUploadPhoto(uri: Uri, displayName: String) {
        isUploadingPhoto = true
        binding.btnAddPhotoAttachment.text = "Mengunggah..."
        binding.btnAddPhotoAttachment.isEnabled = false

        lifecycleScope.launch {
            val compressedResult = runCatching {
                ImageUploadHelper.compressUriToJpegFile(this@DetailTugasActivity, uri)
            }
            pendingCameraFile?.delete()
            pendingCameraFile = null

            compressedResult.onSuccess { compressedFile ->
                TaskRepository.uploadTaskAttachment(taskId, compressedFile, displayName) { uploadResult ->
                    isUploadingPhoto = false
                    binding.btnAddPhotoAttachment.text = "+ Foto"
                    binding.btnAddPhotoAttachment.isEnabled = true

                    uploadResult.onSuccess {
                        Toast.makeText(
                            this@DetailTugasActivity,
                            "Foto berhasil dikompres dan diunggah",
                            Toast.LENGTH_SHORT
                        ).show()
                    }.onFailure { err ->
                        Toast.makeText(
                            this@DetailTugasActivity,
                            err.message ?: "Gagal mengunggah foto",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }.onFailure { err ->
                isUploadingPhoto = false
                binding.btnAddPhotoAttachment.text = "+ Foto"
                binding.btnAddPhotoAttachment.isEnabled = true
                Toast.makeText(
                    this@DetailTugasActivity,
                    err.message ?: "Gagal memproses foto",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun resolveFileName(uri: Uri): String {
        val queriedName = runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
            }
        }.getOrNull()
        return queriedName?.takeIf { it.isNotBlank() } ?: "Foto_Galeri_${System.currentTimeMillis()}.jpg"
    }

    private fun renderPhotoAttachments(task: TaskItem) {
        val imageAttachments = task.attachments.filter { it.isImage }
        val container = binding.containerPhotoAttachments
        container.removeAllViews()

        if (imageAttachments.isEmpty()) {
            binding.tvPhotoEmptyHint.visibility = View.VISIBLE
            return
        }

        binding.tvPhotoEmptyHint.visibility = View.GONE
        imageAttachments.forEach { att ->
            val itemBinding = ItemPhotoAttachmentBinding.inflate(layoutInflater, container, false)
            itemBinding.tvPhotoAttachmentName.text = att.displayName.ifBlank { "Lampiran Foto" }
            val sizeKb = att.sizeBytes?.let { "${(it / 1024).coerceAtLeast(1)} KB" } ?: "Gambar"
            itemBinding.tvPhotoAttachmentMeta.text = "$sizeKb • Ketuk untuk pratinjau"

            lifecycleScope.launch {
                val bmp = ImageUploadHelper.loadImageBitmapFromServer(att.urlOrPath)
                if (bmp != null) {
                    itemBinding.imgAttachmentThumb.setImageBitmap(bmp)
                }
            }

            itemBinding.root.setOnClickListener {
                showPhotoPreviewDialog(att)
            }

            itemBinding.btnDeleteAttachment.setOnClickListener {
                MaterialAlertDialogBuilder(this)
                    .setTitle("Hapus Lampiran Foto?")
                    .setMessage("Lampiran \"${att.displayName}\" akan dihapus dari tugas dan server.")
                    .setPositiveButton("Hapus") { _, _ ->
                        TaskRepository.deleteTaskAttachment(task.id, att.id) { res ->
                            res.onSuccess {
                                Toast.makeText(this, "Lampiran foto dihapus", Toast.LENGTH_SHORT).show()
                            }.onFailure { err ->
                                Toast.makeText(
                                    this,
                                    err.message ?: "Gagal menghapus lampiran",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    }
                    .setNegativeButton("Batal", null)
                    .show()
            }

            container.addView(itemBinding.root)
        }
    }

    private fun showPhotoPreviewDialog(att: TaskAttachment) {
        val imageView = ImageView(this).apply {
            adjustViewBounds = true
            setPadding(24, 24, 24, 8)
            setImageResource(R.drawable.ic_attach)
        }
        lifecycleScope.launch {
            val bmp = ImageUploadHelper.loadImageBitmapFromServer(att.urlOrPath)
            if (bmp != null) {
                imageView.setImageBitmap(bmp)
            }
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(att.displayName.ifBlank { "Pratinjau Foto" })
            .setView(imageView)
            .setPositiveButton("Tutup", null)
            .show()
    }

    private fun showReminderConfigDialog() {
        val options = arrayOf(
            "3 Jam Sebelumnya",
            "1 Hari Sebelumnya",
            "2 Hari Sebelumnya",
            "Matikan Pengingat Tugas"
        )
        MaterialAlertDialogBuilder(this)
            .setTitle("Atur Pengingat Tugas")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> updateTaskReminder(true, 180)
                    1 -> updateTaskReminder(true, 1440)
                    2 -> updateTaskReminder(true, 2880)
                    3 -> updateTaskReminder(false, null)
                }
            }
            .show()
    }

    private fun updateTaskReminder(enabled: Boolean, offsetMinutes: Int?) {
        TaskRepository.patchTaskReminder(taskId, enabled, offsetMinutes) { result ->
            result.onSuccess {
                val msg = if (enabled) {
                    "Pengingat diperbarui (${reminderIntervalLabelFromMinutes(offsetMinutes ?: 1440)})"
                } else {
                    "Pengingat tugas dinonaktifkan"
                }
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            }.onFailure { err ->
                Toast.makeText(
                    this,
                    err.message ?: "Gagal memperbarui pengingat",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun triggerTaskReminderTest(logOnlyNotice: Boolean) {
        ReminderScheduler.scheduleInstantTestReminder(this, taskId)
        val msg = if (logOnlyNotice) {
            "WorkManager berjalan & mencatat pengingat ke server (izin notifikasi perangkat nonaktif)"
        } else {
            "Pengingat WorkManager dijadwalkan dalam 2 detik"
        }
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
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
                TaskRepository.toggleSubTask(task.id, sub.id) { result ->
                    result.onFailure { err ->
                        Toast.makeText(
                            this,
                            err.message ?: "Gagal memperbarui subtugas",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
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
                    TaskRepository.addSubTask(taskId, title) { result ->
                        result.onFailure { err ->
                            Toast.makeText(
                                this,
                                err.message ?: "Gagal menambah subtugas",
                                Toast.LENGTH_SHORT
                            ).show()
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
                TaskRepository.deleteTask(taskId) { result ->
                    result.onSuccess {
                        Toast.makeText(this, "Tugas berhasil dihapus", Toast.LENGTH_SHORT).show()
                        finish()
                    }.onFailure { err ->
                        Toast.makeText(
                            this,
                            err.message ?: "Gagal menghapus tugas",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    companion object {
        const val EXTRA_TASK_ID = "extra_task_id"
        private const val STATE_CAMERA_URI = "state_camera_uri"
        private const val STATE_CAMERA_FILE = "state_camera_file"
    }
}
