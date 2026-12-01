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
        header('Access-Control-Allow-Origin: *');
        header('Access-Control-Allow-Headers: Content-Type, X-API-Key, Accept');
        header('Access-Control-Allow-Methods: GET, POST, PUT, PATCH, DELETE, OPTIONS');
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
        $kunci = trim($_SERVER['HTTP_X_API_KEY'] ?? '');

        if ($kunci === '' && function_exists('getallheaders')) {
            foreach (getallheaders() as $namaHeader => $nilaiHeader) {
                if (strtolower($namaHeader) === 'x-api-key') {
                    $kunci = trim($nilaiHeader);
                    break;
                }
            }
        }

        $apiKey = trim($_ENV['API_KEY'] ?? '');

        if ($kunci === '' || $apiKey === '' || $kunci !== $apiKey) {
            self::kirim(['pesan' => 'Kunci API tidak valid'], 401);
        }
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
