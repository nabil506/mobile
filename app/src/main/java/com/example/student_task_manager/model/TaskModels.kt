package com.example.student_task_manager.model

import java.time.LocalDate
import java.util.UUID

enum class TaskPriority(val label: String, val badgeLabel: String, val urgencyNote: String) {
    LOW("Rendah", "Prioritas Rendah", "Santai"),
    MEDIUM("Sedang", "Prioritas Sedang", "Terjadwal"),
    HIGH("Tinggi", "Prioritas Tinggi", "Wajib Tuntas")
}

enum class TaskStatus(val label: String, val chipLabel: String) {
    NOT_STARTED("Belum Mulai", "Belum Dikerjakan"),
    IN_PROGRESS("Sedang Jalan", "Dalam Proses"),
    COMPLETED("Selesai", "Selesai")
}

enum class AppThemeMode(val prefValue: Int, val label: String) {
    LIGHT(0, "Terang"),
    DARK(1, "Gelap"),
    SYSTEM(2, "Sistem");

    companion object {
        fun fromPref(value: Int): AppThemeMode = entries.firstOrNull { it.prefValue == value } ?: LIGHT
    }
}

data class SubTask(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val isCompleted: Boolean = false,
    val inProgress: Boolean = false
)

data class TaskAttachment(
    val id: String = "",
    val taskId: String = "",
    val type: String = "file",
    val displayName: String = "",
    val urlOrPath: String = "",
    val mimeType: String? = null,
    val sizeBytes: Long? = null
) {
    val isImage: Boolean
        get() = type.equals("image", ignoreCase = true) ||
            (mimeType?.startsWith("image/", ignoreCase = true) == true)
}

data class NotificationItem(
    val id: String = "",
    val taskId: String? = null,
    val taskTitle: String? = null,
    val courseCode: String? = null,
    val type: String = "deadline_custom",
    val title: String = "",
    val message: String = "",
    val isRead: Boolean = false,
    val scheduledAt: String? = null,
    val sentAt: String? = null,
    val createdAt: String? = null
)

data class TaskItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val courseCode: String,
    val courseName: String,
    val semesterLabel: String = "Semester 5",
    val lecturer: String = "Dr. Ir. Budi Raharjo, M.T.",
    val description: String,
    val dueDate: LocalDate,
    val dueTime: String = "23:59",
    val createdDate: LocalDate = LocalDate.now().minusDays(5),
    val category: String = "Praktikum & Proyek",
    val weightLabel: String = "Bobot: 20% Nilai",
    val priority: TaskPriority = TaskPriority.MEDIUM,
    val status: TaskStatus = TaskStatus.NOT_STARTED,
    val reminderEnabled: Boolean = true,
    val repoLink: String = "",
    val attachmentName: String = "",
    val attachments: List<TaskAttachment> = emptyList(),
    val subTasks: List<SubTask> = emptyList(),
    val courseId: Int = 1,
    val apiProgressPercent: Int? = null,
    val reminderOffsetMinutes: Int? = null,
    val effectiveReminderMinutes: Int = 1440
) {
    val progressPercent: Int
        get() {
            if (status == TaskStatus.COMPLETED) return 100
            if (subTasks.isNotEmpty()) {
                val done = subTasks.count { it.isCompleted }
                return ((done * 100f) / subTasks.size).toInt()
            }
            if (apiProgressPercent != null) {
                return apiProgressPercent.coerceIn(0, 100)
            }
            return when (status) {
                TaskStatus.NOT_STARTED -> 0
                TaskStatus.IN_PROGRESS -> 50
                TaskStatus.COMPLETED -> 100
            }
        }

    val completedSubTaskCount: Int
        get() = subTasks.count { it.isCompleted }
}

data class UserProfile(
    val username: String = "admin",
    val name: String = "Bagus Pratama",
    val major: String = "Teknik Informatika",
    val university: String = "Universitas Indonesia",
    val nim: String = "2106012345",
    val semester: String = "Semester 5",
    val isActive: Boolean = true,
    val email: String = "bagus.pratama@ui.ac.id",
    val avatarUrl: String = ""
)

data class AppPreferences(
    val deadlineReminder: Boolean = true,
    val dailySummary: Boolean = true,
    val reminderInterval: String = "1 Hari Sebelumnya",
    val themeMode: AppThemeMode = AppThemeMode.LIGHT,
    val googleCalendarSynced: Boolean = true
)

data class CourseOption(
    val code: String,
    val name: String,
    val lecturer: String,
    val id: Int = 0
)
