package com.example.student_task_manager.data

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.util.Log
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
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.Executors

object TaskRepository {

    private const val TAG = "TaskRepository"
    private const val PREF_NAME = "student_task_manager_prefs"
    private const val KEY_TASKS = "tasks_json"
    private const val KEY_PROFILE = "profile_json"
    private const val KEY_PREFS = "app_prefs_json"

    private val ioExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    private var prefs: SharedPreferences? = null
    private val tasks = mutableListOf<TaskItem>()
    private var userProfile = UserProfile()
    private var appPreferences = AppPreferences()
    private val listeners = mutableSetOf<() -> Unit>()
    private var initialized = false

    private val defaultCourses: List<CourseOption> = listOf(
        CourseOption("IF3024", "Pemrograman Android", "Dr. Ir. Budi Raharjo, M.T.", id = 1),
        CourseOption("IF2011", "Basis Data", "Dr. Siti Aminah, M.Kom.", id = 2),
        CourseOption("IF4032", "Data Mining", "Prof. Hendra Wijaya, Ph.D.", id = 3),
        CourseOption("IF2014", "Sistem Operasi", "Ahmad Fauzi, M.T.", id = 4),
        CourseOption("IF3110", "Sistem Cerdas & AI", "Dr. Rina Kusuma, M.Sc.", id = 5)
    )

    var courseOptions: List<CourseOption> = defaultCourses
        private set

