package com.example.student_task_manager.data

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import com.example.student_task_manager.BuildConfig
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
import com.example.student_task_manager.network.AddSubTaskRequest
import com.example.student_task_manager.network.ApiClient
import com.example.student_task_manager.network.BootstrapResponse
import com.example.student_task_manager.network.CreateNotificationRequest
import com.example.student_task_manager.network.LoginRequest
import com.example.student_task_manager.network.PatchTaskReminderRequest
import com.example.student_task_manager.network.RegisterRequest
import com.example.student_task_manager.network.TaskDto
import com.example.student_task_manager.network.toCreateRequest
import com.example.student_task_manager.network.toDomain
import com.example.student_task_manager.network.toUpdateRequest
import com.example.student_task_manager.util.ImageUploadHelper
import com.example.student_task_manager.worker.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import retrofit2.Response
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.UUID

object TaskRepository {

    const val BACKUP_APP_NAME = "Student Task Manager"
    const val BACKUP_FORMAT_VERSION = 1

    private const val PREF_NAME = "student_task_manager_prefs"
    private const val KEY_TASKS = "tasks_json"
    private const val KEY_PROFILE = "profile_json"
    private const val KEY_PREFS = "app_prefs_json"
    private const val KEY_COURSES = "courses_json"
    private const val KEY_AUTH_TOKEN = "auth_token"
    private const val KEY_IS_LOGGED_IN = "is_logged_in"
    private const val KEY_NOTIFICATIONS = "notifications_json"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var appContext: Context? = null
    private var prefs: SharedPreferences? = null
    private val tasks = mutableListOf<TaskItem>()
    private val notifications = mutableListOf<NotificationItem>()
    private val courses = mutableListOf<CourseOption>().apply {
        addAll(defaultCourses())
    }
    private var userProfile = UserProfile()
    private var appPreferences = AppPreferences()
    private var dailySummaryTime: String = "07:00:00"
    private var authToken: String? = null
    private var loggedIn: Boolean = false
    private val listeners = mutableSetOf<() -> Unit>()
    private var sessionExpiredListener: (() -> Unit)? = null
    private var sessionExpiryNotified = false
    private var initialized = false

    val courseOptions: List<CourseOption>
        get() = courses.toList()

    private fun defaultCourses(): List<CourseOption> = listOf(
        CourseOption("IF3024", "Pemrograman Android", "Dr. Ir. Budi Raharjo, M.T.", id = 1),
        CourseOption("IF2011", "Basis Data", "Prof. Dr. Rina Kusuma, M.Kom.", id = 2),
        CourseOption("IF4032", "Data Mining", "Dr. Hendra Wijaya, M.Sc.", id = 3),
        CourseOption("IF2014", "Sistem Operasi", "Ir. Agus Santoso, M.T.", id = 4),
        CourseOption("IF3170", "Sistem Cerdas & AI", "Dr. Sari Wulandari, M.Kom.", id = 5),
        CourseOption("IF3018", "Jaringan Komputer", "Dimas Pratama, S.Kom., M.T.", id = 6)
    )

    fun init(context: Context) {
        if (initialized) return
        appContext = context.applicationContext
        prefs = appContext?.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        loadFromPrefs()
        ApiClient.authToken = authToken
        initialized = true
        if (loggedIn) {
            syncFromServer()
        }
    }

    fun isLoggedIn(): Boolean = loggedIn && !authToken.isNullOrBlank()

    fun getAuthToken(): String? = authToken

    /**
     * Dipanggil ketika server menolak Bearer token (HTTP 401). Listener dipasang
     * oleh Application agar pengguna diarahkan kembali ke layar login.
     */
    fun setSessionExpiredListener(listener: (() -> Unit)?) {
        sessionExpiredListener = listener
    }

    fun login(username: String, password: String, onResult: (Result<UserProfile>) -> Unit) {
        scope.launch {
            val result = runCatching {
                val response = try {
                    ApiClient.service.login(LoginRequest(username = username, password = password))
                } catch (e: IOException) {
                    throw IllegalStateException(
                        "Tidak dapat terhubung ke server API (${BuildConfig.API_BASE_URL}). " +
                            "Pastikan backend PHP berjalan (start-backend.bat / php -S 0.0.0.0:8080 backend/index.php). " +
                            "Emulator harus 10.0.2.2; HP fisik harus memakai IP laptop di Wi-Fi yang sama.",
                        e
                    )
                }

                if (!response.isSuccessful) {
                    throw IllegalStateException(parseApiError(response))
                }

                val authBody = response.body() ?: throw IllegalStateException("Respons server kosong")
                if (authBody.token.isBlank()) {
                    throw IllegalStateException("Token autentikasi tidak diterima dari server")
                }

                val profile = authBody.user?.toDomain() ?: UserProfile(username = username)
                ApiClient.authToken = authBody.token
                val bootstrap = runCatching {
                    val bsResp = ApiClient.service.getBootstrap()
                    if (bsResp.isSuccessful) bsResp.body() else null
                }.getOrNull()

                Triple(authBody.token, profile, bootstrap)
            }

            withContext(Dispatchers.Main) {
                result.onSuccess { (token, profile, bootstrap) ->
                    authToken = token
                    loggedIn = true
                    ApiClient.authToken = token
                    prefs?.edit()
                        ?.putString(KEY_AUTH_TOKEN, token)
                        ?.putBoolean(KEY_IS_LOGGED_IN, true)
                        ?.apply()

                    userProfile = profile
                    saveProfile()
                    if (bootstrap != null) {
                        applyBootstrap(bootstrap)
                    } else {
                        notifyListeners()
                    }
                    onResult(Result.success(userProfile))
                }.onFailure { error ->
                    onResult(Result.failure(error))
                }
            }
        }
    }

