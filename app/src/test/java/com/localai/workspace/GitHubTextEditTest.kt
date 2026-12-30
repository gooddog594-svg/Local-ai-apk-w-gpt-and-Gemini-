package com.localai.workspace

import org.junit.Assert.*
import org.junit.Test

class GitHubTextEditTest {
    @Test fun literalFirstMatchPreservesOtherEditsAndLineEndings() {
        val result = previewGitHubEdit("one\r\n.* .*", ".*", "fixed", false)
        assertEquals("one\r\nfixed .*", result.updated)
        assertEquals(listOf(2), result.lines)
        assertEquals(1, result.matches)
    }

    @Test fun multilineMatchesAreNonOverlappingAndDeletionIsAllowed() {
        val result = previewGitHubEdit("a\nba\nb!", "a\nb", "", true)
        assertEquals("!", result.updated)
        assertEquals(listOf(1, 2), result.lines)
        assertEquals(2, result.matches)
        assertEquals("ba", previewGitHubEdit("aaa", "aa", "b", true).updated)
    }

    @Test fun rejectsInvalidSearchesAndUtf8Expansion() {
        assertThrows(IllegalArgumentException::class.java) { previewGitHubEdit("abc", "", "x", true) }
        assertThrows(IllegalArgumentException::class.java) { previewGitHubEdit("abc", "A", "", true) }
        assertThrows(IllegalArgumentException::class.java) { previewGitHubEdit("a".repeat(70000), "a", "🔥", true) }
        assertThrows(IllegalArgumentException::class.java) { previewGitHubEdit("abc", "a", "\u0000", false) }
    }
}
