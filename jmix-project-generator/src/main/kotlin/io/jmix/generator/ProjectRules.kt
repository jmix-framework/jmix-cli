package io.jmix.generator

import io.jmix.generator.addon.AddonCatalog
import io.jmix.generator.addon.AddonProjectProfile
import io.jmix.generator.template.Template
import io.jmix.generator.template.TemplateCatalog
import io.jmix.generator.template.TemplateParams
import io.jmix.generator.util.PlatformVersions
import java.io.IOException
import java.nio.file.Path
import java.util.Locale

/**
 * One choice. Null means that nobody chose a value, then [ProjectRules] gives the default.
 * Each of [locales] adds files to the project, and there is no limit: a server limits the size of a request.
 */
data class ProjectRequest @JvmOverloads constructor(
    val name: String,
    val template: String? = null,
    val rootPackage: String? = null,
    val projectId: String? = null,
    val theme: String? = null,
    val locales: List<String> = emptyList(),
    val addons: List<String> = emptyList(),
)

/**
 * A value that cannot be used. [field] is name, template, package, project-id, theme, locales, or addons.
 * Only this message is meant for the person who sent the request: other errors can contain paths.
 * The one for addons can name an option of `jmix new`, so a server shows a text of its own there.
 */
class InvalidRequest(val field: String, message: String) : IOException(message)

/** Defaults and checks for one Jmix version. [resolve] is the only way from a choice to a project. */
class ProjectRules(val jmixVersion: String, val templates: TemplateCatalog) {

    /** In Studio's order; the first one is the default. */
    @get:Throws(IOException::class)
    val offered: List<Template> by lazy {
        templates.projectTemplates().ifEmpty { throw IOException("No project templates found in the templates artifact.") }
    }

    @Throws(IOException::class)
    fun template(id: String?): Template =
        if (id == null) offered.first()
        else offered.find { it.id.equals(id, ignoreCase = true) }
            ?: throw InvalidRequest("template", "Unknown template '$id'. Available: " + offered.joinToString(", ") { it.id })

    fun defaultPackage(template: Template, name: String): String {
        val prefix = template.metadata.param(TemplateParams.ROOT_PACKAGE)?.defaultValue ?: "com.company"
        return "$prefix.${Validation.transformProjectNamespace(name)}"
    }

    fun defaultProjectId(template: Template): String =
        template.metadata.param(TemplateParams.PROJECT_ID)?.defaultValue ?: ""

    /** The first theme is the default. Empty: no theme setting, as in Studio below Jmix 2.0 or without the parameter. */
    fun themes(template: Template): List<String> = when {
        !template.metadata.isVisibleParam(TemplateParams.PROJECT_THEME, defaultIfNotPresent = false) -> emptyList()
        PlatformVersions.isJmix3Plus(jmixVersion) -> listOf("aura", "lumo")
        PlatformVersions.isJmix2Plus(jmixVersion) -> listOf("lumo")
        else -> emptyList()
    }

    /** Empty if nobody chose a theme and the template has no theme setting. */
    @Throws(IOException::class)
    fun theme(template: Template, id: String?): String {
        val themes = themes(template)
        return when {
            id == null -> themes.firstOrNull().orEmpty()
            themes.isEmpty() ->
                throw InvalidRequest("theme", "Template '${template.id}' with Jmix $jmixVersion has no theme setting.")
            id !in themes -> throw InvalidRequest("theme", "Unknown theme '$id'. Available: ${themes.joinToString(", ")}")
            else -> id
        }
    }

    /** The first locale is the default one of the application. */
    @Throws(IOException::class)
    fun locales(codes: List<String>): List<JmixLocale> =
        codes.map { Validation.normalizeLocale(it.trim()) }.filter(String::isNotEmpty).ifEmpty { listOf("en") }
            .mapIndexed { index, code ->
                Validation.validateLocale(code).rejects("locales")
                val name = Locale.forLanguageTag(code.replace('_', '-')).getDisplayName(Locale.ENGLISH).ifEmpty { code }
                JmixLocale(code, name, default = index == 0)
            }

    /** Null: the template has no module that takes add-ons. */
    @Throws(IOException::class)
    fun addonProfile(template: Template): AddonProjectProfile? =
        AddonProjectProfile.from(templates.templateRoot(template.id))

    /** Checks every value, whoever sent it. [addons] is called only if the request names add-ons. */
    @Throws(IOException::class)
    fun resolve(request: ProjectRequest, targetDir: Path, addons: () -> AddonCatalog): ProjectCreationInfo {
        Validation.validateProjectName(request.name).rejects("name")
        val template = template(request.template)
        val rootPackage = request.rootPackage ?: defaultPackage(template, request.name)
        Validation.validateRootPackage(rootPackage, templates.isKotlinTemplate(template.id)).rejects("package")
        val projectId = request.projectId ?: defaultProjectId(template)
        Validation.validateProjectId(projectId, template.metadata.isMandatoryParam(TemplateParams.PROJECT_ID))
            .rejects("project-id")
        return ProjectCreationInfo(
            name = request.name,
            targetDir = targetDir,
            rootPackage = rootPackage,
            projectId = projectId,
            projectTheme = theme(template, request.theme),
            locales = locales(request.locales),
            jmixVersion = jmixVersion,
            templateMetadata = template.metadata,
            addons = if (request.addons.isEmpty()) emptyList() else {
                val profile = addonProfile(template) ?: throw InvalidRequest("addons", NO_ADDON_MODULE)
                addons().select(request.addons, jmixVersion, profile)
            },
        )
    }

    private fun String?.rejects(field: String) {
        if (this != null) throw InvalidRequest(field, this)
    }

    companion object {
        const val NO_ADDON_MODULE = "This template has no application or add-on module to install add-ons into."
    }
}
