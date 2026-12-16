package com.example.student_task_manager.fitur

import com.example.student_task_manager.data.TaskRepository
import com.example.student_task_manager.model.UserProfile
import com.example.student_task_manager.network.ApiClient
import com.example.student_task_manager.network.LoginRequest
import com.example.student_task_manager.network.RegisterRequest
import com.example.student_task_manager.network.toDomain
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * ============================================================================
 * FITUR LOGIN, REGISTRASI, & LOGOUT
 * ============================================================================
 *
 * File ini mengatur seluruh siklus autentikasi pengguna:
 * 1. Pengecekan sesi (`isLoggedIn`):
 *    - Dipanggil oleh `MainActivity` saat aplikasi pertama kali dibuka.
 *    - Memeriksa apakah pengguna sudah login dan memiliki Bearer token di `Token`.
 *
 * 2. Login (`login`):
 *    - Dipanggil oleh `LoginActivity` setelah validasi form dan izin jaringan lokal.
 *    - Mengirim `POST /auth/login` ke `AuthController::login()` di PHP.
 *    - Server memverifikasi password (`password_verify` bcrypt) lalu mengembalikan token.
 *    - Token disimpan melalui `Token.simpanSesi()`, lalu aplikasi mengambil `GET /bootstrap`
 *      untuk memuat profil, mata kuliah, tugas, dan riwayat notifikasi user tersebut.
 *
 * 3. Registrasi (`register`):
 *    - Dipanggil oleh `RegisterActivity` ke endpoint `POST register.php`.
 *    - Setelah akun dibuat dan token diterima, sesi langsung aktif dan data awal dimuat.
 *
 * 4. Logout (`logout`):
 *    - Dipanggil oleh `PengaturanActivity` saat user menekan tombol Keluar.
 *    - Mengirim `POST /auth/logout` untuk menghapus `api_token` di MySQL, membersihkan
 *      token (`Token.hapusSesi`) serta cache lokal (`Memory.bersihkanCacheAkun`), dan
 *      menyelaraskan jadwal pengingat (`Reminder.syncAll`).
 */
object Login {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Mengembalikan true jika sesi aktif dan Bearer token tersedia. */
    fun isLoggedIn(): Boolean = Token.punyaTokenAktif()

    /** Memproses login ke server PHP dan langsung memuat data awal (`/bootstrap`). */
    fun login(username: String, password: String, onResult: (Result<UserProfile>) -> Unit) {
        scope.launch {
            val result = runCatching {
                val response = try {
                    ApiClient.service.login(LoginRequest(username = username, password = password))
                } catch (e: IOException) {
                    throw IllegalStateException("Tidak dapat terhubung ke server API. Pastikan server PHP (port 8080) sedang berjalan.")
                }

                if (!response.isSuccessful) {
                    throw IllegalStateException(Token.parseApiError(response))
                }

                val authBody = response.body() ?: throw IllegalStateException("Respons server kosong")
                if (authBody.token.isBlank()) {
                    throw IllegalStateException("Token autentikasi tidak diterima dari server")
                }

                val profile = authBody.user?.toDomain() ?: UserProfile(username = username)
                Token.authToken = authBody.token
                val bootstrap = runCatching {
                    val bsResp = ApiClient.service.getBootstrap()
                    if (bsResp.isSuccessful) bsResp.body() else null
                }.getOrNull()

                Triple(authBody.token, profile, bootstrap)
            }

            withContext(Dispatchers.Main) {
                result.onSuccess { (token, profile, bootstrap) ->
                    Token.simpanSesi(Memory.prefs, token)
                    Memory.userProfile = profile
                    Memory.saveProfile()
                    if (bootstrap != null) {
                        TaskRepository.terapkanBootstrap(bootstrap)
                    } else {
                        Memory.notifyListeners()
                    }
                    onResult(Result.success(Memory.userProfile))
                }.onFailure { error ->
                    onResult(Result.failure(error))
                }
            }
        }
    }

    /** Mendaftarkan akun mahasiswa baru ke server lalu langsung masuk ke sesi aktif. */
    fun register(request: RegisterRequest, onResult: (Result<UserProfile>) -> Unit) {
        scope.launch {
            val result = runCatching {
                val response = try {
                    ApiClient.service.register(request)
                } catch (e: IOException) {
                    throw IllegalStateException("Tidak dapat terhubung ke server API. Pastikan server PHP (port 8080) sedang berjalan.")
                }

                if (!response.isSuccessful) {
                    throw IllegalStateException(Token.parseApiError(response))
                }

                val authBody = response.body() ?: throw IllegalStateException("Respons server kosong")
                if (authBody.token.isBlank()) {
                    throw IllegalStateException("Token autentikasi tidak diterima dari server")
                }

                val profile = authBody.user?.toDomain() ?: UserProfile(
                    username = request.username,
                    name = request.nama_lengkap,
                    email = request.email
                )
                Token.authToken = authBody.token
                val bootstrap = runCatching {
                    val bsResp = ApiClient.service.getBootstrap()
                    if (bsResp.isSuccessful) bsResp.body() else null
                }.getOrNull()

                Triple(authBody.token, profile, bootstrap)
            }

            withContext(Dispatchers.Main) {
                result.onSuccess { (token, profile, bootstrap) ->
                    Token.simpanSesi(Memory.prefs, token)
                    Memory.userProfile = profile
                    Memory.saveProfile()
                    if (bootstrap != null) {
                        TaskRepository.terapkanBootstrap(bootstrap)
                    } else {
                        Memory.tasks.clear()
                        Memory.saveTasks()
                        Memory.notifyListeners()
                    }
                    onResult(Result.success(Memory.userProfile))
                }.onFailure { error ->
                    onResult(Result.failure(error))
                }
            }
        }
    }

    /** Menghapus token di server (`POST /auth/logout`) serta membersihkan seluruh sesi lokal. */
    fun logout(onComplete: (() -> Unit)? = null) {
        val currentToken = Token.authToken
        scope.launch {
            if (!currentToken.isNullOrBlank()) {
                runCatching { ApiClient.service.logout() }
            }

            withContext(Dispatchers.Main) {
                Token.hapusSesi(Memory.prefs)
                Memory.bersihkanCacheAkun()
                Memory.appContext?.let { ctx -> Reminder.syncAll(ctx) }
                Memory.notifyListeners()
                onComplete?.invoke()
            }
        }
    }
}
