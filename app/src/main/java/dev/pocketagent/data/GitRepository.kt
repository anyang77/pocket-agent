package dev.pocketagent.data

import android.content.Context
import dev.pocketagent.runtime.CommandRunner
import java.io.File
import java.net.URI

data class GitChange(
    val path: String,
    val status: String,
    val staged: Boolean,
    val untracked: Boolean = false,
    /** Rename/copy source path, when Git reports one. */
    val originalPath: String? = null,
)

data class GitCommit(
    val fullHash: String,
    val hash: String,
    val author: String,
    val date: String,
    val subject: String,
    val graph: String = "",
    val refs: List<GitRef> = emptyList(),
)

enum class GitRefType {
    HEAD,
    LOCAL,
    REMOTE,
    TAG,
}

data class GitRef(
    val name: String,
    val type: GitRefType,
)

data class GitHistoryLine(
    val graph: String,
    val commit: GitCommit? = null,
)

data class GitCommitDetail(
    val hash: String,
    val author: String,
    val email: String,
    val date: String,
    val subject: String,
    val body: String,
    val changes: List<GitChange>,
    val diff: String,
)

data class GitState(
    val isRepository: Boolean = false,
    val branch: String = "",
    val hasUpstream: Boolean = false,
    val upstream: String? = null,
    val ahead: Int = 0,
    val behind: Int = 0,
    val staged: List<GitChange> = emptyList(),
    val changes: List<GitChange> = emptyList(),
    val commits: List<GitCommit> = emptyList(),
    val history: List<GitHistoryLine> = emptyList(),
    val branches: List<String> = emptyList(),
    val error: String? = null,
)

data class GitOperationResult(
    val success: Boolean,
    val message: String,
)

data class ParsedGitStatus(
    val branch: String,
    val hasUpstream: Boolean,
    val upstream: String?,
    val ahead: Int,
    val behind: Int,
    val staged: List<GitChange>,
    val changes: List<GitChange>,
)

object GitStatusParser {
    fun parse(output: String): ParsedGitStatus {
        if (output.contains('\u0000')) return parseNullSeparated(output)
        val lines = output.lines()
        val header = lines.firstOrNull { it.startsWith("## ") }.orEmpty()
        val staged = mutableListOf<GitChange>()
        val changes = mutableListOf<GitChange>()
        lines.filter { it.isNotBlank() && !it.startsWith("## ") }.forEach { line ->
            if (line.length < 3) return@forEach
            appendChange(line.drop(2).removePrefix(" "), line[0], line[1], staged, changes)
        }
        return result(header, staged, changes)
    }

    private fun parseNullSeparated(output: String): ParsedGitStatus {
        val entries = output.split('\u0000')
        val header = entries.firstOrNull { it.trimStart().startsWith("## ") }.orEmpty()
        val staged = mutableListOf<GitChange>()
        val changes = mutableListOf<GitChange>()
        var index = 0
        while (index < entries.size) {
            val entry = entries[index].trimStart('\n', '\r')
            if (entry.isBlank() || entry.startsWith("## ") || entry.length < 3) {
                index++
                continue
            }
            val x = entry[0]
            val y = entry[1]
            val path = entry.drop(2).removePrefix(" ")
            val renamed = x == 'R' || x == 'C' || y == 'R' || y == 'C'
            val original = if (renamed) {
                entries.getOrNull(index + 1)?.trim('\n', '\r', ' ')
            } else {
                null
            }
            appendChange(path, x, y, staged, changes, original)
            // With -z, rename/copy status is followed by the original path.
            if (renamed) index++
            index++
        }
        return result(header, staged, changes)
    }

    private fun appendChange(
        path: String,
        x: Char,
        y: Char,
        staged: MutableList<GitChange>,
        changes: MutableList<GitChange>,
        originalPath: String? = null,
    ) {
        if (path.isBlank()) return
        if (x == '?' && y == '?') {
            changes += GitChange(path, "U", staged = false, untracked = true)
            return
        }
        if (x == '!') return
        if (x != ' ') {
            staged += GitChange(path, label(x), staged = true, originalPath = originalPath)
        }
        if (y != ' ') {
            changes += GitChange(path, label(y), staged = false, originalPath = originalPath)
        }
    }

