package com.example.student_task_manager

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.TypedValue
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.student_task_manager.data.TaskRepository
import com.example.student_task_manager.databinding.ActivityPengaturanBinding
import com.example.student_task_manager.model.AppThemeMode
import com.example.student_task_manager.model.TaskStatus
import com.example.student_task_manager.util.BackupStore
import com.example.student_task_manager.util.ImageUploadHelper
import com.example.student_task_manager.util.NavigationHelper
import com.example.student_task_manager.util.PermissionHelper
import com.example.student_task_manager.worker.ReminderScheduler
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class PengaturanActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPengaturanBinding
    private var updatingSwitches = false
    private var pendingTestReminderAfterPermission = false
    private var pendingAvatarUri: Uri? = null
    private var pendingAvatarFile: File? = null
    private var isUploadingAvatar = false
    private var loadedAvatarUrl: String? = null
    private var isBackingUp = false
    private var isRestoringBackup = false

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchAvatarCamera()
        } else {
            PermissionHelper.handleCameraDenied(this)
        }
    }

    private val storagePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchAvatarGallery()
        } else {
            PermissionHelper.handleStorageMediaDenied(this)
        }
    }

    private val takePictureLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingAvatarUri
        val fileWritten = pendingAvatarFile?.let { it.exists() && it.length() > 0 } == true
        if (uri != null && (success || fileWritten)) {
            compressAndUploadAvatar(uri, "Foto_Profil_${System.currentTimeMillis()}.jpg")
        } else {
            pendingAvatarFile?.delete()
            Toast.makeText(
                this,
                "Pengambilan foto dibatalkan atau kamera tidak tersedia. Coba lagi atau pilih dari Galeri.",
                Toast.LENGTH_LONG
            ).show()
        }
        pendingAvatarFile = null
        pendingAvatarUri = null
    }

    private val pickAvatarLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            compressAndUploadAvatar(uri, "Foto_Profil_${System.currentTimeMillis()}.jpg")
        }
    }

    private val fallbackAvatarGalleryLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            compressAndUploadAvatar(uri, "Foto_Profil_${System.currentTimeMillis()}.jpg")
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val runTest = pendingTestReminderAfterPermission
        pendingTestReminderAfterPermission = false
        if (granted) {
            if (runTest) {
                triggerInstantReminderTest(logOnlyNotice = false)
            } else {
                ReminderScheduler.syncAll(this)
                Toast.makeText(this, "Izin notifikasi aktif • Pengingat dijadwalkan", Toast.LENGTH_SHORT).show()
            }
        } else {
            PermissionHelper.handleNotificationDenied(this) {
                if (runTest) {
                    triggerInstantReminderTest(logOnlyNotice = true)
                }
            }
        }
    }

    private val repoListener: () -> Unit = {
        renderSettings()
    }

    private val backupFolderLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        if (BackupStore.isDriveUri(uri)) {
            connectBackupFolder(uri)
        } else {
            MaterialAlertDialogBuilder(this)
                .setTitle("Bukan Folder Google Drive")
                .setMessage(
                    "Folder yang dipilih bukan Google Drive, jadi cadangan hanya tersimpan di perangkat ini." +
                        "\n\nUntuk menyimpan ke akun Google Anda, pilih Google Drive pada layar pemilih folder."
                )
                .setPositiveButton("Pilih Google Drive") { _, _ -> launchBackupFolderPicker() }
                .setNegativeButton("Tetap pakai folder ini") { _, _ -> connectBackupFolder(uri) }
                .show()
        }
    }

    private val restoreBackupLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) readAndConfirmRestore(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        TaskRepository.init(applicationContext)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityPengaturanBinding.inflate(layoutInflater)
        setContentView(binding.root)

        NavigationHelper.applySystemBarInsets(binding.rootPengaturan)
        NavigationHelper.setupBottomNavigation(this, R.id.nav_pengaturan)

        val content = binding.contentPengaturan
        content.btnNotifications.setOnClickListener {
            NavigationHelper.showNotificationsDialog(this)
        }

        content.btnEditProfile.setOnClickListener {
            showEditProfileDialog()
        }

        val changeAvatar = {
            if (!isUploadingAvatar) {
                showAvatarSourceChooser()
            }
        }
        content.ivProfileAvatar.setOnClickListener { changeAvatar() }
        content.ivTopAvatar.setOnClickListener { changeAvatar() }
        content.btnChangeAvatar.setOnClickListener { changeAvatar() }
        content.btnGantiFoto.setOnClickListener { changeAvatar() }

        content.switchDeadlineReminder.setOnCheckedChangeListener { _, isChecked ->
            if (updatingSwitches) return@setOnCheckedChangeListener
            val current = TaskRepository.getAppPreferences()
            TaskRepository.updatePreferences(current.copy(deadlineReminder = isChecked)) { result ->
                result.onFailure { err ->
                    Toast.makeText(this, err.message ?: "Gagal menyimpan preferensi", Toast.LENGTH_SHORT).show()
                }
            }
            if (isChecked && !PermissionHelper.hasNotificationPermission(this)) {
                pendingTestReminderAfterPermission = false
                PermissionHelper.requestNotificationWithRationale(
                    activity = this,
                    launcher = notificationPermissionLauncher,
                    onAlreadyGranted = {}
                )
            }
        }

        content.switchDailySummary.setOnCheckedChangeListener { _, isChecked ->
            if (updatingSwitches) return@setOnCheckedChangeListener
            val current = TaskRepository.getAppPreferences()
            TaskRepository.updatePreferences(current.copy(dailySummary = isChecked)) { result ->
                result.onFailure { err ->
                    Toast.makeText(this, err.message ?: "Gagal menyimpan preferensi", Toast.LENGTH_SHORT).show()
                }
            }
            if (isChecked && !PermissionHelper.hasNotificationPermission(this)) {
                pendingTestReminderAfterPermission = false
                PermissionHelper.requestNotificationWithRationale(
                    activity = this,
                    launcher = notificationPermissionLauncher,
                    onAlreadyGranted = {}
                )
            }
        }

        content.rowReminderInterval.setOnClickListener {
            val intervals = arrayOf("3 Jam Sebelumnya", "1 Hari Sebelumnya", "2 Hari Sebelumnya", "3 Hari Sebelumnya")
            MaterialAlertDialogBuilder(this)
                .setTitle("Waktu Pengingat Standar")
                .setItems(intervals) { _, which ->
                    val current = TaskRepository.getAppPreferences()
                    TaskRepository.updatePreferences(current.copy(reminderInterval = intervals[which])) { result ->
                        result.onFailure { err ->
                            Toast.makeText(this, err.message ?: "Gagal menyimpan interval", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                .show()
        }

        content.rowTestReminder.setOnClickListener {
            pendingTestReminderAfterPermission = true
            PermissionHelper.requestNotificationWithRationale(
                activity = this,
                launcher = notificationPermissionLauncher,
                onAlreadyGranted = {
                    pendingTestReminderAfterPermission = false
                    triggerInstantReminderTest(logOnlyNotice = false)
                },
                onContinueWithoutPermission = {
                    pendingTestReminderAfterPermission = false
                    triggerInstantReminderTest(logOnlyNotice = true)
                }
            )
        }

        content.btnThemeLight.setOnClickListener { selectTheme(AppThemeMode.LIGHT) }
        content.btnThemeDark.setOnClickListener { selectTheme(AppThemeMode.DARK) }
        content.btnThemeSystem.setOnClickListener { selectTheme(AppThemeMode.SYSTEM) }

        content.rowBackupData.setOnClickListener {
            showBackupDialog()
        }

        content.rowClearCompleted.setOnClickListener {
            val completedCount = TaskRepository.getAllTasks().count { it.status == TaskStatus.COMPLETED }
            if (completedCount == 0) {
                Toast.makeText(this, "Tidak ada tugas selesai untuk dibersihkan", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            MaterialAlertDialogBuilder(this)
                .setTitle("Hapus Semua Tugas Selesai?")
                .setMessage("Sebanyak $completedCount arsip tugas yang telah selesai akan dihapus permanen.")
                .setPositiveButton("Hapus") { _, _ ->
                    TaskRepository.clearCompletedTasks { result ->
                        result.onSuccess { removed ->
                            Toast.makeText(this, "$removed tugas selesai telah dibersihkan", Toast.LENGTH_SHORT).show()
                        }.onFailure { err ->
                            Toast.makeText(this, err.message ?: "Gagal membersihkan tugas selesai", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                .setNegativeButton("Batal", null)
                .show()
        }

        content.rowFeedback.setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle("Masukan & Dukungan")
                .setMessage("Punya saran fitur atau menemukan kendala? Hubungi tim Student Task Manager di support@studenttask.id")
                .setPositiveButton("Oke", null)
                .show()
        }

        content.rowPrivacyPolicy.setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle("Kebijakan Privasi")
                .setMessage("Seluruh data tugas kuliah dan profil akademik disimpan aman secara lokal di perangkatmu dan hanya disinkronkan saat kamu mengaktifkan cadangan.")
                .setPositiveButton("Mengerti", null)
                .show()
        }

        content.btnLogout.setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle("Keluar dari Akun?")
                .setMessage("Kamu akan keluar dari sesi akun ${TaskRepository.getUserProfile().name}.")
                .setPositiveButton("Keluar") { _, _ ->
                    TaskRepository.logout {
                        Toast.makeText(this, "Sesi akun berhasil dikeluarkan", Toast.LENGTH_SHORT).show()
                        NavigationHelper.openLoginFresh(this)
                    }
                }
                .setNegativeButton("Batal", null)
                .show()
        }

        TaskRepository.addListener(repoListener)
        renderSettings()
    }

    private fun triggerInstantReminderTest(logOnlyNotice: Boolean) {
        ReminderScheduler.scheduleInstantTestReminder(this, null)
        val msg = if (logOnlyNotice) {
            "WorkManager berjalan & mencatat notifikasi ke server (izin notifikasi perangkat nonaktif)"
        } else {
            "Pengingat WorkManager dijadwalkan dalam 2 detik"
        }
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    override fun onResume() {
        super.onResume()
        findViewById<BottomNavigationView>(R.id.bottomNavigation).selectedItemId = R.id.nav_pengaturan
        renderSettings()
        TaskRepository.syncFromServer()
    }

    override fun onDestroy() {
        super.onDestroy()
        TaskRepository.removeListener(repoListener)
    }

    private fun selectTheme(mode: AppThemeMode) {
        val current = TaskRepository.getAppPreferences()
        if (current.themeMode == mode) return
        TaskRepository.updatePreferences(current.copy(themeMode = mode)) { result ->
            result.onFailure { err ->
                Toast.makeText(this, err.message ?: "Gagal menyimpan tema", Toast.LENGTH_SHORT).show()
            }
        }
        NavigationHelper.applySavedTheme(mode)
    }

    private fun renderSettings() {
        val content = binding.contentPengaturan
        val profile = TaskRepository.getUserProfile()
        val prefs = TaskRepository.getAppPreferences()

        content.tvProfileName.text = profile.name
        content.tvProfileMajorUni.text = "${profile.major} • ${profile.university}"
        content.tvProfileNim.text = "NIM: ${profile.nim}"
        content.tvProfileSemester.text = profile.semester
        renderAvatar(profile.avatarUrl)

        updatingSwitches = true
        content.switchDeadlineReminder.isChecked = prefs.deadlineReminder
        content.switchDailySummary.isChecked = prefs.dailySummary
        updatingSwitches = false

        content.tvReminderIntervalValue.text = "${prefs.reminderInterval} ›"

        val completedCount = TaskRepository.getAllTasks().count { it.status == TaskStatus.COMPLETED }
        content.tvClearCompletedSub.text = "Bersihkan $completedCount arsip tugas yang telah tuntas"

        val activeBlue = ContextCompat.getColor(this, R.color.primary_blue)
        val primaryText = ContextCompat.getColor(this, R.color.text_primary)
        val secondaryText = ContextCompat.getColor(this, R.color.text_secondary)
        val mutedText = ContextCompat.getColor(this, R.color.text_muted)

        val isLight = prefs.themeMode == AppThemeMode.LIGHT
        content.btnThemeLight.setBackgroundResource(if (isLight) R.drawable.bg_theme_selected else R.drawable.bg_card_subtle_rounded)
        content.imgThemeLight.setColorFilter(if (isLight) activeBlue else secondaryText)
        content.tvThemeLightTitle.setTextColor(if (isLight) activeBlue else primaryText)
        content.tvThemeLightSub.text = if (isLight) "Aktif" else "Siang hari"
        content.tvThemeLightSub.setTextColor(if (isLight) activeBlue else mutedText)

        val isDark = prefs.themeMode == AppThemeMode.DARK
        content.btnThemeDark.setBackgroundResource(if (isDark) R.drawable.bg_theme_selected else R.drawable.bg_card_subtle_rounded)
        content.imgThemeDark.setColorFilter(if (isDark) activeBlue else secondaryText)
        content.tvThemeDarkTitle.setTextColor(if (isDark) activeBlue else primaryText)
        content.tvThemeDarkSub.text = if (isDark) "Aktif" else "Malam hari"
        content.tvThemeDarkSub.setTextColor(if (isDark) activeBlue else mutedText)

        val isSystem = prefs.themeMode == AppThemeMode.SYSTEM
        content.btnThemeSystem.setBackgroundResource(if (isSystem) R.drawable.bg_theme_selected else R.drawable.bg_card_subtle_rounded)
        content.imgThemeSystem.setColorFilter(if (isSystem) activeBlue else secondaryText)
        content.tvThemeSystemTitle.setTextColor(if (isSystem) activeBlue else primaryText)
        content.tvThemeSystemSub.text = if (isSystem) "Aktif" else "Otomatis"
        content.tvThemeSystemSub.setTextColor(if (isSystem) activeBlue else mutedText)

        renderBackupStatus()
    }

    private fun showBackupDialog() {
        val treeUri = BackupStore.getTreeUri(this)
        val connected = treeUri != null
        val providerLabel = BackupStore.getProviderLabel(this) ?: "Google Drive"

        val actions = mutableListOf<Pair<String, () -> Unit>>()
        actions.add(
            (if (connected) "Cadangkan sekarang ke $providerLabel" else "Hubungkan folder Google Drive") to {
                if (connected) treeUri?.let { performBackup(it) } else launchBackupFolderPicker()
            }
        )
        actions.add("Pulihkan dari file cadangan" to { launchRestoreFilePicker() })
        if (connected) {
            actions.add("Ganti folder cadangan" to { launchBackupFolderPicker() })
            actions.add("Putuskan folder cadangan" to { confirmDisconnectBackupFolder() })
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, dp(4))
        }
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle("Cadangkan & Pulihkan Data")
            .setMessage(
                if (connected) {
                    "Cadangan berisi profil, preferensi, mata kuliah, dan seluruh tugas beserta subtugas. " +
                        "File disimpan sebagai .json di $providerLabel."
                } else {
                    "Hubungkan folder Google Drive agar file cadangan .json tersimpan langsung di akun Google Anda. " +
                        "Aplikasi hanya meminta akses ke folder yang Anda pilih."
                }
            )
            .setView(container)
            .setNegativeButton("Tutup", null)
            .create()

        actions.forEach { (label, action) ->
            val row = TextView(this).apply {
                text = label
                textSize = 16f
                setTextColor(ContextCompat.getColor(this@PengaturanActivity, R.color.text_primary))
                setPadding(dp(24), dp(16), dp(24), dp(16))
                isClickable = true
                isFocusable = true
                val ripple = TypedValue()
                theme.resolveAttribute(android.R.attr.selectableItemBackground, ripple, true)
                if (ripple.resourceId != 0) setBackgroundResource(ripple.resourceId)
                setOnClickListener {
                    dialog.dismiss()
                    action()
                }
            }
            container.addView(row)
        }

        dialog.show()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun launchBackupFolderPicker() {
        if (isBackingUp || isRestoringBackup) return
        MaterialAlertDialogBuilder(this)
            .setTitle("Pilih Folder Google Drive")
            .setMessage(
                "Pada layar berikutnya:\n\n" +
                    "1. Ketuk menu \u2630 lalu pilih Google Drive.\n" +
                    "2. Buka folder tujuan, misalnya TugasKuliah.\n" +
                    "3. Ketuk \"Gunakan folder ini\" / \"Izinkan\".\n\n" +
                    "Setelah terhubung, pencadangan berikutnya cukup satu ketuk."
            )
            .setPositiveButton("Lanjut") { _, _ ->
                runCatching { backupFolderLauncher.launch(null) }
                    .onFailure {
                        Toast.makeText(
                            this,
                            "Pemilih folder tidak tersedia. Pastikan aplikasi Google Drive terpasang.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun connectBackupFolder(uri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { contentResolver.takePersistableUriPermission(uri, flags) }
        val label = BackupStore.providerLabel(this, uri)
        BackupStore.saveTreeUri(this, uri, label)
        renderBackupStatus()
        Toast.makeText(this, "Folder cadangan terhubung: $label", Toast.LENGTH_SHORT).show()
        performBackup(uri)
    }

    private fun performBackup(treeUri: Uri) {
        if (isBackingUp || isRestoringBackup) return
        isBackingUp = true
        val content = binding.contentPengaturan
        content.tvBackupStatus.text = "Sedang mencadangkan..."

        val json = TaskRepository.buildBackupJson()
        val appContext = applicationContext

        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { BackupStore.writeBackup(appContext, treeUri, json) }
            }
            isBackingUp = false
            renderBackupStatus()

            result.onSuccess { info ->
                Toast.makeText(
                    this@PengaturanActivity,
                    "Cadangan tersimpan di ${info.providerLabel}: ${info.name} (${formatFileSize(info.sizeBytes)})",
                    Toast.LENGTH_LONG
                ).show()
            }.onFailure { error ->
                Toast.makeText(
                    this@PengaturanActivity,
                    "Gagal mencadangkan: ${error.message ?: "terjadi kesalahan"}",
                    Toast.LENGTH_LONG
                ).show()
                if (error is SecurityException) {
                    BackupStore.clearTreeUri(this@PengaturanActivity)
                    renderBackupStatus()
                }
            }
        }
    }

    private fun launchRestoreFilePicker() {
        if (isBackingUp || isRestoringBackup) return
        runCatching {
            restoreBackupLauncher.launch(
                arrayOf("application/json", "application/octet-stream", "text/plain")
            )
        }.onFailure {
            Toast.makeText(
                this,
                "Tidak ada aplikasi file picker untuk membuka file cadangan.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun readAndConfirmRestore(uri: Uri) {
        lifecycleScope.launch {
            val readResult = withContext(Dispatchers.IO) {
                runCatching {
                    val name = BackupStore.displayName(this@PengaturanActivity, uri)
                    val text = BackupStore.readText(this@PengaturanActivity, uri)
                    name to text
                }
            }
            readResult.onSuccess { (name, text) ->
                val username = TaskRepository.getUserProfile().username
                MaterialAlertDialogBuilder(this@PengaturanActivity)
                    .setTitle("Pulihkan Data dari Cadangan?")
                    .setMessage(
                        "File: $name\nAkun: $username\n\n" +
                            "Tugas yang belum ada akan ditambahkan dan tugas yang sudah ada akan diperbarui. " +
                            "Foto/berkas lampiran tidak ikut karena file cadangan hanya berisi data teks."
                    )
                    .setPositiveButton("Pulihkan") { _, _ -> performRestore(text) }
                    .setNegativeButton("Batal", null)
                    .show()
            }.onFailure { error ->
                Toast.makeText(
                    this@PengaturanActivity,
                    "Gagal membaca cadangan: ${error.message ?: "file tidak valid"}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun performRestore(json: String) {
        if (isRestoringBackup) return
        isRestoringBackup = true
        val content = binding.contentPengaturan
        content.tvBackupStatus.text = "Sedang memulihkan cadangan..."

        TaskRepository.restoreBackup(json) { result ->
            isRestoringBackup = false
            renderBackupStatus()
            result.onSuccess { summary ->
                val details = buildList {
                    add("${summary.tasksCreated} tugas baru")
                    add("${summary.tasksUpdated} tugas diperbarui")
                    if (summary.subTasksRestored > 0) add("${summary.subTasksRestored} subtugas")
                }.joinToString(", ")

                Toast.makeText(
                    this,
                    "Pemulihan selesai: $details",
                    Toast.LENGTH_LONG
                ).show()

                if (summary.attachmentsSkipped > 0) {
                    MaterialAlertDialogBuilder(this)
                        .setTitle("Catatan Pemulihan")
                        .setMessage(
                            "${summary.attachmentsSkipped} foto/berkas lampiran tidak ikut dipulihkan karena " +
                                "file cadangan hanya menyimpan data teks. Silakan unggah ulang foto pada tugas terkait."
                        )
                        .setPositiveButton("Mengerti", null)
                        .show()
                }

                TaskRepository.syncFromServer { renderSettings() }
                renderSettings()
            }.onFailure { error ->
                Toast.makeText(
                    this,
                    "Gagal memulihkan cadangan: ${error.message ?: "terjadi kesalahan"}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun confirmDisconnectBackupFolder() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Putuskan Folder Cadangan?")
            .setMessage(
                "Aplikasi akan berhenti menyimpan cadangan otomatis ke folder ini. " +
                    "File cadangan yang sudah ada di Google Drive tidak dihapus."
            )
            .setPositiveButton("Putuskan") { _, _ ->
                BackupStore.clearTreeUri(this)
                renderBackupStatus()
                Toast.makeText(this, "Folder cadangan diputuskan", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun renderBackupStatus() {
        val content = binding.contentPengaturan
        val last = BackupStore.lastBackup(this)
        val connected = BackupStore.getTreeUri(this) != null

        content.tvBackupStatus.text = when {
            last != null -> {
                val time = SimpleDateFormat("d MMM yyyy HH:mm", Locale("id", "ID"))
                    .format(Date(last.epochMillis))
                "Tersimpan di ${last.providerLabel} • $time • ${formatFileSize(last.sizeBytes)}"
            }
            connected -> "Folder ${BackupStore.getProviderLabel(this) ?: "cadangan"} terhubung • Belum ada cadangan"
            else -> "Belum ada cadangan • Ketuk untuk mulai"
        }
    }

    private fun formatFileSize(bytes: Long): String = when {
        bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
        bytes >= 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        else -> "$bytes B"
    }

    private fun renderAvatar(avatarUrl: String) {
        val content = binding.contentPengaturan
        if (avatarUrl.isBlank()) {
            loadedAvatarUrl = null
            content.ivProfileAvatar.setImageResource(R.drawable.ic_avatar_student)
            content.ivTopAvatar.setImageResource(R.drawable.ic_avatar_student)
            return
        }
        if (avatarUrl == loadedAvatarUrl) return
        loadedAvatarUrl = avatarUrl
        lifecycleScope.launch {
            val bitmap = ImageUploadHelper.loadImageBitmapFromServer(avatarUrl)
            if (bitmap != null && avatarUrl == loadedAvatarUrl) {
                content.ivProfileAvatar.setImageBitmap(bitmap)
                content.ivTopAvatar.setImageBitmap(bitmap)
            }
        }
    }

    private fun showAvatarSourceChooser() {
        val options = arrayOf("Ambil Foto (Kamera)", "Pilih dari Galeri")
        MaterialAlertDialogBuilder(this)
            .setTitle("Ganti Foto Profil")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> PermissionHelper.requestCameraWithRationale(
                        activity = this,
                        launcher = cameraPermissionLauncher,
                        onAlreadyGranted = { launchAvatarCamera() }
                    )
                    1 -> PermissionHelper.requestStorageMediaWithRationale(
                        activity = this,
                        launcher = storagePermissionLauncher,
                        onAlreadyGranted = { launchAvatarGallery() }
                    )
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun launchAvatarCamera() {
        // Coba buka kamera langsung; lihat catatan di DetailTugasActivity.
        runCatching {
            val (uri, file) = ImageUploadHelper.createCameraPhotoUri(this)
            pendingAvatarUri = uri
            pendingAvatarFile = file
            takePictureLauncher.launch(uri)
        }.onFailure { err ->
            pendingAvatarFile?.delete()
            pendingAvatarUri = null
            pendingAvatarFile = null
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
                    "Aplikasi tetap berjalan normal — pilih foto profil dari Galeri."
            )
            .setPositiveButton("Pilih dari Galeri") { _, _ ->
                PermissionHelper.requestStorageMediaWithRationale(
                    activity = this,
                    launcher = storagePermissionLauncher,
                    onAlreadyGranted = { launchAvatarGallery() }
                )
            }
            .setNegativeButton("Tutup", null)
            .show()
    }

    private fun launchAvatarGallery() {
        runCatching {
            pickAvatarLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        }.onFailure {
            fallbackAvatarGalleryLauncher.launch("image/*")
        }
    }

    private fun compressAndUploadAvatar(uri: Uri, displayName: String) {
        if (isUploadingAvatar) return
        isUploadingAvatar = true
        Toast.makeText(this, "Mengompres & mengunggah foto profil...", Toast.LENGTH_SHORT).show()

        lifecycleScope.launch {
            val compressed = runCatching {
                ImageUploadHelper.compressUriToJpegFile(this@PengaturanActivity, uri)
            }
            pendingAvatarFile?.delete()
            pendingAvatarFile = null

            compressed.onSuccess { imageFile ->
                TaskRepository.uploadProfileAvatar(imageFile, displayName) { result ->
                    isUploadingAvatar = false
                    result.onSuccess {
                        loadedAvatarUrl = null
                        Toast.makeText(
                            this@PengaturanActivity,
                            "Foto profil berhasil diperbarui",
                            Toast.LENGTH_SHORT
                        ).show()
                        renderSettings()
                    }.onFailure { err ->
                        Toast.makeText(
                            this@PengaturanActivity,
                            err.message ?: "Gagal mengunggah foto profil",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }.onFailure { err ->
                isUploadingAvatar = false
                Toast.makeText(
                    this@PengaturanActivity,
                    err.message ?: "Gagal memproses foto profil",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun showEditProfileDialog() {
        val current = TaskRepository.getUserProfile()

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(56, 28, 56, 12)
        }
        val etName = EditText(this).apply {
            hint = "Nama Lengkap"
            setText(current.name)
        }
        val etMajor = EditText(this).apply {
            hint = "Program Studi"
            setText(current.major)
        }
        val etUni = EditText(this).apply {
            hint = "Universitas"
            setText(current.university)
        }
        val etNim = EditText(this).apply {
            hint = "NIM"
            setText(current.nim)
        }
        val etSemester = EditText(this).apply {
            hint = "Semester"
            setText(current.semester)
        }
        layout.addView(etName)
        layout.addView(etMajor)
        layout.addView(etUni)
        layout.addView(etNim)
        layout.addView(etSemester)

        MaterialAlertDialogBuilder(this)
            .setTitle("Edit Profil Mahasiswa")
            .setView(layout)
            .setPositiveButton("Simpan") { _, _ ->
                TaskRepository.updateUserProfile(
                    current.copy(
                        name = etName.text.toString().trim().ifEmpty { current.name },
                        major = etMajor.text.toString().trim().ifEmpty { current.major },
                        university = etUni.text.toString().trim().ifEmpty { current.university },
                        nim = etNim.text.toString().trim().ifEmpty { current.nim },
                        semester = etSemester.text.toString().trim().ifEmpty { current.semester }
                    )
                ) { result ->
                    result.onSuccess {
                        Toast.makeText(this, "Profil berhasil diperbarui", Toast.LENGTH_SHORT).show()
                    }.onFailure { err ->
                        Toast.makeText(this, err.message ?: "Gagal memperbarui profil", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }
}
