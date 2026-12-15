package com.example.student_task_manager.network

import com.example.student_task_manager.model.AppPreferences
import com.example.student_task_manager.model.AppThemeMode
import com.example.student_task_manager.model.CourseOption
import com.example.student_task_manager.model.NotificationItem
import com.example.student_task_manager.model.SubTask
import com.example.student_task_manager.model.TaskAttachment
import com.example.student_task_manager.model.TaskItem
import com.example.student_task_manager.model.TaskPriority
import com.example.student_task_manager.model.TaskStatus
import com.example.student_task_manager.model.UserProfile
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private val API_DATETIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

fun CourseDto.toDomain(): CourseOption = CourseOption(
    code = kode_mk,
    name = nama_mk,
    lecturer = nama_dosen?.takeIf { it.isNotBlank() } ?: "Dosen Pengampu",
    id = id
)

fun TaskDto.toDomain(existing: TaskItem? = null): TaskItem {
    val parsedDueDateTime = parseDueDateTime(deadline_at)
    val parsedCreatedDate = parseDateOnly(tanggal_rilis) ?: existing?.createdDate ?: LocalDate.now()

    val mappedSubTasks = subtasks?.map { it.toDomain() } ?: existing?.subTasks.orEmpty()

    val linkAttachment = attachments?.firstOrNull { it.tipe == "link" }
    val fileAttachment = attachments?.firstOrNull { it.tipe == "file" }

    val mappedAttachments = attachments?.map { it.toDomain() } ?: existing?.attachments.orEmpty()

    val resolvedRepoLink = if (attachments != null) {
        linkAttachment?.nama_tampilan?.ifBlank { linkAttachment.url_atau_path }.orEmpty()
    } else {
        existing?.repoLink.orEmpty()
    }

    val resolvedAttachmentName = if (attachments != null) {
        fileAttachment?.nama_tampilan.orEmpty()
    } else {
        existing?.attachmentName.orEmpty()
    }

    val semesterText = when {
        nomor_semester != null && nomor_semester > 0 -> "Semester $nomor_semester"
        !nama_semester.isNullOrBlank() -> nama_semester
        else -> existing?.semesterLabel ?: "Semester 5"
    }

    return TaskItem(
        id = id.toString(),
        title = judul,
        courseCode = kode_mk.orEmpty().ifBlank { existing?.courseCode ?: "IF3000" },
        courseName = nama_mk.orEmpty().ifBlank { existing?.courseName ?: "Umum" },
        semesterLabel = semesterText,
        lecturer = nama_dosen?.takeIf { it.isNotBlank() } ?: existing?.lecturer ?: "Dosen Pengampu",
        description = deskripsi.orEmpty(),
        dueDate = parsedDueDateTime.first,
        dueTime = parsedDueDateTime.second,
        createdDate = parsedCreatedDate,
        category = nama_kategori?.takeIf { it.isNotBlank() } ?: existing?.category ?: "Praktikum & Proyek",
        weightLabel = formatWeightLabel(bobot_nilai),
        priority = priorityFromApi(prioritas),
        status = statusFromApi(status),
        reminderEnabled = is_reminder_aktif != 0,
        repoLink = resolvedRepoLink,
        attachmentName = resolvedAttachmentName,
        attachments = mappedAttachments,
        subTasks = mappedSubTasks,
        courseId = course_id,
        apiProgressPercent = persen_progres,
        reminderOffsetMinutes = reminder_offset_menit ?: existing?.reminderOffsetMinutes,
        effectiveReminderMinutes = efektif_reminder_menit ?: existing?.effectiveReminderMinutes ?: 1440
    )
}

fun AttachmentDto.toDomain(): TaskAttachment = TaskAttachment(
    id = id.toString(),
    taskId = task_id.toString(),
    type = tipe,
    displayName = nama_tampilan,
    urlOrPath = url_atau_path,
    mimeType = mime_type,
    sizeBytes = ukuran_byte
)

