package com.example.student_task_manager.data

import android.content.Context
import com.example.student_task_manager.fitur.Kamera
import com.example.student_task_manager.fitur.Login
import com.example.student_task_manager.fitur.Memory
import com.example.student_task_manager.fitur.Notifikasi
import com.example.student_task_manager.fitur.Reminder
import com.example.student_task_manager.fitur.Token
import com.example.student_task_manager.model.AppPreferences
import com.example.student_task_manager.model.AppThemeMode
import com.example.student_task_manager.model.CourseOption
import com.example.student_task_manager.model.NotificationItem
import com.example.student_task_manager.model.TaskItem
import com.example.student_task_manager.model.TaskStatus
import com.example.student_task_manager.model.UserProfile
import com.example.student_task_manager.network.AddSubTaskRequest
import com.example.student_task_manager.network.ApiClient
import com.example.student_task_manager.network.BootstrapResponse
import com.example.student_task_manager.network.PatchTaskReminderRequest
import com.example.student_task_manager.network.RegisterRequest
import com.example.student_task_manager.network.TaskDto
import com.example.student_task_manager.network.toCreateRequest
import com.example.student_task_manager.network.toDomain
import com.example.student_task_manager.network.toUpdateRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Koordinator utama data tugas & sinkronisasi REST API.
 * Fitur spesifik didelegasikan ke paket `fitur/`:
 * - `fitur/Login.kt`      : autentikasi login, register, logout
 * - `fitur/Token.kt`      : Bearer token, X-API-Key, deteksi HTTP 401
 * - `fitur/Memory.kt`     : cache RAM, SharedPreferences JSON, backup SAF
 * - `fitur/Kamera.kt`     : izin kamera, FileProvider, kompresi, unggah foto
 * - `fitur/Reminder.kt`   : penjadwalan WorkManager & DeadlineReminderWorker
 * - `fitur/Notifikasi.kt` : izin & tampilkan notifikasi, riwayat server
 */
object TaskRepository {

    const val BACKUP_APP_NAME = Memory.BACKUP_APP_NAME
    const val BACKUP_FORMAT_VERSION = Memory.BACKUP_FORMAT_VERSION

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val courseOptions: List<CourseOption>
        get() = Memory.courseOptions

    fun init(context: Context) = Memory.init(context)

    fun isLoggedIn(): Boolean = Login.isLoggedIn()

    fun getAuthToken(): String? = Token.authToken

    fun setSessionExpiredListener(listener: (() -> Unit)?) = Token.setSessionExpiredListener(listener)

    fun login(username: String, password: String, onResult: (Result<UserProfile>) -> Unit) =
        Login.login(username, password, onResult)

    fun register(request: RegisterRequest, onResult: (Result<UserProfile>) -> Unit) =
        Login.register(request, onResult)

    fun logout(onComplete: (() -> Unit)? = null) = Login.logout(onComplete)

    fun addListener(listener: () -> Unit) = Memory.addListener(listener)

    fun removeListener(listener: () -> Unit) = Memory.removeListener(listener)

    fun getAllTasks(): List<TaskItem> = Memory.getAllTasks()

    fun getTaskById(id: String): TaskItem? = Memory.getTaskById(id)

    fun getUserProfile(): UserProfile = Memory.getUserProfile()

    fun getAppPreferences(): AppPreferences = Memory.getAppPreferences()

    fun getNotifications(): List<NotificationItem> = Memory.getNotifications()

    fun buildBackupJson(): String = Memory.buildBackupJson()

    fun uploadProfileAvatar(
        imageFile: File,
        displayName: String,
        onResult: ((Result<UserProfile>) -> Unit)? = null
    ) = Kamera.uploadProfileAvatar(imageFile, displayName, onResult)

    fun uploadTaskAttachment(
        taskId: String,
        imageFile: File,
        displayName: String,
        onResult: ((Result<TaskItem>) -> Unit)? = null
    ) = Kamera.uploadTaskAttachment(taskId, imageFile, displayName, onResult)

