const { pool } = require('../config/db');
const {
  mapProfileRow,
  mapPreferencesRow,
  mapCourseRow,
} = require('../utils/mappers');
const { attachSubTasks } = require('./taskController');

async function healthCheck(req, res) {
  try {
    const [[row]] = await pool.query('SELECT NOW() AS serverTime, DATABASE() AS databaseName');
    res.json({
      success: true,
      status: 'ok',
      database: row.databaseName,
      serverTime: row.serverTime,
    });
  } catch (err) {
    res.status(503).json({
      success: false,
      status: 'error',
      message: 'Gagal terhubung ke database MySQL',
      error: err.message,
    });
  }
}

async function getBootstrapData(req, res, next) {
  try {
    const [[userRows], [prefRows], [courseRows], [taskRows]] = await Promise.all([
      pool.query('SELECT * FROM users WHERE id = 1'),
      pool.query('SELECT * FROM app_preferences WHERE user_id = 1'),
      pool.query('SELECT * FROM courses ORDER BY code ASC'),
      pool.query('SELECT * FROM tasks WHERE user_id = 1 ORDER BY created_at DESC'),
    ]);

    const tasks = await attachSubTasks(taskRows);

    res.json({
      success: true,
      data: {
        profile: userRows.length ? mapProfileRow(userRows[0]) : null,
        preferences: prefRows.length ? mapPreferencesRow(prefRows[0]) : null,
        courses: courseRows.map(mapCourseRow),
        tasks,
      },
    });
  } catch (err) {
    next(err);
  }
}

async function listCourses(req, res, next) {
  try {
    const [rows] = await pool.query('SELECT * FROM courses ORDER BY code ASC');
    res.json({ success: true, data: rows.map(mapCourseRow) });
  } catch (err) {
    next(err);
  }
}

async function createCourse(req, res, next) {
  try {
    const { code, name, lecturer } = req.body || {};
    if (!code || !name) {
      return res.status(400).json({ success: false, message: 'Kode dan nama mata kuliah wajib diisi' });
    }
    await pool.query(
      `INSERT INTO courses (code, name, lecturer)
       VALUES (?, ?, ?)
       ON DUPLICATE KEY UPDATE name = VALUES(name), lecturer = VALUES(lecturer)`,
      [String(code).trim(), String(name).trim(), String(lecturer || '').trim()]
    );
    const [rows] = await pool.query('SELECT * FROM courses WHERE code = ?', [String(code).trim()]);
    res.status(201).json({ success: true, data: mapCourseRow(rows[0]) });
  } catch (err) {
    next(err);
  }
}

async function getProfile(req, res, next) {
  try {
    const [rows] = await pool.query('SELECT * FROM users WHERE id = 1');
    if (!rows.length) {
      return res.status(404).json({ success: false, message: 'Profil mahasiswa tidak ditemukan' });
    }
    res.json({ success: true, data: mapProfileRow(rows[0]) });
  } catch (err) {
    next(err);
  }
}

async function updateProfile(req, res, next) {
  try {
    const [rows] = await pool.query('SELECT * FROM users WHERE id = 1');
    if (!rows.length) {
      return res.status(404).json({ success: false, message: 'Profil mahasiswa tidak ditemukan' });
    }
    const current = rows[0];
    const body = req.body || {};

    await pool.query(
      `UPDATE users SET
        name = ?,
        major = ?,
        university = ?,
        nim = ?,
        semester = ?,
        is_active = ?
      WHERE id = 1`,
      [
        body.name !== undefined ? String(body.name).trim() || current.name : current.name,
        body.major !== undefined ? String(body.major).trim() || current.major : current.major,
        body.university !== undefined ? String(body.university).trim() || current.university : current.university,
        body.nim !== undefined ? String(body.nim).trim() || current.nim : current.nim,
        body.semester !== undefined ? String(body.semester).trim() || current.semester : current.semester,
        body.isActive !== undefined ? (body.isActive ? 1 : 0) : current.is_active,
      ]
    );

    const [updatedRows] = await pool.query('SELECT * FROM users WHERE id = 1');
    res.json({
      success: true,
      message: 'Profil berhasil diperbarui',
      data: mapProfileRow(updatedRows[0]),
    });
  } catch (err) {
    next(err);
  }
}

async function getPreferences(req, res, next) {
  try {
    const [rows] = await pool.query('SELECT * FROM app_preferences WHERE user_id = 1');
    if (!rows.length) {
      return res.status(404).json({ success: false, message: 'Preferensi tidak ditemukan' });
    }
    res.json({ success: true, data: mapPreferencesRow(rows[0]) });
  } catch (err) {
    next(err);
  }
}

async function updatePreferences(req, res, next) {
  try {
    const [rows] = await pool.query('SELECT * FROM app_preferences WHERE user_id = 1');
    const current = rows[0] || {
      deadline_reminder: 1,
      daily_summary: 1,
      reminder_interval: '1 Hari Sebelumnya',
      theme_mode: 0,
      google_calendar_synced: 1,
    };
    const body = req.body || {};

    await pool.query(
      `INSERT INTO app_preferences (
        user_id, deadline_reminder, daily_summary, reminder_interval, theme_mode, google_calendar_synced
      ) VALUES (1, ?, ?, ?, ?, ?)
      ON DUPLICATE KEY UPDATE
        deadline_reminder = VALUES(deadline_reminder),
        daily_summary = VALUES(daily_summary),
        reminder_interval = VALUES(reminder_interval),
        theme_mode = VALUES(theme_mode),
        google_calendar_synced = VALUES(google_calendar_synced)`,
      [
        body.deadlineReminder !== undefined ? (body.deadlineReminder ? 1 : 0) : current.deadline_reminder,
        body.dailySummary !== undefined ? (body.dailySummary ? 1 : 0) : current.daily_summary,
        body.reminderInterval !== undefined ? String(body.reminderInterval).trim() : current.reminder_interval,
        body.themeMode !== undefined ? Number(body.themeMode) : current.theme_mode,
        body.googleCalendarSynced !== undefined ? (body.googleCalendarSynced ? 1 : 0) : current.google_calendar_synced,
      ]
    );

    const [updatedRows] = await pool.query('SELECT * FROM app_preferences WHERE user_id = 1');
    res.json({
      success: true,
      message: 'Preferensi berhasil diperbarui',
      data: mapPreferencesRow(updatedRows[0]),
    });
  } catch (err) {
    next(err);
  }
}

module.exports = {
  healthCheck,
  getBootstrapData,
  listCourses,
  createCourse,
  getProfile,
  updateProfile,
  getPreferences,
  updatePreferences,
};
