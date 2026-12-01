function formatDateOnly(value) {
  if (!value) return new Date().toISOString().slice(0, 10);
  if (typeof value === 'string') return value.slice(0, 10);
  if (value instanceof Date) return value.toISOString().slice(0, 10);
  return String(value).slice(0, 10);
}

function mapSubTaskRow(row) {
  return {
    id: row.id,
    title: row.title,
    isCompleted: Boolean(row.is_completed),
    inProgress: Boolean(row.in_progress),
  };
}

function mapTaskRow(row, subTasks = []) {
  return {
    id: row.id,
    title: row.title,
    courseCode: row.course_code,
    courseName: row.course_name,
    semesterLabel: row.semester_label,
    lecturer: row.lecturer,
    description: row.description || '',
    dueDate: formatDateOnly(row.due_date),
    dueTime: row.due_time || '23:59',
    createdDate: formatDateOnly(row.created_date),
    category: row.category || 'Praktikum & Proyek',
    weightLabel: row.weight_label || 'Bobot: 20% Nilai',
    priority: row.priority || 'MEDIUM',
    status: row.status || 'NOT_STARTED',
    reminderEnabled: Boolean(row.reminder_enabled),
    repoLink: row.repo_link || '',
    attachmentName: row.attachment_name || '',
    subTasks,
  };
}

function mapProfileRow(row) {
  return {
    id: row.id,
    name: row.name,
    major: row.major,
    university: row.university,
    nim: row.nim,
    semester: row.semester,
    isActive: Boolean(row.is_active),
  };
}

function mapPreferencesRow(row) {
  return {
    deadlineReminder: Boolean(row.deadline_reminder),
    dailySummary: Boolean(row.daily_summary),
    reminderInterval: row.reminder_interval || '1 Hari Sebelumnya',
    themeMode: Number(row.theme_mode ?? 0),
    googleCalendarSynced: Boolean(row.google_calendar_synced),
  };
}

function mapCourseRow(row) {
  return {
    code: row.code,
    name: row.name,
    lecturer: row.lecturer,
  };
}

module.exports = {
  formatDateOnly,
  mapSubTaskRow,
  mapTaskRow,
  mapProfileRow,
  mapPreferencesRow,
  mapCourseRow,
};
