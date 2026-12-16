package com.example.student_task_manager

import android.app.Application
import android.content.Intent
import android.widget.Toast
import com.example.student_task_manager.fitur.Memory
import com.example.student_task_manager.fitur.Token

/**
 * Application class agar sesi (`Token`) dan cache lokal (`Memory`) dipulihkan lebih awal
 * serta otomatis mengarahkan pengguna ke layar login ketika token sudah tidak valid.
 */
class StudentTaskManagerApplication : Application() {

    override fun onCreate() {
        super.onCreate()

        Memory.init(applicationContext)
        Token.setSessionExpiredListener {
            Toast.makeText(
                applicationContext,
                "Sesi login berakhir. Silakan login kembali.",
                Toast.LENGTH_LONG
            ).show()
            val intent = Intent(this, LoginActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            }
            startActivity(intent)
        }
    }
}
