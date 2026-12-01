# Student Task Manager

Aplikasi manajemen tugas akademik mahasiswa berbasis **Android (Kotlin)** dilengkapi **REST API PHP + MySQL** untuk pengelolaan tugas, subtugas, mata kuliah, profil mahasiswa, dan preferensi pengingat.

---

## Daftar Isi
1. [Struktur Proyek](#struktur-proyek)
2. [Prasyarat](#prasyarat)
3. [Setup & Koneksi Database MySQL](#setup--koneksi-database-mysql)
4. [Konfigurasi Environment (`.env`)](#konfigurasi-environment-env)
5. [Menjalankan Server REST API](#menjalankan-server-rest-api)
6. [Autentikasi & Format Error](#autentikasi--format-error)
7. [Dokumentasi Endpoint REST API](#dokumentasi-endpoint-rest-api)
8. [Cara Mencoba REST API di Bruno](#cara-mencoba-rest-api-di-bruno)
9. [Cara Mencoba REST API via `curl`](#cara-mencoba-rest-api-via-curl)
10. [Menjalankan Aplikasi Android](#menjalankan-aplikasi-android)
11. [Troubleshooting](#troubleshooting)

---

## Struktur Proyek

```text
student_task_manager/
├── app/                                # Proyek Android (Kotlin + ViewBinding + XML)
│   └── src/main/java/com/example/student_task_manager/
│       ├── BerandaActivity.kt          # Halaman Beranda / Dashboard
│       ├── DaftarTugasActivity.kt      # Daftar tugas, cari, filter, urutkan
│       ├── TambahTugasActivity.kt      # Form tambah & edit tugas
│       ├── DetailTugasActivity.kt      # Detail tugas, subtugas, lampiran
│       ├── KalenderActivity.kt         # Kalender deadline bulanan
│       ├── PengaturanActivity.kt       # Profil, preferensi notifikasi, tema
│       ├── data/TaskRepository.kt      # Penyimpanan data lokal (SharedPreferences)
│       └── model/TaskModels.kt         # Model data Kotlin
├── backend/                            # Backend REST API (PHP Native + PDO)
│   ├── config/
│   │   ├── Database.php                # Pembaca .env & koneksi PDO singleton
│   │   └── Helper.php                  # Respons JSON, baca body JSON, cek X-API-Key
│   ├── controllers/
│   │   ├── MetaController.php          # Health, bootstrap, courses, profile, preferences
│   │   └── TaskController.php          # CRUD tugas & subtugas
│   ├── core/
│   │   └── Route.php                   # Router HTTP sederhana (GET/POST/PUT/PATCH/DELETE)
│   ├── routes/
│   │   └── api.php                     # Daftar seluruh route API
│   ├── .env                            # Konfigurasi lokal (diabaikan oleh .gitignore)
│   ├── .env.example                    # Template konfigurasi environment
│   └── index.php                       # Entrypoint server PHP
├── student_task_manager.sql            # Skema MySQL (14 tabel, view, trigger, sample data)
├── .gitignore
└── README.md
```

---

## Prasyarat

* **PHP 8.0+** dengan ekstensi `pdo_mysql`, `json`, dan `mbstring` aktif
* **MySQL 8.0+** atau **MariaDB 10.4+** (bisa menggunakan MySQL sistem atau XAMPP)
* **Bruno** / Postman / `curl` untuk pengujian REST API
* **Android Studio** untuk menjalankan aplikasi Android

Cek kesiapan PHP di terminal:
```bash
php -v
php -m | grep -iE 'pdo|mysql|json|mbstring'
```

---

## Setup & Koneksi Database MySQL

### 1. Nyalakan Service MySQL
* **Ubuntu / Debian (MySQL sistem):**
  ```bash
  sudo systemctl start mysql
  sudo systemctl status mysql
  ```
* **MariaDB sistem:**
  ```bash
  sudo systemctl start mariadb
  ```
* **XAMPP di Linux:**
  ```bash
  sudo /opt/lampp/lampp startmysql
  ```

### 2. Import Skema Database (`student_task_manager.sql`)
Dari folder root proyek:
```bash
mysql -u root -p < student_task_manager.sql
```
*(Jika memakai XAMPP tanpa password root, jalankan `/opt/lampp/bin/mysql -u root < student_task_manager.sql` atau import melalui tab **SQL / Import** di phpMyAdmin.)*

Skrip [student_task_manager.sql](student_task_manager.sql) akan otomatis membuat database `student_task_manager` beserta:
* **14 tabel:** `users`, `semesters`, `courses`, `task_categories`, `tasks`, `subtasks`, `task_attachments`, `notifications`, `user_settings`, `user_integrations`, `course_modules`, `pomodoro_sessions`, `study_tips`, `user_feedbacks`
* **2 view:** `v_task_details` (menghitung sisa hari & persen progres subtugas otomatis) dan `v_dashboard_summary`
* **3 trigger:** `trg_after_user_insert`, `trg_before_task_insert`, `trg_before_task_update`
* **1 stored procedure:** `sp_hapus_semua_tugas_selesai`
* **Data contoh awal:** 1 user (`Bagus Pratama`, NIM `2106012345`, email `bagus.pratama@ui.ac.id`, password contoh `password123`), 6 mata kuliah, 8 tugas, beserta subtugas dan lampiran.

### 3. Alur Koneksi Database di Backend
Koneksi ditangani oleh kelas `app\config\Database` di [backend/config/Database.php](backend/config/Database.php) menggunakan **PDO** (*Singleton Pattern*):
1. Membaca kredensial dari `backend/.env` ke `$_ENV`.
2. Membuka koneksi `mysql:host=...;dbname=...;charset=utf8mb4` dengan `PDO::ERRMODE_EXCEPTION` dan `PDO::FETCH_ASSOC`.
3. Seluruh query di controller ditulis dengan *prepared statement* (`$this->pdo->prepare($query)`) untuk mencegah SQL Injection.

---

## Konfigurasi Environment (`.env`)

1. Salin template `.env.example` menjadi `.env`:
   ```bash
   cp backend/.env.example backend/.env
   ```
2. Sesuaikan isi `backend/.env` dengan konfigurasi MySQL lokal kamu:
   ```env
   DB_HOST=localhost
   DB_NAME=student_task_manager
   DB_USER=root
   DB_PASS=password_mysql_kamu
   API_KEY=task-manager-dev-key
   ```
3. File `.env` sudah masuk di `.gitignore` agar password database dan `API_KEY` tidak ikut ter-push ke GitHub.

---

## Menjalankan Server REST API

Jalankan perintah berikut dari **folder root proyek**:
```bash
php -S 0.0.0.0:8080 backend/index.php
```
Biarkan terminal tetap terbuka selama pengujian.

Alamat akses server:
* **Laptop (Bruno / Browser / curl):** `http://localhost:8080`
* **Emulator Android:** `http://10.0.2.2:8080`
* **HP Fisik (Wi-Fi yang sama):** `http://<IP-LAPTOP>:8080`

Untuk menguji koneksi dasar cepat di browser, buka:
```text
http://localhost:8080/health
```
Jika berhasil, respons yang muncul:
```json
{
  "status": "ok",
  "database": "student_task_manager",
  "waktu": "2026-12-01 08:00:00"
}
```

---

## Autentikasi & Format Error

* **Header Wajib:** Semua endpoint selain `GET /` dan `GET /health` mewajibkan header:
  ```text
  X-API-Key: task-manager-dev-key
  ```
  *(Nilainya harus sama persis dengan `API_KEY` di `backend/.env`.)*
* **Format Error Seragam:** Semua kegagalan (`400`, `401`, `404`, `405`, `500`) mengembalikan JSON dengan satu kunci `"pesan"`:
  ```json
  {
    "pesan": "Keterangan error"
  }
  ```

| Status Code | Arti |
| :---: | :--- |
| `200` | Permintaan berhasil (`GET`, `PUT`, `PATCH`, `DELETE`) |
| `201` | Data baru berhasil dibuat (`POST`) |
| `400` | Input tidak valid atau body JSON rusak |
| `401` | Header `X-API-Key` tidak dikirim atau salah |
| `404` | Endpoint atau data (`id`) tidak ditemukan |
| `405` | HTTP Method tidak didukung di endpoint tersebut |
| `500` | Kesalahan server / database mati |

---

## Dokumentasi Endpoint REST API

### A. Health & Bootstrap
| Method | Endpoint | Auth | Keterangan |
| :--- | :--- | :---: | :--- |
| `GET` | `/` atau `/health` | Tidak | Cek status server dan koneksi database |
| `GET` | `/bootstrap` | Ya | Ambil profil, pengaturan, ringkasan dashboard, mata kuliah, kategori, tugas, tips, & notifikasi sekaligus |

### B. Mata Kuliah (`Courses`)
| Method | Endpoint | Auth | Body JSON |
| :--- | :--- | :---: | :--- |
| `GET` | `/courses` | Ya | – |
| `POST` | `/courses` | Ya | `kode_mk` *(wajib)*, `nama_mk` *(wajib)*, `nama_dosen`, `sks`, `warna_hex` |

Contoh body `POST /courses`:
```json
{
  "kode_mk": "IF3050",
  "nama_mk": "Pemrograman Web Lanjut",
  "nama_dosen": "Dr. Andi Pratama, M.Kom.",
  "sks": 3,
  "warna_hex": "#2563EB"
}
```

### C. Tugas (`Tasks`)
| Method | Endpoint | Auth | Keterangan |
| :--- | :--- | :---: | :--- |
| `GET` | `/tasks` | Ya | Ambil semua tugas (mendukung `?q=kata`, `?status=...`, dan `?id=1`) |
| `GET` | `/tasks/detail?id=1` | Ya | Ambil detail 1 tugas beserta `subtasks` dan `attachments` |
| `POST` | `/tasks` | Ya | Tambah tugas baru (opsional menyertakan array `subtasks`), status `201` |
| `PUT` | `/tasks?id=1` | Ya | Perbarui seluruh kolom utama tugas |
| `PATCH` | `/tasks?id=1` | Ya | Perbarui sebagian kolom tugas yang dikirim saja |
| `PATCH` | `/tasks/toggle?id=1` | Ya | Balik status `selesai` ↔ `sedang_dikerjakan` |
| `DELETE` | `/tasks?id=1` | Ya | Hapus 1 tugas |
| `DELETE` | `/tasks/completed` | Ya | Hapus seluruh tugas yang berstatus `selesai` |

Contoh body `POST /tasks`:
```json
{
  "judul": "Latihan REST API Mobile",
  "course_id": 1,
  "deskripsi": "Menghubungkan endpoint PHP dengan MySQL",
  "deadline_at": "2026-12-10 23:59:00",
  "prioritas": "tinggi",
  "subtasks": [
    "Buat tabel MySQL",
    "Uji endpoint di Bruno"
  ]
}
```

Contoh body `PUT /tasks?id=1`:
```json
{
  "judul": "Proyek Akhir Aplikasi Mobile (Revisi)",
  "course_id": 1,
  "deskripsi": "Implementasi Retrofit + Room + UI lengkap",
  "deadline_at": "2026-12-12 23:59:00",
  "prioritas": "tinggi",
  "status": "sedang_dikerjakan",
  "is_reminder_aktif": 1
}
```

Contoh body `PATCH /tasks?id=1`:
```json
{
  "prioritas": "sedang"
}
```

### D. Subtugas (`SubTasks`)
| Method | Endpoint | Auth | Body JSON / Query |
| :--- | :--- | :---: | :--- |
| `POST` | `/tasks/subtasks?id=1` | Ya | Body: `{"judul": "Buat dokumentasi README"}` (`201`) |
| `PATCH` | `/tasks/subtasks/toggle?id=1&subTaskId=3` | Ya | Toggle subtugas & hitung ulang status tugas induk |
| `DELETE` | `/tasks/subtasks?id=1&subTaskId=3` | Ya | Hapus 1 subtugas & hitung ulang status tugas induk |

### E. Profil Mahasiswa & Pengaturan (`Profile & Preferences`)
| Method | Endpoint | Auth | Body JSON |
| :--- | :--- | :---: | :--- |
| `GET` | `/profile` | Ya | – |
| `PUT` | `/profile` | Ya | `nim`, `nama_lengkap`, `email`, `program_studi`, `universitas`, `semester_saat_ini`, `status_akademik` |
| `GET` | `/preferences` | Ya | – |
| `PUT` | `/preferences` | Ya | `notif_deadline_aktif`, `notif_ringkasan_harian_aktif`, `waktu_ringkasan_harian`, `interval_pengingat_menit`, `tema` (`terang`/`gelap`/`sistem`) |

---

## Cara Mencoba REST API di Bruno

1. Jalankan server PHP terlebih dahulu:
   ```bash
   php -S 0.0.0.0:8080 backend/index.php
   ```
2. Buka **Bruno** → buat Collection baru (misalnya `Student Task Manager`) → klik **New Request**.
3. Atur method dan URL, misalnya:
   * Method: `POST`
   * URL: `http://localhost:8080/tasks`
4. Klik tab **Headers**, tambahkan dan **pastikan kotak centangnya aktif**:
   * **Name:** `X-API-Key`
   * **Value:** `task-manager-dev-key`
5. *(Untuk `POST`, `PUT`, `PATCH`)* Klik tab **Body** → ubah dropdown **`No Body ▾`** menjadi **`JSON`** → tempel payload JSON-nya.
6. Klik **Send**. Di panel kanan atas Response, ubah dropdown format ke **`JSON`** agar tampil rapi.

---

## Cara Mencoba REST API via `curl`

Simpan header dan base URL agar ringkas:
```bash
U="http://localhost:8080"
K="X-API-Key: task-manager-dev-key"
```

Jalankan pengujian satu per satu:
```bash
# 1. Cek kesehatan server & koneksi MySQL (tanpa API key)
curl -i "$U/health"

# 2. Uji ditolak tanpa API key (harus 401)
curl -i "$U/tasks"

# 3. Ambil semua tugas & cari kata kunci
curl -i -H "$K" "$U/tasks"
curl -i -H "$K" "$U/tasks?q=android"
curl -i -H "$K" "$U/tasks/detail?id=1"

# 4. Tambah tugas baru (harus 201)
curl -i -H "$K" -H "Content-Type: application/json" -X POST \
  -d '{"judul":"Uji Curl","course_id":1,"deadline_at":"2026-12-15 23:59:00","prioritas":"tinggi"}' \
  "$U/tasks"

# 5. Update parsial & toggle status (ganti id=1 sesuai hasil POST)
curl -i -H "$K" -H "Content-Type: application/json" -X PATCH \
  -d '{"prioritas":"rendah"}' \
  "$U/tasks?id=1"

curl -i -H "$K" -X PATCH "$U/tasks/toggle?id=1"

# 6. Cek profile & preferences
curl -i -H "$K" "$U/profile"
curl -i -H "$K" "$U/preferences"

# 7. Uji method salah (harus 405) & endpoint tidak ada (harus 404)
curl -i -X POST "$U/health"
curl -i -H "$K" "$U/tidak-ada"
```

---

## Menjalankan Aplikasi Android

1. Buka folder `student_task_manager` di **Android Studio**.
2. Tunggu proses *Gradle Sync* selesai.
3. Pilih emulator (misalnya `Pixel 7`) atau perangkat fisik, lalu klik **Run ▶**.
4. Untuk menjalankan unit test lewat terminal:
   ```bash
   ./gradlew test
   ```

> **Catatan:** Aplikasi Android pada repositori ini saat ini berjalan mandiri menggunakan penyimpanan lokal `SharedPreferences` (`TaskRepository.kt`). Jika ingin menyambungkan aplikasi Android ke REST API di atas, tambahkan Retrofit + Gson + permission `INTERNET` + `usesCleartextTraffic="true"` dan arahkan `BASE_URL` emulator ke `http://10.0.2.2:8080/`.

---

## Troubleshooting

| Gejala / Error | Penyebab | Solusi |
| :--- | :--- | :--- |
| `connect ECONNREFUSED 127.0.0.1:8080` | Server PHP belum dijalankan | Jalankan `php -S 0.0.0.0:8080 backend/index.php` di terminal |
| `ERROR 2002 ... mysqld.sock` | Layanan MySQL/MariaDB mati | Jalankan `sudo systemctl start mysql` (atau `startmariadb` / XAMPP) |
| `401 {"pesan":"Kunci API tidak valid"}` | Header `X-API-Key` belum diisi/dicentang atau beda dengan `.env` | Cek tab **Headers** di Bruno & samakan dengan `API_KEY` di `backend/.env` |
| `400 {"pesan":"Judul wajib diisi..."}` padahal sudah mengetik | Tab Body di Bruno masih `No Body` | Ubah dropdown `No Body ▾` menjadi `JSON` di tab **Body** |
| `404 {"pesan":"Endpoint tidak ditemukan"}` | Server tidak dijalankan lewat `backend/index.php` atau URL salah | Pastikan menjalankan `php -S 0.0.0.0:8080 backend/index.php` |
| `500 {"pesan":"Koneksi database gagal"}` | `DB_USER`/`DB_PASS`/`DB_NAME` salah atau DB belum di-import | Cek `backend/.env` dan pastikan `student_task_manager.sql` sudah di-import |
