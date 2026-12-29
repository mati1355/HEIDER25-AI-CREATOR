package com.heider.aicreator

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class PreferencesStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadSettings(): AppSettings {
        return AppSettings(
            cloudflareAccountId = sanitizeAccountId(prefs.getString(KEY_CF_ACCOUNT_ID, "").orEmpty()),
            cloudflareApiToken = sanitizeCloudflareToken(prefs.getString(KEY_CF_API_TOKEN, "").orEmpty()),
            cloudflareImageModel = sanitizeModelId(
                prefs.getString(KEY_CF_IMAGE_MODEL, DEFAULT_CLOUDFLARE_IMAGE_MODEL).orEmpty()
            ).ifBlank { DEFAULT_CLOUDFLARE_IMAGE_MODEL },
            cloudflareAgentModel = sanitizeModelId(
                prefs.getString(KEY_CF_AGENT_MODEL, DEFAULT_CLOUDFLARE_AGENT_MODEL).orEmpty()
            ).ifBlank { DEFAULT_CLOUDFLARE_AGENT_MODEL },
            googleApiKey = sanitizeGenericKey(prefs.getString(KEY_GOOGLE_API_KEY, "").orEmpty()),
            googleImageModel = sanitizeModelId(prefs.getString(KEY_GOOGLE_IMAGE_MODEL, "").orEmpty()),
            googleVideoModel = sanitizeModelId(prefs.getString(KEY_GOOGLE_VIDEO_MODEL, "").orEmpty()),
            backendBaseUrl = sanitizeUrl(prefs.getString(KEY_BACKEND_URL, "").orEmpty()),
            backendApiKey = sanitizeGenericKey(prefs.getString(KEY_BACKEND_KEY, "").orEmpty()),
            styleRules = prefs.getString(KEY_STYLE_RULES, DEFAULT_HEIDER_STYLE_RULES)
                ?.trim()
                ?.ifBlank { DEFAULT_HEIDER_STYLE_RULES }
                ?: DEFAULT_HEIDER_STYLE_RULES,
            agentAutoRun = prefs.getBoolean(KEY_AGENT_AUTO_RUN, false)
        )
    }

    fun saveSettings(raw: AppSettings): AppSettings {
        val clean = raw.copy(
            cloudflareAccountId = sanitizeAccountId(raw.cloudflareAccountId),
            cloudflareApiToken = sanitizeCloudflareToken(raw.cloudflareApiToken),
            cloudflareImageModel = sanitizeModelId(raw.cloudflareImageModel)
                .ifBlank { DEFAULT_CLOUDFLARE_IMAGE_MODEL },
            cloudflareAgentModel = sanitizeModelId(raw.cloudflareAgentModel)
                .ifBlank { DEFAULT_CLOUDFLARE_AGENT_MODEL },
            googleApiKey = sanitizeGenericKey(raw.googleApiKey),
            googleImageModel = sanitizeModelId(raw.googleImageModel),
            googleVideoModel = sanitizeModelId(raw.googleVideoModel),
            backendBaseUrl = sanitizeUrl(raw.backendBaseUrl),
            backendApiKey = sanitizeGenericKey(raw.backendApiKey),
            styleRules = raw.styleRules.trim().ifBlank { DEFAULT_HEIDER_STYLE_RULES }
        )
        prefs.edit()
            .putString(KEY_CF_ACCOUNT_ID, clean.cloudflareAccountId)
            .putString(KEY_CF_API_TOKEN, clean.cloudflareApiToken)
            .putString(KEY_CF_IMAGE_MODEL, clean.cloudflareImageModel)
            .putString(KEY_CF_AGENT_MODEL, clean.cloudflareAgentModel)
            .putString(KEY_GOOGLE_API_KEY, clean.googleApiKey)
            .putString(KEY_GOOGLE_IMAGE_MODEL, clean.googleImageModel)
            .putString(KEY_GOOGLE_VIDEO_MODEL, clean.googleVideoModel)
            .putString(KEY_BACKEND_URL, clean.backendBaseUrl)
            .putString(KEY_BACKEND_KEY, clean.backendApiKey)
            .putString(KEY_STYLE_RULES, clean.styleRules)
            .putBoolean(KEY_AGENT_AUTO_RUN, clean.agentAutoRun)
            .apply()
        return clean
    }

    fun loadHistory(): List<HistoryItem> {
        val raw = prefs.getString(KEY_HISTORY_JSON, "[]").orEmpty()
        return try {
            val arr = JSONArray(raw)
            val list = mutableListOf<HistoryItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val mode = runCatching { CreatorMode.valueOf(obj.optString("mode")) }
                    .getOrDefault(CreatorMode.IMAGE)
                val aspect = runCatching { AspectPreset.valueOf(obj.optString("aspect")) }
                    .getOrDefault(AspectPreset.REELS_9_16)
                list.add(
                    HistoryItem(
                        id = obj.optString("id"),
                        timestampMs = obj.optLong("ts"),
                        mode = mode,
                        prompt = obj.optString("prompt"),
                        aspect = aspect,
                        engineLabel = obj.optString("engine"),
                        imagePath = obj.optString("imagePath").takeIf { it.isNotBlank() },
                        videoPath = obj.optString("videoPath").takeIf { it.isNotBlank() }
                    )
                )
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveHistory(items: List<HistoryItem>) {
        val arr = JSONArray()
        items.take(MAX_HISTORY_ITEMS).forEach { item ->
            val obj = JSONObject()
                .put("id", item.id)
                .put("ts", item.timestampMs)
                .put("mode", item.mode.name)
                .put("prompt", item.prompt)
                .put("aspect", item.aspect.name)
                .put("engine", item.engineLabel)
                .put("imagePath", item.imagePath.orEmpty())
                .put("videoPath", item.videoPath.orEmpty())
            arr.put(obj)
        }
        prefs.edit().putString(KEY_HISTORY_JSON, arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "heider_ai_creator_prefs"
        private const val KEY_CF_ACCOUNT_ID = "cf_account_id"
        private const val KEY_CF_API_TOKEN = "cf_api_token"
        private const val KEY_CF_IMAGE_MODEL = "cf_image_model"
        private const val KEY_CF_AGENT_MODEL = "cf_agent_model"
        private const val KEY_GOOGLE_API_KEY = "google_api_key"
        private const val KEY_GOOGLE_IMAGE_MODEL = "google_image_model"
        private const val KEY_GOOGLE_VIDEO_MODEL = "google_video_model"
        private const val KEY_BACKEND_URL = "backend_url"
        private const val KEY_BACKEND_KEY = "backend_key"
        private const val KEY_STYLE_RULES = "style_rules"
        private const val KEY_AGENT_AUTO_RUN = "agent_auto_run"
        private const val KEY_HISTORY_JSON = "history_json"
        private const val MAX_HISTORY_ITEMS = 25

        fun sanitizeAccountId(raw: String): String {
            var text = raw.replace("\u200B", "").replace("\uFEFF", "").trim()
            if (text.isEmpty()) return ""
            val urlRegex = Regex("""/accounts/([a-fA-F0-9]{32})""")
            val urlMatch = urlRegex.find(text)
            if (urlMatch != null) return urlMatch.groupValues[1].lowercase()
            return text.filter { it.code in 33..126 && it != '"' && it != '\'' && it != '\\' }
        }

        fun sanitizeCloudflareToken(raw: String): String {
            var text = raw.replace("\u200B", "").replace("\uFEFF", "").trim()
            if (text.isEmpty()) return ""

            // Extrae el token si el usuario pegó por accidente un bloque curl con Bearer
            val bearerRegex = Regex("""(?i)bearer\s+([A-Za-z0-9._\-]+)""")
            val bearerMatch = bearerRegex.find(text)
            if (bearerMatch != null) {
                text = bearerMatch.groupValues[1]
            } else {
                val firstLine = text.lines()
                    .map { it.trim().trim('"', '\'', '\\', ' ') }
                    .firstOrNull {
                        it.isNotEmpty() &&
                            !it.lowercase().startsWith("curl") &&
                            !it.lowercase().startsWith("-h")
                    }
                if (firstLine != null) text = firstLine
            }

            // Elimina saltos de línea (0x0a/0x0d), espacios y comillas
            text = text.filter { it.code in 33..126 && it != '"' && it != '\'' && it != '\\' }

            // Corrige el autocorrector de Android que cambia "cfut_" por "Cfut_"
            if (text.startsWith("Cfut_")) {
                text = "cfut_" + text.removePrefix("Cfut_")
            }
            return text
        }

        fun sanitizeGenericKey(raw: String): String {
            return raw.replace("\u200B", "")
                .replace("\uFEFF", "")
                .filter { it.code in 33..126 && it != '"' && it != '\'' && it != '\\' }
                .trim()
        }

        fun sanitizeModelId(raw: String): String {
            return raw.replace("\u200B", "")
                .replace("\uFEFF", "")
                .filter { it.code in 33..126 }
                .removePrefix("models/")
                .trim()
        }

        fun sanitizeUrl(raw: String): String {
            return raw.replace("\u200B", "")
                .replace("\uFEFF", "")
                .trim()
                .filter { it.code in 33..126 }
                .trimEnd('/')
        }
    }
}
