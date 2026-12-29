package io.jmix.cli.env

import com.google.gson.Gson
import io.jmix.generator.AddonInstaller
import io.jmix.generator.ProjectCreationInfo
import io.jmix.generator.ProjectGenerator
import io.jmix.generator.addon.AddonCatalog
import io.jmix.generator.addon.AddonProjectProfile
import io.jmix.generator.addon.CATALOG_JSON
import io.jmix.generator.template.TemplateMetadata
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class GradleAddonMetadataTest {

    @TempDir
    lateinit var tempDir: Path

    private val phases = mutableListOf<String>()

    private fun info(target: Path) = ProjectCreationInfo(
        name = "demo", targetDir = target, rootPackage = "com.example.demo",
        jmixVersion = "3.0.1", templateMetadata = TemplateMetadata(),
        addons = AddonCatalog.parse(CATALOG_JSON)
            .select(listOf("paid"), "3.0.1", AddonProjectProfile("build.gradle", emptySet())),
    )

    /** Writes both Gradle wrappers of a project; [commands] are the lines for the shell and for the Windows console. */
    private fun writeWrappers(project: Path, commands: Pair<String, String>) {
        Files.createDirectories(project)
        Files.writeString(project.resolve("gradlew"), "#!/bin/sh\n${commands.first}\n")
        Files.writeString(project.resolve("gradlew.bat"), "@echo off\r\n${commands.second}\r\n")
    }

    @Test
    fun `a completed check with no compatible JDK keeps the add-on installation error`() {
        val error = assertThrows(IOException::class.java) { GradleAddonMetadata.requireJavaHome("3.0.1", null) }
        assertEquals(
            "Installing add-ons requires a development JDK compatible with Jmix 3.0.1. " +
                "Install a supported JDK and set JAVA_HOME, or generate without --addons.",
            error.message,
        )
    }

    @Test
    fun `the JAR files that the wrapper of the project finds are read`() {
        val jar = tempDir.resolve("sample.jar")
        ZipOutputStream(Files.newOutputStream(jar)).use { zip ->
            zip.putNextEntry(ZipEntry("demo/changelog.xml"))
            zip.write("<databaseChangeLog><include file=\"/demo/tables.xml\"/></databaseChangeLog>".toByteArray())
        }
        val project = tempDir.resolve("project")
        writeWrappers(project, "cat artifacts.json > \"\$JMIX_CLI_METADATA\"" to "type artifacts.json > \"%JMIX_CLI_METADATA%\"")
        // No generator runs in this test, so nobody else makes the wrapper executable.
        project.resolve("gradlew").toFile().setExecutable(true)
        val artifact = AddonInstaller.Artifact("demo", "sample", "3.0.1", jar.toString())
        Files.writeString(project.resolve("artifacts.json"), Gson().toJson(listOf(artifact)))

        val metadata = GradleAddonMetadata(tempDir, phases::add).resolve(info(project), project)

        assertTrue(metadata.modules.isEmpty())
        assertEquals(listOf("/demo/tables.xml"), metadata.includes("demo/changelog.xml").map { it.file })
        assertEquals(listOf("Resolving add-on dependencies with the Gradle wrapper (this can take a few minutes)"), phases)
    }

    @Test
    fun `commercial resolution uses the selected build file and JDK before Git staging`() {
        val details = listOf("Unknown property 'premiumRepoUser'", "Received status code 401: Unauthorized",
            "Received status code 403: Forbidden", "Could not resolve host global.repo.jmix.io")
        val template = tempDir.resolve("template")
        writeWrappers(template, "printf '%s\\n' \"\$JAVA_HOME\" \"${details.joinToString("\n")}\"\nexit 1" to
            "echo \"%JAVA_HOME%\"\r\n" + details.joinToString("\r\n") { "echo $it" } + "\r\nexit /b 1")
        Files.writeString(template.resolve("build.gradle"), "repositories {\n" +
            "<% project_additionalRepositories.each { repository -> %>\${repository}\n<% } %>}\n" +
            "dependencies { implementation 'io.jmix.core:jmix-core-starter' }\n")
        val target = tempDir.resolve("failed-project")
        val javaHome = tempDir.resolve("selected JDK")

        val error = assertThrows(IOException::class.java) {
            ProjectGenerator({}, phases::add)
                .generate(template, info(target), addonMetadata = GradleAddonMetadata(javaHome, phases::add))
        }

        val message = error.message!!
        assertTrue(message.contains(javaHome.toString()), message)
        details.forEach { assertTrue(message.contains(it), message) }
        assertTrue(message.contains("premiumRepoUser and premiumRepoPass"), message)
        assertTrue(message.contains("ORG_GRADLE_PROJECT_premiumRepoUser"), message)
        assertTrue(message.contains("https://docs.jmix.io/jmix/studio/subscription.html"), message)
        assertTrue(message.contains("generation is incomplete"), message)
        assertTrue(message.contains("--force"), message)
        assertEquals(listOf("Rendering the project files",
            "Resolving add-on dependencies with the Gradle wrapper (this can take a few minutes)"), phases)
        val build = Files.readString(target.resolve("build.gradle"))
        assertTrue(build.contains("// Commercial Jmix add-ons require a subscription, see " +
            "https://docs.jmix.io/jmix/studio/subscription.html#enterprise-subscription"))
        assertTrue(build.contains("url = 'https://global.repo.jmix.io/repository/premium'"))
        assertTrue(build.contains("username = rootProject['premiumRepoUser']"))
        assertTrue(build.contains("implementation 'demo:paid-starter'"))
        assertFalse(build.contains("demo:paid-starter:"))
    }
}
