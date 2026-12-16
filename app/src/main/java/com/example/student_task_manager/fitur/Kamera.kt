package com.example.student_task_manager.fitur

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.activity.result.ActivityResultLauncher
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import com.example.student_task_manager.BuildConfig
import com.example.student_task_manager.model.TaskItem
import com.example.student_task_manager.model.UserProfile
import com.example.student_task_manager.network.ApiClient
import com.example.student_task_manager.network.toDomain
import com.example.student_task_manager.util.PermissionHelper
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * ============================================================================
 * FITUR KAMERA, KOMPRESI GAMBAR, & UNGGAH AMAN
 * ============================================================================
 *
 * Digunakan pada:
 * - `DetailTugasActivity`  : Melampirkan foto catatan/bukti tugas (`POST /tasks/attachment`).
 * - `PengaturanActivity`   : Mengambil atau mengganti foto profil (`POST /profile/avatar`).
 *
 * Alur Lengkap Fitur Kamera:
 * 1. Izin Runtime (`requestCameraWithRationale`):
 *    - Izin `CAMERA` diminta saat user memilih "Ambil Foto (Kamera)", didahului dialog alasan.
 *    - Bila ditolak, `handleCameraDenied()` memberi opsi buka Pengaturan atau lanjut pakai Galeri.
 * 2. URI Aman (`createCameraPhotoUri`):
 *    - Membuat file sementara di `cacheDir/camera_photos/` dan membungkusnya dengan `FileProvider`
 *      (`@xml/file_paths`) menjadi `content://` URI untuk dikirim ke aplikasi kamera sistem.
 * 3. Penghemat Memori & Kompresi (`compressUriToJpegFile`):
 *    - Membaca dimensi gambar dulu (`inJustDecodeBounds = true`) agar tidak kehabisan RAM.
 *    - Menghitung `inSampleSize`, memutar sesuai tag EXIF agar tidak miring, memperkecil sisi
 *      terpanjang maksimal 1280px, mengompres JPEG <= 1 MB ke `cacheDir/compressed_uploads/`,
 *      dan membebaskan memori bitmap dengan `.recycle()`.
 * 4. Unggah & Unduh Aman:
 *    - `uploadTaskAttachment()` & `uploadProfileAvatar()` mengirim file via Retrofit `@Multipart`
 *      lalu menghapus file cache sementara setelah selesai.
 *    - Server PHP memvalidasi byte biner gambar (`finfo_file` + `getimagesize`) dan menyimpan nama acak.
 *    - `loadImageBitmapFromServer()` mengunduh gambar dari server dengan header `X-API-Key` & `Bearer`.
 */
object Kamera {

    private const val MAX_DIMENSION_PX = 1280
    private const val MAX_OUTPUT_BYTES = 1024 * 1024 // 1 MB

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val downloadClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    // =========================================================================
    // 1. IZIN RUNTIME KAMERA
    // =========================================================================

