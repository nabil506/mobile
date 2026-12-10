package com.example.student_task_manager

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.example.student_task_manager.data.TaskRepository
import com.example.student_task_manager.util.NavigationHelper

class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        TaskRepository.init(applicationContext)
        NavigationHelper.applySavedTheme(TaskRepository.getAppPreferences().themeMode)
        super.onCreate(savedInstanceState)

        val target = if (TaskRepository.isLoggedIn()) {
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
