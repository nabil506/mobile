package com.example.student_task_manager

import android.graphics.Typeface
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.example.student_task_manager.data.TaskRepository
import com.example.student_task_manager.databinding.ActivityKalenderBinding
import com.example.student_task_manager.databinding.ItemCalendarDayBinding
import com.example.student_task_manager.databinding.ItemCalendarSelectedTaskBinding
import com.example.student_task_manager.databinding.ItemCalendarUpcomingBinding
import com.example.student_task_manager.model.TaskItem
import com.example.student_task_manager.model.TaskPriority
import com.example.student_task_manager.model.TaskStatus
import com.example.student_task_manager.util.DateFormatterHelper
import com.example.student_task_manager.util.NavigationHelper
import com.google.android.material.bottomnavigation.BottomNavigationView
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

class KalenderActivity : AppCompatActivity() {

    private lateinit var binding: ActivityKalenderBinding

    private var displayedMonth: YearMonth = YearMonth.now()
    private var selectedDate: LocalDate = LocalDate.now().plusDays(1)

    private val repoListener: () -> Unit = {
        renderCalendarScreen()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        TaskRepository.init(applicationContext)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityKalenderBinding.inflate(layoutInflater)
        setContentView(binding.root)

        NavigationHelper.applySystemBarInsets(binding.rootKalender)
        NavigationHelper.setupBottomNavigation(this, R.id.nav_kalender)

        val content = binding.contentKalender
        content.btnNotifications.setOnClickListener {
            NavigationHelper.showNotificationsDialog(this)
        }
        content.imgAvatar.setOnClickListener {
            NavigationHelper.openPengaturan(this)
        }
        content.btnPrevMonth.setOnClickListener {
            displayedMonth = displayedMonth.minusMonths(1)
            renderCalendarScreen()
        }
        content.btnNextMonth.setOnClickListener {
            displayedMonth = displayedMonth.plusMonths(1)
            renderCalendarScreen()
        }
        content.btnToday.setOnClickListener {
            val today = LocalDate.now()
            displayedMonth = YearMonth.from(today)
            selectedDate = today
            renderCalendarScreen()
        }
        content.cardSyncCampus.setOnClickListener {
            val prefs = TaskRepository.getAppPreferences()
            TaskRepository.updatePreferences(prefs.copy(googleCalendarSynced = !prefs.googleCalendarSynced))
            val msg = if (!prefs.googleCalendarSynced) {
                "Google Calendar berhasil disinkronkan"
            } else {
                "Sinkronisasi Google Calendar dijeda"
            }
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }

        TaskRepository.addListener(repoListener)
        renderCalendarScreen()
    }

    override fun onResume() {
        super.onResume()
        findViewById<BottomNavigationView>(R.id.bottomNavigation).selectedItemId = R.id.nav_kalender
        renderCalendarScreen()
        TaskRepository.refreshFromServer()
    }

    override fun onDestroy() {
        super.onDestroy()
        TaskRepository.removeListener(repoListener)
    }

    private fun renderCalendarScreen() {
        val content = binding.contentKalender
        val allTasks = TaskRepository.getAllTasks()
        val today = LocalDate.now()

        content.tvMonthYear.text = DateFormatterHelper.formatMonthYear(
            displayedMonth.year,
            displayedMonth.monthValue
        )

        renderMonthGrid(allTasks, today)
        renderSelectedDateTasks(allTasks, today)
        renderUpcomingWeekTasks(allTasks, today)

        val synced = TaskRepository.getAppPreferences().googleCalendarSynced
        content.tvSyncStatus.text = if (synced) {
            "Google Calendar terhubung aktif"
        } else {
            "Sinkronisasi dijeda • Ketuk untuk mengaktifkan"
        }
    }

