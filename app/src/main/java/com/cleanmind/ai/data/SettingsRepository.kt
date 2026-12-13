package com.cleanmind.ai.data

import android.content.Context
import com.cleanmind.ai.model.AiConfig
import com.cleanmind.ai.model.AiProviderType

class SettingsRepository(context: Context) {
    private val prefs = context.getSharedPreferences("cleanmind_ai_settings", Context.MODE_PRIVATE)

    fun loadConfig(): AiConfig {
        val providerName = prefs.getString(KEY_PROVIDER, AiProviderType.OPENAI_COMPAT.name)
            ?: AiProviderType.OPENAI_COMPAT.name
        val provider = runCatching { AiProviderType.valueOf(providerName) }
            .getOrDefault(AiProviderType.OPENAI_COMPAT)

        return AiConfig(
            providerType = provider,
            baseUrl = prefs.getString(KEY_BASE_URL, "https://generativelanguage.googleapis.com/v1beta/openai")
                ?: "https://generativelanguage.googleapis.com/v1beta/openai",
            apiKey = prefs.getString(KEY_API_KEY, "") ?: "",
            modelName = prefs.getString(KEY_MODEL_NAME, "gemini-2.5-flash") ?: "gemini-2.5-flash",
            visionModelName = prefs.getString(KEY_VISION_MODEL, "gemini-2.5-flash") ?: "gemini-2.5-flash",
            maxToolSteps = prefs.getInt(KEY_MAX_STEPS, 8).coerceIn(3, 15)
        )
    }

    fun saveConfig(config: AiConfig) {
        prefs.edit()
            .putString(KEY_PROVIDER, config.providerType.name)
            .putString(KEY_BASE_URL, config.baseUrl.trim())
            .putString(KEY_API_KEY, config.apiKey.trim())
            .putString(KEY_MODEL_NAME, config.modelName.trim())
            .putString(KEY_VISION_MODEL, config.visionModelName.trim())
            .putInt(KEY_MAX_STEPS, config.maxToolSteps.coerceIn(3, 15))
            .apply()
    }

    companion object {
        private const val KEY_PROVIDER = "ai_provider"
        private const val KEY_BASE_URL = "ai_base_url"
        private const val KEY_API_KEY = "ai_api_key"
        private const val KEY_MODEL_NAME = "ai_model_name"
        private const val KEY_VISION_MODEL = "ai_vision_model"
        private const val KEY_MAX_STEPS = "ai_max_steps"
    }
}
