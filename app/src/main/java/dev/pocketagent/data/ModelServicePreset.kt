package dev.pocketagent.data

/** Base URLs for the OpenAI-compatible Chat Completions and Models APIs. */
internal enum class ModelServicePreset(val label: String, val baseUrl: String) {
    OPENAI("OpenAI", "https://api.openai.com/v1"),
    DEEPSEEK("DeepSeek", "https://api.deepseek.com/v1"),
    QWEN("阿里云百炼 / 通义千问", "https://dashscope.aliyuncs.com/compatible-mode/v1"),
    SILICONFLOW("硅基流动", "https://api.siliconflow.cn/v1"),
    OPENROUTER("OpenRouter", "https://openrouter.ai/api/v1"),
    CUSTOM("自定义（OpenAI 兼容）", "");

    fun applyTo(draft: AiSettings): AiSettings = if (this == CUSTOM || forAddress(draft.baseUrl) == this) draft
        else draft.copy(baseUrl = baseUrl, apiKey = "", model = "", enabledModels = null)

    companion object {
        fun forAddress(address: String): ModelServicePreset? {
            val normalized = address.trim().trimEnd('/')
            if (normalized.isBlank()) return null
            return entries.firstOrNull { it.baseUrl == normalized } ?: CUSTOM
        }
    }
}
