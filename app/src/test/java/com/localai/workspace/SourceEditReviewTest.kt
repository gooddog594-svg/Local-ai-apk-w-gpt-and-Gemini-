package com.localai.workspace
import org.junit.Assert.*
import org.junit.Test
class SourceEditReviewTest {
    @Test fun reviewTracksChangedBlock() {
        val r = SourceEditReview.compare("a\nb\nc", "a\nB\nX\nc")
        assertEquals(2, r.firstChangedLine)
        assertEquals(1, r.removedLines)
        assertEquals(2, r.addedLines)
        assertTrue(r.preview.contains("- b"))
        assertTrue(r.preview.contains("+ X"))
        assertEquals(0, SourceEditReview.compare("a", "a").firstChangedLine)
    }
    @Test fun replacesOnlyExactUniqueContext() {
        assertEquals("a\nnew\nc", SourceEditReview.replaceUnique("a\nold\nc", "old", "new"))
        assertTrue(runCatching { SourceEditReview.replaceUnique("old old", "old", "new") }.isFailure)
        assertTrue(runCatching { SourceEditReview.replaceUnique("a", "old", "new") }.isFailure)
    }
}
