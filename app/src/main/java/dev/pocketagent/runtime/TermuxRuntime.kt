package dev.pocketagent.runtime

import android.content.Context
import android.os.Build
import android.system.Os
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import java.util.concurrent.TimeUnit

/**
 * A self-contained Termux-style Android/bionic userland.
 *
 * It uses the bootstrap from termux-packages, relocates scripts and symlinks
 * to this app's private prefix, and never starts or depends on the Termux app.
 */
class TermuxRuntime(context: Context) {
    private val appContext = context.applicationContext
    val runtimeRoot = File(appContext.filesDir, "termux")
    private val root = runtimeRoot
    val prefix = File(root, "usr")
    val home = File(root, "home")
    val bash = File(prefix, "bin/bash")
    private val systemLinker = sequenceOf(
        File("/system/bin/linker64"),
        File("/system/bin/linker"),
    ).firstOrNull { it.isFile && it.canExecute() }
    private val needsSystemLinker: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            appContext.applicationInfo.targetSdkVersion >= Build.VERSION_CODES.Q &&
            systemLinker != null
    private val execPreload = File(prefix, "lib/libtermux-exec-linker-ld-preload.so")
    private val marker = File(root, ".installed")
    private val toolchainsMarker = File(root, ".toolchains-apt-v1")
    private val wget = BundledWget(appContext, root)
    private val relocatedExec = File(appContext.applicationInfo.nativeLibraryDir, "libpocket_exec_compat.so")
    private val storageCompat = File(
        appContext.applicationInfo.nativeLibraryDir,
        "libpocket_storage_compat.so",
    )

    @Volatile
    private var activeProcess: Process? = null
    private val installMutex = Mutex()

    fun isBaseReady(): Boolean =
        readRuntimeMarker(marker)?.let {
                it == RUNTIME_VERSION || it.startsWith(LEGACY_RUNTIME_PREFIX)
            } == true &&
            isUsableProgram(bash)

    fun isToolchainsReady(): Boolean =
        isBaseReady() &&
            readRuntimeMarker(toolchainsMarker) == TOOLCHAIN_VERSION &&
            requiredToolchains().all(::isUsableProgram)

    fun isGitReady(): Boolean =
        isBaseReady() && requiredGitTools().all(::isUsableProgram)

    fun isReady(): Boolean = isBaseReady() && isToolchainsReady()

    suspend fun ensureInstalled(
        onProgress: (String, Float) -> Unit = { _, _ -> },
    ): Boolean = withContext(Dispatchers.IO) {
        if (!isBaseReady()) {
            onProgress("解压基础运行环境", 0.03f)
            root.mkdirs()
            home.mkdirs()
            prefix.mkdirs()

            val staging = File(root, "usr.new")
            staging.deleteRecursively()
            staging.mkdirs()
            try {
                extractBootstrap(staging, onProgress)
                relocateTextAndSymlinks(staging)
                prefix.deleteRecursively()
                staging.renameTo(prefix).also { moved ->
                    check(moved) { "无法切换到新的运行环境" }
                }
                marker.writeText(RUNTIME_VERSION)
                onProgress("基础运行环境已解压", 0.34f)
            } catch (error: Exception) {
                Log.e(TAG, "Termux bootstrap install failed", error)
                staging.deleteRecursively()
                return@withContext false
            }
        } else if (marker.readText().trim() != RUNTIME_VERSION) {
            // Existing installs already contain the old bundled runtimes.
            marker.writeText(RUNTIME_VERSION)
        }
        installToolchains(onProgress = onProgress)
    }

