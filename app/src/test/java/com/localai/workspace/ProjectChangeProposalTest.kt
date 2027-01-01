package com.localai.workspace

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ProjectChangeProposalTest {
    private val first = IndexedProjectFile("src/a.kt", "old A")
    private val second = IndexedProjectFile("src/b.kt", "old B")
    private val other = IndexedProjectFile("README.md", "untouched")
    private val index = ProjectIndex(listOf(first, second, other), 4, 1)
    private val request = ProjectChangeProposal.prepare(index, setOf(first.path, second.path))

    private fun reply(id: String = request.id, vararg files: IndexedProjectFile): String =
        JSONObject().put("requestId", id).put("files", JSONArray(files.map {
            JSONObject().put("path", it.path).put("content", it.text)
        })).toString()

    @Test fun coordinatedChangesPreserveOtherFilesAndCounts() {
        val a = first.copy(text = "new A")
        val b = second.copy(text = "new B")
        val review = ProjectChangeProposal.parse(request, reply(request.id, a, b))
        val changed = review.applyTo(index)
        assertEquals(ProjectIndex(listOf(a, b, other), 4, 1), changed)
        assertEquals(first, index.files.first())
        assertTrue(ProjectChangeProposal.prompt(request, "fix both").contains(request.id))
    }

    @Test fun rejectsStaleOrWrongRequestAndUnselectedPaths() {
        val changed = first.copy(text = "new")
        val valid = reply(request.id, changed)
        val review = ProjectChangeProposal.parse(request, valid)
        assertTrue(runCatching { review.applyTo(index.replaceText(second.path, "different")) }.isFailure)
        listOf(reply("other", changed), reply(request.id, other.copy(text = "new")),
            reply(request.id, changed, changed), reply(request.id, first),
            reply(request.id, first.copy(text = "é".repeat(4097))),
            valid + " extra", reply(request.id, first.copy(text = "\u0000"))).forEach {
            assertTrue(runCatching { ProjectChangeProposal.parse(request, it) }.isFailure)
        }
    }

    @Test fun boundsSelectionAndSupportsIntentionalEmptyReplacement() {
        assertTrue(runCatching { ProjectChangeProposal.prepare(index, emptySet()) }.isFailure)
        assertTrue(runCatching { ProjectChangeProposal.prepare(index, setOf("missing")) }.isFailure)
        val bigger = index.replaceText(first.path, "x".repeat(2049))
        assertTrue(runCatching { ProjectChangeProposal.prepare(bigger, setOf(first.path)) }.isFailure)
        val review = ProjectChangeProposal.parse(request, reply(request.id, first.copy(text = "")))
        assertEquals("", review.applyTo(index).files.first().text)
    }
}