    fun register(request: RegisterRequest, onResult: (Result<UserProfile>) -> Unit) {
        scope.launch {
            val result = runCatching {
                val response = try {
                    ApiClient.service.register(request)
                } catch (e: IOException) {
                    throw IllegalStateException(
                        "Tidak dapat terhubung ke server API (${BuildConfig.API_BASE_URL}). " +
                            "Pastikan backend PHP berjalan (start-backend.bat / php -S 0.0.0.0:8080 backend/index.php). " +
                            "Emulator harus 10.0.2.2; HP fisik harus memakai IP laptop di Wi-Fi yang sama.",
                        e
                    )
                }

                if (!response.isSuccessful) {
                    throw IllegalStateException(parseApiError(response))
                }

                val authBody = response.body() ?: throw IllegalStateException("Respons server kosong")
                if (authBody.token.isBlank()) {
                    throw IllegalStateException("Token autentikasi tidak diterima dari server")
                }

                val profile = authBody.user?.toDomain() ?: UserProfile(
                    username = request.username,
                    name = request.nama_lengkap,
                    email = request.email
                )
                ApiClient.authToken = authBody.token
                val bootstrap = runCatching {
                    val bsResp = ApiClient.service.getBootstrap()
                    if (bsResp.isSuccessful) bsResp.body() else null
                }.getOrNull()

                Triple(authBody.token, profile, bootstrap)
            }

            withContext(Dispatchers.Main) {
                result.onSuccess { (token, profile, bootstrap) ->
                    authToken = token
                    loggedIn = true
                    ApiClient.authToken = token
                    prefs?.edit()
                        ?.putString(KEY_AUTH_TOKEN, token)
                        ?.putBoolean(KEY_IS_LOGGED_IN, true)
                        ?.apply()

                    userProfile = profile
                    saveProfile()
                    if (bootstrap != null) {
                        applyBootstrap(bootstrap)
                    } else {
                        tasks.clear()
                        saveTasks()
                        notifyListeners()
                    }
                    onResult(Result.success(userProfile))
                }.onFailure { error ->
                    onResult(Result.failure(error))
                }
            }
        }
    }

    fun logout(onComplete: (() -> Unit)? = null) {
        val currentToken = authToken
        scope.launch {
            if (!currentToken.isNullOrBlank()) {
                runCatching { ApiClient.service.logout() }
            }

            withContext(Dispatchers.Main) {
                authToken = null
                loggedIn = false
                ApiClient.authToken = null

                tasks.clear()
                notifications.clear()
                courses.clear()
                courses.addAll(defaultCourses())
                userProfile = UserProfile()

                prefs?.edit()
                    ?.remove(KEY_AUTH_TOKEN)
                    ?.putBoolean(KEY_IS_LOGGED_IN, false)
                    ?.remove(KEY_TASKS)
                    ?.remove(KEY_NOTIFICATIONS)
                    ?.remove(KEY_PROFILE)
                    ?.remove(KEY_COURSES)
                    ?.apply()

                appContext?.let { ctx -> ReminderScheduler.syncAll(ctx) }
                notifyListeners()
                onComplete?.invoke()
            }
        }
    }

