package com.localai.workspace

import java.net.URI
import org.json.JSONObject
import org.json.JSONTokener

/** Deliberately narrow subset: simple named variables occupying entire path segments. */
internal object McpResourceTemplate {
    private val placeholder = Regex("(?<=/)\\{([A-Za-z_][A-Za-z0-9_]{0,63})\\}(?=/|$)")
    private val safeSegment = Regex("[A-Za-z0-9._~-]{1,128}")

    fun expand(template: String, arguments: String): String {
        require(template.length in 1..4096 && arguments.toByteArray(Charsets.UTF_8).size <= 8192)
        val vars = placeholder.findAll(template).map { it.groupValues[1] }.toSet()
        require(vars.isNotEmpty() && vars.size <= 16) { "Unsupported resource template" }
        // Validate structure independently of values, and do not allow variable hosts or queries.
        val skeleton = URI(placeholder.replace(template, "segment"))
        require(skeleton.isAbsolute && !skeleton.isOpaque && skeleton.rawPath?.startsWith("/") == true &&
            skeleton.rawQuery == null && skeleton.rawFragment == null && skeleton.rawUserInfo == null)
        val authorityEnd = if (template.substringAfter(':').startsWith("//")) {
            template.indexOf('/', template.indexOf(':') + 3)
        } else template.indexOf(':') + 1
        require(authorityEnd >= 0 && placeholder.findAll(template).all { it.range.first > authorityEnd })
        val tokener = JSONTokener(arguments)
        val values = tokener.nextValue() as? JSONObject ?: error("Expected a JSON object")
        require(tokener.nextClean() == '\u0000')
        require(values.keys().asSequence().toSet() == vars) { "Supply exactly the declared variables" }
        val result = placeholder.replace(template) { match ->
            val value = values.get(match.groupValues[1]) as? String ?: error("Expected text")
            require(safeSegment.matches(value) && value != "." && value != "..") { "Unsafe path segment" }
            value
        }
        require(result.length <= 4096)
        return result
    }
}
