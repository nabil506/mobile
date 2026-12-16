<?php

namespace app\controllers;

use app\config\Database;
use app\config\Helper;
use Throwable;

/**
 * Mengelola autentikasi pengguna (login, profil aktif, dan logout). Registrasi ditangani oleh RegisterController.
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
