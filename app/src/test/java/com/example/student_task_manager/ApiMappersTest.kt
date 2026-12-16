package com.example.student_task_manager

import com.example.student_task_manager.model.AppPreferences
import com.example.student_task_manager.model.AppThemeMode
import com.example.student_task_manager.model.SubTask
import com.example.student_task_manager.model.TaskItem
import com.example.student_task_manager.model.TaskPriority
import com.example.student_task_manager.model.TaskStatus
import com.example.student_task_manager.model.UserProfile
import com.example.student_task_manager.network.AttachmentDto
import com.example.student_task_manager.network.AuthResponse
import com.example.student_task_manager.network.CourseDto
import com.example.student_task_manager.network.LoginRequest
import com.example.student_task_manager.network.NotificationDto
import com.example.student_task_manager.network.PreferencesDto
import com.example.student_task_manager.network.ProfileDto
import com.example.student_task_manager.network.RegisterRequest
import com.example.student_task_manager.network.SubTaskDto
import com.example.student_task_manager.network.TaskDto
import com.example.student_task_manager.network.toCreateRequest
import com.example.student_task_manager.network.toDomain
import com.example.student_task_manager.network.toUpdateRequest
import com.example.student_task_manager.fitur.Kamera
import com.example.student_task_manager.fitur.Login
import com.example.student_task_manager.fitur.Memory
import com.example.student_task_manager.fitur.Reminder
import com.example.student_task_manager.fitur.Token
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class ApiMappersTest {

    @Test
    fun courseDto_toDomain_mapsAllFields() {
        val dto = CourseDto(
            id = 3,
            kode_mk = "IF4032",
            nama_mk = "Data Mining",
            nama_dosen = "Dr. Hendra Wijaya, M.Sc."
        )
        val domain = dto.toDomain()

        assertEquals(3, domain.id)
        assertEquals("IF4032", domain.code)
        assertEquals("Data Mining", domain.name)
        assertEquals("Dr. Hendra Wijaya, M.Sc.", domain.lecturer)
    }

    @Test
    fun taskDto_toDomain_mapsDetailSubtasksAndAttachments() {
        val dto = TaskDto(
            id = 1,
            nomor_semester = 5,
            course_id = 1,
            kode_mk = "IF3024",
            nama_mk = "Pemrograman Android",
            nama_dosen = "Dr. Ir. Budi Raharjo, M.T.",
            nama_kategori = "Praktikum & Proyek",
            judul = "Proyek Akhir Aplikasi Mobile",
            deskripsi = "Deskripsi proyek",
            tanggal_rilis = "2026-11-20",
            deadline_at = "2026-12-10 23:59:00",
            prioritas = "tinggi",
            status = "sedang_dikerjakan",
            bobot_nilai = "30.00",
            is_reminder_aktif = 1,
            persen_progres = 50,
            subtasks = listOf(
                SubTaskDto(id = 10, task_id = 1, judul = "Desain UI", status = "selesai"),
                SubTaskDto(id = 11, task_id = 1, judul = "Integrasi API", status = "sedang_dikerjakan")
            ),
            attachments = listOf(
                AttachmentDto(id = 1, task_id = 1, tipe = "link", nama_tampilan = "github.com/org/repo", url_atau_path = "https://github.com/org/repo"),
                AttachmentDto(id = 2, task_id = 1, tipe = "file", nama_tampilan = "Pedoman.pdf", url_atau_path = "/uploads/Pedoman.pdf")
            )
        )

        val item = dto.toDomain()

        assertEquals("1", item.id)
        assertEquals(1, item.courseId)
        assertEquals("Semester 5", item.semesterLabel)
        assertEquals(LocalDate.of(2026, 12, 10), item.dueDate)
        assertEquals("23:59", item.dueTime)
        assertEquals(LocalDate.of(2026, 11, 20), item.createdDate)
        assertEquals(TaskPriority.HIGH, item.priority)
        assertEquals(TaskStatus.IN_PROGRESS, item.status)
        assertEquals("Bobot: 30% Nilai", item.weightLabel)
        assertTrue(item.reminderEnabled)
        assertEquals("github.com/org/repo", item.repoLink)
        assertEquals("Pedoman.pdf", item.attachmentName)
        assertEquals(2, item.subTasks.size)
        assertTrue(item.subTasks[0].isCompleted)
        assertTrue(item.subTasks[1].inProgress)
        assertEquals(50, item.progressPercent)
    }

    @Test
    fun taskDto_toDomain_preservesExistingSubtasksWhenOmittedInBootstrap() {
        val existing = TaskItem(
            id = "5",
            title = "Lama",
            courseCode = "IF2011",
            courseName = "Basis Data",
            description = "Desc",
            dueDate = LocalDate.of(2026, 12, 1),
            repoLink = "github.com/existing",
            attachmentName = "lama.pdf",
            subTasks = listOf(SubTask(id = "99", title = "Sub lama", isCompleted = true))
        )
        val bootstrapDto = TaskDto(
            id = 5,
            course_id = 2,
            kode_mk = "IF2011",
            nama_mk = "Basis Data",
            judul = "Baru",
            deadline_at = "2026-12-05 17:00:00",
            prioritas = "rendah",
            status = "sedang_dikerjakan",
            persen_progres = 100,
            subtasks = null,
            attachments = null
        )

        val merged = bootstrapDto.toDomain(existing)

        assertEquals("Baru", merged.title)
        assertEquals(1, merged.subTasks.size)
        assertEquals("Sub lama", merged.subTasks[0].title)
        assertEquals("github.com/existing", merged.repoLink)
        assertEquals("lama.pdf", merged.attachmentName)
    }

    @Test
    fun taskItem_toCreateAndUpdateRequests_formatsFieldsCorrectly() {
        val item = TaskItem(
            id = "42",
            title = "Tugas REST API",
            courseCode = "IF3024",
            courseName = "Pemrograman Android",
            description = "Sambungkan Retrofit",
            dueDate = LocalDate.of(2026, 12, 15),
            dueTime = "18:30",
            priority = TaskPriority.HIGH,
            status = TaskStatus.IN_PROGRESS,
            reminderEnabled = false,
            courseId = 1
        )

        val createReq = item.toCreateRequest(1)
        assertEquals("Tugas REST API", createReq.judul)
        assertEquals(1, createReq.course_id)
        assertEquals("2026-12-15 18:30:00", createReq.deadline_at)
        assertEquals("tinggi", createReq.prioritas)
        assertEquals("sedang_dikerjakan", createReq.status)
        assertEquals(0, createReq.is_reminder_aktif)

        val updateReq = item.toUpdateRequest(1)
        assertEquals("Tugas REST API", updateReq.judul)
        assertEquals("2026-12-15 18:30:00", updateReq.deadline_at)
        assertEquals("tinggi", updateReq.prioritas)
        assertEquals("sedang_dikerjakan", updateReq.status)
        assertEquals(0, updateReq.is_reminder_aktif)
    }

    @Test
    fun profileDto_and_userProfile_roundTripMapping() {
        val dto = ProfileDto(
            id = 1,
            username = "admin",
            nim = "2106012345",
            nama_lengkap = "Bagus Pratama",
            email = "bagus.pratama@ui.ac.id",
            program_studi = "Teknik Informatika",
            universitas = "Universitas Indonesia",
            semester_saat_ini = 5,
            status_akademik = "aktif"
        )
        val domain = dto.toDomain()
        assertEquals("admin", domain.username)
        assertEquals("Bagus Pratama", domain.name)
        assertEquals("Semester 5", domain.semester)
        assertTrue(domain.isActive)
        assertEquals("bagus.pratama@ui.ac.id", domain.email)

        val req = UserProfile(
            username = "admin",
            name = "Bagus Pratama",
            major = "Teknik Informatika",
            university = "Universitas Indonesia",
            nim = "2106012345",
            semester = "Semester 6",
            isActive = false,
            email = "bagus.pratama@ui.ac.id"
        ).toUpdateRequest()
        assertEquals(6, req.semester_saat_ini)
        assertEquals("nonaktif", req.status_akademik)
    }

    @Test
    fun authDtos_holdExpectedFieldsAndDefaults() {
        val loginReq = LoginRequest(username = "admin", password = "admin123")
        assertEquals("admin", loginReq.username)
        assertEquals("admin123", loginReq.password)

        val registerReq = RegisterRequest(
            username = "budi",
            nama_lengkap = "Budi Santoso",
            email = "budi@kampus.ac.id",
            password = "secret123"
        )
        assertEquals("budi", registerReq.username)
        assertEquals("Teknik Informatika", registerReq.program_studi)
        assertEquals("Universitas Indonesia", registerReq.universitas)
        assertEquals(1, registerReq.semester_saat_ini)
        assertEquals("", registerReq.nim)

        val authResp = AuthResponse(
            pesan = "Login berhasil",
            token = "token123",
            user = ProfileDto(id = 1, username = "admin", nama_lengkap = "Bagus Pratama")
        )
        assertEquals("Login berhasil", authResp.pesan)
        assertEquals("token123", authResp.token)
        assertEquals("admin", authResp.user?.username)
    }

    @Test
    fun preferencesDto_and_appPreferences_roundTripMapping() {
        val dto = PreferencesDto(
            notif_deadline_aktif = 1,
            notif_ringkasan_harian_aktif = 0,
            waktu_ringkasan_harian = "08:00:00",
            interval_pengingat_menit = 180,
            tema = "gelap"
        )
        val domain = dto.toDomain(googleCalendarSynced = true)
        assertTrue(domain.deadlineReminder)
        assertFalse(domain.dailySummary)
        assertEquals("3 Jam Sebelumnya", domain.reminderInterval)
        assertEquals(AppThemeMode.DARK, domain.themeMode)
        assertTrue(domain.googleCalendarSynced)

        val req = AppPreferences(
            deadlineReminder = false,
            dailySummary = true,
            reminderInterval = "2 Hari Sebelumnya",
            themeMode = AppThemeMode.SYSTEM,
            googleCalendarSynced = false
        ).toUpdateRequest("07:30:00")
        assertEquals(0, req.notif_deadline_aktif)
        assertEquals(1, req.notif_ringkasan_harian_aktif)
        assertEquals("07:30:00", req.waktu_ringkasan_harian)
        assertEquals(2880, req.interval_pengingat_menit)
        assertEquals("sistem", req.tema)
    }

    @Test
    fun attachmentAndNotificationDtos_mapCorrectly() {
        val attDto = AttachmentDto(
            id = 12,
            task_id = 1,
            tipe = "image",
            nama_tampilan = "Papan_Tulis.jpg",
            url_atau_path = "/uploads/tasks/0123456789abcdef0123456789abcdef.jpg",
            mime_type = "image/jpeg",
            ukuran_byte = 245760
        )
        val attDomain = attDto.toDomain()
        assertEquals("12", attDomain.id)
        assertTrue(attDomain.isImage)
        assertEquals(245760L, attDomain.sizeBytes)

        val notifDto = NotificationDto(
            id = 7,
            user_id = 1,
            task_id = 1,
            judul_tugas = "Proyek Akhir",
            kode_mk = "IF3024",
            tipe = "deadline_h1",
            judul = "Deadline H-1",
            pesan = "Segera kumpulkan",
            is_dibaca = 0
        )
        val notifDomain = notifDto.toDomain()
        assertEquals("7", notifDomain.id)
        assertEquals("1", notifDomain.taskId)
        assertFalse(notifDomain.isRead)
        assertEquals("Deadline H-1", notifDomain.title)
    }

    @Test
    fun reminderScheduler_and_imageHelper_computeExpectedValues() {
        val now = LocalDateTime.of(2026, 12, 10, 10, 0, 0)
        val futureDue = LocalDateTime.of(2026, 12, 12, 10, 0, 0)
        val delayMs = Reminder.calculateReminderDelayMillis(futureDue, 1440, now)
        assertEquals(24L * 60L * 60L * 1000L, delayMs)

        val expiredDue = LocalDateTime.of(2026, 12, 8, 9, 0, 0)
        assertNull(Reminder.calculateReminderDelayMillis(expiredDue, 1440, now))

        assertEquals(1, Kamera.calculateInSampleSize(800, 600, 1280, 1280))
        assertEquals(2, Kamera.calculateInSampleSize(4000, 3000, 1280, 1280))
    }

    @Test
    fun fiturTokenLoginAndMemory_workCorrectlyInUnitTest() {
        Token.hapusSesi(null)
        assertFalse(Token.punyaTokenAktif())
        assertFalse(Login.isLoggedIn())

        Token.simpanSesi(null, "abc123token")
        assertTrue(Token.punyaTokenAktif())
        assertTrue(Login.isLoggedIn())
        Token.hapusSesi(null)

        val sample = TaskItem(
            id = "99",
            title = "Uji Memory",
            courseCode = "IF3024",
            courseName = "Pemrograman Android",
            description = "Round trip JSON",
            dueDate = LocalDate.of(2026, 12, 20),
            dueTime = "21:00"
        )
        Memory.upsertTaskInMemory(sample)
        assertEquals("Uji Memory", Memory.getTaskById("99")?.title)

        val updated = sample.copy(title = "Uji Memory Diubah")
        Memory.upsertTaskInMemory(updated)
        assertEquals("Uji Memory Diubah", Memory.getTaskById("99")?.title)

        Memory.bersihkanCacheAkun()
        assertNull(Memory.getTaskById("99"))
    }
}
