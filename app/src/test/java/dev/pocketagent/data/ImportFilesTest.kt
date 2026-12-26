package dev.pocketagent.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ImportFilesTest {
    @Test fun importsUtf8MarkdownWithBomAndKeepsFormatting() {
        val content = "# 角色\n\n  写清楚修改内容。\n"
        val imported = readPromptFile("代码助手.MD", ("\uFEFF" + content).byteInputStream())
        assertEquals("代码助手", imported.suggestedName)
        assertEquals(content, imported.content)
    }

    @Test fun acceptsMaximumAndRejectsLongerWithoutTruncation() {
        val content = "中".repeat(PromptPresets.MAX_CONTENT_LENGTH)
        assertEquals(content, readPromptFile("p.txt", content.byteInputStream()).content)
        assertThrows(IllegalArgumentException::class.java) { readPromptFile("p.txt", (content + "文").byteInputStream()) }
    }

    @Test fun rejectsWrongFormatInvalidUtf8AndEmptyContent() {
        assertThrows(IllegalArgumentException::class.java) { readPromptFile("prompt.json", "{}".byteInputStream()) }
        assertThrows(IllegalArgumentException::class.java) { readPromptFile("prompt.txt", byteArrayOf(0xff.toByte()).inputStream()) }
        assertThrows(IllegalArgumentException::class.java) { readPromptFile("prompt.txt", " \n".byteInputStream()) }
        assertThrows(IllegalArgumentException::class.java) { readPromptFile("prompt.txt", "x\u0000y".byteInputStream()) }
    }
}
