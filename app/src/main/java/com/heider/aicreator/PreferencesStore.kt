package com.heider.aicreator

import android.content.Context

class PreferencesStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var cfAccountId: String
        get() = prefs.getString(KEY_CF_ACCOUNT_ID, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_CF_ACCOUNT_ID, value.trim()).apply()

    var cfApiToken: String
        get() = prefs.getString(KEY_CF_API_TOKEN, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_CF_API_TOKEN, value.trim()).apply()

    var cfModel: String
        get() = prefs.getString(KEY_CF_MODEL, DEFAULT_CF_MODEL)
            ?.takeIf { it.isNotBlank() } ?: DEFAULT_CF_MODEL
        set(value) = prefs.edit()
            .putString(KEY_CF_MODEL, value.trim().ifBlank { DEFAULT_CF_MODEL })
            .apply()

    var serverUrl: String
        get() = prefs.getString(KEY_SERVER_URL, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_SERVER_URL, value.trim().trimEnd('/')).apply()

    var apiKey: String
        get() = prefs.getString(KEY_API_KEY, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_API_KEY, value.trim()).apply()

    fun hasCloudflareConfig(): Boolean =
        cfAccountId.isNotBlank() && cfApiToken.isNotBlank()

    fun saveAll(
        cfAccountId: String,
        cfApiToken: String,
        cfModel: String,
        serverUrl: String,
        apiKey: String
    ) {
        prefs.edit()
            .putString(KEY_CF_ACCOUNT_ID, cfAccountId.trim())
            .putString(KEY_CF_API_TOKEN, cfApiToken.trim())
            .putString(KEY_CF_MODEL, cfModel.trim().ifBlank { DEFAULT_CF_MODEL })
            .putString(KEY_SERVER_URL, serverUrl.trim().trimEnd('/'))
            .putString(KEY_API_KEY, apiKey.trim())
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "heider_ai_prefs"
        private const val KEY_CF_ACCOUNT_ID = "cf_account_id"
        private const val KEY_CF_API_TOKEN = "cf_api_token"
        private const val KEY_CF_MODEL = "cf_model"
        private const val KEY_SERVER_URL = "server_url"
        private const val KEY_API_KEY = "api_key"
        const val DEFAULT_CF_MODEL = "@cf/black-forest-labs/flux-1-schnell"
    }
}
