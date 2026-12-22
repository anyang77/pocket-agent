package dev.pocketagent.data

import dev.pocketagent.agent.InlineImages
import dev.pocketagent.ui.NEW_CONVERSATION_GREETING
import org.json.JSONArray
import org.json.JSONObject

internal const val HANDOFF_TOOL = "read_inherited_conversation"
internal const val HANDOFF_PAGE_SIZE = 4
internal const val HANDOFF_READ_LIMIT = 3
private const val EXCERPT_LIMIT = 480

// Deliberately distinct from a naked ID, which is a navigation command in the composer.
internal fun conversationHandoffMessage(sourceDeepId: String): String = "继承对话 ID：$sourceDeepId"

internal fun StoredConversation.handoffAsNewConversation(
    id: Long,
    createdAt: Long,
    welcomeMessageId: Long,
): StoredConversation = StoredConversation(
    id = id,
    title = "接续 · ${title.removePrefix("分支 · ").removePrefix("接续 · ")}".take(50),
    createdAt = createdAt,
    updatedAt = createdAt,
    messages = listOf(StoredMessage(welcomeMessageId, "ASSISTANT", NEW_CONVERSATION_GREETING, createdAt)),
    deepId = newConversationDeepId(),
    modelSelection = modelSelection,
    inheritedFromDeepId = deepId,
    workspacePath = workspacePath,
)

/** Restrict the lookup before resolving the ID. Never follow references recursively. */
internal fun readInheritedConversation(
    linkedId: String?,
    requestedId: String,
    before: Int?,
    findSource: (String) -> StoredConversation?,
): JSONObject? {
    if (linkedId == null || !linkedId.equals(requestedId, ignoreCase = true)) return null
    val source = findSource(linkedId) ?: return null
    // Some models send 0 for the optional cursor on the first call. No page ever emits 0.
    val end = before?.takeUnless { it == 0 } ?: source.messages.size
    require(end in 0..source.messages.size) { "请使用上一页返回的 next_before" }
    val page = ArrayDeque<JSONObject>()
    var index = end
    while (index > 0 && page.size < HANDOFF_PAGE_SIZE) {
        val message = source.messages[--index]
        if (message.role != "USER" && message.role != "ASSISTANT") continue
        if (message.content == NEW_CONVERSATION_GREETING ||
            source.inheritedFromDeepId?.let(::conversationHandoffMessage) == message.content) continue
        val text = InlineImages.strip(message.content).lineSequence()
            .filterNot { it.trimStart().let { line -> line.startsWith("⚙ ") || line.startsWith("↳ ") } }
            .joinToString("\n").trim()
        if (text.isBlank()) continue
        val shortened = text.length > EXCERPT_LIMIT
        val excerpt = if (shortened) {
            val head = if (text[239].isHighSurrogate()) 239 else 240
            val tail = text.length - 237
            text.substring(0, head) + "\n…\n" + text.substring(if (text[tail].isLowSurrogate()) tail + 1 else tail)
        } else text
        page.addFirst(JSONObject().put("role", message.role).put("text", excerpt).put("truncated", shortened))
    }
    return JSONObject()
        .put("source_id", source.deepId)
        .put("messages", JSONArray(page.toList()))
        .put("next_before", if (index > 0) index else JSONObject.NULL)
}

/** Copied turns in older branches predate their new session's creation time. */
internal fun conversationRecency(createdAt: Long, lastUserMessageAt: Long?): Long =
    maxOf(createdAt, lastUserMessageAt ?: createdAt)
