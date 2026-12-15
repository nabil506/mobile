package com.example.student_task_manager.network

data class HealthResponse(
    val status: String = "",
    val database: String = "",
    val waktu: String = ""
)

data class BootstrapResponse(
    val profile: ProfileDto? = null,
    val preferences: PreferencesDto? = null,
    val courses: List<CourseDto> = emptyList(),
    val tasks: List<TaskDto> = emptyList(),
    val study_tip: StudyTipDto? = null,
    val notifications: List<NotificationDto> = emptyList()
)

data class CourseDto(
    val id: Int = 0,
    val user_id: Int = 1,
    val semester_id: Int = 1,
    val kode_mk: String = "",
    val nama_mk: String = "",
    val nama_dosen: String? = null,
    val sks: Int = 3,
    val warna_hex: String = "#2563EB"
)

data class TaskDto(
    val id: Int = 0,
    val user_id: Int = 1,
    val semester_id: Int = 1,
    val nama_semester: String? = null,
    val nomor_semester: Int? = null,
    val course_id: Int = 1,
    val kode_mk: String? = null,
    val nama_mk: String? = null,
    val nama_dosen: String? = null,
    val warna_mk: String? = null,
    val category_id: Int? = null,
    val nama_kategori: String? = null,
    val judul: String = "",
    val deskripsi: String? = null,
    val tanggal_rilis: String? = null,
    val deadline_at: String = "",
    val sisa_hari: Int? = null,
    val prioritas: String = "sedang",
    val status: String = "belum_dimulai",
    val bobot_nilai: String? = null,
    val is_reminder_aktif: Int = 1,
    val reminder_offset_menit: Int? = null,
    val efektif_reminder_menit: Int? = null,
    val total_subtugas: Int = 0,
    val subtugas_selesai: Int = 0,
    val persen_progres: Int = 0,
    val subtasks: List<SubTaskDto>? = null,
    val attachments: List<AttachmentDto>? = null
)

data class SubTaskDto(
    val id: Int = 0,
    val task_id: Int = 0,
    val judul: String = "",
    val status: String = "belum_dimulai",
    val urutan: Int = 0,
    val completed_at: String? = null
)

data class AttachmentDto(
    val id: Int = 0,
    val task_id: Int = 0,
    val tipe: String = "",
    val nama_tampilan: String = "",
    val url_atau_path: String = "",
    val mime_type: String? = null,
    val ukuran_byte: Long? = null,
    val created_at: String? = null
)

data class ProfileDto(
    val id: Int = 1,
    val username: String = "",
    val nim: String = "",
    val nama_lengkap: String = "",
    val email: String = "",
    val program_studi: String = "",
    val universitas: String = "",
    val semester_saat_ini: Int = 5,
    val status_akademik: String = "aktif",
    val avatar_url: String? = null
)

data class UploadAvatarResponse(
    val pesan: String = "",
    val profile: ProfileDto? = null
)

data class PreferencesDto(
    val user_id: Int = 1,
    val notif_deadline_aktif: Int = 1,
    val notif_ringkasan_harian_aktif: Int = 1,
    val waktu_ringkasan_harian: String = "07:00:00",
    val interval_pengingat_menit: Int = 1440,
    val tema: String = "terang"
)

data class StudyTipDto(
    val id: Int = 0,
    val konten: String = "",
    val tanggal_tampil: String? = null
)

data class NotificationDto(
    val id: Int = 0,
    val user_id: Int = 1,
    val task_id: Int? = null,
    val judul_tugas: String? = null,
    val kode_mk: String? = null,
    val nama_mk: String? = null,
    val tipe: String = "",
    val judul: String = "",
    val pesan: String = "",
    val is_dibaca: Int = 0,
    val dijadwalkan_at: String? = null,
    val terkirim_at: String? = null,
    val created_at: String? = null
)

data class CreateTaskRequest(
    val judul: String,
    val course_id: Int,
    val deskripsi: String,
    val deadline_at: String,
    val prioritas: String,
    val status: String,
    val is_reminder_aktif: Int,
    val reminder_offset_menit: Int? = null
)

data class UpdateTaskRequest(
    val judul: String,
    val course_id: Int,
    val deskripsi: String,
    val deadline_at: String,
    val prioritas: String,
    val status: String,
    val is_reminder_aktif: Int,
    val reminder_offset_menit: Int? = null
)

data class PatchTaskReminderRequest(
    val is_reminder_aktif: Int,
    val reminder_offset_menit: Int? = null
)

data class UploadAttachmentResponse(
    val pesan: String = "",
    val attachment: AttachmentDto? = null,
    val task: TaskDto? = null
)

data class DeleteAttachmentResponse(
    val pesan: String = "",
    val task: TaskDto? = null
)

data class CreateNotificationRequest(
    val task_id: Int? = null,
    val tipe: String = "deadline_custom",
    val judul: String,
    val pesan: String,
    val dijadwalkan_at: String? = null,
    val terkirim_at: String? = null
)

data class MarkNotificationReadResponse(
    val pesan: String = "",
    val notification: NotificationDto? = null,
    val jumlah_diperbarui: Int = 0
)

data class AddSubTaskRequest(
    val judul: String
)

data class UpdateProfileRequest(
    val nim: String,
    val nama_lengkap: String,
    val email: String,
    val program_studi: String,
    val universitas: String,
    val semester_saat_ini: Int,
    val status_akademik: String
)

data class UpdatePreferencesRequest(
    val notif_deadline_aktif: Int,
    val notif_ringkasan_harian_aktif: Int,
    val waktu_ringkasan_harian: String,
    val interval_pengingat_menit: Int,
    val tema: String
)

data class MessageResponse(
    val pesan: String = ""
)

data class ClearCompletedResponse(
    val pesan: String = "",
    val jumlah_dihapus: Int = 0
)

data class DeleteSubTaskResponse(
    val pesan: String = "",
    val task: TaskDto? = null
)

data class LoginRequest(
    val username: String,
    val password: String
)

data class RegisterRequest(
    val username: String,
    val nama_lengkap: String,
    val email: String,
    val password: String,
    val nim: String = "",
    val program_studi: String = "Teknik Informatika",
    val universitas: String = "Universitas Indonesia",
    val semester_saat_ini: Int = 1
)

data class AuthResponse(
    val pesan: String = "",
    val token: String = "",
    val user: ProfileDto? = null
)
