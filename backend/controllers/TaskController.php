<?php

namespace app\controllers;

use app\config\Database;
use app\config\Helper;

/**
 * Mengelola seluruh operasi CRUD tugas dan subtugas melalui REST API.
 */
class TaskController
{
    private $pdo;
    private $userId = 1;

    /**
     * Membuka koneksi database melalui kelas Database.
     */
    public function __construct()
    {
        $this->pdo = Database::getConnection();
        $this->userId = Helper::resolveUserId($this->pdo, false);
    }

    /**
     * Menampilkan daftar tugas, hasil pencarian (?q=...), atau detail 1 tugas (?id=...) (GET /tasks).
     */
    public function listTasks()
    {
        if (!empty($_GET['id'])) {
            $this->getTaskById();
            return;
        }

        Helper::kirim($this->ambilSemuaTugas($_GET));
    }

    /**
     * Mengambil daftar tugas dari view v_task_details sesuai filter pencarian/status.
     */
    public function ambilSemuaTugas($filter)
    {
        $where = 'user_id = ?';
        $params = [$this->userId];

        $q = trim($filter['q'] ?? '');
        if ($q !== '') {
            $where .= ' AND (judul LIKE ? OR deskripsi LIKE ? OR nama_mk LIKE ? OR kode_mk LIKE ?)';
            $kata = "%$q%";
            $params = array_merge($params, [$kata, $kata, $kata, $kata]);
        }

        if (!empty($filter['status'])) {
            $where .= ' AND status = ?';
            $params[] = trim($filter['status']);
        }

        $query = "SELECT * FROM v_task_details WHERE $where ORDER BY deadline_at ASC, id ASC";
        $stmt = $this->pdo->prepare($query);
        $stmt->execute($params);

        $hasil = [];
        foreach ($stmt->fetchAll() as $row) {
            $hasil[] = $this->rapikanAngka($row);
        }

        return $hasil;
    }

    /**
     * Menampilkan detail satu tugas beserta subtasks dan attachments berdasarkan ?id= (GET /tasks/detail).
     */
    public function getTaskById()
    {
        $id = $this->ambilId('id');
        Helper::kirim($this->cariTugas($id, true));
    }

    /**
     * Menyimpan tugas baru (dan subtugas opsional) lalu mengembalikan status 201 (POST /tasks).
     */
    public function createTask()
    {
        $body = Helper::bacaBody();
        $data = $this->validasi($body, true);

        // Ambil semester aktif user (atau buat otomatis jika belum ada)
        $query = "SELECT id FROM semesters WHERE user_id = ? ORDER BY is_aktif DESC, id DESC LIMIT 1";
        $stmt = $this->pdo->prepare($query);
        $stmt->execute([$this->userId]);
        $semesterId = (int) $stmt->fetchColumn();

        if ($semesterId <= 0) {
            $stmtSem = $this->pdo->prepare(
                "INSERT INTO semesters (user_id, nama, nomor_semester, jenis, tahun_ajaran, tanggal_mulai, tanggal_selesai, is_aktif)
                 VALUES (?, 'Semester Ganjil 2025/2026', 1, 'ganjil', '2025/2026', CURDATE(), DATE_ADD(CURDATE(), INTERVAL 150 DAY), 1)"
            );
            $stmtSem->execute([$this->userId]);
            $semesterId = (int) $this->pdo->lastInsertId();
        }

        $data['user_id'] = $this->userId;
        $data['semester_id'] = $semesterId;
        if (empty($data['tanggal_rilis'])) {
            $data['tanggal_rilis'] = date('Y-m-d');
        }

        $kolom = implode(', ', array_keys($data));
        $tandaTanya = implode(', ', array_fill(0, count($data), '?'));

        $query = "INSERT INTO tasks ($kolom) VALUES ($tandaTanya)";
        $stmt = $this->pdo->prepare($query);
        $stmt->execute(array_values($data));

        $idBaru = (int) $this->pdo->lastInsertId();

        // Simpan daftar subtugas awal bila dikirim pada JSON
        if (!empty($body['subtasks']) && is_array($body['subtasks'])) {
            $urutan = 1;
            foreach ($body['subtasks'] as $sub) {
                $judulSub = is_array($sub) ? trim($sub['judul'] ?? '') : trim($sub);
                if ($judulSub === '') {
                    continue;
                }
                $query = "INSERT INTO subtasks (task_id, judul, status, urutan) VALUES (?, ?, 'belum_dimulai', ?)";
                $stmt = $this->pdo->prepare($query);
                $stmt->execute([$idBaru, $judulSub, $urutan]);
                $urutan++;
            }
        }

        Helper::kirim($this->cariTugas($idBaru, true), 201);
    }