    fun fetchNotifications(onResult: ((Result<List<NotificationItem>>) -> Unit)? = null) =
        Notifikasi.fetchNotifications(onResult)

    fun markAllNotificationsRead(onResult: ((Result<Int>) -> Unit)? = null) =
        Notifikasi.markAllNotificationsRead(onResult)

    suspend fun recordTriggeredNotificationBlocking(
        taskId: Int?,
        type: String,
        title: String,
        message: String,
        scheduledAt: String? = null,
        sentAt: String? = null
    ) = Notifikasi.recordTriggeredNotificationBlocking(
        taskId = taskId,
        type = type,
        title = title,
        message = message,
        scheduledAt = scheduledAt,
        sentAt = sentAt
    )

    private fun rescheduleRemindersIfReady() {
        val ctx = Memory.appContext ?: return
        if (Login.isLoggedIn()) {
            Reminder.syncAll(ctx)
        }
    }

    fun syncFromServer(onResult: ((Result<Unit>) -> Unit)? = null) {
        scope.launch {
            val result = runCatching {
                val response = ApiClient.service.getBootstrap()
                if (!response.isSuccessful) {
                    throw IllegalStateException(Token.parseApiError(response))
                }
                response.body() ?: throw IllegalStateException("Respons server kosong")
            }

            withContext(Dispatchers.Main) {
                result.onSuccess { bootstrap ->
                    terapkanBootstrap(bootstrap)
                    onResult?.invoke(Result.success(Unit))
                }.onFailure { error ->
                    onResult?.invoke(Result.failure(error))
                }
            }
        }
    }

    internal fun terapkanBootstrap(bootstrap: BootstrapResponse) {
        if (bootstrap.courses.isNotEmpty()) {
            Memory.courses.clear()
            Memory.courses.addAll(bootstrap.courses.map { it.toDomain() })
            Memory.saveCourses()
        }

        bootstrap.profile?.let { dto ->
            Memory.userProfile = dto.toDomain()
            Memory.saveProfile()
        }

        bootstrap.preferences?.let { dto ->
            Memory.dailySummaryTime = dto.waktu_ringkasan_harian.ifBlank { "07:00:00" }
            Memory.appPreferences = dto.toDomain(Memory.appPreferences.googleCalendarSynced)
            Memory.savePreferences()
        }

        val existingById = Memory.tasks.associateBy { it.id }
        val syncedTasks = bootstrap.tasks.map { dto ->
            dto.toDomain(existingById[dto.id.toString()])
        }
        Memory.tasks.clear()
        Memory.tasks.addAll(syncedTasks)
        Memory.saveTasks()

        Memory.notifications.clear()
        Memory.notifications.addAll(bootstrap.notifications.map { it.toDomain() })
        Memory.saveNotifications()

        rescheduleRemindersIfReady()
        Memory.notifyListeners()
    }

    data class RestoreSummary(
        val tasksCreated: Int,
        val tasksUpdated: Int,
        val subTasksRestored: Int,
        val attachmentsSkipped: Int
    )

