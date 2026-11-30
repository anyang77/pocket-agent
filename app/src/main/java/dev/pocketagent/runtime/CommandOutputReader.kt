package dev.pocketagent.runtime

import java.io.IOException
import java.io.Reader

/** Read available chunks rather than waiting for a newline or process exit. */
internal fun readCommandOutput(reader: Reader, maxChars: Int, onOutput: (String) -> Unit): String {
    val captured = StringBuilder()
    val buffer = CharArray(2048)
    try {
        while (true) {
            val count = reader.read(buffer)
            if (count < 0) break
            if (count == 0) continue
            val chunk = String(buffer, 0, count)
            if (captured.length < maxChars) captured.append(chunk.take(maxChars - captured.length))
            onOutput(chunk)
        }
    } catch (_: IOException) {
        // Cancelling or destroying a process closes its pipe from another thread.
        // Exit and timeout state are reported by the process owner, so finish cleanly.
    } finally {
        runCatching { reader.close() }
    }
    return captured.toString()
}
