# Student Task Manager — Panduan Cara Pakai & Testing

Panduan praktis untuk menjalankan, memakai, dan menguji aplikasi **Student Task Manager** (Android Kotlin + REST API PHP + MySQL), termasuk pembuktian 5 poin tugas Pertemuan 12.

| Item | Keterangan |
| :--- | :--- |
| **Lokasi proyek** | `C:\Users\riyan\AndroidStudioProjects\mobile-main` |
| **Aplikasi Android** | Kotlin, `minSdk 30`, `targetSdk 37` |
| **Backend** | PHP Native + MySQL (PDO), server bawaan PHP |
| **Akun demo** | Username `admin` / Password `admin123` |
| **API Key** | `task-manager-dev-key` |
| **Alamat API emulator** | `http://10.0.2.2:8080/` |
| **Alamat API Postman/browser** | `http://localhost:8080` |

> Dokumen ini melengkapi `README.md` di dalam proyek. Fokus dokumen ini: **langkah pakai aplikasi** dan **skenario pengujian** untuk demo/tugas.

---

## Daftar Isi

1. [Prasyarat](#1-prasyarat)
2. [Setup Backend (Sekali Saja)](#2-setup-backend-sekali-saja)
3. [Menjalankan Aplikasi Android](#3-menjalankan-aplikasi-android)
4. [Cara Pakai Aplikasi](#4-cara-pakai-aplikasi)
5. [Testing 5 Poin Tugas](#5-testing-5-poin-tugas)
6. [Testing API via Postman / curl](#6-testing-api-via-postman--curl)
7. [Automated Test & Build](#7-automated-test--build)
8. [Checklist Demo Video 3 Menit](#8-checklist-demo-video-3-menit)
9. [Troubleshooting](#9-troubleshooting)
10. [Bukti yang Perlu Dikumpulkan](#10-bukti-yang-perlu-dikumpulkan)

---

## 1. Prasyarat

Pastikan sudah terpasang:

- **Android Studio** (beserta Android SDK & emulator).
- **PHP 8.0+** dengan ekstensi `pdo_mysql`, `json`, `mbstring`, `fileinfo`.
  - Jika memakai XAMPP: `C:\xampp\php\php.exe`.
- **MySQL 8.0+ / MariaDB 10.4+** (bisa dari XAMPP atau Laragon).
- **Postman** (opsional, untuk uji API).
- **Emulator Android 11+** (disarankan API 34/35/36) atau HP fisik.

Cek PHP dan MySQL:

```powershell
php -v
```

Jika `php` tidak dikenali, gunakan path lengkap XAMPP:

```powershell
C:\xampp\php\php.exe -v
```

---

## 2. Setup Backend (Sekali Saja)

### 2.1 Nyalakan MySQL

- **XAMPP:** buka XAMPP Control Panel → klik **Start** pada **MySQL**.
- **Layanan Windows:** pastikan service MySQL/MariaDB berjalan.
- Cek port 3306 sudah listen:

```powershell
netstat -ano | findstr ":3306"
```

### 2.2 Import Database

File SQL sudah membuat database otomatis (`CREATE DATABASE IF NOT EXISTS student_task_manager`).

**Cara A — phpMyAdmin (paling mudah):**

1. Buka `http://localhost/phpmyadmin`.
2. Klik tab **Import**.
3. Pilih file `C:\Users\riyan\AndroidStudioProjects\mobile-main\student_task_manager.sql`.
4. Klik **Import / Go**.

**Cara B — Terminal (Windows/XAMPP):**

```powershell
cd C:\Users\riyan\AndroidStudioProjects\mobile-main
C:\xampp\mysql\bin\mysql.exe -u root < student_task_manager.sql
```

Jika MySQL memakai password:

```powershell
C:\xampp\mysql\bin\mysql.exe -u root -p < student_task_manager.sql
```

Hasil import berisi 14 tabel, 2 view, trigger, stored procedure, dan data contoh (user `admin`, 5 mata kuliah, 5 tugas).

### 2.3 Buat `backend\.env`

Salin template lalu sesuaikan:

```powershell
cd C:\Users\riyan\AndroidStudioProjects\mobile-main
copy backend\.env.example backend\.env
```

Isi `backend\.env`:

```env
DB_HOST=localhost
DB_NAME=student_task_manager
DB_USER=root
DB_PASS=
API_KEY=task-manager-dev-key
```

- `DB_PASS` dikosongkan jika MySQL XAMPP tanpa password.
- `API_KEY` **harus sama** dengan `API_KEY` di `app/build.gradle.kts`.

### 2.4 Jalankan Server Backend

**Cara cepat (Windows):** klik dua kali `start-backend.bat` di folder proyek.
Script ini menyalakan MySQL XAMPP bila perlu, lalu membuka listener IPv4 `0.0.0.0:8080` dan IPv6 `[::1]:8080`.

**Cara manual:**

```powershell
cd C:\Users\riyan\AndroidStudioProjects\mobile-main
php -S 0.0.0.0:8080 backend/index.php
```

Jika `php` tidak ada di PATH:

```powershell
C:\xampp\php\php.exe -S 0.0.0.0:8080 backend/index.php
```

Biarkan terminal tetap terbuka selama aplikasi/API dipakai.

### 2.5 Cek Backend Hidup

Buka browser: `http://localhost:8080/health`

Atau lewat PowerShell:

```powershell
curl.exe -i http://localhost:8080/health
```

Respons yang diharapkan: `200 OK` dengan JSON status server & database.

---

## 3. Menjalankan Aplikasi Android

### 3.1 Buka Proyek

1. Buka **Android Studio** → **Open** → pilih `C:\Users\riyan\AndroidStudioProjects\mobile-main`.
2. Tunggu **Gradle Sync** selesai.
3. Pastikan backend sudah berjalan (langkah 2.4).

### 3.2 Emulator (Paling Mudah)

`API_BASE_URL` default sudah diarahkan ke emulator:

```kotlin
// app/build.gradle.kts
buildConfigField("String", "API_BASE_URL", "\"http://10.0.2.2:8080/\"")
```

1. Buat/jalankan emulator **Android 11+** (disarankan Android 13+ agar dialog izin notifikasi ikut teruji).
2. Klik **Run ▶**.
3. Aplikasi akan membuka layar **Login**.

### 3.3 HP Fisik

1. HP dan laptop harus di **Wi-Fi yang sama**.
2. Cari IP laptop:

```powershell
ipconfig
```

3. Ubah `API_BASE_URL` di `app/build.gradle.kts` menjadi:

```kotlin
buildConfigField("String", "API_BASE_URL", "\"http://192.168.x.x:8080/\"")
```

4. Izinkan **port 8080** di Windows Firewall jika diminta.
5. Jalankan ulang aplikasi.

### 3.4 Login

Gunakan akun demo:

| Field | Nilai |
| :--- | :--- |
| Username | `admin` |
| Password | `admin123` |

Bisa juga mengetuk kotak **Akun Demo** di layar Login untuk mengisi otomatis. Untuk akun baru, gunakan layar **Daftar Akun** (otomatis dibuatkan semester + 5 mata kuliah awal).

---

## 4. Cara Pakai Aplikasi

### 4.1 Navigasi Utama

| Layar | Fungsi |
| :--- | :--- |
| **Beranda** | Ringkasan progres, deadline terdekat, pomodoro, akses cepat tugas |
| **Daftar Tugas** | Cari, filter status, urutkan, buka detail tugas, tambah tugas |
| **Tambah/Edit Tugas** | Isi judul, mata kuliah, deadline, prioritas, subtugas, dan pengingat |
| **Detail Tugas** | Ubah status, kelola subtugas, atur pengingat, lampirkan foto kamera/galeri |
| **Kalender** | Lihat sebaran deadline per tanggal |
| **Pengaturan** | Profil, notifikasi, interval pengingat, tema, riwayat notifikasi, logout |

### 4.2 Menambah Tugas

1. Dari **Beranda** atau **Daftar Tugas**, ketuk tombol **+**.
2. Isi judul, pilih mata kuliah, tanggal & jam deadline, prioritas.
3. Aktifkan **Pengingat** bila perlu (interval mengikuti pengaturan atau pilih sendiri).
4. Tambahkan subtugas bila ada.
5. Simpan. Data langsung dikirim ke API dan tersimpan di MySQL.

### 4.3 Melampirkan Foto (Kamera / Galeri)

1. Buka salah satu tugas → masuk ke **Detail Tugas**.
2. Gulir ke bagian **Lampiran Foto Tugas**.
3. Ketuk **+ Foto**.
4. Pilih:
   - **Ambil Foto (Kamera)** → izin kamera diminta saat itu juga.
   - **Pilih dari Galeri** → memilih foto dari penyimpanan/Photo Picker.
5. Jika dari kamera: jepret foto lalu konfirmasi.
6. Tunggu hingga muncul toast **“Foto berhasil dikompres dan diunggah”** dan thumbnail tampil.

Foto otomatis:
- diperkecil (maksimal 1280 px),
- orientasi EXIF diperbaiki,
- dikompres ke JPEG (target ≤ 1 MB),
- diunggah ke server dan disimpan dengan nama acak.

> **Penting:** lampiran tugas hanya menerima **gambar JPG/PNG/WEBP**, bukan PDF/DOCX/ZIP. Jika yang diunggah dokumen, server akan menolak dengan `400`. Untuk dokumen, gunakan kolom link/repo atau tambahkan endpoint file terpisah.

**Jika upload foto tugas gagal, cek berurutan:**

1. Backend hidup? Buka `http://localhost:8080/health` di browser laptop.
2. Emulator memakai `http://10.0.2.2:8080/`; HP fisik memakai `http://<IP-LAPTOP>:8080/`.
3. Tugas yang dibuka benar-benar sudah tersinkron ke server (bukan tugas contoh lokal).
4. File benar-benar gambar (JPG/PNG/WEBP) dan ukurannya wajar.
5. Lihat pesan error di aplikasi — versi terbaru menampilkan alamat API yang gagal dihubungi.
6. Uji endpoint yang sama lewat Postman/curl untuk memastikan server tidak bermasalah.

### 4.4 Mengatur Pengingat

1. Di **Detail Tugas**, cari kartu **Pengingat Deadline (WorkManager)**.
2. Ketuk teks status pengingat untuk membuka pilihan:
   - 3 Jam Sebelumnya
   - 1 Hari Sebelumnya
   - 2 Hari Sebelumnya
   - Matikan Pengingat Tugas
3. Pilihan disimpan ke server (`PATCH /tasks`) dan WorkManager menjadwal ulang.
4. Tombol **Uji Pengingat** menjadwalkan notifikasi percobaan ±2 detik kemudian.

### 4.5 Pengaturan Notifikasi

1. Buka **Pengaturan**.
2. Aktifkan **Notifikasi Deadline** dan/atau **Ringkasan Harian**.
3. Jika Android 13+, dialog izin notifikasi akan muncul saat fitur dinyalakan.
4. Ketuk **Uji Notifikasi Pengingat Sekarang** untuk mencoba.
5. Riwayat notifikasi bisa dibuka lewat ikon lonceng.

### 4.6 Ganti Foto Profil

1. Buka **Pengaturan**.
2. Ketuk **foto profil** (avatar besar), ikon pensil kecil di pojok avatar, atau tombol **Ganti Foto**.
3. Pilih **Ambil Foto (Kamera)** atau **Pilih dari Galeri**.
4. Jika memakai kamera, izinkan akses kamera saat diminta, lalu jepret foto.
5. Foto otomatis dikompres (maks. 1280 px, JPEG ≤ 1 MB), diunggah ke server, dan nama file di disk dibuat acak.
6. Avatar di kartu profil dan pojok kanan atas layar langsung berubah.
7. Foto profil juga tersimpan di database (`users.avatar_url`) sehingga tetap muncul setelah login ulang.

> Jika upload foto profil gagal, pesan error sekarang menampilkan alamat API yang dipakai. Pastikan backend berjalan dan `API_BASE_URL` benar (emulator: `10.0.2.2`, HP fisik: IP laptop).

---

## 5. Testing 5 Poin Tugas

Bagian ini adalah inti pembuktian slide **“Bawa fitur perangkat ke aplikasi usulan kelompokmu”**.

### Test 1 — Minimal 2 Fitur Perangkat

**Fitur yang dipilih:**

1. **Kamera/Galeri + unggah aman** (lampiran foto tugas).
2. **Pengingat latar belakang WorkManager + notifikasi**.

**Langkah uji:**

1. Login sebagai `admin`.
2. Buka satu tugas → **Detail Tugas**.
3. Uji lampiran foto dari **Kamera** dan dari **Galeri**.
4. Buka **Pengaturan** → nyalakan **Notifikasi Deadline** → ketuk **Uji Notifikasi Pengingat Sekarang**.
5. Tunggu ±2 detik, pastikan notifikasi sistem muncul.

**Hasil yang diharapkan:**

- Foto berhasil terunggah dan tampil sebagai thumbnail di Detail Tugas.
- Notifikasi pengingat muncul; mengetuk notifikasi membuka Detail Tugas.
- Riwayat notifikasi bertambah di ikon lonceng.
- Tidak ada crash saat salah satu fitur dipakai.

**Status:** ✅ Lulus jika kedua fitur berjalan.

---

### Test 2 — Tersambung ke Backend PHP + MySQL

**A. Bukti data foto masuk MySQL**

Jalankan di phpMyAdmin atau terminal:

```sql
USE student_task_manager;

SELECT id, task_id, tipe, nama_tampilan, url_atau_path, mime_type, ukuran_byte, created_at
FROM task_attachments
ORDER BY id DESC
LIMIT 5;
```

**Hasil yang diharapkan:**

- Ada baris baru dengan `tipe = 'image'`.
- `url_atau_path` berbentuk `/uploads/tasks/<32-hexadesimal>.jpg`.
- `mime_type` = `image/jpeg` (hasil kompresi Android).
- `ukuran_byte` ≤ ±1.048.576 (1 MB).
- `nama_tampilan` boleh nama asli yang sudah dibersihkan, tetapi **nama file di disk tetap acak**.

**B. Bukti endpoint berjalan (Postman/curl)**

| Method | Endpoint | Fungsi |
| :--- | :--- | :--- |
| `POST` | `/tasks/attachment?id={taskId}` | Unggah foto (multipart field `file`) |
| `GET` | `/tasks/attachment/file?file={namaFile}` | Ambil file foto |
| `DELETE` | `/tasks/attachment?id={taskId}&attachmentId={attId}` | Hapus lampiran |
| `PATCH` | `/tasks?id={taskId}` | Ubah `is_reminder_aktif` / `reminder_offset_menit` |
| `GET` | `/notifications?limit=20` | Riwayat notifikasi |
| `POST` | `/notifications` | Simpan log notifikasi WorkManager |
| `PATCH` | `/notifications/read?id={id}` | Tandai notifikasi dibaca |
| `POST` | `/profile/avatar` | Unggah foto profil (multipart field `file`) |
| `GET` | `/profile/avatar/file?file={namaFile}` | Ambil file foto profil |

**C. Bukti jadwal pengingat tersimpan**

```sql
SELECT id, judul, is_reminder_aktif, reminder_offset_menit, deadline_at
FROM tasks
ORDER BY id DESC
LIMIT 5;
```

**Hasil yang diharapkan:** setelah memilih “3 Jam Sebelumnya” di Detail Tugas, `is_reminder_aktif = 1` dan `reminder_offset_menit = 180`.

**D. Bukti log notifikasi**

```sql
SELECT id, task_id, tipe, judul, dijadwalkan_at, terkirim_at
FROM notifications
ORDER BY id DESC
LIMIT 5;
```

**Hasil yang diharapkan:** ada baris baru setelah menekan **Uji Pengingat**.

**Status:** ✅ Lulus jika data benar-benar masuk MySQL, bukan hanya tersimpan lokal di HP.

---

### Test 3 — Izin Diminta Saat Fitur Dipakai + Dialog Alasan + Jalur Pengaturan

> Catatan perilaku Android: pada permintaan **pertama**, sistem langsung menampilkan dialog izin bawaan Android. Dialog alasan buatan aplikasi muncul **setelah pengguna pernah menolak** (mengikuti `shouldShowRequestPermissionRationale`). Ini perilaku standar Android.

#### Skenario A — Izin diberikan

1. Buka **Detail Tugas** → **+ Foto** → **Ambil Foto (Kamera)**.
2. Saat dialog izin muncul, pilih **Izinkan / While using the app**.
3. Kamera terbuka, ambil foto, konfirmasi.

**Hasil:** foto terunggah, tidak ada error izin.

#### Skenario B — Izin ditolak sekali

1. Ulangi langkah di atas, tetapi pilih **Tolak / Don't allow**.
2. Amati dialog aplikasi **“Akses Kamera Tidak Aktif”**.

**Hasil yang diharapkan:**

- Muncul penjelasan alasan izin dan tombol **Buka Pengaturan**.
- Tombol **Lanjutkan Tanpa Kamera** membuat aplikasi tetap berjalan.
- Pengguna masih bisa memakai **Galeri** dan fitur lain tanpa crash.

#### Skenario C — Izin ditolak permanen + jalur Pengaturan

1. Tolak izin kamera dua kali (atau pilih “Don't ask again” bila tersedia).
2. Coba lagi **Ambil Foto (Kamera)**.
3. Saat dialog penolakan permanen muncul, ketuk **Buka Pengaturan**.

**Hasil yang diharapkan:**

- Pengaturan aplikasi Android terbuka di halaman izin.
- Setelah izin diaktifkan manual dan kembali ke aplikasi, kamera bisa dipakai lagi.

#### Skenario D — Izin notifikasi ditolak

1. Buka **Pengaturan** → nyalakan **Notifikasi Deadline**.
2. Tolak izin notifikasi.
3. Ketuk **Uji Notifikasi Pengingat Sekarang** → pilih lanjut tanpa izin.

**Hasil yang diharapkan:**

- Aplikasi tetap berjalan.
- Preferensi tetap tersimpan ke server.
- WorkManager tetap mencatat log ke tabel `notifications`.
- Hanya notifikasi sistem yang tidak tampil.
- Dialog menawarkan **Buka Pengaturan** notifikasi.

**Status:** ✅ Lulus jika izin diminta saat fitur dipakai (bukan saat app dibuka), ada alasan + jalur Pengaturan, dan aplikasi tetap berfungsi saat ditolak.

---

### Test 4 — Unggahan Aman (Kompres di Android, Cek Isi & Nama Acak di Server)

#### A. Bukti kompresi di Android

1. Siapkan foto kamera berukuran besar (misalnya 3–8 MB).
2. Unggah lewat **+ Foto → Ambil Foto (Kamera)**.
3. Periksa respons server atau database:

```sql
SELECT nama_tampilan, mime_type, ukuran_byte
FROM task_attachments
ORDER BY id DESC
LIMIT 1;
```

**Hasil yang diharapkan:**

- `ukuran_byte` jauh lebih kecil dari file asli dan berada di sekitar ≤ 1 MB.
- `mime_type = image/jpeg`.
- Thumbnail tetap tajam (maksimal sisi 1280 px).

#### B. Bukti server memeriksa isi file (bukan ekstensi)

Buat file teks palsu berekstensi `.jpg`:

```powershell
Set-Content -Path "$env:TEMP\palsu.jpg" -Value "ini bukan gambar, hanya teks" -Encoding ascii
```

Login dan ambil token:

```powershell
$base = "http://localhost:8080"
$key  = "task-manager-dev-key"

$login = Invoke-RestMethod -Method Post -Uri "$base/auth/login" `
  -Headers @{ "X-API-Key" = $key } `
  -ContentType "application/json" `
  -Body '{"username":"admin","password":"admin123"}'

$token = $login.token
$headers = @{ "X-API-Key" = $key; "Authorization" = "Bearer $token" }
```

Ambil ID tugas milik admin:

```powershell
$tasks = Invoke-RestMethod -Uri "$base/tasks" -Headers $headers
$taskId = $tasks[0].id
$taskId
```

Kirim file palsu:

```powershell
curl.exe -i `
  -H "X-API-Key: $key" `
  -H "Authorization: Bearer $token" `
  -F "file=@$env:TEMP\palsu.jpg" `
  "$base/tasks/attachment?id=$taskId"
```

**Hasil yang diharapkan:** HTTP **400** dengan pesan bahwa isi file harus berupa gambar JPG/PNG/WEBP yang valid. Server memakai `finfo_file()` + `getimagesize()`, jadi ekstensi `.jpg` saja tidak cukup.

#### C. Bukti nama file acak di server

Unggah foto asli, lalu cek:

```sql
SELECT id, nama_tampilan, url_atau_path
FROM task_attachments
ORDER BY id DESC
LIMIT 1;
```

**Hasil yang diharapkan:**

- `nama_tampilan` boleh berisi nama ramah pengguna.
- `url_atau_path` selalu `/uploads/tasks/<32 karakter heksadesimal>.<ext>`.
- File asli tidak bisa ditebak dari nama.

#### D. Bukti proteksi path traversal

```powershell
curl.exe -i -H "X-API-Key: $key" `
  "$base/tasks/attachment/file?file=../../.env"
```

**Hasil yang diharapkan:** HTTP **400** “Nama file tidak valid” (regex ketat, bukan path bebas).

#### E. (Opsional) Bukti batas ukuran

Unggah file > 5 MB. Server harus menolak dengan **400** “Ukuran foto harus antara 1 byte hingga 5 MB”.

**Status:** ✅ Lulus jika kompresi terbukti, file palsu ditolak, dan nama file di disk acak.

---

### Test 5 — Dokumen 1 Halaman

Buka `DOKUMEN_FITUR_PERANGKAT.md` di folder proyek. Pastikan memuat:

- Fitur yang dipilih + alasan.
- Alur izin (kapan diminta, dialog alasan, jalur Pengaturan, perilaku bila ditolak).
- Endpoint PHP + perubahan kolom/tabel MySQL.
- Panduan demo.

**Status:** ✅ Dokumen sudah ada dan sesuai isi implementasi.

---

### Ringkasan Checklist 5 Poin

| Poin | Bukti | Status |
| :--- | :--- | :---: |
| 1. Minimal 2 fitur perangkat | Foto kamera/galeri + unggah; WorkManager + notifikasi | ✅ |
| 2. Tersambung PHP + MySQL | `POST /tasks/attachment`, `PATCH /tasks`, tabel `task_attachments` & `notifications` | ✅ |
| 3. Izin saat dipakai + alasan + Pengaturan + tetap jalan | `PermissionHelper`, dialog alasan, `ACTION_APPLICATION_DETAILS_SETTINGS` | ✅ |
| 4. Unggahan aman | Kompres Android; server cek `finfo` + `getimagesize`; nama `random_bytes` | ✅ |
| 5. Dokumen 1 halaman | `DOKUMEN_FITUR_PERANGKAT.md` | ✅ |

---

## 6. Testing API via Postman / curl

### 6.1 Postman (disarankan)

1. Buka Postman → **Import**:
   - `postman/collections/Student Task Manager API.postman_collection.json`
   - `postman/environments/Student Task Manager - Local.postman_environment.json`
2. Pilih environment **Student Task Manager - Local**.
3. Pastikan `baseUrl = http://localhost:8080` dan `apiKey = task-manager-dev-key`.
4. Jalankan request **Health** terlebih dahulu.
5. Jalankan **Auth → Login** memakai `admin` / `admin123`. Script collection otomatis menyimpan `authToken`.
6. Jalankan request lain (Tasks, Attachment, Notifications). Request login harus dijalankan lebih dulu agar Bearer token terisi.
7. Folder **ZZZ - Cleanup Terakhir** dijalankan paling akhir karena menghapus data uji.

### 6.2 Login + ambil data via curl

```powershell
# 1. Health (tanpa API key)
curl.exe -i http://localhost:8080/health

# 2. Login (PowerShell)
curl.exe -i -H "X-API-Key: task-manager-dev-key" `
  -H "Content-Type: application/json" `
  -X POST -d '{"username":"admin","password":"admin123"}' `
  http://localhost:8080/auth/login
```

Jika memakai **Command Prompt (CMD)**, escape tanda kutipnya:

```bat
curl.exe -i -H "X-API-Key: task-manager-dev-key" -H "Content-Type: application/json" -X POST -d "{\"username\":\"admin\",\"password\":\"admin123\"}" http://localhost:8080/auth/login
```

Salin `token` dari respons, lalu:

```powershell
# 3. Ambil bootstrap (profil, tugas, notifikasi)
curl.exe -i -H "X-API-Key: task-manager-dev-key" `
  -H "Authorization: Bearer <TOKEN>" `
  http://localhost:8080/bootstrap

# 4. Ambil daftar tugas
curl.exe -H "X-API-Key: task-manager-dev-key" `
  -H "Authorization: Bearer <TOKEN>" `
  http://localhost:8080/tasks
```

### 6.3 Contoh unggah foto via curl

```powershell
curl.exe -i -H "X-API-Key: task-manager-dev-key" `
  -H "Authorization: Bearer <TOKEN>" `
  -F "file=@C:\path\foto.jpg" `
  -F "nama_tampilan=Foto Tugas.jpg" `
  "http://localhost:8080/tasks/attachment?id=1"
```

Respons sukses: **201 Created** berisi objek `attachment` dan `task` terbaru.

### 6.4 Ambil file foto

```powershell
curl.exe -i -H "X-API-Key: task-manager-dev-key" `
  "http://localhost:8080/tasks/attachment/file?file=<32hex>.jpg" `
  --output hasil.jpg
```

Buka `hasil.jpg` — harus gambar yang sama dengan yang diunggah.

### 6.5 Contoh unggah foto profil via curl

```powershell
curl.exe -i -H "X-API-Key: task-manager-dev-key" `
  -H "Authorization: Bearer <TOKEN>" `
  -F "file=@C:\path\avatar.jpg" `
  -F "nama_tampilan=Avatar Saya.jpg" `
  "http://localhost:8080/profile/avatar"
```

Respons sukses: **201 Created** berisi `profile.avatar_url`, misalnya `/uploads/avatars/<32hex>.jpg`.

Cek hasilnya:

```powershell
curl.exe -H "X-API-Key: task-manager-dev-key" `
  "http://localhost:8080/profile" 
```

---

## 7. Automated Test & Build

Dari folder proyek:

```powershell
cd C:\Users\riyan\AndroidStudioProjects\mobile-main
.\gradlew.bat testDebugUnitTest assembleDebug
```

Atau di Android Studio:

- **Run → Run 'test'** untuk unit test.
- **Build → Make Project** untuk memastikan kompilasi.

Unit test yang tersedia antara lain `ApiMappersTest` (konversi DTO ↔ model domain).

Hasil build debug ada di:

```text
app\build\outputs\apk\debug\app-debug.apk
```

---

## 8. Checklist Demo Video 3 Menit

| Waktu | Yang Ditunjukkan |
| :--- | :--- |
| 0:00–0:20 | Buka aplikasi, login `admin` / `admin123`, tunjukkan Beranda |
| 0:20–0:50 | Buka Detail Tugas → **+ Foto → Kamera** → izin muncul → jepret → thumbnail muncul |
| 0:50–1:10 | Ulangi lewat **Galeri**, tunjukkan toast sukses |
| 1:10–1:40 | **Pengaturan → Notifikasi Deadline → Uji Notifikasi** → izin notifikasi → notifikasi muncul → buka Detail Tugas |
| 1:40–2:10 | Detail Tugas → ubah pengingat ke **3 Jam Sebelumnya** → tunjukkan status berubah |
| 2:10–2:35 | **Tolak izin kamera** → tunjukkan dialog alasan + **Buka Pengaturan** → aplikasi tetap jalan, Galeri masih bisa dipakai |
| 2:35–2:50 | Postman: unggah file teks `.jpg` palsu → tunjukkan **400**; cek nama file acak di database |
| 2:50–3:00 | Tunjukkan tabel `task_attachments` & `notifications` di MySQL sebagai bukti backend |

---

## 9. Troubleshooting

| Masalah | Penyebab | Solusi |
| :--- | :--- | :--- |
| “Tidak dapat terhubung ke server API” | Server PHP belum jalan | Jalankan `start-backend.bat` atau `php -S 0.0.0.0:8080 backend/index.php` |
| Emulator tidak bisa akses API | URL memakai `localhost` | Gunakan `http://10.0.2.2:8080/` di `build.gradle.kts` |
| HP fisik tidak bisa akses API | Beda Wi-Fi / firewall | Samakan Wi-Fi, pakai IP laptop, izinkan port 8080 |
| `401 Kunci API tidak valid` | Header `X-API-Key` salah | Samakan dengan `API_KEY` di `backend\.env` |
| `401 Username atau password salah` | Database belum di-import / hash password rusak | Import ulang `student_task_manager.sql` |
| `500 Koneksi database gagal` | `DB_USER` / `DB_PASS` salah | Perbaiki `backend\.env`, restart server PHP |
| `404 Endpoint tidak ditemukan` | Server dijalankan tanpa `backend/index.php` | Gunakan perintah lengkap: `php -S 0.0.0.0:8080 backend/index.php` |
| Izin kamera tidak muncul | Izin sudah pernah ditolak permanen | Buka **Pengaturan aplikasi → Izin → Kamera** |
| Notifikasi tidak muncul | Izin notifikasi mati / channel diblokir | Aktifkan izin notifikasi & cek pengaturan channel di Android |
| Foto tugas gagal diunggah | Backend mati, URL API salah, atau file bukan gambar valid | Cek pesan error baru (menampilkan `API_BASE_URL`), jalankan backend, lalu tes `POST /tasks/attachment` via Postman |
| Foto profil gagal diunggah | Izin kamera ditolak / backend mati / file > 5 MB | Cek izin kamera, jalankan backend, gunakan Galeri sebagai alternatif |
| `Gagal mengunggah foto ke server API` | Perangkat tidak bisa menjangkau laptop | Emulator pakai `10.0.2.2`; HP fisik pakai IP laptop dan Wi-Fi sama |
| Gradle gagal sync | SDK/versi tidak cocok | Pastikan Android SDK terbaru & koneksi internet untuk dependency |

---

## 10. Bukti yang Perlu Dikumpulkan

Untuk pengumpulan tugas, siapkan:

1. **Video demo maksimal 3 menit** sesuai checklist di atas.
2. **Screenshot**:
   - Dialog izin kamera (izin muncul saat fitur dipakai).
   - Dialog alasan + tombol **Buka Pengaturan** setelah izin ditolak.
   - Notifikasi pengingat muncul.
   - Thumbnail foto di Detail Tugas.
3. **Screenshot Postman**:
   - `POST /tasks/attachment` → `201 Created`.
   - File palsu `.jpg` → `400 Bad Request`.
   - `GET /tasks/attachment/file` menampilkan gambar.
4. **Screenshot database**:
   - Tabel `task_attachments` (nama file acak, MIME, ukuran).
   - Tabel `notifications` (log WorkManager).
5. **File dokumen** `DOKUMEN_FITUR_PERANGKAT.md`.
6. **Kode proyek** Android + backend PHP + SQL.

---

## Catatan Keamanan & Batasan

- Jangan commit `backend\.env` (berisi kredensial). Gunakan `.env.example` sebagai template.
- `API_KEY` di aplikasi adalah kunci pengembangan; untuk produksi gunakan mekanisme yang lebih aman.
- Server PHP bawaan (`php -S`) hanya untuk pengembangan/demo, bukan produksi.
- Fitur backup Google Drive di Pengaturan masih berupa simulasi UI, bukan integrasi nyata.
- Notifikasi bergantung pada kebijakan battery optimization perangkat; pada beberapa HP, WorkManager bisa tertunda bila aplikasi dibatasi sistem.

---

**Selesai.** Dengan urutan di atas, aplikasi bisa dijalankan, kelima poin tugas bisa diuji, dan bukti demo bisa dikumpulkan dengan rapi.
