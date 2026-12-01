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
        $where = '1=1';
        $params = [];

        $q = trim($filter['q'] ?? '');
        if ($q !== '') {
            $where .= ' AND (judul LIKE ? OR deskripsi LIKE ? OR nama_mk LIKE ? OR kode_mk LIKE ?)';
            $kata = "%$q%";
            $params = [$kata, $kata, $kata, $kata];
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

        // Ambil semester aktif user
        $query = "SELECT id FROM semesters WHERE user_id = ? ORDER BY is_aktif DESC, id DESC LIMIT 1";
        $stmt = $this->pdo->prepare($query);
        $stmt->execute([$this->userId]);
        $semesterId = (int) $stmt->fetchColumn();

        $data['user_id'] = $this->userId;
        $data['semester_id'] = $semesterId;

        if (($data['status'] ?? '') === 'selesai' && empty($data['completed_at'])) {
            $data['completed_at'] = date('Y-m-d H:i:s');
        }

        $kolom = implode(', ', array_keys($data));
        $tandaTanya = implode(', ', array_fill(0, count($data), '?'));

        $query = "INSERT INTO tasks ($kolom) VALUES ($tandaTanya)";
        $stmt = $this->pdo->prepare($query);
        $stmt->execute(array_values($data));

        $idBaru = (int) $this->pdo->lastInsertId();

        // Pastikan google_calendar_event_id tidak NULL/kosong
        if (empty($data['google_calendar_event_id'])) {
            $eventId = "gcal-task-$idBaru";
            $stmt = $this->pdo->prepare("UPDATE tasks SET google_calendar_event_id = ? WHERE id = ?");
            $stmt->execute([$eventId, $idBaru]);
        }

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
        $lama = $this->cariTugas($id);

        $body = Helper::bacaBody();
        $data = $this->validasi($body, true, $lama);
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

        $query = "DELETE FROM tasks WHERE id = ?";
        $stmt = $this->pdo->prepare($query);
        $stmt->execute([$id]);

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
        $query = "SELECT * FROM v_task_details WHERE id = ?";
        $stmt = $this->pdo->prepare($query);
        $stmt->execute([$id]);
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

            $query = "SELECT id, task_id, tipe, nama_tampilan, url_atau_path, mime_type
                      FROM task_attachments WHERE task_id = ? ORDER BY id ASC";
            $stmt = $this->pdo->prepare($query);
            $stmt->execute([$id]);
            $tugas['attachments'] = $stmt->fetchAll();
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
        $kolomInt = [
            'id', 'user_id', 'semester_id', 'course_id', 'category_id',
            'is_reminder_aktif', 'reminder_offset_menit', 'efektif_reminder_menit',
            'is_archived', 'total_subtugas', 'subtugas_selesai', 'persen_progres', 'sisa_hari',
        ];
        foreach ($kolomInt as $k) {
            if (isset($row[$k]) && $row[$k] !== null) {
                $row[$k] = (int) $row[$k];
            }
        }
        if (isset($row['bobot_nilai']) && $row['bobot_nilai'] !== null) {
            $row['bobot_nilai'] = (float) $row['bobot_nilai'];
        }
        return $row;
    }

    /**
     * Mengambil category_id default yang valid dari tabel task_categories.
     */
    private function ambilDefaultCategoryId()
    {
        $stmt = $this->pdo->prepare("SELECT id FROM task_categories ORDER BY id ASC LIMIT 1");
        $stmt->execute();
        $id = (int) $stmt->fetchColumn();
        return $id > 0 ? $id : 1;
    }

    /**
     * Mengambil interval pengingat default user dari tabel user_settings.
     */
    private function ambilDefaultReminderMenit()
    {
        $stmt = $this->pdo->prepare("SELECT interval_pengingat_menit FROM user_settings WHERE user_id = ? LIMIT 1");
        $stmt->execute([$this->userId]);
        $menit = (int) $stmt->fetchColumn();
        return $menit > 0 ? $menit : 1440;
    }

    /**
     * Memvalidasi input JSON dari body request untuk operasi POST, PUT, dan PATCH.
     */
    private function validasi($in, $wajibLengkap, $lama = null)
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
            $query = "SELECT id FROM courses WHERE id = ? LIMIT 1";
            $stmt = $this->pdo->prepare($query);
            $stmt->execute([$courseId]);
            if (!$stmt->fetchColumn()) {
                Helper::kirim(['pesan' => 'Mata kuliah tidak ditemukan'], 400);
            }
            $data['course_id'] = $courseId;
        }

        if (isset($in['deskripsi'])) {
            $data['deskripsi'] = trim($in['deskripsi']);
        } elseif ($wajibLengkap) {
            $data['deskripsi'] = trim($lama['deskripsi'] ?? '');
        }

        // Validasi tanggal_rilis (tidak boleh 0000-00-00 atau kosong)
        if (isset($in['tanggal_rilis']) && trim((string) $in['tanggal_rilis']) !== '') {
            $teksRilis = trim((string) $in['tanggal_rilis']);
            if ($teksRilis === '0000-00-00' || strpos($teksRilis, '0000-00-00') === 0) {
                $data['tanggal_rilis'] = date('Y-m-d');
            } else {
                $waktuRilis = strtotime($teksRilis);
                if ($waktuRilis === false) {
                    Helper::kirim(['pesan' => 'Format tanggal_rilis tidak valid (contoh: 2026-12-01)'], 400);
                }
                $data['tanggal_rilis'] = date('Y-m-d', $waktuRilis);
            }
        } elseif ($wajibLengkap) {
            $rilisLama = trim((string) ($lama['tanggal_rilis'] ?? ''));
            if ($rilisLama !== '' && $rilisLama !== '0000-00-00') {
                $data['tanggal_rilis'] = substr($rilisLama, 0, 10);
            } else {
                $data['tanggal_rilis'] = date('Y-m-d');
            }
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
            $data['prioritas'] = $lama['prioritas'] ?? 'sedang';
        }

        if (isset($in['status'])) {
            $status = trim($in['status']);
            if (!in_array($status, ['belum_dimulai', 'sedang_dikerjakan', 'selesai'])) {
                Helper::kirim(['pesan' => 'status harus belum_dimulai, sedang_dikerjakan, atau selesai'], 400);
            }
            $data['status'] = $status;
        } elseif ($wajibLengkap) {
            $data['status'] = $lama['status'] ?? 'belum_dimulai';
        }

        if (isset($in['is_reminder_aktif'])) {
            $data['is_reminder_aktif'] = $in['is_reminder_aktif'] ? 1 : 0;
        } elseif ($wajibLengkap) {
            $data['is_reminder_aktif'] = isset($lama['is_reminder_aktif']) ? (int) $lama['is_reminder_aktif'] : 1;
        }

        if (isset($in['reminder_offset_menit']) && $in['reminder_offset_menit'] !== '' && $in['reminder_offset_menit'] !== null) {
            $offsetMenit = (int) $in['reminder_offset_menit'];
            if ($offsetMenit <= 0) {
                Helper::kirim(['pesan' => 'reminder_offset_menit harus berupa angka positif'], 400);
            }
            $data['reminder_offset_menit'] = $offsetMenit;
        } elseif ($wajibLengkap) {
            $offsetLama = (int) ($lama['reminder_offset_menit'] ?? 0);
            $data['reminder_offset_menit'] = $offsetLama > 0 ? $offsetLama : $this->ambilDefaultReminderMenit();
        }

        if (isset($in['category_id']) && $in['category_id'] !== '' && $in['category_id'] !== null) {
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
        } elseif (isset($in['nama_kategori']) && trim((string) $in['nama_kategori']) !== '') {
            $stmt = $this->pdo->prepare("SELECT id FROM task_categories WHERE LOWER(nama) = LOWER(?) LIMIT 1");
            $stmt->execute([trim((string) $in['nama_kategori'])]);
            $catId = (int) $stmt->fetchColumn();
            $data['category_id'] = $catId > 0 ? $catId : $this->ambilDefaultCategoryId();
        } elseif ($wajibLengkap) {
            $catLama = (int) ($lama['category_id'] ?? 0);
            $data['category_id'] = $catLama > 0 ? $catLama : $this->ambilDefaultCategoryId();
        }

        if (isset($in['bobot_nilai']) && $in['bobot_nilai'] !== '' && $in['bobot_nilai'] !== null) {
            $bobot = (float) $in['bobot_nilai'];
            if ($bobot < 0 || $bobot > 100) {
                Helper::kirim(['pesan' => 'bobot_nilai harus di antara 0 sampai 100'], 400);
            }
            $data['bobot_nilai'] = round($bobot, 2);
        } elseif ($wajibLengkap) {
            $bobotLama = $lama['bobot_nilai'] ?? null;
            $data['bobot_nilai'] = ($bobotLama !== null && $bobotLama !== '') ? (float) $bobotLama : 20.00;
        }

        if (isset($in['google_calendar_event_id']) && trim((string) $in['google_calendar_event_id']) !== '') {
            $data['google_calendar_event_id'] = trim((string) $in['google_calendar_event_id']);
        } elseif ($wajibLengkap && $lama !== null) {
            $gcalLama = trim((string) ($lama['google_calendar_event_id'] ?? ''));
            $data['google_calendar_event_id'] = $gcalLama !== '' ? $gcalLama : ('gcal-task-' . (int) $lama['id']);
        }

        if (isset($in['is_archived'])) {
            $data['is_archived'] = $in['is_archived'] ? 1 : 0;
        } elseif ($wajibLengkap) {
            $data['is_archived'] = isset($lama['is_archived']) ? (int) $lama['is_archived'] : 0;
        }

        return $data;
    }
}