    fun restoreBackup(json: String, onResult: (Result<RestoreSummary>) -> Unit) {
        if (!Login.isLoggedIn()) {
            onResult(Result.failure(IllegalStateException("Sesi login tidak valid. Silakan login ulang.")))
            return
        }

        val root = runCatching { JSONObject(json) }.getOrElse { error ->
            onResult(Result.failure(IllegalArgumentException("File cadangan tidak valid atau rusak.", error)))
            return
        }

        val formatVersion = root.optInt("format_version", root.optInt("version", 0))
        if (formatVersion != BACKUP_FORMAT_VERSION) {
            onResult(
                Result.failure(
                    IllegalArgumentException("Versi file cadangan ($formatVersion) tidak didukung aplikasi ini.")
                )
            )
            return
        }

        scope.launch {
            val result = runCatching {
                var tasksCreated = 0
                var tasksUpdated = 0
                var subTasksRestored = 0
                var attachmentsSkipped = 0

                root.optJSONObject("profile")?.let { obj ->
                    val restored = Memory.userProfile.copy(
                        name = obj.optString("name", Memory.userProfile.name),
                        major = obj.optString("major", Memory.userProfile.major),
                        university = obj.optString("university", Memory.userProfile.university),
                        nim = obj.optString("nim", Memory.userProfile.nim),
                        semester = obj.optString("semester", Memory.userProfile.semester),
                        isActive = obj.optBoolean("isActive", Memory.userProfile.isActive),
                        email = obj.optString("email", Memory.userProfile.email)
                    )
                    val response = ApiClient.service.updateProfile(restored.toUpdateRequest())
                    if (!response.isSuccessful) {
                        throw IllegalStateException(Token.parseApiError(response))
                    }
                    Memory.userProfile = response.body()?.toDomain() ?: restored
                    Memory.saveProfile()
                }

                root.optJSONObject("preferences")?.let { obj ->
                    val restored = AppPreferences(
                        deadlineReminder = obj.optBoolean("deadlineReminder", Memory.appPreferences.deadlineReminder),
                        dailySummary = obj.optBoolean("dailySummary", Memory.appPreferences.dailySummary),
                        reminderInterval = obj.optString("reminderInterval", Memory.appPreferences.reminderInterval),
                        themeMode = AppThemeMode.fromPref(
                            obj.optInt("themeMode", Memory.appPreferences.themeMode.prefValue)
                        ),
                        googleCalendarSynced = obj.optBoolean(
                            "googleCalendarSynced",
                            Memory.appPreferences.googleCalendarSynced
                        )
                    )
                    val response = ApiClient.service.updatePreferences(
                        restored.toUpdateRequest(Memory.dailySummaryTime)
                    )
                    if (!response.isSuccessful) {
                        throw IllegalStateException(Token.parseApiError(response))
                    }
                    Memory.appPreferences = restored
                    Memory.savePreferences()
                }

                val tasksArray = root.optJSONArray("tasks") ?: JSONArray()
                for (index in 0 until tasksArray.length()) {
                    val taskJson = tasksArray.optJSONObject(index) ?: continue
                    val task = Memory.taskFromJson(taskJson)
                    val courseId = resolveRestoreCourseId(task)
                    val numericId = task.id.toIntOrNull()
                    val existsOnServer = numericId != null && numericId > 0 &&
                        Memory.tasks.any { it.id == numericId.toString() }

                    if (existsOnServer) {
                        val response = ApiClient.service.updateTask(numericId!!, task.toUpdateRequest(courseId))
                        if (!response.isSuccessful) {
                            throw IllegalStateException("${Token.parseApiError(response)} (${task.title})")
                        }
                        response.body()?.let { dto -> Memory.upsertTaskInMemory(dto.toDomain(task)) }
                        tasksUpdated++
                    } else {
                        val response = ApiClient.service.createTask(task.toCreateRequest(courseId))
                        if (!response.isSuccessful) {
                            throw IllegalStateException("${Token.parseApiError(response)} (${task.title})")
                        }
                        val createdDto = response.body()
                            ?: throw IllegalStateException("Respons server kosong untuk ${task.title}")
                        Memory.tasks.add(0, createdDto.toDomain())
                        tasksCreated++
                        attachmentsSkipped += task.attachments.size

                        var latestDto: TaskDto? = null
                        task.subTasks.forEach { subTask ->
                            val subResponse = ApiClient.service.addSubTask(
                                createdDto.id,
                                AddSubTaskRequest(subTask.title)
                            )
                            if (subResponse.isSuccessful) {
                                subTasksRestored++
                                subResponse.body()?.let { latestDto = it }
                            }
                        }

                        val serverSubTasks = latestDto?.subtasks.orEmpty()
                        task.subTasks.filter { it.isCompleted }.forEach { subTask ->
                            val match = serverSubTasks.firstOrNull {
                                it.judul == subTask.title && it.status != "selesai"
                            }
                            if (match != null) {
                                runCatching {
                                    ApiClient.service.toggleSubTask(createdDto.id, match.id)
                                }
                            }
                        }
                        latestDto?.let { dto -> Memory.upsertTaskInMemory(dto.toDomain(task)) }
                    }
                }

                Memory.saveTasks()
                rescheduleRemindersIfReady()
                RestoreSummary(tasksCreated, tasksUpdated, subTasksRestored, attachmentsSkipped)
            }

            withContext(Dispatchers.Main) {
                result.onSuccess { Memory.notifyListeners() }
                onResult(result)
            }
        }
    }

