package io.jmix.cli.generator

import io.jmix.cli.addon.AddonCatalog
import io.jmix.cli.addon.AddonCatalogTest
import io.jmix.cli.template.TemplateCatalog
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.fail
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class ProjectRulesTest {

    @TempDir
    lateinit var tempDir: Path

    private lateinit var catalog: TemplateCatalog

    @BeforeEach
    fun openTemplates() {
        val optionalId = """{"name":"projectId","mandatory":false}"""
        catalog = TemplateCatalog(templatesJar(
            "application/template.json" to """{"version":1,"name":"Java","order":0,"params":[$optionalId,{"name":"projectTheme"}]}""",
            "application/build.gradle" to "dependencies { implementation 'io.jmix.core:jmix-core-starter' }",
            "application-kotlin/template.json" to """{"version":1,"name":"Kotlin","order":1,"params":[$optionalId]}""",
            "application-kotlin/src/App.kt" to "",
            "addon/template.json" to """{"version":1,"name":"Add-on","order":2,"addon":true,"params":[{"name":"projectId","mandatory":true}]}""",
            "sample/template.json" to """{"version":1,"name":"Sample","order":3,"params":[
                {"name":"projectId","defaultValue":"smp"},{"name":"rootPackage","defaultValue":"org.sample"}]}""",
        ))
    }

    @AfterEach
    fun closeTemplates() = catalog.close()

    private fun templatesJar(vararg files: Pair<String, String>): Path {
        val jar = Files.createTempFile(tempDir, "templates", ".jar")
        ZipOutputStream(Files.newOutputStream(jar)).use { zip ->
            for ((path, content) in files) {
                zip.putNextEntry(ZipEntry("project/$path"))
                zip.write(content.toByteArray())
            }
        }
        return jar
    }

    private fun resolve(request: ProjectRequest, jmixVersion: String = "3.0.1") =
        ProjectRules(jmixVersion, catalog).resolve(request, tempDir) { AddonCatalog.parse(AddonCatalogTest.CATALOG_JSON) }

    @Test
    fun `a name is enough and the add-on catalog is not loaded`() {
        val info = ProjectRules("3.0.1", catalog).resolve(ProjectRequest("my-shop"), tempDir) { fail("no add-on was chosen") }

        assertEquals("my-shop", info.name)
        assertEquals(tempDir, info.targetDir)
        assertEquals("3.0.1", info.jmixVersion)
        assertEquals("Java", info.templateMetadata.name)
        assertEquals("com.company.myshop", info.rootPackage)
        assertEquals("", info.projectId)
        assertEquals("aura", info.projectTheme)
        assertEquals(listOf(JmixLocale("en", "English", default = true)), info.locales)
        assertEquals(emptyList<Any>(), info.addons)
    }

    @Test
    fun `the template and the Jmix version decide the defaults`() {
        val sample = resolve(ProjectRequest("my-shop", template = "SAMPLE"))
        assertEquals(listOf("org.sample.myshop", "smp", ""), listOf(sample.rootPackage, sample.projectId, sample.projectTheme))

        assertEquals("lumo", resolve(ProjectRequest("my-shop"), jmixVersion = "2.8.3").projectTheme)
        assertEquals("", resolve(ProjectRequest("my-shop"), jmixVersion = "1.7.2").projectTheme)
    }

    @Test
    fun `chosen values reach the project`() {
        val info = resolve(ProjectRequest(
            "my-shop", template = "application", rootPackage = "org.shop", projectId = "shp", theme = "lumo",
            locales = listOf("zh-CN", " de ", ""), addons = listOf("sample"),
        ))

        assertEquals(listOf("org.shop", "shp", "lumo"), listOf(info.rootPackage, info.projectId, info.projectTheme))
        assertEquals(listOf(JmixLocale("zh_CN", "Chinese (China)", default = true), JmixLocale("de", "German")), info.locales)
        assertEquals(listOf("sample"), info.addons.map { it.id })
    }

    @Test
    fun `a refused value names its field`() {
        val refused = listOf(
            ProjectRequest("aux") to "name",
            // An empty field of a form is no choice of the default: null is.
            ProjectRequest("") to "name",
            ProjectRequest("shop", template = "") to "template",
            ProjectRequest("shop", rootPackage = "") to "package",
            ProjectRequest("shop", theme = "") to "theme",
            ProjectRequest("shop", template = "crm") to "template",
            ProjectRequest("shop", rootPackage = "java.util.shop") to "package",
            ProjectRequest("shop", template = "application-kotlin", rootPackage = "com.fun.shop") to "package",
            ProjectRequest("cl-ass") to "package",
            ProjectRequest("shop", template = "addon") to "project-id",
            ProjectRequest("shop", projectId = "too-long") to "project-id",
            ProjectRequest("shop", theme = "dark") to "theme",
            ProjectRequest("shop", template = "application-kotlin", theme = "aura") to "theme",
            ProjectRequest("shop", locales = listOf("en", "/../")) to "locales",
            ProjectRequest("shop", template = "application-kotlin", addons = listOf("sample")) to "addons",
            ProjectRequest("shop", addons = listOf("missing")) to "addons",
        )
        for ((request, field) in refused) {
            val error = assertThrows(InvalidRequest::class.java, { resolve(request) }, request.toString())
            assertEquals(field, error.field, error.message)
            // Only a terminal has options. The add-on errors keep the words of the CLI.
            if (field != "addons") assertFalse(error.message!!.contains("--"), error.message)
        }
    }

    @Test
    fun `an artifact without project templates is not the fault of the request`() {
        TemplateCatalog(templatesJar()).use { empty ->
            val error = assertThrows(IOException::class.java) { ProjectRules("3.0.1", empty).template(null) }

            assertFalse(error is InvalidRequest)
            assertEquals("No project templates found in the templates artifact.", error.message)
        }
    }
}
