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
import com.example.student_task_manager.network.ApiClient
import com.example.student_task_manager.network.ApiConfig
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.Executors

object TaskRepository {

    private const val TAG = "TaskRepository"
    private const val PREF_NAME = "student_task_manager_prefs"
    private const val KEY_TASKS = "tasks_json"
    private const val KEY_PROFILE = "profile_json"
    private const val KEY_PREFS = "app_prefs_json"

    private var prefs: SharedPreferences? = null
    private val tasks = mutableListOf<TaskItem>()
    private var userProfile = UserProfile()
    private var appPreferences = AppPreferences()
    private val listeners = mutableSetOf<() -> Unit>()
    private var initialized = false

    private val apiExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    var isBackendConnected: Boolean = false
        private set

    @Volatile
    var lastSyncMessage: String = "Menghubungkan ke server..."
        private set

    private val defaultCourses: List<CourseOption> = listOf(
        CourseOption("IF3024", "Pemrograman Android", "Dr. Ir. Budi Raharjo, M.T."),
        CourseOption("IF2011", "Basis Data", "Prof. Dr. Rina Kusuma, M.Kom."),
        CourseOption("IF4032", "Data Mining", "Dr. Hendra Wijaya, M.Sc."),
        CourseOption("IF2014", "Sistem Operasi", "Ir. Agus Santoso, M.T."),
        CourseOption("IF3170", "Sistem Cerdas & AI", "Dr. Sari Wulandari, M.Kom."),
        CourseOption("IF3018", "Jaringan Komputer", "Dimas Pratama, S.Kom., M.T.")
    )

    private val dynamicCourses = mutableListOf<CourseOption>().apply {
        addAll(defaultCourses)
    }

    val courseOptions: List<CourseOption>
        get() = dynamicCourses.toList()

    fun init(context: Context) {
        if (initialized) return
        prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        ApiConfig.init(prefs)
        loadFromPrefs()
        initialized = true
        syncFromServer()
    }

    fun getServerBaseUrl(): String = ApiConfig.getBaseUrl()

    fun updateServerBaseUrl(newUrl: String, onComplete: ((Boolean, String) -> Unit)? = null) {
        ApiConfig.setBaseUrl(newUrl, prefs)
        syncFromServer(onComplete)
    }

