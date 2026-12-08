<?php

namespace app\controllers;

use app\config\Database;
use app\config\Helper;
use Throwable;

/**
 * Mengelola autentikasi pengguna (login, register, profil aktif, dan logout).
 */
class AuthController
{
    private $pdo;

    /**
     * Membuka koneksi database melalui kelas Database.
     */
    public function __construct()
    {
        $this->pdo = Database::getConnection();
    }

    /**
     * Memverifikasi username/email dan password lalu mengembalikan token Bearer (POST /auth/login).
     */
    public function login()
    {
        $in = Helper::bacaBody();
        $identifier = trim($in['username'] ?? $in['identifier'] ?? $in['email'] ?? '');
        $password = (string) ($in['password'] ?? '');

        if ($identifier === '' || $password === '') {
            Helper::kirim(['pesan' => 'Username dan password wajib diisi'], 400);
        }

        $stmt = $this->pdo->prepare(
            "SELECT id, username, nim, nama_lengkap, email, password_hash, program_studi, universitas, semester_saat_ini, status_akademik
             FROM users
             WHERE username = ? OR email = ?
             LIMIT 1"
        );
        $stmt->execute([$identifier, $identifier]);
        $user = $stmt->fetch();

        if (!$user || !password_verify($password, $user['password_hash'])) {
            Helper::kirim(['pesan' => 'Username atau password salah'], 401);
        }

        $token = bin2hex(random_bytes(32));
        $update = $this->pdo->prepare("UPDATE users SET api_token = ? WHERE id = ?");
        $update->execute([$token, $user['id']]);

        unset($user['password_hash']);
        $user['id'] = (int) $user['id'];
        $user['semester_saat_ini'] = (int) $user['semester_saat_ini'];

        Helper::kirim([
            'pesan' => 'Login berhasil',
            'token' => $token,
            'user' => $user,
        ]);
    }

