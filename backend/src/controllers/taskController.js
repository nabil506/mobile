const crypto = require('crypto');
const { pool } = require('../config/db');
const { mapTaskRow, mapSubTaskRow, formatDateOnly } = require('../utils/mappers');

const VALID_PRIORITIES = new Set(['LOW', 'MEDIUM', 'HIGH']);
const VALID_STATUSES = new Set(['NOT_STARTED', 'IN_PROGRESS', 'COMPLETED']);

async function attachSubTasks(taskRows) {
  if (!taskRows.length) return [];
  const taskIds = taskRows.map((row) => row.id);
  const placeholders = taskIds.map(() => '?').join(',');
  const [subRows] = await pool.query(
    `SELECT id, task_id, title, is_completed, in_progress, sort_order
     FROM sub_tasks
     WHERE task_id IN (${placeholders})
     ORDER BY sort_order ASC, created_at ASC`,
    taskIds
  );

  const grouped = new Map();
  for (const sub of subRows) {
    if (!grouped.has(sub.task_id)) grouped.set(sub.task_id, []);
    grouped.get(sub.task_id).push(mapSubTaskRow(sub));
  }

  return taskRows.map((row) => mapTaskRow(row, grouped.get(row.id) || []));
}

async function fetchTaskWithSubTasks(taskId) {
  const [rows] = await pool.query('SELECT * FROM tasks WHERE id = ?', [taskId]);
  if (!rows.length) return null;
  const tasks = await attachSubTasks(rows);
  return tasks[0];
}

async function ensureCourseExists(conn, courseCode, courseName, lecturer) {
  const code = (courseCode || 'IF3000').trim();
  const name = (courseName || 'Umum').trim();
  const lect = (lecturer || 'Dosen Pengampu').trim();
  await conn.query(
    `INSERT IGNORE INTO courses (code, name, lecturer) VALUES (?, ?, ?)`,
    [code, name, lect]
  );
  return code;
}

async function listTasks(req, res, next) {
  try {
    const { status, priority, search, courseCode } = req.query;
    const conditions = ['user_id = ?'];
    const params = [1];

    if (status && VALID_STATUSES.has(status)) {
      conditions.push('status = ?');
      params.push(status);
    }
    if (priority && VALID_PRIORITIES.has(priority)) {
      conditions.push('priority = ?');
      params.push(priority);
    }
    if (courseCode) {
      conditions.push('course_code = ?');
      params.push(courseCode);
    }
    if (search && search.trim()) {
      conditions.push('(title LIKE ? OR course_name LIKE ? OR course_code LIKE ?)');
      const pattern = `%${search.trim()}%`;
      params.push(pattern, pattern, pattern);
    }

    const [rows] = await pool.query(
      `SELECT * FROM tasks WHERE ${conditions.join(' AND ')} ORDER BY created_at DESC`,
      params
    );
    const data = await attachSubTasks(rows);
    res.json({ success: true, count: data.length, data });
  } catch (err) {
    next(err);
  }
}

async function getTaskById(req, res, next) {
  try {
    const task = await fetchTaskWithSubTasks(req.params.id);
    if (!task) {
      return res.status(404).json({ success: false, message: 'Tugas tidak ditemukan' });
    }
    res.json({ success: true, data: task });
  } catch (err) {
    next(err);
  }
}

