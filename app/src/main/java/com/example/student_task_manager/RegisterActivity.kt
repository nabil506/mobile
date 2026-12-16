package com.example.student_task_manager

import android.os.Bundle
import android.text.method.HideReturnsTransformationMethod
import android.text.method.PasswordTransformationMethod
import android.util.Patterns
import android.widget.EditText
import android.widget.ImageButton
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.example.student_task_manager.databinding.ActivityRegisterBinding
import com.example.student_task_manager.fitur.Login
import com.example.student_task_manager.fitur.Memory
import com.example.student_task_manager.network.RegisterRequest
import com.example.student_task_manager.util.NavigationHelper
import com.example.student_task_manager.util.PermissionHelper

class RegisterActivity : AppCompatActivity() {

    private lateinit var binding: ActivityRegisterBinding
    private var passwordVisible = false
    private var confirmPasswordVisible = false
    private var pendingRegisterRequest: RegisterRequest? = null

    private val localNetworkPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val request = pendingRegisterRequest
        pendingRegisterRequest = null
        if (granted) {
            if (request != null) {
                performRegister(request)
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
        binding = ActivityRegisterBinding.inflate(layoutInflater)
        setContentView(binding.root)

        NavigationHelper.applySystemBarInsets(binding.rootRegister)
        setupListeners()
    }

    private fun setupListeners() {
        binding.btnBack.setOnClickListener { finish() }
        binding.tvGoToLogin.setOnClickListener { finish() }

        binding.btnTogglePassword.setOnClickListener {
            passwordVisible = !passwordVisible
            applyPasswordVisibility(binding.etPassword, binding.btnTogglePassword, passwordVisible)
        }

        binding.btnToggleConfirmPassword.setOnClickListener {
            confirmPasswordVisible = !confirmPasswordVisible
            applyPasswordVisibility(
                binding.etConfirmPassword,
                binding.btnToggleConfirmPassword,
                confirmPasswordVisible
            )
        }

        binding.btnRegister.setOnClickListener {
            attemptRegister()
        }
    }

    private fun applyPasswordVisibility(editText: EditText, toggleButton: ImageButton, visible: Boolean) {
        val cursorPos = editText.selectionEnd.coerceAtLeast(0)
        editText.transformationMethod = if (visible) {
            HideReturnsTransformationMethod.getInstance()
        } else {
            PasswordTransformationMethod.getInstance()
        }
        toggleButton.setImageResource(
            if (visible) R.drawable.ic_visibility_off else R.drawable.ic_visibility
        )
        editText.setSelection(cursorPos.coerceAtMost(editText.text?.length ?: 0))
    }

    private fun attemptRegister() {
        val username = binding.etUsername.text?.toString()?.trim().orEmpty()
        val fullName = binding.etFullName.text?.toString()?.trim().orEmpty()
        val email = binding.etEmail.text?.toString()?.trim().orEmpty()
        val nim = binding.etNim.text?.toString()?.trim().orEmpty()
        val major = binding.etMajor.text?.toString()?.trim().orEmpty().ifBlank { "Teknik Informatika" }
        val semester = binding.etSemester.text?.toString()?.trim()?.toIntOrNull()?.coerceIn(1, 14) ?: 1
        val password = binding.etPassword.text?.toString().orEmpty()
        val confirmPassword = binding.etConfirmPassword.text?.toString().orEmpty()

        if (username.length < 3 || !Regex("^[a-zA-Z0-9._-]+$").matches(username)) {
            binding.etUsername.error = "Username minimal 3 karakter (huruf, angka, ., _, -)"
            binding.etUsername.requestFocus()
            return
        }
        if (fullName.isEmpty()) {
            binding.etFullName.error = "Nama lengkap wajib diisi"
            binding.etFullName.requestFocus()
            return
        }
        if (email.isEmpty() || !Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            binding.etEmail.error = "Format email tidak valid"
            binding.etEmail.requestFocus()
            return
        }
        if (password.length < 6) {
            binding.etPassword.error = "Password minimal 6 karakter"
            binding.etPassword.requestFocus()
            return
        }
        if (confirmPassword != password) {
            binding.etConfirmPassword.error = "Konfirmasi password tidak cocok"
            binding.etConfirmPassword.requestFocus()
            return
        }

        val request = RegisterRequest(
            username = username,
            nama_lengkap = fullName,
            email = email,
            password = password,
            nim = nim,
            program_studi = major,
            semester_saat_ini = semester
        )

        pendingRegisterRequest = request
        PermissionHelper.requestLocalNetworkWithRationale(
            activity = this,
            launcher = localNetworkPermissionLauncher,
            onAlreadyGranted = {
                pendingRegisterRequest = null
                performRegister(request)
            },
            onCancelled = {
                pendingRegisterRequest = null
            }
        )
    }

    private fun performRegister(request: RegisterRequest) {
        binding.btnRegister.isEnabled = false
        binding.btnRegister.text = "Mendaftar..."

        Login.register(request) { result ->
            result.onSuccess {
                Toast.makeText(this, "Akun berhasil dibuat!", Toast.LENGTH_SHORT).show()
                NavigationHelper.openBerandaFresh(this)
            }.onFailure { err ->
                binding.btnRegister.isEnabled = true
                binding.btnRegister.text = "Daftar Sekarang"
                Toast.makeText(
                    this,
                    err.message ?: "Gagal mendaftarkan akun",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }
}