    /**
     * Mendaftarkan akun mahasiswa baru beserta semester aktif dan mata kuliah awal (POST /auth/register).
     */
    public function register()
    {
        $in = Helper::bacaBody();

        $username = trim($in['username'] ?? '');
        $nama = trim($in['nama_lengkap'] ?? '');
        $email = trim($in['email'] ?? '');
        $password = (string) ($in['password'] ?? '');
        $nim = trim($in['nim'] ?? '');
        $prodi = trim($in['program_studi'] ?? '');
        $kampus = trim($in['universitas'] ?? '');
        $semester = (int) ($in['semester_saat_ini'] ?? 1);

        if ($username === '' || mb_strlen($username) < 3 || mb_strlen($username) > 50 || !preg_match('/^[a-zA-Z0-9._-]+$/', $username)) {
            Helper::kirim(['pesan' => 'Username wajib 3-50 karakter (huruf, angka, titik, garis bawah, atau tanda hubung)'], 400);
        }
        if ($nama === '' || mb_strlen($nama) > 150) {
            Helper::kirim(['pesan' => 'Nama lengkap wajib diisi (maksimal 150 karakter)'], 400);
        }
        if ($email === '' || !filter_var($email, FILTER_VALIDATE_EMAIL)) {
            Helper::kirim(['pesan' => 'Format email tidak valid'], 400);
        }
        if (mb_strlen($password) < 6) {
            Helper::kirim(['pesan' => 'Password minimal 6 karakter'], 400);
        }

        $prodi = $prodi !== '' ? $prodi : 'Teknik Informatika';
        $kampus = $kampus !== '' ? $kampus : 'Universitas Indonesia';
        $semester = max(1, min(14, $semester));

        $cekUsername = $this->pdo->prepare("SELECT id FROM users WHERE username = ? LIMIT 1");
        $cekUsername->execute([$username]);
        if ($cekUsername->fetchColumn()) {
            Helper::kirim(['pesan' => 'Username sudah digunakan'], 409);
        }

        $cekEmail = $this->pdo->prepare("SELECT id FROM users WHERE email = ? LIMIT 1");
        $cekEmail->execute([$email]);
        if ($cekEmail->fetchColumn()) {
            Helper::kirim(['pesan' => 'Email sudah terdaftar'], 409);
        }

        if ($nim !== '') {
            $cekNim = $this->pdo->prepare("SELECT id FROM users WHERE nim = ? LIMIT 1");
            $cekNim->execute([$nim]);
            if ($cekNim->fetchColumn()) {
                Helper::kirim(['pesan' => 'NIM sudah terdaftar'], 409);
            }
        } else {
            $nim = 'NIM' . date('YmdHis') . random_int(10, 99);
        }

        $passwordHash = password_hash($password, PASSWORD_BCRYPT);
        $token = bin2hex(random_bytes(32));

        try {
            $this->pdo->beginTransaction();

            $stmtUser = $this->pdo->prepare(
                "INSERT INTO users (username, nim, nama_lengkap, email, password_hash, program_studi, universitas, semester_saat_ini, status_akademik, api_token)
                 VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'aktif', ?)"
            );
            $stmtUser->execute([$username, $nim, $nama, $email, $passwordHash, $prodi, $kampus, $semester, $token]);
            $userId = (int) $this->pdo->lastInsertId();

            $jenisSemester = ($semester % 2 === 1) ? 'ganjil' : 'genap';
            $namaSemester = 'Semester ' . ucfirst($jenisSemester) . ' 2025/2026';
            $stmtSem = $this->pdo->prepare(
                "INSERT INTO semesters (user_id, nama, nomor_semester, jenis, tahun_ajaran, tanggal_mulai, tanggal_selesai, is_aktif)
                 VALUES (?, ?, ?, ?, '2025/2026', CURDATE(), DATE_ADD(CURDATE(), INTERVAL 150 DAY), 1)"
            );
            $stmtSem->execute([$userId, $namaSemester, $semester, $jenisSemester]);
            $semesterId = (int) $this->pdo->lastInsertId();

            $defaultCourses = [
                ['IF3024', 'Pemrograman Android', 'Dr. Ir. Budi Raharjo, M.T.', 4, '#2563EB'],
                ['IF2011', 'Basis Data', 'Dr. Siti Aminah, M.Kom.', 3, '#4F46E5'],
                ['IF4032', 'Data Mining', 'Prof. Hendra Wijaya, Ph.D.', 3, '#DC2626'],
                ['IF2014', 'Sistem Operasi', 'Ahmad Fauzi, M.T.', 3, '#0EA5E9'],
                ['IF3110', 'Sistem Cerdas & AI', 'Dr. Rina Kusuma, M.Sc.', 3, '#10B981'],
            ];
            $stmtCourse = $this->pdo->prepare(
                "INSERT INTO courses (user_id, semester_id, kode_mk, nama_mk, nama_dosen, sks, warna_hex)
                 VALUES (?, ?, ?, ?, ?, ?, ?)"
            );
            foreach ($defaultCourses as $course) {
                $stmtCourse->execute([$userId, $semesterId, $course[0], $course[1], $course[2], $course[3], $course[4]]);
            }

            $this->pdo->commit();
        } catch (Throwable $e) {
            if ($this->pdo->inTransaction()) {
                $this->pdo->rollBack();
            }
            error_log($e->getMessage());
            Helper::error500('Gagal mendaftarkan akun');
        }

        $stmtProfile = $this->pdo->prepare(
            "SELECT id, username, nim, nama_lengkap, email, program_studi, universitas, semester_saat_ini, status_akademik
             FROM users WHERE id = ? LIMIT 1"
        );
        $stmtProfile->execute([$userId]);
        $user = $stmtProfile->fetch();
        $user['id'] = (int) $user['id'];
        $user['semester_saat_ini'] = (int) $user['semester_saat_ini'];

        Helper::kirim([
            'pesan' => 'Registrasi berhasil',
            'token' => $token,
            'user' => $user,
        ], 201);
    }

    /**
     * Mengembalikan profil user yang sedang login berdasarkan Bearer token (GET /auth/me).
     */
    public function me()
    {
        $userId = Helper::resolveUserId($this->pdo, true);
        $stmt = $this->pdo->prepare(
            "SELECT id, username, nim, nama_lengkap, email, program_studi, universitas, semester_saat_ini, status_akademik
             FROM users WHERE id = ? LIMIT 1"
        );
        $stmt->execute([$userId]);
        $user = $stmt->fetch();

        if (!$user) {
            Helper::kirim(['pesan' => 'Pengguna tidak ditemukan'], 404);
        }

        $user['id'] = (int) $user['id'];
        $user['semester_saat_ini'] = (int) $user['semester_saat_ini'];
        Helper::kirim($user);
    }

    /**
     * Menghapus api_token sesi aktif pengguna saat logout (POST /auth/logout).
     */
    public function logout()
    {
        $token = Helper::ambilBearerToken();
        if ($token !== null && $token !== '') {
            $stmt = $this->pdo->prepare("UPDATE users SET api_token = NULL WHERE api_token = ?");
            $stmt->execute([$token]);
        }

        Helper::kirim(['pesan' => 'Logout berhasil']);
    }
}
