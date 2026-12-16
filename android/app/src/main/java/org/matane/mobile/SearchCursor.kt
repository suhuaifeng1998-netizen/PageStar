package org.matane.mobile

import org.matane.mobile.ui.editionKey
import org.matane.mobile.providers.jmNumber

internal class SearchRank(term:String) {
    private val punctuation=Regex("""[\p{P}\p{Z}\s]+""")
    private fun key(text:String)=editionKey(text).replace(punctuation,"")
    private val query=key(term).ifEmpty {editionKey(term)}
    private val code=jmNumber(term)
    private val words=term.trim().split(Regex("\\s+")).map(::key).filter(String::isNotEmpty)
    fun authorMatches(book:Book):Boolean {
        val author=key(book.author)
        return author.isNotBlank() && (author.contains(query) || (words.size>1 && words.all{it in author}))
    }
    fun score(book:Book):Int {
        if(code!=null && book.sourceId==JM_ID && book.url.substringBefore('?').trimEnd('/').substringAfterLast('/')==code) return 0
        val title=key(book.title)
        return when {
            title==query -> 0
            title.startsWith(query) -> 1
            title.contains(query) -> 2
            authorMatches(book) -> 3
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
    fun accept(query:String,batch:SearchBatch,authorOnly:Boolean=false){
        val novel=batch.items.filter{seen.add(it.id)}
        val rank=SearchRank(query)
        // Many list APIs omit creators. In author mode defer those checks to details.
        val candidates=if(authorOnly)novel.filter{it.author.isBlank() || rank.authorMatches(it)} else novel
        waiting.addAll(candidates.map { it to if(authorOnly) {
            if(it.author.isBlank())4 else 0
        } else rank.score(it) }.filter { it.second<5 }
            .sortedBy { it.second }.map { it.first })
        more=batch.more && novel.isNotEmpty()
        word=query
        page++
    }
}

internal fun AppState.searchTargets(scope:Set<String>?):List<Source> =
    sources.filter{(scope==null || it.id in scope) && searchable(it)}.distinctBy{it.id}
