# Dokumentasi Fitur Perangkat — Student Task Manager

**Mata Kuliah:** Pemrograman Perangkat Mobile (Pertemuan 12)  
**Aplikasi:** Student Task Manager (Android Kotlin + REST API PHP Native + MySQL)

---

## 1. Fitur Perangkat yang Dipilih & Alasannya

1. **Kamera / Galeri + Unggah Aman (`Lampiran Foto Tugas`)**
   - **Alasan Pemilihan:** Mahasiswa sering mendokumentasikan catatan papan tulis, lembar soal, atau bukti progres pengerjaan tugas melalui foto. Fitur ini terpasang langsung di layar **Detail Tugas** (`DetailTugasActivity`) dan tersambung ke tabel `task_attachments` (`tipe = 'image'`). Kamera/galeri yang sama juga dipakai untuk **foto profil** di layar Pengaturan (`PengaturanActivity`) dan disimpan pada kolom `users.avatar_url`.
   - **Keamanan Unggahan:**
     - **Di Android (`ImageUploadHelper.kt`):** Foto dari Kamera (`FileProvider` + `TakePicture`) atau Galeri (`PickVisualMedia`) didekode dengan `inSampleSize`, diperbaiki orientasi EXIF-nya, diperkecil maksimal `1280px`, dan dikompres menjadi JPEG (maksimal ~1 MB) sebelum dikirim via `Retrofit @Multipart`.
     - **Di Server PHP (`TaskController::uploadAttachment`):** Server membatasi ukuran maksimal 5 MB, memeriksa **isi biner asli file** dengan `finfo_file(FILEINFO_MIME_TYPE)` (`image/jpeg`, `image/png`, `image/webp`) serta `getimagesize()` (menolak file palsu/skrip yang diganti ekstensinya), lalu menyimpan file dengan nama acak `bin2hex(random_bytes(16))` di `backend/uploads/tasks/`.

2. **Pengingat Tugas Latar Belakang (`WorkManager + Notifikasi`)**
   - **Alasan Pemilihan:** Fungsi utama *Student Task Manager* adalah memastikan mahasiswa tidak melewatkan tenggat waktu (*deadline*) tugas kuliah. Fitur ini menghubungkan preferensi pengingat di `TambahTugasActivity`, `DetailTugasActivity`, dan `PengaturanActivity` dengan penjadwalan latar belakang nyata.
   - **Cara Kerja:** `ReminderScheduler` menjadwalkan `OneTimeWorkRequest` per tugas (sesuai `deadline_at - efektif_reminder_menit`) serta `PeriodicWorkRequest` ringkasan harian (12 jam sekali). Saat `DeadlineReminderWorker` aktif, aplikasi menampilkan notifikasi sistem (`NotificationCompat` dengan ketuk langsung ke `DetailTugasActivity`) dan menyinkronkan log notifikasi ke MySQL melalui `POST /notifications`.

---

## 2. Alur Izin (*Runtime Permission*)

Semua izin diminta **saat fitur dipakai** (bukan saat aplikasi baru dibuka):

| Izin | Kapan Diminta | Dialog Alasan & Jalur ke Pengaturan | Jika Izin Ditolak |
| :--- | :--- | :--- | :--- |
| `CAMERA` | Saat pengguna mengetuk `+ Foto` → `Ambil Foto (Kamera)` di Detail Tugas. | `PermissionHelper` **selalu** menampilkan dialog alasan terlebih dahulu (termasuk permintaan pertama), baru dialog izin sistem. Jika ditolak permanen, muncul dialog dengan tombol **Buka Pengaturan** (`ACTION_APPLICATION_DETAILS_SETTINGS`). | Aplikasi **tetap berjalan normal**; pengguna tetap dapat melampirkan foto lewat **Galeri** atau mengelola tugas seperti biasa. Jika perangkat/emulator tidak memiliki aplikasi kamera, muncul dialog **Kamera Tidak Tersedia** dengan jalan keluar ke Galeri (bukan diam tanpa pesan). |
| `POST_NOTIFICATIONS` *(Android 13+)* | Saat pengguna mengaktifkan pengingat di Form Tugas, menyalakan preferensi notifikasi di Pengaturan, atau menekan tombol **Uji Pengingat**. | Menampilkan dialog alasan kegunaan pengingat deadline. Jika ditolak, muncul dialog dengan tombol **Buka Pengaturan** (`ACTION_APP_NOTIFICATION_SETTINGS`). | Aplikasi **tetap berjalan normal**; tugas dan preferensi tetap tersimpan ke server, `WorkManager` tetap mencatat riwayat ke tabel `notifications` (dapat dilihat di ikon lonceng). |

---

## 3. Endpoint Backend PHP & Perubahan Database MySQL

**Skema Database (`student_task_manager.sql`):**
- `task_attachments.tipe` diperluas menjadi `ENUM('link', 'file', 'image')` untuk menampung lampiran foto terunggah.
- `v_task_details` mengekspos `reminder_offset_menit` dan `efektif_reminder_menit` untuk sinkronisasi jadwal `WorkManager`.
- Tabel `notifications` menyimpan riwayat notifikasi pengingat yang dikirim dari `WorkManager`.

**Daftar Endpoint Baru & Terkait:**

