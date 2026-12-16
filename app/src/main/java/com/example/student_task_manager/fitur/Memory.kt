package com.example.student_task_manager.fitur

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import com.example.student_task_manager.data.TaskRepository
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
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID

/**
 * ============================================================================
 * FITUR MEMORY & PENYIMPANAN LOKAL
 * ============================================================================
 *
 * File ini mengelola seluruh penyimpanan lokal dan memori aplikasi di Android:
 *
 * 1. In-Memory Cache (RAM):
 *    - Daftar `tasks`, `notifications`, `courses`, `userProfile`, dan `appPreferences`
 *      disimpan di RAM agar seluruh layar bisa membaca data secara instan tanpa jeda jaringan.
 *    - Perubahan tugas di RAM diperbarui lewat `upsertTaskInMemory()`.
 *    - `listeners` (Observer Pattern) memberi tahu semua Activity yang terbuka saat data berubah.
 *
 * 2. Penyimpanan Persisten Lokal (`SharedPreferences`):
 *    - File `"student_task_manager_prefs"` menyimpan JSON tugas, profil, preferensi, mata kuliah,
 *      dan notifikasi supaya tetap bertahan meskipun aplikasi ditutup atau HP di-restart.
 *    - File `"backup_prefs"` menyimpan folder pilihan cadangan Google Drive / perangkat (SAF).
 *    (Catatan: Aplikasi ini memakai RAM + SharedPreferences JSON, tidak memakai Room/SQLite lokal;
 *     database relasional utamanya ada di MySQL pada backend PHP.)
 *
 * 3. Penyimpanan Cadangan JSON (Storage Access Framework / SAF):
 *    - `buildBackupJson()` membentuk satu file `.json` berisi profil, preferensi, mata kuliah,
 *      dan seluruh tugas beserta subtugasnya.
 *    - `writeBackup()` dan `readText()` menulis/membaca langsung ke folder pilihan user (termasuk
 *      Google Drive) tanpa memerlukan izin storage tambahan atau OAuth client ID.
 *
 * (Manajemen memori file cache kamera dan penghematan RAM Bitmap ditangani di `Kamera.kt`.)
 */
object Memory {

    const val BACKUP_APP_NAME = "Student Task Manager"
    const val BACKUP_FORMAT_VERSION = 1
    const val MIME_TYPE_JSON = "application/json"
    const val FILE_PREFIX = "TugasKuliah_Backup_"

    private const val PREF_NAME = "student_task_manager_prefs"
    private const val KEY_TASKS = "tasks_json"
    private const val KEY_PROFILE = "profile_json"
    private const val KEY_PREFS = "app_prefs_json"
    private const val KEY_COURSES = "courses_json"
    private const val KEY_NOTIFICATIONS = "notifications_json"

    private const val BACKUP_PREFS_NAME = "backup_prefs"
    private const val KEY_TREE_URI = "tree_uri"
    private const val KEY_TREE_LABEL = "tree_label"
    private const val KEY_LAST_NAME = "last_name"
    private const val KEY_LAST_AT = "last_at"
    private const val KEY_LAST_SIZE = "last_size"
    private const val MAX_BACKUP_FILES = 5
    private const val MAX_READ_BYTES = 20L * 1024 * 1024

    private val fileNameFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")

    internal var appContext: Context? = null
    internal var prefs: SharedPreferences? = null
    internal var initialized = false

    // ---- Cache State di RAM ----
    internal val tasks = mutableListOf<TaskItem>()
    internal val notifications = mutableListOf<NotificationItem>()
    internal val courses = mutableListOf<CourseOption>().apply { addAll(defaultCourses()) }
    internal var userProfile = UserProfile()
    internal var appPreferences = AppPreferences()
    internal var dailySummaryTime: String = "07:00:00"
    private val listeners = mutableSetOf<() -> Unit>()

    data class BackupFileInfo(
        val name: String,
        val sizeBytes: Long,
        val providerLabel: String
    )

    data class LastBackup(
        val name: String,
        val epochMillis: Long,
        val sizeBytes: Long,
        val providerLabel: String
    )

    val courseOptions: List<CourseOption>
        get() = courses.toList()

    /**
     * Menginisialisasi SharedPreferences, memulihkan Token & data JSON ke RAM,
     * lalu memicu sinkronisasi latar belakang dari server bila pengguna sudah login.
     */
    fun init(context: Context) {
        if (initialized) return
        appContext = context.applicationContext
        prefs = appContext?.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        loadFromPrefs()
        initialized = true
        if (Token.punyaTokenAktif()) {
            TaskRepository.syncFromServer()
        }
    }

