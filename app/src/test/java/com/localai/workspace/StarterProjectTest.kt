package com.localai.workspace

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import org.junit.Assert.*
import org.junit.Test

class StarterProjectTest {
    @Test fun generatesActualSourceAndImportableZip() {
        val files = StarterProject.create("My tasks", StarterKind.TASKS)
        assertEquals(listOf("index.html", "styles.css", "app.js", "README.md"), files.map { it.path })
        assertTrue(files.first().content.contains("app.js"))
        assertTrue(files[2].content.contains("const isTasks = true"))
        assertTrue(files[2].content.contains("localStorage"))
        val output = ByteArrayOutputStream()
        StarterProject.writeZip(files, output)
        val index = ProjectIndexer.zip(ByteArrayInputStream(output.toByteArray()))
        assertEquals(4, index.files.size)
        assertEquals(0, index.skipped)
    }

    @Test fun escapesUntrustedTitleAndUsesTextContent() {
        val files = StarterProject.create("<script>alert(1)</script>", StarterKind.NOTES)
        assertFalse(files.first().content.contains("<script>alert"))
        assertTrue(files.first().content.contains("&lt;script&gt;"))
        assertTrue(files[2].content.contains("label.textContent"))
        assertTrue(files[2].content.contains("const isTasks = false"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun refusesEmptyProjectName() { StarterProject.create(" ", StarterKind.NOTES) }
}
