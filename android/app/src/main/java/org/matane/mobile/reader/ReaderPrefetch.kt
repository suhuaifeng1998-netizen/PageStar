package org.matane.mobile.reader

import org.matane.mobile.Chapter

/** A window starts *after* the last page in the spread or the visible strip. */
internal class ReaderPrefetch(
    val pages: List<Leaf> = emptyList(),
    val missingChapter: Chapter? = null,
) {
    companion object {
        const val COUNT = 20

        // Chapters are already in reading order. RTL only affects drawing and gestures.
        fun after(
            last: Leaf,
            chapters: List<Chapter>,
            loaded: Map<Chapter, List<Leaf>>,
            count: Int = COUNT,
        ): ReaderPrefetch {
            val limit = count.coerceIn(0, COUNT)
            if (limit == 0) return ReaderPrefetch()
            val result = ArrayList<Leaf>(limit)
            var chapter = chapters.indexOf(last.chapter)
            var first = last.index + 1
            while (chapter in chapters.indices && result.size < limit) {
                val next = chapters[chapter++]
                val pages = loaded[next] ?: return ReaderPrefetch(result, next)
                val end = minOf(pages.size, first + limit - result.size)
                for (i in first until end) result.add(pages[i])
                first = 0
            }
            return ReaderPrefetch(result)
        }
    }
}
