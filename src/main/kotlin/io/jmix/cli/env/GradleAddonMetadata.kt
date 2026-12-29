package io.jmix.cli.env

import com.google.gson.Gson
import io.jmix.cli.generator.AddonInstaller
import io.jmix.cli.generator.AddonMetadata
import io.jmix.cli.generator.AddonMetadataSource
import io.jmix.cli.generator.Bindings
import io.jmix.cli.generator.ProjectCreationInfo
import io.jmix.cli.generator.checkedProjectOutput
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit

/** Finds the JAR files of the add-ons with the Gradle wrapper of the generated project. */
internal class GradleAddonMetadata(
    private val javaHome: Path,
    private val onStatus: (String) -> Unit,
) : AddonMetadataSource {

    override fun resolve(info: ProjectCreationInfo, moduleDir: Path): AddonMetadata {
        onStatus("Resolving add-on dependencies with the Gradle wrapper (this can take a few minutes)")
        val artifacts = try {
            resolveArtifacts(checkedProjectOutput(info.targetDir, info.projectDir), moduleDir)
        } catch (e: IOException) {
            val credentialsHint = if (info.addons.any { it.addon.commercial }) {
                "\nCommercial add-ons require premium repository access. Set premiumRepoUser and premiumRepoPass in " +
                    "~/.gradle/gradle.properties, or use ORG_GRADLE_PROJECT_premiumRepoUser and " +
                    "ORG_GRADLE_PROJECT_premiumRepoPass. See ${Bindings.PREMIUM_REPOSITORY_DOCS}"
            } else ""
            throw IOException("${e.message}$credentialsHint\nProject generation is incomplete; files remain at ${info.projectDir}. " +
                "Fix the error and regenerate in an empty directory, or use --force to overwrite the generated files.", e)
        }
        return AddonInstaller.readMetadata(artifacts)
    }

    private fun resolveArtifacts(projectDir: Path, moduleDir: Path): List<AddonInstaller.Artifact> {
        val tempDir = Files.createTempDirectory("jmix-addons-")
        val script = tempDir.resolve("metadata.gradle")
        val output = tempDir.resolve("artifacts.json")
        val log = tempDir.resolve("gradle.log")
        try {
            GradleAddonMetadata::class.java.getResourceAsStream("/io/jmix/cli/addon-metadata.gradle")!!.use { Files.copy(it, script) }
            val relative = projectDir.relativize(moduleDir).joinToString(":")
            val modulePath = if (relative.isEmpty()) ":" else ":$relative"
            val task = modulePath.trimEnd(':') + ":jmixCliResolveAddons"
            val command = ProjectLauncher.gradleCommand(task) + listOf("--console=plain", "--init-script", script.toString())
            val builder = ProcessBuilder(command).directory(projectDir.toFile()).redirectErrorStream(true).redirectOutput(log.toFile())
            builder.environment().putAll(mapOf("JAVA_HOME" to javaHome.toString(), "JMIX_CLI_MODULE" to modulePath,
                "JMIX_CLI_METADATA" to output.toString()))
            val process = builder.start()
            if (!process.waitFor(10, TimeUnit.MINUTES)) {
                process.destroyForcibly().waitFor(10, TimeUnit.SECONDS)
                throw IOException("Timed out resolving add-on dependencies. Check the project repositories and retry generation.")
            }
            if (process.exitValue() != 0 || !Files.isRegularFile(output)) {
                val detail = Files.readAllLines(log).takeLast(25).joinToString("\n").take(3000)
                throw IOException("Cannot resolve selected add-ons with the generated Gradle wrapper. " +
                    "Check repository access and JDK configuration.\n$detail")
            }
            return Gson().fromJson(Files.readString(output), Array<AddonInstaller.Artifact>::class.java).toList()
        } finally {
            Files.walk(tempDir).use { paths -> paths.sorted(Comparator.reverseOrder()).forEach(Files::deleteIfExists) }
        }
    }

    companion object {
        fun requireJavaHome(version: String, javaHome: Path?): Path = javaHome
            ?: throw IOException("Installing add-ons requires a development JDK compatible with Jmix $version. " +
                "Install a supported JDK and set JAVA_HOME, or generate without --addons.")
    }
}