    fun hasCameraPermission(activity: AppCompatActivity): Boolean {
        return ContextCompat.checkSelfPermission(
            activity,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
    }

    /** Meminta izin kamera dengan dialog penjelasan sebelum dialog izin sistem tampil. */
    fun requestCameraWithRationale(
        activity: AppCompatActivity,
        launcher: ActivityResultLauncher<String>,
        onAlreadyGranted: () -> Unit,
        onCancelled: (() -> Unit)? = null
    ) {
        if (hasCameraPermission(activity)) {
            onAlreadyGranted()
            return
        }

        MaterialAlertDialogBuilder(activity)
            .setTitle("Izin Kamera Diperlukan")
            .setMessage(
                "Kamera digunakan untuk memfoto catatan kuliah, papan tulis, atau bukti tugas " +
                    "agar langsung terlampir pada tugas ini. Kamu tetap dapat menggunakan Galeri atau " +
                    "fitur lain bila izin ditolak."
            )
            .setPositiveButton("Izinkan Kamera") { _, _ ->
                launcher.launch(Manifest.permission.CAMERA)
            }
            .setNegativeButton("Nanti") { _, _ ->
                onCancelled?.invoke()
            }
            .show()
    }

    /** Menangani penolakan izin kamera dengan opsi membuka Pengaturan atau memakai Galeri. */
    fun handleCameraDenied(
        activity: AppCompatActivity,
        onContinueWithoutCamera: (() -> Unit)? = null
    ) {
        val canAskAgain = ActivityCompat.shouldShowRequestPermissionRationale(
            activity,
            Manifest.permission.CAMERA
        )
        val message = if (canAskAgain) {
            "Izin kamera ditolak. Aplikasi tetap berjalan normal — kamu bisa memilih foto dari Galeri atau mengizinkan kamera nanti."
        } else {
            "Izin kamera ditolak permanen. Buka Pengaturan aplikasi untuk mengaktifkan akses Kamera, atau gunakan Galeri sebagai alternatif."
        }

        MaterialAlertDialogBuilder(activity)
            .setTitle("Akses Kamera Tidak Aktif")
            .setMessage(message)
            .setPositiveButton("Buka Pengaturan") { _, _ ->
                PermissionHelper.openAppSettings(activity)
            }
            .setNegativeButton("Lanjutkan Tanpa Kamera") { _, _ ->
                onContinueWithoutCamera?.invoke()
            }
            .show()
    }

    // =========================================================================
    // 2. FILEPROVIDER & KOMPRESI GAMBAR
    // =========================================================================

    /** Menyiapkan file sementara di `cacheDir/camera_photos` beserta URI `FileProvider`. */
    fun createCameraPhotoUri(context: Context): Pair<Uri, File> {
        val dir = File(context.cacheDir, "camera_photos").apply { mkdirs() }
        val file = File(dir, "capture_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        return uri to file
    }

    /** Membaca foto dari kamera/galeri, memperbaiki rotasi EXIF, mengecilkan, dan kompres ke <= 1 MB. */
    suspend fun compressUriToJpegFile(context: Context, sourceUri: Uri): File =
        withContext(Dispatchers.IO) {
            val resolver = context.contentResolver

            val boundsOptions = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            val boundsInput = resolver.openInputStream(sourceUri)
                ?: throw IllegalStateException("Gagal membaca gambar dari perangkat")
            boundsInput.use { input ->
                BitmapFactory.decodeStream(input, null, boundsOptions)
            }

            if (boundsOptions.outWidth <= 0 || boundsOptions.outHeight <= 0) {
                throw IllegalStateException("File yang dipilih bukan gambar yang valid")
            }

            val sampleSize = calculateInSampleSize(
                boundsOptions.outWidth,
                boundsOptions.outHeight,
                MAX_DIMENSION_PX,
                MAX_DIMENSION_PX
            )

            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decodeInput = resolver.openInputStream(sourceUri)
                ?: throw IllegalStateException("Gagal membaca gambar dari perangkat")
            val sampled = decodeInput.use { input ->
                BitmapFactory.decodeStream(input, null, decodeOptions)
            } ?: throw IllegalStateException("Gagal mendekode gambar")

            val oriented = applyExifRotationIfNeeded(context, sourceUri, sampled)
            val resized = scaleDownIfNeeded(oriented, MAX_DIMENSION_PX)
            if (resized !== oriented) {
                oriented.recycle()
            }

            val compressedBytes = compressBitmapToTargetBytes(resized, MAX_OUTPUT_BYTES)
            resized.recycle()

            val outDir = File(context.cacheDir, "compressed_uploads").apply { mkdirs() }
            val outFile = File(outDir, "upload_${UUID.randomUUID()}.jpg")
            FileOutputStream(outFile).use { fos ->
                fos.write(compressedBytes)
            }
            outFile
        }

    fun toMultipartPart(file: File, fieldName: String = "file"): MultipartBody.Part {
        val body = file.asRequestBody("image/jpeg".toMediaType())
        return MultipartBody.Part.createFormData(fieldName, file.name, body)
    }

    // =========================================================================
    // 3. UNGGAH KE SERVER & MUAT GAMBAR TERAUTENTIKASI
    // =========================================================================

    /** Mengunggah foto lampiran tugas (`POST /tasks/attachment`) dan memperbarui cache RAM. */
    fun uploadTaskAttachment(
        taskId: String,
        imageFile: File,
        displayName: String,
        onResult: ((Result<TaskItem>) -> Unit)? = null
    ) {
        val numericTaskId = taskId.toIntOrNull()
        if (numericTaskId == null || numericTaskId <= 0) {
            onResult?.invoke(Result.failure(IllegalStateException("Tugas belum tersinkron dengan server")))
            return
        }
        if (!Login.isLoggedIn()) {
            onResult?.invoke(Result.failure(IllegalStateException("Sesi login tidak valid. Silakan login ulang.")))
            return
        }

        val existing = Memory.getTaskById(taskId)
        scope.launch {
            val result = runCatching {
                val part = toMultipartPart(imageFile, "file")
                val nameBody = displayName.trim()
                    .ifBlank { imageFile.name }
                    .toRequestBody("text/plain".toMediaType())

                val response = try {
                    ApiClient.service.uploadTaskAttachment(numericTaskId, part, nameBody)
                } catch (e: IOException) {
                    throw IllegalStateException(
                        "Tidak bisa menghubungi server API (${BuildConfig.API_BASE_URL}). " +
                            "Pastikan backend PHP sudah berjalan dan perangkat/emulator terhubung.",
                        e
                    )
                }

                if (!response.isSuccessful) {
                    throw IllegalStateException(Token.parseApiError(response))
                }

                val dto = response.body()?.task
                    ?: throw IllegalStateException("Respons unggahan kosong")
                dto.toDomain(existing)
            }.also {
                runCatching { imageFile.delete() }
            }

            withContext(Dispatchers.Main) {
                result.onSuccess { serverTask ->
                    Memory.upsertTaskInMemory(serverTask)
                    Memory.saveTasks()
                    Memory.notifyListeners()
                    onResult?.invoke(Result.success(serverTask))
                }.onFailure { error ->
                    onResult?.invoke(Result.failure(error))
                }
            }
        }
    }

    /** Mengunggah foto profil/avatar (`POST /profile/avatar`) dan memperbarui profil di cache. */
    fun uploadProfileAvatar(
        imageFile: File,
        displayName: String,
        onResult: ((Result<UserProfile>) -> Unit)? = null
    ) {
        if (!Login.isLoggedIn()) {
            onResult?.invoke(Result.failure(IllegalStateException("Sesi login tidak valid. Silakan login ulang.")))
            return
        }

        scope.launch {
            val result = runCatching {
                val part = toMultipartPart(imageFile, "file")
                val nameBody = displayName.trim()
                    .ifBlank { imageFile.name }
                    .toRequestBody("text/plain".toMediaType())

                val response = try {
                    ApiClient.service.uploadProfileAvatar(part, nameBody)
                } catch (e: IOException) {
                    throw IllegalStateException(
                        "Tidak bisa menghubungi server API (${BuildConfig.API_BASE_URL}). " +
                            "Pastikan backend PHP sudah berjalan dan perangkat/emulator terhubung.",
                        e
                    )
                }

                if (!response.isSuccessful) {
                    throw IllegalStateException(Token.parseApiError(response))
                }

                val dto = response.body()?.profile
                    ?: throw IllegalStateException("Respons unggah foto profil kosong")
                dto.toDomain()
            }.also {
                runCatching { imageFile.delete() }
            }

            withContext(Dispatchers.Main) {
                result.onSuccess { updated ->
                    Memory.userProfile = updated
                    Memory.saveProfile()
                    Memory.notifyListeners()
                    onResult?.invoke(Result.success(updated))
                }.onFailure { error ->
                    onResult?.invoke(Result.failure(error))
                }
            }
        }
    }

    /** Mengunduh file gambar dari server PHP dengan menyertakan `X-API-Key` dan `Bearer Token`. */
    suspend fun loadImageBitmapFromServer(urlOrPath: String): Bitmap? = withContext(Dispatchers.IO) {
        val resolvedUrl = resolveAttachmentUrl(urlOrPath) ?: return@withContext null
        runCatching {
            val requestBuilder = Request.Builder()
                .url(resolvedUrl)
                .header("X-API-Key", BuildConfig.API_KEY)
            Token.authToken?.takeIf { it.isNotBlank() }?.let { token ->
                requestBuilder.header("Authorization", "Bearer $token")
            }
            downloadClient.newCall(requestBuilder.build()).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val bytes = response.body?.bytes() ?: return@use null
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }
        }.getOrNull()
    }

    fun resolveAttachmentUrl(urlOrPath: String): String? {
        val trimmed = urlOrPath.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return trimmed
        }
        val base = BuildConfig.API_BASE_URL.trimEnd('/')
        val path = if (trimmed.startsWith("/")) trimmed else "/$trimmed"
        return "$base$path"
    }