    suspend fun installToolchains(
        force: Boolean = false,
        onProgress: (String, Float) -> Unit = { _, _ -> },
    ): Boolean = installMutex.withLock {
        withContext(Dispatchers.IO) {
        if (!isBaseReady()) return@withContext false
        ensureAptConfig()
        if (!force && isToolchainsReady()) {
            toolchainsMarker.writeText(TOOLCHAIN_VERSION)
            onProgress("Python、Node、Java、Rust、clang、ripgrep、ShellCheck 已就绪", 1f)
            return@withContext true
        }

        toolchainsMarker.delete()
        onProgress("准备国内软件源", 0.35f)
        var downloadedBytes = 0L
        var packageCount = 0
        val mirrorArray = APT_MIRRORS.joinToString(" ") { shellQuote(it.url) }
        val mirrorNames = APT_MIRRORS.joinToString(" ") { shellQuote(it.label) }
        val installOutput = StringBuilder()
        val result = run(
            command = """
                set -euo pipefail
                archives=${shellQuote(File(prefix, "var/cache/apt").absolutePath)}/toolchains
                mkdir -p "${'$'}archives"
                download_dir=${'$'}(mktemp -d "${'$'}archives/install.XXXXXXXX")
                trap 'rm -rf -- "${'$'}download_dir"' EXIT
                mkdir -p "${'$'}download_dir/partial"
                export DEBIAN_FRONTEND=noninteractive
                mirrors=($mirrorArray)
                mirror_names=($mirrorNames)
                selected=0
                for index in "${'$'}{!mirrors[@]}"; do
                    printf '__APT_MIRROR__:%s\n' "${'$'}{mirror_names[${'$'}index]}"
                    printf 'deb %s stable main\n' "${'$'}{mirrors[${'$'}index]}" \
                        > ${shellQuote(File(prefix, "etc/apt/sources.list").absolutePath)}
                    if apt-get update -y --error-on=any \
                        -o Acquire::Retries=2 \
                        -o Acquire::http::Timeout=20 \
                        -o Acquire::https::Timeout=20; then
                        selected=1
                        break
                    fi
                done
                [ "${'$'}selected" -eq 1 ] || {
                    echo "所有软件源均连接失败" >&2
                    exit 1
                }
                apt-get -o Dir::Cache::archives="${'$'}download_dir" install --download-only -y --no-install-recommends ${TOOLCHAIN_PACKAGES.joinToString(" ")}
                shopt -s nullglob
                debs=("${'$'}download_dir"/*.deb)
                total=${'$'}{#debs[@]}
                index=0
                for deb in "${'$'}{debs[@]}"; do
                    [ -f "${'$'}deb" ] || continue
                    index=${'$'}((index + 1))
                    echo "__PKG_EXTRACTING__:${'$'}index:${'$'}total:${'$'}(basename "${'$'}deb")"
                    dpkg-deb --fsys-tarfile "${'$'}deb" | tar -x --strip-components=6 -C ${shellQuote(prefix.absolutePath)}
                    echo "__PKG_EXTRACTED__:${'$'}index:${'$'}total:${'$'}(basename "${'$'}deb")"
                done
            """.trimIndent(),
            workingDir = home,
            timeoutMs = 15 * 60_000L,
            onOutput = { chunk ->
                installOutput.append(chunk)
                var newline = installOutput.indexOf("\n")
                while (newline >= 0) {
                    val line = installOutput.substring(0, newline).trimEnd('\r')
                    installOutput.delete(0, newline + 1)
                    when {
                        line.startsWith("__APT_MIRROR__:") -> onProgress(
                            "连接软件源 · ${line.substringAfter("__APT_MIRROR__:").trim()}",
                            0.36f,
                        )
                        line.startsWith("Get:") -> {
                            packageCount++
                            downloadedBytes += parseAptSize(line)
                            onProgress(
                                "下载工具链 · ${formatBytes(downloadedBytes)} · 第 $packageCount 个包",
                                (0.38f + packageCount * 0.016f).coerceAtMost(0.69f),
                            )
                        }
                        line.contains("Fetched ") -> onProgress(
                            "工具链下载完成 · ${formatBytes(downloadedBytes)}",
                            0.70f,
                        )
                        line.startsWith("__PKG_EXTRACTING__:") -> {
                            val parts = line.split(':')
                            val index = parts.getOrNull(1)?.toIntOrNull() ?: 0
                            val total = parts.getOrNull(2)?.toIntOrNull() ?: 1
                            val name = parts.getOrNull(3).orEmpty()
                            onProgress(
                                "解压 $name · $index/$total",
                                (0.70f + 0.22f * (index - 1).coerceAtLeast(0) / total)
                                    .coerceIn(0.70f, 0.92f),
                            )
                        }
                        line.startsWith("__PKG_EXTRACTED__:") -> {
                            val parts = line.split(':')
                            val index = parts.getOrNull(1)?.toIntOrNull() ?: 0
                            val total = parts.getOrNull(2)?.toIntOrNull() ?: 1
                            onProgress(
                                "工具链解压完成 · $index/$total",
                                (0.70f + 0.22f * index / total).coerceIn(0.70f, 0.92f),
                            )
                        }
                    }
                    newline = installOutput.indexOf("\n")
                }
            },
        )
        if (result.exitCode != 0) {
            Log.e(
                TAG,
                "apt toolchain extraction reported errors: ${result.error.orEmpty()} " +
                    result.output.takeLast(2_000),
            )
            onProgress("工具链下载或解压失败，可重试", 0f)
            return@withContext false
        }
        onProgress("迁移工具链运行路径", 0.94f)
        relocateTextAndSymlinks(prefix)
        ensureJavaLinks()
        if (!requiredToolchains().all(::isUsableProgram)) {
            Log.e(TAG, "toolchain validation failed after relocation")
            onProgress("开发工具链安装失败，可重试", 0f)
            return@withContext false
        }
        onProgress("验证开发工具链的编译、子进程和本地操作", 0.98f)
        val validation = run(
            command = appContext.assets.open("runtime/toolchain-smoke.sh").bufferedReader().use { it.readText() },
            workingDir = home,
            timeoutMs = 120_000,
        )
        if (validation.exitCode != 0) {
            Log.e(TAG, "Toolchain validation failed: ${validation.error.orEmpty()} ${validation.output}")
            val detail = validation.output.lineSequence().lastOrNull { it.isNotBlank() }
                ?.take(180) ?: validation.error.orEmpty()
            onProgress("开发工具链自检失败：$detail", 0f)
            return@withContext false
        }
        toolchainsMarker.writeText(TOOLCHAIN_VERSION)
        onProgress("Python、Node、Java、Rust、clang、ripgrep、ShellCheck、make 和 git 已安装", 1f)
        true
        }
    }

