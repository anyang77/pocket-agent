package dev.pocketagent.ui

import java.util.Locale

private val resumePrefix = Regex("""^/resume(?=[\s\p{Zs}]|$)""", RegexOption.IGNORE_CASE)
private val deepIdLabel = Regex("""^(?:深度|历史(?:对话|会话)|对话|会话)[\s\p{Zs}]*ID[\s\p{Zs}]*[:：]""", RegexOption.IGNORE_CASE)
private val deepIdPattern = Regex("""[0-9a-fA-F]{8}-(?:[0-9a-fA-F]{4}-){3}[0-9a-fA-F]{12}""")

internal sealed interface ConversationResumeCommand {
    data class Resume(val deepId: String) : ConversationResumeCommand
    data object Invalid : ConversationResumeCommand
}

/** Only standalone references are resume requests; a UUID in a normal message is not a command. */
internal fun parseConversationResumeCommand(text: String): ConversationResumeCommand? {
    var input = text.trim()
    val explicit = resumePrefix.find(input)
    if (explicit != null) input = input.substring(explicit.value.length).trimStart()
    val label = deepIdLabel.find(input)
    if (label != null) input = input.substring(label.value.length).trimStart()
    val id = input.removeSurrounding("`")
    return when {
        deepIdPattern.matches(id) -> ConversationResumeCommand.Resume(id.lowercase(Locale.ROOT))
        explicit != null || (label != null && input.isEmpty()) -> ConversationResumeCommand.Invalid
        else -> null
    }
}