fun NotificationDto.toDomain(): NotificationItem = NotificationItem(
    id = id.toString(),
    taskId = task_id?.toString(),
    taskTitle = judul_tugas,
    courseCode = kode_mk,
    type = tipe,
    title = judul,
    message = pesan,
    isRead = is_dibaca != 0,
    scheduledAt = dijadwalkan_at,
    sentAt = terkirim_at,
    createdAt = created_at
)

fun SubTaskDto.toDomain(): SubTask = SubTask(
    id = id.toString(),
    title = judul,
    isCompleted = status == "selesai",
    inProgress = status == "sedang_dikerjakan"
)

fun ProfileDto.toDomain(): UserProfile = UserProfile(
    username = username,
    name = nama_lengkap.ifBlank { "Mahasiswa" },
    major = program_studi.ifBlank { "Teknik Informatika" },
    university = universitas.ifBlank { "Universitas" },
    nim = nim,
    semester = "Semester $semester_saat_ini",
    isActive = status_akademik == "aktif",
    email = email,
    avatarUrl = avatar_url.orEmpty()
)

fun PreferencesDto.toDomain(googleCalendarSynced: Boolean): AppPreferences = AppPreferences(
    deadlineReminder = notif_deadline_aktif != 0,
    dailySummary = notif_ringkasan_harian_aktif != 0,
    reminderInterval = reminderIntervalLabelFromMinutes(interval_pengingat_menit),
    themeMode = themeModeFromApi(tema),
    googleCalendarSynced = googleCalendarSynced
)

fun TaskItem.toCreateRequest(resolvedCourseId: Int): CreateTaskRequest = CreateTaskRequest(
    judul = title,
    course_id = resolvedCourseId,
    deskripsi = description,
    deadline_at = formatDeadlineForApi(dueDate, dueTime),
    prioritas = priority.toApiString(),
    status = status.toApiString(),
    is_reminder_aktif = if (reminderEnabled) 1 else 0,
    reminder_offset_menit = reminderOffsetMinutes
)

fun TaskItem.toUpdateRequest(resolvedCourseId: Int): UpdateTaskRequest = UpdateTaskRequest(
    judul = title,
    course_id = resolvedCourseId,
    deskripsi = description,
    deadline_at = formatDeadlineForApi(dueDate, dueTime),
    prioritas = priority.toApiString(),
    status = status.toApiString(),
    is_reminder_aktif = if (reminderEnabled) 1 else 0,
    reminder_offset_menit = reminderOffsetMinutes
)

fun UserProfile.toUpdateRequest(): UpdateProfileRequest {
    val semesterNumber = Regex("\\d+").find(semester)?.value?.toIntOrNull()?.coerceIn(1, 14) ?: 1
    return UpdateProfileRequest(
        nim = nim,
        nama_lengkap = name,
        email = email.ifBlank { "mahasiswa@kampus.ac.id" },
        program_studi = major,
        universitas = university,
        semester_saat_ini = semesterNumber,
        status_akademik = if (isActive) "aktif" else "nonaktif"
    )
}

fun AppPreferences.toUpdateRequest(dailySummaryTime: String = "07:00:00"): UpdatePreferencesRequest =
    UpdatePreferencesRequest(
        notif_deadline_aktif = if (deadlineReminder) 1 else 0,
        notif_ringkasan_harian_aktif = if (dailySummary) 1 else 0,
        waktu_ringkasan_harian = dailySummaryTime,
        interval_pengingat_menit = reminderMinutesFromLabel(reminderInterval),
        tema = themeMode.toApiString()
    )

fun formatDeadlineForApi(dueDate: LocalDate, dueTime: String): String {
    val parts = dueTime.trim().split(":")
    val hour = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: 23
    val minute = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: 59
    val formattedTime = String.format("%02d:%02d:00", hour, minute)
    return "$dueDate $formattedTime"
}