    suspend fun run(
        command: String,
        workingDir: File,
        timeoutMs: Long = 120_000,
        extraEnv: Map<String, String> = emptyMap(),
        onOutput: (String) -> Unit = {},
    ): CommandResult = withContext(Dispatchers.IO) {
        if (!isBaseReady()) {
            return@withContext CommandResult(
                exitCode = -1,
                output = "",
                timedOut = false,
                durationMs = 0,
                error = "内置开发环境尚未安装",
            )
        }
        ensureAptConfig()
        val start = System.currentTimeMillis()
        val process = try {
            ProcessBuilder(shellCommand(command))
                .directory(workingDir)
                .redirectErrorStream(true)
                .apply {
                    for (entry in environmentArray()) {
                        environment()[entry.substringBefore('=')] = entry.substringAfter('=')
                    }
                    environment()["PWD"] = workingDir.absolutePath
                    environment().putAll(extraEnv)
                }
                .start()
        } catch (error: Exception) {
            return@withContext CommandResult(
                exitCode = -1,
                output = "",
                timedOut = false,
                durationMs = System.currentTimeMillis() - start,
                error = error.message ?: "无法启动内置开发环境",
            )
        }

        activeProcess = process
        val captured = StringBuilder()
        try {
            coroutineScope {
                val reader = async {
                    captured.append(readCommandOutput(process.inputStream.reader(), MAX_CAPTURE_CHARS, onOutput))
                }
                val finished = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
                if (!finished) {
                    process.destroy()
                    process.waitFor(1, TimeUnit.SECONDS)
                    if (process.isAlive) process.destroyForcibly()
                }
                reader.await()
                CommandResult(
                    exitCode = if (finished) process.exitValue() else -1,
                    output = captured.toString(),
                    timedOut = !finished,
                    durationMs = System.currentTimeMillis() - start,
                    error = if (finished) null else "内置命令执行超时",
                )
            }
        } finally {
            if (activeProcess === process) activeProcess = null
            if (process.isAlive) process.destroyForcibly()
        }
    }

