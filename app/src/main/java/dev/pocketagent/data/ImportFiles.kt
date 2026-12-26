package dev.pocketagent.data

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException

internal fun InputStream.copyBoundedTo(output: OutputStream, limit: Long): Long {
    var total = 0L
    val buffer = ByteArray(8192)
    while (true) {
        val count = read(buffer)
        if (count < 0) return total
        total += count
        require(total <= limit) { "文件内容过大" }
        output.write(buffer, 0, count)
    }
}

internal fun InputStream.readUtf8Document(maxBytes: Int): String {
    val bytes = ByteArrayOutputStream()
    copyBoundedTo(bytes, maxBytes.toLong())
    val text = try {
        Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes.toByteArray())).toString().removePrefix("\uFEFF")
    } catch (_: CharacterCodingException) {
        throw IllegalArgumentException("请选择 UTF-8 编码的文本文件")
    }
    require('\u0000' !in text) { "文件不是文本" }
    return text
}

internal data class ImportedPrompt(val suggestedName: String, val content: String)

internal fun readPromptFile(displayName: String, input: InputStream): ImportedPrompt {
    val extension = displayName.substringAfterLast('.', "")
    require(extension.equals("txt", true) || extension.equals("md", true)) { "请选择 .txt 或 .md 提示词文件" }
    val text = input.readUtf8Document(PromptPresets.MAX_CONTENT_LENGTH * 4 + 3)
    require(text.isNotBlank()) { "提示词文件是空的" }
    require(text.length <= PromptPresets.MAX_CONTENT_LENGTH) { "提示词不能超过 ${PromptPresets.MAX_CONTENT_LENGTH} 字符" }
    val name = displayName.substringBeforeLast('.').trim().take(PromptPresets.MAX_NAME_LENGTH).trimEnd()
    return ImportedPrompt(name.ifBlank { "导入的提示词" }, text)
}
