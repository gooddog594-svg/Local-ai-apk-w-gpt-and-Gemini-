package com.localai.workspace

internal data class SourceEditReview(val firstChangedLine: Int, val removedLines: Int, val addedLines: Int, val preview: String) {
    companion object {
        /** Shared prefix/suffix comparison, linear time. Interior is shown as one changed block. */
        fun compare(before: String, after: String): SourceEditReview {
            require(before.length <= 32768 && after.length <= 32768)
            if (before == after) return SourceEditReview(0, 0, 0, "No changes")
            val old = before.split('\n')
            val new = after.split('\n')
            var prefix = 0
            val common = minOf(old.size, new.size)
            while (prefix < common && old[prefix] == new[prefix]) prefix++
            var suffix = 0
            while (suffix < common - prefix && old[old.lastIndex - suffix] == new[new.lastIndex - suffix]) suffix++
            val removed = old.size - prefix - suffix
            val added = new.size - prefix - suffix
            val preview = buildString {
                old.subList(prefix, prefix + removed).take(20).forEach { append("- ").append(it.take(180)).append('\n') }
                if (removed > 20) append("… additional removed lines\n")
                new.subList(prefix, prefix + added).take(20).forEach { append("+ ").append(it.take(180)).append('\n') }
                if (added > 20) append("… additional added lines\n")
            }.take(4000)
            return SourceEditReview(prefix + 1, removed, added, preview)
        }

        fun replaceUnique(source: String, expected: String, replacement: String): String {
            require(expected.isNotEmpty() && expected != replacement)
            val first = source.indexOf(expected)
            require(first >= 0 && source.indexOf(expected, first + 1) < 0) { "Expected text must match exactly once" }
            return source.replaceRange(first, first + expected.length, replacement).also {
                require(it.toByteArray(Charsets.UTF_8).size <= ProjectIndexer.MAX_TEXT_BYTES) { "Replacement exceeds indexed text limit" }
            }
        }
    }
}