    private fun result(
        rawHeader: String,
        staged: List<GitChange>,
        changes: List<GitChange>,
    ): ParsedGitStatus {
        val header = rawHeader.trim().removePrefix("## ")
        val branch = when {
            header.startsWith("No commits yet on ") ->
                header.removePrefix("No commits yet on ").substringBefore(' ')
            header.startsWith("HEAD ") || header.isBlank() -> "(detached)"
            else -> header.substringBefore("...").substringBefore(' ').substringBefore('\u0000')
        }.ifBlank { "(detached)" }
        val ahead = Regex("""ahead (\d+)""").find(header)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val behind = Regex("""behind (\d+)""").find(header)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val upstream = Regex("""\.\.\.(\S+)""")
            .find(header)
            ?.groupValues
            ?.get(1)
            ?.takeUnless { "[gone]" in header }
        return ParsedGitStatus(
            branch = branch,
            hasUpstream = upstream != null,
            upstream = upstream,
            ahead = ahead,
            behind = behind,
            staged = staged.distinctBy { it.path },
            changes = changes.distinctBy { it.path },
        )
    }

    private fun label(status: Char): String = when (status) {
        'M' -> "M"
        'A' -> "A"
        'D' -> "D"
        'R' -> "R"
        'C' -> "C"
        'U' -> "!"
        else -> status.toString()
    }
}

object GitNameStatusParser {
    fun parse(output: String, staged: Boolean): List<GitChange> {
        val fields = output.split('\u0000')
        val changes = mutableListOf<GitChange>()
        var index = 0
        while (index < fields.size) {
            val rawStatus = fields[index].trim()
            index++
            if (rawStatus.isBlank()) continue
            val status = rawStatus.first()
            if (status == 'R' || status == 'C') {
                if (index + 1 >= fields.size) break
                val original = fields[index].trim()
                index++
                val destination = fields[index].trim()
                index++
                if (destination.isNotBlank()) {
                    changes += GitChange(
                        path = destination,
                        status = status.toString(),
                        staged = staged,
                        originalPath = original.ifBlank { null },
                    )
                }
                continue
            }
            if (index >= fields.size) break
            val path = fields[index].trim()
            index++
            if (path.isNotBlank()) {
                changes += GitChange(
                    path = path,
                    status = when (status) {
                        'A', 'M', 'D', 'T', 'U' -> status.toString()
                        else -> status.toString()
                    },
                    staged = staged,
                    untracked = status == '?',
                )
            }
        }
        return changes
    }
}

object GitHistoryParser {
    fun parse(
        output: String,
        remoteNames: Set<String>,
    ): List<GitHistoryLine> =
        output.lineSequence()
            .filter { it.isNotBlank() }
            .map { line ->
                val marker = line.indexOf('\u001e')
                if (marker < 0) {
                    GitHistoryLine(graph = line.trimEnd())
                } else {
                    val graph = line.substring(0, marker)
                    val fields = line.substring(marker + 1)
                        .split('\u001f', limit = 6)
                    if (fields.size < 6) {
                        GitHistoryLine(graph = line)
                    } else {
                        GitHistoryLine(
                            graph = graph,
                            commit = GitCommit(
                                fullHash = fields[0],
                                hash = fields[1],
                                author = fields[2],
                                date = fields[3],
                                subject = fields[5],
                                graph = graph,
                                refs = parseRefs(fields[4], remoteNames),
                            ),
                        )
                    }
                }
            }
            .toList()

