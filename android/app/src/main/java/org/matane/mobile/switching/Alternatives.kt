package org.matane.mobile.switching

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import org.matane.mobile.Book
import org.matane.mobile.CatalogEngine
import org.matane.mobile.Chapter
import org.matane.mobile.Source
import org.matane.mobile.ui.normalizedTitle
import org.matane.mobile.ui.searchVariants

internal data class Candidate(val source: Source, val book: Book, val exact: Boolean)
internal data class SourceResult(val candidates: List<Candidate> = emptyList(), val failed: Boolean = false)

internal fun otherSources(current: Book, sources: List<Source>) =
    sources.filterNot { it.id == current.sourceId }.distinctBy(Source::id)

// This short-lived search never changes the query, results or history of the global search.
internal fun alternatives(sources: List<Source>, query: String, engine: CatalogEngine) = channelFlow {
    if (query.isBlank()) return@channelFlow
    val words = searchVariants(query.trim())
    val titles = words.map(::normalizedTitle).toSet()
    // Leave a slot in SourceEngine for the directory the reader chooses to open.
    val slots = Semaphore(3)
    for (source in sources) launch {
        val results = slots.withPermit {
            try {
                withTimeoutOrNull(25_000) {
                    for (word in words) {
                        ensureActive()
                        val matches = engine.search(source, word, 1).distinctBy(Book::id).mapNotNull { hit ->
                            if (hit.sourceId != source.id || hit.url.isBlank()) return@mapNotNull null
                            val name = normalizedTitle(hit.title)
                            if (titles.none { it in name }) return@mapNotNull null
                            Candidate(source, hit, name in titles)
                        }
                        if (matches.isNotEmpty()) return@withTimeoutOrNull SourceResult(matches)
                    }
                    SourceResult()
                } ?: SourceResult(failed = true)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                SourceResult(failed = true)
            }
        }
        ensureActive()
        send(results)
    }
}.flowOn(Dispatchers.IO)

internal fun Chapter.canSelect() = url.isNotBlank() && name.isNotBlank() && "🔒" !in name

private fun chapterKey(name: String) = normalizedTitle(name).removePrefix("🔒").replace('話', '话')

// Avoid interpreting a volume, season, date or arbitrary digits in a subtitle as a chapter.
private val chapterNumber = Regex("""^(?:第)?([0-9]+(?:\.[0-9]+)?)(?:(?:话|回|章|集).*|$)""")
private val englishNumber = Regex("""^(?:ch(?:apter)?|ep(?:isode)?)\.?([0-9]+(?:\.[0-9]+)?)(?![.0-9])""")
private fun numberOf(key: String): String? {
    val value = (chapterNumber.find(key) ?: englishNumber.find(key))?.groupValues?.get(1) ?: return null
    return value.toBigDecimalOrNull()?.stripTrailingZeros()?.toPlainString()
}

// Never guess by list index. Ambiguous matches (e.g. an episode split in two) need manual review.
internal fun suggestedChapter(name: String?, chapters: List<Chapter>): Chapter? {
    val key = chapterKey(name ?: return null)
    if (key.isBlank()) return null
    val matches = chapters.filter { chapterKey(it.name) == key }
    if (matches.isNotEmpty()) return matches.singleOrNull()?.takeIf { it.canSelect() }
    val number = numberOf(key) ?: return null
    return chapters.singleOrNull { numberOf(chapterKey(it.name)) == number }?.takeIf { it.canSelect() }
}
