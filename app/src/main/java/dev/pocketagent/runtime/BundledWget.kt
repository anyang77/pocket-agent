package dev.pocketagent.runtime

import android.content.Context
import android.os.Build
import android.system.Os
import java.io.File
import java.util.zip.ZipInputStream

/** Keep the versioned wget libraries out of the base and pkg loader paths. */
internal class BundledWget(private val context: Context, private val root: File) {
    fun prepare(prefix: File): String? {
        if (Build.SUPPORTED_ABIS.firstOrNull() != "arm64-v8a") return null
        val directory = File(root, "wget/$REVISION")
        val ready = File(directory, ".ready")
        if (ready.readTextIfPresent() != REVISION || FILES.any { !File(directory, it).isFile }) {
            directory.parentFile?.mkdirs()
            val staging = File.createTempFile(".wget-", ".tmp", directory.parentFile)
            try {
                check(staging.delete() && staging.mkdir()) { "Cannot stage bundled wget" }
                context.assets.open("runtime/wget-arm64.zip").use { input ->
                    extractWgetBundle(ZipInputStream(input), staging)
                }
                Os.chmod(File(staging, "bin/wget").path, 0x1C0) // 0700
                File(staging, ".ready").writeText(REVISION)
                if (directory.exists()) check(directory.deleteRecursively()) { "Cannot replace wget bundle" }
                check(staging.renameTo(directory)) { "Cannot activate wget bundle" }
            } finally {
                staging.deleteRecursively()
            }
        }
        return wgetWrapper(directory, prefix)
    }

    companion object {
        private const val REVISION = "wget-1.25.0-2-ossl-4.1.1-v1"
        internal val FILES = setOf("bin/wget", "lib/libssl.so.4", "lib/libcrypto.so.4", "lib/libuuid.so")
    }
}

private fun File.readTextIfPresent(): String? = if (isFile) readText() else null

internal fun wgetWrapper(directory: File, prefix: File): String = """
    export LD_LIBRARY_PATH=${UnifiedTerminalShell.quote("$directory/lib:$prefix/lib")}
    exec ${UnifiedTerminalShell.quote("$directory/bin/wget")} --ca-certificate=${UnifiedTerminalShell.quote("$prefix/etc/tls/cert.pem")} "${'$'}@"
""".trimIndent() + "\n"

internal fun extractWgetBundle(zip: ZipInputStream, destination: File) {
    val pending = BundledWget.FILES.toMutableSet()
    zip.use {
        while (true) {
            val entry = it.nextEntry ?: break
            if (entry.name in setOf("notices/wget.txt", "notices/openssl.txt")) continue
            check(!entry.isDirectory && pending.remove(entry.name)) { "Unexpected wget asset: ${entry.name}" }
            val output = File(destination, entry.name)
            output.parentFile?.mkdirs()
            output.outputStream().use { out -> it.copyTo(out) }
        }
    }
    check(pending.isEmpty()) { "Incomplete wget bundle: $pending" }
}
