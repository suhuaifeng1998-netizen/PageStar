package org.matane.mobile

private val numbered = Regex("""(?i)^(?:🔒\s*)?(?:第\s*|(?:ch(?:apter)?|ep(?:isode)?)\.?\s*|#\s*)?(\d+(?:\.\d+)?)(?=\s|[话話回章卷集篇.:：、_-]|$)""")
private val chinese = Regex("""^第\s*([零〇一二两兩三四五六七八九十百千万萬]+)\s*[话話回章卷集篇]""")

private fun chapterNumber(name: String): Double? {
    val text = name.trim()
    numbered.find(text)?.let { return it.groupValues[1].toDoubleOrNull() }
    val raw = chinese.find(text)?.groupValues?.get(1) ?: return null
    var result = 0
    var current = 0
    for (c in raw) {
        val unit = when (c) { '十' -> 10; '百' -> 100; '千' -> 1000; else -> 0 }
        when {
            c == '万' || c == '萬' -> { result = (result + current) * 10000; current = 0 }
            unit != 0 -> { result += maxOf(current,1) * unit; current = 0 }
            else -> current = current * 10 + when(c) {
                '两','兩' -> 2; '〇' -> 0; else -> "零一二三四五六七八九".indexOf(c)
            }
        }
    }
    return (result + current).toDouble()
}

/** Source contract is newest first. Use explicit episode numbers when present.
 * Retain the source placement of specials and repeated season numbers. */
internal fun List<Chapter>.readingOrder(): List<Chapter> {
    if (size < 2) return this
    val annotated = map { it to chapterNumber(it.name) }
    val numbers = annotated.mapNotNull { it.second }
    if (numbers.size == size && numbers.distinct().size == size)
        return annotated.sortedBy { it.second }.map { it.first }
    val direction = numbers.zipWithNext().sumOf { (a,b) -> b.compareTo(a) }
    return if (direction > 0) this else asReversed()
}
