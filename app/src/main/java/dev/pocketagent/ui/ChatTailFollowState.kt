package dev.pocketagent.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

internal const val CHAT_BOTTOM_ANCHOR = "chat-bottom-anchor"

internal fun List<ChatEntry>.latestUserEntryId(): Long? = lastOrNull { it.role == ChatRole.USER }?.id

internal data class ChatTailLayout(
    val canAdjust: Boolean,
    val atBottom: Boolean,
    val following: Boolean,
    val lastMeasuredIndex: Int,
) {
    val scrollTarget: Int?
        get() = lastMeasuredIndex.takeIf { canAdjust && following && !atBottom && it >= 0 }
}

/** A change in layout is not a scroll gesture, even while a reply grows during a fling. */
internal class ChatTailFollowState(initialUserEntryId: Long?) {
    private var lastUserEntryId = initialUserEntryId
    var enabled by mutableStateOf(true)
        private set

    fun onMessagesChanged(latestUserEntryId: Long?) {
        // A send can publish the user message and the pending reply in the same update.
        if (latestUserEntryId != null && latestUserEntryId != lastUserEntryId) resume()
        lastUserEntryId = latestUserEntryId
    }

    fun onDragTowardHistory() { enabled = false }

    fun resume() { enabled = true }
}
