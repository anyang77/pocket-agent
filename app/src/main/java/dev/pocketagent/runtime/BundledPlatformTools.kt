package dev.pocketagent.runtime

import android.content.Context
import android.os.Build
import java.io.File
import java.util.zip.ZipInputStream

/** Keep the executables in the package manager's executable native directory.
 * adb starts another copy of itself as a server, so invoking a writable copy through
 * linker64 (as with some Termux programs) is not sufficient on modern Android. */
internal class BundledPlatformTools(private val context: Context, private val root: File) {
    fun prepare(): PlatformToolPaths? {
        if ("arm64-v8a" !in Build.SUPPORTED_ABIS) return null
        val native = File(context.applicationInfo.nativeLibraryDir)
        val executables = NAMES.associateWith { File(native, "libpocket_platform_$it.so") }
        if (executables.values.any { !it.isFile || !it.canExecute() }) return null
        val directory = File(root, "platform-tools/$REVISION")
        val ready = File(directory, ".ready")
        val lib = File(directory, "lib")
        if (!ready.isFile || !File(lib, "libprotobuf.so").isFile || !File(lib, "libfmt.so").isFile) {
            root.mkdirs()
            directory.parentFile?.mkdirs()
            val staging = File.createTempFile(".platform-tools-", ".tmp", root)
            check(staging.delete() && staging.mkdir()) { "Cannot stage platform tools" }
            try {
                context.assets.open(ASSET).use { input ->
                    extractPlatformLibraries(ZipInputStream(input), staging)
                }
                check(File(staging, "lib/libprotobuf.so").isFile && File(staging, "lib/libfmt.so").isFile) {
                    "Incomplete platform tools bundle"
                }
                File(staging, ".ready").writeText(REVISION)
                if (directory.exists()) check(directory.deleteRecursively()) { "Cannot replace platform tools libraries" }
                check(staging.renameTo(directory)) { "Cannot activate bundled platform tools libraries" }
            } finally {
                staging.deleteRecursively()
            }
        }
        return PlatformToolPaths(executables, lib)
    }

    companion object {
        val NAMES = listOf("adb", "fastboot")
        private const val ASSET = "runtime/platform-tools-arm64.zip"
        private const val REVISION = "pox-ab7792a9502e4dcb-v1"
    }
}

internal data class PlatformToolPaths(private val executables: Map<String, File>, private val libraries: File) {
    fun wrapper(tool: String): String = """
        unset LD_PRELOAD
        export LD_LIBRARY_PATH=${UnifiedTerminalShell.quote(libraries.absolutePath)}
        exec ${UnifiedTerminalShell.quote(executables.getValue(tool).absolutePath)} "${'$'}@"
    """.trimIndent() + "\n"
}

internal fun extractPlatformLibraries(zip: ZipInputStream, staging: File) {
    val lib = File(staging, "lib")
    check(lib.mkdir()) { "Cannot create platform tools library directory" }
    zip.use {
        while (true) {
            val entry = it.nextEntry ?: break
            if (entry.isDirectory || !entry.name.startsWith("lib/")) continue
            val name = entry.name.removePrefix("lib/")
            check(name.matches(Regex("lib[A-Za-z0-9_+.-]+\\.so(?:\\.[0-9]+)*"))) { "Invalid platform library: $name" }
            val target = File(lib, name)
            check(target.createNewFile()) { "Duplicate platform library: $name" }
            target.outputStream().use { out -> it.copyTo(out) }
        }
    }
}
