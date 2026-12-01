package com.example.student_task_manager.network

import android.content.SharedPreferences

object ApiConfig {
    // 10.0.2.2 adalah alias localhost komputer host dari dalam Android Emulator.
    // Jika menggunakan HP fisik di Wi-Fi yang sama, ubah ke IP lokal laptop/PC (mis. http://192.168.1.10:3000/api).
    const val DEFAULT_BASE_URL = "http://10.0.2.2:3000/api"
    private const val KEY_BASE_URL = "api_base_url"

    @Volatile
    private var baseUrl: String = DEFAULT_BASE_URL

    fun init(prefs: SharedPreferences?) {
        val saved = prefs?.getString(KEY_BASE_URL, null)?.trim()
        baseUrl = if (!saved.isNullOrBlank()) normalize(saved) else DEFAULT_BASE_URL
    }

    fun getBaseUrl(): String = baseUrl

    fun setBaseUrl(newUrl: String, prefs: SharedPreferences?) {
        val cleaned = normalize(newUrl)
        baseUrl = cleaned
        prefs?.edit()?.putString(KEY_BASE_URL, cleaned)?.apply()
    }

    private fun normalize(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isEmpty()) return DEFAULT_BASE_URL
        return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "http://$trimmed"
        }
    }
}
