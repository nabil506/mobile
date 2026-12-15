<?php

namespace app\config;

/**
 * Kumpulan fungsi bantu untuk respons JSON, pembacaan body request, dan validasi API Key.
 */
class Helper
{
    /**
     * Mengirim respons HTTP berformat JSON lalu menghentikan eksekusi script.
     */
    public static function kirim($data, $status = 200)
    {
        header('Content-Type: application/json; charset=utf-8');
        http_response_code($status);
        echo json_encode($data, JSON_UNESCAPED_UNICODE);
        exit;
    }

    /**
     * Membaca raw body JSON dari php://input (untuk method POST, PUT, dan PATCH).
     */
    public static function bacaBody()
    {
        $raw = file_get_contents('php://input');
        $raw = trim($raw ?: '');

        if ($raw === '') {
            return [];
        }

        $data = json_decode($raw, true);
        if (!is_array($data)) {
            self::kirim(['pesan' => 'Body JSON tidak valid'], 400);
        }

        return $data;
    }

    /**
     * Memvalidasi header X-API-Key terhadap API_KEY di .env sebelum query database dijalankan.
     */
    public static function cekApiKey()
    {
        $kunci = $_SERVER['HTTP_X_API_KEY'] ?? '';
        $apiKey = $_ENV['API_KEY'] ?? '';

        if ($kunci === '' || $apiKey === '' || $kunci !== $apiKey) {
            self::kirim(['pesan' => 'Kunci API tidak valid'], 401);
        }
    }

    /**
     * Mengambil Bearer token dari header Authorization atau X-Auth-Token.
     */
    public static function ambilBearerToken()
    {
        $authHeader = $_SERVER['HTTP_AUTHORIZATION']
            ?? $_SERVER['REDIRECT_HTTP_AUTHORIZATION']
            ?? '';

        if ($authHeader === '' && function_exists('getallheaders')) {
            $headers = getallheaders();
            foreach ($headers as $name => $value) {
                if (strcasecmp($name, 'Authorization') === 0) {
                    $authHeader = $value;
                    break;
                }
            }
        } elseif ($authHeader === '' && function_exists('apache_request_headers')) {
            $headers = apache_request_headers();
            foreach ($headers as $name => $value) {
                if (strcasecmp($name, 'Authorization') === 0) {
                    $authHeader = $value;
                    break;
                }
            }
        }

        if ($authHeader !== '' && preg_match('/^\s*Bearer\s+(.+)$/i', $authHeader, $matches)) {
            return trim($matches[1]);
        }

        $fallbackToken = trim($_SERVER['HTTP_X_AUTH_TOKEN'] ?? '');
        return $fallbackToken !== '' ? $fallbackToken : null;
    }

    /**
     * Menentukan ID user aktif berdasarkan Bearer token (atau fallback user 1 jika opsional).
     */
    public static function resolveUserId($pdo, $wajibToken = false)
    {
        $token = self::ambilBearerToken();
        if ($token !== null && $token !== '') {
            $stmt = $pdo->prepare('SELECT id FROM users WHERE api_token = ? LIMIT 1');
            $stmt->execute([$token]);
            $userId = $stmt->fetchColumn();
            if (!$userId) {
                self::kirim(['pesan' => 'Sesi login tidak valid atau telah berakhir'], 401);
            }
            return (int) $userId;
        }

        // Keamanan: token Bearer WAJIB untuk semua endpoint terproteksi.
        // Tidak ada lagi fallback ke user 1 — tanpa login (POST /auth/login)
        // request harus ditolak 401.
        self::kirim(['pesan' => 'Token autentikasi wajib dikirim (login terlebih dahulu)'], 401);
    }

    /**
     * Mengirim respons error 404 (resource atau endpoint tidak ditemukan).
     */
    public static function error404($pesan = 'Endpoint tidak ditemukan')
    {
        self::kirim(['pesan' => $pesan], 404);
    }

    /**
     * Mengirim respons error 405 (HTTP method tidak diizinkan pada endpoint ini).
     */
    public static function error405($pesan = 'Method tidak diizinkan')
    {
        self::kirim(['pesan' => $pesan], 405);
    }

    /**
     * Mengirim respons error 500 (kesalahan internal server tanpa membocorkan detail teknis).
     */
    public static function error500($pesan = 'Terjadi kesalahan pada server')
    {
        self::kirim(['pesan' => $pesan], 500);
    }
}
