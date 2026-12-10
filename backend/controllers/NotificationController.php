<?php

namespace app\controllers;

use app\config\Database;
use app\config\Helper;

/**
 * Mengelola riwayat dan sinkronisasi notifikasi pengingat tugas per pengguna.
 */
class NotificationController
{
    private $pdo;
    private $userId = 1;

    public function __construct()
    {
        $this->pdo = Database::getConnection();
        $this->userId = Helper::resolveUserId($this->pdo, false);
    }

    /**
     * Mengambil daftar notifikasi milik pengguna aktif (GET /notifications).
     */
    public function listNotifications()
    {
        $unreadOnly = !empty($_GET['unread']) && $_GET['unread'] !== '0';
        $limit = isset($_GET['limit']) && ctype_digit((string) $_GET['limit'])
            ? max(1, min(100, (int) $_GET['limit']))
            : 30;

        $where = 'n.user_id = ?';
        $params = [$this->userId];

        if ($unreadOnly) {
            $where .= ' AND n.is_dibaca = 0';
        }

        $query = "SELECT n.id, n.user_id, n.task_id, t.judul AS judul_tugas, c.kode_mk, c.nama_mk,
                         n.tipe, n.judul, n.pesan, n.is_dibaca, n.dijadwalkan_at, n.terkirim_at, n.created_at
                  FROM notifications n
                  LEFT JOIN tasks t ON t.id = n.task_id
                  LEFT JOIN courses c ON c.id = t.course_id
                  WHERE $where
                  ORDER BY COALESCE(n.terkirim_at, n.created_at) DESC, n.id DESC
                  LIMIT $limit";

        $stmt = $this->pdo->prepare($query);
        $stmt->execute($params);

        $rows = [];
        foreach ($stmt->fetchAll() as $row) {
            $rows[] = $this->rapikanNotifikasi($row);
        }

        Helper::kirim($rows);
    }

    /**
     * Menyimpan log notifikasi pengingat yang dipicu oleh WorkManager (POST /notifications).
     */
    public function createNotification()
    {
        $in = Helper::bacaBody();
        $judul = trim((string) ($in['judul'] ?? ''));
        $pesan = trim((string) ($in['pesan'] ?? ''));
        $tipe = trim((string) ($in['tipe'] ?? 'deadline_custom'));
        $taskId = isset($in['task_id']) && $in['task_id'] !== '' && $in['task_id'] !== null
            ? (int) $in['task_id']
            : null;

        if ($judul === '' || mb_strlen($judul) > 200) {
            Helper::kirim(['pesan' => 'Judul notifikasi wajib diisi (maksimal 200 karakter)'], 400);
        }
        if ($pesan === '') {
            Helper::kirim(['pesan' => 'Pesan notifikasi wajib diisi'], 400);
        }

        $allowedTypes = ['deadline_h1', 'deadline_3jam', 'deadline_custom', 'ringkasan_harian', 'sistem'];
        if (!in_array($tipe, $allowedTypes, true)) {
            Helper::kirim(['pesan' => 'Tipe notifikasi tidak valid'], 400);
        }

        if ($taskId !== null) {
            if ($taskId <= 0) {
                Helper::kirim(['pesan' => 'task_id tidak valid'], 400);
            }
            $stmtTask = $this->pdo->prepare("SELECT id FROM tasks WHERE id = ? AND user_id = ? LIMIT 1");
            $stmtTask->execute([$taskId, $this->userId]);
            if (!$stmtTask->fetchColumn()) {
                Helper::kirim(['pesan' => 'Tugas tidak ditemukan'], 404);
            }
        }

        $dijadwalkanAt = $this->parseDatetimeOrNull($in['dijadwalkan_at'] ?? null);
        $terkirimAt = $this->parseDatetimeOrNull($in['terkirim_at'] ?? null) ?? date('Y-m-d H:i:s');

        $stmt = $this->pdo->prepare(
            "INSERT INTO notifications (user_id, task_id, tipe, judul, pesan, is_dibaca, dijadwalkan_at, terkirim_at)
             VALUES (?, ?, ?, ?, ?, 0, ?, ?)"
        );
        $stmt->execute([$this->userId, $taskId, $tipe, $judul, $pesan, $dijadwalkanAt, $terkirimAt]);

        $newId = (int) $this->pdo->lastInsertId();
        $stmtGet = $this->pdo->prepare(
            "SELECT n.id, n.user_id, n.task_id, t.judul AS judul_tugas, c.kode_mk, c.nama_mk,
                    n.tipe, n.judul, n.pesan, n.is_dibaca, n.dijadwalkan_at, n.terkirim_at, n.created_at
             FROM notifications n
             LEFT JOIN tasks t ON t.id = n.task_id
             LEFT JOIN courses c ON c.id = t.course_id
             WHERE n.id = ? LIMIT 1"
        );
        $stmtGet->execute([$newId]);

        Helper::kirim($this->rapikanNotifikasi($stmtGet->fetch()), 201);
    }