    private fun resolveRestoreCourseId(task: TaskItem): Int {
        val byCode = Memory.courses.firstOrNull { it.code.equals(task.courseCode, ignoreCase = true) }
        if (byCode != null && byCode.id > 0) return byCode.id
        val byId = Memory.courses.firstOrNull { it.id == task.courseId }
        if (byId != null && byId.id > 0) return byId.id
        return Memory.courses.firstOrNull()?.id?.takeIf { it > 0 } ?: 1
    }

    fun fetchTaskDetail(taskId: String, onResult: ((Result<TaskItem>) -> Unit)? = null) {
        val numericId = taskId.toIntOrNull()
        if (numericId == null || numericId <= 0) {
            onResult?.invoke(Result.failure(IllegalArgumentException("ID tugas tidak valid")))
            return
        }

        scope.launch {
            val result = runCatching {
                val response = ApiClient.service.getTaskDetail(numericId)
                if (!response.isSuccessful) {
                    throw IllegalStateException(Token.parseApiError(response))
                }
                val dto = response.body() ?: throw IllegalStateException("Detail tugas kosong")
                dto.toDomain()
            }

            withContext(Dispatchers.Main) {
                result.onSuccess { detailed ->
                    Memory.upsertTaskInMemory(detailed)
                    Memory.saveTasks()
                    Memory.notifyListeners()
                    onResult?.invoke(Result.success(detailed))
                }.onFailure { error ->
                    onResult?.invoke(Result.failure(error))
                }
            }
        }
    }

    fun addTask(task: TaskItem, onResult: ((Result<TaskItem>) -> Unit)? = null) {
        val resolvedCourseId = resolveCourseId(task)
        val request = task.toCreateRequest(resolvedCourseId)

        scope.launch {
            val result = runCatching {
                val response = ApiClient.service.createTask(request)
                if (!response.isSuccessful) {
                    throw IllegalStateException(Token.parseApiError(response))
                }
                val dto = response.body() ?: throw IllegalStateException("Respons server kosong")
                dto.toDomain()
            }

            withContext(Dispatchers.Main) {
                result.onSuccess { created ->
                    Memory.tasks.add(0, created)
                    Memory.saveTasks()
                    rescheduleRemindersIfReady()
                    Memory.notifyListeners()
                    onResult?.invoke(Result.success(created))
                }.onFailure { error ->
                    onResult?.invoke(Result.failure(error))
                }
            }
        }
    }

    fun updateTask(updated: TaskItem, onResult: ((Result<TaskItem>) -> Unit)? = null) {
        val numericId = updated.id.toIntOrNull()
        if (numericId == null || numericId <= 0) {
            onResult?.invoke(Result.failure(IllegalStateException("Tugas belum tersinkron dengan server")))
            return
        }

        val resolvedCourseId = resolveCourseId(updated)
        val request = updated.toUpdateRequest(resolvedCourseId)

        scope.launch {
            val result = runCatching {
                val response = ApiClient.service.updateTask(numericId, request)
                if (!response.isSuccessful) {
                    throw IllegalStateException(Token.parseApiError(response))
                }
                val dto = response.body() ?: throw IllegalStateException("Respons server kosong")
                dto.toDomain(updated)
            }

            withContext(Dispatchers.Main) {
                result.onSuccess { serverTask ->
                    Memory.upsertTaskInMemory(serverTask)
                    Memory.saveTasks()
                    rescheduleRemindersIfReady()
                    Memory.notifyListeners()
                    onResult?.invoke(Result.success(serverTask))
                }.onFailure { error ->
                    onResult?.invoke(Result.failure(error))
                }
            }
        }
    }

