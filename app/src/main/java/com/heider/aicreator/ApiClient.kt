package com.heider.aicreator

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class ApiException(message: String, val statusCode: Int = 0) : Exception(message)

class ApiClient {

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .callTimeout(180, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val fastVerifyClient = client.newBuilder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(40, TimeUnit.SECONDS)
        .build()

    private suspend fun executeCancellable(
        request: Request,
        httpClient: OkHttpClient = client
    ): Pair<Int, Pair<String, ByteArray>> = suspendCancellableCoroutine { cont ->
        val call = httpClient.newCall(request)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    response.use { res ->
                        val contentType = res.header("Content-Type").orEmpty().lowercase()
                        val bytes = res.body?.bytes() ?: ByteArray(0)
                        if (cont.isActive) {
                            cont.resume(res.code to (contentType to bytes))
                        }
                    }
                } catch (e: Exception) {
                    if (cont.isActive) cont.resumeWithException(e)
                }
            }
        })
    }

    suspend fun verifyCloudflare(accountIdRaw: String, tokenRaw: String): Result<String> {
        return withContext(Dispatchers.IO) {
            val accountId = PreferencesStore.sanitizeAccountId(accountIdRaw)
            val token = PreferencesStore.sanitizeCloudflareToken(tokenRaw)
            if (accountId.isBlank() || token.isBlank()) {
                return@withContext Result.failure(
                    ApiException("Falta el Account ID o el API Token de Cloudflare.")
                )
            }
            if (accountId.length != 32) {
                return@withContext Result.failure(
                    ApiException("El Account ID debe tener 32 caracteres.")
                )
            }
            try {
                // Valida simultáneamente Account ID y permiso Workers AI Read
                val modelsReq = Request.Builder()
                    .url("https://api.cloudflare.com/client/v4/accounts/$accountId/ai/models/search?per_page=1")
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()
                val (code, payload) = executeCancellable(modelsReq, fastVerifyClient)
                val bodyText = payload.second.toString(Charsets.UTF_8)
                if (code in 200..299 && bodyText.contains("\"success\":true")) {
                    return@withContext Result.success("Cloudflare verificado")
                }

                // Fallback si el token solo permite verify
                val verifyReq = Request.Builder()
                    .url("https://api.cloudflare.com/client/v4/user/tokens/verify")
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()
                val (vCode, vPayload) = executeCancellable(verifyReq, fastVerifyClient)
                val vBody = vPayload.second.toString(Charsets.UTF_8)
                if (vCode in 200..299 && vBody.contains("\"success\":true")) {
                    return@withContext Result.failure(
                        ApiException("Token válido, pero revisa el Account ID o el permiso Workers AI.", code)
                    )
                }

                Result.failure(
                    ApiException(parseCloudflareError(code, bodyText), code)
                )
            } catch (e: IOException) {
                Result.failure(ApiException("Sin conexión o red muy lenta al validar Cloudflare."))
            } catch (e: Exception) {
                Result.failure(ApiException(e.message ?: "No se pudo validar Cloudflare."))
            }
        }
    }

    suspend fun verifyGoogle(apiKeyRaw: String): Result<String> {
        return withContext(Dispatchers.IO) {
            val apiKey = PreferencesStore.sanitizeGenericKey(apiKeyRaw)
            if (apiKey.isBlank()) {
                return@withContext Result.failure(ApiException("Falta la API Key de Google AI Studio."))
            }
            try {
                val req = Request.Builder()
                    .url("https://generativelanguage.googleapis.com/v1beta/models?pageSize=1")
                    .header("x-goog-api-key", apiKey)
                    .get()
                    .build()
                val (code, payload) = executeCancellable(req, fastVerifyClient)
                val bodyText = payload.second.toString(Charsets.UTF_8)
                if (code in 200..299) {
                    Result.success("Google AI Studio verificado")
                } else {
                    Result.failure(ApiException(parseGoogleError(code, bodyText), code))
                }
            } catch (e: IOException) {
                Result.failure(ApiException("Sin conexión al validar Google AI Studio."))
            } catch (e: Exception) {
                Result.failure(ApiException(e.message ?: "Error al validar Google AI Studio."))
            }
        }
    }

    suspend fun enhancePromptWithAgent(
        settings: AppSettings,
        userIdea: String,
        targetMode: CreatorMode,
        aspect: AspectPreset,
        audioPreference: AudioPreference
    ): Pair<String, Boolean> {
        val cleanIdea = userIdea.trim()
        val fallbackPrompt = buildLocalEnhancedPrompt(cleanIdea, targetMode, aspect, audioPreference, settings.styleRules)
        if (!settings.hasCloudflare) {
            return fallbackPrompt to false
        }

        val audioLine = when {
            targetMode != CreatorMode.VIDEO -> "Static photograph (no motion)."
            audioPreference == AudioPreference.AMBIENT_ONLY ->
                "Audio: natural ambient environmental sounds only (wind, water, birds, footsteps, distant traffic); no background music and no voiceover."
            audioPreference == AudioPreference.NO_AUDIO ->
                "Audio: silent video, no audio or music."
            else ->
                "Audio: natural calm human voice matching the user's explicit request plus subtle natural ambient sound; no robotic tone and no distracting music."
        }

        val systemPrompt = """
            You are an expert visual prompt director for natural, photorealistic AI image and video generation.
            Rewrite the user's short idea (often in Spanish) into ONE concise, vivid English prompt (60-110 words).
            Always apply these mandatory rules:
            ${settings.styleRules}
            Frame framing rule: match aspect ratio ${aspect.apiRatio}, keep main subject cleanly centered and fully visible with breathing room.
            $audioLine
            Output ONLY the final English prompt text. Do not add quotes, titles, markdown, or explanations.
        """.trimIndent()

        return withContext(Dispatchers.IO) {
            try {
                val model = settings.cloudflareAgentModel.ifBlank { DEFAULT_CLOUDFLARE_AGENT_MODEL }
                val url = "https://api.cloudflare.com/client/v4/accounts/${settings.cloudflareAccountId}/ai/run/$model"
                val messages = JSONArray()
                    .put(JSONObject().put("role", "system").put("content", systemPrompt))
                    .put(JSONObject().put("role", "user").put("content", "User idea: $cleanIdea"))

                val body = JSONObject()
                    .put("messages", messages)
                    .put("max_tokens", 240)
                    .toString()

                val request = Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer ${settings.cloudflareApiToken}")
                    .post(body.toRequestBody(jsonMediaType))
                    .build()

                val (code, payload) = executeCancellable(request, fastVerifyClient)
                if (code !in 200..299) {
                    return@withContext fallbackPrompt to false
                }
                val text = payload.second.toString(Charsets.UTF_8)
                val root = JSONObject(text)
                val resultObj = root.optJSONObject("result")
                val extracted = when {
                    resultObj != null && resultObj.has("response") -> resultObj.optString("response")
                    resultObj != null && resultObj.optJSONArray("choices") != null ->
                        resultObj.optJSONArray("choices")
                            ?.optJSONObject(0)
                            ?.optJSONObject("message")
                            ?.optString("content")
                    root.optJSONArray("choices") != null ->
                        root.optJSONArray("choices")
                            ?.optJSONObject(0)
                            ?.optJSONObject("message")
                            ?.optString("content")
                    else -> null
                }?.trim()?.trim('"')

                if (!extracted.isNullOrBlank() && extracted.length >= 25) {
                    extracted to true
                } else {
                    fallbackPrompt to false
                }
            } catch (_: Exception) {
                fallbackPrompt to false
            }
        }
    }

    suspend fun generateCloudflareImage(
        settings: AppSettings,
        prompt: String,
        aspect: AspectPreset,
        seed: Int
    ): ByteArray = withContext(Dispatchers.IO) {
        if (!settings.hasCloudflare) {
            throw ApiException("Configura Cloudflare Account ID y API Token en Ajustes.")
        }
        val model = settings.cloudflareImageModel.ifBlank { DEFAULT_CLOUDFLARE_IMAGE_MODEL }
        val url = "https://api.cloudflare.com/client/v4/accounts/${settings.cloudflareAccountId}/ai/run/$model"
        val framingPrompt = buildFramingHint(prompt, aspect)

        val payloadJson = JSONObject()
            .put("prompt", framingPrompt)
            .put("steps", 4)
            .put("seed", seed)

        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer ${settings.cloudflareApiToken}")
            .post(payloadJson.toString().toRequestBody(jsonMediaType))
            .build()

        val (code, payload) = executeCancellable(request)
        val (contentType, bytes) = payload

        if (code !in 200..299) {
            val errorText = bytes.toString(Charsets.UTF_8)
            throw ApiException(parseCloudflareError(code, errorText), code)
        }

        if (contentType.startsWith("image/")) {
            return@withContext bytes
        }

        val text = bytes.toString(Charsets.UTF_8)
        val root = try {
            JSONObject(text)
        } catch (e: Exception) {
            throw ApiException("Respuesta inesperada de Cloudflare al generar imagen.")
        }
        if (!root.optBoolean("success", true)) {
            throw ApiException(parseCloudflareError(code, text), code)
        }
        val rawImage = root.optJSONObject("result")?.optString("image").orEmpty()
        if (rawImage.isBlank()) {
            throw ApiException("Cloudflare no devolvió datos de imagen para el modelo $model.")
        }
        val cleanBase64 = rawImage.substringAfter("base64,", rawImage)
        Base64.decode(cleanBase64, Base64.DEFAULT)
    }

    suspend fun generateGoogleImage(
        settings: AppSettings,
        prompt: String,
        aspect: AspectPreset,
        referenceBytes: ByteArray?
    ): ByteArray = withContext(Dispatchers.IO) {
        if (!settings.hasGoogleImage) {
            throw ApiException("Configura la API Key y el ID del modelo Nano Banana en Ajustes → Google AI Studio.")
        }
        val url =
            "https://generativelanguage.googleapis.com/v1beta/models/${settings.googleImageModel}:generateContent"

        val parts = JSONArray()
        if (referenceBytes != null && referenceBytes.isNotEmpty()) {
            parts.put(
                JSONObject().put(
                    "inlineData",
                    JSONObject()
                        .put("mimeType", "image/jpeg")
                        .put("data", Base64.encodeToString(referenceBytes, Base64.NO_WRAP))
                )
            )
        }
        parts.put(JSONObject().put("text", buildFramingHint(prompt, aspect)))

        fun buildRequest(includeImageConfig: Boolean): Request {
            val genConfig = JSONObject().put("responseModalities", JSONArray().put("IMAGE").put("TEXT"))
            if (includeImageConfig) {
                genConfig.put("imageConfig", JSONObject().put("aspectRatio", aspect.apiRatio))
            }
            val body = JSONObject()
                .put("contents", JSONArray().put(JSONObject().put("parts", parts)))
                .put("generationConfig", genConfig)
                .toString()
            return Request.Builder()
                .url(url)
                .header("x-goog-api-key", settings.googleApiKey)
                .post(body.toRequestBody(jsonMediaType))
                .build()
        }

        var (code, payload) = executeCancellable(buildRequest(includeImageConfig = true))
        if (code == 400 && payload.second.toString(Charsets.UTF_8).contains("imageConfig", ignoreCase = true)) {
            val retry = executeCancellable(buildRequest(includeImageConfig = false))
            code = retry.first
            payload = retry.second
        }

        val text = payload.second.toString(Charsets.UTF_8)
        if (code !in 200..299) {
            throw ApiException(parseGoogleError(code, text), code)
        }

        val root = JSONObject(text)
        val candidates = root.optJSONArray("candidates")
        val contentParts = candidates?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
        if (contentParts != null) {
            for (i in 0 until contentParts.length()) {
                val p = contentParts.optJSONObject(i) ?: continue
                val inlineData = p.optJSONObject("inlineData") ?: p.optJSONObject("inline_data")
                val b64 = inlineData?.optString("data").orEmpty()
                if (b64.isNotBlank()) {
                    return@withContext Base64.decode(b64, Base64.DEFAULT)
                }
            }
        }
        throw ApiException("Google no devolvió imagen. Verifica el ID del modelo en Ajustes.")
    }

    suspend fun generateGoogleVeoVideo(
        context: Context,
        settings: AppSettings,
        prompt: String,
        aspect: AspectPreset,
        durationSeconds: Int,
        referenceBytes: ByteArray?,
        onProgress: (String, Float?) -> Unit
    ): File = withContext(Dispatchers.IO) {
        if (!settings.hasGoogleVideo) {
            throw ApiException("Configura la API Key y el ID de Veo 3 en Ajustes → Google AI Studio.")
        }

        val startUrl =
            "https://generativelanguage.googleapis.com/v1beta/models/${settings.googleVideoModel}:predictLongRunning"

        val instance = JSONObject().put("prompt", prompt)
        if (referenceBytes != null && referenceBytes.isNotEmpty()) {
            instance.put(
                "image",
                JSONObject()
                    .put("bytesBase64Encoded", Base64.encodeToString(referenceBytes, Base64.NO_WRAP))
                    .put("mimeType", "image/jpeg")
            )
        }

        fun buildStartRequest(includeDuration: Boolean): Request {
            val params = JSONObject().put("aspectRatio", aspect.veoRatio)
            if (includeDuration) {
                params.put("durationSeconds", durationSeconds.coerceIn(5, 8))
            }
            val body = JSONObject()
                .put("instances", JSONArray().put(instance))
                .put("parameters", params)
                .toString()
            return Request.Builder()
                .url(startUrl)
                .header("x-goog-api-key", settings.googleApiKey)
                .post(body.toRequestBody(jsonMediaType))
                .build()
        }

        onProgress("Enviando escena a Veo 3...", 0.08f)
        var (startCode, startPayload) = executeCancellable(buildStartRequest(includeDuration = true))
        if (startCode == 400 && startPayload.second.toString(Charsets.UTF_8).contains("duration", ignoreCase = true)) {
            val retry = executeCancellable(buildStartRequest(includeDuration = false))
            startCode = retry.first
            startPayload = retry.second
        }
        val startBody = startPayload.second.toString(Charsets.UTF_8)
        if (startCode !in 200..299) {
            throw ApiException(parseGoogleError(startCode, startBody), startCode)
        }

        val opName = JSONObject(startBody).optString("name")
        if (opName.isBlank()) {
            throw ApiException("Veo 3 no devolvió identificador de tarea.")
        }

        val pollUrl = "https://generativelanguage.googleapis.com/v1beta/$opName"
        val maxAttempts = 40 // ~4 minutos max
        var finishedJson: JSONObject? = null

        for (attempt in 1..maxAttempts) {
            val pct = (0.12f + (attempt.toFloat() / maxAttempts) * 0.72f).coerceAtMost(0.84f)
            onProgress("Renderizando video en Veo 3 (${attempt * 6}s)...", pct)
            delay(6_000)

            val pollReq = Request.Builder()
                .url(pollUrl)
                .header("x-goog-api-key", settings.googleApiKey)
                .get()
                .build()
            val (pollCode, pollPayload) = executeCancellable(pollReq)
            val pollText = pollPayload.second.toString(Charsets.UTF_8)
            if (pollCode !in 200..299) {
                throw ApiException(parseGoogleError(pollCode, pollText), pollCode)
            }
            val opJson = JSONObject(pollText)
            if (opJson.optBoolean("done", false)) {
                val opError = opJson.optJSONObject("error")
                if (opError != null) {
                    throw ApiException(opError.optString("message", "Error generando video en Veo 3."))
                }
                finishedJson = opJson
                break
            }
        }

        val doneObj = finishedJson
            ?: throw ApiException("Veo 3 tardó más de lo esperado. Intenta de nuevo o verifica tu conexión.")

        onProgress("Descargando video MP4...", 0.90f)
        val outFile = File(context.cacheDir, "veo_${System.currentTimeMillis()}.mp4")

        val responseObj = doneObj.optJSONObject("response")
        val sampleVideo = responseObj
            ?.optJSONObject("generateVideoResponse")
            ?.optJSONArray("generatedSamples")
            ?.optJSONObject(0)
            ?.optJSONObject("video")

        val videoUri = sampleVideo?.optString("uri").orEmpty()
            .ifBlank {
                responseObj?.optJSONArray("predictions")
                    ?.optJSONObject(0)
                    ?.optString("videoUri")
                    .orEmpty()
            }

        val inlineBytesB64 = sampleVideo?.optString("bytesBase64Encoded").orEmpty()
            .ifBlank {
                responseObj?.optJSONArray("predictions")
                    ?.optJSONObject(0)
                    ?.optString("bytesBase64Encoded")
                    .orEmpty()
            }

        when {
            inlineBytesB64.isNotBlank() -> {
                outFile.writeBytes(Base64.decode(inlineBytesB64, Base64.DEFAULT))
                outFile
            }
            videoUri.isNotBlank() -> {
                downloadVideoFile(videoUri, settings.googleApiKey, outFile)
            }
            else -> throw ApiException("Veo 3 terminó pero no incluyó un archivo MP4 descargable.")
        }
    }

    private suspend fun downloadVideoFile(url: String, apiKey: String, dest: File): File {
        val withHeader = Request.Builder()
            .url(url)
            .header("x-goog-api-key", apiKey)
            .get()
            .build()
        var (code, payload) = executeCancellable(withHeader)
        if (code in 400..403) {
            val withoutHeader = Request.Builder().url(url).get().build()
            val retry = executeCancellable(withoutHeader)
            code = retry.first
            payload = retry.second
        }
        if (code !in 200..299 || payload.second.isEmpty()) {
            throw ApiException("No se pudo descargar el MP4 desde Veo 3 (HTTP $code).", code)
        }
        dest.writeBytes(payload.second)
        return dest
    }

    suspend fun generateBackendImage(
        settings: AppSettings,
        prompt: String,
        aspect: AspectPreset
    ): ByteArray = withContext(Dispatchers.IO) {
        if (!settings.hasBackend) {
            throw ApiException("Configura la URL del backend opcional en Ajustes.")
        }
        val body = JSONObject()
            .put("prompt", prompt)
            .put("aspect_ratio", aspect.apiRatio)
            .toString()
        val reqBuilder = Request.Builder()
            .url("${settings.backendBaseUrl}/generate-image")
            .post(body.toRequestBody(jsonMediaType))
        if (settings.backendApiKey.isNotBlank()) {
            reqBuilder.header("X-Heider-Key", settings.backendApiKey)
        }
        val (code, payload) = executeCancellable(reqBuilder.build())
        if (code !in 200..299) {
            throw ApiException("Error del backend opcional (HTTP $code).", code)
        }
        if (payload.first.startsWith("image/")) {
            return@withContext payload.second
        }
        val root = JSONObject(payload.second.toString(Charsets.UTF_8))
        val b64 = root.optString("image").ifBlank { root.optString("image_base64") }
        if (b64.isBlank()) throw ApiException("El backend no devolvió imagen.")
        Base64.decode(b64.substringAfter("base64,", b64), Base64.DEFAULT)
    }

    suspend fun generateBackendVideo(
        context: Context,
        settings: AppSettings,
        prompt: String,
        aspect: AspectPreset,
        durationSeconds: Int
    ): File = withContext(Dispatchers.IO) {
        if (!settings.hasBackend) {
            throw ApiException("Configura la URL del backend opcional en Ajustes.")
        }
        val body = JSONObject()
            .put("prompt", prompt)
            .put("aspect_ratio", aspect.apiRatio)
            .put("duration", durationSeconds)
            .toString()
        val reqBuilder = Request.Builder()
            .url("${settings.backendBaseUrl}/generate-video")
            .post(body.toRequestBody(jsonMediaType))
        if (settings.backendApiKey.isNotBlank()) {
            reqBuilder.header("X-Heider-Key", settings.backendApiKey)
        }
        val (code, payload) = executeCancellable(reqBuilder.build())
        if (code !in 200..299 || payload.second.isEmpty()) {
            throw ApiException("Error del backend opcional al crear video (HTTP $code).", code)
        }
        val dest = File(context.cacheDir, "backend_${System.currentTimeMillis()}.mp4")
        dest.writeBytes(payload.second)
        dest
    }

    fun extractLastFrameJpeg(videoFile: File): ByteArray? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(videoFile.absolutePath)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val timeUs = ((durationMs - 120L).coerceAtLeast(0L)) * 1000L
            val frame = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: return null
            val out = ByteArrayOutputStream()
            frame.compress(Bitmap.CompressFormat.JPEG, 90, out)
            out.toByteArray()
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun buildFramingHint(prompt: String, aspect: AspectPreset): String {
        val clean = prompt.trim()
        val orientationHint = when {
            aspect.outHeight > aspect.outWidth -> "vertical ${aspect.apiRatio} framing, centered subject with clean headroom"
            aspect.outWidth > aspect.outHeight -> "horizontal ${aspect.apiRatio} wide framing, balanced composition"
            else -> "square 1:1 balanced centered framing"
        }
        return "$clean. $orientationHint."
    }

    private fun buildLocalEnhancedPrompt(
        idea: String,
        targetMode: CreatorMode,
        aspect: AspectPreset,
        audioPreference: AudioPreference,
        styleRules: String
    ): String {
        val audioClause = when {
            targetMode != CreatorMode.VIDEO -> ""
            audioPreference == AudioPreference.AMBIENT_ONLY ->
                " Audio: natural environmental ambient sound only, no background music, no robotic voice."
            audioPreference == AudioPreference.NO_AUDIO ->
                " Silent clip with no audio."
            else ->
                " Audio: clear calm natural voice with subtle real ambience."
        }
        return "$idea. Framing: ${aspect.apiRatio}, eye-level realistic perspective, centered coherent subject. " +
            "$styleRules$audioClause"
    }

    private fun parseCloudflareError(code: Int, rawBody: String): String {
        val apiMsg = try {
            val errors = JSONObject(rawBody).optJSONArray("errors")
            errors?.optJSONObject(0)?.optString("message").orEmpty()
        } catch (_: Exception) {
            ""
        }
        return when (code) {
            401, 403 -> "Token de Cloudflare inválido o sin permiso Workers AI (HTTP $code)."
            404 -> "Revisa el Account ID o el nombre del modelo en Ajustes (HTTP 404)."
            429 -> "Límite temporal alcanzado en Cloudflare. Espera unos segundos (HTTP 429)."
            else -> apiMsg.ifBlank { "Error de Cloudflare (HTTP $code)." }
        }
    }

    private fun parseGoogleError(code: Int, rawBody: String): String {
        val apiMsg = try {
            JSONObject(rawBody).optJSONObject("error")?.optString("message").orEmpty()
        } catch (_: Exception) {
            ""
        }
        return when (code) {
            400 -> apiMsg.ifBlank { "Solicitud rechazada por Google AI Studio. Revisa el ID del modelo." }
            401, 403 -> "API Key de Google inválida, sin permisos o sin facturación activa (HTTP $code)."
            404 -> "ID de modelo no encontrado en Google AI Studio (HTTP 404). Actualízalo en Ajustes."
            429 -> "Cuota o límite alcanzado en Google AI Studio (HTTP 429)."
            else -> apiMsg.ifBlank { "Error de Google AI Studio (HTTP $code)." }
        }
    }
}
