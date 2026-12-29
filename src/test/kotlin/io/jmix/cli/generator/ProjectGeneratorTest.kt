package io.jmix.cli.generator

import io.jmix.cli.env.EnvironmentCheck
import io.jmix.cli.addon.AddonCatalog
import io.jmix.cli.addon.CATALOG_JSON
import io.jmix.cli.addon.AddonProjectProfile
import io.jmix.cli.template.TemplateMetadata
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermission
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assumptions
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class ProjectGeneratorTest {

    @TempDir
    lateinit var tempDir: Path

    private fun writeTemplate(root: Path, relativePath: String, content: String) {
        val file = root.resolve(relativePath)
        Files.createDirectories(file.parent)
        Files.writeString(file, content)
    }

    private fun buildFixtureTemplate(): Path {
        val root = tempDir.resolve("template")
        writeTemplate(root, "template.json", """{"version":1,"name":"Fixture","order":1}""")
        writeTemplate(
            root, ".globals",
            "<%\nglobals[\"userTable\"] = (project_idPrefix == null || project_idPrefix.isEmpty()) " +
                "? \"USER_\" : project_idPrefix.toUpperCase() + \"_USER\"\n%>",
        )
        writeTemplate(root, "settings.gradle", "rootProject.name = '\${project_name}'\n")
        writeTemplate(root, "\${gitignore}", ".gradle\nbuild\n")
        writeTemplate(
            root,
            "src/main/java/\${project_rootPath}/\${project_classPrefix}App.java",
            "package \${project_rootPackage};\nclass \${project_classPrefix}App {} // table \${userTable}\n",
        )
        writeTemplate(
            root,
            "src/main/resources/\${project_rootPath}/messages_\${current_locale.code}.properties",
            "app.title=\${project_projectPrintableName}\n",
        )
        // Skip-list file: content must be copied verbatim, path still rendered.
        writeTemplate(root, "gradlew", "#!/bin/sh\r\necho \${not_a_binding}\r\n")
        return root
    }

    private fun generate(
        locales: List<JmixLocale> = listOf(JmixLocale("en", "English", true)),
        createGitRepository: Boolean = false,
        onStatus: (String) -> Unit = {},
        onWarning: (String) -> Unit = {},
        overwriteExisting: Boolean = true,
        installToolkit: (Path) -> Unit = {},
    ): Path {
        val target = tempDir.resolve("out")
        val info = ProjectCreationInfo(
            name = "jmix-project",
            targetDir = target,
            rootPackage = "com.company.jmixproject",
            projectId = "shp",
            locales = locales,
            jmixVersion = "3.0.1",
            templateMetadata = TemplateMetadata(),
            createGitRepository = createGitRepository,
        )
        ProjectGenerator(onWarning, onStatus).generate(buildFixtureTemplate(), info, overwriteExisting) {
            installToolkit(target)
        }
        return target
    }

    @Test
    fun `renders a complete project with Studio bindings locales and executable wrapper`() {
        val phases = mutableListOf<String>()
        val target = generate(listOf(JmixLocale("en", "English", true), JmixLocale("de", "German")), onStatus = phases::add)

        assertEquals(listOf("Rendering the project files"), phases)
        assertEquals("rootProject.name = 'jmix-project'\n", Files.readString(target.resolve("settings.gradle")))
        val app = Files.readString(target.resolve("src/main/java/com/company/jmixproject/JmixProjectApp.java"))
        assertEquals("package com.company.jmixproject;\nclass JmixProjectApp {} // table SHP_USER\n", app)
        assertTrue(Files.exists(target.resolve(".gitignore")))
        assertFalse(Files.exists(target.resolve("\${gitignore}")))
        assertFalse(Files.exists(target.resolve("template.json")))
        assertFalse(Files.exists(target.resolve(".globals")))

        val dir = target.resolve("src/main/resources/com/company/jmixproject")
        assertEquals("app.title=Jmix Project\n", Files.readString(dir.resolve("messages_en.properties")))
        assertEquals("app.title=Jmix Project\n", Files.readString(dir.resolve("messages_de.properties")))

        val gradlew = target.resolve("gradlew")
        // Content NOT rendered (unknown binding untouched), but CRLF normalized to LF.
        assertEquals("#!/bin/sh\necho \${not_a_binding}\n", Files.readString(gradlew))
        if (isPosix(gradlew)) {
            assertTrue(PosixFilePermission.OWNER_EXECUTE in Files.getPosixFilePermissions(gradlew))
        }
    }

    @Test
    fun `git repository stages generated files and toolkit files together`() {
        Assumptions.assumeTrue(EnvironmentCheck.isGitAvailable())
        val phases = mutableListOf<String>()
        val target = generate(createGitRepository = true, onStatus = phases::add) { projectDir ->
            assertTrue(Files.isRegularFile(projectDir.resolve("settings.gradle")))
            assertFalse(Files.exists(projectDir.resolve(".git")))
            phases.add("Installing the Agent Toolkit")
            writeTemplate(projectDir, "AGENTS.md", "Project guidelines\n")
            writeTemplate(projectDir, ".agents/skills/jmix/SKILL.md", "Jmix skill\n")
        }
        assertEquals(listOf("Rendering the project files", "Installing the Agent Toolkit", "Initializing the Git repository"), phases)

        val process = ProcessBuilder("git", "diff", "--cached", "--name-only")
            .directory(target.toFile())
            .redirectErrorStream(true)
            .start()
        val staged = process.inputStream.bufferedReader().readLines().toSet()
        assertEquals(0, process.waitFor())

        val generated = Files.walk(target).use { files ->
            files.filter { Files.isRegularFile(it) && !it.startsWith(target.resolve(".git")) }
                .map { target.relativize(it).toString().replace('\\', '/') }
                .toList()
                .toSet()
        }
        assertEquals(generated, staged)
    }

    @Test
    fun `generation into an existing repository preserves its index`() {
        Assumptions.assumeTrue(EnvironmentCheck.isGitAvailable())
        val target = Files.createDirectories(tempDir.resolve("out"))
        git(target, "init", "--quiet")
        val notes = target.resolve("notes.txt")
        Files.writeString(notes, "staged\n")
        git(target, "add", "notes.txt")
        Files.writeString(notes, "edited\n")
        val warnings = mutableListOf<String>()

        generate(createGitRepository = true, onWarning = warnings::add)

        assertEquals("staged\n", git(target, "show", ":notes.txt"))
        assertEquals("edited\n", Files.readString(notes))
        assertEquals("notes.txt\n", git(target, "diff", "--cached", "--name-only"))
        assertTrue(warnings.any { it.contains("Skipping Git setup") })
        assertTrue(Files.isRegularFile(target.resolve("settings.gradle")))
    }

    @Test
    fun `generation inside a Git work tree skips nested Git setup`() {
        Assumptions.assumeTrue(EnvironmentCheck.isGitAvailable())
        git(tempDir, "init", "--quiet")
        val warnings = mutableListOf<String>()

        val target = generate(createGitRepository = true, onWarning = warnings::add)

        assertFalse(Files.exists(target.resolve(".git")))
        assertEquals("", git(tempDir, "diff", "--cached", "--name-only"))
        assertTrue(warnings.any { it.contains("inside an existing Git repository") })
    }

    @Test
    fun `generation rechecks a destination before writing when overwrite is not approved`() {
        val target = Files.createDirectories(tempDir.resolve("out"))
        val settings = Files.writeString(target.resolve("settings.gradle"), "original\n")

        val error = assertThrows(IOException::class.java) { generate(overwriteExisting = false) }

        assertTrue(error.message.orEmpty().contains("not empty"))
        assertEquals("original\n", Files.readString(settings))
        assertFalse(Files.exists(target.resolve("src")))
    }

    @Test
    fun `add-ons without a source of their metadata fail before writing`() {
        val target = tempDir.resolve("out")
        val info = ProjectCreationInfo(
            name = "jmix-project", targetDir = target, rootPackage = "com.company.jmixproject", jmixVersion = "3.0.1",
            templateMetadata = TemplateMetadata(),
            addons = AddonCatalog.parse(CATALOG_JSON)
                .select(listOf("sample"), "3.0.1", AddonProjectProfile("build.gradle", emptySet())),
        )

        val failure = assertThrows(IOException::class.java) { ProjectGenerator({}, {}).generate(buildFixtureTemplate(), info) }

        assertEquals("Installing add-ons requires a source of their metadata.", failure.message)
        assertFalse(Files.exists(target))
    }

    @Test
    fun `output validation requires paths within the destination`() {
        val target = tempDir.resolve("out")
        val output = target.resolve("src/Example.java")

        assertEquals(output, checkedProjectOutput(target, output))
        assertThrows(IOException::class.java) { checkedProjectOutput(target, tempDir.resolve("another-project")) }
    }

    @Test
    fun `output validation rejects linked directories even inside the destination`() {
        Assumptions.assumeTrue(isPosix(tempDir))
        val target = Files.createDirectories(tempDir.resolve("out"))
        val actual = Files.createDirectory(target.resolve("source"))
        val link = Files.createSymbolicLink(target.resolve("src"), actual)

        assertThrows(IOException::class.java) { checkedProjectOutput(target, link.resolve("Example.java")) }
    }

    @Test
    fun `toolkit files are generated when Git is disabled`() {
        val target = generate { projectDir -> writeTemplate(projectDir, "AGENTS.md", "Project guidelines\n") }

        assertTrue(Files.isRegularFile(target.resolve("AGENTS.md")))
        assertFalse(Files.exists(target.resolve(".git")))
    }

    @Test
    fun `generation fails when files cannot be written`() {
        // The read-only trap needs POSIX permissions; on Windows a read-only
        // directory does not prevent file creation.
        Assumptions.assumeTrue(isPosix(tempDir))
        val target = tempDir.resolve("readonly-out")
        Files.createDirectories(target)
        Files.setPosixFilePermissions(
            target,
            java.nio.file.attribute.PosixFilePermissions.fromString("r-xr-xr-x"),
        )
        val info = ProjectCreationInfo(
            name = "jmix-project",
            targetDir = target,
            rootPackage = "com.company.jmixproject",
            jmixVersion = "3.0.1",
            templateMetadata = TemplateMetadata(),
            createGitRepository = false,
        )
        try {
            org.junit.jupiter.api.Assertions.assertThrows(java.io.IOException::class.java) {
                ProjectGenerator(onWarning = {}).generate(buildFixtureTemplate(), info)
            }
        } finally {
            Files.setPosixFilePermissions(
                target,
                java.nio.file.attribute.PosixFilePermissions.fromString("rwxr-xr-x"),
            )
        }
    }

    private fun isPosix(path: Path): Boolean =
        "posix" in path.fileSystem.supportedFileAttributeViews()

    private fun git(projectDir: Path, vararg args: String): String {
        val process = ProcessBuilder(listOf("git") + args)
            .directory(projectDir.toFile())
            .redirectErrorStream(true)
            .start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        assertEquals(0, process.waitFor(), output)
        return output
    }
}
