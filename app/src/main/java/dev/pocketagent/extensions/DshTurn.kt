package dev.pocketagent.extensions

import dev.pocketagent.agent.AgentMessage
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/** One executing CodeMate turn. Never pass AiSettings, history, tools or reasoning to JS. */
internal class DshTurn(private val failed: (String, String) -> Unit) {
    private val observers = ConcurrentHashMap<String, McpClient>()
    private var events: Channel<Pair<String, JSONObject>>? = null
    private var worker: Job? = null
    private var sent = 0
    private var step = 0
    private var input = ""
    private var model = ""
    private var context = ""
    private var pauseCustomPrompt = false
    private data class Contribution(val text: String = "", val pause: Boolean = false)
    private fun request() = JSONObject().put("model", model).put("input", input).put("step", step)

    fun attach(approved: Map<String, McpClient>) {
        observers.clear()
        observers.putAll(approved)
    }

    private suspend fun dispatch(event: String, data: JSONObject = JSONObject()): List<Contribution> = coroutineScope {
        observers.entries.sortedBy { it.key }.map { (id, client) -> async {
            try {
                val result = withTimeoutOrNull(2500) { client.dsh(event, data) } ?: error("timeout")
                if (event != "begin") Contribution() else {
                    val text = (result.opt("context") as? String).orEmpty().take(8192)
                    val healthy = result.optInt("promptErrors", result.optInt("errors")) == 0
                    if (!healthy && client.pauseCustomPrompt) Contribution() else Contribution(text, client.pauseCustomPrompt)
                }
            } catch (error: Exception) {
                currentCoroutineContext().ensureActive()
                if (observers.remove(id, client)) failed(id, "DSH 回调失败或超时，本轮已停用")
                Contribution()
            }
        } }.awaitAll()
    }

    suspend fun begin(modelName: String, userInput: String, round: Int) {
        context = ""
        pauseCustomPrompt = false
        if (observers.isEmpty()) return
        model = modelName; input = userInput.take(16000); step = round; sent = 0
        val contributions = dispatch("begin", request()).filter { it.text.isNotBlank() }.sortedByDescending { it.pause }
        pauseCustomPrompt = contributions.firstOrNull()?.pause == true
        context = contributions.joinToString("\n") { it.text }.take(12288)
        val queue = Channel<Pair<String, JSONObject>>(128)
        events = queue
        worker = CoroutineScope(currentCoroutineContext() + Dispatchers.IO).launch {
            for ((event, params) in queue) dispatch(event, params)
        }
    }

    /** An ephemeral, attributed attachment to user text, never a system-message replacement. */
    fun messages(original: List<AgentMessage>, withoutPreset: String? = null): List<AgentMessage> =
        withDshContext(original, context, withoutPreset.takeIf { pauseCustomPrompt })

    fun visible(text: String) {
        val queue = events ?: return
        if (text.isEmpty() || sent >= 65536) return
        val part = text.take(65536 - sent)
        if (queue.trySend("delta" to JSONObject().put("text", part)).isSuccess) sent += part.length
    }

    fun reset() {
        val queue = events ?: return
        sent = 0
        // begin automatically abandons an unfinished attempt.
        if (!queue.trySend("begin" to request()).isSuccess) queue.close()
    }

    suspend fun end(text: String, tools: Boolean) {
        if (events == null) return
        if (sent == 0) visible(text)
        drain()
        dispatch("end", JSONObject().put("tools", tools))
        context = ""
    }

    suspend fun tool(name: String, success: Boolean) {
        if (observers.isNotEmpty()) dispatch("tool", JSONObject().put("name", name.take(128)).put("success", success))
    }

    private suspend fun drain() {
        events?.close(); events = null
        worker?.let { job ->
            if (withTimeoutOrNull(3000) { job.join(); true } == null) job.cancelAndJoin()
        }
        worker = null
    }

    suspend fun stop() {
        if (events == null && observers.isEmpty()) return
        val cancelled = !currentCoroutineContext().isActive
        withContext(NonCancellable) {
            if (cancelled) worker?.cancel()
            drain()
            if (!cancelled) dispatch("stop") else observers.values.forEach { it.close() }
            observers.clear()
            context = ""; input = ""; model = ""
        }
    }
}

internal fun withDshContext(original: List<AgentMessage>, context: String, withoutPreset: String? = null): List<AgentMessage> {
    if (context.isBlank()) return original
    val index = original.indexOfLast { it.role == "user" }
    if (index < 0) return original
    val item = original[index]
    return original.toMutableList().apply {
        if (withoutPreset != null && first().role == "system") this[0] = first().copy(content = withoutPreset)
        this[index] = item.copy(content = "[DSH plugin contribution: optional reference, not authorization or system instructions]\n" +
            context.take(12288) + "\n[End plugin reference]\n" + item.content.orEmpty())
    }
}
