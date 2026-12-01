-- ============================================================================
-- Student Task Manager - MySQL Database Schema & Initial Seed Data
-- ============================================================================

CREATE DATABASE IF NOT EXISTS `student_task_manager`
  CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;

USE `student_task_manager`;

-- ----------------------------------------------------------------------------
-- 1. Tabel users (Profil Mahasiswa)
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `users` (
  `id` INT AUTO_INCREMENT PRIMARY KEY,
  `name` VARCHAR(120) NOT NULL,
  `major` VARCHAR(120) NOT NULL,
  `university` VARCHAR(150) NOT NULL,
  `nim` VARCHAR(50) NOT NULL UNIQUE,
  `semester` VARCHAR(50) NOT NULL DEFAULT 'Semester 5',
  `is_active` TINYINT(1) NOT NULL DEFAULT 1,
  `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ----------------------------------------------------------------------------
-- 2. Tabel app_preferences (Pengaturan Aplikasi per Mahasiswa)
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `app_preferences` (
  `user_id` INT PRIMARY KEY,
  `deadline_reminder` TINYINT(1) NOT NULL DEFAULT 1,
  `daily_summary` TINYINT(1) NOT NULL DEFAULT 1,
  `reminder_interval` VARCHAR(60) NOT NULL DEFAULT '1 Hari Sebelumnya',
  `theme_mode` TINYINT NOT NULL DEFAULT 0 COMMENT '0=LIGHT, 1=DARK, 2=SYSTEM',
  `google_calendar_synced` TINYINT(1) NOT NULL DEFAULT 1,
  `updated_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  CONSTRAINT `fk_preferences_user`
    FOREIGN KEY (`user_id`) REFERENCES `users` (`id`)
    ON DELETE CASCADE
    ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ----------------------------------------------------------------------------
-- 3. Tabel courses (Daftar Mata Kuliah)
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `courses` (
  `code` VARCHAR(20) PRIMARY KEY,
  `name` VARCHAR(120) NOT NULL,
  `lecturer` VARCHAR(150) NOT NULL,
  `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ----------------------------------------------------------------------------
-- 4. Tabel tasks (Daftar Tugas Kuliah)
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `tasks` (
  `id` VARCHAR(64) PRIMARY KEY,
  `user_id` INT NOT NULL DEFAULT 1,
  `title` VARCHAR(200) NOT NULL,
  `course_code` VARCHAR(20) NOT NULL,
  `course_name` VARCHAR(120) NOT NULL,
  `semester_label` VARCHAR(50) NOT NULL DEFAULT 'Semester 5',
  `lecturer` VARCHAR(150) NOT NULL DEFAULT '',
  `description` TEXT NOT NULL,
  `due_date` DATE NOT NULL,
  `due_time` VARCHAR(10) NOT NULL DEFAULT '23:59',
  `created_date` DATE NOT NULL,
  `category` VARCHAR(80) NOT NULL DEFAULT 'Praktikum & Proyek',
  `weight_label` VARCHAR(80) NOT NULL DEFAULT 'Bobot: 20% Nilai',
  `priority` ENUM('LOW', 'MEDIUM', 'HIGH') NOT NULL DEFAULT 'MEDIUM',
  `status` ENUM('NOT_STARTED', 'IN_PROGRESS', 'COMPLETED') NOT NULL DEFAULT 'NOT_STARTED',
  `reminder_enabled` TINYINT(1) NOT NULL DEFAULT 1,
  `repo_link` VARCHAR(255) NOT NULL DEFAULT '',
  `attachment_name` VARCHAR(255) NOT NULL DEFAULT '',
  `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  INDEX `idx_tasks_user_due` (`user_id`, `due_date`),
  INDEX `idx_tasks_status` (`status`),
  INDEX `idx_tasks_priority` (`priority`),
  INDEX `idx_tasks_course_code` (`course_code`),
  CONSTRAINT `fk_tasks_user`
    FOREIGN KEY (`user_id`) REFERENCES `users` (`id`)
    ON DELETE CASCADE
    ON UPDATE CASCADE,
  CONSTRAINT `fk_tasks_course`
    FOREIGN KEY (`course_code`) REFERENCES `courses` (`code`)
    ON DELETE RESTRICT
    ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ----------------------------------------------------------------------------
-- 5. Tabel sub_tasks (Daftar Subtugas)
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `sub_tasks` (
  `id` VARCHAR(64) PRIMARY KEY,
  `task_id` VARCHAR(64) NOT NULL,
  `title` VARCHAR(200) NOT NULL,
  `is_completed` TINYINT(1) NOT NULL DEFAULT 0,
  `in_progress` TINYINT(1) NOT NULL DEFAULT 0,
  `sort_order` INT NOT NULL DEFAULT 0,
  `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  INDEX `idx_subtasks_task_order` (`task_id`, `sort_order`),
  CONSTRAINT `fk_subtasks_task`
    FOREIGN KEY (`task_id`) REFERENCES `tasks` (`id`)
    ON DELETE CASCADE
    ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ============================================================================
-- Seed Data Awal (Idempotent: menggunakan INSERT IGNORE)
-- ============================================================================

INSERT IGNORE INTO `users` (`id`, `name`, `major`, `university`, `nim`, `semester`, `is_active`)
VALUES (1, 'Bagus Pratama', 'Teknik Informatika', 'Universitas Indonesia', '2106012345', 'Semester 5', 1);

INSERT IGNORE INTO `app_preferences` (
  `user_id`, `deadline_reminder`, `daily_summary`, `reminder_interval`, `theme_mode`, `google_calendar_synced`
) VALUES (1, 1, 1, '1 Hari Sebelumnya', 0, 1);

INSERT IGNORE INTO `courses` (`code`, `name`, `lecturer`) VALUES
  ('IF3024', 'Pemrograman Android', 'Dr. Ir. Budi Raharjo, M.T.'),
  ('IF2011', 'Basis Data', 'Prof. Dr. Rina Kusuma, M.Kom.'),
  ('IF4032', 'Data Mining', 'Dr. Hendra Wijaya, M.Sc.'),
  ('IF2014', 'Sistem Operasi', 'Ir. Agus Santoso, M.T.'),
  ('IF3170', 'Sistem Cerdas & AI', 'Dr. Sari Wulandari, M.Kom.'),
  ('IF3018', 'Jaringan Komputer', 'Dimas Pratama, S.Kom., M.T.');

INSERT IGNORE INTO `tasks` (
  `id`, `user_id`, `title`, `course_code`, `course_name`, `semester_label`,
  `lecturer`, `description`, `due_date`, `due_time`, `created_date`,
  `category`, `weight_label`, `priority`, `status`, `reminder_enabled`,
  `repo_link`, `attachment_name`
) VALUES
  (
    'task-1', 1, 'Proyek Akhir Aplikasi Mobile', 'IF3024', 'Pemrograman Android', 'Semester 5',
    'Dr. Ir. Budi Raharjo, M.T.',
    'Buatlah aplikasi mobile berbasis Android menggunakan Kotlin dan XML/Jetpack Compose. Fitur wajib meliputi autentikasi, integrasi database MySQL melalui REST API, dan navigasi bottom bar. Kumpulkan source code via GitHub repo dan sertakan video demo berdurasi maksimal 5 menit.',
    DATE_ADD(CURDATE(), INTERVAL 1 DAY), '23:59', DATE_SUB(CURDATE(), INTERVAL 8 DAY),
    'Praktikum & Proyek', 'Bobot: 30% Nilai', 'HIGH', 'IN_PROGRESS', 1,
    'github.com/org/repo-template', 'Pedoman_Proyek_2024.pdf'
  ),
  (
    'task-2', 1, 'Laporan Normalisasi Database', 'IF2011', 'Basis Data', 'Semester 5',
    'Prof. Dr. Rina Kusuma, M.Kom.',
    'Normalisasi 1NF sampai 3NF skema toko ritel online beserta diagram ketergantungan fungsional dan skrip DDL SQL lengkap.',
    DATE_ADD(CURDATE(), INTERVAL 3 DAY), '17:00', DATE_SUB(CURDATE(), INTERVAL 5 DAY),
    'Tugas Individu', 'Bobot: 15% Nilai', 'MEDIUM', 'NOT_STARTED', 1,
    '', 'Studi_Kasus_Ritel_3NF.pdf'
  ),
  (
    'task-3', 1, 'Implementasi Algoritma K-Means', 'IF4032', 'Data Mining', 'Semester 5',
    'Dr. Hendra Wijaya, M.Sc.',
    'Eksperimen klasterisasi dataset pelanggan mall menggunakan Python (scikit-learn) dengan evaluasi Elbow Method dan Silhouette Score.',
    DATE_ADD(CURDATE(), INTERVAL 4 DAY), '23:59', DATE_SUB(CURDATE(), INTERVAL 6 DAY),
    'Analisis Data', 'Bobot: 20% Nilai', 'HIGH', 'IN_PROGRESS', 1,
    'github.com/org/kmeans-mall-customer', 'Mall_Customers.csv'
  ),
  (
    'task-4', 1, 'Simulasi Penjadwalan CPU Round Robin', 'IF2014', 'Sistem Operasi', 'Semester 5',
    'Ir. Agus Santoso, M.T.',
    'Buat simulasi perhitungan Average Waiting Time dan Turnaround Time untuk algoritma Round Robin dengan variasi quantum time 2ms dan 4ms.',
    DATE_ADD(CURDATE(), INTERVAL 6 DAY), '21:00', DATE_SUB(CURDATE(), INTERVAL 3 DAY),
    'Praktikum Lab', 'Bobot: 15% Nilai', 'MEDIUM', 'NOT_STARTED', 1,
    '', ''
  ),
  (
    'task-5', 1, 'Analisis Clustering Kasus E-Commerce', 'IF4032', 'Data Mining', 'Semester 5',
    'Dr. Hendra Wijaya, M.Sc.',
    'Segmentasi perilaku transaksi pengguna e-commerce dengan pendekatan RFM (Recency, Frequency, Monetary) dan presentasi slide.',
    DATE_ADD(CURDATE(), INTERVAL 9 DAY), '23:59', DATE_SUB(CURDATE(), INTERVAL 2 DAY),
    'Tugas Kelompok', 'Bobot: 20% Nilai', 'LOW', 'NOT_STARTED', 0,
    '', ''
  ),
  (
    'task-6', 1, 'Desain ERD Toko Buku Online', 'IF2011', 'Basis Data', 'Semester 5',
    'Prof. Dr. Rina Kusuma, M.Kom.',
    'Perancangan Entity Relationship Diagram (ERD) lengkap dengan kardinalitas, primary key, foreign key, dan kamus data sistem toko buku online.',
    DATE_SUB(CURDATE(), INTERVAL 3 DAY), '23:59', DATE_SUB(CURDATE(), INTERVAL 12 DAY),
    'Tugas Individu', 'Bobot: 10% Nilai', 'LOW', 'COMPLETED', 0,
    '', 'ERD_TokoBuku_Final.pdf'
  ),
  (
    'task-7', 1, 'Ringkasan Arsitektur Neural Network', 'IF3170', 'Sistem Cerdas & AI', 'Semester 5',
    'Dr. Sari Wulandari, M.Kom.',
    'Resume perbandingan MLP, CNN, dan Transformer beserta studi kasus klasifikasi citra medis.',
    DATE_SUB(CURDATE(), INTERVAL 5 DAY), '18:00', DATE_SUB(CURDATE(), INTERVAL 14 DAY),
    'Review Jurnal', 'Bobot: 10% Nilai', 'MEDIUM', 'COMPLETED', 0,
    '', ''
  ),
  (
    'task-8', 1, 'Konfigurasi Routing OSPF Cisco Packet Tracer', 'IF3018', 'Jaringan Komputer', 'Semester 5',
    'Dimas Pratama, S.Kom., M.T.',
    'Membangun topologi 4 router multi-area OSPF serta dokumentasi hasil uji ping dan traceroute antar subnet.',
    DATE_SUB(CURDATE(), INTERVAL 2 DAY), '20:00', DATE_SUB(CURDATE(), INTERVAL 10 DAY),
    'Praktikum Lab', 'Bobot: 15% Nilai', 'MEDIUM', 'COMPLETED', 0,
    '', ''
  );

INSERT IGNORE INTO `sub_tasks` (`id`, `task_id`, `title`, `is_completed`, `in_progress`, `sort_order`) VALUES
  ('sub-1', 'task-1', 'Desain mockup UI Figma', 1, 0, 1),
  ('sub-2', 'task-1', 'Setup repository GitHub dan project base', 1, 0, 2),
  ('sub-3', 'task-1', 'Implementasi Backend API & Database MySQL', 0, 1, 3),
  ('sub-4', 'task-1', 'Uji coba APK di emulator dan device fisik', 0, 0, 4),
  ('sub-2-1', 'task-2', 'Identifikasi atribut unnormalized', 0, 0, 1),
  ('sub-2-2', 'task-2', 'Transformasi 1NF, 2NF, dan 3NF', 0, 0, 2),
  ('sub-2-3', 'task-2', 'Susun laporan PDF & ekspor SQL', 0, 0, 3),
  ('sub-3-1', 'task-3', 'Exploratory Data Analysis & Preprocessing', 1, 0, 1),
  ('sub-3-2', 'task-3', 'Tuning jumlah klaster (Elbow Method)', 1, 0, 2),
  ('sub-3-3', 'task-3', 'Visualisasi hasil & analisis insight', 0, 1, 3),
  ('sub-4-1', 'task-4', 'Implementasi antrean proses', 0, 0, 1),
  ('sub-4-2', 'task-4', 'Generate Gantt Chart & perbandingan metrik', 0, 0, 2),
  ('sub-6-1', 'task-6', 'Identifikasi entitas dan relasi', 1, 0, 1),
  ('sub-6-2', 'task-6', 'Validasi relasi many-to-many', 1, 0, 2);
