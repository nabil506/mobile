package com.example.student_task_manager

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.student_task_manager.data.TaskRepository
import com.example.student_task_manager.model.TaskItem
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Uji integrasi cadangan Google Drive: format JSON, pemulihan ke server
 * (perbarui tugas yang ada dan buat tugas yang hilang), serta subtugas.
 *
 * Backend harus berjalan di 10.0.2.2:8080 dan akun admin/admin123 tersedia.
 */
@RunWith(AndroidJUnit4::class)
class BackupRestoreInstrumentedTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Before
    fun loginAndSync() {
        TaskRepository.init(context)
        await("login") { TaskRepository.login("admin", "admin123", it) }
        await("sync") { TaskRepository.syncFromServer(it) }
        cleanStaleTestTasks()
    }

    @Test
    fun backupJsonContainsDataAndRestoreRecreatesTask() {
        val title = "Backup Uji ${System.currentTimeMillis()}"

        val created = await("buat tugas") {
            TaskRepository.addTask(
                TaskItem(
                    title = title,
                    courseCode = "IF3024",
                    courseName = "Pemrograman Android",
                    description = "Dibuat oleh uji cadangan",
                    dueDate = LocalDate.now().plusDays(3)
                ),
                it
            )
        }.getOrThrow()

        assertTrue(created.id.toIntOrNull() != null)

        val withSubTask = await("tambah subtugas") {
            TaskRepository.addSubTask(created.id, "Langkah A", it)
        }.getOrThrow()
        assertEquals(1, withSubTask.subTasks.size)

        val json = TaskRepository.buildBackupJson()
        val root = JSONObject(json)
        assertEquals(TaskRepository.BACKUP_APP_NAME, root.getString("app"))
        assertEquals(TaskRepository.BACKUP_FORMAT_VERSION, root.getInt("format_version"))
        assertTrue(root.has("profile"))
        assertTrue(root.has("preferences"))
        assertTrue(root.has("courses"))
        assertTrue(root.getJSONArray("tasks").length() >= 1)
        assertTrue(json.contains(title))

        // 1) Tugas yang sudah ada harus diperbarui, bukan diduplikasi.
        val updatedTitle = "$title (diubah)"
        await("ubah judul") {
            TaskRepository.updateTask(created.copy(title = updatedTitle), it)
        }.getOrThrow()
        assertEquals(updatedTitle, TaskRepository.getTaskById(created.id)?.title)

        val updateSummary = await("pulihkan (update)") {
            TaskRepository.restoreBackup(json, it)
        }.getOrThrow()
        assertTrue(updateSummary.tasksUpdated >= 1)
        assertEquals(title, TaskRepository.getTaskById(created.id)?.title)

        // 2) Tugas yang hilang harus dibuat ulang beserta subtugasnya.
        await("hapus tugas") { TaskRepository.deleteTask(created.id, it) }.getOrThrow()
        assertNull(TaskRepository.getTaskById(created.id))

        val createSummary = await("pulihkan (buat ulang)") {
            TaskRepository.restoreBackup(json, it)
        }.getOrThrow()
        assertTrue(createSummary.tasksCreated >= 1)
        assertTrue(createSummary.subTasksRestored >= 1)

        val restored = TaskRepository.getAllTasks().firstOrNull {
            it.title == title && it.id != created.id
        }
        assertNotNull("Tugas hasil pemulihan tidak ditemukan", restored)
        assertNotEquals(created.id, restored!!.id)
        assertEquals(1, restored.subTasks.size)

        await("hapus hasil pemulihan") { TaskRepository.deleteTask(restored.id, it) }.getOrThrow()
        assertNull(TaskRepository.getTaskById(restored.id))
    }

    private fun cleanStaleTestTasks() {
        TaskRepository.getAllTasks()
            .filter { it.title.startsWith("Backup Uji ") }
            .forEach { task ->
                runCatching {
                    await("hapus sisa uji") { TaskRepository.deleteTask(task.id, it) }
                }
            }
    }

    private fun <T> await(
        label: String,
        timeoutSeconds: Long = 45,
        action: ((Result<T>) -> Unit) -> Unit
    ): Result<T> {
        val latch = CountDownLatch(1)
        var result: Result<T>? = null
        action { value ->
            result = value
            latch.countDown()
        }
        assertTrue("Timeout menunggu: $label", latch.await(timeoutSeconds, TimeUnit.SECONDS))
        return result ?: error("Tidak ada hasil untuk: $label")
    }
}
