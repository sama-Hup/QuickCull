package com.quickcull.app

import android.content.Context
import android.net.Uri
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

object DriveUploader {
    const val DEFAULT_FOLDER_ID = "1geUtSKFmQTkDN9GTYsu9bW-bGwnVV_F0"
    const val DEFAULT_FOLDER_URL = "https://drive.google.com/drive/folders/1geUtSKFmQTkDN9GTYsu9bW-bGwnVV_F0"

    suspend fun uploadViaAppsScript(
        context: Context,
        gasUrl: String,
        folderId: String,
        uri: Uri,
        fileName: String
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return@withContext false
            val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
            val payload = JSONObject().apply {
                put("folderId", folderId.ifBlank { DEFAULT_FOLDER_ID })
                put("fileName", fileName)
                put("mimeType", "image/jpeg")
                put("base64", b64)
            }.toString()

            val conn = (URL(gasUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 20000
                readTimeout = 60000
                setRequestProperty("Content-Type", "text/plain; charset=utf-8")
                instanceFollowRedirects = true
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload) }
            val code = conn.responseCode
            conn.disconnect()
            code in 200..399
        } catch (_: Throwable) {
            false
        }
    }
}
