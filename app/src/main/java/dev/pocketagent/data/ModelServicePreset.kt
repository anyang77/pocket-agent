package dev.pocketagent.data

/** Base URLs for the OpenAI-compatible Chat Completions and Models APIs. */
internal enum class ModelServicePreset(val label: String, val baseUrl: String, val model: String) {
    OPENAI("OpenAI", "https://api.openai.com/v1", "gpt-4.1-mini"),
    DEEPSEEK("DeepSeek", "https://api.deepseek.com/v1", "deepseek-chat"),
    QWEN("阿里云百炼 / 通义千问", "https://dashscope.aliyuncs.com/compatible-mode/v1", "qwen-plus"),
    SILICONFLOW("硅基流动", "https://api.siliconflow.cn/v1", "Qwen/Qwen3-32B"),
    OPENROUTER("OpenRouter", "https://openrouter.ai/api/v1", "openai/gpt-4.1-mini"),
    CUSTOM("自定义（OpenAI 兼容）", "", "");

    fun connectFrom(current: ModelServiceConnection): ModelServiceConnection = ModelServiceConnection(
        baseUrl = baseUrl,
        model = model,
        apiKey = current.apiKey.takeIf {
            this != CUSTOM && current.baseUrl.trim().trimEnd('/') == baseUrl
        }.orEmpty(),
    )

    companion object {
        fun forAddress(address: String): ModelServicePreset? {
            val normalized = address.trim().trimEnd('/')
            if (normalized.isBlank()) return null
            return entries.firstOrNull { it.baseUrl == normalized } ?: CUSTOM
        }
    }
}

internal data class ModelServiceConnection(val baseUrl: String, val model: String, val apiKey: String) {
    val isComplete: Boolean
        get() = baseUrl.isNotBlank() && model.isNotBlank() && apiKey.isNotBlank()
}