    fun deleteTask(taskId: String, onResult: ((Result<Unit>) -> Unit)? = null) {
        val numericId = taskId.toIntOrNull()
        if (numericId == null || numericId <= 0) {
            onResult?.invoke(Result.failure(IllegalStateException("Tugas belum tersinkron dengan server")))
            return
        }

        scope.launch {
            val result = runCatching {
                val response = ApiClient.service.deleteTask(numericId)
                if (!response.isSuccessful) {
                    throw IllegalStateException(Token.parseApiError(response))
                }
            }

            withContext(Dispatchers.Main) {
                result.onSuccess {
                    Memory.tasks.removeAll { it.id == taskId }
                    Memory.appContext?.let { ctx -> Reminder.cancelTaskReminder(ctx, taskId) }
                    Memory.saveTasks()
                    Memory.notifyListeners()
                    onResult?.invoke(Result.success(Unit))
                }.onFailure { error ->
                    onResult?.invoke(Result.failure(error))
                }
            }
        }
    }

    fun toggleTaskCompleted(taskId: String, onResult: ((Result<TaskItem>) -> Unit)? = null) {
        val numericId = taskId.toIntOrNull()
        if (numericId == null || numericId <= 0) {
            onResult?.invoke(Result.failure(IllegalStateException("Tugas belum tersinkron dengan server")))
            return
        }

        val existing = getTaskById(taskId)
        scope.launch {
            val result = runCatching {
                val response = ApiClient.service.toggleTaskCompleted(numericId)
                if (!response.isSuccessful) {
                    throw IllegalStateException(Token.parseApiError(response))
                }
                val dto = response.body() ?: throw IllegalStateException("Respons server kosong")
                dto.toDomain(existing)
            }

            withContext(Dispatchers.Main) {
                result.onSuccess { serverTask ->
                    Memory.upsertTaskInMemory(serverTask)
                    Memory.saveTasks()
                    rescheduleRemindersIfReady()
                    Memory.notifyListeners()
                    onResult?.invoke(Result.success(serverTask))
                }.onFailure { error ->
                    onResult?.invoke(Result.failure(error))
                }
            }
        }
    }

    fun toggleSubTask(
        taskId: String,
        subTaskId: String,
        onResult: ((Result<TaskItem>) -> Unit)? = null
    ) {
        val numericTaskId = taskId.toIntOrNull()
        val numericSubId = subTaskId.toIntOrNull()
        if (numericTaskId == null || numericTaskId <= 0 || numericSubId == null || numericSubId <= 0) {
            onResult?.invoke(Result.failure(IllegalStateException("Subtugas belum tersinkron dengan server")))
            return
        }

        val existing = getTaskById(taskId)
        scope.launch {
            val result = runCatching {
                val response = ApiClient.service.toggleSubTask(numericTaskId, numericSubId)
                if (!response.isSuccessful) {
                    throw IllegalStateException(Token.parseApiError(response))
                }
                val dto = response.body() ?: throw IllegalStateException("Respons server kosong")
                dto.toDomain(existing)
            }

            withContext(Dispatchers.Main) {
                result.onSuccess { serverTask ->
                    Memory.upsertTaskInMemory(serverTask)
                    Memory.saveTasks()
                    rescheduleRemindersIfReady()
                    Memory.notifyListeners()
                    onResult?.invoke(Result.success(serverTask))
                }.onFailure { error ->
                    onResult?.invoke(Result.failure(error))
                }
            }
        }
    }

