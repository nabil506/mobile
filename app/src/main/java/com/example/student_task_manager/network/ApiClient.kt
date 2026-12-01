package com.example.student_task_manager.network

import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

data class ApiResponse(
    val isSuccessful: Boolean,
    val statusCode: Int,
    val body: JSONObject? = null,
    val errorMessage: String? = null
)

object ApiClient {

    private const val CONNECT_TIMEOUT_MS = 5000
    private const val READ_TIMEOUT_MS = 8000

    fun get(path: String): ApiResponse = request("GET", path, null)

    fun post(path: String, payload: JSONObject): ApiResponse = request("POST", path, payload)

    fun put(path: String, payload: JSONObject): ApiResponse = request("PUT", path, payload)

    fun patch(path: String, payload: JSONObject? = null): ApiResponse = request("PATCH", path, payload)

    fun delete(path: String): ApiResponse = request("DELETE", path, null)

    private fun request(method: String, path: String, payload: JSONObject?): ApiResponse {
        var connection: HttpURLConnection? = null
        return try {
            val fullUrl = "${ApiConfig.getBaseUrl()}$path"
            connection = (URL(fullUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", "application/json")
                if (payload != null || method == "POST" || method == "PUT" || method == "PATCH") {
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    doOutput = true
                }
            }

            if (connection.doOutput) {
                OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write((payload ?: JSONObject()).toString())
                    writer.flush()
                }
            }

            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val rawText = if (stream != null) {
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            } else {
                ""
            }

            val json = if (rawText.isNotBlank()) runCatching { JSONObject(rawText) }.getOrNull() else null
            if (code in 200..299) {
                ApiResponse(isSuccessful = true, statusCode = code, body = json)
            } else {
                val msg = json?.optString("message").takeUnless { it.isNullOrBlank() } ?: "HTTP $code"
                ApiResponse(isSuccessful = false, statusCode = code, body = json, errorMessage = msg)
            }
        } catch (e: Exception) {
            ApiResponse(
                isSuccessful = false,
                statusCode = -1,
                errorMessage = e.message ?: "Tidak dapat terhubung ke server backend"
            )
        } finally {
            connection?.disconnect()
        }
    }
}
