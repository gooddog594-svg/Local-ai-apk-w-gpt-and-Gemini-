package com.localai.workspace

import org.json.JSONObject
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.ByteArrayInputStream

class StarterSourceProposalTest {
    private fun proposal(files: List<StarterFile>): String = JSONObject().put("files",
        JSONArray().apply { files.forEach { put(JSONObject().put("path", it.path).put("content", it.content)) } }).toString()

    @Test fun sourceProposalCanExportARealZip() {
        val files = StarterProject.create("Example", StarterKind.NOTES)
        val parsed = StarterSourceProposal.parse(proposal(files.reversed()))
        assertEquals(files, parsed)
        val output = ByteArrayOutputStream()
        StarterProject.writeZip(parsed, output)
        assertEquals(4, ProjectIndexer.zip(ByteArrayInputStream(output.toByteArray())).files.size)
    }

    @Test fun invalidPathsDuplicatesOrSizesAreRejected() {
        val files = StarterProject.create("Example", StarterKind.NOTES)
        for (bad in listOf(files.dropLast(1), files.dropLast(1) + files.first(),
            files.dropLast(1) + StarterFile("../README.md", "bad"),
            files.dropLast(1) + StarterFile("README.md", "a".repeat(32769)))) {
            assertTrue(runCatching { StarterSourceProposal.parse(proposal(bad)) }.isFailure)
        }
        assertTrue(runCatching { StarterSourceProposal.parse(proposal(files) + " trailing text") }.isFailure)
        assertTrue(runCatching { StarterSourceProposal.parse("[".repeat(10000) + "]".repeat(10000)) }.isFailure)
    }
}
