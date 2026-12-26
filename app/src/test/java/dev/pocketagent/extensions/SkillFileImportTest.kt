package dev.pocketagent.extensions

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream
import org.apache.commons.compress.archivers.zip.UnixStat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SkillFileImportTest {
    @get:Rule val temporary = TemporaryFolder()
    private val manifest = "---\nname: build-check\ndescription: >-\n  Check builds.\nlicense: MIT\n---\n\n# Steps\n"

    @Test fun standaloneManifestKeepsMetadata() {
        val stage = temporary.newFolder()
        val skill = stageSkillFile("SKILL.md", ("\uFEFF" + manifest.replace("\n", "\r\n")).byteInputStream(), stage)
        assertEquals("build-check", skill.name)
        assertEquals("Check builds.", skill.description)
        assertEquals("MIT", skill.license)
        assertEquals("# Steps", skill.content)
    }

    @Test fun nestedZipKeepsReferencesAndLicensesWithoutExecutingScripts() {
        val stage = temporary.newFolder()
        val root = "repo-main/skills/build-check"
        val bundle = zip("$root/SKILL.md" to manifest, "$root/references/guide.md" to "guide",
            "$root/scripts/check.sh" to "touch ran", "repo-main/LICENSE" to "license", "repo-main/unrelated.txt" to "unused")
        stageSkillFile("skills.zip", bundle.inputStream(), stage)
        assertEquals(manifest, File(stage, "SKILL.md").readText())
        assertEquals("guide", File(stage, "references/guide.md").readText())
        assertEquals("license", File(stage, "SOURCE-LICENSE").readText())
        assertFalse(File(stage, "scripts/check.sh").canExecute())
        assertFalse(File(stage, "unrelated.txt").exists())
    }

    @Test fun rootManifestWorksAndMultiSkillArchiveIsExplicitlyRejected() {
        stageSkillFile("one.zip", zip("SKILL.md" to manifest).inputStream(), temporary.newFolder())
        rejectZip("a/SKILL.md" to manifest, "b/SKILL.md" to manifest)
        rejectZip("guide.md" to "no skill")
    }

    @Test fun rejectsUnsafePathsReservedMetadataAndSymlinks() {
        rejectZip("skill/SKILL.md" to manifest, "skill/../escaped" to "bad")
        rejectZip("skill/SKILL.md" to manifest, "/absolute" to "bad")
        rejectZip("skill/SKILL.md" to manifest, "skill/back\\slash" to "bad")
        rejectZip("skill/SKILL.md" to manifest, "skill/.codemate-source.json" to "{}")
        val output = ByteArrayOutputStream()
        ZipArchiveOutputStream(output).use { zip ->
            zip.putArchiveEntry(ZipArchiveEntry("SKILL.md")); zip.write(manifest.toByteArray()); zip.closeArchiveEntry()
            zip.putArchiveEntry(ZipArchiveEntry("link").apply { unixMode = UnixStat.LINK_FLAG or 0x1ff })
            zip.write("target".toByteArray()); zip.closeArchiveEntry()
        }
        assertThrows(IllegalArgumentException::class.java) {
            stageSkillFile("bad.zip", output.toByteArray().inputStream(), temporary.newFolder())
        }
    }

    @Test fun rejectsExcessiveUncompressedSizeAndInvalidManifest() {
        rejectZip("SKILL.md" to manifest, "huge.txt" to "x".repeat(20_000_000))
        rejectZip("SKILL.md" to manifest.replace("build-check", "../escape"))
        rejectZip("SKILL.md" to manifest.replace("# Steps", "x".repeat(64_001)))
    }

    private fun rejectZip(vararg contents: Pair<String, String>) {
        assertThrows(IllegalArgumentException::class.java) {
            stageSkillFile("bad.zip", zip(*contents).inputStream(), temporary.newFolder())
        }
    }

    private fun zip(vararg contents: Pair<String, String>): ByteArray = ByteArrayOutputStream().also { bytes ->
        ZipOutputStream(bytes).use { out ->
            contents.forEach { (path, text) ->
                out.putNextEntry(ZipEntry(path)); out.write(text.toByteArray()); out.closeEntry()
            }
        }
    }.toByteArray()
}
