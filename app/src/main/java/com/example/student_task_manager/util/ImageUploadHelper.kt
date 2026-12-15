package com.example.student_task_manager.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import com.example.student_task_manager.BuildConfig
import com.example.student_task_manager.network.ApiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.roundToInt

object ImageUploadHelper {

    private const val MAX_DIMENSION_PX = 1280
    private const val MAX_OUTPUT_BYTES = 1024 * 1024 // 1 MB

    private val downloadClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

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

    suspend fun compressUriToJpegFile(context: Context, sourceUri: Uri): File =
        withContext(Dispatchers.IO) {
            val resolver = context.contentResolver

            val boundsOptions = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            // Catatan: decodeStream() dengan inJustDecodeBounds memang mengembalikan
            // null (yang diinginkan hanya nilai outWidth/outHeight). Jangan gunakan
            // hasil decode sebagai penentu keberhasilan membuka stream.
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

    suspend fun loadImageBitmapFromServer(urlOrPath: String): Bitmap? = withContext(Dispatchers.IO) {
        val resolvedUrl = resolveAttachmentUrl(urlOrPath) ?: return@withContext null
        runCatching {
            val requestBuilder = Request.Builder()
                .url(resolvedUrl)
                .header("X-API-Key", BuildConfig.API_KEY)
            // Endpoint file di server kini wajib Bearer token (sama seperti API lain).
            ApiClient.authToken?.takeIf { it.isNotBlank() }?.let { token ->
                requestBuilder.header("Authorization", "Bearer $token")
            }
            val request = requestBuilder.build()
            downloadClient.newCall(request).execute().use { response ->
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