    fun addListener(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    fun notifyListeners() {
        listeners.toList().forEach { it.invoke() }
    }

    fun getAllTasks(): List<TaskItem> = tasks.toList()

    fun getTaskById(id: String): TaskItem? = tasks.firstOrNull { it.id == id }

    fun getUserProfile(): UserProfile = userProfile

    fun getAppPreferences(): AppPreferences = appPreferences

    fun getNotifications(): List<NotificationItem> = notifications.toList()

    /** Memperbarui 1 tugas di cache RAM jika sudah ada, atau menambahkannya di urutan paling atas. */
    fun upsertTaskInMemory(task: TaskItem) {
        val index = tasks.indexOfFirst { it.id == task.id }
        if (index != -1) {
            tasks[index] = task
        } else {
            tasks.add(0, task)
        }
    }

    /** Menghapus seluruh data akun di RAM dan SharedPreferences (saat logout / sesi habis). */
    fun bersihkanCacheAkun() {
        tasks.clear()
        notifications.clear()
        courses.clear()
        courses.addAll(defaultCourses())
        userProfile = UserProfile()

        prefs?.edit()
            ?.remove(KEY_TASKS)
            ?.remove(KEY_NOTIFICATIONS)
            ?.remove(KEY_PROFILE)
            ?.remove(KEY_COURSES)
            ?.apply()
    }

    fun defaultCourses(): List<CourseOption> = listOf(
        CourseOption("IF3024", "Pemrograman Android", "Dr. Ir. Budi Raharjo, M.T.", id = 1),
        CourseOption("IF2011", "Basis Data", "Prof. Dr. Rina Kusuma, M.Kom.", id = 2),
        CourseOption("IF4032", "Data Mining", "Dr. Hendra Wijaya, M.Sc.", id = 3),
        CourseOption("IF2014", "Sistem Operasi", "Ir. Agus Santoso, M.T.", id = 4),
        CourseOption("IF3170", "Sistem Cerdas & AI", "Dr. Sari Wulandari, M.Kom.", id = 5),
        CourseOption("IF3018", "Jaringan Komputer", "Dimas Pratama, S.Kom., M.T.", id = 6)
    )

    // =========================================================================
    // BAGIAN PERSISTENSI JSON DI SHARED PREFERENCES
    // =========================================================================

    private fun loadFromPrefs() {
        val sp = prefs
        if (sp == null) {
            tasks.clear()
            tasks.addAll(createSampleTasks())
            return
        }

        Token.pulihkanDariPrefs(sp)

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

    fun saveCourses() {
        prefs?.edit()?.putString(KEY_COURSES, coursesToJson().toString())?.apply()
    }

    fun saveTasks() {
        val arr = JSONArray()
        tasks.forEach { arr.put(taskToJson(it)) }
        prefs?.edit()?.putString(KEY_TASKS, arr.toString())?.apply()
    }

    fun saveProfile() {
        prefs?.edit()?.putString(KEY_PROFILE, profileToJson().toString())?.apply()
    }

    fun savePreferences() {
        prefs?.edit()?.putString(KEY_PREFS, preferencesToJson().toString())?.apply()
    }

    fun saveNotifications() {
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

    /** Membentuk string JSON lengkap untuk fitur Cadangkan Data (Backup Google Drive / Lokal). */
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

    fun taskToJson(task: TaskItem): JSONObject = JSONObject().apply {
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

    fun taskFromJson(obj: JSONObject): TaskItem {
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

    // =========================================================================
    // BAGIAN PENYIMPANAN CADANGAN GOOGLE DRIVE / PERANGKAT (SAF)
    // =========================================================================

    private fun backupPrefs(context: Context) =
        context.applicationContext.getSharedPreferences(BACKUP_PREFS_NAME, Context.MODE_PRIVATE)

    fun getBackupTreeUri(context: Context): Uri? =
        backupPrefs(context).getString(KEY_TREE_URI, null)?.let { runCatching { Uri.parse(it) }.getOrNull() }

    fun getBackupProviderLabel(context: Context): String? =
        backupPrefs(context).getString(KEY_TREE_LABEL, null)

    fun saveBackupTreeUri(context: Context, uri: Uri, label: String) {
        backupPrefs(context).edit()
            .putString(KEY_TREE_URI, uri.toString())
            .putString(KEY_TREE_LABEL, label)
            .apply()
    }

    fun clearBackupTreeUri(context: Context) {
        backupPrefs(context).edit()
            .remove(KEY_TREE_URI)
            .remove(KEY_TREE_LABEL)
            .remove(KEY_LAST_NAME)
            .remove(KEY_LAST_AT)
            .remove(KEY_LAST_SIZE)
            .apply()
    }

    fun lastBackup(context: Context): LastBackup? {
        val sp = backupPrefs(context)
        val name = sp.getString(KEY_LAST_NAME, null) ?: return null
        if (name.isBlank()) return null
        return LastBackup(
            name = name,
            epochMillis = sp.getLong(KEY_LAST_AT, 0L),
            sizeBytes = sp.getLong(KEY_LAST_SIZE, 0L),
            providerLabel = sp.getString(KEY_TREE_LABEL, "Google Drive").orEmpty()
        )
    }

    fun isDriveUri(uri: Uri): Boolean {
        val authority = uri.authority?.lowercase().orEmpty()
        return authority.contains("com.google.android.apps.docs") ||
            (authority.contains("google") && authority.contains("drive"))
    }

    fun providerLabel(context: Context, uri: Uri): String {
        if (isDriveUri(uri)) return "Google Drive"
        return queryDisplayName(context, uri) ?: "Penyimpanan perangkat"
    }

    /** Menulis isi cadangan sebagai file `.json` baru ke folder pilihan user (SAF). */
    fun writeBackup(context: Context, treeUri: Uri, json: String): BackupFileInfo {
        val resolver = context.contentResolver
        val treeDocumentId = DocumentsContract.getTreeDocumentId(treeUri)
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocumentId)

        val bytes = json.toByteArray(Charsets.UTF_8)
        val stamp = LocalDateTime.now().format(fileNameFormatter)
        val name = "$FILE_PREFIX$stamp.json"

        val createdUri = DocumentsContract.createDocument(
            resolver,
            parentUri,
            MIME_TYPE_JSON,
            name
        ) ?: throw IOException("Tidak dapat membuat file cadangan di folder yang dipilih")

        try {
            resolver.openOutputStream(createdUri, "wt")?.use { stream ->
                stream.write(bytes)
                stream.flush()
            } ?: throw IOException("Tidak dapat membuka file cadangan untuk ditulis")
        } catch (error: Throwable) {
            runCatching { DocumentsContract.deleteDocument(resolver, createdUri) }
            throw error
        }

        val writtenSize = runCatching { querySize(context, createdUri) }.getOrNull() ?: bytes.size.toLong()
        if (writtenSize <= 0L) {
            throw IOException("File cadangan kosong setelah ditulis")
        }

        val label = providerLabel(context, treeUri)
        val displayName = queryDisplayName(context, createdUri) ?: name

        backupPrefs(context).edit()
            .putString(KEY_LAST_NAME, displayName)
            .putLong(KEY_LAST_AT, System.currentTimeMillis())
            .putLong(KEY_LAST_SIZE, writtenSize)
            .apply()

        pruneOldBackups(context, treeUri)
        return BackupFileInfo(displayName, writtenSize, label)
    }

    fun readBackupText(context: Context, uri: Uri): String {
        val size = querySize(context, uri)
        if (size != null && size > MAX_READ_BYTES) {
            throw IOException("Ukuran file cadangan terlalu besar (${size / 1024} KB)")
        }
        return context.contentResolver.openInputStream(uri)?.use { stream ->
            val bytes = stream.readBytes()
            if (bytes.size > MAX_READ_BYTES) {
                throw IOException("Ukuran file cadangan terlalu besar")
            }
            String(bytes, Charsets.UTF_8)
        } ?: throw IOException("Tidak dapat membaca file cadangan")
    }

    fun backupDisplayName(context: Context, uri: Uri): String =
        queryDisplayName(context, uri) ?: "file cadangan"

    private fun querySize(context: Context, uri: Uri): Long? = runCatching {
        context.contentResolver.query(uri, arrayOf(Document.COLUMN_SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getLong(0) else null
        }
    }.getOrNull()

    private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    /** Menyisakan maksimal [MAX_BACKUP_FILES] file cadangan terbaru agar folder Drive tidak penuh. */
    private fun pruneOldBackups(context: Context, treeUri: Uri) {
        runCatching {
            val resolver = context.contentResolver
            val treeDocumentId = DocumentsContract.getTreeDocumentId(treeUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocumentId)
            data class Child(val documentId: String, val name: String)
            val children = mutableListOf<Child>()

            resolver.query(
                childrenUri,
                arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val name = cursor.getString(1) ?: continue
                    if (name.startsWith(FILE_PREFIX) && name.endsWith(".json")) {
                        children.add(Child(cursor.getString(0), name))
                    }
                }
            }

            children.sortedByDescending { it.name }
                .drop(MAX_BACKUP_FILES)
                .forEach { child ->
                    runCatching {
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, child.documentId)
                        DocumentsContract.deleteDocument(resolver, docUri)
                    }
                }
        }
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
                description = "Buatlah aplikasi mobile berbasis Android menggunakan Kotlin dan XML/Jetpack Compose. Fitur wajib meliputi autentikasi, penyimpanan lokal, dan navigasi bottom bar.",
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
                    SubTask("3", "Implementasi Penyimpanan & ViewModel", isCompleted = false, inProgress = true),
                    SubTask("4", "Uji coba APK di emulator dan device fisik", isCompleted = false)
                ),
                courseId = 1
            )
        )
    }
}
