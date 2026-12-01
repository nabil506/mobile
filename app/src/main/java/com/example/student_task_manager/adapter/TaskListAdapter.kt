package com.example.student_task_manager.adapter

import android.graphics.Paint
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.example.student_task_manager.R
import com.example.student_task_manager.databinding.ItemTaskListBinding
import com.example.student_task_manager.model.TaskItem
import com.example.student_task_manager.model.TaskPriority
import com.example.student_task_manager.model.TaskStatus
import com.example.student_task_manager.util.DateFormatterHelper
import java.time.LocalDate
import java.time.temporal.ChronoUnit

class TaskListAdapter(
    private val onTaskClick: (TaskItem) -> Unit,
    private val onToggleComplete: (TaskItem) -> Unit
) : RecyclerView.Adapter<TaskListAdapter.TaskViewHolder>() {

    private val items = mutableListOf<TaskItem>()

    fun submitList(newItems: List<TaskItem>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TaskViewHolder {
        val binding = ItemTaskListBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return TaskViewHolder(binding)
    }

    override fun onBindViewHolder(holder: TaskViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class TaskViewHolder(
        private val binding: ItemTaskListBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(task: TaskItem) {
            val ctx = binding.root.context
            val today = LocalDate.now()
            val isDone = task.status == TaskStatus.COMPLETED

            binding.tvCourseCodeName.text = "${task.courseCode} • ${task.courseName}"
            binding.tvTitle.text = task.title

            if (isDone) {
                binding.tvTitle.paintFlags = binding.tvTitle.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                binding.tvTitle.setTextColor(ContextCompat.getColor(ctx, R.color.text_muted))
                binding.btnCheckCircle.setBackgroundResource(R.drawable.bg_checkbox_checked)
                binding.imgCheckIcon.visibility = View.VISIBLE
            } else {
                binding.tvTitle.paintFlags = binding.tvTitle.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
                binding.tvTitle.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary))
                binding.btnCheckCircle.setBackgroundResource(R.drawable.bg_checkbox_unchecked)
                binding.imgCheckIcon.visibility = View.GONE
            }

            val stripeColor = when {
                isDone -> R.color.success_green
                task.priority == TaskPriority.HIGH -> R.color.danger_red
                task.priority == TaskPriority.MEDIUM -> R.color.indigo_accent
                else -> R.color.success_green
            }
            binding.viewStripe.setBackgroundColor(ContextCompat.getColor(ctx, stripeColor))

            when (task.priority) {
                TaskPriority.HIGH -> {
                    binding.tvPriorityTag.text = "! ${task.priority.badgeLabel}"
                    binding.tvPriorityTag.setBackgroundResource(R.drawable.bg_pill_red)
                    binding.tvPriorityTag.setTextColor(ContextCompat.getColor(ctx, R.color.danger_red))
                }
                TaskPriority.MEDIUM -> {
                    binding.tvPriorityTag.text = "— ${task.priority.badgeLabel}"
                    binding.tvPriorityTag.setBackgroundResource(R.drawable.bg_pill_neutral)
                    binding.tvPriorityTag.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary))
                }
                TaskPriority.LOW -> {
                    binding.tvPriorityTag.text = "✓ ${task.priority.badgeLabel}"
                    binding.tvPriorityTag.setBackgroundResource(R.drawable.bg_pill_green)
                    binding.tvPriorityTag.setTextColor(ContextCompat.getColor(ctx, R.color.success_green))
                }
            }

            val daysLeft = ChronoUnit.DAYS.between(today, task.dueDate)
            binding.tvDateLabel.text = DateFormatterHelper.formatDueDisplayList(task.dueDate, today)
            when {
                isDone -> {
                    binding.imgDateIcon.setImageResource(R.drawable.ic_check)
                    binding.imgDateIcon.setColorFilter(ContextCompat.getColor(ctx, R.color.text_muted))
                    binding.tvDateLabel.setTextColor(ContextCompat.getColor(ctx, R.color.text_muted))
                }
                daysLeft <= 1 -> {
                    binding.imgDateIcon.setImageResource(R.drawable.ic_clock)
                    binding.imgDateIcon.setColorFilter(ContextCompat.getColor(ctx, R.color.danger_red))
                    binding.tvDateLabel.setTextColor(ContextCompat.getColor(ctx, R.color.danger_red))
                }
                else -> {
                    binding.imgDateIcon.setImageResource(R.drawable.ic_nav_calendar)
                    binding.imgDateIcon.setColorFilter(ContextCompat.getColor(ctx, R.color.text_muted))
                    binding.tvDateLabel.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary))
                }
            }

            binding.tvStatusChip.text = task.status.chipLabel
            when (task.status) {
                TaskStatus.IN_PROGRESS -> {
                    binding.tvStatusChip.setBackgroundResource(R.drawable.bg_pill_blue)
                    binding.tvStatusChip.setTextColor(ContextCompat.getColor(ctx, R.color.status_in_progress_text))
                }
                TaskStatus.NOT_STARTED -> {
                    binding.tvStatusChip.setBackgroundResource(R.drawable.bg_pill_neutral)
                    binding.tvStatusChip.setTextColor(ContextCompat.getColor(ctx, R.color.status_not_started_text))
                }
                TaskStatus.COMPLETED -> {
                    binding.tvStatusChip.setBackgroundResource(R.drawable.bg_pill_green)
                    binding.tvStatusChip.setTextColor(ContextCompat.getColor(ctx, R.color.success_green))
                }
            }

            binding.btnCheckCircle.setOnClickListener { onToggleComplete(task) }
            binding.root.setOnClickListener { onTaskClick(task) }
        }
    }
}
