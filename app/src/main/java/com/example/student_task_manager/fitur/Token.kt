package com.example.student_task_manager.fitur

import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import com.example.student_task_manager.BuildConfig
import okhttp3.Interceptor
import org.json.JSONObject
import retrofit2.Response

/**
 * ============================================================================
 * FITUR TOKEN KEAMANAN (Bearer Token & X-API-Key)
 * ============================================================================
 *
 * File ini menangani seluruh mekanisme token di aplikasi Android:
 * 1. Jenis token:
 *    - `X-API-Key`    : Kunci aplikasi statis dari `BuildConfig.API_KEY` ("task-manager-dev-key").
 *    - `Bearer Token` : Token acak 64 karakter heksadesimal yang dibuat server PHP saat
 *                       login/register (disimpan di kolom MySQL `users.api_token`).
 *    (Catatan: Proyek ini tidak memakai JWT dan tidak memakai FCM Push Token.)
 *
 * 2. Cara kerja:
 *    - Saat aplikasi menyala (`Memory.init`), token lama dibaca dari `SharedPreferences`.
 *    - Setiap request Retrofit otomatis melewati `authInterceptor` sehingga header
 *      `X-API-Key` dan `Authorization: Bearer <token>` selalu terpasang.
 *    - Ketika mengunduh foto lampiran/avatar lewat OkHttp (`Kamera.loadImageBitmapFromServer`),
 *      header token juga ikut dipasang melalui `terapkanHeaderAuth()`.
 *    - Jika server membalas HTTP 401 pada endpoint terproteksi, `parseApiError()` memanggil
 *      `expireSession()` untuk menghapus token lokal dan mengarahkan user kembali ke Login.
 *
 * Pasangan di Backend PHP:
 * - `backend/config/Helper.php` (`cekApiKey`, `ambilBearerToken`, `resolveUserId`)
 * - `backend/controllers/AuthController.php` (penerbitan & penghapusan `api_token`)
 */
object Token {

    internal const val KEY_AUTH_TOKEN = "auth_token"
    internal const val KEY_IS_LOGGED_IN = "is_logged_in"

    /** Disimpan di RAM dan ditandai @Volatile agar perubahan dari UI langsung terbaca thread OkHttp. */
    @Volatile
    var authToken: String? = null

    /** Status sesi login aktif di memori. */
    @Volatile
    var loggedIn: Boolean = false

    private var sessionExpiredListener: (() -> Unit)? = null
    private var sessionExpiryNotified = false

    /**
     * OkHttp Interceptor yang berjalan otomatis sebelum setiap request HTTP dikirim ke server.
     * Tugasnya menyisipkan header `X-API-Key`, `Accept: application/json`, dan `Authorization: Bearer`.
     */
    val authInterceptor: Interceptor = Interceptor { chain ->
        val original = chain.request()
        val builder = original.newBuilder()
            .header("X-API-Key", BuildConfig.API_KEY)
            .header("Accept", "application/json")
        val token = authToken
        if (!token.isNullOrBlank()) {
            builder.header("Authorization", "Bearer $token")
        }
        chain.proceed(builder.build())
    }

    /** Memulihkan token dan status login tersimpan saat aplikasi pertama kali dijalankan. */
    fun pulihkanDariPrefs(prefs: SharedPreferences?) {
        if (prefs == null) return
        authToken = prefs.getString(KEY_AUTH_TOKEN, null)
        loggedIn = prefs.getBoolean(KEY_IS_LOGGED_IN, false) && !authToken.isNullOrBlank()
    }

    /** Menyimpan token baru ke RAM dan SharedPreferences setelah login/register berhasil. */
    fun simpanSesi(prefs: SharedPreferences?, token: String) {
        authToken = token
        loggedIn = true
        sessionExpiryNotified = false
        prefs?.edit()
            ?.putString(KEY_AUTH_TOKEN, token)
            ?.putBoolean(KEY_IS_LOGGED_IN, true)
            ?.apply()
    }

    /** Menghapus token dari RAM dan SharedPreferences (dipakai saat logout atau sesi habis). */
    fun hapusSesi(prefs: SharedPreferences?) {
        authToken = null
        loggedIn = false
        prefs?.edit()
            ?.remove(KEY_AUTH_TOKEN)
            ?.putBoolean(KEY_IS_LOGGED_IN, false)
            ?.apply()
    }

    /** Mengecek apakah sesi masih aktif dan memiliki token yang tidak kosong. */
    fun punyaTokenAktif(): Boolean = loggedIn && !authToken.isNullOrBlank()

    /**
     * Memasang listener global dari `StudentTaskManagerApplication` agar pengguna
     * otomatis diarahkan ke `LoginActivity` jika token ditolak oleh server (HTTP 401).
     */
    fun setSessionExpiredListener(listener: (() -> Unit)?) {
        sessionExpiredListener = listener
    }

    /**
     * Membaca pesan error JSON (`{"pesan": "..."}`) dari respons gagal Retrofit.
     * Jika status HTTP 401 datang dari endpoint selain login/register, sesi lokal langsung diakhiri.
     */
    fun parseApiError(response: Response<*>): String {
        val path = runCatching { response.raw().request.url.encodedPath }.getOrDefault("")
        val isAuthAttempt = path.endsWith("/auth/login") ||
            path.endsWith("/register.php") ||
            path.endsWith("/auth/register")

        if (response.code() == 401 && !isAuthAttempt) {
            expireSession()
        }

        val raw = runCatching { response.errorBody()?.string() }.getOrNull().orEmpty()
        if (raw.isNotBlank()) {
            val message = runCatching { JSONObject(raw).optString("pesan") }.getOrNull()
            if (!message.isNullOrBlank()) {
                return message
            }
        }
        return "Gagal terhubung ke server (HTTP ${response.code()})"
    }

    /**
     * Membersihkan token serta cache lokal di main thread, lalu memanggil listener
     * agar aplikasi membuka ulang layar Login.
     */
    fun expireSession() {
        if (sessionExpiryNotified) return
        sessionExpiryNotified = true

        Handler(Looper.getMainLooper()).post {
            if (authToken.isNullOrBlank() && !loggedIn) {
                sessionExpiryNotified = false
                return@post
            }

            hapusSesi(Memory.prefs)
            Memory.bersihkanCacheAkun()
            Memory.appContext?.let { ctx -> Reminder.syncAll(ctx) }
            Memory.notifyListeners()
            sessionExpiredListener?.invoke()
            sessionExpiryNotified = false
        }
    }
}
