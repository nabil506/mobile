package com.example.student_task_manager

import android.content.Intent
import android.os.Bundle
import android.text.method.HideReturnsTransformationMethod
import android.text.method.PasswordTransformationMethod
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.example.student_task_manager.databinding.ActivityLoginBinding
import com.example.student_task_manager.fitur.Login
import com.example.student_task_manager.fitur.Memory
import com.example.student_task_manager.util.NavigationHelper
import com.example.student_task_manager.util.PermissionHelper

class LoginActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLoginBinding
    private var passwordVisible = false
    private var pendingCredentials: Pair<String, String>? = null

    private val localNetworkPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val credentials = pendingCredentials
        pendingCredentials = null
        if (granted) {
            if (credentials != null) {
                performLogin(credentials.first, credentials.second)
            }
        } else {
            PermissionHelper.handleLocalNetworkDenied(this)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        Memory.init(applicationContext)
        NavigationHelper.applySavedTheme(Memory.getAppPreferences().themeMode)

        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)

        NavigationHelper.applySystemBarInsets(binding.rootLogin)
        setupListeners()
    }

    private fun setupListeners() {
        binding.btnTogglePassword.setOnClickListener {
            passwordVisible = !passwordVisible
            val cursorPos = binding.etPassword.selectionEnd.coerceAtLeast(0)
            binding.etPassword.transformationMethod = if (passwordVisible) {
                HideReturnsTransformationMethod.getInstance()
            } else {
                PasswordTransformationMethod.getInstance()
            }
            binding.btnTogglePassword.setImageResource(
                if (passwordVisible) R.drawable.ic_visibility_off else R.drawable.ic_visibility
            )
            binding.etPassword.setSelection(cursorPos.coerceAtMost(binding.etPassword.text?.length ?: 0))
        }

        binding.cardDemoAccount.setOnClickListener {
            binding.etUsername.setText("admin")
            binding.etPassword.setText("admin123")
            binding.etUsername.error = null
            binding.etPassword.error = null
            Toast.makeText(this, "Akun demo admin terisi", Toast.LENGTH_SHORT).show()
        }

        binding.btnLogin.setOnClickListener {
            attemptLogin()
        }

        binding.tvGoToRegister.setOnClickListener {
            startActivity(Intent(this, RegisterActivity::class.java))
        }
    }

    private fun attemptLogin() {
        val username = binding.etUsername.text?.toString()?.trim().orEmpty()
        val password = binding.etPassword.text?.toString().orEmpty()

        if (username.isEmpty()) {
            binding.etUsername.error = "Username atau email wajib diisi"
            binding.etUsername.requestFocus()
            return
        }
        if (password.isEmpty()) {
            binding.etPassword.error = "Password wajib diisi"
            binding.etPassword.requestFocus()
            return
        }

        pendingCredentials = username to password
        PermissionHelper.requestLocalNetworkWithRationale(
            activity = this,
            launcher = localNetworkPermissionLauncher,
            onAlreadyGranted = {
                pendingCredentials = null
                performLogin(username, password)
            },
            onCancelled = {
                pendingCredentials = null
            }
        )
    }

    private fun performLogin(username: String, password: String) {
        binding.btnLogin.isEnabled = false
        binding.btnLogin.text = "Memproses..."

        Login.login(username, password) { result ->
            result.onSuccess { profile ->
                Toast.makeText(this, "Selamat datang, ${profile.name}!", Toast.LENGTH_SHORT).show()
                NavigationHelper.openBerandaFresh(this)
            }.onFailure { err ->
                binding.btnLogin.isEnabled = true
                binding.btnLogin.text = "Masuk"
                Toast.makeText(
                    this,
                    err.message ?: "Gagal masuk ke akun",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }
}
