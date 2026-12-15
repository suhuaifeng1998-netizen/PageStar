package org.matane.mobile

import org.matane.mobile.ui.editionKey
import org.matane.mobile.providers.jmNumber

internal class SearchRank(term:String) {
    private val punctuation=Regex("""[\p{P}\p{Z}\s]+""")
    private fun key(text:String)=editionKey(text).replace(punctuation,"")
    private val query=key(term).ifEmpty {editionKey(term)}
    private val code=jmNumber(term)
    private val words=term.trim().split(Regex("\\s+")).map(::key).filter(String::isNotEmpty)
    fun score(book:Book):Int {
        if(code!=null && book.sourceId==JM_ID && book.url.substringBefore('?').trimEnd('/').substringAfterLast('/')==code) return 0
        val title=key(book.title)
        return when {
            title==query -> 0
            title.startsWith(query) -> 1
            title.contains(query) -> 2
            key(book.author).contains(query) -> 3
            words.size>1 && words.all { it in title } -> 4
            else -> 5
        }
    }
}


/** Each cursor owns its page number and the remaining candidates on that page. */
internal class SearchCursor(val source:Source){
    val waiting=ArrayDeque<Book>()
    private val seen=mutableSetOf<String>()
    var word:String?=null
    var page=1
    var more=true
    val available get()=more || waiting.isNotEmpty()
    fun accept(query:String,batch:SearchBatch){
        val novel=batch.items.filter{seen.add(it.id)}
        val rank=SearchRank(query)
        waiting.addAll(novel.map { it to rank.score(it) }.filter { it.second<5 }
            .sortedBy { it.second }.map { it.first })
        more=batch.more && novel.isNotEmpty()
        word=query
        page++
    }
}