    internal fun parseRefs(
        decorations: String,
        remoteNames: Set<String>,
    ): List<GitRef> {
        if (decorations.isBlank()) return emptyList()
        val refs = mutableListOf<GitRef>()
        decorations.split(',').map { it.trim() }.filter { it.isNotBlank() }.forEach { raw ->
            when {
                raw.startsWith("HEAD -> ") -> {
                    refs += GitRef("HEAD", GitRefType.HEAD)
                    refs += GitRef(raw.removePrefix("HEAD -> "), GitRefType.LOCAL)
                }
                raw.startsWith("HEAD") -> refs += GitRef("HEAD", GitRefType.HEAD)
                raw.startsWith("tag: ") ->
                    refs += GitRef(raw.removePrefix("tag: "), GitRefType.TAG)
                raw.contains("HEAD -> ") -> {
                    val remoteBranch = raw.substringAfter("HEAD -> ")
                    refs += GitRef(remoteBranch, GitRefType.REMOTE)
                }
                raw.substringBefore('/') in remoteNames ->
                    refs += GitRef(raw, GitRefType.REMOTE)
                else -> refs += GitRef(raw, GitRefType.LOCAL)
            }
        }
        return refs.distinctBy { it.type to it.name }
    }
}

class GitRepository(
    context: Context,
    private val workspace: WorkspaceRepository,
    private val commandRunner: CommandRunner,
    runtimeHome: File,
) {
    private val credentials = GitCredentialStore(context)
    private val sshAccounts = SshAccountStore(context, commandRunner, runtimeHome)
    private val sshConfig = File(runtimeHome, ".ssh/config")
    private val sshKnownHosts = File(runtimeHome, ".ssh/known_hosts")
    private val sshBinary = File(runtimeHome.parentFile, "usr/bin/ssh")
    private val sshWrapper = File(
        context.applicationInfo.nativeLibraryDir,
        "libpocket_ssh.so",
    )

    fun accounts(): List<GitAccount> = credentials.accounts()

    fun activeGithubAccount(): GitAccount? = credentials.activeAccount("github.com")

    fun setActiveAccount(id: String) {
        credentials.setActiveAccount(id)
    }

    fun removeAccount(id: String) {
        credentials.removeAccount(id)
    }

    fun saveGithubOAuthAccount(
        accessToken: String,
        login: String,
        displayName: String,
    ): GitAccount? = credentials.saveGithubAccount(
        token = accessToken,
        login = login,
        displayName = displayName,
    )

    fun githubAccessToken(): String? = credentials.accessToken("github.com")

    fun commandAuth(): GitCommandAuth = credentials.commandAuth(
        mapOf(
            "GIT_SSH" to sshWrapper.absolutePath,
            "POCKET_SSH_PATH" to sshBinary.absolutePath,
            "POCKET_SSH_CONFIG" to sshConfig.absolutePath,
            "POCKET_SSH_KNOWN_HOSTS" to sshKnownHosts.absolutePath,
        ),
    )

    fun sshAccounts(): List<SshAccount> = sshAccounts.accounts()

    suspend fun generateSshAccount(
        label: String,
        onStatus: (String) -> Unit = {},
    ): SshAccount = sshAccounts.generate(label, onStatus)

    fun removeSshAccount(id: String) {
        sshAccounts.remove(id)
    }
    suspend fun state(): GitState {
        val check = run("git rev-parse --is-inside-work-tree", 20_000)
        if (check.exitCode != 0) {
            return GitState(
                error = if (check.output.contains("not a git repository", ignoreCase = true)) {
                    null
                } else {
                    check.output.trim().takeIf { it.isNotBlank() }
                },
            )
        }
        val status = run(
            "git status --porcelain=v1 -z --branch --untracked-files=all",
            30_000,
        )
        if (status.exitCode != 0) {
            return GitState(isRepository = true, error = status.output.trim())
        }
        val parsed = GitStatusParser.parse(status.output)
        val untracked = readUntrackedChanges()
        val fallbackStaged = if (parsed.staged.isEmpty() && parsed.changes.isEmpty()) {
            readDiffChanges(staged = true)
        } else {
            emptyList()
        }
        val fallbackUnstaged = if (parsed.staged.isEmpty() && parsed.changes.isEmpty()) {
            readDiffChanges(staged = false)
        } else {
            emptyList()
        }
        val stagedChanges = (parsed.staged + fallbackStaged)
            .distinctBy { it.path }
        val workingChanges = (parsed.changes + fallbackUnstaged + untracked)
            .distinctBy { it.path }
        val remoteNames = run("git remote", 20_000)
            .takeIf { it.exitCode == 0 }
            ?.output
            ?.lineSequence()
            ?.filter { it.isNotBlank() }
            ?.toSet()
            .orEmpty()
        val log = run(
            "git -c color.ui=false log --all --graph --decorate=short -n 80 " +
                "--date=${shellQuote("format:%m-%d %H:%M")} " +
                "--pretty=format:%x1e%H%x1f%h%x1f%an%x1f%ad%x1f%D%x1f%s",
            30_000,
        )
        val history = if (log.exitCode == 0) {
            GitHistoryParser.parse(log.output, remoteNames)
        } else {
            emptyList()
        }
        val commits = history.mapNotNull { it.commit }
        val branchResult = run(
            "git branch --no-color --format=${shellQuote("%(refname:short)")}",
            20_000,
        )
        val branches = if (branchResult.exitCode == 0) {
            branchResult.output.lineSequence().filter { it.isNotBlank() }.sorted().toList()
        } else {
            listOf(parsed.branch)
        }
        return GitState(
            isRepository = true,
            branch = parsed.branch,
            hasUpstream = parsed.hasUpstream,
            upstream = parsed.upstream,
            ahead = parsed.ahead,
            behind = parsed.behind,
            staged = stagedChanges,
            changes = workingChanges,
            commits = commits,
            history = history,
            branches = branches,
        )
    }

    private suspend fun readUntrackedChanges(): List<GitChange> {
        val result = run(
            "git -c core.quotePath=false ls-files --others --exclude-standard -z",
            30_000,
        )
        if (result.exitCode != 0) return emptyList()
        return result.output
            .split('\u0000')
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .map { GitChange(it, "U", staged = false, untracked = true) }
    }

    private suspend fun readDiffChanges(staged: Boolean): List<GitChange> {
        val cached = if (staged) "--cached " else ""
        val result = run(
            "git -c core.quotePath=false diff $cached--name-status -z --",
            30_000,
        )
        if (result.exitCode != 0) return emptyList()
        return GitNameStatusParser.parse(result.output, staged)
    }

    /** Minimal read-only snapshot for review; no history scan or optional index refresh. */
    suspend fun reviewChanges(): List<GitChange> {
        val result = run("git --no-optional-locks -c core.fsmonitor=false status --porcelain=v1 -z --untracked-files=all", 30_000)
        require(result.exitCode == 0 && !result.timedOut) {
            result.output.ifBlank { result.error ?: "无法读取 Git 改动" }
        }
        val parsed = GitStatusParser.parse(result.output)
        return parsed.staged + parsed.changes
    }

    suspend fun diff(change: GitChange): String {
        val path = shellQuote(change.path)
        val command = when {
            change.untracked ->
                "git -c core.fsmonitor=false diff --no-ext-diff --no-textconv --no-color --no-index -- /dev/null $path"
            change.staged ->
                "git -c core.fsmonitor=false diff --no-ext-diff --no-textconv --cached --no-color -- $path"
            else ->
                "git -c core.fsmonitor=false diff --no-ext-diff --no-textconv --no-color -- $path"
        }
        val result = run(command, 30_000)
        require(result.exitCode in 0..1 && !result.timedOut) {
            result.output.ifBlank { result.error ?: "无法读取 Git diff" }
        }
        val body = result.output.take(500_000).ifBlank { "(没有可显示的差异)" }
        return if (change.untracked) {
            "未跟踪文件：${change.path}\n\n$body"
        } else {
            body
        }
    }

    suspend fun commitDetail(hash: String): GitCommitDetail {
        require(hash.matches(Regex("[0-9a-fA-F]{4,64}"))) { "提交 Hash 无效" }
        val metadata = run(
            "git show -s --format=%H%x1f%an%x1f%ae%x1f%aI%x1f%s%x1f%b $hash",
            30_000,
        )
        check(metadata.exitCode == 0) {
            metadata.output.ifBlank { metadata.error ?: "无法读取提交信息" }
        }
        val parts = metadata.output.trimEnd().split('\u001f', limit = 6)
        require(parts.size >= 5) { "提交信息格式异常" }
        val changesResult = run(
            "git diff-tree --root --no-commit-id --name-status -r -z $hash",
            30_000,
        )
        val changes = if (changesResult.exitCode == 0) {
            GitNameStatusParser.parse(changesResult.output, staged = false)
        } else {
            emptyList()
        }
        val diffResult = run(
            "git show --format= --no-color --no-ext-diff --find-renames $hash",
            60_000,
        )
        return GitCommitDetail(
            hash = parts[0],
            author = parts[1],
            email = parts[2],
            date = parts[3],
            subject = parts[4],
            body = parts.getOrElse(5) { "" }.trim(),
            changes = changes,
            diff = if (diffResult.exitCode in 0..1) {
                diffResult.output.ifBlank { "(没有可显示的差异)" }.take(500_000)
            } else {
                diffResult.output.take(20_000).ifBlank {
                    diffResult.error ?: "无法读取提交差异"
                }
            },
        )
    }

    suspend fun init(): GitOperationResult =
        operation("git init", "Git 仓库已初始化")

    suspend fun stage(change: GitChange): GitOperationResult =
        operation("git add -- ${shellQuote(change.path)}", "已暂存 ${change.path}")

    suspend fun stageAll(): GitOperationResult =
        operation("git add -A", "所有改动已暂存")

    suspend fun unstage(change: GitChange): GitOperationResult =
        operation("git restore --staged -- ${shellQuote(change.path)}", "已取消暂存 ${change.path}")

    /**
     * Discards local modifications for [change]: tracked files are restored from HEAD,
     * untracked files are deleted. Renames also restore the original path.
     */
    suspend fun discard(change: GitChange): GitOperationResult {
        val quoted = quoteAll(rawPaths(change))
        return when {
            change.untracked -> operation(
                "git clean -f -d -- $quoted",
                "已删除未跟踪的 ${change.path}",
            )
            hasHead() -> operation(
                "git restore --source=HEAD --staged --worktree -- $quoted",
                "已撤销 ${change.path} 的改动",
            )
            else -> operation(
                "git rm -q -f -- $quoted",
                "已撤销 ${change.path} 的改动",
            )
        }
    }

    suspend fun discardAll(changes: List<GitChange>): GitOperationResult {
        if (changes.isEmpty()) return GitOperationResult(false, "没有需要撤销的改动")
        val tracked = changes.filterNot { it.untracked }.flatMap { rawPaths(it) }.distinct()
        val untracked = changes.filter { it.untracked }.flatMap { rawPaths(it) }.distinct()
        if (tracked.isNotEmpty()) {
            val command = if (hasHead()) {
                "git restore --source=HEAD --staged --worktree -- " + quoteAll(tracked)
            } else {
                "git rm -q -f -- " + quoteAll(tracked)
            }
            val result = run(command, 120_000)
            if (result.exitCode != 0) {
                return GitOperationResult(
                    false,
                    result.output.trim().ifBlank { result.error ?: "无法撤销改动" },
                )
            }
        }
        if (untracked.isNotEmpty()) {
            val result = run("git clean -f -d -- " + quoteAll(untracked), 120_000)
            if (result.exitCode != 0) {
                return GitOperationResult(
                    false,
                    result.output.trim().ifBlank { result.error ?: "无法删除未跟踪文件" },
                )
            }
        }
        return GitOperationResult(true, "已撤销 ${changes.size} 个文件的改动")
    }

    private fun rawPaths(change: GitChange): List<String> = buildList {
        add(change.path)
        change.originalPath
            ?.takeIf { it.isNotBlank() && it != change.path }
            ?.let { add(it) }
    }

    private fun quoteAll(paths: List<String>): String =
        paths.joinToString(" ") { shellQuote(it) }

    private suspend fun hasHead(): Boolean =
        run("git rev-parse --verify --quiet HEAD", 20_000).exitCode == 0

    suspend fun commit(message: String): GitOperationResult {
        require(message.isNotBlank()) { "提交说明不能为空" }
        return operation(
            "git -c user.name=Pocket\\ Agent -c user.email=pocket-agent@localhost " +
                "commit -m ${shellQuote(message.trim())}",
            "提交成功",
            120_000,
        )
    }

    suspend fun switchBranch(branch: String, create: Boolean): GitOperationResult {
        require(branch.isNotBlank()) { "分支名不能为空" }
        val command = if (create) {
            "git switch -c ${shellQuote(branch.trim())}"
        } else {
            "git switch ${shellQuote(branch.trim())}"
        }
        return operation(command, if (create) "已创建并切换分支" else "已切换分支")
    }

    suspend fun pull(): GitOperationResult {
        val remote = remoteName() ?: return GitOperationResult(
            false,
            "当前仓库没有配置远程地址，请先添加 origin",
        )
        val url = remoteUrl(remote)
        val env = credentials.environmentFor(url)
        val upstream = run(
            "git rev-parse --abbrev-ref --symbolic-full-name '@{u}'",
            20_000,
            env,
        )
        if (upstream.exitCode == 0) {
            return operation("git pull --ff-only", "拉取完成", 180_000, env)
        }

        val fetch = run("git fetch ${shellQuote(remote)}", 180_000, env)
        if (fetch.exitCode != 0) {
            return GitOperationResult(
                false,
                fetch.output.trim().ifBlank { fetch.error ?: "无法从远程仓库拉取" },
            )
        }
        val currentBranch = currentBranch()
        val remoteHead = run(
            "git ls-remote --symref ${shellQuote(remote)} HEAD",
            60_000,
            env,
        ).output
        val defaultBranch = Regex("""ref:\s+refs/heads/(\S+)\s+HEAD""")
            .find(remoteHead)
            ?.groupValues
            ?.get(1)
        val targetBranch = listOfNotNull(defaultBranch, currentBranch, "main", "master")
            .distinct()
            .firstOrNull { candidate ->
                run(
                    "git show-ref --verify --quiet " +
                        "refs/remotes/${shellQuote(remote)}/${shellQuote(candidate)}",
                    20_000,
                    env,
                ).exitCode == 0
            }
            ?: return GitOperationResult(
                false,
                "无法确定远程默认分支，请手动设置 upstream",
            )

        val pull = operation(
            "git pull --ff-only ${shellQuote(remote)} ${shellQuote(targetBranch)}",
            "拉取完成",
            180_000,
            env,
        )
        if (pull.success) {
            run(
                "git branch --set-upstream-to=" +
                    "${shellQuote("$remote/$targetBranch")} ${shellQuote(currentBranch)}",
                30_000,
                env,
            )
        }
        return pull
    }

    suspend fun push(): GitOperationResult {
        val remote = remoteName() ?: return GitOperationResult(
            false,
            "当前仓库没有配置远程地址，请先添加 origin",
        )
        val url = remoteUrl(remote)
        val env = credentials.environmentFor(url)
        val upstream = run(
            "git rev-parse --abbrev-ref --symbolic-full-name '@{u}'",
            20_000,
            env,
        )
        return if (upstream.exitCode == 0) {
            operation("git push", "推送完成", 180_000, env)
        } else {
            val branch = currentBranch()
            operation(
                "git push -u ${shellQuote(remote)} ${shellQuote(branch)}",
                "推送完成，并已设置 upstream",
                180_000,
                env,
            )
        }
    }

    suspend fun remoteBranches(url: String): GitRemoteBranches {
        validateCloneUrl(url)
        val result = run(
            "git ls-remote --symref -- ${shellQuote(url.trim())} HEAD 'refs/heads/*'",
            60_000,
            credentials.environmentFor(url),
        )
        check(result.exitCode == 0 && !result.timedOut) {
            result.output.trim().ifBlank { result.error ?: "读取远程分支失败" }
        }
        return GitRemoteBranchParser.parse(result.output).also {
            check(it.names.isNotEmpty()) { "远程仓库暂无可克隆的分支（可能是空仓库）" }
        }
    }

    suspend fun clone(
        url: String,
        folder: String,
        username: String,
        token: String,
        sshAccountId: String?,
        branch: String? = null,
    ): GitOperationResult {
        val effectiveUrl = if (sshAccountId != null) {
            sshAccounts.remoteUrlFor(url, sshAccountId)
        } else {
            validateCloneUrl(url)
            url.trim()
        }
        require(folder.isNotBlank()) { "目标目录不能为空" }
        val target = File(workspace.root, folder).canonicalFile
        require(target.path.startsWith(workspace.root.canonicalPath + File.separator)) {
            "目标目录必须位于工作区内"
        }
        if (sshAccountId == null) credentials.save(url, username, token)
        return operation(
            "git clone " +
                (branch?.takeIf { it.isNotBlank() }?.let {
                    "--branch ${shellQuote(it)} "
                } ?: "") + "-- ${shellQuote(effectiveUrl)} " +
                shellQuote(target.absolutePath),
            "仓库已克隆到 ${target.absolutePath}",
            10 * 60_000L,
            if (sshAccountId == null) credentials.environmentFor(url) else emptyMap(),
        )
    }

    private suspend fun operation(
        command: String,
        successMessage: String,
        timeoutMs: Long = 60_000,
        extraEnv: Map<String, String> = emptyMap(),
    ): GitOperationResult {
        val result = run(command, timeoutMs, extraEnv)
        return if (result.exitCode == 0 && !result.timedOut) {
            GitOperationResult(true, successMessage)
        } else {
            GitOperationResult(
                false,
                result.output.trim().ifBlank { result.error ?: "Git 操作失败" },
            )
        }
    }

    private suspend fun run(
        command: String,
        timeoutMs: Long,
        extraEnv: Map<String, String> = emptyMap(),
    ): dev.pocketagent.runtime.CommandResult {
        return commandRunner.run(
        command = command,
        workingDir = workspace.root,
        timeoutMs = timeoutMs,
        extraEnv = extraEnv + mapOf(
            "GIT_TERMINAL_PROMPT" to "0",
            "GIT_SSH" to sshWrapper.absolutePath,
            "POCKET_SSH_PATH" to sshBinary.absolutePath,
            "POCKET_SSH_CONFIG" to sshConfig.absolutePath,
            "POCKET_SSH_KNOWN_HOSTS" to sshKnownHosts.absolutePath,
            "GIT_CONFIG_SYSTEM" to "/dev/null",
            "GIT_CONFIG_COUNT" to "3",
            "GIT_CONFIG_KEY_0" to "safe.directory",
            "GIT_CONFIG_VALUE_0" to "*",
            "GIT_CONFIG_KEY_1" to "core.quotePath",
            "GIT_CONFIG_VALUE_1" to "false",
            "GIT_CONFIG_KEY_2" to "maintenance.auto",
            "GIT_CONFIG_VALUE_2" to "false",
        ),
        )
    }

    private suspend fun remoteName(): String? {
        val names = run("git remote", 20_000).output.lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .toList()
        return "origin".takeIf { it in names } ?: names.firstOrNull()
    }

    private suspend fun remoteUrl(remote: String): String =
        run(
            "git remote get-url ${shellQuote(remote)}",
            20_000,
        ).output.trim()

    private suspend fun currentBranch(): String =
        run("git rev-parse --abbrev-ref HEAD", 20_000).output.trim()
            .takeIf { it.isNotBlank() && it != "HEAD" }
            ?: "master"

    private fun validateCloneUrl(url: String) {
        require(url.isNotBlank()) { "仓库地址不能为空" }
        if (url.startsWith("git@") || url.startsWith("ssh://")) return
        val uri = runCatching { URI(url.trim()) }
            .getOrElse { throw IllegalArgumentException("仓库 URL 格式无效") }
        require(uri.scheme == "https" || uri.scheme == "http") {
            "仅支持 HTTP(S)、SSH 或 git@host:owner/repo 格式"
        }
        require(!uri.host.isNullOrBlank()) { "仓库 URL 缺少域名" }
        val path = uri.path.orEmpty().trim('/')
        require(path.contains('/')) {
            "仓库 URL 必须包含 owner/repo，例如 https://github.com/user/project.git"
        }
    }

    private fun label(status: Char): String = when (status) {
        'M' -> "M"
        'A' -> "A"
        'D' -> "D"
        'R' -> "R"
        'C' -> "C"
        'U' -> "!"
        else -> status.toString()
    }

    private fun shellQuote(value: String): String =
        "'" + value.replace("'", "'\"'\"'") + "'"
}
