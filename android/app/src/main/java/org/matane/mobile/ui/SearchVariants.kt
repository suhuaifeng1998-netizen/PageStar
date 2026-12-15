package org.matane.mobile.ui

/**
 * Keep the user's spelling first, then try each script once. Call on a worker thread,
 * since the first Chinese query loads the packaged OpenCC tables. This is character
 * conversion for search, not a context-sensitive translation of the displayed titles.
 */
fun searchVariants(query: String): List<String> {
    if (query.all { it.code < 0x3400 }) return listOf(query)
    return listOf(
        query,
        SearchTables.convert(query, SearchTables.toSimplified),
        SearchTables.convert(query, SearchTables.toTraditional),
    ).distinct()
}

internal fun editionKey(input:String):String {
    val value=java.text.Normalizer.normalize(input,java.text.Normalizer.Form.NFKC)
        .replace('訳','译').replace('国','國').lowercase().filterNot(Char::isWhitespace)
    return SearchTables.convert(value,SearchTables.toSimplified)
}

private object SearchTables {
    val toSimplified = load("TSCharacters")
    val toTraditional = load("STCharacters")

    private fun load(name: String): Map<Int, Int> {
        val stream = javaClass.getResourceAsStream("/opencc/$name.txt") ?: return emptyMap()
        val map = HashMap<Int, Int>(6000)
        stream.bufferedReader(Charsets.UTF_8).useLines { lines ->
            for (line in lines) {
                if (line.isEmpty() || line[0] == '#') continue
                val tab = line.indexOf('\t')
                if (tab <= 0 || tab == line.lastIndex) continue
                // OpenCC lists alternatives in priority order. Use the first to bound fan-out.
                val key = line.codePointAt(0)
                val value = line.codePointAt(tab + 1)
                if (key != value) map[key] = value
            }
        }
        return map
    }

    fun convert(text: String, table: Map<Int, Int>) = buildString(text.length) {
        var offset = 0
        while (offset < text.length) {
            val codePoint = text.codePointAt(offset)
            appendCodePoint(table[codePoint] ?: codePoint)
            offset += Character.charCount(codePoint)
        }
    }
}
