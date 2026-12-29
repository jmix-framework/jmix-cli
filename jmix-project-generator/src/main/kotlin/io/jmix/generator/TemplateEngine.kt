package io.jmix.generator

import groovy.text.SimpleTemplateEngine
import groovy.text.StreamingTemplateEngine
import groovy.text.Template
import java.io.StringWriter
import java.util.concurrent.ConcurrentHashMap

/**
 * Groovy template rendering ported from Studio's TemplateEngine.java:
 * SimpleTemplateEngine below Groovy's 64K method limit, StreamingTemplateEngine
 * above it; every result normalized to \n line separators. Compiled templates of
 * SimpleTemplateEngine stay in memory for good, because a server renders the same
 * ones for every project. So render only the texts of templates. A larger text is
 * compiled for each rendering: StreamingTemplateEngine keeps the variables that a
 * scriptlet sets without `def` in the compiled template.
 */
object TemplateEngine {

    private const val SIMPLE_ENGINE_MAX_LENGTH = 65535

    private val compiled = ConcurrentHashMap<String, Template>()

    fun render(template: String, binding: Map<String, Any?>): String {
        val writer = StringWriter()
        // Groovy writes an `out` variable into the binding — pass a mutable copy.
        val parsed = if (template.length < SIMPLE_ENGINE_MAX_LENGTH) {
            compiled.getOrPut(template) { SimpleTemplateEngine().createTemplate(template) }
        } else {
            StreamingTemplateEngine().createTemplate(template)
        }
        parsed.make(HashMap(binding)).writeTo(writer)
        return convertLineSeparators(writer.toString())
    }

    /** IntelliJ StringUtil.convertLineSeparators equivalent: \r\n and \r become \n. */
    fun convertLineSeparators(text: String): String =
        text.replace("\r\n", "\n").replace('\r', '\n')
}