    /**
     * Memperbarui seluruh kolom utama tugas berdasarkan ?id= (PUT /tasks).
     */
    public function updateTask()
    {
        $id = $this->ambilId('id');
        $this->cariTugas($id);

        $body = Helper::bacaBody();
        $data = $this->validasi($body, true);
        $this->simpanUpdate($id, $data);

        Helper::kirim($this->cariTugas($id, true));
    }

    /**
     * Memperbarui sebagian kolom tugas yang dikirim saja berdasarkan ?id= (PATCH /tasks).
     */
    public function patchTask()
    {
        $id = $this->ambilId('id');
        $this->cariTugas($id);

        $body = Helper::bacaBody();
        $data = $this->validasi($body, false);
        if (empty($data)) {
            Helper::kirim(['pesan' => 'Minimal satu kolom harus dikirim'], 400);
        }

        $this->simpanUpdate($id, $data);
        Helper::kirim($this->cariTugas($id, true));
    }

    /**
     * Membalik status tugas antara selesai dan sedang_dikerjakan berdasarkan ?id= (PATCH /tasks/toggle).
     */
    public function toggleTaskCompleted()
    {
        $id = $this->ambilId('id');
        $tugas = $this->cariTugas($id);

        $statusBaru = ($tugas['status'] === 'selesai') ? 'sedang_dikerjakan' : 'selesai';

        $query = "UPDATE tasks SET status = ? WHERE id = ?";
        $stmt = $this->pdo->prepare($query);
        $stmt->execute([$statusBaru, $id]);

        // Jika tugas utama ditandai selesai, tandai seluruh subtugas ikut selesai
        if ($statusBaru === 'selesai') {
            $query = "UPDATE subtasks SET status = 'selesai', completed_at = NOW() WHERE task_id = ? AND status <> 'selesai'";
            $stmt = $this->pdo->prepare($query);
            $stmt->execute([$id]);
        }

        Helper::kirim($this->cariTugas($id, true));
    }

    /**
     * Menghapus satu tugas berdasarkan ?id= (DELETE /tasks).
     */
    public function deleteTask()
    {
        $id = $this->ambilId('id');

        $query = "DELETE FROM tasks WHERE id = ? AND user_id = ?";
        $stmt = $this->pdo->prepare($query);
        $stmt->execute([$id, $this->userId]);

        if ($stmt->rowCount() === 0) {
            Helper::kirim(['pesan' => 'Tugas tidak ditemukan'], 404);
        }

        Helper::kirim(['pesan' => 'Tugas berhasil dihapus']);
    }

    /**
     * Menghapus semua tugas milik user yang berstatus selesai (DELETE /tasks/completed).
     */
    public function clearCompletedTasks()
    {
        $query = "DELETE FROM tasks WHERE user_id = ? AND status = 'selesai'";
        $stmt = $this->pdo->prepare($query);
        $stmt->execute([$this->userId]);

        Helper::kirim([
            'pesan' => 'Tugas selesai berhasil dihapus',
            'jumlah_dihapus' => $stmt->rowCount(),
        ]);
    }

