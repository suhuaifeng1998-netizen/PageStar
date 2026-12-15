package org.matane.mobile

import org.matane.mobile.providers.*
import org.matane.mobile.engine.restoreRows
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

internal const val JM_ID = "jinman/zh"
internal const val MANWA_ID = "manwa-screenshot-zh-local/main"

internal fun Preferences.chosenRoute(id: String, routes: Map<String, List<String>>) =
    selectedRoutes[id]?.takeIf { it in routes[id].orEmpty() }

// Test routes only join cross-source requests after an explicit choice.
internal fun AppState.searchable(source: Source) =
    (prefs.adult || !source.adult) && (source.id !in routes || prefs.chosenRoute(source.id, routes) != null)

/** Pin before publishing a selection to the UI. Never allow implicit cross-host retries. */
internal class ManualRoutes(private val delegate: CatalogEngine,private val extras:ExtraCatalog=ExtraCatalog()) : CatalogEngine by delegate {
    override val routes=delegate.routes.mapValues { (id,hosts)->if(id==JM_ID) hosts+JmConfig.hosts else hosts }
    override val sources get()=delegate.sources+extras.sources()
    private val clients=ConcurrentHashMap<String,Jinman>()
    @Volatile private var options=Preferences()
    private fun api(id:String):Jinman? {
        val host=activeRoute(id) ?: return null
        return if(id==JM_ID && host in JmConfig.hosts) clients.computeIfAbsent(host){ Jinman(it) } else null
    }
    @Volatile private var current: Map<String,String>? = null
    init {
        // A cold process may restore a previously open screen before DataStore emits.
        routes.forEach { (id,hosts) -> hosts.firstOrNull()?.let { delegate.selectRoute(id,it) } }
    }

    @Synchronized fun apply(prefs: Preferences, onlyIfCold: Boolean = false) {
        if (onlyIfCold && current != null) return
        options=prefs
        val next = buildMap {
            for ((id, choices) in routes) {
                val route = prefs.chosenRoute(id, routes) ?: choices.firstOrNull()
                if(route !in JmConfig.hosts) delegate.selectRoute(id,route)
                if (route != null) put(id, route)
            }
        }
        current = next
    }

    override fun activeRoute(sourceId: String) = current?.get(sourceId)
    override fun requestIdentity(sourceId:String):String? = if(sourceId==JM_ID)
        activeRoute(sourceId)+"#"+options.imageChannel+"#"+options.imageServer else activeRoute(sourceId)

    override suspend fun searchPage(source:Source,query:String,page:Int):SearchBatch =
        api(source.id)?.search(query,page) ?: extras[source.id]?.search(query,page) ?: delegate.searchPage(source,query,page)
    override suspend fun search(source:Source,query:String,page:Int)=searchPage(source,query,page).items
    override suspend fun popular(source:Source,page:Int) = section(source,extras[source.id]?.sections?.firstOrNull()?.key ?: "top",page)
    override fun sections(source:Source)=when{
        api(source.id)!=null -> Jinman.sections
        else -> extras[source.id]?.sections.orEmpty()
    }
    override suspend fun section(source:Source,key:String,page:Int):List<Book> =
        api(source.id)?.list(key,page) ?: extras[source.id]?.browse(key,page) ?: delegate.section(source,key,page)
    override suspend fun details(book:Book) =
        api(book.sourceId)?.details(book) ?: extras[book.sourceId]?.details(book) ?: delegate.details(book)
    override suspend fun pages(book:Book,chapter:Chapter)=
        api(book.sourceId)?.pages(chapter,options.imageChannel) ?: extras[book.sourceId]?.pages(chapter) ?: delegate.pages(book,chapter)
    private fun imageChoice()=ImageServers.preferred(options.imageServer,options.autoImage)
    override suspend fun cover(book:Book):ByteArray {
        val source=extras[book.sourceId]
        if(source is Kuaikan && book.cover=="https://m.kuaikanmanhua.com"+book.url){
            val card=source.search(book.title,1).items.firstOrNull{it.url==book.url} ?: error("未找到该作品的缩略图")
            return source.picture(card.cover)
        }
        if(source!=null)return source.picture(book.cover)
        if(book.sourceId==JM_ID && (api(JM_ID)!=null || imageChoice()!=null)){
            val url=if(api(JM_ID)!=null)"https://"+JmConfig.images.first()+"/media/albums/"+albumKey(book.url)+".jpg" else book.cover
            return ImageServers.read(url,imageChoice(),emptyMap(),options.autoImage)
        }
        return delegate.cover(book)
    }

    override suspend fun image(book: Book, page: Page): ByteArray {
        extras[book.sourceId]?.let{return it.picture(page.url,page.headers)}
        if (book.sourceId == JM_ID) {
            val host = activeRoute(JM_ID) ?: error("请先选择线路")
            check(page.headers["Referer"]?.startsWith("https://$host/") == true) { "线路已变更，请重试" }
            val cdn=imageChoice()
            if(host in JmConfig.hosts || cdn!=null) {
                val data=ImageServers.read(page.url,cdn,page.headers,options.autoImage)
                return withContext(Dispatchers.Default){restoreRows(page.url,data)}
            }
        }
        return delegate.image(book, page)
    }
}