    fun environmentArray(): Array<String> {
        if (isBaseReady()) ensurePkgCompat()
        val tmp = File(prefix, "tmp").apply { mkdirs() }
        return buildList {
            addAll(arrayOf(
            "PREFIX=${prefix.absolutePath}",
            "TERMUX_PREFIX=${prefix.absolutePath}",
            "TERMUX__PREFIX=${prefix.absolutePath}",
            "TERMUX__ROOTFS=${root.absolutePath}",
            "TERMUX_APP__DATA_DIR=${appContext.filesDir.absolutePath}",
            "TERMUX_APP__LEGACY_DATA_DIR=/data/data/${appContext.packageName}/files",
            "HOME=${home.absolutePath}",
            "JAVA_HOME=${prefix.absolutePath}/lib/jvm/java-17-openjdk",
            "GRADLE_USER_HOME=${home.absolutePath}/.gradle",
            "JAVA_TOOL_OPTIONS=-Djdk.lang.Process.launchMechanism=FORK -Duser.home=${home.absolutePath} -Djava.io.tmpdir=${tmp.absolutePath}",
            "TMPDIR=${tmp.absolutePath}",
            "PATH=${root.absolutePath}/pkg-compat-bin:${prefix.absolutePath}/bin:${root.absolutePath}/pkg-compat/data/data/com.termux/files/usr/bin:/system/bin:/system/xbin",
            "LD_LIBRARY_PATH=${prefix.absolutePath}/lib:${root.absolutePath}/pkg-compat/data/data/com.termux/files/usr/lib",
            "APT_CONFIG=${prefix.absolutePath}/etc/apt/apt.conf",
            "SSL_CERT_FILE=${prefix.absolutePath}/etc/tls/cert.pem",
            "OPENSSL_CONF=${prefix.absolutePath}/etc/tls/openssl.cnf",
            "GIT_EXEC_PATH=${prefix.absolutePath}/libexec/git-core",
            "GIT_TEMPLATE_DIR=${prefix.absolutePath}/share/git-core/templates",
            "GIT_SSL_CAINFO=${prefix.absolutePath}/etc/tls/cert.pem",
            "TERMUX_APP_PACKAGE_MANAGER=apt",
            "TERM=xterm-256color",
            "LANG=C.UTF-8",
            ))
            val preloads = buildList {
                // Resolve the upstream executable path before termux-exec launches it.
                if (relocatedExec.isFile) add(relocatedExec.absolutePath)
                // Git stats every path component; the hidden FUSE mount root
                // /storage/emulated would otherwise abort every /sdcard command.
                if (storageCompat.isFile) add(storageCompat.absolutePath)
                if (needsSystemLinker && execPreload.isFile) add(execPreload.absolutePath)
            }
            if (preloads.isNotEmpty()) add("LD_PRELOAD=${preloads.joinToString(":")}")
            if (needsSystemLinker && execPreload.isFile) {
                add("TERMUX_EXEC__SYSTEM_LINKER_EXEC__MODE=force")
                add("ANDROID__BUILD_VERSION_SDK=${Build.VERSION.SDK_INT}")
            }
        }.toTypedArray()
    }

    fun shellCommand(command: String): List<String> =
        if (needsSystemLinker) {
            listOf(systemLinker!!.absolutePath, bash.absolutePath, "-c", command)
        } else {
            listOf(bash.absolutePath, "-c", command)
        }

    fun terminalShell(): Pair<String, Array<String>> {
        val rc = File(home, ".codemate-terminal.bashrc")
        home.mkdirs()
        rc.writeText(UnifiedTerminalShell.rc(
            environmentArray(), bash.absolutePath, rc.absolutePath,
            RootDetector().findSuBinary()?.absolutePath,
        ))
        val options = arrayOf("--noprofile", "--rcfile", rc.absolutePath, "-i")
        return if (needsSystemLinker) {
            systemLinker!!.absolutePath to arrayOf(bash.absolutePath, bash.absolutePath, *options)
        } else {
            bash.absolutePath to arrayOf("bash", *options)
        }
    }

    fun shellInvocation(command: String): String =
        shellCommand(command).joinToString(" ") { shellQuote(it) }