    fun addListener(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    private fun notifyListeners() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            listeners.toList().forEach { it.invoke() }
        } else {
            mainHandler.post {
                listeners.toList().forEach { it.invoke() }
            }
        }
    }

    fun getAllTasks(): List<TaskItem> = tasks.toList()

    fun getTaskById(id: String): TaskItem? = tasks.firstOrNull { it.id == id }

    fun getUserProfile(): UserProfile = userProfile

    fun getAppPreferences(): AppPreferences = appPreferences

    fun syncFromServer(onComplete: ((Boolean, String) -> Unit)? = null) {
        apiExecutor.execute {
            val response = ApiClient.get("/bootstrap")
            if (response.isSuccessful && response.body != null) {
                val dataObj = response.body.optJSONObject("data")
                if (dataObj != null) {
                    val serverTasks = mutableListOf<TaskItem>()
                    val taskArr = dataObj.optJSONArray("tasks")
                    if (taskArr != null) {
                        for (i in 0 until taskArr.length()) {
                            serverTasks.add(taskFromJson(taskArr.getJSONObject(i)))
                        }
                    }

                    val serverCourses = mutableListOf<CourseOption>()
                    val courseArr = dataObj.optJSONArray("courses")
                    if (courseArr != null) {
                        for (i in 0 until courseArr.length()) {
                            val c = courseArr.getJSONObject(i)
                            serverCourses.add(
                                CourseOption(
                                    code = c.optString("code", ""),
                                    name = c.optString("name", ""),
                                    lecturer = c.optString("lecturer", "")
                                )
                            )
                        }
                    }

                    val serverProfile = dataObj.optJSONObject("profile")?.let { profileFromJson(it) }
                    val serverPrefs = dataObj.optJSONObject("preferences")?.let { preferencesFromJson(it) }

                    mainHandler.post {
                        tasks.clear()
                        tasks.addAll(serverTasks)
                        if (serverCourses.isNotEmpty()) {
                            dynamicCourses.clear()
                            dynamicCourses.addAll(serverCourses)
                        }
                        if (serverProfile != null) {
                            userProfile = serverProfile
                            saveProfile()
                        }
                        if (serverPrefs != null) {
                            appPreferences = serverPrefs
                            savePreferences()
                        }
                        saveTasks()
                        isBackendConnected = true
                        lastSyncMessage = "Tersambung ke MySQL (${ApiConfig.getBaseUrl()})"
                        notifyListeners()
                        onComplete?.invoke(true, "Data berhasil disinkronkan dengan server MySQL")
                    }
                    return@execute
                }
            }

            val errMsg = response.errorMessage ?: "Server tidak terjangkau (mode lokal aktif)"
            Log.w(TAG, "Bootstrap sync failed: $errMsg")
            mainHandler.post {
                isBackendConnected = false
                lastSyncMessage = "Mode offline • Server belum aktif (${ApiConfig.getBaseUrl()})"
                notifyListeners()
                onComplete?.invoke(false, errMsg)
            }
        }
    }

    fun addTask(task: TaskItem) {
        tasks.add(0, task)
        saveTasks()
        notifyListeners()

        val payload = taskToJson(task)
        apiExecutor.execute {
            val res = ApiClient.post("/tasks", payload)
            if (res.isSuccessful) {
                val created = res.body?.optJSONObject("data")?.let { taskFromJson(it) }
                mainHandler.post {
                    isBackendConnected = true
                    if (created != null) {
                        val idx = tasks.indexOfFirst { it.id == task.id }
                        if (idx != -1) {
                            tasks[idx] = created
                            saveTasks()
                            notifyListeners()
                        }
                    }
                }
            } else {
                Log.w(TAG, "POST /tasks failed: ${res.errorMessage}")
                isBackendConnected = false
            }
        }
    }

    fun updateTask(updated: TaskItem) {
        val index = tasks.indexOfFirst { it.id == updated.id }
        if (index != -1) {
            tasks[index] = updated
            saveTasks()
            notifyListeners()

            val payload = taskToJson(updated)
            val encodedId = encodeSegment(updated.id)
            apiExecutor.execute {
                val res = ApiClient.put("/tasks/$encodedId", payload)
                if (res.isSuccessful) {
                    val serverTask = res.body?.optJSONObject("data")?.let { taskFromJson(it) }
                    mainHandler.post {
                        isBackendConnected = true
                        if (serverTask != null) {
                            val idx = tasks.indexOfFirst { it.id == updated.id }
                            if (idx != -1) {
                                tasks[idx] = serverTask
                                saveTasks()
                                notifyListeners()
                            }
                        }
                    }
                } else {
                    Log.w(TAG, "PUT /tasks/$encodedId failed: ${res.errorMessage}")
                    isBackendConnected = false
                }
            }
        }
    }

    fun deleteTask(taskId: String) {
        val removed = tasks.removeAll { it.id == taskId }
        if (removed) {
            saveTasks()
            notifyListeners()

            val encodedId = encodeSegment(taskId)
            apiExecutor.execute {
                val res = ApiClient.delete("/tasks/$encodedId")
                if (res.isSuccessful) {
                    isBackendConnected = true
                } else {
                    Log.w(TAG, "DELETE /tasks/$encodedId failed: ${res.errorMessage}")
                    isBackendConnected = false
                }
            }
        }
    }

    fun toggleTaskCompleted(taskId: String) {
        val index = tasks.indexOfFirst { it.id == taskId }
        if (index != -1) {
            val current = tasks[index]
            val newStatus = if (current.status == TaskStatus.COMPLETED) {
                TaskStatus.IN_PROGRESS
            } else {
                TaskStatus.COMPLETED
            }
            val updatedSubTasks = if (newStatus == TaskStatus.COMPLETED) {
                current.subTasks.map { it.copy(isCompleted = true, inProgress = false) }
            } else {
                current.subTasks
            }
            tasks[index] = current.copy(status = newStatus, subTasks = updatedSubTasks)
            saveTasks()
            notifyListeners()

            val encodedId = encodeSegment(taskId)
            apiExecutor.execute {
                val res = ApiClient.patch("/tasks/$encodedId/toggle")
                if (res.isSuccessful) {
                    val serverTask = res.body?.optJSONObject("data")?.let { taskFromJson(it) }
                    mainHandler.post {
                        isBackendConnected = true
                        if (serverTask != null) {
                            val idx = tasks.indexOfFirst { it.id == taskId }
                            if (idx != -1) {
                                tasks[idx] = serverTask
                                saveTasks()
                                notifyListeners()
                            }
                        }
                    }
                } else {
                    Log.w(TAG, "PATCH /tasks/$encodedId/toggle failed: ${res.errorMessage}")
                    isBackendConnected = false
                }
            }
        }
    }

    fun toggleSubTask(taskId: String, subTaskId: String) {
        val index = tasks.indexOfFirst { it.id == taskId }
        if (index == -1) return
        val task = tasks[index]
        val updatedSubs = task.subTasks.map { sub ->
            if (sub.id == subTaskId) {
                sub.copy(isCompleted = !sub.isCompleted, inProgress = false)
            } else {
                sub
            }
        }
        val allDone = updatedSubs.isNotEmpty() && updatedSubs.all { it.isCompleted }
        val anyDone = updatedSubs.any { it.isCompleted }
        val newStatus = when {
            allDone -> TaskStatus.COMPLETED
            anyDone -> TaskStatus.IN_PROGRESS
            else -> TaskStatus.NOT_STARTED
        }
        tasks[index] = task.copy(subTasks = updatedSubs, status = newStatus)
        saveTasks()
        notifyListeners()

        val encodedTaskId = encodeSegment(taskId)
        val encodedSubId = encodeSegment(subTaskId)
        apiExecutor.execute {
            val res = ApiClient.patch("/tasks/$encodedTaskId/subtasks/$encodedSubId/toggle")
            if (res.isSuccessful) {
                val serverTask = res.body?.optJSONObject("data")?.let { taskFromJson(it) }
                mainHandler.post {
                    isBackendConnected = true
                    if (serverTask != null) {
                        val idx = tasks.indexOfFirst { it.id == taskId }
                        if (idx != -1) {
                            tasks[idx] = serverTask
                            saveTasks()
                            notifyListeners()
                        }
                    }
                }
            } else {
                Log.w(TAG, "PATCH subtask toggle failed: ${res.errorMessage}")
                isBackendConnected = false
            }
        }
    }

    fun addSubTask(taskId: String, title: String) {
        val index = tasks.indexOfFirst { it.id == taskId }
        if (index == -1) return
        val task = tasks[index]
        val newSub = SubTask(id = UUID.randomUUID().toString(), title = title)
        val updatedSubs = task.subTasks + newSub
        val newStatus = if (task.status == TaskStatus.COMPLETED) TaskStatus.IN_PROGRESS else task.status
        tasks[index] = task.copy(subTasks = updatedSubs, status = newStatus)
        saveTasks()
        notifyListeners()

        val encodedTaskId = encodeSegment(taskId)
        val payload = JSONObject().apply {
            put("id", newSub.id)
            put("title", newSub.title)
        }
        apiExecutor.execute {
            val res = ApiClient.post("/tasks/$encodedTaskId/subtasks", payload)
            if (res.isSuccessful) {
                val serverTask = res.body?.optJSONObject("data")?.let { taskFromJson(it) }
                mainHandler.post {
                    isBackendConnected = true
                    if (serverTask != null) {
                        val idx = tasks.indexOfFirst { it.id == taskId }
                        if (idx != -1) {
                            tasks[idx] = serverTask
                            saveTasks()
                            notifyListeners()
                        }
                    }
                }
            } else {
                Log.w(TAG, "POST subtask failed: ${res.errorMessage}")
                isBackendConnected = false
            }
        }
    }

    fun clearCompletedTasks(): Int {
        val completedCount = tasks.count { it.status == TaskStatus.COMPLETED }
        if (completedCount > 0) {
            tasks.removeAll { it.status == TaskStatus.COMPLETED }
            saveTasks()
            notifyListeners()

            apiExecutor.execute {
                val res = ApiClient.delete("/tasks/completed")
                if (res.isSuccessful) {
                    isBackendConnected = true
                } else {
                    Log.w(TAG, "DELETE /tasks/completed failed: ${res.errorMessage}")
                    isBackendConnected = false
                }
            }
        }
        return completedCount
    }

    fun updateUserProfile(profile: UserProfile) {
        userProfile = profile
        saveProfile()
        notifyListeners()

        val payload = profileToJson(profile)
        apiExecutor.execute {
            val res = ApiClient.put("/profile", payload)
            if (res.isSuccessful) {
                isBackendConnected = true
            } else {
                Log.w(TAG, "PUT /profile failed: ${res.errorMessage}")
                isBackendConnected = false
            }
        }
    }

    fun updatePreferences(newPrefs: AppPreferences) {
        appPreferences = newPrefs
        savePreferences()
        notifyListeners()

        val payload = preferencesToJson(newPrefs)
        apiExecutor.execute {
            val res = ApiClient.put("/preferences", payload)
            if (res.isSuccessful) {
                isBackendConnected = true
            } else {
                Log.w(TAG, "PUT /preferences failed: ${res.errorMessage}")
                isBackendConnected = false
            }
        }
    }

    private fun encodeSegment(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8.name())

    private fun loadFromPrefs() {
        val sp = prefs
        if (sp == null) {
            tasks.clear()
            tasks.addAll(createSampleTasks())
            return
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
                userProfile = profileFromJson(JSONObject(profileJson))
            }
        }

        val prefsJson = sp.getString(KEY_PREFS, null)
        if (!prefsJson.isNullOrBlank()) {
            runCatching {
                appPreferences = preferencesFromJson(JSONObject(prefsJson))
            }
        }
    }

    private fun saveTasks() {
        val arr = JSONArray()
        tasks.forEach { arr.put(taskToJson(it)) }
        prefs?.edit()?.putString(KEY_TASKS, arr.toString())?.apply()
    }

    private fun saveProfile() {
        prefs?.edit()?.putString(KEY_PROFILE, profileToJson(userProfile).toString())?.apply()
    }

    private fun savePreferences() {
        prefs?.edit()?.putString(KEY_PREFS, preferencesToJson(appPreferences).toString())?.apply()
    }

    private fun profileToJson(profile: UserProfile): JSONObject = JSONObject().apply {
        put("name", profile.name)
        put("major", profile.major)
        put("university", profile.university)
        put("nim", profile.nim)
        put("semester", profile.semester)
        put("isActive", profile.isActive)
    }

    private fun profileFromJson(obj: JSONObject): UserProfile = UserProfile(
        name = obj.optString("name", userProfile.name),
        major = obj.optString("major", userProfile.major),
        university = obj.optString("university", userProfile.university),
        nim = obj.optString("nim", userProfile.nim),
        semester = obj.optString("semester", userProfile.semester),
        isActive = obj.optBoolean("isActive", true)
    )

    private fun preferencesToJson(p: AppPreferences): JSONObject = JSONObject().apply {
        put("deadlineReminder", p.deadlineReminder)
        put("dailySummary", p.dailySummary)
        put("reminderInterval", p.reminderInterval)
        put("themeMode", p.themeMode.prefValue)
        put("googleCalendarSynced", p.googleCalendarSynced)
    }

    private fun preferencesFromJson(obj: JSONObject): AppPreferences = AppPreferences(
        deadlineReminder = obj.optBoolean("deadlineReminder", true),
        dailySummary = obj.optBoolean("dailySummary", true),
        reminderInterval = obj.optString("reminderInterval", "1 Hari Sebelumnya"),
        themeMode = AppThemeMode.fromPref(obj.optInt("themeMode", AppThemeMode.LIGHT.prefValue)),
        googleCalendarSynced = obj.optBoolean("googleCalendarSynced", true)
    )

    private fun taskToJson(task: TaskItem): JSONObject = JSONObject().apply {
        put("id", task.id)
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
            dueDate = runCatching { LocalDate.parse(obj.getString("dueDate").take(10)) }.getOrDefault(LocalDate.now()),
            dueTime = obj.optString("dueTime", "23:59"),
            createdDate = runCatching { LocalDate.parse(obj.getString("createdDate").take(10)) }.getOrDefault(LocalDate.now().minusDays(5)),
            category = obj.optString("category", "Praktikum & Proyek"),
            weightLabel = obj.optString("weightLabel", "Bobot: 20% Nilai"),
            priority = runCatching { TaskPriority.valueOf(obj.getString("priority")) }.getOrDefault(TaskPriority.MEDIUM),
            status = runCatching { TaskStatus.valueOf(obj.getString("status")) }.getOrDefault(TaskStatus.NOT_STARTED),
            reminderEnabled = obj.optBoolean("reminderEnabled", true),
            repoLink = obj.optString("repoLink", ""),
            attachmentName = obj.optString("attachmentName", ""),
            subTasks = subs
        )
    }

    private fun createSampleTasks(): List<TaskItem> {
        val today = LocalDate.now()
        return listOf(
            TaskItem(
                id = "task-1",
                title = "Proyek Akhir Aplikasi Mobile",
                courseCode = "IF3024",
                courseName = "Pemrograman Android",
                semesterLabel = "Semester 5",
                lecturer = "Dr. Ir. Budi Raharjo, M.T.",
                description = "Buatlah aplikasi mobile berbasis Android menggunakan Kotlin dan XML/Jetpack Compose. Fitur wajib meliputi autentikasi, integrasi database MySQL melalui REST API, dan navigasi bottom bar. Kumpulkan source code via GitHub repo dan sertakan video demo berdurasi maksimal 5 menit.",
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
                    SubTask("sub-1", "Desain mockup UI Figma", isCompleted = true),
                    SubTask("sub-2", "Setup repository GitHub dan project base", isCompleted = true),
                    SubTask("sub-3", "Implementasi Backend API & Database MySQL", isCompleted = false, inProgress = true),
                    SubTask("sub-4", "Uji coba APK di emulator dan device fisik", isCompleted = false)
                )
            ),
            TaskItem(
                id = "task-2",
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
                    SubTask("sub-2-1", "Identifikasi atribut unnormalized", isCompleted = false),
                    SubTask("sub-2-2", "Transformasi 1NF, 2NF, dan 3NF", isCompleted = false),
                    SubTask("sub-2-3", "Susun laporan PDF & ekspor SQL", isCompleted = false)
                )
            ),
            TaskItem(
                id = "task-3",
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
                    SubTask("sub-3-1", "Exploratory Data Analysis & Preprocessing", isCompleted = true),
                    SubTask("sub-3-2", "Tuning jumlah klaster (Elbow Method)", isCompleted = true),
                    SubTask("sub-3-3", "Visualisasi hasil & analisis insight", isCompleted = false, inProgress = true)
                )
            ),
            TaskItem(
                id = "task-4",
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
                    SubTask("sub-4-1", "Implementasi antrean proses", isCompleted = false),
                    SubTask("sub-4-2", "Generate Gantt Chart & perbandingan metrik", isCompleted = false)
                )
            ),
            TaskItem(
                id = "task-5",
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
                reminderEnabled = false
            ),
            TaskItem(
                id = "task-6",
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
                    SubTask("sub-6-1", "Identifikasi entitas dan relasi", isCompleted = true),
                    SubTask("sub-6-2", "Validasi relasi many-to-many", isCompleted = true)
                )
            ),
            TaskItem(
                id = "task-7",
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
                reminderEnabled = false
            ),
            TaskItem(
                id = "task-8",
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
                reminderEnabled = false
            )
        )
    }
}
