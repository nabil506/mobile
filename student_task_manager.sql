-- =============================================================================
-- Database Schema: Student Task Manager
-- Engine         : MySQL 8.0+ / MariaDB 10.4+ (InnoDB, utf8mb4)
-- Sumber UI/UX   : Figma "Student Task Manager" (6 Layar: Beranda, Daftar Tugas,
--                  Tambah Tugas, Detail Tugas, Kalender, Pengaturan)
-- =============================================================================

CREATE DATABASE IF NOT EXISTS student_task_manager
  CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;

USE student_task_manager;

-- =============================================================================
-- 1. USERS (Profil Mahasiswa & Akun)
--    UI: Pengaturan (Bagus Pratama, NIM, Prodi, Universitas, Semester, Status)
-- =============================================================================
CREATE TABLE IF NOT EXISTS users (
  id                BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  nim               VARCHAR(30) NOT NULL,
  nama_lengkap      VARCHAR(150) NOT NULL,
  email             VARCHAR(150) NOT NULL,
  password_hash     VARCHAR(255) NOT NULL,
  program_studi     VARCHAR(100) NOT NULL,
  universitas       VARCHAR(150) NOT NULL,
  semester_saat_ini TINYINT UNSIGNED NOT NULL DEFAULT 1,
  status_akademik   ENUM('aktif', 'cuti', 'lulus', 'nonaktif') NOT NULL DEFAULT 'aktif',
  avatar_url        VARCHAR(500) NULL,
  created_at        TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at        TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uq_users_nim (nim),
  UNIQUE KEY uq_users_email (email)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- =============================================================================
-- 2. SEMESTERS (Periode Akademik Aktif & Riwayat)
--    UI: Beranda ("Semester Ganjil"), Daftar Tugas ("Progres Semester Gasal"),
--        Detail Tugas ("Semester 5")
-- =============================================================================
CREATE TABLE IF NOT EXISTS semesters (
  id              BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  user_id         BIGINT UNSIGNED NOT NULL,
  nama            VARCHAR(100) NOT NULL COMMENT 'Contoh: Semester Ganjil 2024/2025',
  nomor_semester  TINYINT UNSIGNED NOT NULL COMMENT 'Contoh: 5',
  jenis           ENUM('ganjil', 'genap', 'pendek') NOT NULL,
  tahun_ajaran    VARCHAR(20) NOT NULL COMMENT 'Contoh: 2024/2025',
  tanggal_mulai   DATE NULL,
  tanggal_selesai DATE NULL,
  is_aktif        TINYINT(1) NOT NULL DEFAULT 0,
  created_at      TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at      TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  INDEX idx_semesters_user_aktif (user_id, is_aktif),
  CONSTRAINT fk_semesters_user
    FOREIGN KEY (user_id) REFERENCES users (id)
    ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- =============================================================================
-- 3. COURSES (Mata Kuliah)
--    UI: Daftar Tugas ("IF3024 • Pemrograman Android"), Tambah Tugas (Dropdown),
--        Detail Tugas ("Dosen: Dr. Ir. Budi Raharjo, M.T.")
-- =============================================================================
CREATE TABLE IF NOT EXISTS courses (
  id          BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  user_id     BIGINT UNSIGNED NOT NULL,
  semester_id BIGINT UNSIGNED NOT NULL,
  kode_mk     VARCHAR(20) NOT NULL COMMENT 'Contoh: IF3024, IF2011',
  nama_mk     VARCHAR(150) NOT NULL COMMENT 'Contoh: Pemrograman Android',
  nama_dosen  VARCHAR(150) NULL COMMENT 'Contoh: Dr. Ir. Budi Raharjo, M.T.',
  sks         TINYINT UNSIGNED NOT NULL DEFAULT 3,
  warna_hex   CHAR(7) NOT NULL DEFAULT '#2563EB',
  created_at  TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at  TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uq_courses_semester_kode (semester_id, kode_mk),
  INDEX idx_courses_user (user_id),
  INDEX idx_courses_nama (nama_mk),
  CONSTRAINT fk_courses_user
    FOREIGN KEY (user_id) REFERENCES users (id)
    ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT fk_courses_semester
    FOREIGN KEY (semester_id) REFERENCES semesters (id)
    ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- =============================================================================
-- 4. TASK_CATEGORIES (Kategori / Tipe Aktivitas Tugas)
--    UI: Detail Tugas ("Kategori: Praktikum & Proyek")
-- =============================================================================
CREATE TABLE IF NOT EXISTS task_categories (
  id        SMALLINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  nama      VARCHAR(100) NOT NULL,
  deskripsi VARCHAR(255) NULL,
  warna_hex CHAR(7) NOT NULL DEFAULT '#10B981',
  ikon      VARCHAR(50) NULL,
  UNIQUE KEY uq_task_categories_nama (nama)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- =============================================================================
-- 5. TASKS (Daftar Tugas Kuliah)
--    UI: Beranda, Daftar Tugas, Tambah Tugas, Detail Tugas, Kalender
-- =============================================================================
CREATE TABLE IF NOT EXISTS tasks (
  id                       BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  user_id                  BIGINT UNSIGNED NOT NULL,
  semester_id              BIGINT UNSIGNED NOT NULL,
  course_id                BIGINT UNSIGNED NOT NULL,
  category_id              SMALLINT UNSIGNED NULL,
  judul                    VARCHAR(200) NOT NULL,
  deskripsi                TEXT NULL,
  tanggal_rilis            DATE NOT NULL COMMENT 'Tanggal tugas dibuat/dirilis',
  deadline_at              DATETIME NOT NULL COMMENT 'Batas waktu pengumpulan',
  prioritas                ENUM('rendah', 'sedang', 'tinggi') NOT NULL DEFAULT 'sedang',
  status                   ENUM('belum_dimulai', 'sedang_dikerjakan', 'selesai') NOT NULL DEFAULT 'belum_dimulai',
  bobot_nilai              DECIMAL(5,2) NULL COMMENT 'Bobot nilai dalam persen, misal 30.00 untuk 30%',
  is_reminder_aktif        TINYINT(1) NOT NULL DEFAULT 1,
  reminder_offset_menit    INT UNSIGNED NULL COMMENT 'NULL = gunakan interval standar di user_settings',
  google_calendar_event_id VARCHAR(255) NULL COMMENT 'ID event jika disinkronkan ke Google Calendar',
  is_archived              TINYINT(1) NOT NULL DEFAULT 0 COMMENT 'Arsip tugas selesai',
  completed_at             DATETIME NULL,
  created_at               TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at               TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  INDEX idx_tasks_user_semester_status (user_id, semester_id, status),
  INDEX idx_tasks_user_deadline (user_id, deadline_at),
  INDEX idx_tasks_user_prioritas (user_id, prioritas),
  INDEX idx_tasks_course (course_id),
  INDEX idx_tasks_judul (judul),
  CONSTRAINT fk_tasks_user
    FOREIGN KEY (user_id) REFERENCES users (id)
    ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT fk_tasks_semester
    FOREIGN KEY (semester_id) REFERENCES semesters (id)
    ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT fk_tasks_course
    FOREIGN KEY (course_id) REFERENCES courses (id)
    ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT fk_tasks_category
    FOREIGN KEY (category_id) REFERENCES task_categories (id)
    ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- =============================================================================
-- 6. SUBTASKS (Daftar Subtugas)
--    UI: Detail Tugas ("Daftar Subtugas" & "Progres Pengerjaan 50% (2/4 Subtugas)")
-- =============================================================================
CREATE TABLE IF NOT EXISTS subtasks (
  id           BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  task_id      BIGINT UNSIGNED NOT NULL,
  judul        VARCHAR(255) NOT NULL,
  status       ENUM('belum_dimulai', 'sedang_dikerjakan', 'selesai') NOT NULL DEFAULT 'belum_dimulai',
  urutan       SMALLINT UNSIGNED NOT NULL DEFAULT 0,
  completed_at DATETIME NULL,
  created_at   TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at   TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  INDEX idx_subtasks_task_urutan (task_id, urutan),
  CONSTRAINT fk_subtasks_task
    FOREIGN KEY (task_id) REFERENCES tasks (id)
    ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- =============================================================================
-- 7. TASK_ATTACHMENTS (Lampiran File & Tautan Tugas)
--    UI: Detail Tugas ("github.com/org/repo-template", "Pedoman_Proyek_2024.pdf")
-- =============================================================================
CREATE TABLE IF NOT EXISTS task_attachments (
  id            BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  task_id       BIGINT UNSIGNED NOT NULL,
  tipe          ENUM('link', 'file') NOT NULL,
  nama_tampilan VARCHAR(255) NOT NULL,
  url_atau_path VARCHAR(1000) NOT NULL,
  mime_type     VARCHAR(100) NULL,
  ukuran_byte   BIGINT UNSIGNED NULL,
  created_at    TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  INDEX idx_attachments_task (task_id),
  CONSTRAINT fk_attachments_task
    FOREIGN KEY (task_id) REFERENCES tasks (id)
    ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- =============================================================================
-- 8. NOTIFICATIONS (Riwayat & Antrean Notifikasi)
--    UI: Ikon Lonceng di Header + Pengaturan Preferensi Notifikasi
-- =============================================================================
CREATE TABLE IF NOT EXISTS notifications (
  id             BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  user_id        BIGINT UNSIGNED NOT NULL,
  task_id        BIGINT UNSIGNED NULL,
  tipe           ENUM('deadline_h1', 'deadline_3jam', 'deadline_custom', 'ringkasan_harian', 'sistem') NOT NULL,
  judul          VARCHAR(200) NOT NULL,
  pesan          TEXT NOT NULL,
  is_dibaca      TINYINT(1) NOT NULL DEFAULT 0,
  dijadwalkan_at DATETIME NULL,
  terkirim_at    DATETIME NULL,
  created_at     TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  INDEX idx_notifications_user_read (user_id, is_dibaca, created_at),
  INDEX idx_notifications_schedule (dijadwalkan_at, terkirim_at),
  CONSTRAINT fk_notifications_user
    FOREIGN KEY (user_id) REFERENCES users (id)
    ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT fk_notifications_task
    FOREIGN KEY (task_id) REFERENCES tasks (id)
    ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- =============================================================================
-- 9. USER_SETTINGS (Preferensi Notifikasi & Tampilan Tema)
--    UI: Pengaturan ("Preferensi Notifikasi" & "Tampilan & Tema")
-- =============================================================================
CREATE TABLE IF NOT EXISTS user_settings (
  user_id                      BIGINT UNSIGNED PRIMARY KEY,
  notif_deadline_aktif         TINYINT(1) NOT NULL DEFAULT 1 COMMENT 'Pemberitahuan H-1 & 3 jam sebelum deadline',
  notif_ringkasan_harian_aktif TINYINT(1) NOT NULL DEFAULT 1 COMMENT 'Notifikasi ringkasan setiap pagi',
  waktu_ringkasan_harian       TIME NOT NULL DEFAULT '07:00:00',
  interval_pengingat_menit     INT UNSIGNED NOT NULL DEFAULT 1440 COMMENT '1440 menit = 1 Hari Sebelumnya',
  tema                         ENUM('terang', 'gelap', 'sistem') NOT NULL DEFAULT 'terang',
  updated_at                   TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  CONSTRAINT fk_user_settings_user
    FOREIGN KEY (user_id) REFERENCES users (id)
    ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- =============================================================================
-- 10. USER_INTEGRATIONS (Sinkronisasi Google Calendar & Backup Google Drive)
--     UI: Kalender ("Sinkronisasi Jadwal Kampus - Google Calendar"),
--         Pengaturan ("Cadangkan & Pulihkan Data - Google Drive")
-- =============================================================================
CREATE TABLE IF NOT EXISTS user_integrations (
  id                  BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  user_id             BIGINT UNSIGNED NOT NULL,
  provider            ENUM('google_calendar', 'google_drive') NOT NULL,
  is_terhubung        TINYINT(1) NOT NULL DEFAULT 0,
  akun_email          VARCHAR(150) NULL,
  terakhir_sinkron_at DATETIME NULL,
  metadata_json       JSON NULL COMMENT 'ID kalender / folder backup (jangan simpan secret plaintext)',
  created_at          TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at          TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uq_user_integrations_provider (user_id, provider),
  CONSTRAINT fk_user_integrations_user
    FOREIGN KEY (user_id) REFERENCES users (id)
    ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- =============================================================================
-- 11. COURSE_MODULES (Modul Kuliah)
--     UI: Beranda (Kartu "Modul Kuliah: Sistem Cerdas & AI")
-- =============================================================================
CREATE TABLE IF NOT EXISTS course_modules (
  id            BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  course_id     BIGINT UNSIGNED NOT NULL,
  judul         VARCHAR(200) NOT NULL,
  deskripsi     TEXT NULL,
  file_url      VARCHAR(500) NULL,
  thumbnail_url VARCHAR(500) NULL,
  urutan        SMALLINT UNSIGNED NOT NULL DEFAULT 0,
  created_at    TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  INDEX idx_modules_course (course_id, urutan),
  CONSTRAINT fk_modules_course
    FOREIGN KEY (course_id) REFERENCES courses (id)
    ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- =============================================================================
-- 12. POMODORO_SESSIONS (Fokus Pomodoro)
--     UI: Beranda (Kartu "Fokus Pomodoro: Mulai 25 Menit")
-- =============================================================================
CREATE TABLE IF NOT EXISTS pomodoro_sessions (
  id           BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  user_id      BIGINT UNSIGNED NOT NULL,
  task_id      BIGINT UNSIGNED NULL,
  durasi_menit SMALLINT UNSIGNED NOT NULL DEFAULT 25,
  mulai_at     DATETIME NOT NULL,
  selesai_at   DATETIME NULL,
  status       ENUM('berjalan', 'selesai', 'dibatalkan') NOT NULL DEFAULT 'berjalan',
  created_at   TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  INDEX idx_pomodoro_user_mulai (user_id, mulai_at),
  CONSTRAINT fk_pomodoro_user
    FOREIGN KEY (user_id) REFERENCES users (id)
    ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT fk_pomodoro_task
    FOREIGN KEY (task_id) REFERENCES tasks (id)
    ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- =============================================================================
-- 13. STUDY_TIPS (Tips Belajar Hari Ini)
--     UI: Beranda (Kartu "Tips Belajar Hari Ini")
-- =============================================================================
CREATE TABLE IF NOT EXISTS study_tips (
  id             INT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  konten         TEXT NOT NULL,
  tanggal_tampil DATE NULL,
  is_aktif       TINYINT(1) NOT NULL DEFAULT 1,
  created_at     TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  INDEX idx_study_tips_aktif_tanggal (is_aktif, tanggal_tampil)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- =============================================================================
-- 14. USER_FEEDBACKS (Beri Masukan & Dukungan)
--     UI: Pengaturan ("Beri Masukan & Dukungan")
-- =============================================================================
CREATE TABLE IF NOT EXISTS user_feedbacks (
  id             BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  user_id        BIGINT UNSIGNED NOT NULL,
  kategori       ENUM('masukan', 'bug', 'dukungan', 'lainnya') NOT NULL DEFAULT 'masukan',
  subjek         VARCHAR(150) NOT NULL,
  pesan          TEXT NOT NULL,
  versi_aplikasi VARCHAR(30) NULL COMMENT 'Contoh: 1.0.0 (Build 2410)',
  status         ENUM('baru', 'diproses', 'selesai') NOT NULL DEFAULT 'baru',
  created_at     TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  INDEX idx_feedbacks_user (user_id),
  CONSTRAINT fk_feedbacks_user
    FOREIGN KEY (user_id) REFERENCES users (id)
    ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- =============================================================================
-- VIEWS (Mempermudah Query Beranda, Daftar Tugas, Detail Tugas, & Kalender)
-- =============================================================================

-- View Detail Tugas + Progres Subtugas Otomatis
CREATE OR REPLACE VIEW v_task_details AS
SELECT
  t.id,
  t.user_id,
  t.semester_id,
  s.nama AS nama_semester,
  s.nomor_semester,
  t.course_id,
  c.kode_mk,
  c.nama_mk,
  c.nama_dosen,
  c.warna_hex AS warna_mk,
  t.category_id,
  cat.nama AS nama_kategori,
  t.judul,
  t.deskripsi,
  t.tanggal_rilis,
  t.deadline_at,
  DATEDIFF(DATE(t.deadline_at), CURDATE()) AS sisa_hari,
  t.prioritas,
  t.status,
  t.bobot_nilai,
  t.is_reminder_aktif,
  t.reminder_offset_menit,
  COALESCE(t.reminder_offset_menit, us.interval_pengingat_menit, 1440) AS efektif_reminder_menit,
  t.google_calendar_event_id,
  t.is_archived,
  t.completed_at,
  COUNT(st.id) AS total_subtugas,
  COALESCE(SUM(CASE WHEN st.status = 'selesai' THEN 1 ELSE 0 END), 0) AS subtugas_selesai,
  CASE
    WHEN t.status = 'selesai' THEN 100
    WHEN COUNT(st.id) = 0 THEN 0
    ELSE ROUND((SUM(CASE WHEN st.status = 'selesai' THEN 1 ELSE 0 END) / COUNT(st.id)) * 100)
  END AS persen_progres
FROM tasks t
JOIN semesters s ON s.id = t.semester_id
JOIN courses c ON c.id = t.course_id
LEFT JOIN task_categories cat ON cat.id = t.category_id
LEFT JOIN user_settings us ON us.user_id = t.user_id
LEFT JOIN subtasks st ON st.task_id = t.id
GROUP BY
  t.id, t.user_id, t.semester_id, s.nama, s.nomor_semester,
  t.course_id, c.kode_mk, c.nama_mk, c.nama_dosen, c.warna_hex,
  t.category_id, cat.nama, t.judul, t.deskripsi, t.tanggal_rilis,
  t.deadline_at, t.prioritas, t.status, t.bobot_nilai,
  t.is_reminder_aktif, t.reminder_offset_menit, us.interval_pengingat_menit,
  t.google_calendar_event_id, t.is_archived, t.completed_at;

-- View Ringkasan Beranda per User & Semester
CREATE OR REPLACE VIEW v_dashboard_summary AS
SELECT
  t.user_id,
  t.semester_id,
  COUNT(*) AS total_tugas,
  SUM(CASE WHEN t.status = 'belum_dimulai' THEN 1 ELSE 0 END) AS jumlah_belum_dimulai,
  SUM(CASE WHEN t.status = 'sedang_dikerjakan' THEN 1 ELSE 0 END) AS jumlah_sedang_dikerjakan,
  SUM(CASE WHEN t.status = 'selesai' THEN 1 ELSE 0 END) AS jumlah_selesai,
  SUM(CASE WHEN t.status <> 'selesai'
            AND t.deadline_at BETWEEN NOW() AND DATE_ADD(NOW(), INTERVAL 7 DAY)
           THEN 1 ELSE 0 END) AS deadline_minggu_ini,
  ROUND(
    CASE WHEN COUNT(*) = 0 THEN 0
         ELSE (SUM(CASE WHEN t.status = 'selesai' THEN 1 ELSE 0 END) / COUNT(*)) * 100
    END
  ) AS persen_tuntas
FROM tasks t
WHERE t.is_archived = 0
GROUP BY t.user_id, t.semester_id;

-- =============================================================================
-- TRIGGERS & STORED PROCEDURES
-- =============================================================================
DELIMITER //

-- Otomatis buat pengaturan default saat mahasiswa baru ditambahkan
DROP TRIGGER IF EXISTS trg_after_user_insert //
CREATE TRIGGER trg_after_user_insert
AFTER INSERT ON users
FOR EACH ROW
BEGIN
  INSERT INTO user_settings (user_id) VALUES (NEW.id);
END //

-- Otomatis isi tanggal_rilis, category_id, bobot_nilai, reminder_offset_menit saat tugas baru dimasukkan
DROP TRIGGER IF EXISTS trg_before_task_insert //
CREATE TRIGGER trg_before_task_insert
BEFORE INSERT ON tasks
FOR EACH ROW
BEGIN
  IF NEW.tanggal_rilis IS NULL OR NEW.tanggal_rilis = '0000-00-00' THEN
    SET NEW.tanggal_rilis = CURDATE();
  END IF;
  IF NEW.category_id IS NULL THEN
    SET NEW.category_id = 1;
  END IF;
  IF NEW.bobot_nilai IS NULL THEN
    SET NEW.bobot_nilai = 20.00;
  END IF;
  IF NEW.reminder_offset_menit IS NULL THEN
    SET NEW.reminder_offset_menit = 1440;
  END IF;
  IF NEW.deskripsi IS NULL THEN
    SET NEW.deskripsi = '';
  END IF;
  IF NEW.status = 'selesai' AND NEW.completed_at IS NULL THEN
    SET NEW.completed_at = NOW();
  END IF;
END //

-- Otomatis isi/hapus completed_at saat status tugas berubah
DROP TRIGGER IF EXISTS trg_before_task_update //
CREATE TRIGGER trg_before_task_update
BEFORE UPDATE ON tasks
FOR EACH ROW
BEGIN
  IF NEW.tanggal_rilis IS NULL OR NEW.tanggal_rilis = '0000-00-00' THEN
    SET NEW.tanggal_rilis = COALESCE(NULLIF(OLD.tanggal_rilis, '0000-00-00'), DATE(OLD.created_at), CURDATE());
  END IF;
  IF NEW.category_id IS NULL THEN
    SET NEW.category_id = COALESCE(OLD.category_id, 1);
  END IF;
  IF NEW.bobot_nilai IS NULL THEN
    SET NEW.bobot_nilai = COALESCE(OLD.bobot_nilai, 20.00);
  END IF;
  IF NEW.reminder_offset_menit IS NULL THEN
    SET NEW.reminder_offset_menit = COALESCE(OLD.reminder_offset_menit, 1440);
  END IF;
  IF NEW.status = 'selesai' AND OLD.status <> 'selesai' AND NEW.completed_at IS NULL THEN
    SET NEW.completed_at = NOW();
  ELSEIF NEW.status <> 'selesai' AND OLD.status = 'selesai' THEN
    SET NEW.completed_at = NULL;
  END IF;
END //

-- Fitur Pengaturan: "Hapus Semua Tugas Selesai"
DROP PROCEDURE IF EXISTS sp_hapus_semua_tugas_selesai //
CREATE PROCEDURE sp_hapus_semua_tugas_selesai(IN p_user_id BIGINT UNSIGNED)
BEGIN
  DELETE FROM tasks
  WHERE user_id = p_user_id
    AND status = 'selesai';
END //

DELIMITER ;

-- =============================================================================
-- SAMPLE DATA (Sesuai dengan Mockup UI Figma Student Task Manager)
-- =============================================================================

INSERT IGNORE INTO users (
  id, nim, nama_lengkap, email, password_hash,
  program_studi, universitas, semester_saat_ini, status_akademik
) VALUES (
  1, '2106012345', 'Bagus Pratama', 'bagus.pratama@ui.ac.id',
  '$2y$10$examplehashedpasswordplaceholder1234567890',
  'Teknik Informatika', 'Universitas Indonesia', 5, 'aktif'
);

-- Update pengaturan default yang dibuat trigger
UPDATE user_settings
SET notif_deadline_aktif = 1,
    notif_ringkasan_harian_aktif = 1,
    waktu_ringkasan_harian = '07:00:00',
    interval_pengingat_menit = 1440,
    tema = 'terang'
WHERE user_id = 1;

INSERT IGNORE INTO semesters (id, user_id, nama, nomor_semester, jenis, tahun_ajaran, tanggal_mulai, tanggal_selesai, is_aktif)
VALUES (1, 1, 'Semester Ganjil 2024/2025', 5, 'ganjil', '2024/2025', '2024-09-02', '2025-01-17', 1);

INSERT IGNORE INTO courses (id, user_id, semester_id, kode_mk, nama_mk, nama_dosen, sks, warna_hex) VALUES
(1, 1, 1, 'IF3024', 'Pemrograman Android', 'Dr. Ir. Budi Raharjo, M.T.', 4, '#2563EB'),
(2, 1, 1, 'IF2011', 'Basis Data',          'Dr. Siti Aminah, M.Kom.',    3, '#4F46E5'),
(3, 1, 1, 'IF4032', 'Data Mining',         'Prof. Hendra Wijaya, Ph.D.', 3, '#DC2626'),
(4, 1, 1, 'IF2014', 'Sistem Operasi',      'Ahmad Fauzi, M.T.',          3, '#0EA5E9'),
(5, 1, 1, 'IF3110', 'Sistem Cerdas & AI',  'Dr. Rina Kusuma, M.Sc.',     3, '#10B981');

INSERT IGNORE INTO task_categories (id, nama, deskripsi, warna_hex, ikon) VALUES
(1, 'Praktikum & Proyek', 'Tugas praktikum laboratorium atau proyek akhir mata kuliah', '#10B981', 'folder'),
(2, 'Laporan',            'Laporan praktikum, analisis, atau studi kasus',              '#3B82F6', 'file-text'),
(3, 'Tugas Harian',       'Latihan soal mingguan atau tugas individu rutin',            '#F59E0B', 'edit'),
(4, 'Kuis & Ujian',       'Persiapan kuis, UTS, maupun UAS',                            '#EF4444', 'award');

INSERT IGNORE INTO tasks (
  id, user_id, semester_id, course_id, category_id,
  judul, deskripsi, tanggal_rilis, deadline_at,
  prioritas, status, bobot_nilai, is_reminder_aktif, completed_at
) VALUES
(
  1, 1, 1, 1, 1,
  'Proyek Akhir Aplikasi Mobile',
  'Buatlah aplikasi mobile berbasis Android menggunakan Kotlin dan XML/Jetpack Compose. Fitur wajib meliputi autentikasi, room database lokal, dan navigasi bottom bar. Kumpulkan source code via GitHub repo dan sertakan video demo berdurasi maksimal 5 menit.',
  '2024-10-20', '2024-10-29 23:59:00',
  'tinggi', 'sedang_dikerjakan', 30.00, 1, NULL
),
(
  2, 1, 1, 2, 2,
  'Laporan Normalisasi Database',
  'Normalisasi 1NF sampai 3NF skema toko ritel online lengkap dengan diagram relasi.',
  '2024-10-22', '2024-10-31 17:00:00',
  'sedang', 'belum_dimulai', 15.00, 1, NULL
),
(
  3, 1, 1, 3, 2,
  'Analisis Clustering Kasus E-Commerce',
  'Eksperimen klasterisasi dataset pelanggan mall menggunakan algoritma K-Means.',
  '2024-10-24', '2024-11-01 23:59:00',
  'tinggi', 'sedang_dikerjakan', 20.00, 1, NULL
),
(
  4, 1, 1, 4, 1,
  'Simulasi Penjadwalan CPU Round Robin',
  'Implementasi simulasi algoritma penjadwalan CPU Round Robin beserta perhitungan waiting time.',
  '2024-10-25', '2024-11-05 23:59:00',
  'sedang', 'belum_dimulai', 15.00, 1, NULL
),
(
  5, 1, 1, 2, 3,
  'Desain ERD Toko Buku Online',
  'Membuat Entity Relationship Diagram untuk sistem transaksi toko buku online.',
  '2024-10-18', '2024-10-25 23:59:00',
  'rendah', 'selesai', 10.00, 1, '2024-10-24 20:15:00'
);

INSERT IGNORE INTO subtasks (id, task_id, judul, status, urutan, completed_at) VALUES
(1, 1, 'Desain mockup UI Figma',                       'selesai',           1, '2024-10-22 14:00:00'),
(2, 1, 'Setup repository GitHub dan project base',     'selesai',           2, '2024-10-23 19:30:00'),
(3, 1, 'Implementasi Room Database & ViewModel',       'sedang_dikerjakan', 3, NULL),
(4, 1, 'Uji coba APK di emulator dan device fisik',    'belum_dimulai',     4, NULL);

INSERT IGNORE INTO task_attachments (id, task_id, tipe, nama_tampilan, url_atau_path, mime_type) VALUES
(1, 1, 'link', 'github.com/org/repo-template', 'https://github.com/org/repo-template', NULL),
(2, 1, 'file', 'Pedoman_Proyek_2024.pdf',      '/uploads/tasks/1/Pedoman_Proyek_2024.pdf', 'application/pdf');

INSERT IGNORE INTO user_integrations (id, user_id, provider, is_terhubung, akun_email, terakhir_sinkron_at) VALUES
(1, 1, 'google_calendar', 1, 'bagus.pratama@ui.ac.id', '2024-10-28 08:00:00'),
(2, 1, 'google_drive',    1, 'bagus.pratama@ui.ac.id', '2024-10-28 06:00:00');

INSERT IGNORE INTO course_modules (id, course_id, judul, deskripsi, urutan) VALUES
(1, 5, 'Sistem Cerdas & AI - Pengantar', 'Materi dasar agen cerdas, pencarian heuristik, dan machine learning.', 1);

INSERT IGNORE INTO study_tips (id, konten, tanggal_tampil, is_aktif) VALUES
(1, 'Cicil tugas sulit dari sekarang, jangan tunggu sistem kebut semalam agar tidurmu tetap terjaga dan hasil maksimal.', '2024-10-28', 1);