async function createTask(req, res, next) {
  const conn = await pool.getConnection();
  try {
    const body = req.body || {};
    const title = String(body.title || '').trim();
    if (!title) {
      return res.status(400).json({ success: false, message: 'Judul tugas wajib diisi' });
    }

    const id = body.id ? String(body.id).trim() : crypto.randomUUID();
    const priority = VALID_PRIORITIES.has(body.priority) ? body.priority : 'MEDIUM';
    const status = VALID_STATUSES.has(body.status) ? body.status : 'NOT_STARTED';
    const dueDate = formatDateOnly(body.dueDate);
    const createdDate = formatDateOnly(body.createdDate || new Date().toISOString().slice(0, 10));

    await conn.beginTransaction();

    const courseCode = await ensureCourseExists(
      conn,
      body.courseCode,
      body.courseName,
      body.lecturer
    );

    await conn.query(
      `INSERT INTO tasks (
        id, user_id, title, course_code, course_name, semester_label,
        lecturer, description, due_date, due_time, created_date,
        category, weight_label, priority, status, reminder_enabled,
        repo_link, attachment_name
      ) VALUES (?, 1, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
      [
        id,
        title,
        courseCode,
        String(body.courseName || 'Umum').trim(),
        String(body.semesterLabel || 'Semester 5').trim(),
        String(body.lecturer || 'Dr. Ir. Budi Raharjo, M.T.').trim(),
        String(body.description || ''),
        dueDate,
        String(body.dueTime || '23:59').trim(),
        createdDate,
        String(body.category || 'Praktikum & Proyek').trim(),
        String(body.weightLabel || 'Bobot: 20% Nilai').trim(),
        priority,
        status,
        body.reminderEnabled === false ? 0 : 1,
        String(body.repoLink || ''),
        String(body.attachmentName || ''),
      ]
    );

    if (Array.isArray(body.subTasks) && body.subTasks.length > 0) {
      for (let i = 0; i < body.subTasks.length; i += 1) {
        const sub = body.subTasks[i];
        const subTitle = String(sub.title || '').trim();
        if (!subTitle) continue;
        await conn.query(
          `INSERT INTO sub_tasks (id, task_id, title, is_completed, in_progress, sort_order)
           VALUES (?, ?, ?, ?, ?, ?)`,
          [
            sub.id ? String(sub.id) : crypto.randomUUID(),
            id,
            subTitle,
            sub.isCompleted ? 1 : 0,
            sub.inProgress ? 1 : 0,
            i + 1,
          ]
        );
      }
    }

    await conn.commit();
    const created = await fetchTaskWithSubTasks(id);
    res.status(201).json({ success: true, message: 'Tugas berhasil dibuat', data: created });
  } catch (err) {
    await conn.rollback();
    next(err);
  } finally {
    conn.release();
  }
}

async function updateTask(req, res, next) {
  const conn = await pool.getConnection();
  try {
    const taskId = req.params.id;
    const [existingRows] = await conn.query('SELECT * FROM tasks WHERE id = ?', [taskId]);
    if (!existingRows.length) {
      return res.status(404).json({ success: false, message: 'Tugas tidak ditemukan' });
    }

    const current = existingRows[0];
    const body = req.body || {};

    const title = body.title !== undefined ? String(body.title).trim() : current.title;
    if (!title) {
      return res.status(400).json({ success: false, message: 'Judul tugas wajib diisi' });
    }

    const priority = VALID_PRIORITIES.has(body.priority) ? body.priority : current.priority;
    const status = VALID_STATUSES.has(body.status) ? body.status : current.status;

    await conn.beginTransaction();

    const courseCode = await ensureCourseExists(
      conn,
      body.courseCode ?? current.course_code,
      body.courseName ?? current.course_name,
      body.lecturer ?? current.lecturer
    );

    await conn.query(
      `UPDATE tasks SET
        title = ?,
        course_code = ?,
        course_name = ?,
        semester_label = ?,
        lecturer = ?,
        description = ?,
        due_date = ?,
        due_time = ?,
        category = ?,
        weight_label = ?,
        priority = ?,
        status = ?,
        reminder_enabled = ?,
        repo_link = ?,
        attachment_name = ?
      WHERE id = ?`,
      [
        title,
        courseCode,
        body.courseName !== undefined ? String(body.courseName).trim() : current.course_name,
        body.semesterLabel !== undefined ? String(body.semesterLabel).trim() : current.semester_label,
        body.lecturer !== undefined ? String(body.lecturer).trim() : current.lecturer,
        body.description !== undefined ? String(body.description) : current.description,
        body.dueDate !== undefined ? formatDateOnly(body.dueDate) : formatDateOnly(current.due_date),
        body.dueTime !== undefined ? String(body.dueTime).trim() : current.due_time,
        body.category !== undefined ? String(body.category).trim() : current.category,
        body.weightLabel !== undefined ? String(body.weightLabel).trim() : current.weight_label,
        priority,
        status,
        body.reminderEnabled !== undefined ? (body.reminderEnabled ? 1 : 0) : current.reminder_enabled,
        body.repoLink !== undefined ? String(body.repoLink) : current.repo_link,
        body.attachmentName !== undefined ? String(body.attachmentName) : current.attachment_name,
        taskId,
      ]
    );

    if (Array.isArray(body.subTasks)) {
      await conn.query('DELETE FROM sub_tasks WHERE task_id = ?', [taskId]);
      for (let i = 0; i < body.subTasks.length; i += 1) {
        const sub = body.subTasks[i];
        const subTitle = String(sub.title || '').trim();
        if (!subTitle) continue;
        await conn.query(
          `INSERT INTO sub_tasks (id, task_id, title, is_completed, in_progress, sort_order)
           VALUES (?, ?, ?, ?, ?, ?)`,
          [
            sub.id ? String(sub.id) : crypto.randomUUID(),
            taskId,
            subTitle,
            sub.isCompleted ? 1 : 0,
            sub.inProgress ? 1 : 0,
            i + 1,
          ]
        );
      }
    }

    await conn.commit();
    const updated = await fetchTaskWithSubTasks(taskId);
    res.json({ success: true, message: 'Tugas berhasil diperbarui', data: updated });
  } catch (err) {
    await conn.rollback();
    next(err);
  } finally {
    conn.release();
  }
}

async function toggleTaskCompleted(req, res, next) {
  const conn = await pool.getConnection();
  try {
    const taskId = req.params.id;
    const [rows] = await conn.query('SELECT status FROM tasks WHERE id = ?', [taskId]);
    if (!rows.length) {
      return res.status(404).json({ success: false, message: 'Tugas tidak ditemukan' });
    }

    const newStatus = rows[0].status === 'COMPLETED' ? 'IN_PROGRESS' : 'COMPLETED';

    await conn.beginTransaction();
    await conn.query('UPDATE tasks SET status = ? WHERE id = ?', [newStatus, taskId]);
    if (newStatus === 'COMPLETED') {
      await conn.query(
        'UPDATE sub_tasks SET is_completed = 1, in_progress = 0 WHERE task_id = ?',
        [taskId]
      );
    }
    await conn.commit();

    const updated = await fetchTaskWithSubTasks(taskId);
    res.json({ success: true, message: 'Status tugas berhasil diubah', data: updated });
  } catch (err) {
    await conn.rollback();
    next(err);
  } finally {
    conn.release();
  }
}

async function deleteTask(req, res, next) {
  try {
    const [result] = await pool.query('DELETE FROM tasks WHERE id = ?', [req.params.id]);
    if (result.affectedRows === 0) {
      return res.status(404).json({ success: false, message: 'Tugas tidak ditemukan' });
    }
    res.json({ success: true, message: 'Tugas berhasil dihapus' });
  } catch (err) {
    next(err);
  }
}

async function clearCompletedTasks(req, res, next) {
  try {
    const [result] = await pool.query(
      "DELETE FROM tasks WHERE user_id = 1 AND status = 'COMPLETED'"
    );
    res.json({
      success: true,
      deletedCount: result.affectedRows,
      message: `${result.affectedRows} tugas selesai berhasil dihapus`,
    });
  } catch (err) {
    next(err);
  }
}

async function addSubTask(req, res, next) {
  const conn = await pool.getConnection();
  try {
    const taskId = req.params.id;
    const body = req.body || {};
    const title = String(body.title || '').trim();
    if (!title) {
      return res.status(400).json({ success: false, message: 'Judul subtugas wajib diisi' });
    }

    const [taskRows] = await conn.query('SELECT status FROM tasks WHERE id = ?', [taskId]);
    if (!taskRows.length) {
      return res.status(404).json({ success: false, message: 'Tugas tidak ditemukan' });
    }

    await conn.beginTransaction();
    const [orderRows] = await conn.query(
      'SELECT COALESCE(MAX(sort_order), 0) AS max_order FROM sub_tasks WHERE task_id = ?',
      [taskId]
    );
    const subId = body.id ? String(body.id).trim() : crypto.randomUUID();
    const nextOrder = Number(orderRows[0].max_order || 0) + 1;

    await conn.query(
      `INSERT INTO sub_tasks (id, task_id, title, is_completed, in_progress, sort_order)
       VALUES (?, ?, ?, 0, 0, ?)`,
      [subId, taskId, title, nextOrder]
    );

    if (taskRows[0].status === 'COMPLETED') {
      await conn.query("UPDATE tasks SET status = 'IN_PROGRESS' WHERE id = ?", [taskId]);
    }
    await conn.commit();

    const updated = await fetchTaskWithSubTasks(taskId);
    res.status(201).json({ success: true, message: 'Subtugas berhasil ditambahkan', data: updated });
  } catch (err) {
    await conn.rollback();
    next(err);
  } finally {
    conn.release();
  }
}

async function toggleSubTask(req, res, next) {
  const conn = await pool.getConnection();
  try {
    const { id: taskId, subTaskId } = req.params;
    const [subRows] = await conn.query(
      'SELECT is_completed FROM sub_tasks WHERE id = ? AND task_id = ?',
      [subTaskId, taskId]
    );
    if (!subRows.length) {
      return res.status(404).json({ success: false, message: 'Subtugas tidak ditemukan' });
    }

    const nextCompleted = subRows[0].is_completed ? 0 : 1;

    await conn.beginTransaction();
    await conn.query(
      'UPDATE sub_tasks SET is_completed = ?, in_progress = 0 WHERE id = ? AND task_id = ?',
      [nextCompleted, subTaskId, taskId]
    );

    const [allSubs] = await conn.query(
      'SELECT is_completed FROM sub_tasks WHERE task_id = ?',
      [taskId]
    );

    const allDone = allSubs.length > 0 && allSubs.every((s) => Boolean(s.is_completed));
    const anyDone = allSubs.some((s) => Boolean(s.is_completed));
    const nextStatus = allDone ? 'COMPLETED' : anyDone ? 'IN_PROGRESS' : 'NOT_STARTED';

    await conn.query('UPDATE tasks SET status = ? WHERE id = ?', [nextStatus, taskId]);
    await conn.commit();

    const updated = await fetchTaskWithSubTasks(taskId);
    res.json({ success: true, message: 'Status subtugas berhasil diubah', data: updated });
  } catch (err) {
    await conn.rollback();
    next(err);
  } finally {
    conn.release();
  }
}

async function deleteSubTask(req, res, next) {
  try {
    const { id: taskId, subTaskId } = req.params;
    const [result] = await pool.query(
      'DELETE FROM sub_tasks WHERE id = ? AND task_id = ?',
      [subTaskId, taskId]
    );
    if (result.affectedRows === 0) {
      return res.status(404).json({ success: false, message: 'Subtugas tidak ditemukan' });
    }
    const updated = await fetchTaskWithSubTasks(taskId);
    res.json({ success: true, message: 'Subtugas berhasil dihapus', data: updated });
  } catch (err) {
    next(err);
  }
}

module.exports = {
  attachSubTasks,
  listTasks,
  getTaskById,
  createTask,
  updateTask,
  toggleTaskCompleted,
  deleteTask,
  clearCompletedTasks,
  addSubTask,
  toggleSubTask,
  deleteSubTask,
};
