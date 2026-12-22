package dev.pocketagent.data

import java.util.UUID

/** Stable local ID: legacy sessions migrate deterministically; new sessions use random UUIDs. */
fun legacyConversationDeepId(id: Long, createdAt: Long): String =
    UUID.nameUUIDFromBytes("codemate-session:$id:$createdAt".toByteArray(Charsets.UTF_8)).toString()

fun newConversationDeepId(): String = UUID.randomUUID().toString()

/** No credentials in conversation history; resolve the provider from encrypted settings. */
data class ConversationModelSelection(
    val profileId: String,
    val model: String,
    val reasoningEffort: String = "auto",
) {
    fun resolve(profiles: List<ModelProfile>, workspacePath: String): AiSettings? {
        val profile = profiles.firstOrNull { it.id == profileId } ?: return null
        val settings = profile.toSettings(workspacePath)
        if (!settings.allowsModel(model)) return settings
        return settings.copy(model = model, reasoningEffort = reasoningEffort)
    }
}