<?php

namespace app\controllers;

use app\config\Database;
use app\config\Helper;

/**
 * Mengelola endpoint status server, data awal aplikasi, mata kuliah, profil mahasiswa, dan pengaturan.
 */
class MetaController
{
    private $pdo;
    private $userId = 1;

    /**
     * Membuka koneksi database melalui kelas Database.
     */
    public function __construct()
    {
        $this->pdo = Database::getConnection();
    }

    /**
     * Mengecek apakah server PHP dan koneksi database MySQL aktif (GET /health).
     */
    public function healthCheck()
    {
        $query = "SELECT 1";
        $stmt = $this->pdo->prepare($query);
        $stmt->execute();

        Helper::kirim([
            'status' => 'ok',
            'database' => $_ENV['DB_NAME'] ?? 'student_task_manager',
            'waktu' => date('Y-m-d H:i:s'),
        ]);
    }

    /**
     * Mengambil seluruh data awal aplikasi dalam satu request (GET /bootstrap).
     */
    public function getBootstrapData()
    {
        $profile = $this->ambilProfile();
        $preferences = $this->ambilPreferences();
        $courses = $this->ambilCourses();

        $query = "SELECT * FROM v_dashboard_summary WHERE user_id = ? LIMIT 1";
        $stmt = $this->pdo->prepare($query);
        $stmt->execute([$this->userId]);
        $summary = $stmt->fetch() ?: [];

        $query = "SELECT id, nama, deskripsi, warna_hex, ikon FROM task_categories ORDER BY id ASC";
        $stmt = $this->pdo->prepare($query);
        $stmt->execute();
        $categories = $stmt->fetchAll();

        $query = "SELECT id, konten, tanggal_tampil FROM study_tips WHERE is_aktif = 1 ORDER BY id DESC LIMIT 1";
        $stmt = $this->pdo->prepare($query);
        $stmt->execute();
        $studyTip = $stmt->fetch() ?: null;

        $query = "SELECT id, task_id, tipe, judul, pesan, is_dibaca, created_at
                  FROM notifications WHERE user_id = ? ORDER BY created_at DESC LIMIT 10";
        $stmt = $this->pdo->prepare($query);
        $stmt->execute([$this->userId]);
        $notifications = $stmt->fetchAll();

        $taskController = new TaskController();
        $tasks = $taskController->ambilSemuaTugas($_GET);

        Helper::kirim([
            'profile' => $profile,
            'preferences' => $preferences,
            'summary' => $summary,
            'courses' => $courses,
            'categories' => $categories,
            'tasks' => $tasks,
            'study_tip' => $studyTip,
            'notifications' => $notifications,
        ]);
    }

    /**
     * Mengambil daftar mata kuliah mahasiswa pada semester aktif (GET /courses).
     */
    public function listCourses()
    {
        Helper::kirim($this->ambilCourses());
    }

    /**
     * Menambahkan mata kuliah baru ke semester aktif user (POST /courses).
     */
    public function createCourse()
    {
        $in = Helper::bacaBody();
        $kodeMk = trim($in['kode_mk'] ?? '');
        $namaMk = trim($in['nama_mk'] ?? '');
        $namaDosen = trim($in['nama_dosen'] ?? '');
        $sks = (int) ($in['sks'] ?? 3);
        $warnaHex = trim($in['warna_hex'] ?? '#2563EB');

        if ($kodeMk === '' || $namaMk === '') {
            Helper::kirim(['pesan' => 'kode_mk dan nama_mk wajib diisi'], 400);
        }

        // Ambil semester aktif user
        $query = "SELECT id FROM semesters WHERE user_id = ? ORDER BY is_aktif DESC, id DESC LIMIT 1";
        $stmt = $this->pdo->prepare($query);
        $stmt->execute([$this->userId]);
        $semesterId = (int) $stmt->fetchColumn();

        // Cegah kode mata kuliah ganda pada semester yang sama
        $query = "SELECT id FROM courses WHERE semester_id = ? AND kode_mk = ? LIMIT 1";
        $stmt = $this->pdo->prepare($query);
        $stmt->execute([$semesterId, $kodeMk]);
        if ($stmt->fetchColumn()) {
            Helper::kirim(['pesan' => 'Kode mata kuliah sudah terdaftar'], 400);
        }

        $query = "INSERT INTO courses (user_id, semester_id, kode_mk, nama_mk, nama_dosen, sks, warna_hex)
                  VALUES (?, ?, ?, ?, ?, ?, ?)";
        $stmt = $this->pdo->prepare($query);
        $stmt->execute([$this->userId, $semesterId, $kodeMk, $namaMk, $namaDosen ?: null, $sks, $warnaHex]);

        $idBaru = (int) $this->pdo->lastInsertId();
        $query = "SELECT id, user_id, semester_id, kode_mk, nama_mk, nama_dosen, sks, warna_hex FROM courses WHERE id = ?";
        $stmt = $this->pdo->prepare($query);
        $stmt->execute([$idBaru]);

        Helper::kirim($stmt->fetch(), 201);
    }

    /**
     * Mengambil profil mahasiswa yang sedang aktif (GET /profile).
     */
    public function getProfile()
    {
        Helper::kirim($this->ambilProfile());
    }

