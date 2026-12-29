package io.jmix.cli.env

import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.util.concurrent.TimeUnit

/** Puts a new project into a Git repository of its own and stages its files. A failure is only a warning. */
internal class GitSetup(private val onWarning: (String) -> Unit, private val onStatus: (String) -> Unit) {

    fun initRepository(projectDir: Path) {
        try {
            if (generateSequence(projectDir.toRealPath()) { it.parent }
                    .any { Files.exists(it.resolve(".git"), NOFOLLOW_LINKS) }
            ) {
                onWarning("Skipping Git setup because $projectDir is inside an existing Git repository.")
                return
            }
            if (listOf("GIT_DIR", "GIT_WORK_TREE", "GIT_INDEX_FILE", "GIT_COMMON_DIR", "GIT_OBJECT_DIRECTORY")
                    .any { !System.getenv(it).isNullOrEmpty() }
            ) {
                onWarning("Skipping Git setup because the environment overrides the repository location.")
                return
            }
            onStatus("Initializing the Git repository")
            for (command in listOf(listOf("git", "init"), listOf("git", "add", "--all"))) {
                val process = ProcessBuilder(command)
                    .directory(projectDir.toFile())
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start()
                if (!process.waitFor(30, TimeUnit.SECONDS)) {
                    process.destroyForcibly()
                    onWarning("Git command timed out in $projectDir: ${command.joinToString(" ")}")
                    return
                }
                if (process.exitValue() != 0) {
                    onWarning("Git command failed in $projectDir: ${command.joinToString(" ")}")
                    return
                }
            }
        } catch (e: Exception) {
            onWarning("Failed to prepare git repository in $projectDir: ${e.message}")
        }
    }
}
