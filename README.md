# Student Task Manager

Aplikasi manajemen tugas kuliah berbasis **Android (Kotlin)** yang dilengkapi **REST API PHP + MySQL** untuk mengelola daftar tugas, subtugas, mata kuliah, profil mahasiswa, hingga preferensi pengingat.

Panduan ini disusun agar bisa langsung dijalankan di **Windows** maupun **Linux**, serta dapat diuji menggunakan **Bruno**, **Postman**, maupun **`curl`**.

---

## Daftar Isi
1. [Gambaran & Struktur Proyek](#gambaran--struktur-proyek)
2. [Persiapan Awal (Prasyarat)](#persiapan-awal-prasyarat)
3. [Setup & Koneksi Database MySQL (Windows & Linux)](#setup--koneksi-database-mysql-windows--linux)
4. [Konfigurasi Environment (`.env`)](#konfigurasi-environment-env)
5. [Menjalankan Server REST API](#menjalankan-server-rest-api)
6. [Aturan Autentikasi & Format Respons](#aturan-autentikasi--format-respons)
7. [Daftar Lengkap Endpoint REST API](#daftar-lengkap-endpoint-rest-api)
8. [Cara Uji REST API di Bruno & Postman](#cara-uji-rest-api-di-bruno--postman)
9. [Cara Uji REST API via Terminal (`curl`)](#cara-uji-rest-api-via-terminal-curl)
10. [Menjalankan Aplikasi Android](#menjalankan-aplikasi-android)
11. [Troubleshooting (Solusi Masalah Umum)](#troubleshooting-solusi-masalah-umum)

---

## Gambaran & Struktur Proyek

Repositori ini berisi dua bagian utama: aplikasi Android di folder `app/` dan backend REST API di folder `backend/`.

```text
student_task_manager/
├── app/                                # Aplikasi Android (Kotlin, ViewBinding, XML)
│   └── src/main/java/com/example/student_task_manager/
│       ├── BerandaActivity.kt          # Ringkasan tugas, pomodoro, & deadline terdekat
│       ├── DaftarTugasActivity.kt      # Daftar tugas, pencarian, filter status, & urutkan
│       ├── TambahTugasActivity.kt      # Form tambah dan edit tugas
│       ├── DetailTugasActivity.kt      # Detail tugas, progres subtugas, & lampiran
│       ├── KalenderActivity.kt         # Kalender deadline bulanan
│       ├── PengaturanActivity.kt       # Profil mahasiswa, notifikasi, & tema aplikasi
│       ├── data/TaskRepository.kt      # Penyimpanan data lokal sementara (SharedPreferences)
│       └── model/TaskModels.kt         # Model data Kotlin
├── backend/                            # Backend REST API (PHP Native + MySQL PDO)
│   ├── config/
│   │   ├── Database.php                # Membaca .env & membuka koneksi PDO ke MySQL
│   │   └── Helper.php                  # Mengirim JSON, membaca body request, & cek API Key
│   ├── controllers/
│   │   ├── MetaController.php          # Endpoint /health, /bootstrap, /courses, /profile, /preferences
│   │   └── TaskController.php          # Endpoint CRUD /tasks dan /tasks/subtasks
│   ├── core/
│   │   └── Route.php                   # Pencocokan URL & method HTTP ke controller
│   ├── routes/
│   │   └── api.php                     # Daftar seluruh URL endpoint API
│   ├── .env                            # Konfigurasi lokal (rahasia, diabaikan oleh .gitignore)
│   ├── .env.example                    # Contoh template isi .env
│   └── index.php                       # Pintu masuk utama server PHP
├── student_task_manager.sql            # File skema MySQL + data contoh awal
├── .gitignore
└── README.md
```

---

## Persiapan Awal (Prasyarat)

Pastikan perangkat sudah memiliki komponen berikut:

* **PHP 8.0+** *(bawaan XAMPP terbaru atau instalasi PHP mandiri)* dengan ekstensi `pdo_mysql`, `json`, dan `mbstring` aktif.
* **MySQL 8.0+** atau **MariaDB 10.4+** *(bisa menggunakan XAMPP, Laragon, atau MySQL sistem)*.
* **Bruno** atau **Postman** untuk menguji API secara visual.
* **Android Studio** untuk membuka dan menjalankan aplikasi Android.

Cek apakah PHP sudah dikenali di terminal (**CMD / PowerShell** di Windows atau **Terminal** di Linux):
```bash
php -v
```

### Jika Belum Punya PHP di Laptop
* **Windows (Rekomendasi pakai XAMPP — sudah dapat PHP, MySQL, dan phpMyAdmin sekaligus):**
  1. Unduh dan pasang **XAMPP** (versi PHP 8.x), atau lewat PowerShell:
     ```powershell
     winget install ApacheFriends.Xampp.8.2
     ```
  2. Setelah terpasang, PHP ada di `C:\xampp\php\php.exe`. Kamu bisa menambah `C:\xampp\php` ke *Environment Variables (Path)* agar perintah `php` bisa dipanggil dari folder mana saja, atau mengetik `C:\xampp\php\php.exe` langsung.
* **Linux (Ubuntu / Debian):**
  ```bash
  sudo apt update
  sudo apt install php php-mysql php-mbstring
  ```
* **Jika hanya ingin mencoba aplikasi Android-nya tanpa menginstal PHP/MySQL:**
  Kamu tetap bisa langsung membuka dan menjalankan proyek di Android Studio, karena saat ini aplikasi mobile masih memakai penyimpanan lokal di HP (`SharedPreferences`).

---

## Setup & Koneksi Database MySQL (Windows & Linux)

### Langkah 1: Jalankan Layanan MySQL
* **Windows (XAMPP):**
  1. Buka **XAMPP Control Panel**.
  2. Klik **Start** pada baris **MySQL** (dan klik **Start** pada **Apache** jika ingin mengimpor database lewat phpMyAdmin).
* **Linux (MySQL / MariaDB sistem):**
  ```bash
  sudo systemctl start mysql
  ```
  *(Jika memakai MariaDB, ganti `mysql` dengan `mariadb`. Jika memakai XAMPP di Linux, jalankan `sudo /opt/lampp/lampp startmysql`.)*

### Langkah 2: Import File `student_task_manager.sql`
Kamu bisa memilih **Cara Visual (phpMyAdmin)** yang berlaku sama di Windows & Linux, atau **Cara Terminal**.

* **Cara A — Via phpMyAdmin (Paling Mudah untuk Windows & Linux):**
  1. Buka browser dan akses `http://localhost/phpmyadmin`.
  2. Klik tab **Import** (Impor) di menu atas.
  3. Klik **Choose File** → pilih file `student_task_manager.sql` dari folder proyek.
  4. Gulir ke bawah lalu klik **Import / Go**.

* **Cara B — Via Terminal / Command Prompt:**
  * **Windows (XAMPP):**
    ```bat
    C:\xampp\mysql\bin\mysql.exe -u root < student_task_manager.sql
    ```
  * **Linux:**
    ```bash
    mysql -u root -p < student_task_manager.sql
    ```

Setelah berhasil di-import, database `student_task_manager` otomatis terisi:
* **14 tabel** (`users`, `semesters`, `courses`, `task_categories`, `tasks`, `subtasks`, `task_attachments`, `notifications`, `user_settings`, `user_integrations`, `course_modules`, `pomodoro_sessions`, `study_tips`, `user_feedbacks`)
* **2 view** (`v_task_details` dan `v_dashboard_summary`) untuk menghitung sisa hari deadline dan persentase progres secara otomatis
* **3 trigger** dan **1 stored procedure**
* **Data contoh awal** (`Bagus Pratama`, 6 mata kuliah, 8 tugas beserta subtugas & lampiran)

### Bagaimana Koneksi Database Bekerja di Backend?
Kelas `Database` pada [backend/config/Database.php](backend/config/Database.php) membaca pengaturan dari `backend/.env` lalu membuka koneksi **PDO** (*Singleton Pattern*—koneksi hanya dibuka sekali per request). Semua query di controller ditulis dengan *prepared statement* (`$this->pdo->prepare($query)`) agar aman dari SQL Injection.

---

## Konfigurasi Environment (`.env`)

File `.env` dipakai menyimpan kredensial database dan kunci API agar tidak tertulis langsung di kode program dan tidak ter-push ke GitHub (sudah dilindungi oleh `.gitignore`).

### 1. Salin Template `.env.example` Menjadi `.env`
* **Windows (Command Prompt / CMD):**
  ```bat
  copy backend\.env.example backend\.env
  ```
* **Windows (PowerShell / Git Bash) atau Linux:**
  ```bash
  cp backend/.env.example backend/.env
  ```
*(Atau salin file `backend/.env.example` secara manual lalu ubah namanya menjadi `.env`.)*

### 2. Sesuaikan Isi `backend/.env`
Buka `backend/.env` di editor teks (VS Code / Notepad), lalu sesuaikan:
```env
DB_HOST=localhost
DB_NAME=student_task_manager
DB_USER=root
DB_PASS=
API_KEY=task-manager-dev-key
```
> **Penting:**
> * Jika MySQL-mu tidak memakai password (default XAMPP), biarkan `DB_PASS=` kosong.
> * Jika MySQL-mu memakai password (mis. `nabil12345`), isi `DB_PASS=nabil12345`.
> * Nilai `API_KEY` bebas kamu tentukan, asalkan nanti disamakan dengan header `X-API-Key` saat menguji di Bruno/Postman.

---

## Menjalankan Server REST API

Buka terminal di **folder root proyek (`student_task_manager`)**, lalu jalankan:

* **Windows (CMD / PowerShell / Git Bash) & Linux:**
  ```bash
  php -S 0.0.0.0:8080 backend/index.php
  ```
* **Alternatif Windows jika PHP tidak ada di PATH:**
  ```bat
  C:\xampp\php\php.exe -S 0.0.0.0:8080 backend/index.php
  ```

Biarkan jendela terminal tetap terbuka selama kamu menguji API.

### Alamat Akses Server
| Perangkat Pengakses | Alamat URL | Keterangan |
| :--- | :--- | :--- |
| Laptop (Bruno, Postman, Browser) | `http://localhost:8080` | Akses lokal di komputer yang sama |
| Emulator Android | `http://10.0.2.2:8080` | `10.0.2.2` adalah alamat laptop dari dalam emulator |
| HP Fisik (Wi-Fi sama) | `http://<IP-LAPTOP>:8080` | Cek IP laptop: ketik `ipconfig` (Windows) atau `hostname -I` (Linux) |

---

## Aturan Autentikasi & Format Respons

1. **Wajib Header `X-API-Key`:**
   Selain `GET /` dan `GET /health`, seluruh endpoint mewajibkan header:
   ```text
   X-API-Key: task-manager-dev-key
   ```
   Jika header lupa dikirim atau nilainya tidak sama dengan `API_KEY` di `backend/.env`, server langsung membalas `401 Unauthorized` sebelum menyentuh database.

2. **Format Error Seragam:**
   Setiap error selalu dikirim dalam JSON dengan kunci `"pesan"`:
   ```json
   {
     "pesan": "Kunci API tidak valid"
   }
   ```

3. **Arti Status Code HTTP:**
   * `200 OK` — Permintaan berhasil (`GET`, `PUT`, `PATCH`, `DELETE`)
   * `201 Created` — Data baru berhasil disimpan (`POST`)
   * `400 Bad Request` — Input tidak lengkap, format salah, atau JSON rusak
   * `401 Unauthorized` — Header `X-API-Key` salah atau tidak ada
   * `404 Not Found` — Endpoint atau ID data tidak ditemukan
   * `405 Method Not Allowed` — HTTP Method tidak sesuai dengan endpoint
   * `500 Internal Server Error` — Database mati atau kredensial `.env` salah

---

## Daftar Lengkap Endpoint REST API

### 1. Health Check & Bootstrap
| Method | Endpoint | Auth | Fungsi |
| :--- | :--- | :---: | :--- |
| `GET` | `/` atau `/health` | Tidak | Memastikan server PHP dan koneksi MySQL hidup |
| `GET` | `/bootstrap` | Ya | Mengambil seluruh data awal (profil, preferensi, ringkasan beranda, mata kuliah, kategori, tugas, tips belajar, & notifikasi) dalam 1 panggilan |

Contoh respons `GET /health`:
```json
{
  "status": "ok",
  "database": "student_task_manager",
  "waktu": "2026-12-01 08:00:00"
}
```

### 2. Mata Kuliah (`Courses`)
| Method | Endpoint | Auth | Keterangan |
| :--- | :--- | :---: | :--- |
| `GET` | `/courses` | Ya | Daftar mata kuliah semester aktif |
| `POST` | `/courses` | Ya | Tambah mata kuliah baru (`kode_mk` & `nama_mk` wajib) |

Contoh body JSON `POST /courses`:
```json
{
  "kode_mk": "IF3050",
  "nama_mk": "Pemrograman Web Lanjut",
  "nama_dosen": "Dr. Andi Pratama, M.Kom.",
  "sks": 3,
  "warna_hex": "#2563EB"
}
```

### 3. Tugas (`Tasks`)
| Method | Endpoint | Auth | Keterangan |
| :--- | :--- | :---: | :--- |
| `GET` | `/tasks` | Ya | Semua tugas. Mendukung `?q=kata` (cari) dan `?status=...` (filter) |
| `GET` | `/tasks?id=1` atau `/tasks/detail?id=1` | Ya | Detail 1 tugas lengkap beserta `subtasks` dan `attachments` |
| `POST` | `/tasks` | Ya | Tambah tugas baru (bisa sekaligus mengirim array `subtasks`) |
| `PUT` | `/tasks?id=1` | Ya | Ubah seluruh kolom utama tugas |
| `PATCH` | `/tasks?id=1` | Ya | Ubah sebagian kolom tugas yang dikirim saja |
| `PATCH` | `/tasks/toggle?id=1` | Ya | Balik status tugas (`selesai` ↔ `sedang_dikerjakan`) |
| `DELETE` | `/tasks?id=1` | Ya | Hapus 1 tugas |
| `DELETE` | `/tasks/completed` | Ya | Hapus semua tugas yang berstatus `selesai` |

Contoh body JSON `POST /tasks`:
```json
{
  "judul": "Latihan REST API Mobile",
  "course_id": 1,
  "deskripsi": "Uji coba simpan tugas ke MySQL",
  "deadline_at": "2026-12-10 23:59:00",
  "prioritas": "tinggi",
  "subtasks": [
    "Siapkan database",
    "Uji endpoint di Postman/Bruno"
  ]
}
```

Contoh body JSON `PUT /tasks?id=1`:
```json
{
  "judul": "Proyek Akhir Aplikasi Mobile (Revisi)",
  "course_id": 1,
  "deskripsi": "Implementasi Retrofit + MySQL + UI lengkap",
  "deadline_at": "2026-12-12 23:59:00",
  "prioritas": "tinggi",
  "status": "sedang_dikerjakan",
  "is_reminder_aktif": 1
}
```

Contoh body JSON `PATCH /tasks?id=1`:
```json
{
  "prioritas": "sedang"
}
```

### 4. Subtugas (`SubTasks`)
| Method | Endpoint | Auth | Keterangan |
| :--- | :--- | :---: | :--- |
| `POST` | `/tasks/subtasks?id=1` | Ya | Tambah subtugas pada tugas `id=1`. Body: `{"judul": "Uji coba emulator"}` |
| `PATCH` | `/tasks/subtasks/toggle?id=1&subTaskId=3` | Ya | Centang/batal centang subtugas (otomatis memperbarui progres & status tugas induk) |
| `DELETE` | `/tasks/subtasks?id=1&subTaskId=3` | Ya | Hapus 1 subtugas |

### 5. Profil Mahasiswa & Pengaturan (`Profile & Preferences`)
| Method | Endpoint | Auth | Keterangan |
| :--- | :--- | :---: | :--- |
| `GET` | `/profile` | Ya | Ambil profil mahasiswa aktif |
| `PUT` | `/profile` | Ya | Ubah profil (`nim`, `nama_lengkap`, `email`, `program_studi`, `universitas`, `semester_saat_ini`, `status_akademik`) |
| `GET` | `/preferences` | Ya | Ambil preferensi notifikasi & tema |
| `PUT` | `/preferences` | Ya | Ubah pengaturan (`notif_deadline_aktif`, `notif_ringkasan_harian_aktif`, `waktu_ringkasan_harian`, `interval_pengingat_menit`, `tema`: `terang`/`gelap`/`sistem`) |

---

## Cara Uji REST API di Bruno & Postman

Pastikan server PHP (`php -S 0.0.0.0:8080 backend/index.php`) sudah menyala sebelum menguji. Mulai uji dari `/health` dulu, baru ke endpoint lain.

### Menggunakan Bruno
1. Buka **Bruno** → buat atau buka Collection → klik **New Request** (`HTTP`).
2. Pilih HTTP Method (misalnya `POST`) dan isi URL: `http://localhost:8080/tasks`.
3. Buka tab **Headers**, tambahkan baris berikut dan **pastikan kotak di sebelah kirinya tercentang**:
   * **Name:** `X-API-Key`
   * **Value:** `task-manager-dev-key`
4. *(Khusus method `POST`, `PUT`, `PATCH`)* Buka tab **Body** → klik dropdown **`No Body ▾`** di sebelah kanan → ubah menjadi **`JSON`** → tempel JSON yang ingin dikirim.
5. Klik **Send**. Agar hasil respons berwarna dan rapi, ubah dropdown di kanan atas panel Response dari `HTML` menjadi **`JSON`**.

### Menggunakan Postman
1. Buka **Postman** → buat atau buka Collection → klik **Add Request**.
2. Pilih HTTP Method (misalnya `POST`) dan isi URL: `http://localhost:8080/tasks`.
3. Buka tab **Headers**, isi key-value berikut dan pastikan tercentang:
   * **Key:** `X-API-Key`
   * **Value:** `task-manager-dev-key`
4. *(Khusus method `POST`, `PUT`, `PATCH`)* Buka tab **Body** → pilih **`raw`** → klik dropdown **`Text ▾`** di ujung kanan → ubah menjadi **`JSON`** → tempel JSON yang ingin dikirim.
5. Klik **Send** untuk melihat status code dan respons JSON di panel bawah.

> **Tips Bruno & Postman:** Untuk menguji keamanan `401`, cukup **hilangkan centang** pada header `X-API-Key` lalu klik **Send** lagi.

---

## Cara Uji REST API via Terminal (`curl`)

### Linux / Git Bash (Windows)
```bash
# 1. Cek koneksi server & MySQL (tanpa API key)
curl -i http://localhost:8080/health

# 2. Tes akses tanpa API key (harus ditolak 401)
curl -i http://localhost:8080/tasks

# 3. Ambil semua tugas & cari kata kunci
curl -i -H "X-API-Key: task-manager-dev-key" http://localhost:8080/tasks
curl -i -H "X-API-Key: task-manager-dev-key" "http://localhost:8080/tasks?q=android"
curl -i -H "X-API-Key: task-manager-dev-key" "http://localhost:8080/tasks/detail?id=1"

# 4. Tambah tugas baru (POST -> 201 Created)
curl -i -H "X-API-Key: task-manager-dev-key" -H "Content-Type: application/json" -X POST \
  -d '{"judul":"Uji Curl","course_id":1,"deadline_at":"2026-12-15 23:59:00","prioritas":"tinggi"}' \
  http://localhost:8080/tasks

# 5. Toggle status selesai (PATCH)
curl -i -H "X-API-Key: task-manager-dev-key" -X PATCH "http://localhost:8080/tasks/toggle?id=1"
```

### Windows Command Prompt (CMD)
Pada CMD Windows, tanda kutip luar JSON memakai tanda petik ganda (`\"` di dalam):
```bat
curl.exe -i http://localhost:8080/health
curl.exe -i -H "X-API-Key: task-manager-dev-key" http://localhost:8080/tasks
curl.exe -i -H "X-API-Key: task-manager-dev-key" -H "Content-Type: application/json" -X POST -d "{\"judul\":\"Uji CMD\",\"course_id\":1,\"deadline_at\":\"2026-12-15 23:59:00\"}" http://localhost:8080/tasks
```
> **Tips Windows PowerShell:** Gunakan `curl.exe` (bukan `curl`), karena di PowerShell kata `curl` adalah singkatan `Invoke-WebRequest` yang format argumennya berbeda.

---

## Menjalankan Aplikasi Android

1. Buka folder `student_task_manager` di **Android Studio**.
2. Tunggu proses **Gradle Sync** selesai.
3. Pilih emulator (misalnya `Pixel 7`) atau HP fisik (USB Debugging aktif), lalu klik **Run ▶**.
4. Untuk menjalankan unit test dari terminal:
   * **Windows:** `gradlew.bat test`
   * **Linux:** `./gradlew test`

> ### Status Koneksi Aplikasi Mobile ke REST API Saat Ini
> * **Aplikasi Android (`app/`):** Sudah bisa langsung di-build dan dijalankan, namun saat ini datanya masih tersimpan **lokal/offline di HP** menggunakan `SharedPreferences` ([TaskRepository.kt](app/src/main/java/com/example/student_task_manager/data/TaskRepository.kt)).
> * **Backend REST API (`backend/`):** Seluruh endpoint yang sesuai dengan fitur aplikasi mobile (`/bootstrap`, `/tasks`, `/tasks/subtasks`, `/courses`, `/profile`, `/preferences`) **sudah siap** dan terhubung ke MySQL.
> * **Langkah Lanjutan untuk Menyambungkan Keduanya:** Saat ini di sisi Android belum terpasang library jaringan (**Retrofit + Gson**), izin `INTERNET`, maupun `usesCleartextTraffic="true"` di `AndroidManifest.xml`. Untuk membuat perubahan di aplikasi mobile langsung masuk ke MySQL, tambahkan Retrofit di `app/` dan arahkan `BASE_URL` emulator ke `http://10.0.2.2:8080/`.

---

## Troubleshooting (Solusi Masalah Umum)

| Masalah yang Muncul | Penyebab Umum | Cara Mengatasi |
| :--- | :--- | :--- |
| `connect ECONNREFUSED 127.0.0.1:8080` | Server PHP belum dijalankan atau terminalnya tertutup | Jalankan `php -S 0.0.0.0:8080 backend/index.php` di folder proyek |
| `ERROR 2002 ... mysqld.sock` | Layanan MySQL/MariaDB belum menyala | Nyalakan MySQL di XAMPP Control Panel (Windows) atau `sudo systemctl start mysql` (Linux) |
| `401 {"pesan":"Kunci API tidak valid"}` | Header `X-API-Key` belum diisi, belum dicentang, atau beda dengan `.env` | Periksa tab **Headers** di Bruno/Postman dan samakan dengan `API_KEY` di `backend/.env` |
| `400 {"pesan":"Judul wajib diisi..."}` padahal sudah mengetik | Body di Bruno masih `No Body`, atau di Postman belum diubah dari `Text` ke `JSON` | Di Bruno pilih `JSON`; di Postman pilih `raw` → `JSON` |
| `404 {"pesan":"Endpoint tidak ditemukan"}` | Server PHP dijalankan tanpa menyertakan `backend/index.php` | Pastikan perintahnya lengkap: `php -S 0.0.0.0:8080 backend/index.php` |
| `500 {"pesan":"Koneksi database gagal"}` | Password/user di `backend/.env` salah atau SQL belum di-import | Cek ulang `DB_USER`, `DB_PASS`, `DB_NAME` di `backend/.env` dan pastikan `student_task_manager.sql` sudah di-import |
