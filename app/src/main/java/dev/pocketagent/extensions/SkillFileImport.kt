package dev.pocketagent.extensions

import dev.pocketagent.data.copyBoundedTo
import dev.pocketagent.data.readUtf8Document
import java.io.File
import java.io.InputStream
import org.apache.commons.compress.archivers.zip.ZipFile

private const val MAX_ARCHIVE_BYTES = 24_000_000L
private const val MAX_EXTRACTED_BYTES = 20_000_000L
private const val MAX_MANIFEST_BYTES = 128_000
private val skillNamePattern = Regex("[a-zA-Z0-9][a-zA-Z0-9_-]{0,63}")

/** Reads one Agent Skill into an empty private staging directory; never runs its contents. */
internal fun stageSkillFile(displayName: String, input: InputStream, stage: File): SkillInfo {
    val extension = displayName.substringAfterLast('.', "")
    val manifest = File(stage, "SKILL.md")
    when {
        displayName.equals("SKILL.md", true) -> manifest.writeText(input.readUtf8Document(MAX_MANIFEST_BYTES))
        extension.equals("zip", true) -> {
            val archive = File.createTempFile(".skill-", ".zip", stage.parentFile)
            try {
                archive.outputStream().use { input.copyBoundedTo(it, MAX_ARCHIVE_BYTES) }
                extractLocalSkill(archive, stage)
            } finally {
                archive.delete()
            }
        }
        else -> error("请选择 SKILL.md 或 .zip 技能包")
    }
    val text = manifest.inputStream().use { it.readUtf8Document(MAX_MANIFEST_BYTES) }
    // Keep the original manifest and its frontmatter (including attribution) intact.
    val normalized = text.replace("\r\n", "\n")
    val end = normalized.indexOf("\n---\n", startIndex = 4)
    require(normalized.startsWith("---\n") && end >= 0) { "SKILL.md 缺少 YAML 元数据" }
    val fields = normalized.substring(4, end).lineSequence()
        .filter { line -> line.startsWith("name:") || line.startsWith("description:") }.toList()
    val name = fields.filter { it.startsWith("name:") }.singleOrNull()
        ?.substringAfter(':')?.trim()?.trim('"', '\'').orEmpty()
    require(skillNamePattern.matches(name)) { "SKILL.md 的 name 需为 1–64 位字母、数字、短横线或下划线" }
    val description = fields.filter { it.startsWith("description:") }.singleOrNull()
        ?.substringAfter(':')?.trim().orEmpty()
    require(description.isNotEmpty() && description !in listOf("''", "\"\"")) { "SKILL.md 缺少有效的 description" }
    require(normalized.substring(end + 5).trim().length <= 64_000) { "技能正文不能超过 64,000 字符" }
    return parseSkill("", manifest.path, text)
}

private fun extractLocalSkill(archive: File, stage: File) {
    ZipFile.builder().setFile(archive).get().use { zip ->
        val entries = zip.entries.asSequence().take(513).toList()
        require(entries.size <= 512) { "技能包条目过多（最多 512）" }
        val paths = hashSetOf<String>()
        val files = entries.mapNotNull { entry ->
            val path = entry.name.removeSuffix("/")
            val parts = path.split('/')
            require(path.length <= 1024 && parts.size <= 32 && parts.none { it.isEmpty() || it == "." || it == ".." || it.length > 255 } &&
                path.none { it == '\\' || it == ':' || it.isISOControl() } && !entry.isUnixSymlink &&
                paths.add(path)) { "技能包包含无效路径、链接或重复条目" }
            if (entry.isDirectory || parts.first() == "__MACOSX" || parts.last() == ".DS_Store") null else path to entry
        }
        val manifests = files.filter { (path, _) -> path.substringAfterLast('/') == "SKILL.md" }
        require(manifests.size == 1) { "ZIP 必须包含一个 SKILL.md；多技能仓库请将所需技能单独打包" }
        val prefix = manifests.single().first.removeSuffix("SKILL.md")
        var remaining = MAX_EXTRACTED_BYTES
        for ((path, entry) in files) {
            val relative = if (path.startsWith(prefix)) path.removePrefix(prefix) else {
                val parent = path.substringBeforeLast('/', "")
                val name = path.substringAfterLast('/')
                if ((parent.isNotEmpty() && !prefix.startsWith("$parent/")) ||
                    !(name.startsWith("LICENSE", true) || name.startsWith("NOTICE", true) || name == "THIRD_PARTY_NOTICES.md")) continue
                if (parent.isEmpty() || parent.count { it == '/' } == 0) "SOURCE-$name"
                else "SOURCE-NOTICES/$path"
            }
            require(relative != ".codemate-source.json") { "技能包包含保留文件名" }
            val target = File(stage, relative)
            require(!target.exists() && (target.parentFile!!.isDirectory || target.parentFile!!.mkdirs())) { "技能包文件名冲突" }
            val limit = if (relative == "SKILL.md") minOf(remaining, MAX_MANIFEST_BYTES.toLong()) else remaining
            require(entry.size in 0..limit && zip.canReadEntryData(entry)) { "技能包文件过大或格式不受支持" }
            val count = zip.getInputStream(entry).use { incoming -> target.outputStream().use { incoming.copyBoundedTo(it, limit) } }
            require(count == entry.size) { "技能包文件不完整" }
            remaining -= count
        }
    }
}
