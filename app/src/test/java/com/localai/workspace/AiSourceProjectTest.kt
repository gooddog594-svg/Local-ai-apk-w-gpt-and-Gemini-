package com.localai.workspace

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AiSourceProjectTest {
    private fun project(vararg paths: String): String = JSONObject().put("version", 1).put("files",
        JSONArray(paths.map { JSONObject().put("path", it).put("content", "sample text") })).toString()
    @Test fun validSourceZipContainsOnlyReviewedFiles() {
        val files = AiSourceProject.parse(project("index.html", "src/main.js"))
        val out = ByteArrayOutputStream()
        AiSourceProject.writeZip(files, out)
        ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { zip ->
            assertEquals("index.html", zip.nextEntry.name)
            assertEquals("sample text", zip.readBytes().toString(Charsets.UTF_8))
            assertEquals("src/main.js", zip.nextEntry.name)
            assertNull(zip.nextEntry)
        }
    }
    @Test fun rejectsTraversalExecutableAndCollisions() {
        listOf(project("../escape.js"), project("/root.txt"), project("x.exe"), project(".github/workflows/run.yml"),
            project("a.js", "A.js"), project("x.js", "x.js/a.js"), project("CON.txt"), project("dir./a.txt"),
            project(*Array(17) { "f$it.txt" }), project("x.js") + "extra"
        ).forEach { assertTrue(runCatching { AiSourceProject.parse(it) }.isFailure) }
    }
}
