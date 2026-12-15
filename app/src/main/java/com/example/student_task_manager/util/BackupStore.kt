package com.example.student_task_manager.util

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Penyimpanan cadangan memakai Storage Access Framework (SAF), sehingga file
 * benar-benar ditulis ke folder yang dipilih pengguna — termasuk folder di
 * Google Drive lewat aplikasi Drive yang terpasang di perangkat.
 *
 * Tidak diperlukan OAuth client ID maupun izin storage: Android memberikan
 * izin baca/tulis hanya untuk folder yang dipilih (persisted permission).
 */
object BackupStore {

    const val MIME_TYPE = "application/json"
    const val FILE_PREFIX = "TugasKuliah_Backup_"

    private const val PREFS_NAME = "backup_prefs"
    private const val KEY_TREE_URI = "tree_uri"
    private const val KEY_TREE_LABEL = "tree_label"
    private const val KEY_LAST_NAME = "last_name"
    private const val KEY_LAST_AT = "last_at"
    private const val KEY_LAST_SIZE = "last_size"

    private const val MAX_BACKUP_FILES = 5
    private const val MAX_READ_BYTES = 20L * 1024 * 1024

    private val fileNameFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")

    data class BackupFileInfo(
        val name: String,
        val sizeBytes: Long,
        val providerLabel: String
    )

    data class LastBackup(
        val name: String,
        val epochMillis: Long,
        val sizeBytes: Long,
        val providerLabel: String
    )

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getTreeUri(context: Context): Uri? =
        prefs(context).getString(KEY_TREE_URI, null)?.let { runCatching { Uri.parse(it) }.getOrNull() }

    fun getProviderLabel(context: Context): String? =
        prefs(context).getString(KEY_TREE_LABEL, null)

    fun saveTreeUri(context: Context, uri: Uri, label: String) {
        prefs(context).edit()
            .putString(KEY_TREE_URI, uri.toString())
            .putString(KEY_TREE_LABEL, label)
            .apply()
    }

    fun clearTreeUri(context: Context) {
        prefs(context).edit()
            .remove(KEY_TREE_URI)
            .remove(KEY_TREE_LABEL)
            .remove(KEY_LAST_NAME)
            .remove(KEY_LAST_AT)
            .remove(KEY_LAST_SIZE)
            .apply()
    }

    fun lastBackup(context: Context): LastBackup? {
        val sp = prefs(context)
        val name = sp.getString(KEY_LAST_NAME, null) ?: return null
        if (name.isBlank()) return null
        return LastBackup(
            name = name,
            epochMillis = sp.getLong(KEY_LAST_AT, 0L),
            sizeBytes = sp.getLong(KEY_LAST_SIZE, 0L),
            providerLabel = sp.getString(KEY_TREE_LABEL, "Google Drive").orEmpty()
        )
    }

    fun isDriveUri(uri: Uri): Boolean {
        val authority = uri.authority?.lowercase().orEmpty()
        return authority.contains("com.google.android.apps.docs") ||
            (authority.contains("google") && authority.contains("drive"))
    }

    fun providerLabel(context: Context, uri: Uri): String {
        if (isDriveUri(uri)) return "Google Drive"
        val displayName = queryDisplayName(context, uri)
        return displayName ?: "Penyimpanan perangkat"
    }

    fun newFileName(): String {
        val stamp = LocalDateTime.now().format(fileNameFormatter)
        return "$FILE_PREFIX$stamp.json"
    }

    /**
     * Menulis isi cadangan sebagai dokumen baru di folder yang dipilih.
     * Mengembalikan info file setelah ukurannya diverifikasi lewat provider.
     */
    fun writeBackup(context: Context, treeUri: Uri, json: String): BackupFileInfo {
        val resolver = context.contentResolver
        val treeDocumentId = DocumentsContract.getTreeDocumentId(treeUri)
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocumentId)

        val bytes = json.toByteArray(Charsets.UTF_8)
        val name = newFileName()

        val createdUri = DocumentsContract.createDocument(
            resolver,
            parentUri,
            MIME_TYPE,
            name
        ) ?: throw IOException("Tidak dapat membuat file cadangan di folder yang dipilih")

        try {
            resolver.openOutputStream(createdUri, "wt")?.use { stream ->
                stream.write(bytes)
                stream.flush()
            } ?: throw IOException("Tidak dapat membuka file cadangan untuk ditulis")
        } catch (error: Throwable) {
            runCatching { DocumentsContract.deleteDocument(resolver, createdUri) }
            throw error
        }

        val writtenSize = runCatching { querySize(context, createdUri) }.getOrNull() ?: bytes.size.toLong()
        if (writtenSize <= 0L) {
            throw IOException("File cadangan kosong setelah ditulis")
        }

        val label = providerLabel(context, treeUri)
        val displayName = queryDisplayName(context, createdUri) ?: name

        prefs(context).edit()
            .putString(KEY_LAST_NAME, displayName)
            .putLong(KEY_LAST_AT, System.currentTimeMillis())
            .putLong(KEY_LAST_SIZE, writtenSize)
            .apply()

        pruneOldBackups(context, treeUri)

        return BackupFileInfo(displayName, writtenSize, label)
    }

    fun readText(context: Context, uri: Uri): String {
        val size = querySize(context, uri)
        if (size != null && size > MAX_READ_BYTES) {
            throw IOException("Ukuran file cadangan terlalu besar (${size / 1024} KB)")
        }
        return context.contentResolver.openInputStream(uri)?.use { stream ->
            val bytes = stream.readBytes()
            if (bytes.size > MAX_READ_BYTES) {
                throw IOException("Ukuran file cadangan terlalu besar")
            }
            String(bytes, Charsets.UTF_8)
        } ?: throw IOException("Tidak dapat membaca file cadangan")
    }

    fun displayName(context: Context, uri: Uri): String = queryDisplayName(context, uri) ?: "file cadangan"

    fun fileSize(context: Context, uri: Uri): Long = querySize(context, uri) ?: 0L

    private fun querySize(context: Context, uri: Uri): Long? = runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(Document.COLUMN_SIZE),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getLong(0) else null
        }
    }.getOrNull()

    private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(Document.COLUMN_DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()

    /**
     * Menyisakan maksimal [MAX_BACKUP_FILES] file cadangan terbaru di folder
     * agar Drive pengguna tidak dipenuhi file lama.
     */
    private fun pruneOldBackups(context: Context, treeUri: Uri) {
        runCatching {
            val resolver = context.contentResolver
            val treeDocumentId = DocumentsContract.getTreeDocumentId(treeUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocumentId)

            data class Child(val documentId: String, val name: String)

            val children = mutableListOf<Child>()
            resolver.query(
                childrenUri,
                arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val name = cursor.getString(1) ?: continue
                    if (name.startsWith(FILE_PREFIX) && name.endsWith(".json")) {
                        children.add(Child(cursor.getString(0), name))
                    }
                }
            }

            children.sortedByDescending { it.name }
                .drop(MAX_BACKUP_FILES)
                .forEach { child ->
                    runCatching {
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, child.documentId)
                        DocumentsContract.deleteDocument(resolver, docUri)
                    }
                }
        }
    }
}
