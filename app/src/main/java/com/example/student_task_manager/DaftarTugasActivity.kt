package com.example.student_task_manager

import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.student_task_manager.adapter.TaskListAdapter
import com.example.student_task_manager.data.TaskRepository
import com.example.student_task_manager.databinding.ActivityDaftarTugasBinding
import com.example.student_task_manager.model.TaskItem
import com.example.student_task_manager.model.TaskPriority
import com.example.student_task_manager.model.TaskStatus
import com.example.student_task_manager.util.NavigationHelper
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class DaftarTugasActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDaftarTugasBinding
    private lateinit var adapter: TaskListAdapter

    private var selectedStatus: TaskStatus? = null
    private var selectedPriority: TaskPriority? = null
    private var sortMode: SortMode = SortMode.DEADLINE_ASC
    private var searchQuery: String = ""

    private enum class SortMode(val label: String) {
        DEADLINE_ASC("Deadline Terdekat"),
        DEADLINE_DESC("Deadline Terjauh"),
        TITLE_ASC("Nama A-Z")
    }

    private val repoListener: () -> Unit = {
        renderTasks()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        TaskRepository.init(applicationContext)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityDaftarTugasBinding.inflate(layoutInflater)
        setContentView(binding.root)

        NavigationHelper.applySystemBarInsets(binding.rootDaftarTugas)
        NavigationHelper.setupBottomNavigation(this, R.id.nav_tugas)

        intent.getStringExtra(EXTRA_STATUS_FILTER)?.let { name ->
            selectedStatus = runCatching { TaskStatus.valueOf(name) }.getOrNull()
        }

        val content = binding.contentDaftarTugas
        adapter = TaskListAdapter(
            onTaskClick = { task -> NavigationHelper.openDetailTugas(this, task.id) },
            onToggleComplete = { task ->
                TaskRepository.toggleTaskCompleted(task.id) { result ->
                    result.onFailure { err ->
                        Toast.makeText(
                            this,
                            err.message ?: "Gagal memperbarui status tugas",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        )
        content.recyclerTasks.layoutManager = LinearLayoutManager(this)
        content.recyclerTasks.adapter = adapter

        content.btnNotifications.setOnClickListener {
            NavigationHelper.showNotificationsDialog(this)
        }
        content.imgAvatar.setOnClickListener {
            NavigationHelper.openPengaturan(this)
        }

        content.etSearchTasks.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString().orEmpty().trim()
                renderTasks()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })

        content.chipAll.setOnClickListener {
            selectedStatus = null
            renderTasks()
        }
        content.chipNotStarted.setOnClickListener {
            selectedStatus = TaskStatus.NOT_STARTED
            renderTasks()
        }
        content.chipInProgress.setOnClickListener {
            selectedStatus = TaskStatus.IN_PROGRESS
            renderTasks()
        }
        content.chipCompleted.setOnClickListener {
            selectedStatus = TaskStatus.COMPLETED
            renderTasks()
        }

        content.btnSortMode.setOnClickListener {
            val options = SortMode.entries.map { it.label }.toTypedArray()
            MaterialAlertDialogBuilder(this)
                .setTitle("Urutkan Tugas")
                .setItems(options) { _, which ->
                    sortMode = SortMode.entries[which]
                    content.tvSortLabel.text = sortMode.label
                    renderTasks()
                }
                .show()
        }

        content.btnPriorityFilter.setOnClickListener {
            val options = arrayOf("Semua Prioritas", "Prioritas Tinggi", "Prioritas Sedang", "Prioritas Rendah")
            MaterialAlertDialogBuilder(this)
                .setTitle("Filter Prioritas")
                .setItems(options) { _, which ->
                    selectedPriority = when (which) {
                        1 -> TaskPriority.HIGH
                        2 -> TaskPriority.MEDIUM
                        3 -> TaskPriority.LOW
                        else -> null
                    }
                    updatePriorityFilterUi()
                    renderTasks()
                }
                .show()
        }

        TaskRepository.addListener(repoListener)
        updatePriorityFilterUi()
        renderTasks()
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val filterName = intent.getStringExtra(EXTRA_STATUS_FILTER)
        selectedStatus = filterName?.let { runCatching { TaskStatus.valueOf(it) }.getOrNull() }
        renderTasks()
    }

    override fun onResume() {
        super.onResume()
        findViewById<BottomNavigationView>(R.id.bottomNavigation).selectedItemId = R.id.nav_tugas
        renderTasks()
        TaskRepository.syncFromServer()
    }

    override fun onDestroy() {
        super.onDestroy()
        TaskRepository.removeListener(repoListener)
    }

    private fun updatePriorityFilterUi() {
        val content = binding.contentDaftarTugas
        if (selectedPriority == null) {
            content.btnPriorityFilter.setBackgroundResource(R.drawable.bg_pill_neutral)
            content.tvPriorityFilterLabel.text = "Prioritas"
            content.tvPriorityFilterLabel.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
            content.imgPriorityFilterIcon.setColorFilter(ContextCompat.getColor(this, R.color.text_secondary))
        } else {
            content.btnPriorityFilter.setBackgroundResource(R.drawable.bg_pill_red)
            content.tvPriorityFilterLabel.text = selectedPriority!!.label
            content.tvPriorityFilterLabel.setTextColor(ContextCompat.getColor(this, R.color.danger_red))
            content.imgPriorityFilterIcon.setColorFilter(ContextCompat.getColor(this, R.color.danger_red))
        }
    }

    private fun renderTasks() {
        val content = binding.contentDaftarTugas
        val all = TaskRepository.getAllTasks()
        val total = all.size
        val notStartedCount = all.count { it.status == TaskStatus.NOT_STARTED }
        val inProgressCount = all.count { it.status == TaskStatus.IN_PROGRESS }
        val completedCount = all.count { it.status == TaskStatus.COMPLETED }
        val percent = if (total == 0) 0 else ((completedCount * 100f) / total).toInt()

        content.tvSemesterProgressCount.text = "$completedCount dari $total Selesai"
        content.circularProgressSemester.progress = percent
        content.tvSemesterPercent.text = "$percent%"

        content.chipAll.text = "Semua ($total)"
        content.chipNotStarted.text = "Belum Dikerjakan ($notStartedCount)"
        content.chipInProgress.text = "Dalam Proses ($inProgressCount)"
        content.chipCompleted.text = "Selesai ($completedCount)"

        styleChip(content.chipAll, selectedStatus == null)
        styleChip(content.chipNotStarted, selectedStatus == TaskStatus.NOT_STARTED)
        styleChip(content.chipInProgress, selectedStatus == TaskStatus.IN_PROGRESS)
        styleChip(content.chipCompleted, selectedStatus == TaskStatus.COMPLETED)

        var filtered = all
        if (selectedStatus != null) {
            filtered = filtered.filter { it.status == selectedStatus }
        }
        if (selectedPriority != null) {
            filtered = filtered.filter { it.priority == selectedPriority }
        }
        if (searchQuery.isNotEmpty()) {
            filtered = filtered.filter {
                it.title.contains(searchQuery, ignoreCase = true) ||
                    it.courseName.contains(searchQuery, ignoreCase = true) ||
                    it.courseCode.contains(searchQuery, ignoreCase = true)
            }
        }

        filtered = when (sortMode) {
            SortMode.DEADLINE_ASC -> filtered.sortedWith(
                compareBy<TaskItem> { it.status == TaskStatus.COMPLETED }.thenBy { it.dueDate }
            )
            SortMode.DEADLINE_DESC -> filtered.sortedByDescending { it.dueDate }
            SortMode.TITLE_ASC -> filtered.sortedBy { it.title.lowercase() }
        }

        adapter.submitList(filtered)
        content.recyclerTasks.visibility = if (filtered.isEmpty()) View.GONE else View.VISIBLE
        content.layoutEmptyTasks.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun styleChip(chip: TextView, selected: Boolean) {
        if (selected) {
            chip.setBackgroundResource(R.drawable.bg_pill_blue)
            chip.backgroundTintList = ContextCompat.getColorStateList(this, R.color.primary_blue)
            chip.setTextColor(ContextCompat.getColor(this, R.color.white))
            chip.setTypeface(null, Typeface.BOLD)
        } else {
            chip.setBackgroundResource(R.drawable.bg_pill_neutral)
            chip.backgroundTintList = null
            chip.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
            chip.setTypeface(null, Typeface.NORMAL)
        }
    }

    companion object {
        const val EXTRA_STATUS_FILTER = "extra_status_filter"
    }
}