    fun addListener(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    private fun notifyListeners() {
        listeners.toList().forEach { it.invoke() }
    }

    fun getAllTasks(): List<TaskItem> = tasks.toList()

    fun getTaskById(id: String): TaskItem? = tasks.firstOrNull { it.id == id }

    fun getUserProfile(): UserProfile = userProfile

    fun getAppPreferences(): AppPreferences = appPreferences

    fun getNotifications(): List<NotificationItem> = notifications.toList()

    private fun rescheduleRemindersIfReady() {
        val ctx = appContext ?: return
        if (isLoggedIn()) {
            ReminderScheduler.syncAll(ctx)
        }
    }

    fun syncFromServer(onResult: ((Result<Unit>) -> Unit)? = null) {
        scope.launch {
            val result = runCatching {
                val response = ApiClient.service.getBootstrap()
                if (!response.isSuccessful) {
                    throw IllegalStateException(parseApiError(response))
                }
                response.body() ?: throw IllegalStateException("Respons server kosong")
            }

            withContext(Dispatchers.Main) {
                result.onSuccess { bootstrap ->
                    applyBootstrap(bootstrap)
                    onResult?.invoke(Result.success(Unit))
                }.onFailure { error ->
                    onResult?.invoke(Result.failure(error))
                }
            }
        }
    }

    private fun applyBootstrap(bootstrap: BootstrapResponse) {
        if (bootstrap.courses.isNotEmpty()) {
            courses.clear()
            courses.addAll(bootstrap.courses.map { it.toDomain() })
            saveCourses()
        }

        bootstrap.profile?.let { dto ->
            userProfile = dto.toDomain()
            saveProfile()
        }

        bootstrap.preferences?.let { dto ->
            dailySummaryTime = dto.waktu_ringkasan_harian.ifBlank { "07:00:00" }
            appPreferences = dto.toDomain(appPreferences.googleCalendarSynced)
            savePreferences()
        }

        val existingById = tasks.associateBy { it.id }
        val syncedTasks = bootstrap.tasks.map { dto ->
            dto.toDomain(existingById[dto.id.toString()])
        }
        tasks.clear()
        tasks.addAll(syncedTasks)
        saveTasks()

        notifications.clear()
        notifications.addAll(bootstrap.notifications.map { it.toDomain() })
        saveNotifications()

        rescheduleRemindersIfReady()
        notifyListeners()
    }

    data class RestoreSummary(
        val tasksCreated: Int,
        val tasksUpdated: Int,
        val subTasksRestored: Int,
        val attachmentsSkipped: Int
    )

    /**
     * Membentuk isi file cadangan (.json) dari data akun yang sedang login:
     * profil, preferensi, daftar mata kuliah, dan seluruh tugas beserta
     * subtugas serta metadata lampirannya.
     */
    fun buildBackupJson(): String {
        val root = JSONObject().apply {
            put("app", BACKUP_APP_NAME)
            put("format_version", BACKUP_FORMAT_VERSION)
            put("exported_at", OffsetDateTime.now().withNano(0).toString())
            put("account", JSONObject().apply {
                put("username", userProfile.username)
                put("name", userProfile.name)
                put("email", userProfile.email)
            })
            put("profile", profileToJson())
            put("preferences", preferencesToJson())
            put("courses", coursesToJson())
            put(
                "tasks",
                JSONArray().apply {
                    tasks.forEach { put(taskToJson(it)) }
                }
            )
        }
        return root.toString(2)
    }

    /**
     * Memulihkan cadangan ke akun yang sedang login. Tugas yang belum ada di
     * server dibuat baru, tugas yang sudah ada diperbarui, lalu subtugas
     * dipulihkan lewat endpoint subtugas. File foto lampiran tidak ikut karena
     * file biner tidak disimpan di dalam JSON.
     */
    fun restoreBackup(json: String, onResult: (Result<RestoreSummary>) -> Unit) {
        if (!isLoggedIn()) {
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
                    val restored = userProfile.copy(
                        name = obj.optString("name", userProfile.name),
                        major = obj.optString("major", userProfile.major),
                        university = obj.optString("university", userProfile.university),
                        nim = obj.optString("nim", userProfile.nim),
                        semester = obj.optString("semester", userProfile.semester),
                        isActive = obj.optBoolean("isActive", userProfile.isActive),
                        email = obj.optString("email", userProfile.email)
                    )
                    val response = ApiClient.service.updateProfile(restored.toUpdateRequest())
                    if (!response.isSuccessful) {
                        throw IllegalStateException(parseApiError(response))
                    }
                    userProfile = response.body()?.toDomain() ?: restored
                    saveProfile()
                }

                root.optJSONObject("preferences")?.let { obj ->
                    val restored = AppPreferences(
                        deadlineReminder = obj.optBoolean("deadlineReminder", appPreferences.deadlineReminder),
                        dailySummary = obj.optBoolean("dailySummary", appPreferences.dailySummary),
                        reminderInterval = obj.optString("reminderInterval", appPreferences.reminderInterval),
                        themeMode = AppThemeMode.fromPref(
                            obj.optInt("themeMode", appPreferences.themeMode.prefValue)
                        ),
                        googleCalendarSynced = obj.optBoolean(
                            "googleCalendarSynced",
                            appPreferences.googleCalendarSynced
                        )
                    )
                    val response = ApiClient.service.updatePreferences(
                        restored.toUpdateRequest(dailySummaryTime)
                    )
                    if (!response.isSuccessful) {
                        throw IllegalStateException(parseApiError(response))
                    }
                    appPreferences = restored
                    savePreferences()
                }

                val tasksArray = root.optJSONArray("tasks") ?: JSONArray()
                for (index in 0 until tasksArray.length()) {
                    val taskJson = tasksArray.optJSONObject(index) ?: continue
                    val task = taskFromJson(taskJson)
                    val courseId = resolveRestoreCourseId(task)
                    val numericId = task.id.toIntOrNull()
                    val existsOnServer = numericId != null && numericId > 0 &&
                        tasks.any { it.id == numericId.toString() }

                    if (existsOnServer) {
                        val response = ApiClient.service.updateTask(numericId!!, task.toUpdateRequest(courseId))
                        if (!response.isSuccessful) {
                            throw IllegalStateException("${parseApiError(response)} (${task.title})")
                        }
                        response.body()?.let { dto -> upsertTaskInMemory(dto.toDomain(task)) }
                        tasksUpdated++
                    } else {
                        val response = ApiClient.service.createTask(task.toCreateRequest(courseId))
                        if (!response.isSuccessful) {
                            throw IllegalStateException("${parseApiError(response)} (${task.title})")
                        }
                        val createdDto = response.body()
                            ?: throw IllegalStateException("Respons server kosong untuk ${task.title}")
                        tasks.add(0, createdDto.toDomain())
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
                        latestDto?.let { dto -> upsertTaskInMemory(dto.toDomain(task)) }
                    }
                }

                saveTasks()
                rescheduleRemindersIfReady()
                RestoreSummary(tasksCreated, tasksUpdated, subTasksRestored, attachmentsSkipped)
            }

            withContext(Dispatchers.Main) {
                result.onSuccess { notifyListeners() }
                onResult(result)
            }
        }
    }

    private fun resolveRestoreCourseId(task: TaskItem): Int {
        val byCode = courses.firstOrNull { it.code.equals(task.courseCode, ignoreCase = true) }
        if (byCode != null && byCode.id > 0) return byCode.id
        val byId = courses.firstOrNull { it.id == task.courseId }
        if (byId != null && byId.id > 0) return byId.id
        return courses.firstOrNull()?.id?.takeIf { it > 0 } ?: 1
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
                    throw IllegalStateException(parseApiError(response))
                }
                val dto = response.body() ?: throw IllegalStateException("Detail tugas kosong")
                dto.toDomain()
            }

            withContext(Dispatchers.Main) {
                result.onSuccess { detailed ->
                    upsertTaskInMemory(detailed)
                    saveTasks()
                    notifyListeners()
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
                    throw IllegalStateException(parseApiError(response))
                }
                val dto = response.body() ?: throw IllegalStateException("Respons server kosong")
                dto.toDomain()
            }

            withContext(Dispatchers.Main) {
                result.onSuccess { created ->
                    tasks.add(0, created)
                    saveTasks()
                    rescheduleRemindersIfReady()
                    notifyListeners()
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
                    throw IllegalStateException(parseApiError(response))
                }
                val dto = response.body() ?: throw IllegalStateException("Respons server kosong")
                dto.toDomain(updated)
            }

            withContext(Dispatchers.Main) {
                result.onSuccess { serverTask ->
                    upsertTaskInMemory(serverTask)
                    saveTasks()
                    rescheduleRemindersIfReady()
                    notifyListeners()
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
                    throw IllegalStateException(parseApiError(response))
                }
            }

            withContext(Dispatchers.Main) {
                result.onSuccess {
                    tasks.removeAll { it.id == taskId }
                    appContext?.let { ctx -> ReminderScheduler.cancelTaskReminder(ctx, taskId) }
                    saveTasks()
                    notifyListeners()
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
                    throw IllegalStateException(parseApiError(response))
                }
                val dto = response.body() ?: throw IllegalStateException("Respons server kosong")
                dto.toDomain(existing)
            }

            withContext(Dispatchers.Main) {
                result.onSuccess { serverTask ->
                    upsertTaskInMemory(serverTask)
                    saveTasks()
                    rescheduleRemindersIfReady()
                    notifyListeners()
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
                    throw IllegalStateException(parseApiError(response))
                }
                val dto = response.body() ?: throw IllegalStateException("Respons server kosong")
                dto.toDomain(existing)
            }

            withContext(Dispatchers.Main) {
                result.onSuccess { serverTask ->
                    upsertTaskInMemory(serverTask)
                    saveTasks()
                    rescheduleRemindersIfReady()
                    notifyListeners()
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
                    throw IllegalStateException(parseApiError(response))
                }
                val dto = response.body() ?: throw IllegalStateException("Respons server kosong")
                dto.toDomain(existing)
            }

            withContext(Dispatchers.Main) {
                result.onSuccess { serverTask ->
                    upsertTaskInMemory(serverTask)
                    saveTasks()
                    rescheduleRemindersIfReady()
                    notifyListeners()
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
                    throw IllegalStateException(parseApiError(response))
                }
                val dto = response.body()?.task
                    ?: throw IllegalStateException("Respons server kosong")
                dto.toDomain(existing)
            }

            withContext(Dispatchers.Main) {
                result.onSuccess { serverTask ->
                    upsertTaskInMemory(serverTask)
                    saveTasks()
                    rescheduleRemindersIfReady()
                    notifyListeners()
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
                    throw IllegalStateException(parseApiError(response))
                }
                response.body()?.jumlah_dihapus ?: 0
            }

            withContext(Dispatchers.Main) {
                result.onSuccess { removedCount ->
                    tasks.removeAll { it.status == TaskStatus.COMPLETED }
                    saveTasks()
                    notifyListeners()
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
                    throw IllegalStateException(parseApiError(response))
                }
                val dto = response.body() ?: throw IllegalStateException("Respons server kosong")
                dto.toDomain()
            }

            withContext(Dispatchers.Main) {
                result.onSuccess { updated ->
                    userProfile = updated
                    saveProfile()
                    notifyListeners()
                    onResult?.invoke(Result.success(updated))
                }.onFailure { error ->
                    onResult?.invoke(Result.failure(error))
                }
            }
        }
    }

    fun uploadProfileAvatar(
        imageFile: File,
        displayName: String,
        onResult: ((Result<UserProfile>) -> Unit)? = null
    ) {
        if (!isLoggedIn()) {
            onResult?.invoke(
                Result.failure(IllegalStateException("Sesi login tidak valid. Silakan login ulang."))
            )
            return
        }

        scope.launch {
            val result = runCatching {
                val part = ImageUploadHelper.toMultipartPart(imageFile, "file")
                val nameBody = displayName.trim()
                    .ifBlank { imageFile.name }
                    .toRequestBody("text/plain".toMediaType())

                val response = try {
                    ApiClient.service.uploadProfileAvatar(part, nameBody)
                } catch (e: IOException) {
                    throw IllegalStateException(
                        "Tidak bisa menghubungi server API (${BuildConfig.API_BASE_URL}). " +
                            "Pastikan backend PHP sudah berjalan dan perangkat/emulator terhubung.",
                        e
                    )
                }

                if (!response.isSuccessful) {
                    throw IllegalStateException(parseApiError(response))
                }

                val dto = response.body()?.profile
                    ?: throw IllegalStateException("Respons unggah foto profil kosong")
                dto.toDomain()
            }.also {
                runCatching { imageFile.delete() }
            }

            withContext(Dispatchers.Main) {
                result.onSuccess { updated ->
                    userProfile = updated
                    saveProfile()
                    notifyListeners()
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
        appPreferences = newPrefs
        savePreferences()
        notifyListeners()

        val request = newPrefs.toUpdateRequest(dailySummaryTime)
        scope.launch {
            val result = runCatching {
                val response = ApiClient.service.updatePreferences(request)
                if (!response.isSuccessful) {
                    throw IllegalStateException(parseApiError(response))
                }
                val dto = response.body() ?: throw IllegalStateException("Respons server kosong")
                dailySummaryTime = dto.waktu_ringkasan_harian.ifBlank { dailySummaryTime }
                dto.toDomain(appPreferences.googleCalendarSynced)
            }

            withContext(Dispatchers.Main) {
                result.onSuccess { serverPrefs ->
                    appPreferences = serverPrefs
                    savePreferences()
                    rescheduleRemindersIfReady()
                    notifyListeners()
                    onResult?.invoke(Result.success(serverPrefs))
                }.onFailure { error ->
                    onResult?.invoke(Result.failure(error))
                }
            }
        }
    }

    fun uploadTaskAttachment(
        taskId: String,
        imageFile: File,
        displayName: String,
        onResult: ((Result<TaskItem>) -> Unit)? = null
    ) {
        val numericTaskId = taskId.toIntOrNull()
        if (numericTaskId == null || numericTaskId <= 0) {
            onResult?.invoke(Result.failure(IllegalStateException("Tugas belum tersinkron dengan server")))
            return
        }
        if (!isLoggedIn()) {
            onResult?.invoke(
                Result.failure(IllegalStateException("Sesi login tidak valid. Silakan login ulang."))
            )
            return
        }

        val existing = getTaskById(taskId)
        scope.launch {
            val result = runCatching {
                val part = ImageUploadHelper.toMultipartPart(imageFile, "file")
                val nameBody = displayName.trim()
                    .ifBlank { imageFile.name }
                    .toRequestBody("text/plain".toMediaType())

                val response = try {
                    ApiClient.service.uploadTaskAttachment(numericTaskId, part, nameBody)
                } catch (e: IOException) {
                    throw IllegalStateException(
                        "Tidak bisa menghubungi server API (${BuildConfig.API_BASE_URL}). " +
                            "Pastikan backend PHP sudah berjalan dan perangkat/emulator terhubung.",
                        e
                    )
                }

                if (!response.isSuccessful) {
                    throw IllegalStateException(parseApiError(response))
                }

                val dto = response.body()?.task
                    ?: throw IllegalStateException("Respons unggahan kosong")
                dto.toDomain(existing)
            }.also {
                runCatching { imageFile.delete() }
            }

            withContext(Dispatchers.Main) {
                result.onSuccess { serverTask ->
                    upsertTaskInMemory(serverTask)
                    saveTasks()
                    notifyListeners()
                    onResult?.invoke(Result.success(serverTask))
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
                    throw IllegalStateException(parseApiError(response))
                }
                val dto = response.body()?.task
                    ?: throw IllegalStateException("Respons server kosong")
                dto.toDomain(existing)
            }

            withContext(Dispatchers.Main) {
                result.onSuccess { serverTask ->
                    upsertTaskInMemory(serverTask)
                    saveTasks()
                    notifyListeners()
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
                    throw IllegalStateException(parseApiError(response))
                }
                val dto = response.body() ?: throw IllegalStateException("Respons server kosong")
                dto.toDomain(existing)
            }

            withContext(Dispatchers.Main) {
                result.onSuccess { serverTask ->
                    upsertTaskInMemory(serverTask)
                    saveTasks()
                    rescheduleRemindersIfReady()
                    notifyListeners()
                    onResult?.invoke(Result.success(serverTask))
                }.onFailure { error ->
                    onResult?.invoke(Result.failure(error))
                }
            }
        }
    }

    fun fetchNotifications(onResult: ((Result<List<NotificationItem>>) -> Unit)? = null) {
        scope.launch {
            val result = runCatching {
                val response = ApiClient.service.getNotifications(limit = 30)
                if (!response.isSuccessful) {
                    throw IllegalStateException(parseApiError(response))
                }
                response.body().orEmpty().map { it.toDomain() }
            }

            withContext(Dispatchers.Main) {
                result.onSuccess { list ->
                    notifications.clear()
                    notifications.addAll(list)
                    saveNotifications()
                    notifyListeners()
                    onResult?.invoke(Result.success(list))
                }.onFailure { error ->
                    onResult?.invoke(Result.failure(error))
                }
            }
        }
    }

    fun markAllNotificationsRead(onResult: ((Result<Int>) -> Unit)? = null) {
        scope.launch {
            val result = runCatching {
                val response = ApiClient.service.markNotificationRead("all")
                if (!response.isSuccessful) {
                    throw IllegalStateException(parseApiError(response))
                }
                response.body()?.jumlah_diperbarui ?: 0
            }

            withContext(Dispatchers.Main) {
                result.onSuccess { updatedCount ->
                    val updated = notifications.map { it.copy(isRead = true) }
                    notifications.clear()
                    notifications.addAll(updated)
                    saveNotifications()
                    notifyListeners()
                    onResult?.invoke(Result.success(updatedCount))
                }.onFailure { error ->
                    onResult?.invoke(Result.failure(error))
                }
            }
        }
    }

    suspend fun recordTriggeredNotificationBlocking(
        taskId: Int?,
        type: String,
        title: String,
        message: String,
        scheduledAt: String? = null,
        sentAt: String? = null
    ) {
        if (!isLoggedIn()) return
        runCatching {
            val response = ApiClient.service.createNotification(
                CreateNotificationRequest(
                    task_id = taskId,
                    tipe = type,
                    judul = title,
                    pesan = message,
                    dijadwalkan_at = scheduledAt,
                    terkirim_at = sentAt
                )
            )
            if (response.isSuccessful) {
                response.body()?.toDomain()?.let { saved ->
                    withContext(Dispatchers.Main) {
                        notifications.removeAll { it.id == saved.id }
                        notifications.add(0, saved)
                        saveNotifications()
                        notifyListeners()
                    }
                }
            }
        }
    }

    private fun resolveCourseId(task: TaskItem): Int {
        if (task.courseId > 0) return task.courseId
        val matched = courses.firstOrNull {
            it.code.equals(task.courseCode, ignoreCase = true) ||
                it.name.equals(task.courseName, ignoreCase = true)
        }
        return matched?.id?.takeIf { it > 0 } ?: courses.firstOrNull()?.id?.takeIf { it > 0 } ?: 1
    }

    private fun upsertTaskInMemory(task: TaskItem) {
        val index = tasks.indexOfFirst { it.id == task.id }
        if (index != -1) {
            tasks[index] = task
        } else {
            tasks.add(0, task)
        }
    }

    private fun parseApiError(response: Response<*>): String {
        val path = runCatching { response.raw().request.url.encodedPath }.getOrDefault("")
        val isAuthAttempt = path.endsWith("/auth/login") || path.endsWith("/auth/register")

        // Token tersimpan bisa saja sudah tidak berlaku (mis. login ulang dari
        // Postman/perangkat lain atau database di-reset). Tangani 401 secara
        // terpusat agar pengguna diminta login ulang, bukan gagal terus.
        if (response.code() == 401 && !isAuthAttempt) {
            expireSession()
        }

        val raw = runCatching { response.errorBody()?.string() }.getOrNull().orEmpty()
        if (raw.isNotBlank()) {
            val message = runCatching { JSONObject(raw).optString("pesan") }.getOrNull()
            if (!message.isNullOrBlank()) {
                return message
            }
        }
        return "Gagal terhubung ke server (HTTP ${response.code()})"
    }

    /**
     * Membersihkan token/sesi lokal lalu memberi tahu Application untuk membuka
     * layar login. Dijalankan di main thread karena mengubah state yang dibaca UI.
     */
    private fun expireSession() {
        if (sessionExpiryNotified) return
        sessionExpiryNotified = true

        Handler(Looper.getMainLooper()).post {
            if (authToken.isNullOrBlank() && !loggedIn) {
                sessionExpiryNotified = false
                return@post
            }

            authToken = null
            loggedIn = false
            ApiClient.authToken = null

            tasks.clear()
            notifications.clear()
            courses.clear()
            courses.addAll(defaultCourses())
            userProfile = UserProfile()

            prefs?.edit()
                ?.remove(KEY_AUTH_TOKEN)
                ?.putBoolean(KEY_IS_LOGGED_IN, false)
                ?.remove(KEY_TASKS)
                ?.remove(KEY_NOTIFICATIONS)
                ?.remove(KEY_PROFILE)
                ?.remove(KEY_COURSES)
                ?.apply()

            appContext?.let { ctx -> ReminderScheduler.syncAll(ctx) }
            notifyListeners()
            sessionExpiredListener?.invoke()
            sessionExpiryNotified = false
        }
    }

    private fun loadFromPrefs() {
        val sp = prefs
        if (sp == null) {
            tasks.clear()
            tasks.addAll(createSampleTasks())
            return
        }

        authToken = sp.getString(KEY_AUTH_TOKEN, null)
        loggedIn = sp.getBoolean(KEY_IS_LOGGED_IN, false) && !authToken.isNullOrBlank()

        val coursesJson = sp.getString(KEY_COURSES, null)
        if (!coursesJson.isNullOrBlank()) {
            runCatching {
                val arr = JSONArray(coursesJson)
                val parsed = mutableListOf<CourseOption>()
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    parsed.add(
                        CourseOption(
                            code = obj.optString("code", ""),
                            name = obj.optString("name", ""),
                            lecturer = obj.optString("lecturer", ""),
                            id = obj.optInt("id", 0)
                        )
                    )
                }
                if (parsed.isNotEmpty()) {
                    courses.clear()
                    courses.addAll(parsed)
                }
            }
        }

        val tasksJson = sp.getString(KEY_TASKS, null)
        if (tasksJson.isNullOrBlank()) {
            tasks.clear()
            tasks.addAll(createSampleTasks())
            saveTasks()
        } else {
            runCatching {
                val arr = JSONArray(tasksJson)
                tasks.clear()
                for (i in 0 until arr.length()) {
                    tasks.add(taskFromJson(arr.getJSONObject(i)))
                }
            }.onFailure {
                tasks.clear()
                tasks.addAll(createSampleTasks())
            }
        }

        val profileJson = sp.getString(KEY_PROFILE, null)
        if (!profileJson.isNullOrBlank()) {
            runCatching {
                val obj = JSONObject(profileJson)
                userProfile = UserProfile(
                    username = obj.optString("username", userProfile.username),
                    name = obj.optString("name", userProfile.name),
                    major = obj.optString("major", userProfile.major),
                    university = obj.optString("university", userProfile.university),
                    nim = obj.optString("nim", userProfile.nim),
                    semester = obj.optString("semester", userProfile.semester),
                    isActive = obj.optBoolean("isActive", true),
                    email = obj.optString("email", userProfile.email),
                    avatarUrl = obj.optString("avatarUrl", userProfile.avatarUrl)
                )
            }
        }

        val prefsJson = sp.getString(KEY_PREFS, null)
        if (!prefsJson.isNullOrBlank()) {
            runCatching {
                val obj = JSONObject(prefsJson)
                appPreferences = AppPreferences(
                    deadlineReminder = obj.optBoolean("deadlineReminder", true),
                    dailySummary = obj.optBoolean("dailySummary", true),
                    reminderInterval = obj.optString("reminderInterval", "1 Hari Sebelumnya"),
                    themeMode = AppThemeMode.fromPref(obj.optInt("themeMode", AppThemeMode.LIGHT.prefValue)),
                    googleCalendarSynced = obj.optBoolean("googleCalendarSynced", true)
                )
            }
        }

        val notifJson = sp.getString(KEY_NOTIFICATIONS, null)
        if (!notifJson.isNullOrBlank()) {
            runCatching {
                val arr = JSONArray(notifJson)
                notifications.clear()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    notifications.add(
                        NotificationItem(
                            id = o.optString("id", ""),
                            taskId = if (o.has("taskId") && !o.isNull("taskId")) o.optString("taskId") else null,
                            taskTitle = if (o.has("taskTitle") && !o.isNull("taskTitle")) o.optString("taskTitle") else null,
                            courseCode = if (o.has("courseCode") && !o.isNull("courseCode")) o.optString("courseCode") else null,
                            type = o.optString("type", "deadline_custom"),
                            title = o.optString("title", ""),
                            message = o.optString("message", ""),
                            isRead = o.optBoolean("isRead", false),
                            scheduledAt = if (o.has("scheduledAt") && !o.isNull("scheduledAt")) o.optString("scheduledAt") else null,
                            sentAt = if (o.has("sentAt") && !o.isNull("sentAt")) o.optString("sentAt") else null,
                            createdAt = if (o.has("createdAt") && !o.isNull("createdAt")) o.optString("createdAt") else null
                        )
                    )
                }
            }
        }
    }

    private fun saveCourses() {
        prefs?.edit()?.putString(KEY_COURSES, coursesToJson().toString())?.apply()
    }

    private fun saveTasks() {
        val arr = JSONArray()
        tasks.forEach { arr.put(taskToJson(it)) }
        prefs?.edit()?.putString(KEY_TASKS, arr.toString())?.apply()
    }

    private fun saveProfile() {
        prefs?.edit()?.putString(KEY_PROFILE, profileToJson().toString())?.apply()
    }

    private fun savePreferences() {
        prefs?.edit()?.putString(KEY_PREFS, preferencesToJson().toString())?.apply()
    }

    private fun coursesToJson(): JSONArray = JSONArray().apply {
        courses.forEach { course ->
            put(
                JSONObject().apply {
                    put("id", course.id)
                    put("code", course.code)
                    put("name", course.name)
                    put("lecturer", course.lecturer)
                }
            )
        }
    }

    private fun profileToJson(): JSONObject = JSONObject().apply {
        put("username", userProfile.username)
        put("name", userProfile.name)
        put("major", userProfile.major)
        put("university", userProfile.university)
        put("nim", userProfile.nim)
        put("semester", userProfile.semester)
        put("isActive", userProfile.isActive)
        put("email", userProfile.email)
        put("avatarUrl", userProfile.avatarUrl)
    }

    private fun preferencesToJson(): JSONObject = JSONObject().apply {
        put("deadlineReminder", appPreferences.deadlineReminder)
        put("dailySummary", appPreferences.dailySummary)
        put("reminderInterval", appPreferences.reminderInterval)
        put("themeMode", appPreferences.themeMode.prefValue)
        put("googleCalendarSynced", appPreferences.googleCalendarSynced)
    }

    private fun saveNotifications() {
        val arr = JSONArray()
        notifications.take(30).forEach { n ->
            arr.put(JSONObject().apply {
                put("id", n.id)
                if (n.taskId != null) put("taskId", n.taskId)
                if (n.taskTitle != null) put("taskTitle", n.taskTitle)
                if (n.courseCode != null) put("courseCode", n.courseCode)
                put("type", n.type)
                put("title", n.title)
                put("message", n.message)
                put("isRead", n.isRead)
                if (n.scheduledAt != null) put("scheduledAt", n.scheduledAt)
                if (n.sentAt != null) put("sentAt", n.sentAt)
                if (n.createdAt != null) put("createdAt", n.createdAt)
            })
        }
        prefs?.edit()?.putString(KEY_NOTIFICATIONS, arr.toString())?.apply()
    }

    private fun taskToJson(task: TaskItem): JSONObject = JSONObject().apply {
        put("id", task.id)
        put("title", task.title)
        put("courseId", task.courseId)
        put("courseCode", task.courseCode)
        put("courseName", task.courseName)
        put("semesterLabel", task.semesterLabel)
        put("lecturer", task.lecturer)
        put("description", task.description)
        put("dueDate", task.dueDate.toString())
        put("dueTime", task.dueTime)
        put("createdDate", task.createdDate.toString())
        put("category", task.category)
        put("weightLabel", task.weightLabel)
        put("priority", task.priority.name)
        put("status", task.status.name)
        put("reminderEnabled", task.reminderEnabled)
        put("repoLink", task.repoLink)
        put("attachmentName", task.attachmentName)
        if (task.reminderOffsetMinutes != null) {
            put("reminderOffsetMinutes", task.reminderOffsetMinutes)
        }
        put("effectiveReminderMinutes", task.effectiveReminderMinutes)
        if (task.apiProgressPercent != null) {
            put("apiProgressPercent", task.apiProgressPercent)
        }
        val attArr = JSONArray()
        task.attachments.forEach { att ->
            attArr.put(JSONObject().apply {
                put("id", att.id)
                put("taskId", att.taskId)
                put("type", att.type)
                put("displayName", att.displayName)
                put("urlOrPath", att.urlOrPath)
                if (att.mimeType != null) put("mimeType", att.mimeType)
                if (att.sizeBytes != null) put("sizeBytes", att.sizeBytes)
            })
        }
        put("attachments", attArr)
        val subArr = JSONArray()
        task.subTasks.forEach { sub ->
            subArr.put(JSONObject().apply {
                put("id", sub.id)
                put("title", sub.title)
                put("isCompleted", sub.isCompleted)
                put("inProgress", sub.inProgress)
            })
        }
        put("subTasks", subArr)
    }

    private fun taskFromJson(obj: JSONObject): TaskItem {
        val subs = mutableListOf<SubTask>()
        val subArr = obj.optJSONArray("subTasks")
        if (subArr != null) {
            for (i in 0 until subArr.length()) {
                val s = subArr.getJSONObject(i)
                subs.add(
                    SubTask(
                        id = s.optString("id", UUID.randomUUID().toString()),
                        title = s.optString("title", ""),
                        isCompleted = s.optBoolean("isCompleted", false),
                        inProgress = s.optBoolean("inProgress", false)
                    )
                )
            }
        }
        val atts = mutableListOf<TaskAttachment>()
        val attArr = obj.optJSONArray("attachments")
        if (attArr != null) {
            for (i in 0 until attArr.length()) {
                val a = attArr.getJSONObject(i)
                atts.add(
                    TaskAttachment(
                        id = a.optString("id", ""),
                        taskId = a.optString("taskId", ""),
                        type = a.optString("type", "file"),
                        displayName = a.optString("displayName", ""),
                        urlOrPath = a.optString("urlOrPath", ""),
                        mimeType = if (a.has("mimeType") && !a.isNull("mimeType")) a.optString("mimeType") else null,
                        sizeBytes = if (a.has("sizeBytes") && !a.isNull("sizeBytes")) a.optLong("sizeBytes") else null
                    )
                )
            }
        }
        return TaskItem(
            id = obj.optString("id", UUID.randomUUID().toString()),
            title = obj.optString("title", ""),
            courseCode = obj.optString("courseCode", "IF3000"),
            courseName = obj.optString("courseName", "Umum"),
            semesterLabel = obj.optString("semesterLabel", "Semester 5"),
            lecturer = obj.optString("lecturer", "Dr. Ir. Budi Raharjo, M.T."),
            description = obj.optString("description", ""),
            dueDate = runCatching { LocalDate.parse(obj.getString("dueDate")) }.getOrDefault(LocalDate.now()),
            dueTime = obj.optString("dueTime", "23:59"),
            createdDate = runCatching { LocalDate.parse(obj.getString("createdDate")) }.getOrDefault(LocalDate.now().minusDays(5)),
            category = obj.optString("category", "Praktikum & Proyek"),
            weightLabel = obj.optString("weightLabel", "Bobot: 20% Nilai"),
            priority = runCatching { TaskPriority.valueOf(obj.getString("priority")) }.getOrDefault(TaskPriority.MEDIUM),
            status = runCatching { TaskStatus.valueOf(obj.getString("status")) }.getOrDefault(TaskStatus.NOT_STARTED),
            reminderEnabled = obj.optBoolean("reminderEnabled", true),
            repoLink = obj.optString("repoLink", ""),
            attachmentName = obj.optString("attachmentName", ""),
            attachments = atts,
            subTasks = subs,
            courseId = obj.optInt("courseId", 1),
            apiProgressPercent = if (obj.has("apiProgressPercent")) obj.optInt("apiProgressPercent") else null,
            reminderOffsetMinutes = if (obj.has("reminderOffsetMinutes") && !obj.isNull("reminderOffsetMinutes")) obj.optInt("reminderOffsetMinutes") else null,
            effectiveReminderMinutes = obj.optInt("effectiveReminderMinutes", 1440)
        )
    }

    private fun createSampleTasks(): List<TaskItem> {
        val today = LocalDate.now()
        return listOf(
            TaskItem(
                id = "1",
                title = "Proyek Akhir Aplikasi Mobile",
                courseCode = "IF3024",
                courseName = "Pemrograman Android",
                semesterLabel = "Semester 5",
                lecturer = "Dr. Ir. Budi Raharjo, M.T.",
                description = "Buatlah aplikasi mobile berbasis Android menggunakan Kotlin dan XML/Jetpack Compose. Fitur wajib meliputi autentikasi, room database lokal, dan navigasi bottom bar. Kumpulkan source code via GitHub repo dan sertakan video demo berdurasi maksimal 5 menit.",
                dueDate = today.plusDays(1),
                dueTime = "23:59",
                createdDate = today.minusDays(8),
                category = "Praktikum & Proyek",
                weightLabel = "Bobot: 30% Nilai",
                priority = TaskPriority.HIGH,
                status = TaskStatus.IN_PROGRESS,
                reminderEnabled = true,
                repoLink = "github.com/org/repo-template",
                attachmentName = "Pedoman_Proyek_2024.pdf",
                subTasks = listOf(
                    SubTask("1", "Desain mockup UI Figma", isCompleted = true),
                    SubTask("2", "Setup repository GitHub dan project base", isCompleted = true),
                    SubTask("3", "Implementasi Room Database & ViewModel", isCompleted = false, inProgress = true),
                    SubTask("4", "Uji coba APK di emulator dan device fisik", isCompleted = false)
                ),
                courseId = 1
            ),
            TaskItem(
                id = "2",
                title = "Laporan Normalisasi Database",
                courseCode = "IF2011",
                courseName = "Basis Data",
                semesterLabel = "Semester 5",
                lecturer = "Prof. Dr. Rina Kusuma, M.Kom.",
                description = "Normalisasi 1NF sampai 3NF skema toko ritel online beserta diagram ketergantungan fungsional dan skrip DDL SQL lengkap.",
                dueDate = today.plusDays(3),
                dueTime = "17:00",
                createdDate = today.minusDays(5),
                category = "Tugas Individu",
                weightLabel = "Bobot: 15% Nilai",
                priority = TaskPriority.MEDIUM,
                status = TaskStatus.NOT_STARTED,
                reminderEnabled = true,
                attachmentName = "Studi_Kasus_Ritel_3NF.pdf",
                subTasks = listOf(
                    SubTask("5", "Identifikasi atribut unnormalized", isCompleted = false),
                    SubTask("6", "Transformasi 1NF, 2NF, dan 3NF", isCompleted = false),
                    SubTask("7", "Susun laporan PDF & ekspor SQL", isCompleted = false)
                ),
                courseId = 2
            ),
            TaskItem(
                id = "3",
                title = "Implementasi Algoritma K-Means",
                courseCode = "IF4032",
                courseName = "Data Mining",
                semesterLabel = "Semester 5",
                lecturer = "Dr. Hendra Wijaya, M.Sc.",
                description = "Eksperimen klasterisasi dataset pelanggan mall menggunakan Python (scikit-learn) dengan evaluasi Elbow Method dan Silhouette Score.",
                dueDate = today.plusDays(4),
                dueTime = "23:59",
                createdDate = today.minusDays(6),
                category = "Analisis Data",
                weightLabel = "Bobot: 20% Nilai",
                priority = TaskPriority.HIGH,
                status = TaskStatus.IN_PROGRESS,
                reminderEnabled = true,
                repoLink = "github.com/org/kmeans-mall-customer",
                attachmentName = "Mall_Customers.csv",
                subTasks = listOf(
                    SubTask("8", "Exploratory Data Analysis & Preprocessing", isCompleted = true),
                    SubTask("9", "Tuning jumlah klaster (Elbow Method)", isCompleted = true),
                    SubTask("10", "Visualisasi hasil & analisis insight", isCompleted = false, inProgress = true)
                ),
                courseId = 3
            ),
            TaskItem(
                id = "4",
                title = "Simulasi Penjadwalan CPU Round Robin",
                courseCode = "IF2014",
                courseName = "Sistem Operasi",
                semesterLabel = "Semester 5",
                lecturer = "Ir. Agus Santoso, M.T.",
                description = "Buat simulasi perhitungan Average Waiting Time dan Turnaround Time untuk algoritma Round Robin dengan variasi quantum time 2ms dan 4ms.",
                dueDate = today.plusDays(6),
                dueTime = "21:00",
                createdDate = today.minusDays(3),
                category = "Praktikum Lab",
                weightLabel = "Bobot: 15% Nilai",
                priority = TaskPriority.MEDIUM,
                status = TaskStatus.NOT_STARTED,
                reminderEnabled = true,
                subTasks = listOf(
                    SubTask("11", "Implementasi antrean proses", isCompleted = false),
                    SubTask("12", "Generate Gantt Chart & perbandingan metrik", isCompleted = false)
                ),
                courseId = 4
            ),
            TaskItem(
                id = "5",
                title = "Analisis Clustering Kasus E-Commerce",
                courseCode = "IF4032",
                courseName = "Data Mining",
                semesterLabel = "Semester 5",
                lecturer = "Dr. Hendra Wijaya, M.Sc.",
                description = "Segmentasi perilaku transaksi pengguna e-commerce dengan pendekatan RFM (Recency, Frequency, Monetary) dan presentasi slide.",
                dueDate = today.plusDays(9),
                dueTime = "23:59",
                createdDate = today.minusDays(2),
                category = "Tugas Kelompok",
                weightLabel = "Bobot: 20% Nilai",
                priority = TaskPriority.LOW,
                status = TaskStatus.NOT_STARTED,
                reminderEnabled = false,
                courseId = 3
            ),
            TaskItem(
                id = "6",
                title = "Desain ERD Toko Buku Online",
                courseCode = "IF2011",
                courseName = "Basis Data",
                semesterLabel = "Semester 5",
                lecturer = "Prof. Dr. Rina Kusuma, M.Kom.",
                description = "Perancangan Entity Relationship Diagram (ERD) lengkap dengan kardinalitas, primary key, foreign key, dan kamus data sistem toko buku online.",
                dueDate = today.minusDays(3),
                dueTime = "23:59",
                createdDate = today.minusDays(12),
                category = "Tugas Individu",
                weightLabel = "Bobot: 10% Nilai",
                priority = TaskPriority.LOW,
                status = TaskStatus.COMPLETED,
                reminderEnabled = false,
                attachmentName = "ERD_TokoBuku_Final.pdf",
                subTasks = listOf(
                    SubTask("13", "Identifikasi entitas dan relasi", isCompleted = true),
                    SubTask("14", "Validasi relasi many-to-many", isCompleted = true)
                ),
                courseId = 2
            ),
            TaskItem(
                id = "7",
                title = "Ringkasan Arsitektur Neural Network",
                courseCode = "IF3170",
                courseName = "Sistem Cerdas & AI",
                semesterLabel = "Semester 5",
                lecturer = "Dr. Sari Wulandari, M.Kom.",
                description = "Resume perbandingan MLP, CNN, dan Transformer beserta studi kasus klasifikasi citra medis.",
                dueDate = today.minusDays(5),
                dueTime = "18:00",
                createdDate = today.minusDays(14),
                category = "Review Jurnal",
                weightLabel = "Bobot: 10% Nilai",
                priority = TaskPriority.MEDIUM,
                status = TaskStatus.COMPLETED,
                reminderEnabled = false,
                courseId = 5
            ),
            TaskItem(
                id = "8",
                title = "Konfigurasi Routing OSPF Cisco Packet Tracer",
                courseCode = "IF3018",
                courseName = "Jaringan Komputer",
                semesterLabel = "Semester 5",
                lecturer = "Dimas Pratama, S.Kom., M.T.",
                description = "Membangun topologi 4 router multi-area OSPF serta dokumentasi hasil uji ping dan traceroute antar subnet.",
                dueDate = today.minusDays(2),
                dueTime = "20:00",
                createdDate = today.minusDays(10),
                category = "Praktikum Lab",
                weightLabel = "Bobot: 15% Nilai",
                priority = TaskPriority.MEDIUM,
                status = TaskStatus.COMPLETED,
                reminderEnabled = false,
                courseId = 6
            )
        )
    }
}