    /**
     * Menandai satu atau semua notifikasi sebagai sudah dibaca (PATCH /notifications/read).
     */
    public function markAsRead()
    {
        $rawId = trim((string) ($_GET['id'] ?? ''));

        if ($rawId === 'all' || $rawId === '') {
            $body = Helper::bacaBody();
            if ($rawId === 'all' || !empty($body['all'])) {
                $stmt = $this->pdo->prepare("UPDATE notifications SET is_dibaca = 1 WHERE user_id = ? AND is_dibaca = 0");
                $stmt->execute([$this->userId]);
                Helper::kirim([
                    'pesan' => 'Semua notifikasi ditandai sudah dibaca',
                    'jumlah_diperbarui' => $stmt->rowCount(),
                ]);
            }
        }

        if ($rawId === '' || !ctype_digit($rawId) || (int) $rawId <= 0) {
            Helper::kirim(['pesan' => 'Parameter id wajib berupa angka positif atau all'], 400);
        }

        $notifId = (int) $rawId;
        $stmtCheck = $this->pdo->prepare("SELECT id FROM notifications WHERE id = ? AND user_id = ? LIMIT 1");
        $stmtCheck->execute([$notifId, $this->userId]);
        if (!$stmtCheck->fetchColumn()) {
            Helper::kirim(['pesan' => 'Notifikasi tidak ditemukan'], 404);
        }

        $stmt = $this->pdo->prepare("UPDATE notifications SET is_dibaca = 1 WHERE id = ? AND user_id = ?");
        $stmt->execute([$notifId, $this->userId]);

        $stmtGet = $this->pdo->prepare(
            "SELECT n.id, n.user_id, n.task_id, t.judul AS judul_tugas, c.kode_mk, c.nama_mk,
                    n.tipe, n.judul, n.pesan, n.is_dibaca, n.dijadwalkan_at, n.terkirim_at, n.created_at
             FROM notifications n
             LEFT JOIN tasks t ON t.id = n.task_id
             LEFT JOIN courses c ON c.id = t.course_id
             WHERE n.id = ? LIMIT 1"
        );
        $stmtGet->execute([$notifId]);

        Helper::kirim([
            'pesan' => 'Notifikasi ditandai sudah dibaca',
            'notification' => $this->rapikanNotifikasi($stmtGet->fetch()),
        ]);
    }

    private function parseDatetimeOrNull($raw)
    {
        if ($raw === null || trim((string) $raw) === '') {
            return null;
        }
        $ts = strtotime((string) $raw);
        if ($ts === false) {
            Helper::kirim(['pesan' => 'Format tanggal/waktu notifikasi tidak valid'], 400);
        }
        return date('Y-m-d H:i:s', $ts);
    }

    private function rapikanNotifikasi($row)
    {
        if (!$row) {
            return $row;
        }
        $row['id'] = (int) $row['id'];
        $row['user_id'] = (int) $row['user_id'];
        $row['task_id'] = $row['task_id'] !== null ? (int) $row['task_id'] : null;
        $row['is_dibaca'] = (int) $row['is_dibaca'];
        return $row;
    }
}
