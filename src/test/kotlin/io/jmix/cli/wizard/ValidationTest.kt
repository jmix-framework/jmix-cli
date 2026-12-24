package io.jmix.cli.wizard

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ValidationTest {

    @Test
    fun `project name accepts letters digits dash underscore`() {
        assertNull(Validation.validateProjectName("jmix-project"))
        assertNull(Validation.validateProjectName("my_app2"))
        assertNull(Validation.validateProjectName("Untitled"))
    }

    @Test
    fun `project name rejects blank, bad start and java keywords`() {
        assertNotNull(Validation.validateProjectName(""))
        assertNotNull(Validation.validateProjectName("1abc"))
        assertNotNull(Validation.validateProjectName("class"))
        assertNotNull(Validation.validateProjectName("PUBLIC"))
        // Studio's pattern requires at least two characters.
        assertNotNull(Validation.validateProjectName("a"))
    }

    @Test
    fun `root package validation`() {
        assertNull(Validation.validateRootPackage("com.company.jmixproject"))
        assertNull(Validation.validateRootPackage("io.jmix_test"))
        assertNull(Validation.validateRootPackage("com._team2.record"))
        assertNotNull(Validation.validateRootPackage(""))
        assertNotNull(Validation.validateRootPackage("com.Company"))
        assertNotNull(Validation.validateRootPackage("1com.company"))
        assertNotNull(Validation.validateRootPackage("com.1company.demo"))
        assertNotNull(Validation.validateRootPackage("com.1company"))
        assertNotNull(Validation.validateRootPackage("com.class.demo"))
        assertNotNull(Validation.validateRootPackage("com.company.class"))
        assertNotNull(Validation.validateRootPackage("com.true.demo"))
        assertNotNull(Validation.validateRootPackage("com._.demo"))
        assertNotNull(Validation.validateRootPackage("com..demo"))
        assertNotNull(Validation.validateRootPackage(".com.demo"))
        assertNotNull(Validation.validateRootPackage("com.demo."))
    }

    @Test
    fun `project id validation`() {
        assertNull(Validation.validateProjectId("", mandatory = false))
        assertNotNull(Validation.validateProjectId("", mandatory = true))
        assertNull(Validation.validateProjectId("shp", mandatory = true))
        assertNotNull(Validation.validateProjectId("toolong12", mandatory = false))
        assertNotNull(Validation.validateProjectId("1ab", mandatory = false))
        // Studio's pattern requires at least two characters for a non-empty id.
        assertNotNull(Validation.validateProjectId("a", mandatory = false))
    }

    @Test
    fun `project name and id reject the symbols between Z and a`() {
        for (symbol in "[\\]^`") {
            assertNotNull(Validation.validateProjectName("Shop$symbol"), "name with $symbol")
            assertNotNull(Validation.validateProjectId("ab$symbol", mandatory = false), "id with $symbol")
        }
        assertNotNull(Validation.validateProjectName("Shop\\u0022"))
        assertNotNull(Validation.validateProjectName("_app"))
        assertNotNull(Validation.validateProjectId("a_b", mandatory = false))
        assertNotNull(Validation.validateProjectId("[]", mandatory = false))
    }

    @Test
    fun `project name and root package have a length limit`() {
        assertNull(Validation.validateProjectName("a".repeat(64)))
        assertNotNull(Validation.validateProjectName("a".repeat(65)))
        assertNull(Validation.validateRootPackage("com." + "a".repeat(124)))
        assertNotNull(Validation.validateRootPackage("com." + "a".repeat(125)))
    }

    @Test
    fun `names reserved by Windows are rejected`() {
        for (name in listOf("aux", "CON", "nul", "Prn", "com1", "LPT9")) {
            assertNotNull(Validation.validateProjectName(name), "name $name")
            assertNotNull(Validation.validateProjectId(name, mandatory = false), "id $name")
            assertNotNull(Validation.validateRootPackage("com.${name.lowercase()}.shop"), "package with $name")
        }
        for (name in listOf("com", "com10", "console", "aux-app")) {
            assertNull(Validation.validateProjectName(name), name)
        }
        assertNull(Validation.validateRootPackage("com.com10.console"))
    }

    @Test
    fun `root package cannot start with java`() {
        assertNotNull(Validation.validateRootPackage("java"))
        assertNotNull(Validation.validateRootPackage("java.util.shop"))
        assertNull(Validation.validateRootPackage("javax.shop"))
        assertNull(Validation.validateRootPackage("com.java.shop"))
    }

    @Test
    fun `Kotlin hard keywords are rejected only in the package of a Kotlin project`() {
        for (keyword in listOf("as", "fun", "in", "is", "object", "typealias", "typeof", "val", "var", "when")) {
            assertNull(Validation.validateRootPackage("com.$keyword.shop"), keyword)
            assertNotNull(Validation.validateRootPackage("com.$keyword.shop", isKotlin = true), keyword)
        }
        // Kotlin's soft keywords are ordinary package names.
        assertNull(Validation.validateRootPackage("com.data.value", isKotlin = true))
    }

    @Test
    fun `locale code is checked by shape, not against a list of languages`() {
        for (code in listOf(
            "en", "pt_BR", "es_419", "de_DE_POSIX", "zh-CN", "es-419", "zh-Hans", "sr-Latn-RS", "zqloc",
        )) {
            assertNull(Validation.validateLocale(code), code)
        }
        for (code in listOf(
            "", "e", "e1", "en_", "toolonglanguage", "en\nserver.port=1", "en\\u000a",
            "/../../gradle/wrapper/gradle-wrapper", "en" + "-abcdefgh".repeat(4),
            // A Jmix application does not start with these: "Invalid locale format".
            "EN", "pt_br", "zh_Hans",
            // It starts with these, but looks for their messages in a file with another name.
            "pt-br", "zh-hans", "ca-valencia", "fa-IR-u-ca-persian", "pt-BR_x",
        )) {
            assertNotNull(Validation.validateLocale(code), code)
        }
    }

    @Test
    fun `a country after a dash gets the underscore that Jmix uses in message file names`() {
        assertEquals("zh_CN", Validation.normalizeLocale("zh-CN"))
        assertEquals("es_419", Validation.normalizeLocale("es-419"))
        for (code in listOf("en", "pt_BR", "zh-Hans", "sr-Latn-RS", "zqloc", "zh-cn")) {
            assertEquals(code, Validation.normalizeLocale(code))
        }
    }

    @Test
    fun `repository url validation`() {
        assertNull(Validation.validateRepositoryUrl("https://global.repo.jmix.io/repository/public"))
        assertNull(Validation.validateRepositoryUrl("http://nexus.local:8081/repository/jmix"))
        assertNull(Validation.validateRepositoryUrl("http://localhost/repository"))
        assertNull(Validation.validateRepositoryUrl("http://127.0.0.1:8081/"))
        assertNull(Validation.validateRepositoryUrl("http://[::1]:8081/repository"))
        assertNotNull(Validation.validateRepositoryUrl(""))
        assertNotNull(Validation.validateRepositoryUrl("   "))
        assertNotNull(Validation.validateRepositoryUrl("ftp://repo.example.com"))
        assertNotNull(Validation.validateRepositoryUrl("global.repo.jmix.io/repository/public"))
        assertNotNull(Validation.validateRepositoryUrl("http://"))
        assertNotNull(Validation.validateRepositoryUrl("https:///repository"))
        assertNotNull(Validation.validateRepositoryUrl("http://bad_host.invalid"))
        assertNotNull(Validation.validateRepositoryUrl("http://localhost:65536"))
        assertNotNull(Validation.validateRepositoryUrl("http://localhost:0"))
        assertNotNull(Validation.validateRepositoryUrl("https://repo.example.com/a%ZZ"))
        assertNotNull(Validation.validateRepositoryUrl("https://repo.example.com/repository?key=value"))
        assertNotNull(Validation.validateRepositoryUrl("https://repo.example.com/repository#part"))
        assertNotNull(Validation.validateRepositoryUrl("https://user:pass@repo.example.com/repository"))
    }

    @Test
    fun `transformProjectNamespace ported from Studio`() {
        assertEquals("jmixproject", Validation.transformProjectNamespace("Jmix-Project"))
        assertEquals("app2", Validation.transformProjectNamespace("1app2"))
        assertEquals("myproject", Validation.transformProjectNamespace("!!!"))
        assertEquals("myproject", Validation.transformProjectNamespace("123"))
    }
}