    fun cancel() {
        activeProcess?.let {
            terminateProcessTreeAsync(it, null)
        }
    }

    private fun extractBootstrap(
        destination: File,
        onProgress: (String, Float) -> Unit,
    ) {
        extractTarAsset("runtime/termux-bootstrap.tar", destination, onProgress)
    }

    private fun extractTarAsset(
        assetName: String,
        destination: File,
        onProgress: (String, Float) -> Unit,
    ) {
        // AGP/AAPT automatically stores gzip assets with the .gz suffix
        // removed, so the packaged asset is the uncompressed tar.
        appContext.assets.open(assetName).use { input ->
            TarArchiveInputStream(input).use { tar ->
                var count = 0
                while (true) {
                    val entry = tar.nextEntry ?: break
                    val relative = entry.name.removePrefix("usr/").trimStart('/')
                    if (relative.isBlank()) continue
                    val output = File(destination, relative).canonicalFile
                    check(output.path.startsWith(destination.canonicalPath + File.separator)) {
                        "运行时包含非法路径: ${entry.name}"
                    }
                    when {
                        entry.isDirectory -> {
                            output.mkdirs()
                            chmod(output, entry.mode)
                        }
                        entry.isSymbolicLink -> {
                            output.parentFile?.mkdirs()
                            val link = remapLink(entry.linkName)
                            runCatching { Files.createSymbolicLink(output.toPath(), File(link).toPath()) }
                        }
                        entry.isFile -> {
                            output.parentFile?.mkdirs()
                            FileOutputStream(output).use { out ->
                                val buffer = ByteArray(16 * 1024)
                                while (true) {
                                    val read = tar.read(buffer)
                                    if (read <= 0) break
                                    out.write(buffer, 0, read)
                                }
                            }
                            chmod(output, entry.mode)
                        }
                    }
                    count++
                    if (count % 200 == 0) {
                        onProgress(
                            "解压核心系统 · $count 个文件",
                            (0.05f + count / 2_000f).coerceAtMost(0.32f),
                        )
                    }
                }
            }
        }
    }

    private fun relocateTextAndSymlinks(staging: File) {
        val oldPrefix = "/data/data/com.termux/files/usr"
        // Never descend into symlinks or rewrite a symlink target as a text file.
        val stagingPath = staging.toPath()
        Files.walkFileTree(stagingPath, object : SimpleFileVisitor<Path>() {
            override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult =
                if (dir == stagingPath.resolve("tmp") || dir == stagingPath.resolve("var")) {
                    // User/build scratch space and package records are not toolchain payload.
                    FileVisitResult.SKIP_SUBTREE
                } else {
                    FileVisitResult.CONTINUE
                }

            override fun visitFile(path: Path, attrs: BasicFileAttributes): FileVisitResult {
                if (attrs.isSymbolicLink) {
                    val before = Files.readSymbolicLink(path).toString()
                    val relocated = remapLink(before)
                    if (before != relocated) {
                        Files.delete(path)
                        Files.createSymbolicLink(path, File(relocated).toPath())
                    }
                } else if (attrs.isRegularFile && attrs.size() < 2_000_000) {
                    val file = path.toFile()
                    val bytes = runCatching { file.readBytes() }.getOrNull() ?: return FileVisitResult.CONTINUE
                    if (bytes.none { it == 0.toByte() }) {
                        val text = bytes.toString(Charsets.UTF_8)
                        if (text.contains(oldPrefix) && text.toByteArray(Charsets.UTF_8).contentEquals(bytes)) {
                            file.writeText(text.replace(oldPrefix, prefix.absolutePath))
                        }
                    }
                }
                return FileVisitResult.CONTINUE
            }
        })
    }

    private fun ensureJavaLinks() {
        val javaBin = File(prefix, "lib/jvm/java-17-openjdk/bin")
        listOf("java", "javac").forEach { name ->
            val target = File(javaBin, name)
            if (!target.isFile) return@forEach
            val link = File(prefix, "bin/$name")
            link.delete()
            link.parentFile?.mkdirs()
            Files.createSymbolicLink(link.toPath(), target.toPath())
        }
    }