    fun addSubTask(
        taskId: String,
        title: String,
        onResult: ((Result<TaskItem>) -> Unit)? = null
    ) {
        val numericTaskId = taskId.toIntOrNull()
        if (numericTaskId == null || numericTaskId <= 0) {
            onResult?.invoke(Result.failure(IllegalStateException("Tugas belum tersinkron dengan server")))
            return
        }

        val existing = getTaskById(taskId)
        scope.launch {
            val result = runCatching {
                val response = ApiClient.service.addSubTask(numericTaskId, AddSubTaskRequest(title))
                if (!response.isSuccessful) {
                    throw IllegalStateException(Token.parseApiError(response))
                }
                val dto = response.body() ?: throw IllegalStateException("Respons server kosong")
                dto.toDomain(existing)
            }

            withContext(Dispatchers.Main) {
                result.onSuccess { serverTask ->
                    Memory.upsertTaskInMemory(serverTask)
                    Memory.saveTasks()
                    rescheduleRemindersIfReady()
                    Memory.notifyListeners()
                    onResult?.invoke(Result.success(serverTask))
                }.onFailure { error ->
                    onResult?.invoke(Result.failure(error))
                }
            }
        }
    }

    fun deleteSubTask(
        taskId: String,
        subTaskId: String,
        onResult: ((Result<TaskItem>) -> Unit)? = null
    ) {
        val numericTaskId = taskId.toIntOrNull()
        val numericSubId = subTaskId.toIntOrNull()
        if (numericTaskId == null || numericTaskId <= 0 || numericSubId == null || numericSubId <= 0) {
            onResult?.invoke(Result.failure(IllegalStateException("Subtugas belum tersinkron dengan server")))
            return
        }

        val existing = getTaskById(taskId)
        scope.launch {
            val result = runCatching {
                val response = ApiClient.service.deleteSubTask(numericTaskId, numericSubId)
                if (!response.isSuccessful) {
                    throw IllegalStateException(Token.parseApiError(response))
                }
                val dto = response.body()?.task
                    ?: throw IllegalStateException("Respons server kosong")
                dto.toDomain(existing)
            }

            withContext(Dispatchers.Main) {
                result.onSuccess { serverTask ->
                    Memory.upsertTaskInMemory(serverTask)
                    Memory.saveTasks()
                    rescheduleRemindersIfReady()
                    Memory.notifyListeners()
                    onResult?.invoke(Result.success(serverTask))
                }.onFailure { error ->
                    onResult?.invoke(Result.failure(error))
                }
            }
        }
    }

    fun clearCompletedTasks(onResult: ((Result<Int>) -> Unit)? = null) {
        scope.launch {
            val result = runCatching {
                val response = ApiClient.service.clearCompletedTasks()
                if (!response.isSuccessful) {
                    throw IllegalStateException(Token.parseApiError(response))
                }
                response.body()?.jumlah_dihapus ?: 0
            }

            withContext(Dispatchers.Main) {
                result.onSuccess { removedCount ->
                    Memory.tasks.removeAll { it.status == TaskStatus.COMPLETED }
                    Memory.saveTasks()
                    Memory.notifyListeners()
                    onResult?.invoke(Result.success(removedCount))
                }.onFailure { error ->
                    onResult?.invoke(Result.failure(error))
                }
            }
        }
    }

    fun updateUserProfile(profile: UserProfile, onResult: ((Result<UserProfile>) -> Unit)? = null) {
        val request = profile.toUpdateRequest()

        scope.launch {
            val result = runCatching {
                val response = ApiClient.service.updateProfile(request)
                if (!response.isSuccessful) {
                    throw IllegalStateException(Token.parseApiError(response))
                }
                val dto = response.body() ?: throw IllegalStateException("Respons server kosong")
                dto.toDomain()
            }

            withContext(Dispatchers.Main) {
                result.onSuccess { updated ->
                    Memory.userProfile = updated
                    Memory.saveProfile()
                    Memory.notifyListeners()
                    onResult?.invoke(Result.success(updated))
                }.onFailure { error ->
                    onResult?.invoke(Result.failure(error))
                }
            }
        }
    }

