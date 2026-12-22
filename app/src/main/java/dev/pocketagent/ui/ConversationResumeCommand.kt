package dev.pocketagent.ui

import java.util.Locale

private val referencePrefix = Regex("""^/(resume|handoff|fork)(?=[\s\p{Zs}]|$)""", RegexOption.IGNORE_CASE)
private val deepIdLabel = Regex("""^(?:深度|历史(?:对话|会话)|对话|会话)[\s\p{Zs}]*ID[\s\p{Zs}]*[:：]""", RegexOption.IGNORE_CASE)
private val deepIdPattern = Regex("""[0-9a-fA-F]{8}-(?:[0-9a-fA-F]{4}-){3}[0-9a-fA-F]{12}""")

internal sealed interface ConversationResumeCommand {
    sealed interface Reference : ConversationResumeCommand { val deepId: String }
    data class Resume(override val deepId: String) : Reference
    data class Handoff(override val deepId: String) : Reference
    data object Invalid : ConversationResumeCommand
}

/** Bare IDs and /resume open the source; /handoff and legacy /fork create a clean session. */
internal fun parseConversationResumeCommand(text: String): ConversationResumeCommand? {
    var input = text.trim()
    val explicit = referencePrefix.find(input)
    if (explicit != null) input = input.substring(explicit.value.length).trimStart()
    val label = deepIdLabel.find(input)
    if (label != null) input = input.substring(label.value.length).trimStart()
    val id = input.removeSurrounding("`")
    return when {
        deepIdPattern.matches(id) -> {
            val normalized = id.lowercase(Locale.ROOT)
            if (explicit == null || explicit.groupValues[1].equals("resume", ignoreCase = true)) {
                ConversationResumeCommand.Resume(normalized)
            } else ConversationResumeCommand.Handoff(normalized)
        }
        explicit != null || (label != null && input.isEmpty()) -> ConversationResumeCommand.Invalid
        else -> null
    }
}
