package com.example.student_task_manager.data

import com.example.student_task_manager.model.AppPreferences
import com.example.student_task_manager.model.AppThemeMode
import com.example.student_task_manager.model.CourseOption
import com.example.student_task_manager.model.SubTask
import com.example.student_task_manager.model.TaskItem
import com.example.student_task_manager.model.TaskPriority
import com.example.student_task_manager.model.TaskStatus
import com.example.student_task_manager.model.UserProfile
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate

data class BootstrapPayload(
    val profile: UserProfile?,
    val preferences: AppPreferences?,
    val courses: List<CourseOption>,
    val tasks: List<TaskItem>
)

class ApiException(message: String, val statusCode: Int = 0) : Exception(message)

object TaskApiClient {

    // 10.0.2.2 adalah alamat localhost laptop dari dalam Android Emulator.
    // Jika memakai HP fisik di Wi-Fi yang sama, ganti ke http://<IP-LAPTOP>:8080
    const val BASE_URL = "http://10.0.2.2:8080"
    const val API_KEY = "task-manager-dev-key"

    private const val CONNECT_TIMEOUT_MS = 5000
    private const val READ_TIMEOUT_MS = 8000

    fun fetchBootstrap(): BootstrapPayload {
        val raw = request("GET", "/bootstrap")
        val root = JSONObject(raw)

        val profile = root.optJSONObject("profile")?.let(::parseProfile)
        val preferences = root.optJSONObject("preferences")?.let(::parsePreferences)

        val courses = mutableListOf<CourseOption>()
        val coursesArr = root.optJSONArray("courses")
        if (coursesArr != null) {
            for (i in 0 until coursesArr.length()) {
                courses.add(parseCourse(coursesArr.getJSONObject(i)))
            }
        }

        val tasks = mutableListOf<TaskItem>()
        val tasksArr = root.optJSONArray("tasks")
        if (tasksArr != null) {
            for (i in 0 until tasksArr.length()) {
                tasks.add(parseTask(tasksArr.getJSONObject(i)))
            }
        }

        return BootstrapPayload(
            profile = profile,
            preferences = preferences,
            courses = courses,
            tasks = tasks
        )
    }

    fun fetchTaskDetail(taskId: String): TaskItem {
        val raw = request("GET", "/tasks/detail?id=$taskId")
        return parseTask(JSONObject(raw))
    }

    fun createTask(task: TaskItem, courseId: Int, defaultReminderMinutes: Int = 1440): TaskItem {
        val reminderMinutes = if (task.reminderOffsetMinutes > 0) task.reminderOffsetMinutes else defaultReminderMinutes
        val body = JSONObject().apply {
            put("judul", task.title)
            put("course_id", courseId)
            put("category_id", if (task.categoryId > 0) task.categoryId else 1)
            put("deskripsi", task.description)
            put("tanggal_rilis", task.createdDate.toString())
            put("deadline_at", formatDeadline(task.dueDate, task.dueTime))
            put("prioritas", priorityToApi(task.priority))
            put("status", statusToApi(task.status))
            put("bobot_nilai", if (task.weightPercent >= 0.0) task.weightPercent else 20.0)
            put("is_reminder_aktif", if (task.reminderEnabled) 1 else 0)
            put("reminder_offset_menit", reminderMinutes)
            if (task.googleCalendarEventId.isNotBlank()) {
                put("google_calendar_event_id", task.googleCalendarEventId)
            }
            if (task.subTasks.isNotEmpty()) {
                val subs = JSONArray()
                task.subTasks.forEach { subs.put(it.title) }
                put("subtasks", subs)
            }
        }
        val raw = request("POST", "/tasks", body.toString())
        return parseTask(JSONObject(raw))
    }

    fun updateTask(task: TaskItem, courseId: Int, defaultReminderMinutes: Int = 1440): TaskItem {
        val reminderMinutes = if (task.reminderOffsetMinutes > 0) task.reminderOffsetMinutes else defaultReminderMinutes
        val body = JSONObject().apply {
            put("judul", task.title)
            put("course_id", courseId)
            put("category_id", if (task.categoryId > 0) task.categoryId else 1)
            put("deskripsi", task.description)
            put("tanggal_rilis", task.createdDate.toString())
            put("deadline_at", formatDeadline(task.dueDate, task.dueTime))
            put("prioritas", priorityToApi(task.priority))
            put("status", statusToApi(task.status))
            put("bobot_nilai", if (task.weightPercent >= 0.0) task.weightPercent else 20.0)
            put("is_reminder_aktif", if (task.reminderEnabled) 1 else 0)
            put("reminder_offset_menit", reminderMinutes)
            if (task.googleCalendarEventId.isNotBlank()) {
                put("google_calendar_event_id", task.googleCalendarEventId)
            }
        }
        val raw = request("PUT", "/tasks?id=${task.id}", body.toString())
        return parseTask(JSONObject(raw))
    }

