<?php

namespace app\config;

use PDO;
use PDOException;

/**
 * Mengelola pembacaan file .env dan koneksi tunggal (singleton) PDO ke MySQL.
 */
class Database
{
    private static $conn = null;

    /**
     * Membaca file backend/.env baris demi baris dan menyimpannya ke $_ENV.
     */
    public static function loadEnv()
    {
        $fileEnv = __DIR__ . '/../.env';
        if (!file_exists($fileEnv)) {
            return;
        }

        $barisList = file($fileEnv, FILE_IGNORE_NEW_LINES | FILE_SKIP_EMPTY_LINES);
        foreach ($barisList as $baris) {
            $baris = trim($baris);

            // Lewati baris kosong, komentar (#), atau baris tanpa '='
            if ($baris === '' || $baris[0] === '#' || strpos($baris, '=') === false) {
                continue;
            }

            list($nama, $nilai) = explode('=', $baris, 2);
            $_ENV[trim($nama)] = trim(trim($nilai), "\"'");
        }
    }

    /**
     * Mengembalikan instance PDO yang aktif atau membuka koneksi baru bila belum ada.
     */
    public static function getConnection()
    {
        if (self::$conn === null) {
            self::loadEnv();

            $host = $_ENV['DB_HOST'] ?? 'localhost';
            $db_name = $_ENV['DB_NAME'] ?? 'student_task_manager';
            $username = $_ENV['DB_USER'] ?? 'root';
            $password = $_ENV['DB_PASS'] ?? '';

            try {
                self::$conn = new PDO(
                    "mysql:host=$host;dbname=$db_name;charset=utf8mb4",
                    $username,
                    $password
                );

                // Ubah error SQL menjadi exception agar mudah ditangkap router
                self::$conn->setAttribute(PDO::ATTR_ERRMODE, PDO::ERRMODE_EXCEPTION);

                // Kembalikan hasil SELECT sebagai array asosiatif (nama kolom sebagai key)
                self::$conn->setAttribute(PDO::ATTR_DEFAULT_FETCH_MODE, PDO::FETCH_ASSOC);
            } catch (PDOException $exception) {
                error_log($exception->getMessage());
                Helper::error500('Koneksi database gagal');
            }
        }

        return self::$conn;
    }
}

Database::loadEnv();
