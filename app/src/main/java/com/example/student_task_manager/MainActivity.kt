package com.example.student_task_manager

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.example.student_task_manager.fitur.Login
import com.example.student_task_manager.fitur.Memory
import com.example.student_task_manager.util.NavigationHelper

class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        Memory.init(applicationContext)
        NavigationHelper.applySavedTheme(Memory.getAppPreferences().themeMode)
        super.onCreate(savedInstanceState)

        val target = if (Login.isLoggedIn()) {
            BerandaActivity::class.java
        } else {
            LoginActivity::class.java
        }
        val intent = Intent(this, target).apply {
            addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
        }
        startActivity(intent)
        finish()
    }
}
