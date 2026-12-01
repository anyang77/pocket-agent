package dev.pocketagent.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject
import java.io.File
import java.time.Instant

data class AuditEntry(
    val id: Long,
    val timestamp: Long,
    val category: String,
    val action: String,
    val detail: String,
    val result: String? = null,
)

class AuditLog(context: Context, scope: CoroutineScope) {
    private val file = File(context.applicationContext.filesDir, "audit/audit.jsonl")
    private val pending = Channel<AuditEntry>(Channel.UNLIMITED)
    private val _entries = MutableStateFlow<List<AuditEntry>>(emptyList())
    val entries: StateFlow<List<AuditEntry>> = _entries.asStateFlow()

    init {
        scope.launch(Dispatchers.IO) {
            _entries.value = load()
            var nextId = (_entries.value.maxOfOrNull { it.id } ?: 0) + 1
            for (item in pending) {
                val entry = item.copy(id = nextId++)
                try {
                    persist(entry)
                    _entries.update { (it + entry).takeLast(MAX_ENTRIES) }
                } catch (error: java.io.IOException) {
                    Log.e("AuditLog", "Audit write failed", error)
                }
            }
        }.invokeOnCompletion { pending.cancel() }
    }

    fun append(
        category: String,
        action: String,
        detail: String,
        result: String? = null,
    ) {
        pending.trySend(
            AuditEntry(0, Instant.now().toEpochMilli(), category, action,
                detail.take(MAX_DETAIL_CHARS), result?.take(MAX_RESULT_CHARS)),
        )
    }

    private fun persist(entry: AuditEntry) {
        file.parentFile?.mkdirs()
        file.appendText(
            JSONObject().apply {
                put("id", entry.id)
                put("timestamp", entry.timestamp)
                put("category", entry.category)
                put("action", entry.action)
                put("detail", entry.detail)
                entry.result?.let { put("result", it) }
            }.toString() + "\n",
        )
    }

    private fun load(): List<AuditEntry> {
        if (!file.isFile) return emptyList()
        return runCatching {
            file.useLines { lines ->
                val tail = ArrayDeque<String>(MAX_ENTRIES)
                lines.forEach {
                    if (tail.size == MAX_ENTRIES) tail.removeFirst()
                    tail.addLast(it)
                }
                tail
            }
                .mapNotNull { line ->
                    runCatching {
                        val json = JSONObject(line)
                        AuditEntry(
                            id = json.getLong("id"),
                            timestamp = json.getLong("timestamp"),
                            category = json.getString("category"),
                            action = json.getString("action"),
                            detail = json.optString("detail"),
                            result = json.optString("result").takeIf { it.isNotBlank() },
                        )
                    }.getOrNull()
                }
        }.getOrDefault(emptyList())
    }

    companion object {
        private const val MAX_ENTRIES = 2_000
        private const val MAX_DETAIL_CHARS = 8_000
        private const val MAX_RESULT_CHARS = 1_000
    }
}