    fun toggleTaskCompleted(taskId: String): TaskItem {
        val raw = request("PATCH", "/tasks/toggle?id=$taskId", "{}")
        return parseTask(JSONObject(raw))
    }

    fun deleteTask(taskId: String) {
        request("DELETE", "/tasks?id=$taskId")
    }

    fun clearCompletedTasks(): Int {
        val raw = request("DELETE", "/tasks/completed")
        val obj = JSONObject(raw)
        return obj.optInt("jumlah_dihapus", 0)
    }

    fun addSubTask(taskId: String, title: String): TaskItem {
        val body = JSONObject().apply {
            put("judul", title)
        }
        val raw = request("POST", "/tasks/subtasks?id=$taskId", body.toString())
        return parseTask(JSONObject(raw))
    }

    fun toggleSubTask(taskId: String, subTaskId: String): TaskItem {
        val raw = request("PATCH", "/tasks/subtasks/toggle?id=$taskId&subTaskId=$subTaskId", "{}")
        return parseTask(JSONObject(raw))
    }

    fun deleteSubTask(taskId: String, subTaskId: String): TaskItem? {
        val raw = request("DELETE", "/tasks/subtasks?id=$taskId&subTaskId=$subTaskId")
        val obj = JSONObject(raw)
        return obj.optJSONObject("task")?.let(::parseTask)
    }

    fun updateProfile(profile: UserProfile): UserProfile {
        val semesterNum = Regex("\\d+").find(profile.semester)?.value?.toIntOrNull() ?: 5
        val body = JSONObject().apply {
            put("nim", profile.nim)
            put("nama_lengkap", profile.name)
            put("email", profile.email.ifBlank { "bagus.pratama@ui.ac.id" })
            put("program_studi", profile.major)
            put("universitas", profile.university)
            put("semester_saat_ini", semesterNum)
            put("status_akademik", if (profile.isActive) "aktif" else "cuti")
        }
        val raw = request("PUT", "/profile", body.toString())
        return parseProfile(JSONObject(raw))
    }

    fun updatePreferences(prefs: AppPreferences): AppPreferences {
        val body = JSONObject().apply {
            put("notif_deadline_aktif", if (prefs.deadlineReminder) 1 else 0)
            put("notif_ringkasan_harian_aktif", if (prefs.dailySummary) 1 else 0)
            put("interval_pengingat_menit", intervalLabelToMinutes(prefs.reminderInterval))
            put("tema", themeToApi(prefs.themeMode))
            put("google_calendar_synced", if (prefs.googleCalendarSynced) 1 else 0)
        }
        val raw = request("PUT", "/preferences", body.toString())
        return parsePreferences(JSONObject(raw), prefs.googleCalendarSynced)
    }

    private fun request(method: String, path: String, jsonBody: String? = null): String {
        val url = URL("$BASE_URL$path")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Accept", "application/json")
            setRequestProperty("X-API-Key", API_KEY)
            if (jsonBody != null) {
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                doOutput = true
            }
        }

