package org.matane.mobile

import java.io.File

data class Book(val sourceId:String,val url:String,val title:String,val cover:String="",val author:String="",val description:String="",val category:String?=null) {
    val id get() = sourceId + "|" + url
}
data class Source(val id:String,val name:String,val adult:Boolean=false,val lang:String="zh")
data class Chapter(val url:String,val name:String)
data class Page(val url:String,val headers:Map<String,String> = emptyMap(),val extra:String="")
data class Details(val book:Book,val chapters:List<Chapter>)
data class SearchBatch(val items:List<Book>,val more:Boolean)
data class ShelfLink(val label:String,val key:String,val kind:String="home",val limit:Int=12)
data class Facet(val title:String,val key:String,val values:Map<String,String>)
enum class ReadingMode { AUTO, SINGLE, DOUBLE, WEBTOON }
enum class PageFit { SCREEN, WIDTH, HEIGHT }
data class ReaderPrefs(
    val mode:ReadingMode=ReadingMode.SINGLE, val rtl:Boolean=false,
    val fit:PageFit=PageFit.SCREEN, val brightness:Int=100, val warmth:Int=0,
    val grayscale:Boolean=false, val inverted:Boolean=false, val tapToTurn:Boolean=true,
    val volumeOverride:Boolean?=null,
    val tapZone:Int=30, val chapterNotice:Boolean=true, val smartSpread:Boolean=true,
    val pageWidth:Int=1080, val animateTurns:Boolean=true
)
data class Position(val chapterUrl:String,val page:Int=0,val offset:Float=0f)
data class ReaderSession(val book:Book,val chapters:List<Chapter>,val start:Position,val prefs:ReaderPrefs,val volumeKeys:Boolean,val incognito:Boolean,val bookmarks:List<Position>,
    val defaults:ReaderPrefs=ReaderPrefs(),val customized:Boolean=false,val prefetchPages:Int=20,val favorite:Boolean=false)
interface ReaderActions {
    val warmSlots:Int get() = 1
    suspend fun pages(chapter:Chapter):List<Page>
    suspend fun pageFile(chapter:Chapter,index:Int,page:Page):File
    fun save(position:Position)
    fun preferences(prefs:ReaderPrefs)
    fun resetPreferences() = Unit
    fun addToShelf() {}
    fun close()
}
interface CatalogEngine {
    val routes:Map<String,List<String>> get()=emptyMap()
    fun selectRoute(sourceId:String,route:String?) {}
    fun activeRoute(sourceId:String):String? = null
    fun requestIdentity(sourceId:String):String? = activeRoute(sourceId)
    val sources: List<Source>
    suspend fun search(source:Source,query:String,page:Int):List<Book>
    suspend fun searchPage(source:Source,query:String,page:Int):SearchBatch {
        val items=search(source,query,page)
        return SearchBatch(items,items.isNotEmpty())
    }
    fun sections(source:Source):List<ShelfLink> = emptyList()
    suspend fun section(source:Source,key:String,page:Int):List<Book> = popular(source,page)
    suspend fun popular(source:Source,page:Int):List<Book>
    suspend fun details(book:Book):Details
    suspend fun pages(book:Book,chapter:Chapter):List<Page>
    suspend fun image(book:Book,page:Page):ByteArray
    suspend fun cover(book:Book):ByteArray
}
enum class ThemeChoice { SYSTEM,LIGHT,DARK }
enum class TabletOrientation { SYSTEM,PORTRAIT,LANDSCAPE }
internal enum class PreloadNetwork { OFFLINE, WIFI, MOBILE }
internal fun Preferences.preloadCount(network:PreloadNetwork):Int = when (network) {
    PreloadNetwork.OFFLINE -> 0
    PreloadNetwork.WIFI -> wifiPreload
    PreloadNetwork.MOBILE -> mobilePreload
}.coerceIn(0,20)
data class Preferences(
    val selectedRoutes:Map<String,String> = emptyMap(),
    val theme:ThemeChoice=ThemeChoice.SYSTEM,val dynamicColor:Boolean=false,
    val coverWidth:Int=116,val volumeKeys:Boolean=false,val incognito:Boolean=false,
    val adult:Boolean=true,val cacheMb:Int=0,val tabletOrientation:TabletOrientation=TabletOrientation.SYSTEM,
    val reader:ReaderPrefs=ReaderPrefs(mode=ReadingMode.AUTO),val wifiPreload:Int=20,val mobilePreload:Int=20,
    val pinnedSources:List<String> = emptyList(),
    val imageServer:String="",val imageChannel:Int=0,val autoImage:Boolean=false,
    val trackUpdates:Boolean=true,
    val jmManual:Boolean=false,
    val discoverFirst:Boolean=false,val discoveryExcluded:List<String> = emptyList(),
    val subscription:String=""
)
data class ShelfEntry(val book:Book,val category:String="",val position:Position?=null,val lastRead:Long=0,
    val trackingPaused:Boolean=false,val favorite:Boolean=false,val bookmarks:List<Position> = emptyList(),val newChapters:Int=0,val privateShelf:Boolean=false,
    val latest:String="",val updatedAt:Long=0,val chapterNames:Map<String,String> = emptyMap())
