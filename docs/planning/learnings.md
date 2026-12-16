# Catatan Pembelajaran Proyek

- `2026-12-16` — Pemisahan fitur (`fitur/`): Memindahkan logika `Login`, `Token`, `Memory`, `Kamera`, `Reminder`, dan `Notifikasi` ke file masing-masing sambil mempertahankan fasad `TaskRepository` dan `ApiClient.authToken` mencegah perubahan besar di `AndroidManifest.xml` dan menjaga seluruh `androidTest` serta unit test tetap kompatibel.
- `2026-12-16` — `DeadlineReminderWorker` & `WorkManager`: Saat memindahkan class `CoroutineWorker` ke package baru (`fitur/Reminder.kt`), seluruh pemanggil di `Reminder` dan `PengaturanActivity`/`DetailTugasActivity` wajib memakai referensi yang sama agar `WorkManager` tidak gagal mencari nama kelas lama.
