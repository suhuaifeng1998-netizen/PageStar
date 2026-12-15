package org.matane.mobile.reader

import org.matane.mobile.Book
import org.matane.mobile.ReadingMode

// Only already requested pages contribute. A cover or a single double-page spread
// must not lock an entire title into the wrong format.
internal class AutoLayout(book: Book, resumedStrip: Boolean) {
    private val samples = linkedMapOf<Pair<String,Int>, Float>()
    private val info = book.title + " " + book.author + " " + book.category.orEmpty() + " " + book.description.take(400)
    private val knownStrip = book.sourceId.startsWith("dongman-zh-local/") ||
        book.category.orEmpty().contains(Regex("韩漫|韓漫|条漫|條漫|webtoon",RegexOption.IGNORE_CASE)) ||
        Regex("条漫|條漫|竖漫|豎漫|纵向阅读|webtoon|웹툰",RegexOption.IGNORE_CASE).containsMatchIn(info) ||
        Regex("【(韩漫|國漫|国漫|韓漫)】|\\[(韩漫|国漫|韓漫|國漫)\\]").containsMatchIn(info)
    private val likelyStrip = Regex("韩漫|韓漫|国漫|國漫|韩国漫画|韓國漫畫|[가-힣]").containsMatchIn(info) ||
        book.sourceId.startsWith("mkzhan-zh-local/") || book.sourceId.startsWith("manben-zh-local/")
    var vertical = resumedStrip || knownStrip
        private set
    fun observe(chapter: String, index: Int, width: Int, height: Int) {
        if(vertical || width<=0 || height<=0) return
        val ratio=height.toFloat()/width
        if (ratio>=2.25f) {
            vertical=true
            return
        }
        if (samples.size>=6) return
        samples[chapter to index]=ratio
        val values=samples.values
        vertical = values.count { it>=1.84f } >= 2 ||
            (likelyStrip && values.count { it>=1.58f }>=2) ||
            // Short cuts of one continuous scroll often arrive as consecutive square panels.
            (likelyStrip && values.count { it in .55f..1.22f }>=3)
    }

    fun effective(mode:ReadingMode) = when {
        mode!=ReadingMode.AUTO -> mode
        vertical -> ReadingMode.WEBTOON
        else -> ReadingMode.SINGLE
    }
}