    fun updatePreferences(
        newPrefs: AppPreferences,
        onResult: ((Result<AppPreferences>) -> Unit)? = null
    ) {
        Memory.appPreferences = newPrefs
        Memory.savePreferences()
        Memory.notifyListeners()

        val request = newPrefs.toUpdateRequest(Memory.dailySummaryTime)
        scope.launch {
            val result = runCatching {
                val response = ApiClient.service.updatePreferences(request)
                if (!response.isSuccessful) {
                    throw IllegalStateException(Token.parseApiError(response))
                }
                val dto = response.body() ?: throw IllegalStateException("Respons server kosong")
                Memory.dailySummaryTime = dto.waktu_ringkasan_harian.ifBlank { Memory.dailySummaryTime }
                dto.toDomain(Memory.appPreferences.googleCalendarSynced)
            }

            withContext(Dispatchers.Main) {
                result.onSuccess { serverPrefs ->
                    Memory.appPreferences = serverPrefs
                    Memory.savePreferences()
                    rescheduleRemindersIfReady()
                    Memory.notifyListeners()
                    onResult?.invoke(Result.success(serverPrefs))
                }.onFailure { error ->
                    onResult?.invoke(Result.failure(error))
                }
            }
        }
    }

    fun deleteTaskAttachment(
        taskId: String,
        attachmentId: String,
        onResult: ((Result<TaskItem>) -> Unit)? = null
    ) {
        val numericTaskId = taskId.toIntOrNull()
        val numericAttId = attachmentId.toIntOrNull()
        if (numericTaskId == null || numericTaskId <= 0 || numericAttId == null || numericAttId <= 0) {
            onResult?.invoke(Result.failure(IllegalStateException("Lampiran belum tersinkron dengan server")))
            return
        }

        val existing = getTaskById(taskId)
        scope.launch {
            val result = runCatching {
                val response = ApiClient.service.deleteTaskAttachment(numericTaskId, numericAttId)
                if (!response.isSuccessful) {
                    throw IllegalStateException(Token.parseApiError(response))
                }
                val dto = response.body()?.task
                    ?: throw IllegalStateException("Respons server kosong")
                dto.toDomain(existing)
            }

            withContext(Dispatchers.Main) {
                result.onSuccess { serverTask ->
                    Memory.upsertTaskInMemory(serverTask)
                    Memory.saveTasks()
                    Memory.notifyListeners()
                    onResult?.invoke(Result.success(serverTask))
                }.onFailure { error ->
                    onResult?.invoke(Result.failure(error))
                }
            }
        }
    }

    fun patchTaskReminder(
        taskId: String,
        enabled: Boolean,
        offsetMinutes: Int?,
        onResult: ((Result<TaskItem>) -> Unit)? = null
    ) {
        val numericTaskId = taskId.toIntOrNull()
        if (numericTaskId == null || numericTaskId <= 0) {
            onResult?.invoke(Result.failure(IllegalStateException("Tugas belum tersinkron dengan server")))
            return
        }

        val existing = getTaskById(taskId)
        scope.launch {
            val result = runCatching {
                val response = ApiClient.service.patchTaskReminder(
                    numericTaskId,
                    PatchTaskReminderRequest(
                        is_reminder_aktif = if (enabled) 1 else 0,
                        reminder_offset_menit = offsetMinutes
                    )
                )
                if (!response.isSuccessful) {
                    throw IllegalStateException(Token.parseApiError(response))
                }
                val dto = response.body() ?: throw IllegalStateException("Respons server kosong")
                dto.toDomain(existing)
            }

            withContext(Dispatchers.Main) {
                result.onSuccess { serverTask ->
                    Memory.upsertTaskInMemory(serverTask)
                    Memory.saveTasks()
                    rescheduleRemindersIfReady()
                    Memory.notifyListeners()
                    onResult?.invoke(Result.success(serverTask))
                }.onFailure { error ->
                    onResult?.invoke(Result.failure(error))
                }
            }
        }
    }

    private fun resolveCourseId(task: TaskItem): Int {
        if (task.courseId > 0) return task.courseId
        val matched = Memory.courses.firstOrNull {
            it.code.equals(task.courseCode, ignoreCase = true) ||
                it.name.equals(task.courseName, ignoreCase = true)
        }
        return matched?.id?.takeIf { it > 0 } ?: Memory.courses.firstOrNull()?.id?.takeIf { it > 0 } ?: 1
    }
}
