package dev.pocketagent.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class BundledWgetTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun extractsOnlyExpectedRuntimeFiles() {
        val destination = temporary.newFolder()
        extractWgetBundle(zip(BundledWget.FILES + "notices/wget.txt"), destination)
        assertEquals(BundledWget.FILES, destination.walkTopDown().filter(File::isFile)
            .map { it.relativeTo(destination).invariantSeparatorsPath }.toSet())
    }

    @Test fun failsOnMissingLibrariesAndUnrecognizedPaths() {
        assertThrows(IllegalStateException::class.java) {
            extractWgetBundle(zip(setOf("bin/wget")), temporary.newFolder())
        }
        val destination = temporary.newFolder()
        assertThrows(IllegalStateException::class.java) {
            extractWgetBundle(zip(setOf("../escape")), destination)
        }
        assertTrue(destination.list().orEmpty().isEmpty())
    }

    @Test fun launcherUsesOnlyBundledAndBaseLibraries() {
        val wrapper = wgetWrapper(File("/private/wget 1"), File("/private/base"))
        assertTrue(wrapper.contains("export LD_LIBRARY_PATH='/private/wget 1/lib:/private/base/lib'"))
        assertTrue(wrapper.contains("exec '/private/wget 1/bin/wget' --ca-certificate='/private/base/etc/tls/cert.pem' \"\$@\""))
    }

    private fun zip(entries: Set<String>): ZipInputStream {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            entries.forEach {
                zip.putNextEntry(ZipEntry(it))
                zip.write(1)
                zip.closeEntry()
            }
        }
        return ZipInputStream(ByteArrayInputStream(bytes.toByteArray()))
    }
}