    fun init(context: Context) {
        if (initialized) return
        prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        loadFromPrefs()
        initialized = true
        refreshFromServer()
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

    fun refreshFromServer(onDone: ((Boolean, String?) -> Unit)? = null) {
        ioExecutor.execute {
            try {
                val payload = TaskApiClient.fetchBootstrap()
                mainHandler.post {
                    if (payload.courses.isNotEmpty()) {
                        courseOptions = payload.courses
                    }
                    payload.profile?.let {
                        userProfile = it
                        saveProfile()
                    }
                    payload.preferences?.let {
                        appPreferences = it
                        savePreferences()
                    }

                    val existingById = tasks.associateBy { it.id }
                    val merged = payload.tasks.map { incoming ->
                        val prev = existingById[incoming.id]
                        if (prev != null && incoming.subTasks.isEmpty() && prev.subTasks.isNotEmpty()) {
                            incoming.copy(
                                subTasks = prev.subTasks,
                                repoLink = incoming.repoLink.ifBlank { prev.repoLink },
                                attachmentName = incoming.attachmentName.ifBlank { prev.attachmentName }
                            )
                        } else {
                            incoming
                        }
                    }

                    tasks.clear()
                    tasks.addAll(merged)
                    saveTasks()
                    notifyListeners()
                    onDone?.invoke(true, null)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Gagal memuat data dari server: ${e.message}", e)
                mainHandler.post {
                    onDone?.invoke(false, friendlyError(e))
                }
            }
        }
    }

    fun refreshTaskDetail(taskId: String, onDone: ((Boolean, String?) -> Unit)? = null) {
        if (taskId.toIntOrNull() == null) {
            onDone?.invoke(false, "ID tugas bukan ID server")
            return
        }
        ioExecutor.execute {
            try {
                val detailed = TaskApiClient.fetchTaskDetail(taskId)
                mainHandler.post {
                    upsertTaskLocal(detailed)
                    onDone?.invoke(true, null)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Gagal memuat detail tugas $taskId: ${e.message}", e)
                mainHandler.post {
                    onDone?.invoke(false, friendlyError(e))
                }
            }
        }
    }

    fun addTask(task: TaskItem, onResult: ((Boolean, String?) -> Unit)? = null) {
        val courseId = resolveCourseId(task)
        val defaultReminder = TaskApiClient.intervalLabelToMinutes(appPreferences.reminderInterval)
        ioExecutor.execute {
            try {
                val created = TaskApiClient.createTask(task, courseId, defaultReminder)
                mainHandler.post {
                    tasks.removeAll { it.id == created.id }
                    tasks.add(0, created)
                    saveTasks()
                    notifyListeners()
                    onResult?.invoke(true, null)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Gagal menambah tugas ke server: ${e.message}", e)
                mainHandler.post {
                    onResult?.invoke(false, friendlyError(e))
                }
            }
        }
    }

    fun updateTask(updated: TaskItem, onResult: ((Boolean, String?) -> Unit)? = null) {
        val courseId = resolveCourseId(updated)
        val defaultReminder = TaskApiClient.intervalLabelToMinutes(appPreferences.reminderInterval)
        ioExecutor.execute {
            try {
                val saved = TaskApiClient.updateTask(updated, courseId, defaultReminder)
                mainHandler.post {
                    upsertTaskLocal(saved)
                    onResult?.invoke(true, null)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Gagal memperbarui tugas ${updated.id}: ${e.message}", e)
                mainHandler.post {
                    onResult?.invoke(false, friendlyError(e))
                }
            }
        }
    }

    fun deleteTask(taskId: String, onResult: ((Boolean, String?) -> Unit)? = null) {
        ioExecutor.execute {
            try {
                TaskApiClient.deleteTask(taskId)
                mainHandler.post {
                    tasks.removeAll { it.id == taskId }
                    saveTasks()
                    notifyListeners()
                    onResult?.invoke(true, null)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Gagal menghapus tugas $taskId: ${e.message}", e)
                mainHandler.post {
                    onResult?.invoke(false, friendlyError(e))
                }
            }
        }
    }

    fun toggleTaskCompleted(taskId: String, onResult: ((Boolean, String?) -> Unit)? = null) {
        ioExecutor.execute {
            try {
                val updated = TaskApiClient.toggleTaskCompleted(taskId)
                mainHandler.post {
                    upsertTaskLocal(updated)
                    onResult?.invoke(true, null)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Gagal mengubah status tugas $taskId: ${e.message}", e)
                mainHandler.post {
                    onResult?.invoke(false, friendlyError(e))
                }
            }
        }
    }

    fun toggleSubTask(taskId: String, subTaskId: String, onResult: ((Boolean, String?) -> Unit)? = null) {
        ioExecutor.execute {
            try {
                val updated = TaskApiClient.toggleSubTask(taskId, subTaskId)
                mainHandler.post {
                    upsertTaskLocal(updated)
                    onResult?.invoke(true, null)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Gagal mengubah status subtugas $subTaskId: ${e.message}", e)
                mainHandler.post {
                    onResult?.invoke(false, friendlyError(e))
                }
            }
        }
    }

    fun addSubTask(taskId: String, title: String, onResult: ((Boolean, String?) -> Unit)? = null) {
        ioExecutor.execute {
            try {
                val updated = TaskApiClient.addSubTask(taskId, title)
                mainHandler.post {
                    upsertTaskLocal(updated)
                    onResult?.invoke(true, null)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Gagal menambah subtugas pada tugas $taskId: ${e.message}", e)
                mainHandler.post {
                    onResult?.invoke(false, friendlyError(e))
                }
            }
        }
    }

    fun deleteSubTask(taskId: String, subTaskId: String, onResult: ((Boolean, String?) -> Unit)? = null) {
        ioExecutor.execute {
            try {
                val updated = TaskApiClient.deleteSubTask(taskId, subTaskId)
                mainHandler.post {
                    if (updated != null) {
                        upsertTaskLocal(updated)
                    } else {
                        refreshTaskDetail(taskId)
                    }
                    onResult?.invoke(true, null)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Gagal menghapus subtugas $subTaskId: ${e.message}", e)
                mainHandler.post {
                    onResult?.invoke(false, friendlyError(e))
                }
            }
        }
    }

    fun clearCompletedTasks(onResult: ((Boolean, Int, String?) -> Unit)? = null) {
        ioExecutor.execute {
            try {
                val removedCount = TaskApiClient.clearCompletedTasks()
                mainHandler.post {
                    tasks.removeAll { it.status == TaskStatus.COMPLETED }
                    saveTasks()
                    notifyListeners()
                    onResult?.invoke(true, removedCount, null)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Gagal menghapus tugas selesai: ${e.message}", e)
                mainHandler.post {
                    onResult?.invoke(false, 0, friendlyError(e))
                }
            }
        }
    }

    fun updateUserProfile(profile: UserProfile, onResult: ((Boolean, String?) -> Unit)? = null) {
        ioExecutor.execute {
            try {
                val saved = TaskApiClient.updateProfile(profile)
                mainHandler.post {
                    userProfile = saved
                    saveProfile()
                    notifyListeners()
                    onResult?.invoke(true, null)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Gagal memperbarui profil: ${e.message}", e)
                mainHandler.post {
                    onResult?.invoke(false, friendlyError(e))
                }
            }
        }
    }

    fun updatePreferences(newPrefs: AppPreferences, onResult: ((Boolean, String?) -> Unit)? = null) {
        appPreferences = newPrefs
        savePreferences()
        notifyListeners()

        ioExecutor.execute {
            try {
                val saved = TaskApiClient.updatePreferences(newPrefs)
                mainHandler.post {
                    appPreferences = saved
                    savePreferences()
                    notifyListeners()
                    onResult?.invoke(true, null)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Gagal memperbarui pengaturan: ${e.message}", e)
                mainHandler.post {
                    onResult?.invoke(false, friendlyError(e))
                }
            }
        }
    }

    private fun upsertTaskLocal(task: TaskItem) {
        val index = tasks.indexOfFirst { it.id == task.id }
        if (index != -1) {
            tasks[index] = task
        } else {
            tasks.add(0, task)
        }
        saveTasks()
        notifyListeners()
    }

    private fun resolveCourseId(task: TaskItem): Int {
        val matched = courseOptions.firstOrNull {
            it.code.equals(task.courseCode, ignoreCase = true) ||
                it.name.equals(task.courseName, ignoreCase = true)
        }
        if (matched != null && matched.id > 0) return matched.id
        if (task.courseId > 0) return task.courseId
        return courseOptions.firstOrNull()?.id ?: 1
    }

    private fun friendlyError(e: Exception): String {
        return when (e) {
            is ApiException -> e.message ?: "Permintaan ke server gagal"
            else -> "Tidak dapat terhubung ke server (${TaskApiClient.BASE_URL}). Pastikan server PHP menyala."
        }
    }

    private fun loadFromPrefs() {
        val sp = prefs ?: return

        val tasksJson = sp.getString(KEY_TASKS, null)
        if (!tasksJson.isNullOrBlank()) {
            runCatching {
                val arr = JSONArray(tasksJson)
                tasks.clear()
                for (i in 0 until arr.length()) {
                    tasks.add(taskFromJson(arr.getJSONObject(i)))
                }
            }.onFailure {
                tasks.clear()
            }
        }

        val profileJson = sp.getString(KEY_PROFILE, null)
        if (!profileJson.isNullOrBlank()) {
            runCatching {
                val obj = JSONObject(profileJson)
                userProfile = UserProfile(
                    name = obj.optString("name", userProfile.name),
                    major = obj.optString("major", userProfile.major),
                    university = obj.optString("university", userProfile.university),
                    nim = obj.optString("nim", userProfile.nim),
                    semester = obj.optString("semester", userProfile.semester),
                    isActive = obj.optBoolean("isActive", true),
                    email = obj.optString("email", userProfile.email)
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
    }

    private fun saveTasks() {
        val arr = JSONArray()
        tasks.forEach { arr.put(taskToJson(it)) }
        prefs?.edit()?.putString(KEY_TASKS, arr.toString())?.apply()
    }

    private fun saveProfile() {
        val obj = JSONObject().apply {
            put("name", userProfile.name)
            put("major", userProfile.major)
            put("university", userProfile.university)
            put("nim", userProfile.nim)
            put("semester", userProfile.semester)
            put("isActive", userProfile.isActive)
            put("email", userProfile.email)
        }
        prefs?.edit()?.putString(KEY_PROFILE, obj.toString())?.apply()
    }

    private fun savePreferences() {
        val obj = JSONObject().apply {
            put("deadlineReminder", appPreferences.deadlineReminder)
            put("dailySummary", appPreferences.dailySummary)
            put("reminderInterval", appPreferences.reminderInterval)
            put("themeMode", appPreferences.themeMode.prefValue)
            put("googleCalendarSynced", appPreferences.googleCalendarSynced)
        }
        prefs?.edit()?.putString(KEY_PREFS, obj.toString())?.apply()
    }

    private fun taskToJson(task: TaskItem): JSONObject = JSONObject().apply {
        put("id", task.id)
        put("courseId", task.courseId)
        put("categoryId", task.categoryId)
        put("weightPercent", task.weightPercent)
        put("reminderOffsetMinutes", task.reminderOffsetMinutes)
        put("googleCalendarEventId", task.googleCalendarEventId)
        put("title", task.title)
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
            subTasks = subs,
            courseId = obj.optInt("courseId", 1),
            categoryId = obj.optInt("categoryId", 1),
            weightPercent = obj.optDouble("weightPercent", 20.0),
            reminderOffsetMinutes = obj.optInt("reminderOffsetMinutes", 1440),
            googleCalendarEventId = obj.optString("googleCalendarEventId", "")
        )
    }
}
