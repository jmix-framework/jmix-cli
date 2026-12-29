package io.jmix.generator

import java.net.URI
import java.net.URISyntaxException
import javax.lang.model.SourceVersion

/**
 * Checks for the values of a project. The patterns for name, package and project ID
 * come from Studio (StudioRegex.java, MainSettingsStep.kt, ProjectCreator.java), but these
 * are stricter: Studio's `A-z` range means letters, yet it also takes `[ \ ] ^ _` and
 * a backtick. Most of these symbols break the generated project: with the name `a\`,
 * for example, Gradle cannot compile settings.gradle.
 */
object Validation {

    private val PROJECT_NAME_PATTERN = Regex("[A-Za-z]+[A-Za-z0-9_-]+")
    private val PACKAGE_PATTERN = Regex("[a-z0-9_.]+")
    private val PROJECT_ID_PATTERN = Regex("[A-Za-z]+[A-Za-z0-9]+$|^$")
    private val INVALID_NAMESPACE = Regex("[^a-z0-9]|(^\\d+)")

    // The shapes whose messages Jmix finds: a country, as in pt_BR or pt-BR, or a script after `-`, as in zh-Hans.
    private const val COUNTRY = "([A-Z]{2}|[0-9]{3})"
    private val LOCALE_PATTERN =
        Regex("[a-z]{2,8}(_$COUNTRY(_[A-Za-z0-9]{1,8})?|-$COUNTRY|-[A-Z][a-z]{3}(-$COUNTRY)?)?")
    private val COUNTRY_AFTER_DASH = Regex("[a-z]+-$COUNTRY")

    // Windows creates no file or folder with these names, not even with an extension.
    // The project id counts too: it names the files of the project's HSQLDB database.
    private val WINDOWS_DEVICE_NAME = Regex("con|prn|aux|nul|(com|lpt)[1-9]", RegexOption.IGNORE_CASE)

    // Kotlin's hard keywords that are not Java keywords.
    private val KOTLIN_KEYWORDS = setOf("as", "fun", "in", "is", "object", "typealias", "typeof", "val", "var", "when")

    // File systems allow 255 characters in one name; templates add their own, such as SecurityConfiguration.java.
    const val MAX_PROJECT_NAME_LENGTH = 64
    const val MAX_PACKAGE_LENGTH = 128
    const val MAX_PROJECT_ID_LENGTH = 7

    /** Returns an error message or null when valid. */
    fun validateProjectName(value: String): String? = when {
        value.isBlank() -> "Project name cannot be empty."
        value.length > MAX_PROJECT_NAME_LENGTH -> "Project name cannot be longer than $MAX_PROJECT_NAME_LENGTH symbols."
        !PROJECT_NAME_PATTERN.matches(value) ->
            "Project name should start with a letter and contain only letters, digits, dash or underscore symbols."
        SourceVersion.isKeyword(value.lowercase()) -> "Project name cannot be a java keyword."
        WINDOWS_DEVICE_NAME.matches(value) -> "Project name cannot be a name reserved by Windows, such as aux or con."
        else -> null
    }

    @JvmOverloads
    fun validateRootPackage(value: String, isKotlin: Boolean = false): String? = when {
        value.isBlank() -> "Root package cannot be empty"
        value.length > MAX_PACKAGE_LENGTH -> "Root package cannot be longer than $MAX_PACKAGE_LENGTH symbols."
        !PACKAGE_PATTERN.matches(value) ->
            "Root package should contain only lowercase letters, digits, underscores, and dots."
        !SourceVersion.isName(value) ->
            "Invalid Java package name. Each segment must be a Java identifier without keywords."
        value.substringBefore('.') == "java" -> "Root package cannot start with java: Java reserves it."
        value.split('.').any(WINDOWS_DEVICE_NAME::matches) ->
            "Root package cannot contain a name reserved by Windows, such as aux or con."
        isKotlin && value.split('.').any(KOTLIN_KEYWORDS::contains) ->
            "Root package cannot contain a Kotlin keyword, such as fun, object, or val."
        else -> null
    }

    fun validateProjectId(value: String, mandatory: Boolean): String? = when {
        value.length > MAX_PROJECT_ID_LENGTH -> "Project id cannot be longer than 7 symbols"
        mandatory && value.isBlank() -> "Project id must be specified."
        !PROJECT_ID_PATTERN.matches(value) ->
            "Project id should start with a letter and contain letters and digits only."
        WINDOWS_DEVICE_NAME.matches(value) -> "Project id cannot be a name reserved by Windows, such as aux or con."
        else -> null
    }

    /** Checks only the shape, so that a project can use a language that is on no list. */
    fun validateLocale(code: String): String? =
        if (LOCALE_PATTERN.matches(code)) null else "Locale codes should look like de, pt_BR, or zh-Hans."

    /** Jmix reads the messages of zh-CN from messages_zh_CN.properties, so the project gets the code zh_CN. */
    fun normalizeLocale(code: String): String =
        if (COUNTRY_AFTER_DASH.matches(code)) code.replace('-', '_') else code

    /** Validates the base URL before appending Maven artifact paths. */
    fun validateRepositoryUrl(value: String): String? {
        if (value.isBlank()) return "Repository URL cannot be empty."
        if (!value.startsWith("http://") && !value.startsWith("https://")) {
            return "Repository URL must start with http:// or https://."
        }
        val uri = try {
            URI(value)
        } catch (_: URISyntaxException) {
            null
        }
        return when {
            uri?.host == null -> "Repository URL must be a valid HTTP(S) URL with a host."
            uri.port != -1 && uri.port !in 1..65535 -> "Repository URL port must be between 1 and 65535."
            uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null ->
                "Use a repository base URL without credentials, a query, or a fragment."
            else -> null
        }
    }

    /** Studio's ProjectCreator.transformProjectNamespace. */
    fun transformProjectNamespace(src: String): String {
        val result = INVALID_NAMESPACE.replace(src.lowercase(), "")
        return result.ifBlank { "myproject" }
    }
}