    /**
     * Menambahkan satu subtugas baru pada tugas ?id= (POST /tasks/subtasks).
     */
    public function addSubTask()
    {
        $taskId = $this->ambilId('id');
        $tugas = $this->cariTugas($taskId);

        $body = Helper::bacaBody();
        $judul = trim($body['judul'] ?? '');
        if ($judul === '') {
            Helper::kirim(['pesan' => 'Judul subtugas wajib diisi'], 400);
        }

        $query = "SELECT COALESCE(MAX(urutan), 0) + 1 FROM subtasks WHERE task_id = ?";
        $stmt = $this->pdo->prepare($query);
        $stmt->execute([$taskId]);
        $urutan = (int) $stmt->fetchColumn();

        $query = "INSERT INTO subtasks (task_id, judul, status, urutan) VALUES (?, ?, 'belum_dimulai', ?)";
        $stmt = $this->pdo->prepare($query);
        $stmt->execute([$taskId, $judul, $urutan]);

        if ($tugas['status'] === 'selesai') {
            $query = "UPDATE tasks SET status = 'sedang_dikerjakan' WHERE id = ?";
            $stmt = $this->pdo->prepare($query);
            $stmt->execute([$taskId]);
        }

        Helper::kirim($this->cariTugas($taskId, true), 201);
    }

    /**
     * Membalik status selesai/belum pada subtugas ?id=...&subTaskId=... (PATCH /tasks/subtasks/toggle).
     */
    public function toggleSubTask()
    {
        $taskId = $this->ambilId('id');
        $subTaskId = $this->ambilId('subTaskId');
        $this->cariTugas($taskId);

        $query = "SELECT id, status FROM subtasks WHERE id = ? AND task_id = ? LIMIT 1";
        $stmt = $this->pdo->prepare($query);
        $stmt->execute([$subTaskId, $taskId]);
        $sub = $stmt->fetch();

        if (!$sub) {
            Helper::kirim(['pesan' => 'Subtugas tidak ditemukan'], 404);
        }

        $statusBaru = ($sub['status'] === 'selesai') ? 'belum_dimulai' : 'selesai';
        $completedAt = ($statusBaru === 'selesai') ? date('Y-m-d H:i:s') : null;

        $query = "UPDATE subtasks SET status = ?, completed_at = ? WHERE id = ? AND task_id = ?";
        $stmt = $this->pdo->prepare($query);
        $stmt->execute([$statusBaru, $completedAt, $subTaskId, $taskId]);

        $this->updateStatusDariSubtasks($taskId);
        Helper::kirim($this->cariTugas($taskId, true));
    }

    /**
     * Menghapus satu subtugas berdasarkan ?id=...&subTaskId=... (DELETE /tasks/subtasks).
     */
    public function deleteSubTask()
    {
        $taskId = $this->ambilId('id');
        $subTaskId = $this->ambilId('subTaskId');
        $this->cariTugas($taskId);

        $query = "DELETE FROM subtasks WHERE id = ? AND task_id = ?";
        $stmt = $this->pdo->prepare($query);
        $stmt->execute([$subTaskId, $taskId]);

        if ($stmt->rowCount() === 0) {
            Helper::kirim(['pesan' => 'Subtugas tidak ditemukan'], 404);
        }

        $this->updateStatusDariSubtasks($taskId);
        Helper::kirim([
            'pesan' => 'Subtugas berhasil dihapus',
            'task' => $this->cariTugas($taskId, true),
        ]);
    }