    @Synchronized
    private fun ensurePkgCompat() {
        val wrappers = File(root, "pkg-compat-bin").apply { mkdirs() }
        val helpers = File(root, "pkg-compat-lib").apply { mkdirs() }
        fun install(target: File, body: String) {
            val content = "#!${bash.absolutePath}\n$body"
            if (target.isFile && target.readText() == content && target.canExecute()) return
            val temporary = File.createTempFile("wrapper-", ".tmp", target.parentFile)
            try {
                temporary.writeText(content)
                chmod(temporary, 0x1C0)
                check(temporary.renameTo(target)) { "Cannot install ${target.name} wrapper" }
            } finally {
                temporary.delete()
            }
        }
        for ((target, asset) in listOf(File(wrappers, "pkg") to "pkg", File(helpers, "dpkg") to "dpkg")) {
            val body = appContext.assets.open("runtime/$asset-compat.sh").bufferedReader().use { it.readText() }
            install(target, body)
        }
        runCatching { wget.prepare(prefix)?.let { install(File(wrappers, "wget"), it) } }.onFailure {
            Log.e(TAG, "Unable to prepare bundled wget", it)
        }
        // Replace legacy launchers on upgrade, but retain tools installed by the user.
        for (tool in listOf("adb", "fastboot")) {
            val body = """
                usr="${'$'}TERMUX__ROOTFS/pkg-compat/data/data/com.termux/files/usr"
                if [[ ! -x "${'$'}usr/bin/$tool" ]]; then
                    if [[ -x "${'$'}PREFIX/bin/$tool" ]]; then exec "${'$'}PREFIX/bin/$tool" "${'$'}@"; fi
                    echo 'Run pkg install android-tools first' >&2
                    exit 127
                fi
                export LD_LIBRARY_PATH="${'$'}usr/lib:${'$'}PREFIX/lib"
                exec "${'$'}usr/bin/$tool" "${'$'}@"
            """.trimIndent() + "\n"
            install(File(wrappers, tool), body)
        }
    }

    private fun ensureAptConfig() {
        val aptDir = File(prefix, "etc/apt").apply { mkdirs() }
        val listsPartial = File(prefix, "var/lib/apt/lists/partial").apply { mkdirs() }
        val cachePartial = File(prefix, "var/cache/apt/archives/partial").apply { mkdirs() }
        val config = File(aptDir, "apt.conf")
        config.writeText(
            """
                Dir "/";
                Dir::State::status "${prefix.absolutePath}/var/lib/dpkg/status";
                Dir::Cache "${prefix.absolutePath}/var/cache/apt";
                Dir::State::lists "${prefix.absolutePath}/var/lib/apt/lists";
                Dir::Etc::sourcelist "${prefix.absolutePath}/etc/apt/sources.list";
                Dir::Etc::sourceparts "${prefix.absolutePath}/etc/apt/sources.list.d";
                Dir::Etc::parts "${prefix.absolutePath}/etc/apt/apt.conf.d";
                Dir::Etc::preferences "${prefix.absolutePath}/etc/apt/preferences";
                Dir::Etc::preferencesparts "${prefix.absolutePath}/etc/apt/preferences.d";
                Dir::Etc::trusted "${prefix.absolutePath}/etc/apt/trusted.gpg";
                Dir::Etc::trustedparts "${prefix.absolutePath}/etc/apt/trusted.gpg.d";
                Dir::Bin::methods "${prefix.absolutePath}/lib/apt/methods";
                Dir::Bin::dpkg "${prefix.absolutePath}/bin/dpkg";
                Dir::Bin::gpgv "${prefix.absolutePath}/bin/gpgv";
                Dir::Bin::apt-key "${prefix.absolutePath}/bin/apt-key";
                Dir::Temp "${prefix.absolutePath}/tmp";
                Acquire::https::CaInfo "${prefix.absolutePath}/etc/tls/cert.pem";
                """.trimIndent() + "\n",
        )
        val sources = File(aptDir, "sources.list")
        if (
            !sources.isFile ||
            sources.readText().contains("packages.termux.dev") ||
            sources.readText().contains("packages-cf.termux.dev")
        ) {
            sources.writeText(
                "# CodeMate: domestic Termux mirror with automatic fallback\n" +
                    "deb ${APT_MIRRORS.first().url} stable main\n",
            )
        }
        listOf(listsPartial, cachePartial).forEach {
            chmod(it, 0x1ED)
        }
    }

