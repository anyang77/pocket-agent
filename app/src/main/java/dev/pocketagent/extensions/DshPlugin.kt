package dev.pocketagent.extensions

import dev.pocketagent.data.copyBoundedTo
import dev.pocketagent.data.readUtf8Document
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.tar.TarConstants
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.util.UUID
import java.util.zip.GZIPInputStream

internal const val DSH_PREFIX = "dsh-"
internal val McpServerConfig.isDsh get() = id.startsWith(DSH_PREFIX)

/** Only archive data is installed. The host bridge is shipped separately in the APK. */
internal class DshPlugins(private val root: File) {
    private val idPattern = Regex("dsh-[0-9a-f-]{36}")
    private fun inspect(dir: File): McpServerConfig {
        val payload = File(dir, "package")
        val meta = File(payload, "package.json").inputStream().use { JSONObject(it.readUtf8Document(512_000)) }
        val name = meta.getString("name")
        val version = meta.getString("version")
        require(name.matches(Regex("(?:@[a-zA-Z0-9_-]+/)?[a-zA-Z0-9_.-]{1,96}")) &&
            version.matches(Regex("[0-9][a-zA-Z0-9.+-]{0,63}"))) { "插件名称或版本无效" }
        require(!meta.optJSONObject("engines")?.optString("@deepseek-ai/dsh").isNullOrBlank()) { "未声明 DSH 宿主接口" }
        val main = meta.optString("main", "index.js").removePrefix("./")
        require(main.matches(Regex("[a-zA-Z0-9_./-]+\\.[cm]?js")) && main.split('/').none { it in listOf("", ".", "..") }
            && File(payload, main).isFile) { "无效的 JS 入口" }
        return McpServerConfig(dir.name, "DSH · $name@$version", "stdio", command = "node", enabled = false)
    }

    fun list() = root.listFiles().orEmpty().filter { it.name.matches(idPattern) && it.isDirectory }
        .sortedBy { it.name }.take(16).mapNotNull { runCatching { inspect(it) }.getOrNull() }

    fun directory(id: String): File {
        require(id.matches(idPattern)) { "无效插件 ID" }
        return File(root, id)
    }

    @Synchronized fun install(displayName: String, input: InputStream): McpServerConfig {
        require(displayName.endsWith(".tgz", true) || displayName.endsWith(".tar.gz", true)) { "请选择 DSH 插件 .tgz 或 .tar.gz" }
        require(root.isDirectory || root.mkdirs()) { "无法创建插件目录" }
        val original = list()
        require(original.size < 16) { "插件数量已达上限" }
        val target = directory(DSH_PREFIX + UUID.randomUUID())
        val stage = File(root, ".${target.name}")
        check(stage.mkdir())
        try {
            val archive = File(stage, "archive.tgz")
            archive.outputStream().use { input.copyBoundedTo(it, 128_000_000L) }
            // Bound the entire decompressed stream, including tar headers and PAX metadata.
            val raw = File(stage, "archive.tar")
            GZIPInputStream(archive.inputStream().buffered()).use { gzip ->
                raw.outputStream().buffered().use { gzip.copyBoundedTo(it, 450_000_000L) }
            }
            check(archive.delete())
            var remaining = 400_000_000L
            val seen = hashSetOf<String>()
            TarArchiveInputStream(raw.inputStream().buffered()).use { tar ->
                while (true) {
                    val entry = tar.nextEntry ?: break
                    val path = entry.name.removePrefix("./").removeSuffix("/")
                    val parts = path.split('/')
                    require(entry.isCheckSumOK && !entry.isSparse && entry.linkFlag in listOf(
                        TarConstants.LF_NORMAL, TarConstants.LF_OLDNORM, TarConstants.LF_DIR) &&
                        parts.first() == "package" && parts.size <= 48 && path.length <= 2048 &&
                        parts.none { it in listOf("", ".", "..") || it.length > 255 } &&
                        path.none { it == '\\' || it == ':' || it.isISOControl() } &&
                        seen.size < 32000 && seen.add(path)) { "插件包含链接、重复或无效路径，或条目过多" }
                    val file = File(stage, path)
                    if (entry.isDirectory) {
                        require(entry.size == 0L && (file.isDirectory || file.mkdirs()))
                    } else {
                        require(entry.size in 0..remaining && tar.canReadEntryData(entry)) { "插件文件过大或格式错误" }
                        val parent = file.parentFile!!
                        require((parent.isDirectory || parent.mkdirs()) && file.createNewFile())
                        file.outputStream().use { require(tar.copyBoundedTo(it, entry.size) == entry.size) }
                        remaining -= entry.size
                    }
                }
            }
            check(raw.delete())
            val config = inspect(stage).copy(id = target.name)
            require(original.none { it.name == config.name }) { "该版本已安装" }
            check(File(stage, "state").mkdir() && !target.exists() && stage.renameTo(target)) { "无法保存插件" }
            return config
        } finally { if (stage.exists()) stage.deleteRecursively() }
    }
}