        try {
            if (jsonBody != null) {
                conn.outputStream.use { os ->
                    os.write(jsonBody.toByteArray(Charsets.UTF_8))
                }
            }

            val statusCode = conn.responseCode
            val stream = if (statusCode in 200..299) conn.inputStream else conn.errorStream
            val responseText = if (stream != null) {
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            } else {
                ""
            }

            if (statusCode !in 200..299) {
                val msg = runCatching {
                    JSONObject(responseText).optString("pesan")
                }.getOrNull().orEmpty().ifBlank { "HTTP $statusCode" }
                throw ApiException(msg, statusCode)
            }

            return responseText
        } finally {
            conn.disconnect()
        }
    }

    private fun parseCourse(obj: JSONObject): CourseOption {
        return CourseOption(
            code = obj.optString("kode_mk", "IF3000"),
            name = obj.optString("nama_mk", "Umum"),
            lecturer = obj.optStringOrEmpty("nama_dosen").ifBlank { "Dosen Pengampu" },
            id = obj.optInt("id", 1)
        )
    }

    private fun parseTask(obj: JSONObject): TaskItem {
        val deadlineRaw = obj.optStringOrEmpty("deadline_at")
        val dueDate = runCatching {
            if (deadlineRaw.length >= 10) LocalDate.parse(deadlineRaw.substring(0, 10)) else LocalDate.now()
        }.getOrDefault(LocalDate.now())
        val dueTime = if (deadlineRaw.length >= 16) deadlineRaw.substring(11, 16) else "23:59"

        val releaseRaw = obj.optStringOrEmpty("tanggal_rilis")
        val createdDate = runCatching {
            if (releaseRaw.length >= 10 && !releaseRaw.startsWith("0000-00-00")) {
                LocalDate.parse(releaseRaw.substring(0, 10))
            } else {
                LocalDate.now()
            }
        }.getOrDefault(LocalDate.now())

        val nomorSemester = obj.optInt("nomor_semester", 0)
        val semesterLabel = if (nomorSemester > 0) {
            "Semester $nomorSemester"
        } else {
            obj.optStringOrEmpty("nama_semester").ifBlank { "Semester 5" }
        }

        val bobotRaw = obj.optStringOrEmpty("bobot_nilai").toDoubleOrNull() ?: 20.0
        val weightLabel = if (bobotRaw > 0.0) {
            val formatted = if (bobotRaw % 1.0 == 0.0) bobotRaw.toInt().toString() else bobotRaw.toString()
            "Bobot: $formatted% Nilai"
        } else {
            "Tugas Kuliah"
        }

        val subTasks = mutableListOf<SubTask>()
        val subArr = obj.optJSONArray("subtasks")
        if (subArr != null) {
            for (i in 0 until subArr.length()) {
                val s = subArr.getJSONObject(i)
                val subStatus = s.optStringOrEmpty("status")
                subTasks.add(
                    SubTask(
                        id = s.optInt("id").toString(),
                        title = s.optStringOrEmpty("judul"),
                        isCompleted = subStatus == "selesai",
                        inProgress = subStatus == "sedang_dikerjakan"
                    )
                )
            }
        }

        var repoLink = ""
        var attachmentName = ""
        val attachArr = obj.optJSONArray("attachments")
        if (attachArr != null) {
            for (i in 0 until attachArr.length()) {
                val a = attachArr.getJSONObject(i)
                val tipe = a.optStringOrEmpty("tipe")
                val nama = a.optStringOrEmpty("nama_tampilan")
                val urlPath = a.optStringOrEmpty("url_atau_path")
                if (tipe == "link" && repoLink.isEmpty()) {
                    repoLink = nama.ifBlank { urlPath }
                } else if (tipe == "file" && attachmentName.isEmpty()) {
                    attachmentName = nama.ifBlank { urlPath }
                }
            }
        }

        return TaskItem(
            id = obj.optInt("id").toString(),
            title = obj.optStringOrEmpty("judul"),
            courseCode = obj.optStringOrEmpty("kode_mk").ifBlank { "IF3000" },
            courseName = obj.optStringOrEmpty("nama_mk").ifBlank { "Umum" },
            semesterLabel = semesterLabel,
            lecturer = obj.optStringOrEmpty("nama_dosen").ifBlank { "Dosen Pengampu" },
            description = obj.optStringOrEmpty("deskripsi"),
            dueDate = dueDate,
            dueTime = dueTime,
            createdDate = createdDate,
            category = obj.optStringOrEmpty("nama_kategori").ifBlank { "Praktikum & Proyek" },
            weightLabel = weightLabel,
            priority = priorityFromApi(obj.optStringOrEmpty("prioritas")),
            status = statusFromApi(obj.optStringOrEmpty("status")),
            reminderEnabled = obj.optInt("is_reminder_aktif", 1) == 1,
            repoLink = repoLink,
            attachmentName = attachmentName,
            subTasks = subTasks,
            courseId = obj.optInt("course_id", 1),
            categoryId = obj.optInt("category_id", 1).let { if (it > 0) it else 1 },
            weightPercent = bobotRaw,
            reminderOffsetMinutes = obj.optInt("reminder_offset_menit", 0).let {
                if (it > 0) it else obj.optInt("efektif_reminder_menit", 1440)
            },
            googleCalendarEventId = obj.optStringOrEmpty("google_calendar_event_id")
        )
    }

    private fun parseProfile(obj: JSONObject): UserProfile {
        val semesterNum = obj.optInt("semester_saat_ini", 5)
        return UserProfile(
            name = obj.optStringOrEmpty("nama_lengkap").ifBlank { "Bagus Pratama" },
            major = obj.optStringOrEmpty("program_studi").ifBlank { "Teknik Informatika" },
            university = obj.optStringOrEmpty("universitas").ifBlank { "Universitas Indonesia" },
            nim = obj.optStringOrEmpty("nim").ifBlank { "2106012345" },
            semester = "Semester $semesterNum",
            isActive = obj.optStringOrEmpty("status_akademik") != "cuti",
            email = obj.optStringOrEmpty("email").ifBlank { "bagus.pratama@ui.ac.id" }
        )
    }

    private fun parsePreferences(obj: JSONObject, googleCalendarSynced: Boolean = true): AppPreferences {
        val minutes = obj.optInt("interval_pengingat_menit", 1440)
        val synced = if (obj.has("google_calendar_synced") && !obj.isNull("google_calendar_synced")) {
            obj.optInt("google_calendar_synced", if (googleCalendarSynced) 1 else 0) == 1
        } else {
            googleCalendarSynced
        }
        return AppPreferences(
            deadlineReminder = obj.optInt("notif_deadline_aktif", 1) == 1,
            dailySummary = obj.optInt("notif_ringkasan_harian_aktif", 1) == 1,
            reminderInterval = minutesToIntervalLabel(minutes),
            themeMode = themeFromApi(obj.optStringOrEmpty("tema")),
            googleCalendarSynced = synced
        )
    }

    private fun formatDeadline(date: LocalDate, time: String): String {
        val cleanTime = if (Regex("^\\d{2}:\\d{2}$").matches(time)) "$time:00" else "23:59:00"
        return "$date $cleanTime"
    }

    private fun priorityToApi(priority: TaskPriority): String = when (priority) {
        TaskPriority.LOW -> "rendah"
        TaskPriority.MEDIUM -> "sedang"
        TaskPriority.HIGH -> "tinggi"
    }

    private fun priorityFromApi(value: String): TaskPriority = when (value.lowercase()) {
        "rendah" -> TaskPriority.LOW
        "tinggi" -> TaskPriority.HIGH
        else -> TaskPriority.MEDIUM
    }

    private fun statusToApi(status: TaskStatus): String = when (status) {
        TaskStatus.NOT_STARTED -> "belum_dimulai"
        TaskStatus.IN_PROGRESS -> "sedang_dikerjakan"
        TaskStatus.COMPLETED -> "selesai"
    }

    private fun statusFromApi(value: String): TaskStatus = when (value.lowercase()) {
        "selesai" -> TaskStatus.COMPLETED
        "sedang_dikerjakan" -> TaskStatus.IN_PROGRESS
        else -> TaskStatus.NOT_STARTED
    }

    private fun themeToApi(mode: AppThemeMode): String = when (mode) {
        AppThemeMode.LIGHT -> "terang"
        AppThemeMode.DARK -> "gelap"
        AppThemeMode.SYSTEM -> "sistem"
    }

    private fun themeFromApi(value: String): AppThemeMode = when (value.lowercase()) {
        "gelap" -> AppThemeMode.DARK
        "sistem" -> AppThemeMode.SYSTEM
        else -> AppThemeMode.LIGHT
    }

    fun intervalLabelToMinutes(label: String): Int = when {
        label.contains("3 Jam", ignoreCase = true) -> 180
        label.contains("2 Hari", ignoreCase = true) -> 2880
        label.contains("3 Hari", ignoreCase = true) -> 4320
        else -> 1440
    }

    private fun minutesToIntervalLabel(minutes: Int): String = when {
        minutes <= 180 -> "3 Jam Sebelumnya"
        minutes <= 1440 -> "1 Hari Sebelumnya"
        minutes <= 2880 -> "2 Hari Sebelumnya"
        else -> "3 Hari Sebelumnya"
    }

    private fun JSONObject.optStringOrEmpty(key: String): String {
        if (isNull(key)) return ""
        return optString(key, "").trim()
    }
}
