# Student Task Manager (Full-Stack: Android + Node.js Express + MySQL)

Aplikasi **Student Task Manager** yang lengkap dengan:
- **Frontend**: Aplikasi Android native (Kotlin + ViewBinding + Material Design) di folder `app/`
- **Backend**: REST API menggunakan Node.js + Express + `mysql2` di folder `backend/`
- **Database**: Relational MySQL (`student_task_manager`) di folder `database/`

---

## Struktur Proyek

```text
student_task_manager/
├── app/                              # Frontend Android (Kotlin)
│   └── src/main/java/com/example/student_task_manager/
│       ├── network/
│       │   ├── ApiConfig.kt          # Konfigurasi Base URL backend
│       │   └── ApiClient.kt          # HTTP REST client (GET/POST/PUT/PATCH/DELETE)
│       ├── data/TaskRepository.kt    # Sinkronisasi MySQL API + cache offline
│       └── ...Activity.kt            # Beranda, Daftar Tugas, Kalender, Detail, Pengaturan
├── backend/                          # Backend REST API (Node.js + Express)
│   ├── .env                          # Konfigurasi port & kredensial MySQL
│   ├── package.json
│   └── src/
│       ├── config/db.js              # MySQL connection pool
│       ├── controllers/              # Controller tasks, subtasks, profile, preferences, courses
│       ├── routes/apiRoutes.js       # Routing REST API (/api/*)
│       ├── scripts/initDb.js         # Skrip otomatis inisialisasi database MySQL
│       ├── utils/mappers.js          # Mapper kolom snake_case -> JSON camelCase
│       ├── app.js                    # Express app
│       └── server.js                 # Entry point server
└── database/
    └── student_task_manager.sql      # Skema tabel MySQL + seed data awal
```

---

## Skema Database MySQL (`student_task_manager`)

| Tabel | Deskripsi |
|---|---|
| `users` | Profil mahasiswa (nama, prodi, universitas, NIM, semester) |
| `app_preferences` | Pengaturan aplikasi (pengingat deadline, ringkasan harian, interval, tema, sinkron kalender) |
| `courses` | Daftar mata kuliah (kode MK, nama MK, dosen pengampu) |
| `tasks` | Daftar tugas kuliah (judul, deadline, prioritas, status, kategori, bobot, tautan, lampiran) |
| `sub_tasks` | Subtugas per tugas dengan relasi `ON DELETE CASCADE` ke `tasks` |

---

## Cara Menjalankan

### 1. Jalankan MySQL (XAMPP / Laragon)
Aktifkan service **MySQL** melalui XAMPP Control Panel atau Laragon (port default `3306`, user `root`, password kosong).

Jika password atau port MySQL berbeda, sesuaikan file `backend/.env`:
```env
PORT=3000
DB_HOST=127.0.0.1
DB_PORT=3306
DB_USER=root
DB_PASSWORD=
DB_NAME=student_task_manager
```

### 2. Inisialisasi Database MySQL
Masuk ke folder `backend` lalu jalankan:
```bash
cd backend
npm install
npm run db:init
```
> Alternatif: Anda juga bisa langsung mengimpor file `database/student_task_manager.sql` lewat phpMyAdmin atau HeidiSQL.

### 3. Jalankan Backend Server
```bash
cd backend
npm start
```
Server akan berjalan di `http://localhost:3000`.
Cek koneksi backend & MySQL di browser: `http://localhost:3000/api/health`.

### 4. Jalankan Aplikasi Android (Frontend)
1. Buka proyek `student_task_manager` di **Android Studio**.
2. Jalankan di **Android Emulator**: aplikasi otomatis terhubung ke `http://10.0.2.2:3000/api`.
3. Jika menjalankan di **HP Android fisik** (dalam jaringan Wi-Fi yang sama):
   - Cek IP lokal PC/laptop Anda (`ipconfig`).
   - Di aplikasi Android, buka menu **Pengaturan**, **tekan tahan (long-press)** pada baris **Cadangkan & Sinkronkan Data**, lalu masukkan `http://<IP-PC-ANDA>:3000/api`.

---

## Daftar Endpoint REST API

| Method | Endpoint | Fungsi |
|---|---|---|
| `GET` | `/api/health` | Cek status backend & koneksi MySQL |
| `GET` | `/api/bootstrap` | Ambil profil, preferensi, mata kuliah, dan seluruh tugas + subtugas |
| `GET` | `/api/courses` | Daftar mata kuliah |
| `POST` | `/api/courses` | Tambah / perbarui mata kuliah |
| `GET` | `/api/tasks` | Daftar tugas (mendukung filter `?status=`, `?priority=`, `?search=`) |
| `GET` | `/api/tasks/:id` | Detail 1 tugas beserta subtugas |
| `POST` | `/api/tasks` | Tambah tugas baru |
| `PUT` | `/api/tasks/:id` | Perbarui detail tugas |
| `PATCH` | `/api/tasks/:id/toggle` | Toggle status tugas selesai / sedang dikerjakan |
| `DELETE` | `/api/tasks/completed` | Hapus semua tugas yang sudah selesai |
| `DELETE` | `/api/tasks/:id` | Hapus tugas berdasarkan ID |
| `POST` | `/api/tasks/:id/subtasks` | Tambah subtugas baru |
| `PATCH` | `/api/tasks/:id/subtasks/:subTaskId/toggle` | Toggle status subtugas & hitung ulang status tugas |
| `DELETE` | `/api/tasks/:id/subtasks/:subTaskId` | Hapus subtugas |
| `GET` | `/api/profile` | Ambil profil mahasiswa |
| `PUT` | `/api/profile` | Perbarui profil mahasiswa |
| `GET` | `/api/preferences` | Ambil pengaturan aplikasi |
| `PUT` | `/api/preferences` | Perbarui pengaturan aplikasi |
