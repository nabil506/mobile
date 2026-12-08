# Student Task Manager

Aplikasi manajemen tugas kuliah berbasis **Android (Kotlin)** yang terhubung ke **REST API PHP + MySQL** menggunakan **Retrofit 2 + Gson + OkHttp + Kotlin Coroutines**. Dilengkapi autentikasi **Login & Register**, manajemen tugas, subtugas, mata kuliah, kalender deadline, profil mahasiswa, dan preferensi pengingat.

Panduan ini disusun agar bisa langsung dijalankan di **Windows** maupun **Linux**, serta dapat diuji menggunakan **Bruno**, **Postman**, **`curl`**, maupun **Android Studio Emulator**.

---

## Daftar Isi
1. [Gambaran & Struktur Proyek](#gambaran--struktur-proyek)
2. [Persiapan Awal (Prasyarat)](#persiapan-awal-prasyarat)
3. [Setup & Koneksi Database MySQL (Windows & Linux)](#setup--koneksi-database-mysql-windows--linux)
4. [Akun Dummy Default (Login Demo)](#akun-dummy-default-login-demo)
5. [Konfigurasi Environment (`.env`)](#konfigurasi-environment-env)
6. [Menjalankan Server REST API](#menjalankan-server-rest-api)
7. [Aturan Autentikasi & Format Respons](#aturan-autentikasi--format-respons)
8. [Daftar Lengkap Endpoint REST API](#daftar-lengkap-endpoint-rest-api)
9. [Cara Uji REST API di Bruno & Postman](#cara-uji-rest-api-di-bruno--postman)
10. [Cara Uji REST API via Terminal (`curl`)](#cara-uji-rest-api-via-terminal-curl)
11. [Menjalankan Aplikasi Android](#menjalankan-aplikasi-android)
12. [Panduan Git (Pull & Kembali ke Commit Sebelum/Sesudah)](#panduan-git-pull--kembali-ke-commit-sebelumsesudah)
13. [Troubleshooting (Solusi Masalah Umum)](#troubleshooting-solusi-masalah-umum)

---

## Gambaran & Struktur Proyek

Repositori ini berisi dua bagian utama: aplikasi Android di folder `app/` dan backend REST API di folder `backend/`.

```text
student_task_manager/
├── app/                                # Aplikasi Android (Kotlin, ViewBinding, Retrofit, XML)
│   ├── build.gradle.kts                # Konfigurasi API_BASE_URL & API_KEY
│   └── src/main/java/com/example/student_task_manager/
│       ├── MainActivity.kt             # Pengarah awal (LoginActivity / BerandaActivity)
│       ├── LoginActivity.kt            # Layar masuk akun + isi otomatis akun demo
│       ├── RegisterActivity.kt         # Layar pendaftaran akun mahasiswa baru
│       ├── BerandaActivity.kt          # Ringkasan tugas, pomodoro, & deadline terdekat
│       ├── DaftarTugasActivity.kt      # Daftar tugas, pencarian, filter status, & urutkan
│       ├── TambahTugasActivity.kt      # Form tambah dan edit tugas
│       ├── DetailTugasActivity.kt      # Detail tugas, progres subtugas, & lampiran
│       ├── KalenderActivity.kt         # Kalender deadline bulanan
│       ├── PengaturanActivity.kt       # Profil mahasiswa, notifikasi, tema, & logout
│       ├── data/TaskRepository.kt      # Sinkronisasi REST API + cache SharedPreferences
│       ├── model/TaskModels.kt         # Model data domain Kotlin
│       ├── network/
│       │   ├── ApiClient.kt            # OkHttp + header X-API-Key & Authorization Bearer
│       │   ├── ApiModels.kt            # Request/Response DTO Retrofit & Gson
│       │   ├── ApiMappers.kt           # Konversi DTO <-> model domain
│       │   └── TaskApiService.kt       # Definisi endpoint Retrofit
│       └── util/                       # Helper tanggal & navigasi antar layar
├── backend/                            # Backend REST API (PHP Native + MySQL PDO)
│   ├── config/
│   │   ├── Database.php                # Membaca .env & membuka koneksi PDO ke MySQL
│   │   └── Helper.php                  # JSON response, baca body, validasi API Key & Bearer token
│   ├── controllers/
│   │   ├── AuthController.php          # Endpoint /auth/login, /auth/register, /auth/me, /auth/logout
│   │   ├── MetaController.php          # Endpoint /health, /bootstrap, /courses, /profile, /preferences
│   │   └── TaskController.php          # Endpoint CRUD /tasks dan /tasks/subtasks per user
│   ├── core/
│   │   └── Route.php                   # Pencocokan URL & method HTTP ke controller
│   ├── routes/
│   │   └── api.php                     # Daftar seluruh URL endpoint API
│   ├── .env                            # Konfigurasi lokal (rahasia, diabaikan oleh .gitignore)
│   ├── .env.example                    # Contoh template isi .env
│   └── index.php                       # Pintu masuk utama server PHP
├── student_task_manager.sql            # File skema MySQL + data contoh + akun dummy admin
├── .gitignore
└── README.md
```

---

## Persiapan Awal (Prasyarat)

Pastikan perangkat sudah memiliki komponen berikut:

* **PHP 8.0+** *(bawaan XAMPP terbaru atau instalasi PHP mandiri)* dengan ekstensi `pdo_mysql`, `json`, dan `mbstring` aktif.
* **MySQL 8.0+** atau **MariaDB 10.4+** *(bisa menggunakan XAMPP, Laragon, atau MySQL sistem)*.
* **Bruno** atau **Postman** untuk menguji API secara visual.
* **Android Studio** untuk membuka dan menjalankan aplikasi Android di emulator atau perangkat fisik.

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
* **2 trigger** (`trg_after_user_insert`, `trg_before_task_update`) dan **1 stored procedure** (`sp_hapus_semua_tugas_selesai`)
* **Data contoh awal** untuk user `admin` (`Bagus Pratama`, 5 mata kuliah, 5 tugas awal beserta subtugas & lampiran)

### Bagaimana Koneksi Database Bekerja di Backend?
Kelas `Database` pada [backend/config/Database.php](backend/config/Database.php) membaca pengaturan dari `backend/.env` lalu membuka koneksi **PDO** (*Singleton Pattern*—koneksi hanya dibuka sekali per request). Semua query di controller ditulis dengan *prepared statement* (`$this->pdo->prepare($query)`) agar aman dari SQL Injection.

---

## Akun Dummy Default (Login Demo)

Untuk langsung mencoba aplikasi Android maupun API tanpa perlu mendaftar dulu, gunakan akun dummy bawaan yang sudah tersimpan di `student_task_manager.sql`:

| Field | Nilai |
| :--- | :--- |
| **Username** | `admin` |
| **Password** | `admin123` |
| **Email** | `bagus.pratama@ui.ac.id` |
| **Nama Lengkap** | `Bagus Pratama` |

> **Tips di Layar Login Android:** Kamu juga bisa langsung mengetuk kotak **Akun Demo** di halaman Login untuk mengisi `admin` dan `admin123` secara otomatis. Saat mendaftar akun baru melalui layar **Daftar Akun** (`POST /auth/register`), backend otomatis membuatkan 1 semester aktif dan 5 mata kuliah awal untuk akun baru tersebut.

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
> * Nilai `API_KEY` harus sama dengan `API_KEY` di `app/build.gradle.kts` (`task-manager-dev-key`).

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

Biarkan jendela terminal tetap terbuka selama menggunakan emulator Android atau menguji API.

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

2. **Header Sesi Pengguna (`Authorization: Bearer <token>`):**
   Setelah memanggil `POST /auth/login` atau `POST /auth/register`, server mengembalikan `token`. Kirimkan header berikut pada endpoint terproteksi agar data tugas, mata kuliah, profil, dan preferensi terikat ke akun yang sedang login:
   ```text
   Authorization: Bearer <token-dari-login-atau-register>
   ```

3. **Format Error Seragam:**
   Setiap error selalu dikirim dalam JSON dengan kunci `"pesan"`:
   ```json
   {
     "pesan": "Username atau password salah"
   }
   ```

4. **Arti Status Code HTTP:**
   * `200 OK` — Permintaan berhasil (`GET`, `PUT`, `PATCH`, `DELETE`, `POST /auth/login`, `POST /auth/logout`)
   * `201 Created` — Data baru berhasil disimpan (`POST /auth/register`, `POST /tasks`, `POST /courses`, `POST /tasks/subtasks`)
   * `400 Bad Request` — Input tidak lengkap, format salah, atau JSON rusak
   * `401 Unauthorized` — `X-API-Key` salah, login gagal, atau token Bearer tidak valid
   * `404 Not Found` — Endpoint atau ID data tidak ditemukan
   * `405 Method Not Allowed` — HTTP Method tidak sesuai dengan endpoint
   * `409 Conflict` — Username, email, atau NIM sudah terdaftar saat registrasi
   * `500 Internal Server Error` — Database mati atau kredensial `.env` salah

---

## Daftar Lengkap Endpoint REST API

### 1. Health Check & Bootstrap
| Method | Endpoint | Auth | Fungsi |
| :--- | :--- | :---: | :--- |
| `GET` | `/` atau `/health` | Tidak | Memastikan server PHP dan koneksi MySQL hidup |
| `GET` | `/bootstrap` | API Key (+ Bearer) | Mengambil seluruh data awal user aktif (profil, preferensi, ringkasan beranda, mata kuliah, kategori, tugas, tips belajar, & notifikasi) |

### 2. Autentikasi (`Auth`)
| Method | Endpoint | Auth | Keterangan |
| :--- | :--- | :---: | :--- |
| `POST` | `/auth/login` | API Key | Login menggunakan `username` (atau `email`) dan `password` |
| `POST` | `/auth/register` | API Key | Daftar akun baru + otomatis membuat semester aktif & 5 mata kuliah awal |
| `GET` | `/auth/me` | API Key + Bearer | Ambil profil pengguna yang sedang login |
| `POST` | `/auth/logout` | API Key + Bearer | Menghapus sesi `api_token` aktif |

Contoh body JSON `POST /auth/login`:
```json
{
  "username": "admin",
  "password": "admin123"
}
```

Contoh body JSON `POST /auth/register`:
```json
{
  "username": "budi.santoso",
  "nama_lengkap": "Budi Santoso",
  "email": "budi.santoso@ui.ac.id",
  "password": "password123",
  "nim": "2106019999",
  "program_studi": "Teknik Informatika",
  "universitas": "Universitas Indonesia",
  "semester_saat_ini": 3
}
```

### 3. Mata Kuliah (`Courses`)
| Method | Endpoint | Auth | Keterangan |
| :--- | :--- | :---: | :--- |
| `GET` | `/courses` | API Key (+ Bearer) | Daftar mata kuliah semester aktif milik user |
| `POST` | `/courses` | API Key (+ Bearer) | Tambah mata kuliah baru (`kode_mk` & `nama_mk` wajib) |

### 4. Tugas (`Tasks`)
| Method | Endpoint | Auth | Keterangan |
| :--- | :--- | :---: | :--- |
| `GET` | `/tasks` | API Key (+ Bearer) | Semua tugas milik user. Mendukung `?q=kata` dan `?status=...` |
| `GET` | `/tasks?id=1` atau `/tasks/detail?id=1` | API Key (+ Bearer) | Detail 1 tugas lengkap beserta `subtasks` dan `attachments` |
| `POST` | `/tasks` | API Key (+ Bearer) | Tambah tugas baru (bisa sekaligus mengirim array `subtasks`) |
| `PUT` | `/tasks?id=1` | API Key (+ Bearer) | Ubah seluruh kolom utama tugas |
| `PATCH` | `/tasks?id=1` | API Key (+ Bearer) | Ubah sebagian kolom tugas yang dikirim saja |
| `PATCH` | `/tasks/toggle?id=1` | API Key (+ Bearer) | Balik status tugas (`selesai` ↔ `sedang_dikerjakan`) |
| `DELETE` | `/tasks?id=1` | API Key (+ Bearer) | Hapus 1 tugas |
| `DELETE` | `/tasks/completed` | API Key (+ Bearer) | Hapus semua tugas milik user yang berstatus `selesai` |

### 5. Subtugas (`SubTasks`)
| Method | Endpoint | Auth | Keterangan |
| :--- | :--- | :---: | :--- |
| `POST` | `/tasks/subtasks?id=1` | API Key (+ Bearer) | Tambah subtugas pada tugas `id=1`. Body: `{"judul": "Uji coba emulator"}` |
| `PATCH` | `/tasks/subtasks/toggle?id=1&subTaskId=3` | API Key (+ Bearer) | Centang/batal centang subtugas (otomatis memperbarui progres & status tugas induk) |
| `DELETE` | `/tasks/subtasks?id=1&subTaskId=3` | API Key (+ Bearer) | Hapus 1 subtugas |

### 6. Profil Mahasiswa & Pengaturan (`Profile & Preferences`)
| Method | Endpoint | Auth | Keterangan |
| :--- | :--- | :---: | :--- |
| `GET` | `/profile` | API Key (+ Bearer) | Ambil profil mahasiswa aktif |
| `PUT` | `/profile` | API Key (+ Bearer) | Ubah profil (`nim`, `nama_lengkap`, `email`, `program_studi`, `universitas`, `semester_saat_ini`, `status_akademik`) |
| `GET` | `/preferences` | API Key (+ Bearer) | Ambil preferensi notifikasi & tema |
| `PUT` | `/preferences` | API Key (+ Bearer) | Ubah pengaturan (`notif_deadline_aktif`, `notif_ringkasan_harian_aktif`, `waktu_ringkasan_harian`, `interval_pengingat_menit`, `tema`: `terang`/`gelap`/`sistem`) |

---

## Cara Uji REST API di Bruno & Postman

Pastikan server PHP (`php -S 0.0.0.0:8080 backend/index.php`) sudah menyala sebelum menguji. Mulai uji dari `/health`, lalu `/auth/login` untuk mendapatkan token.

### Menggunakan Bruno / Postman
1. Buat request `POST` ke `http://localhost:8080/auth/login`.
2. Di tab **Headers**, tambahkan:
   * `X-API-Key`: `task-manager-dev-key`
3. Di tab **Body** (format **JSON**), isi:
   ```json
   {
     "username": "admin",
     "password": "admin123"
   }
   ```
4. Klik **Send**, lalu salin nilai `token` dari response.
5. Untuk endpoint lain (misal `GET /bootstrap` atau `POST /tasks`), tambahkan header `Authorization`: `Bearer <token>` bersama `X-API-Key: task-manager-dev-key`.

---

## Cara Uji REST API via Terminal (`curl`)

### Linux / Git Bash (Windows)
```bash
# 1. Cek koneksi server & MySQL (tanpa API key)
curl -i http://localhost:8080/health

# 2. Login akun dummy admin / admin123
curl -i -H "X-API-Key: task-manager-dev-key" -H "Content-Type: application/json" -X POST \
  -d '{"username":"admin","password":"admin123"}' \
  http://localhost:8080/auth/login

# 3. Ambil seluruh data awal menggunakan Bearer token hasil login
curl -i -H "X-API-Key: task-manager-dev-key" -H "Authorization: Bearer <TOKEN>" \
  http://localhost:8080/bootstrap

# 4. Tambah tugas baru (POST -> 201 Created)
curl -i -H "X-API-Key: task-manager-dev-key" -H "Authorization: Bearer <TOKEN>" \
  -H "Content-Type: application/json" -X POST \
  -d '{"judul":"Uji Curl","course_id":1,"deadline_at":"2026-12-15 23:59:00","prioritas":"tinggi"}' \
  http://localhost:8080/tasks
```

### Windows Command Prompt (CMD)
Pada CMD Windows, tanda kutip luar JSON memakai tanda petik ganda (`\"` di dalam):
```bat
curl.exe -i http://localhost:8080/health
curl.exe -i -H "X-API-Key: task-manager-dev-key" -H "Content-Type: application/json" -X POST -d "{\"username\":\"admin\",\"password\":\"admin123\"}" http://localhost:8080/auth/login
```

---

## Menjalankan Aplikasi Android

1. Pastikan layanan **MySQL** menyala dan server PHP dijalankan:
   ```bash
   php -S 0.0.0.0:8080 backend/index.php
   ```
2. Buka folder `student_task_manager` di **Android Studio** dan tunggu **Gradle Sync** selesai.
3. Pilih emulator (misalnya `Pixel 7`) atau HP fisik (USB Debugging aktif), lalu klik **Run ▶**.
   * **Emulator:** Otomatis mengarah ke `http://10.0.2.2:8080/` (konfigurasi default di `app/build.gradle.kts`).
   * **HP Fisik:** Ubah `API_BASE_URL` di `app/build.gradle.kts` ke `http://<IP-LAPTOP>:8080/`.
4. Saat aplikasi terbuka pertama kali, layar **Login** akan tampil. Kamu bisa masuk memakai akun dummy **`admin` / `admin123`** atau mendaftar akun baru di layar **Daftar Akun**.
5. Untuk menjalankan unit test & build debug dari terminal:
   * **Windows:** `gradlew.bat testDebugUnitTest assembleDebug`
   * **Linux:** `./gradlew testDebugUnitTest assembleDebug`

---

## Panduan Git (Pull & Kembali ke Commit Sebelum/Sesudah)

### 1. Mengambil Update Terbaru (`git pull`)
```bash
git pull origin main
```
Jika ada perubahan lokal sementara yang bentrok saat `pull`:
```bash
git stash
git pull origin main
git stash pop
```

### 2. Melihat Daftar Riwayat Commit
```bash
git log --oneline -n 10
```
Referensi commit penting pada repo ini:
* `568293d` — Commit sebelum integrasi Retrofit & fitur Login/Register
* `c8954f1` — Commit penambahan fitur Login/Register, akun dummy `admin`/`admin123`, & integrasi penuh API

### 3. Berpindah Sementara ke Commit Sebelumnya & Kembali ke Terbaru (Aman)
Untuk mengecek atau menjalankan kondisi kode di commit sebelumnya tanpa menghapus riwayat:
```bash
# Pindah sementara ke commit sebelumnya (contoh: 568293d)
git checkout 568293d

# Kembali ke commit terbaru (sesudah) di branch main
git switch main
# atau: git checkout main
```

### 4. Rollback Permanen Lokal ke Commit Sebelumnya & Kembali Lagi ke Sesudahnya
> **Peringatan:** `git reset --hard` akan menimpa file di working directory dan menghapus perubahan lokal yang belum di-commit.
```bash
# Kembalikan branch lokal ke commit tertentu (mis. sebelum Login/Register)
git reset --hard 568293d

# Kembali lagi ke commit terbaru di GitHub (sesudah)
git reset --hard origin/main
# atau: git pull origin main
```
Untuk melihat riwayat perpindahan HEAD lokal jika perlu kembali ke commit lokal tertentu:
```bash
git reflog
```

### 5. Membatalkan Commit di Remote Secara Aman (`git revert`)
Jika perubahan sudah ter-push ke GitHub dan ingin dibatalkan tanpa `force-push`:
```bash
git revert <HASH_COMMIT>
git push origin main
```

---

## Troubleshooting (Solusi Masalah Umum)

| Masalah yang Muncul | Penyebab Umum | Cara Mengatasi |
| :--- | :--- | :--- |
| `Tidak dapat terhubung ke server API` di emulator | Server PHP belum dijalankan atau terminalnya tertutup | Jalankan `php -S 0.0.0.0:8080 backend/index.php` di folder proyek |
| `ERROR 2002 ... mysqld.sock` | Layanan MySQL/MariaDB belum menyala | Nyalakan MySQL di XAMPP Control Panel (Windows) atau `sudo systemctl start mysql` (Linux) |
| `401 {"pesan":"Kunci API tidak valid"}` | Header `X-API-Key` belum diisi atau beda dengan `.env` | Samakan nilai header `X-API-Key` dengan `API_KEY` di `backend/.env` |
| `401 {"pesan":"Username atau password salah"}` | Database belum di-import ulang atau password masih placeholder lama | Import ulang `student_task_manager.sql` dan pastikan user `admin` memiliki hash bcrypt valid |
| `404 {"pesan":"Endpoint tidak ditemukan"}` | Server PHP dijalankan tanpa menyertakan `backend/index.php` | Pastikan perintahnya lengkap: `php -S 0.0.0.0:8080 backend/index.php` |
| `500 {"pesan":"Koneksi database gagal"}` | Password/user di `backend/.env` salah atau SQL belum di-import | Cek ulang `DB_USER`, `DB_PASS`, `DB_NAME` di `backend/.env` dan pastikan `student_task_manager.sql` sudah di-import |