fun TaskPriority.toApiString(): String = when (this) {
    TaskPriority.LOW -> "rendah"
    TaskPriority.MEDIUM -> "sedang"
    TaskPriority.HIGH -> "tinggi"
}

fun priorityFromApi(value: String?): TaskPriority = when (value?.lowercase()) {
    "rendah" -> TaskPriority.LOW
    "tinggi" -> TaskPriority.HIGH
    else -> TaskPriority.MEDIUM
}

fun TaskStatus.toApiString(): String = when (this) {
    TaskStatus.NOT_STARTED -> "belum_dimulai"
    TaskStatus.IN_PROGRESS -> "sedang_dikerjakan"
    TaskStatus.COMPLETED -> "selesai"
}

fun statusFromApi(value: String?): TaskStatus = when (value?.lowercase()) {
    "sedang_dikerjakan" -> TaskStatus.IN_PROGRESS
    "selesai" -> TaskStatus.COMPLETED
    else -> TaskStatus.NOT_STARTED
}

fun AppThemeMode.toApiString(): String = when (this) {
    AppThemeMode.LIGHT -> "terang"
    AppThemeMode.DARK -> "gelap"
    AppThemeMode.SYSTEM -> "sistem"
}

fun themeModeFromApi(value: String?): AppThemeMode = when (value?.lowercase()) {
    "gelap" -> AppThemeMode.DARK
    "sistem" -> AppThemeMode.SYSTEM
    else -> AppThemeMode.LIGHT
}

fun reminderIntervalLabelFromMinutes(minutes: Int): String = when {
    minutes == 180 -> "3 Jam Sebelumnya"
    minutes == 1440 -> "1 Hari Sebelumnya"
    minutes == 2880 -> "2 Hari Sebelumnya"
    minutes == 4320 -> "3 Hari Sebelumnya"
    minutes > 0 && minutes % 1440 == 0 -> "${minutes / 1440} Hari Sebelumnya"
    minutes > 0 && minutes % 60 == 0 -> "${minutes / 60} Jam Sebelumnya"
    minutes > 0 -> "$minutes Menit Sebelumnya"
    else -> "1 Hari Sebelumnya"
}

fun reminderMinutesFromLabel(label: String): Int = when (label) {
    "3 Jam Sebelumnya" -> 180
    "1 Hari Sebelumnya" -> 1440
    "2 Hari Sebelumnya" -> 2880
    "3 Hari Sebelumnya" -> 4320
    else -> {
        val number = Regex("\\d+").find(label)?.value?.toIntOrNull()
        when {
            number != null && label.contains("Hari", ignoreCase = true) -> number * 1440
            number != null && label.contains("Jam", ignoreCase = true) -> number * 60
            number != null -> number
            else -> 1440
        }
    }
}

private fun parseDueDateTime(raw: String): Pair<LocalDate, String> {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) {
        return LocalDate.now() to "23:59"
    }
    runCatching {
        val dt = LocalDateTime.parse(trimmed, API_DATETIME_FORMATTER)
        return dt.toLocalDate() to String.format("%02d:%02d", dt.hour, dt.minute)
    }
    runCatching {
        val dt = LocalDateTime.parse(trimmed.replace(" ", "T"))
        return dt.toLocalDate() to String.format("%02d:%02d", dt.hour, dt.minute)
    }
    val dateOnly = parseDateOnly(trimmed.take(10)) ?: LocalDate.now()
    return dateOnly to "23:59"
}

private fun parseDateOnly(raw: String?): LocalDate? {
    if (raw.isNullOrBlank()) return null
    return runCatching { LocalDate.parse(raw.trim().take(10)) }.getOrNull()
}

private fun formatWeightLabel(rawWeight: String?): String {
    val numeric = rawWeight?.trim()?.toDoubleOrNull() ?: return "Bobot: -"
    val display = if (numeric % 1.0 == 0.0) {
        numeric.toInt().toString()
    } else {
        numeric.toString()
    }
    return "Bobot: $display% Nilai"
}