    /**
     * Mengunggah lampiran foto tugas dengan validasi isi file dan nama acak (POST /tasks/attachment).
     */
    public function uploadAttachment()
    {
        $taskId = $this->ambilId('id');
        $this->cariTugas($taskId);

        if (!isset($_FILES['file']) || !is_array($_FILES['file'])) {
            Helper::kirim(['pesan' => 'File foto wajib dikirim melalui field multipart "file"'], 400);
        }

        $file = $_FILES['file'];
        $error = (int) ($file['error'] ?? UPLOAD_ERR_NO_FILE);
        if ($error !== UPLOAD_ERR_OK) {
            $pesanError = match ($error) {
                UPLOAD_ERR_INI_SIZE, UPLOAD_ERR_FORM_SIZE => 'Ukuran file melebihi batas maksimum server',
                UPLOAD_ERR_NO_FILE => 'File foto belum dipilih',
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
            Helper::kirim(['pesan' => 'Ukuran foto harus antara 1 byte hingga 5 MB'], 400);
        }

        // Validasi isi biner file sebenarnya (bukan sekadar ekstensi/Content-Type)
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

        $allowedImageTypes = [IMAGETYPE_JPEG, IMAGETYPE_PNG, IMAGETYPE_WEBP];
        if (!in_array((int) ($imageInfo[2] ?? 0), $allowedImageTypes, true)) {
            Helper::kirim(['pesan' => 'Format gambar tidak didukung'], 400);
        }

        $ext = $allowedMimes[$detectedMime];
        $randomName = bin2hex(random_bytes(16)) . '.' . $ext;
        $uploadDir = __DIR__ . '/../uploads/tasks';

        if (!is_dir($uploadDir) && !mkdir($uploadDir, 0755, true)) {
            Helper::error500('Gagal menyiapkan folder penyimpanan');
        }

        $destPath = $uploadDir . DIRECTORY_SEPARATOR . $randomName;
        if (!move_uploaded_file($tmpPath, $destPath)) {
            Helper::error500('Gagal menyimpan file unggahan');
        }

        $rawDisplayName = trim((string) ($_POST['nama_tampilan'] ?? $file['name'] ?? ''));
        $cleanDisplayName = preg_replace('/[^a-zA-Z0-9._\-\s]/', '_', basename($rawDisplayName));
        $cleanDisplayName = trim((string) $cleanDisplayName);
        if ($cleanDisplayName === '' || $cleanDisplayName === '.' || $cleanDisplayName === '..') {
            $cleanDisplayName = 'Lampiran_Foto_' . date('Ymd_His') . '.' . $ext;
        }
        $cleanDisplayName = mb_substr($cleanDisplayName, 0, 200);

        $publicPath = '/uploads/tasks/' . $randomName;
        $finalSize = (int) (filesize($destPath) ?: $sizeBytes);

        // Pastikan kolom enum mendukung 'image' bila database berasal dari skema lama
        $this->pastikanEnumAttachmentImage();

        $stmt = $this->pdo->prepare(
            "INSERT INTO task_attachments (task_id, tipe, nama_tampilan, url_atau_path, mime_type, ukuran_byte)
             VALUES (?, 'image', ?, ?, ?, ?)"
        );
        $stmt->execute([$taskId, $cleanDisplayName, $publicPath, $detectedMime, $finalSize]);

        $attachmentId = (int) $this->pdo->lastInsertId();
        $stmtGet = $this->pdo->prepare(
            "SELECT id, task_id, tipe, nama_tampilan, url_atau_path, mime_type, ukuran_byte, created_at
             FROM task_attachments WHERE id = ? LIMIT 1"
        );
        $stmtGet->execute([$attachmentId]);
        $attachment = $this->rapikanAttachment($stmtGet->fetch());

        Helper::kirim([
            'pesan' => 'Foto lampiran berhasil diunggah',
            'attachment' => $attachment,
            'task' => $this->cariTugas($taskId, true),
        ], 201);
    }

    /**
     * Mengirimkan file foto lampiran berdasarkan parameter ?file= (GET /tasks/attachment/file).
     */
    public function serveAttachmentFile()
    {
        $filename = trim((string) ($_GET['file'] ?? ''));
        $this->serveAttachmentFileByName($filename);
    }

    /**
     * Mengirimkan file foto lampiran dengan validasi nama acak ketat (anti path traversal).
     */
    public function serveAttachmentFileByName($filename)
    {
        $filename = basename(trim((string) $filename));
        if (!preg_match('/^[a-f0-9]{32}\.(jpg|jpeg|png|webp)$/i', $filename, $matches)) {
            Helper::kirim(['pesan' => 'Nama file tidak valid'], 400);
        }

        $uploadDir = realpath(__DIR__ . '/../uploads/tasks');
        if ($uploadDir === false) {
            Helper::error404('File tidak ditemukan');
        }

        $fullPath = realpath($uploadDir . DIRECTORY_SEPARATOR . $filename);
        if ($fullPath === false || strpos($fullPath, $uploadDir) !== 0 || !is_file($fullPath)) {
            Helper::error404('File tidak ditemukan');
        }

        $ext = strtolower($matches[1]);
        $mime = match ($ext) {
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
     * Menghapus satu lampiran milik tugas ?id=...&attachmentId=... (DELETE /tasks/attachment).
     */
    public function deleteAttachment()
    {
        $taskId = $this->ambilId('id');
        $attachmentId = $this->ambilId('attachmentId');
        $this->cariTugas($taskId);

        $stmt = $this->pdo->prepare(
            "SELECT id, url_atau_path FROM task_attachments WHERE id = ? AND task_id = ? LIMIT 1"
        );
        $stmt->execute([$attachmentId, $taskId]);
        $attachment = $stmt->fetch();

        if (!$attachment) {
            Helper::kirim(['pesan' => 'Lampiran tidak ditemukan'], 404);
        }

        $stmtDel = $this->pdo->prepare("DELETE FROM task_attachments WHERE id = ? AND task_id = ?");
        $stmtDel->execute([$attachmentId, $taskId]);

        $path = (string) ($attachment['url_atau_path'] ?? '');
        if (strpos($path, '/uploads/tasks/') === 0) {
            $filename = basename($path);
            if (preg_match('/^[a-f0-9]{32}\.(jpg|jpeg|png|webp)$/i', $filename)) {
                $fullPath = __DIR__ . '/../uploads/tasks/' . $filename;
                if (is_file($fullPath)) {
                    @unlink($fullPath);
                }
            }
        }

        Helper::kirim([
            'pesan' => 'Lampiran berhasil dihapus',
            'task' => $this->cariTugas($taskId, true),
        ]);
    }

    private function pastikanEnumAttachmentImage()
    {
        try {
            $stmt = $this->pdo->query("SHOW COLUMNS FROM task_attachments LIKE 'tipe'");
            $col = $stmt->fetch();
            $type = (string) ($col['Type'] ?? '');
            if ($type !== '' && stripos($type, "'image'") === false) {
                $this->pdo->exec("ALTER TABLE task_attachments MODIFY COLUMN tipe ENUM('link', 'file', 'image') NOT NULL");
            }
        } catch (\Throwable $e) {
            error_log('ensure image enum warning: ' . $e->getMessage());
        }
    }

    private function rapikanAttachment($row)
    {
        if (!$row) {
            return $row;
        }
        $row['id'] = (int) $row['id'];
        $row['task_id'] = (int) $row['task_id'];
        $row['ukuran_byte'] = $row['ukuran_byte'] !== null ? (int) $row['ukuran_byte'] : null;
        return $row;
    }

    /**
     * Menyelaraskan status tugas utama berdasarkan jumlah subtugas yang sudah selesai.
     */
    private function updateStatusDariSubtasks($taskId)
    {
        $query = "SELECT COUNT(*) AS total,
                         SUM(CASE WHEN status = 'selesai' THEN 1 ELSE 0 END) AS selesai
                  FROM subtasks WHERE task_id = ?";
        $stmt = $this->pdo->prepare($query);
        $stmt->execute([$taskId]);
        $rekap = $stmt->fetch();

        $total = (int) $rekap['total'];
        $selesai = (int) $rekap['selesai'];

        if ($total === 0) {
            return;
        }

        if ($selesai === $total) {
            $status = 'selesai';
        } elseif ($selesai > 0) {
            $status = 'sedang_dikerjakan';
        } else {
            $status = 'belum_dimulai';
        }

        $query = "UPDATE tasks SET status = ? WHERE id = ?";
        $stmt = $this->pdo->prepare($query);
        $stmt->execute([$status, $taskId]);
    }

    /**
     * Menjalankan query UPDATE dinamis ke tabel tasks menggunakan prepared statement.
     */
    private function simpanUpdate($id, $data)
    {
        $bagianSet = [];
        foreach (array_keys($data) as $kolom) {
            $bagianSet[] = "$kolom = ?";
        }

        $nilai = array_values($data);
        $nilai[] = $id;

        $query = "UPDATE tasks SET " . implode(', ', $bagianSet) . " WHERE id = ?";
        $stmt = $this->pdo->prepare($query);
        $stmt->execute($nilai);
    }

    /**
     * Mengambil satu tugas dari v_task_details dan mengirim 404 jika tidak ditemukan.
     */
    private function cariTugas($id, $denganDetail = false)
    {
        $query = "SELECT * FROM v_task_details WHERE id = ? AND user_id = ?";
        $stmt = $this->pdo->prepare($query);
        $stmt->execute([$id, $this->userId]);
        $row = $stmt->fetch();

        if (!$row) {
            Helper::kirim(['pesan' => 'Tugas tidak ditemukan'], 404);
        }

        $tugas = $this->rapikanAngka($row);

        if ($denganDetail) {
            $query = "SELECT id, task_id, judul, status, urutan, completed_at
                      FROM subtasks WHERE task_id = ? ORDER BY urutan ASC, id ASC";
            $stmt = $this->pdo->prepare($query);
            $stmt->execute([$id]);
            $tugas['subtasks'] = $stmt->fetchAll();

            $query = "SELECT id, task_id, tipe, nama_tampilan, url_atau_path, mime_type, ukuran_byte, created_at
                      FROM task_attachments WHERE task_id = ? ORDER BY id ASC";
            $stmt = $this->pdo->prepare($query);
            $stmt->execute([$id]);
            $attachments = [];
            foreach ($stmt->fetchAll() as $att) {
                $attachments[] = $this->rapikanAttachment($att);
            }
            $tugas['attachments'] = $attachments;
        }

        return $tugas;
    }

    /**
     * Membaca parameter angka positif dari query string $_GET.
     */
    private function ambilId($nama)
    {
        $nilai = trim($_GET[$nama] ?? '');
        if ($nilai === '' || !ctype_digit($nilai) || (int) $nilai <= 0) {
            Helper::kirim(['pesan' => "Parameter $nama wajib berupa angka positif"], 400);
        }
        return (int) $nilai;
    }

    /**
     * Memastikan kolom numerik pada hasil query dikembalikan sebagai integer di JSON.
     */
    private function rapikanAngka($row)
    {
        $kolomInt = ['id', 'user_id', 'semester_id', 'course_id', 'is_reminder_aktif', 'efektif_reminder_menit', 'total_subtugas', 'subtugas_selesai', 'persen_progres', 'sisa_hari'];
        foreach ($kolomInt as $k) {
            if (isset($row[$k])) {
                $row[$k] = (int) $row[$k];
            }
        }
        if (array_key_exists('reminder_offset_menit', $row) && $row['reminder_offset_menit'] !== null) {
            $row['reminder_offset_menit'] = (int) $row['reminder_offset_menit'];
        }
        return $row;
    }

    /**
     * Memvalidasi input JSON dari body request untuk operasi POST, PUT, dan PATCH.
     */
    private function validasi($in, $wajibLengkap)
    {
        $data = [];

        if ($wajibLengkap || isset($in['judul'])) {
            $judul = trim($in['judul'] ?? '');
            if ($judul === '' || mb_strlen($judul) > 200) {
                Helper::kirim(['pesan' => 'Judul wajib diisi (maksimal 200 karakter)'], 400);
            }
            $data['judul'] = $judul;
        }

        if ($wajibLengkap || isset($in['course_id'])) {
            $courseId = (int) ($in['course_id'] ?? 0);
            if ($courseId <= 0) {
                Helper::kirim(['pesan' => 'course_id wajib diisi'], 400);
            }
            $query = "SELECT id FROM courses WHERE id = ? AND user_id = ? LIMIT 1";
            $stmt = $this->pdo->prepare($query);
            $stmt->execute([$courseId, $this->userId]);
            if (!$stmt->fetchColumn()) {
                Helper::kirim(['pesan' => 'Mata kuliah tidak ditemukan'], 400);
            }
            $data['course_id'] = $courseId;
        }

        if (isset($in['deskripsi'])) {
            $data['deskripsi'] = trim($in['deskripsi']);
        } elseif ($wajibLengkap) {
            $data['deskripsi'] = '';
        }

        if ($wajibLengkap || isset($in['deadline_at'])) {
            $teksDeadline = trim($in['deadline_at'] ?? '');
            if (strlen($teksDeadline) === 10) {
                $teksDeadline .= ' 23:59:00';
            }
            $waktu = strtotime($teksDeadline);
            if ($teksDeadline === '' || $waktu === false) {
                Helper::kirim(['pesan' => 'Format deadline_at tidak valid (contoh: 2026-12-10 23:59:00)'], 400);
            }
            $data['deadline_at'] = date('Y-m-d H:i:s', $waktu);
        }

        if (isset($in['prioritas'])) {
            $prioritas = trim($in['prioritas']);
            if (!in_array($prioritas, ['rendah', 'sedang', 'tinggi'])) {
                Helper::kirim(['pesan' => 'prioritas harus rendah, sedang, atau tinggi'], 400);
            }
            $data['prioritas'] = $prioritas;
        } elseif ($wajibLengkap) {
            $data['prioritas'] = 'sedang';
        }

        if (isset($in['status'])) {
            $status = trim($in['status']);
            if (!in_array($status, ['belum_dimulai', 'sedang_dikerjakan', 'selesai'])) {
                Helper::kirim(['pesan' => 'status harus belum_dimulai, sedang_dikerjakan, atau selesai'], 400);
            }
            $data['status'] = $status;
        } elseif ($wajibLengkap) {
            $data['status'] = 'belum_dimulai';
        }

        if (isset($in['is_reminder_aktif'])) {
            $data['is_reminder_aktif'] = $in['is_reminder_aktif'] ? 1 : 0;
        } elseif ($wajibLengkap) {
            $data['is_reminder_aktif'] = 1;
        }

        if (array_key_exists('reminder_offset_menit', $in)) {
            if ($in['reminder_offset_menit'] === null || $in['reminder_offset_menit'] === '') {
                $data['reminder_offset_menit'] = null;
            } else {
                $offset = (int) $in['reminder_offset_menit'];
                if ($offset <= 0 || $offset > 43200) {
                    Helper::kirim(['pesan' => 'reminder_offset_menit harus antara 1 hingga 43200 menit'], 400);
                }
                $data['reminder_offset_menit'] = $offset;
            }
        }

        if (isset($in['category_id']) && $in['category_id'] !== '') {
            $categoryId = (int) $in['category_id'];
            if ($categoryId <= 0) {
                Helper::kirim(['pesan' => 'category_id tidak valid'], 400);
            }
            $query = "SELECT id FROM task_categories WHERE id = ? LIMIT 1";
            $stmt = $this->pdo->prepare($query);
            $stmt->execute([$categoryId]);
            if (!$stmt->fetchColumn()) {
                Helper::kirim(['pesan' => 'Kategori tidak ditemukan'], 400);
            }
            $data['category_id'] = $categoryId;
        }

        if (isset($in['bobot_nilai']) && $in['bobot_nilai'] !== '') {
            $data['bobot_nilai'] = (float) $in['bobot_nilai'];
        }

        return $data;
    }
}