    private fun renderMonthGrid(allTasks: List<TaskItem>, today: LocalDate) {
        val gridContainer = binding.contentKalender.containerCalendarGrid
        gridContainer.removeAllViews()

        val tasksByDate = allTasks.groupBy { it.dueDate }
        val firstOfMonth = displayedMonth.atDay(1)
        val firstDayOffset = firstOfMonth.dayOfWeek.value % 7
        val startDate = firstOfMonth.minusDays(firstDayOffset.toLong())

        for (week in 0 until 6) {
            val row = LinearLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                orientation = LinearLayout.HORIZONTAL
            }

            var hasDayInMonth = false
            for (dow in 0 until 7) {
                val cellDate = startDate.plusDays((week * 7 + dow).toLong())
                val isInCurrentMonth = cellDate.month == displayedMonth.month
                if (isInCurrentMonth) hasDayInMonth = true

                val dayBinding = ItemCalendarDayBinding.inflate(layoutInflater, row, false)
                dayBinding.tvDayNumber.text = cellDate.dayOfMonth.toString()

                val isSelected = cellDate == selectedDate
                val isToday = cellDate == today
                val dayTasks = tasksByDate[cellDate].orEmpty()

                when {
                    isSelected -> {
                        dayBinding.dayCircleBg.setBackgroundResource(R.drawable.bg_circle_blue)
                        dayBinding.tvDayNumber.setTextColor(ContextCompat.getColor(this, R.color.white))
                        dayBinding.tvDayNumber.setTypeface(null, Typeface.BOLD)
                    }
                    isToday -> {
                        dayBinding.dayCircleBg.setBackgroundResource(R.drawable.bg_circle_soft_blue)
                        dayBinding.tvDayNumber.setTextColor(ContextCompat.getColor(this, R.color.primary_blue_dark))
                        dayBinding.tvDayNumber.setTypeface(null, Typeface.BOLD)
                    }
                    !isInCurrentMonth -> {
                        dayBinding.dayCircleBg.background = null
                        dayBinding.tvDayNumber.setTextColor(ContextCompat.getColor(this, R.color.calendar_other_month))
                        dayBinding.tvDayNumber.setTypeface(null, Typeface.NORMAL)
                    }
                    dow == 0 -> {
                        dayBinding.dayCircleBg.background = null
                        dayBinding.tvDayNumber.setTextColor(ContextCompat.getColor(this, R.color.calendar_sunday))
                        dayBinding.tvDayNumber.setTypeface(null, Typeface.NORMAL)
                    }
                    else -> {
                        dayBinding.dayCircleBg.background = null
                        dayBinding.tvDayNumber.setTextColor(ContextCompat.getColor(this, R.color.text_primary))
                        dayBinding.tvDayNumber.setTypeface(null, Typeface.NORMAL)
                    }
                }

                if (dayTasks.isNotEmpty() || isToday) {
                    dayBinding.viewDayDot.visibility = View.VISIBLE
                    val dotColor = when {
                        isSelected -> R.color.white
                        dayTasks.any { it.priority == TaskPriority.HIGH && it.status != TaskStatus.COMPLETED } -> R.color.danger_red
                        dayTasks.any { it.priority == TaskPriority.MEDIUM && it.status != TaskStatus.COMPLETED } -> R.color.indigo_accent
                        isToday -> R.color.primary_blue
                        else -> R.color.success_green
                    }
                    dayBinding.viewDayDot.backgroundTintList = ContextCompat.getColorStateList(this, dotColor)
                } else {
                    dayBinding.viewDayDot.visibility = View.INVISIBLE
                }

                dayBinding.root.setOnClickListener {
                    selectedDate = cellDate
                    if (cellDate.month != displayedMonth.month) {
                        displayedMonth = YearMonth.from(cellDate)
                    }
                    renderCalendarScreen()
                }
                row.addView(dayBinding.root)
            }

            if (week < 5 || hasDayInMonth) {
                gridContainer.addView(row)
            }
        }
    }

    private fun renderSelectedDateTasks(allTasks: List<TaskItem>, today: LocalDate) {
        val content = binding.contentKalender
        val tasksOnDate = allTasks.filter { it.dueDate == selectedDate }

        content.tvSelectedDateTitle.text = "Tugas pada ${DateFormatterHelper.formatFullDate(selectedDate)}"
        content.tvSelectedDateCount.text = "${tasksOnDate.size} Tugas"

        val container = content.containerSelectedDateTasks
        container.removeAllViews()

        if (tasksOnDate.isEmpty()) {
            content.bannerSelectedAlert.visibility = View.GONE
            val emptyCard = ItemCalendarUpcomingBinding.inflate(layoutInflater, container, false)
            emptyCard.viewUpcomingStripe.setBackgroundColor(ContextCompat.getColor(this, R.color.success_green))
            emptyCard.tvUpcomingCourse.text = "Jadwal Kosong"
            emptyCard.tvUpcomingPriority.visibility = View.GONE
            emptyCard.tvUpcomingTitle.text = "Tidak ada deadline tugas pada tanggal ini"
            emptyCard.tvUpcomingDateTime.text = "Kamu bisa mencicil tugas lain atau beristirahat."
            emptyCard.tvUpcomingDayBadge.text = selectedDate.dayOfMonth.toString().padStart(2, '0')
            emptyCard.tvUpcomingMonthBadge.text = DateFormatterHelper.formatShortMonthUpper(selectedDate)
            container.addView(emptyCard.root)
            return
        }

        content.bannerSelectedAlert.visibility = View.VISIBLE
        val dateNote = if (selectedDate == today) "Hari Ini" else "Tanggal Ini"
        content.tvSelectedAlertText.text = "${tasksOnDate.size} Tugas Jatuh Tempo $dateNote"

        tasksOnDate.forEach { task ->
            val cardBinding = ItemCalendarSelectedTaskBinding.inflate(layoutInflater, container, false)
            cardBinding.tvCalCourseBadge.text = "${task.courseCode} • ${task.courseName}"
            cardBinding.tvCalPriorityBadge.text = "⚑ ${task.priority.badgeLabel}"
            cardBinding.tvCalTaskTitle.text = task.title

            val suffix = when (ChronoUnit.DAYS.between(today, task.dueDate)) {
                0L -> " (Hari Ini)"
                1L -> " (Besok)"
                else -> ""
            }
            cardBinding.tvCalTimeLabel.text = "${task.dueTime} WIB$suffix"
            cardBinding.tvCalStatusLabel.text = "↻ ${task.status.chipLabel}"

            val progress = task.progressPercent
            cardBinding.tvCalProgressPercent.text = "$progress%"
            cardBinding.progressCalTask.progress = progress

            val stripeColor = when (task.priority) {
                TaskPriority.HIGH -> R.color.danger_red
                TaskPriority.MEDIUM -> R.color.indigo_accent
                TaskPriority.LOW -> R.color.success_green
            }
            cardBinding.viewCalStripe.setBackgroundColor(ContextCompat.getColor(this, stripeColor))

            cardBinding.root.setOnClickListener {
                NavigationHelper.openDetailTugas(this, task.id)
            }
            cardBinding.btnCalOpenDetail.setOnClickListener {
                NavigationHelper.openDetailTugas(this, task.id)
            }
            container.addView(cardBinding.root)
        }
    }

    private fun renderUpcomingWeekTasks(allTasks: List<TaskItem>, today: LocalDate) {
        val content = binding.contentKalender
        val upcoming = allTasks
            .filter { task ->
                task.status != TaskStatus.COMPLETED &&
                    task.dueDate != selectedDate &&
                    !task.dueDate.isBefore(today)
            }
            .sortedBy { it.dueDate }
            .take(4)

        content.tvUpcomingCount.text = "${upcoming.size} Tugas Aktif"

        val container = content.containerUpcomingTasks
        container.removeAllViews()

        upcoming.forEach { task ->
            val itemBinding = ItemCalendarUpcomingBinding.inflate(layoutInflater, container, false)
            itemBinding.tvUpcomingCourse.text = task.courseName
            itemBinding.tvUpcomingPriority.text = task.priority.label
            itemBinding.tvUpcomingTitle.text = task.title
            itemBinding.tvUpcomingDateTime.text =
                "${DateFormatterHelper.formatShortDateWithDay(task.dueDate)} • ${task.dueTime} WIB"
            itemBinding.tvUpcomingDayBadge.text = task.dueDate.dayOfMonth.toString().padStart(2, '0')
            itemBinding.tvUpcomingMonthBadge.text = DateFormatterHelper.formatShortMonthUpper(task.dueDate)

            when (task.priority) {
                TaskPriority.HIGH -> {
                    itemBinding.viewUpcomingStripe.setBackgroundColor(ContextCompat.getColor(this, R.color.danger_red))
                    itemBinding.tvUpcomingCourse.setBackgroundResource(R.drawable.bg_pill_red)
                    itemBinding.tvUpcomingCourse.setTextColor(ContextCompat.getColor(this, R.color.danger_red))
                    itemBinding.tvUpcomingPriority.setBackgroundResource(R.drawable.bg_pill_red)
                    itemBinding.tvUpcomingPriority.setTextColor(ContextCompat.getColor(this, R.color.danger_red))
                }
                TaskPriority.MEDIUM -> {
                    itemBinding.viewUpcomingStripe.setBackgroundColor(ContextCompat.getColor(this, R.color.indigo_accent))
                    itemBinding.tvUpcomingCourse.setBackgroundResource(R.drawable.bg_pill_indigo)
                    itemBinding.tvUpcomingCourse.setTextColor(ContextCompat.getColor(this, R.color.indigo_accent))
                    itemBinding.tvUpcomingPriority.setBackgroundResource(R.drawable.bg_pill_neutral)
                    itemBinding.tvUpcomingPriority.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
                }
                TaskPriority.LOW -> {
                    itemBinding.viewUpcomingStripe.setBackgroundColor(ContextCompat.getColor(this, R.color.success_green))
                    itemBinding.tvUpcomingCourse.setBackgroundResource(R.drawable.bg_pill_green)
                    itemBinding.tvUpcomingCourse.setTextColor(ContextCompat.getColor(this, R.color.success_green))
                    itemBinding.tvUpcomingPriority.setBackgroundResource(R.drawable.bg_pill_green)
                    itemBinding.tvUpcomingPriority.setTextColor(ContextCompat.getColor(this, R.color.success_green))
                }
            }

            itemBinding.root.setOnClickListener {
                NavigationHelper.openDetailTugas(this, task.id)
            }
            container.addView(itemBinding.root)
        }
    }
}