    /**
     * Memperbarui data profil mahasiswa (PUT /profile).
     */
    public function updateProfile()
    {
        $in = Helper::bacaBody();
        $lama = $this->ambilProfile();

        $nim = trim($in['nim'] ?? $lama['nim']);
        $nama = trim($in['nama_lengkap'] ?? $lama['nama_lengkap']);
        $email = trim($in['email'] ?? $lama['email']);
        $prodi = trim($in['program_studi'] ?? $lama['program_studi']);
        $kampus = trim($in['universitas'] ?? $lama['universitas']);
        $semester = (int) ($in['semester_saat_ini'] ?? $lama['semester_saat_ini']);
        $status = trim($in['status_akademik'] ?? $lama['status_akademik']);

        if ($nim === '' || $nama === '' || $email === '' || $prodi === '' || $kampus === '') {
            Helper::kirim(['pesan' => 'Data profil tidak boleh kosong'], 400);
        }

        $query = "UPDATE users
                  SET nim = ?, nama_lengkap = ?, email = ?, program_studi = ?, universitas = ?, semester_saat_ini = ?, status_akademik = ?
                  WHERE id = ?";
        $stmt = $this->pdo->prepare($query);
        $stmt->execute([$nim, $nama, $email, $prodi, $kampus, $semester, $status, $this->userId]);

        Helper::kirim($this->ambilProfile());
    }

    /**
     * Mengambil preferensi notifikasi dan tema aplikasi (GET /preferences).
     */
    public function getPreferences()
    {
        Helper::kirim($this->ambilPreferences());
    }

    /**
     * Memperbarui preferensi notifikasi dan tema aplikasi (PUT /preferences).
     */
    public function updatePreferences()
    {
        $in = Helper::bacaBody();
        $lama = $this->ambilPreferences();

        $notifDeadline = isset($in['notif_deadline_aktif']) ? (int) $in['notif_deadline_aktif'] : (int) $lama['notif_deadline_aktif'];
        $notifHarian = isset($in['notif_ringkasan_harian_aktif']) ? (int) $in['notif_ringkasan_harian_aktif'] : (int) $lama['notif_ringkasan_harian_aktif'];
        $waktuHarian = trim($in['waktu_ringkasan_harian'] ?? $lama['waktu_ringkasan_harian']);
        $interval = (int) ($in['interval_pengingat_menit'] ?? $lama['interval_pengingat_menit']);
        $tema = trim($in['tema'] ?? $lama['tema']);

        if (!in_array($tema, ['terang', 'gelap', 'sistem'])) {
            Helper::kirim(['pesan' => 'tema harus terang, gelap, atau sistem'], 400);
        }

        $query = "UPDATE user_settings
                  SET notif_deadline_aktif = ?, notif_ringkasan_harian_aktif = ?, waktu_ringkasan_harian = ?, interval_pengingat_menit = ?, tema = ?
                  WHERE user_id = ?";
        $stmt = $this->pdo->prepare($query);
        $stmt->execute([$notifDeadline, $notifHarian, $waktuHarian, $interval, $tema, $this->userId]);

        if (isset($in['google_calendar_synced'])) {
            $synced = $in['google_calendar_synced'] ? 1 : 0;
            $stmt = $this->pdo->prepare(
                "INSERT INTO user_integrations (user_id, provider, is_terhubung, akun_email, terakhir_sinkron_at)
                 VALUES (?, 'google_calendar', ?, (SELECT email FROM users WHERE id = ? LIMIT 1), NOW())
                 ON DUPLICATE KEY UPDATE is_terhubung = VALUES(is_terhubung), terakhir_sinkron_at = NOW()"
            );
            $stmt->execute([$this->userId, $synced, $this->userId]);
        }

        Helper::kirim($this->ambilPreferences());
    }

    /**
     * Mengambil daftar mata kuliah milik user dari tabel courses.
     */
    private function ambilCourses()
    {
        $query = "SELECT id, user_id, semester_id, kode_mk, nama_mk, nama_dosen, sks, warna_hex
                  FROM courses WHERE user_id = ? ORDER BY id ASC";
        $stmt = $this->pdo->prepare($query);
        $stmt->execute([$this->userId]);
        return $stmt->fetchAll();
    }

    /**
     * Mengambil satu baris profil user dari tabel users.
     */
    private function ambilProfile()
    {
        $query = "SELECT id, nim, nama_lengkap, email, program_studi, universitas, semester_saat_ini, status_akademik
                  FROM users WHERE id = ? LIMIT 1";
        $stmt = $this->pdo->prepare($query);
        $stmt->execute([$this->userId]);
        $user = $stmt->fetch();

        if (!$user) {
            Helper::kirim(['pesan' => 'Profil tidak ditemukan'], 404);
        }
        return $user;
    }

    /**
     * Mengambil pengaturan user dari tabel user_settings.
     */
    private function ambilPreferences()
    {
        $query = "SELECT us.user_id, us.notif_deadline_aktif, us.notif_ringkasan_harian_aktif,
                         us.waktu_ringkasan_harian, us.interval_pengingat_menit, us.tema,
                         COALESCE(ui.is_terhubung, 1) AS google_calendar_synced
                  FROM user_settings us
                  LEFT JOIN user_integrations ui
                    ON ui.user_id = us.user_id AND ui.provider = 'google_calendar'
                  WHERE us.user_id = ? LIMIT 1";
        $stmt = $this->pdo->prepare($query);
        $stmt->execute([$this->userId]);
        $settings = $stmt->fetch();

        if (!$settings) {
            Helper::kirim(['pesan' => 'Pengaturan tidak ditemukan'], 404);
        }
        $settings['user_id'] = (int) $settings['user_id'];
        $settings['notif_deadline_aktif'] = (int) $settings['notif_deadline_aktif'];
        $settings['notif_ringkasan_harian_aktif'] = (int) $settings['notif_ringkasan_harian_aktif'];
        $settings['interval_pengingat_menit'] = (int) $settings['interval_pengingat_menit'];
        $settings['google_calendar_synced'] = (int) $settings['google_calendar_synced'];
        return $settings;
    }
}
