package com.heider.aicreator

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

object ApiClient {

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    suspend fun verifyCloudflare(
        accountId: String,
        apiToken: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanId = accountId.trim()
        val cleanToken = apiToken.trim()
        if (cleanId.isBlank() || cleanToken.isBlank()) {
            return@withContext Result.failure(
                IllegalArgumentException("Completa Account ID y API Token de Cloudflare.")
            )
        }

        val url = "https://api.cloudflare.com/client/v4/accounts/$cleanId/ai/models/search?per_page=1"
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $cleanToken")
            .get()
            .build()

        try {
            client.newCall(request).execute().use { res ->
                when {
                    res.isSuccessful -> Result.success("Cloudflare conectado · Datos y Wi-Fi")
                    res.code == 401 || res.code == 403 -> Result.failure(
                        IllegalStateException("Token inválido o sin permiso de Workers AI (HTTP ${res.code}).")
                    )
                    res.code == 404 -> Result.failure(
                        IllegalStateException("Account ID incorrecto o ruta no encontrada (HTTP 404).")
                    )
                    else -> Result.failure(
                        IllegalStateException("Cloudflare respondió HTTP ${res.code}.")
                    )
                }
            }
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException("Sin acceso a internet (${e.localizedMessage ?: "error de red"}).")
            )
        }
    }

    suspend fun generateImageWithCloudflare(
        context: Context,
        accountId: String,
        apiToken: String,
        model: String,
        userPrompt: String
    ): Result<File> = withContext(Dispatchers.IO) {
        val cleanId = accountId.trim()
        val cleanToken = apiToken.trim()
        val cleanModel = model.trim().ifBlank { PreferencesStore.DEFAULT_CF_MODEL }

        val realisticPrompt = buildString {
            append(userPrompt.trim())
            append(", natural candid everyday smartphone photograph, balanced realistic lighting, ")
            append("authentic natural colors, no yellow filter, no HDR, no CGI, realistic textures")
        }

        val payload = JSONObject().apply {
            put("prompt", realisticPrompt)
            if (cleanModel.contains("flux-1-schnell", ignoreCase = true)) {
                put("steps", 4)
            }
        }

        val url = "https://api.cloudflare.com/client/v4/accounts/$cleanId/ai/run/$cleanModel"
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $cleanToken")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        try {
            client.newCall(request).execute().use { res ->
                val bytes = res.body?.bytes()
                    ?: return@withContext Result.failure(IllegalStateException("Respuesta vacía de Cloudflare."))

                if (!res.isSuccessful) {
                    val detail = parseCloudflareError(bytes.toString(Charsets.UTF_8))
                    val msg = when (res.code) {
                        401, 403 -> "Token sin permiso de Workers AI (HTTP ${res.code})."
                        429 -> "Cupo diario de Cloudflare alcanzado (HTTP 429). Intenta más tarde."
                        else -> detail.ifBlank { "Error de Cloudflare (HTTP ${res.code})." }
                    }
                    return@withContext Result.failure(IllegalStateException(msg))
                }

                val contentType = res.header("Content-Type").orEmpty().lowercase()
                val imageBytes: ByteArray = if (contentType.startsWith("image/")) {
                    bytes
                } else {
                    val json = JSONObject(bytes.toString(Charsets.UTF_8))
                    if (!json.optBoolean("success", true)) {
                        val err = parseCloudflareError(json.toString())
                        return@withContext Result.failure(
                            IllegalStateException(err.ifBlank { "Cloudflare no pudo generar la imagen." })
                        )
                    }
                    val b64 = json.optJSONObject("result")?.optString("image").orEmpty()
                    if (b64.isBlank()) {
                        return@withContext Result.failure(
                            IllegalStateException("La respuesta no incluyó imagen base64.")
                        )
                    }
                    Base64.decode(b64, Base64.DEFAULT)
                }

                if (imageBytes.isEmpty()) {
                    return@withContext Result.failure(
                        IllegalStateException("La imagen recibida está vacía.")
                    )
                }

                val isJpeg = imageBytes.size >= 2 &&
                    imageBytes[0] == 0xFF.toByte() &&
                    imageBytes[1] == 0xD8.toByte()
                val ext = if (isJpeg) "jpg" else "png"
                val outFile = File(context.cacheDir, "heider_raw_${System.currentTimeMillis()}.$ext")
                outFile.writeBytes(imageBytes)
                Result.success(outFile)
            }
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException("No se pudo conectar con Cloudflare (${e.localizedMessage ?: "error"}). Revisa tus datos o Wi-Fi.")
            )
        }
    }

    suspend fun checkOptionalBackend(
        serverUrl: String,
        apiKey: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanUrl = serverUrl.trim().trimEnd('/')
        if (!cleanUrl.startsWith("http://") && !cleanUrl.startsWith("https://")) {
            return@withContext Result.failure(
                IllegalArgumentException("La URL del backend debe iniciar con http:// o https://")
            )
        }

        val reqBuilder = Request.Builder()
            .url("$cleanUrl/api/v1/health")
            .get()
        if (apiKey.isNotBlank()) {
            reqBuilder.header("X-Heider-Key", apiKey.trim())
        }

        try {
            client.newCall(reqBuilder.build()).execute().use { res ->
                if (res.isSuccessful) {
                    Result.success("Backend opcional conectado")
                } else {
                    Result.failure(IllegalStateException("Backend respondió HTTP ${res.code}."))
                }
            }
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException("No se alcanzó el backend opcional (${e.localizedMessage ?: "sin respuesta"}). Puedes dejarlo vacío.")
            )
        }
    }

    private fun parseCloudflareError(raw: String): String {
        return try {
            val errors = JSONObject(raw).optJSONArray("errors")
            if (errors != null && errors.length() > 0) {
                errors.optJSONObject(0)?.optString("message").orEmpty()
            } else {
                ""
            }
        } catch (_: Exception) {
            ""
        }
    }
}
