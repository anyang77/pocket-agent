package dev.pocketagent.data

internal fun normalizeEnabledModels(models: List<String>): List<String> =
    models.map(String::trim).filter(String::isNotEmpty).distinct()

internal fun ModelProfile.toSettings(workspacePath: String): AiSettings = AiSettings(
    baseUrl = baseUrl,
    model = preferredModel(model, enabledModels),
    apiKey = apiKey,
    contextWindow = contextWindow,
    workspacePath = workspacePath,
    reasoningEffort = reasoningEffort,
    customReasoningEfforts = customReasoningEfforts,
    enabledModels = enabledModels,
)

internal fun preferredModel(preferred: String, enabled: List<String>?): String =
    if (enabled == null || preferred in enabled) preferred else enabled.firstOrNull().orEmpty()

internal fun AiSettings.allowsModel(id: String): Boolean = id.isNotBlank() && (enabledModels?.contains(id) ?: true)

internal fun AiSettings.chatModelChoices(catalog: List<String>): List<String> =
    enabledModels ?: normalizeEnabledModels(listOf(model) + catalog)

internal fun ModelProfile.withSettings(settings: AiSettings, name: String?): ModelProfile = copy(
    name = name?.trim()?.also { require(it.isNotEmpty()) { "请输入配置名称" } } ?: this.name,
    baseUrl = settings.baseUrl.trim(),
    model = preferredModel(settings.model.trim(), settings.enabledModels?.let(::normalizeEnabledModels)),
    apiKey = settings.apiKey.trim(),
    contextWindow = settings.contextWindow.coerceIn(SettingsRepository.MIN_CONTEXT_WINDOW, SettingsRepository.MAX_CONTEXT_WINDOW),
    reasoningEffort = settings.reasoningEffort.trim().ifBlank { "auto" },
    customReasoningEfforts = settings.customReasoningEfforts?.let(dev.pocketagent.agent.ReasoningEffortSupport::normalize),
    enabledModels = settings.enabledModels?.let(::normalizeEnabledModels),
)
