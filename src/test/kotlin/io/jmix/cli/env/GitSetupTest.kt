package io.jmix.cli.env

import java.nio.file.Files
import java.nio.file.Path
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class GitSetupTest {

    @TempDir
    lateinit var tempDir: Path

    private val warnings = mutableListOf<String>()
    private val phases = mutableListOf<String>()

    @BeforeEach
    fun requireGit() = assumeTrue(EnvironmentCheck.isGitAvailable())

    @Test
    fun `a new project gets a repository with all its files staged`() {
        Files.writeString(tempDir.resolve("settings.gradle"), "")
        Files.writeString(Files.createDirectory(tempDir.resolve("src")).resolve("App.java"), "")

        GitSetup(warnings::add, phases::add).initRepository(tempDir)

        assertEquals("settings.gradle\nsrc/App.java\n", git(tempDir, "diff", "--cached", "--name-only"))
        assertEquals(listOf("Initializing the Git repository"), phases)
        assertTrue(warnings.isEmpty(), warnings.toString())
    }

    @Test
    fun `generation inside a Git work tree skips nested Git setup`() {
        git(tempDir, "init", "--quiet")
        val project = Files.createDirectory(tempDir.resolve("out"))
        Files.writeString(project.resolve("settings.gradle"), "")

        GitSetup(warnings::add, phases::add).initRepository(project)

        assertFalse(Files.exists(project.resolve(".git")))
        assertEquals("", git(tempDir, "diff", "--cached", "--name-only"))
        assertTrue(warnings.single().contains("inside an existing Git repository"))
    }

    @Test
    fun `a failure is a warning`() {
        GitSetup(warnings::add, phases::add).initRepository(tempDir.resolve("missing"))

        assertTrue(warnings.single().startsWith("Failed to prepare git repository in "), warnings.toString())
    }
}

/** Runs Git in [folder] and returns its output. */
internal fun git(folder: Path, vararg args: String): String {
    val process = ProcessBuilder(listOf("git") + args).directory(folder.toFile()).redirectErrorStream(true).start()
    val output = process.inputStream.bufferedReader().use { it.readText() }
    assertEquals(0, process.waitFor(), output)
    return output
}