| Method | Endpoint | Auth | Fungsi |
| :--- | :--- | :--- | :--- |
| `POST` | `/tasks/attachment?id={taskId}` | `X-API-Key` + `Bearer` | Mengunggah foto lampiran tugas (*multipart* `file`), validasi MIME/isi, nama acak, simpan ke `task_attachments` (`201 Created`). |
| `GET` | `/tasks/attachment/file?file={nama}` & `/uploads/tasks/{nama}` | `X-API-Key` + `Bearer` | Mengambil file gambar lampiran dengan proteksi *path traversal*. Tanpa token server membalas `401`. |
| `DELETE` | `/tasks/attachment?id={taskId}&attachmentId={attId}` | `X-API-Key` + `Bearer` | Menghapus lampiran foto dari database dan disk server. |
| `PATCH` | `/tasks?id={taskId}` | `X-API-Key` + `Bearer` | Memperbarui `is_reminder_aktif` dan `reminder_offset_menit` tugas. |
| `GET` | `/notifications?limit=30` | `X-API-Key` + `Bearer` | Mengambil riwayat notifikasi pengingat milik pengguna dari MySQL. |
| `POST` | `/notifications` | `X-API-Key` + `Bearer` | Menyimpan log notifikasi yang dipicu `WorkManager` ke MySQL (`201 Created`). |
| `PATCH` | `/notifications/read?id={id\|all}` | `X-API-Key` + `Bearer` | Menandai satu atau semua notifikasi sebagai sudah dibaca. |
| `POST` | `/profile/avatar` | `X-API-Key` + `Bearer` | Mengunggah foto profil (*multipart* `file`), validasi isi, nama acak, simpan ke `users.avatar_url` (`201 Created`). |
| `GET` | `/profile/avatar/file?file={nama}` & `/uploads/avatars/{nama}` | `X-API-Key` + `Bearer` | Mengambil file foto profil dengan proteksi *path traversal*. Tanpa token server membalas `401`. |

**Login & token (keamanan):** `POST /auth/login` (atau `/auth/register`) memeriksa `password_hash` (bcrypt) lalu menerbitkan token acak 64 heksadesimal yang disimpan di kolom `users.api_token`. Token dikirim aplikasi (`ApiClient` interceptor) dan Postman (variabel `authToken`, terisi otomatis dari respons *Login*) sebagai header `Authorization: Bearer <token>` pada **semua** endpoint selain `GET /health`, login, dan register. Tanpa token / token salah server membalas `401` — tidak ada lagi akses fallback ke user 1. `POST /auth/logout` menghapus token di database.

**Alamat server di perangkat:** emulator memakai `http://10.0.2.2:8080/` (default). **HP fisik tidak bisa memakai 10.0.2.2** — set `API_BASE_URL=http://<IP-laptop>:8080/` di `gradle.properties` (atau `-PAPI_BASE_URL=...` saat build), HP dan laptop satu Wi-Fi, lalu jalankan ulang aplikasi. Inilah penyebab tersering "upload gagal" di HP fisik.

---

## 4. Panduan Demo Video (maks. 3 Menit, Termasuk Izin Ditolak)

1. **0:00–0:30 — Pengingat WorkManager:** Buka **Pengaturan**, aktifkan **Notifikasi Deadline**, lalu ketuk **Uji Pengingat**. Dialog izin notifikasi muncul *saat fitur dipakai*; setelah diizinkan, notifikasi pengujian tampil ±2 detik dan langsung membuka Detail Tugas. Perlihatkan baris log barunya di ikon lonceng (tersimpan lewat `POST /notifications`).
2. **0:30–1:00 — Jadwal pengingat tugas:** Buka **Detail Tugas** → ikon lonceng pada tugas → pilih "3 Jam Sebelumnya". Perlihatkan toast sukses (`PATCH /tasks` dengan `reminder_offset_menit=180`) dan WorkManager menjadwal ulang pengingatnya.
3. **1:00–1:45 — Lampiran foto dari kamera/galeri:** Di Detail Tugas ketuk **+ Foto** → **Ambil Foto (Kamera)** (dialog alasan izin kamera muncul), jepret/pilih gambar → thumbnail terlampir. Buktikan di **Postman**: `POST /tasks/attachment` membalas `201`, `GET /tasks/attachment/file` menampilkan gambar yang sama.
4. **1:45–2:15 — Izin ditolak, aplikasi tetap jalan:** Ulangi langkah 3 dan pilih **Tolak** pada dialog izin kamera → aplikasi langsung menawarkan alternatif **Galeri** dan tetap berfungsi normal. Ulangi juga penolakan izin notifikasi di Pengaturan → tugas & preferensi tetap tersimpan, hanya notifikasi sistem yang tidak tampil.
5. **2:15–2:45 — Keamanan unggahan:** Di Postman kirim file teks yang diganti nama `.jpg` ke `POST /tasks/attachment` → server menolak `400` karena isi file diperiksa dengan `finfo` + `getimagesize()`, dan nama file asli di disk selalu acak 32 heksadesimal.
6. **2:45–3:00 — Penutup:** Tegaskan kedua fitur terhubung ke backend yang sama (`php -S 0.0.0.0:8080 backend/index.php` + MySQL `student_task_manager`) dan dapat diuji ulang lewat koleksi `postman/collections/Student Task Manager API.postman_collection.json` (28 request, folder **ZZZ - Cleanup Terakhir** berjalan paling akhir).

> **Checklist slide Pertemuan 12 → implementasi:** minimal 2 fitur (kamera/galeri+unggah & WorkManager+notifikasi) ✅ · tersambung PHP+MySQL (endpoint/kolom baru) ✅ · izin saat dipakai + dialog alasan + jalur Pengaturan + tetap jalan bila ditolak ✅ · unggahan dikompres di Android, dicek isinya & nama acak di server ✅ · dokumen 1 halaman ini ✅.