enum class TaskStatus { QUEUED,RUNNING,PAUSED,FAILED,DONE }
data class Download(val book:Book,val chapter:Chapter,val status:TaskStatus,val done:Int=0,val total:Int=0,val error:String="")
data class BookCache(val key:String,val title:String,val bytes:Long,val pages:Int,val covers:Int,val sourceId:String="")
data class SwitchRequest(val book:Book, val position:Position?, val chapterName:String?)
data class AppState(
    val canLoadMore:Boolean=false,val searchFailed:Int=0,
    val bookCaches:List<BookCache> = emptyList(),
    val cachePath:String="",val cachedPages:Int=0,val cachedCovers:Int=0,val cacheBusy:Boolean=false,
    val routes:Map<String,List<String>> = emptyMap(),
    val searchSourceId:String?=null,val searchScope:Set<String>?=null,val authorOnly:Boolean=false,
    val prefs:Preferences=Preferences(),val sources:List<Source> = emptyList(),
    val shelf:List<ShelfEntry> = emptyList(),val downloads:List<Download> = emptyList(),
    val categories:List<String> = emptyList(),val cacheBytes:Long=0,val refreshing:Boolean=false,
    val query:String="",val results:List<Book> = emptyList(),val searching:Boolean=false,
    val searched:Int=0,val searchTotal:Int=0,val recentQueries:List<String> = emptyList(),
    val error:String?=null
)
interface AppActions {
    fun reloadSources() {}
    fun facets(source:Source):List<Facet> = emptyList()
    suspend fun feed(source:Source,link:ShelfLink,page:Int,filters:Map<String,String>,refresh:Boolean):SearchBatch {
        val books=browseSection(source,link.key,page)
        return SearchBatch(books,books.isNotEmpty())
    }
    fun clearDiscovery() {}
    fun useAutoRoute(host:String) {}
    fun moreSearch() {}
    fun sections(source:Source):List<ShelfLink> = emptyList()
    suspend fun browseSection(source:Source,key:String,page:Int)=browse(source,page)
    fun openSourcePicker(book:Book,position:Position?)
    fun clearBookCache(key:String)
    fun installUpdates(uri:android.net.Uri)
    fun settings(value:Preferences)
    fun search(query:String,source:Source?=null)
    fun searchScoped(query:String,sourceIds:Set<String>?,authorOnly:Boolean)
    fun stopSearch()
    fun clearQueries()
    suspend fun browse(source:Source,page:Int):List<Book>
    suspend fun details(book:Book):Details
    suspend fun cover(book:Book):File?
    fun privacy(book:Book,privateShelf:Boolean)
    fun favorite(book:Book,enabled:Boolean,category:String="")
    fun addCategory(name:String)
    fun deleteCategory(name:String)
    fun read(details:Details,start:Position)
    fun refresh()
    fun refreshPrivate()
    fun track(book:Book,enabled:Boolean)
    fun markSeen(book:Book)
    fun download(details:Details,chapters:List<Chapter>)
    fun pause(item:Download)
    fun resume(item:Download)
    fun remove(item:Download)
    fun removeHistory(book:Book)
    fun clearHistory()
    fun clearCache(keepShelf:Boolean=true)
    fun dismissError()
}
