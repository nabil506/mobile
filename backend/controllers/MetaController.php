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
    private $userId = null;

    /**
     * Membuka koneksi database melalui kelas Database.
     * User aktif di-resolve secara lazy lewat uid() agar GET /health
     * tetap bisa tanpa token, sedangkan semua endpoint lain wajib Bearer token.
     */
    public function __construct()
    {
        $this->pdo = Database::getConnection();
    }

    private function uid()
    {
        if ($this->userId === null) {
            $this->userId = Helper::resolveUserId($this->pdo, true);
        }
        return $this->userId;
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
        $stmt->execute([$this->uid()]);
        $summary = $stmt->fetch() ?: [];

        $query = "SELECT id, nama, deskripsi, warna_hex, ikon FROM task_categories ORDER BY id ASC";
        $stmt = $this->pdo->prepare($query);
        $stmt->execute();
        $categories = $stmt->fetchAll();

        $query = "SELECT id, konten, tanggal_tampil FROM study_tips WHERE is_aktif = 1 ORDER BY id DESC LIMIT 1";
        $stmt = $this->pdo->prepare($query);
        $stmt->execute();
        $studyTip = $stmt->fetch() ?: null;

        $query = "SELECT id, user_id, task_id, tipe, judul, pesan, is_dibaca, dijadwalkan_at, terkirim_at, created_at
                  FROM notifications WHERE user_id = ? ORDER BY COALESCE(terkirim_at, created_at) DESC, id DESC LIMIT 20";
        $stmt = $this->pdo->prepare($query);
        $stmt->execute([$this->uid()]);
        $notifications = array_map(static function ($row) {
            $row['id'] = (int) $row['id'];
            $row['user_id'] = (int) $row['user_id'];
            $row['task_id'] = $row['task_id'] !== null ? (int) $row['task_id'] : null;
            $row['is_dibaca'] = (int) $row['is_dibaca'];
            return $row;
        }, $stmt->fetchAll());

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
        $stmt->execute([$this->uid()]);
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
        $stmt->execute([$this->uid(), $semesterId, $kodeMk, $namaMk, $namaDosen ?: null, $sks, $warnaHex]);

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

        if (!in_array($status, ['aktif', 'cuti', 'lulus', 'nonaktif'], true)) {
            Helper::kirim(['pesan' => 'status_akademik harus aktif, cuti, lulus, atau nonaktif'], 400);
        }

        // NIM/email bersifat unik: tolak bila sudah dipakai akun lain (409, bukan 500)
        $stmtCek = $this->pdo->prepare(
            "SELECT id FROM users WHERE (nim = ? OR email = ?) AND id <> ? LIMIT 1"
        );
        $stmtCek->execute([$nim, $email, $this->uid()]);
        if ($stmtCek->fetchColumn()) {
            Helper::kirim(['pesan' => 'NIM atau email sudah terdaftar pada akun lain'], 409);
        }

        $query = "UPDATE users
                  SET nim = ?, nama_lengkap = ?, email = ?, program_studi = ?, universitas = ?, semester_saat_ini = ?, status_akademik = ?
                  WHERE id = ?";
        $stmt = $this->pdo->prepare($query);
        $stmt->execute([$nim, $nama, $email, $prodi, $kampus, $semester, $status, $this->uid()]);

        Helper::kirim($this->ambilProfile());
    }

    /**
     * Mengunggah foto profil pengguna (POST /profile/avatar).
     * Isi file divalidasi dari byte aslinya, lalu disimpan dengan nama acak.
     */
    public function uploadAvatar()
    {
        if (!isset($_FILES['file']) || !is_array($_FILES['file'])) {
            Helper::kirim(['pesan' => 'File foto profil wajib dikirim melalui field multipart "file"'], 400);
        }

        $file = $_FILES['file'];
        $error = (int) ($file['error'] ?? UPLOAD_ERR_NO_FILE);
        if ($error !== UPLOAD_ERR_OK) {
            $pesanError = match ($error) {
                UPLOAD_ERR_INI_SIZE, UPLOAD_ERR_FORM_SIZE => 'Ukuran foto melebihi batas maksimum server',
                UPLOAD_ERR_NO_FILE => 'Foto profil belum dipilih',
                default => 'Gagal menerima file unggahan',
            };
            Helper::kirim(['pesan' => $pesanError], 400);
        }

        $tmpPath = (string) ($file['tmp_name'] ?? '');
        $sizeBytes = (int) ($file['size'] ?? 0);
        if ($tmpPath === '' || !is_uploaded_file($tmpPath)) {
            Helper::kirim(['pesan' => 'Sumber unggahan file tidak valid'], 400);
        }
        if ($sizeBytes <= 0 || $sizeBytes > 5 * 1024 * 1024) {
            Helper::kirim(['pesan' => 'Ukuran foto profil harus antara 1 byte hingga 5 MB'], 400);
        }

        $finfo = finfo_open(FILEINFO_MIME_TYPE);
        $detectedMime = $finfo ? finfo_file($finfo, $tmpPath) : false;
        if ($finfo) {
            finfo_close($finfo);
        }

        $allowedMimes = [
            'image/jpeg' => 'jpg',
            'image/png' => 'png',
            'image/webp' => 'webp',
        ];
        if (!$detectedMime || !isset($allowedMimes[$detectedMime])) {
            Helper::kirim(['pesan' => 'File ditolak: isi file harus berupa gambar JPG, PNG, atau WEBP yang valid'], 400);
        }

        $imageInfo = @getimagesize($tmpPath);
        if ($imageInfo === false || empty($imageInfo[0]) || empty($imageInfo[1])) {
            Helper::kirim(['pesan' => 'File gambar rusak atau tidak valid'], 400);
        }
        if (!in_array((int) ($imageInfo[2] ?? 0), [IMAGETYPE_JPEG, IMAGETYPE_PNG, IMAGETYPE_WEBP], true)) {
            Helper::kirim(['pesan' => 'Format gambar tidak didukung'], 400);
        }

        $ext = $allowedMimes[$detectedMime];
        $randomName = bin2hex(random_bytes(16)) . '.' . $ext;
        $uploadDir = __DIR__ . '/../uploads/avatars';
        if (!is_dir($uploadDir) && !mkdir($uploadDir, 0755, true)) {
            Helper::error500('Gagal menyiapkan folder penyimpanan foto profil');
        }

        $destPath = $uploadDir . DIRECTORY_SEPARATOR . $randomName;
        if (!move_uploaded_file($tmpPath, $destPath)) {
            Helper::error500('Gagal menyimpan foto profil');
        }

        $profilLama = $this->ambilProfile();
        $publicPath = '/uploads/avatars/' . $randomName;
        $stmt = $this->pdo->prepare("UPDATE users SET avatar_url = ? WHERE id = ?");
        $stmt->execute([$publicPath, $this->uid()]);

        // Hapus file avatar lama agar tidak menumpuk di server.
        $oldPath = (string) ($profilLama['avatar_url'] ?? '');
        if (preg_match('#^/uploads/avatars/([a-f0-9]{32}\.(?:jpg|jpeg|png|webp))$#i', $oldPath, $m)) {
            $oldFile = $uploadDir . DIRECTORY_SEPARATOR . $m[1];
            if (is_file($oldFile)) {
                @unlink($oldFile);
            }
        }

        Helper::kirim([
            'pesan' => 'Foto profil berhasil diperbarui',
            'profile' => $this->ambilProfile(),
        ], 201);
    }

    /**
     * Mengirimkan file foto profil berdasarkan parameter ?file= (GET /profile/avatar/file).
     */
    public function serveAvatarFile()
    {
        $this->serveAvatarFileByName((string) ($_GET['file'] ?? ''));
    }

    /**
     * Mengirimkan file avatar dengan validasi nama acak ketat (anti path traversal).
     */
    public function serveAvatarFileByName($filename)
    {
        $filename = basename(trim((string) $filename));
        if (!preg_match('/^[a-f0-9]{32}\.(jpg|jpeg|png|webp)$/i', $filename, $matches)) {
            Helper::kirim(['pesan' => 'Nama file tidak valid'], 400);
        }

        $uploadDir = realpath(__DIR__ . '/../uploads/avatars');
        if ($uploadDir === false) {
            Helper::error404('File tidak ditemukan');
        }

        $fullPath = realpath($uploadDir . DIRECTORY_SEPARATOR . $filename);
        if ($fullPath === false || strpos($fullPath, $uploadDir) !== 0 || !is_file($fullPath)) {
            Helper::error404('File tidak ditemukan');
        }

        $mime = match (strtolower($matches[1])) {
            'png' => 'image/png',
            'webp' => 'image/webp',
            default => 'image/jpeg',
        };

        header('Content-Type: ' . $mime);
        header('Content-Length: ' . filesize($fullPath));
        header('Cache-Control: public, max-age=86400');
        readfile($fullPath);
        exit;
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
        $stmt->execute([$notifDeadline, $notifHarian, $waktuHarian, $interval, $tema, $this->uid()]);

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
        $stmt->execute([$this->uid()]);
        return $stmt->fetchAll();
    }

    /**
     * Mengambil satu baris profil user dari tabel users.
     */
    private function ambilProfile()
    {
        $query = "SELECT id, username, nim, nama_lengkap, email, program_studi, universitas, semester_saat_ini, status_akademik, avatar_url
                  FROM users WHERE id = ? LIMIT 1";
        $stmt = $this->pdo->prepare($query);
        $stmt->execute([$this->uid()]);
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
        $query = "SELECT user_id, notif_deadline_aktif, notif_ringkasan_harian_aktif, waktu_ringkasan_harian, interval_pengingat_menit, tema
                  FROM user_settings WHERE user_id = ? LIMIT 1";
        $stmt = $this->pdo->prepare($query);
        $stmt->execute([$this->uid()]);
        $settings = $stmt->fetch();

        if (!$settings) {
            Helper::kirim(['pesan' => 'Pengaturan tidak ditemukan'], 404);
        }
        return $settings;
    }
}