    private fun remapLink(link: String): String =
        if (link.startsWith("/data/data/com.termux/files/usr/")) {
            prefix.absolutePath + link.removePrefix("/data/data/com.termux/files/usr")
        } else {
            link
        }

    private fun chmod(file: File, mode: Int) {
        runCatching { Os.chmod(file.absolutePath, mode and 0x1FF) }
    }

    private fun isUsableProgram(file: File): Boolean =
        file.isFile && file.length() > 0

    private fun shellQuote(value: String): String =
        "'" + value.replace("'", "'\"'\"'") + "'"

    private fun parseAptSize(line: String): Long {
        val token = Regex("""\[([0-9.]+)\s*([kKmMgG]?B)]""").find(line) ?: return 0
        val value = token.groupValues[1].toDoubleOrNull() ?: return 0
        return when (token.groupValues[2].uppercase()) {
            "KB" -> (value * 1_024).toLong()
            "MB" -> (value * 1_024 * 1_024).toLong()
            "GB" -> (value * 1_024 * 1_024 * 1_024).toLong()
            else -> value.toLong()
        }
    }

    private fun formatBytes(bytes: Long): String = when {
        bytes >= 1024L * 1024 * 1024 -> String.format("%.2f GB", bytes / 1_073_741_824.0)
        bytes >= 1024L * 1024 -> String.format("%.1f MB", bytes / 1_048_576.0)
        bytes >= 1024 -> String.format("%.1f KB", bytes / 1_024.0)
        else -> "$bytes B"
    }

    private fun requiredToolchains(): List<File> = listOf(
        File(prefix, "bin/python3"),
        File(prefix, "bin/pip3"),
        File(prefix, "bin/node"),
        File(prefix, "bin/npm"),
        File(prefix, "bin/java"),
        File(prefix, "bin/javac"),
        File(prefix, "bin/clang"),
        File(prefix, "bin/shellcheck"),
        File(prefix, "bin/rg"),
        File(prefix, "bin/rustc"),
        File(prefix, "bin/cargo"),
        File(prefix, "bin/rustfmt"),
        File(prefix, "bin/make"),
    ) + requiredGitTools()

    private fun requiredGitTools(): List<File> = listOf(
        File(prefix, "bin/git"),
        File(prefix, "bin/ssh"),
        File(prefix, "bin/ssh-keygen"),
    )

    companion object {
        private const val TAG = "PocketAgentInternalTermux"
        private const val MAX_CAPTURE_CHARS = 256_000
        private const val RUNTIME_VERSION = "termux-bootstrap-dynamic-v6"
        private const val LEGACY_RUNTIME_PREFIX = "termux-bootstrap-python-pip-node-clang"
        private const val TOOLCHAIN_VERSION = "apt-python-node-java-rust-clang-shellcheck-ripgrep-v5"
        private val TOOLCHAIN_PACKAGES = listOf(
            "python", "python-pip", "npm", "nodejs", "clang", "make", "git", "openssh",
            "shellcheck", "ripgrep", "openjdk-17", "rust",
        )
        private data class AptMirror(val label: String, val url: String)

        private val APT_MIRRORS = listOf(
            AptMirror(
                "清华 TUNA",
                "https://mirrors.tuna.tsinghua.edu.cn/termux/apt/termux-main",
            ),
            AptMirror(
                "北外 BFSU",
                "https://mirrors.bfsu.edu.cn/termux/apt/termux-main",
            ),
            AptMirror(
                "中科大 USTC",
                "https://mirrors.ustc.edu.cn/termux/apt/termux-main",
            ),
            AptMirror(
                "南京大学 NJU",
                "https://mirrors.nju.edu.cn/termux/apt/termux-main",
            ),
            AptMirror(
                "官方镜像",
                "https://packages-cf.termux.dev/apt/termux-main",
            ),
        )
    }
}