    internal fun calculateInSampleSize(
        width: Int,
        height: Int,
        reqWidth: Int,
        reqHeight: Int
    ): Int {
        var inSampleSize = 1
        if (height > reqHeight || width > reqWidth) {
            val halfHeight = height / 2
            val halfWidth = width / 2
            while ((halfHeight / inSampleSize) >= reqHeight &&
                (halfWidth / inSampleSize) >= reqWidth
            ) {
                inSampleSize *= 2
            }
        }
        return inSampleSize
    }

    private fun applyExifRotationIfNeeded(
        context: Context,
        sourceUri: Uri,
        bitmap: Bitmap
    ): Bitmap {
        val orientation = runCatching {
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                ExifInterface(input).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL

        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (degrees == 0f) return bitmap

        val matrix = Matrix().apply { postRotate(degrees) }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) {
            bitmap.recycle()
        }
        return rotated
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDimension: Int): Bitmap {
        val maxSide = max(bitmap.width, bitmap.height)
        if (maxSide <= maxDimension) return bitmap
        val ratio = maxDimension.toFloat() / maxSide.toFloat()
        val targetW = (bitmap.width * ratio).roundToInt().coerceAtLeast(1)
        val targetH = (bitmap.height * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }

    private fun compressBitmapToTargetBytes(bitmap: Bitmap, maxBytes: Int): ByteArray {
        val baos = ByteArrayOutputStream()
        var quality = 85
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, baos)
        while (baos.size() > maxBytes && quality > 35) {
            baos.reset()
            quality -= 10
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, baos)
        }
        return baos.toByteArray()
    }
}
