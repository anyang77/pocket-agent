package dev.pocketagent.runtime

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BundledPlatformToolsTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun extractsOnlyBundledLibrariesAndRetainsVersionedNames() {
        val root = tmp.newFolder()
        extractPlatformLibraries(bundle("lib/libz.so.1", "licenses/NOTICE"), root)
        assertEquals("lib/libz.so.1", File(root, "lib/libz.so.1").readText())
        assertFalse(File(root, "licenses").exists())
    }

    @Test fun librariesCannotEscapeTheStagingDirectory() {
        val root = tmp.newFolder()
        assertThrows(IllegalStateException::class.java) {
            extractPlatformLibraries(bundle("lib/../libbad.so"), root)
        }
        assertFalse(File(root, "libbad.so").exists())
    }

    @Test fun wrappersUseOnlyTheMatchingLibrariesAndPreserveArguments() {
        val paths = PlatformToolPaths(mapOf("adb" to File("/native dir/libadb.so")), File("/toolkit/lib"))
        assertEquals("unset LD_PRELOAD\nexport LD_LIBRARY_PATH='/toolkit/lib'\nexec '/native dir/libadb.so' \"\$@\"\n", paths.wrapper("adb"))
    }

    private fun bundle(vararg names: String): ZipInputStream {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            names.forEach { name ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(name.toByteArray())
                zip.closeEntry()
            }
        }
        return ZipInputStream(ByteArrayInputStream(output.toByteArray()))
    }
}
