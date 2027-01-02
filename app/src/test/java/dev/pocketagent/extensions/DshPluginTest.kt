package dev.pocketagent.extensions

import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.archivers.tar.TarConstants
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.GZIPOutputStream

class DshPluginTest {
    @get:Rule val tmp = TemporaryFolder()
    private fun archive(extra: String? = null, link: Boolean = false, main: String = "index.js"): ByteArray {
        val out = ByteArrayOutputStream()
        TarArchiveOutputStream(GZIPOutputStream(out)).use { tar ->
            fun write(name: String, text: String) {
                val bytes = text.toByteArray()
                tar.putArchiveEntry(TarArchiveEntry(name).apply { size = bytes.size.toLong() })
                tar.write(bytes); tar.closeArchiveEntry()
            }
            write("package/package.json", """{"name":"test","version":"1.0","main":"$main","engines":{"@deepseek-ai/dsh":">=0.2"}}""")
            write("package/index.js", "throw Error('not for execution')")
            if (extra != null) write(extra, "extra")
            if (link) {
                tar.putArchiveEntry(TarArchiveEntry("package/link", TarConstants.LF_SYMLINK).apply { linkName = "../state" })
                tar.closeArchiveEntry()
            }
        }
        return out.toByteArray()
    }
    @Test fun disabledAfterInstallAndReload() {
        val root = tmp.newFolder()
        val plugins = DshPlugins(root)
        val bytes = archive("package/assets/data.txt")
        val config = plugins.install("example.TGZ", bytes.inputStream())
        assertTrue(config.isDsh); assertFalse(config.enabled)
        assertEquals(config, DshPlugins(root).list().single())
        assertEquals("extra", File(plugins.directory(config.id), "package/assets/data.txt").readText())
        assertThrows(IllegalArgumentException::class.java) { plugins.install("second.tar.gz", bytes.inputStream()) }
        assertEquals(1, root.list()!!.size)
    }
    @Test fun rejectMalformedAndCleanTemporaryData() {
        val root = tmp.newFolder()
        val plugins = DshPlugins(root)
        listOf(archive("package/../escape"), archive("package/index.js"), archive(link=true), archive(main="../index.js"),
            archive().copyOf(100), archive("wrong/root")).forEach { bad ->
            assertThrows(Exception::class.java) { plugins.install("bad.tgz", bad.inputStream()) }
            assertTrue(root.list()!!.isEmpty())
        }
    }
}
