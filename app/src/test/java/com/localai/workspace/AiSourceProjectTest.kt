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
    @Test fun staticChecksIdentifyMissingLinksEmptyFilesAndMalformedJson() {
        val files = listOf(
            StarterFile("index.html", """<script src="js/app.js"></script><link href="missing.css" rel="stylesheet"><script src="https://example.org/lib.js"></script>"""),
            StarterFile("js/app.js", "console.log('ok')"),
            StarterFile("data.json", "{"),
            StarterFile("empty.txt", "")
        )
        val findings = AiSourceProject.inspect(files)
        assertEquals(3, findings.size)
        assertTrue(findings.any { it.contains("missing.css") })
        assertTrue(findings.any { it.contains("data.json") })
        assertTrue(findings.any { it.contains("empty.txt") })
    }
    @Test fun staticChecksResolveRelativePathsWithoutExecutingCode() {
        val files = listOf(
            StarterFile("pages/index.html", """<script src="../app.js?v=1"></script><link href="/style.css">"""),
            StarterFile("app.js", "throw new Error('must not execute')"),
            StarterFile("style.css", "body {}"),
            StarterFile("data.json", """{"ok":true}""")
        )
        assertTrue(AiSourceProject.inspect(files).isEmpty())
        assertTrue(AiSourceProject.inspect(listOf(StarterFile("index.html", """<script src="../app.js"></script>"""))).isNotEmpty())
    }
    @Test fun rejectsTraversalExecutableAndCollisions() {
        listOf(project("../escape.js"), project("/root.txt"), project("x.exe"), project(".github/workflows/run.yml"),
            project("a.js", "A.js"), project("x.js", "x.js/a.js"), project("CON.txt"), project("dir./a.txt"),
            project(*Array(17) { "f$it.txt" }), project("x.js") + "extra"
        ).forEach { assertTrue(runCatching { AiSourceProject.parse(it) }.isFailure) }
    }
}
