package org.matane.mobile

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.channels.awaitClose
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

class LibraryModel(application:Application):AndroidViewModel(application),AppActions {
    private val app=application as MataneApp
    private val store=app.store
    private val engine=app.engine
    private val files=app.files
    private val discovery=app.discovery
    // Keep saved books resolvable, even if a source is suspended for new searches.
    private fun availableSources()=engine.sources.filter(discovery::enabled)
    private val live=MutableStateFlow(AppState(sources=availableSources(),routes=engine.routes,cachePath=files.cachePath))
    val state=live.asStateFlow()
    private val active=MutableStateFlow<ReaderSession?>(null)
    val reader=active.asStateFlow()
    private val connectivity=app.getSystemService(ConnectivityManager::class.java)
    private val network=callbackFlow {
        fun publish(network:Network?) {
            val caps=network?.let(connectivity::getNetworkCapabilities)
            trySend(when {
                caps==null -> PreloadNetwork.OFFLINE
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> PreloadNetwork.MOBILE
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> PreloadNetwork.WIFI
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) -> PreloadNetwork.WIFI
                else -> PreloadNetwork.MOBILE
            })
        }
        val callback=object:ConnectivityManager.NetworkCallback(){
            override fun onCapabilitiesChanged(n:Network,c:NetworkCapabilities){ publish(n) }
            override fun onLost(n:Network){publish(connectivity.activeNetwork?.takeIf{it!=n})}
        }
        connectivity.registerDefaultNetworkCallback(callback)
        publish(connectivity.activeNetwork)
        awaitClose{connectivity.unregisterNetworkCallback(callback)}
    }.distinctUntilChanged()
    val lookAhead=combine(network,live.map{it.prefs}.distinctUntilChanged()) { net,prefs ->
        prefs.preloadCount(net)
    }.stateIn(viewModelScope,SharingStarted.WhileSubscribed(5000,0),0)
    private val selection=MutableStateFlow<SwitchRequest?>(null)
    val picker=selection.asStateFlow()
    override fun openSourcePicker(book:Book,position:Position?) {
        val chapterName=position?.let { pos ->
            active.value?.takeIf{it.book.id==book.id}?.chapters?.find{it.url==pos.chapterUrl}?.name
                ?: live.value.shelf.find{it.book.id==book.id}?.chapterNames?.get(pos.chapterUrl)
        }
        selection.value=SwitchRequest(book,position,chapterName)
    }
    fun dismissPicker(){selection.value=null}
    fun acceptSource(details:Details,position:Position){
        val original=selection.value ?: return
        if (details.book.sourceId==original.book.sourceId ||
            details.chapters.none{it.url==position.chapterUrl} ||
            engine.sources.none{it.id==details.book.sourceId && (live.value.prefs.adult || !it.adult)}) return
        remember(details)
        dismissPicker()
        read(details,position)
    }
    private val recent=ConcurrentHashMap<String,Details>()
    private var pending:Job?=null
    private var serial=0L
    private val probes=Semaphore(6)
    private fun perform(action:suspend ()->Unit)=viewModelScope.launch {
        try { action() } catch(e:CancellationException){throw e} catch(e:Exception){ live.update{it.copy(error=e.message?.take(150) ?: "操作未完成，请重试")} }
    }
    init {
        perform {
            store.preferences.collect { prefs ->
                engine.apply(prefs)
                live.update{it.copy(prefs=prefs)}
            }
        }
        perform {store.entries.collect { entries-> live.update{it.copy(shelf=entries)} }}
        perform {store.downloads.collect { rows-> live.update{it.copy(downloads=rows)} }}
        perform {store.dao.categories().collect { names-> live.update{it.copy(categories=names)} }}
        perform {store.dao.queries().collect { terms-> live.update{it.copy(recentQueries=terms)} }}
        perform {files.stats.collect { stats->live.update{it.copy(cacheBytes=stats.bytes,cachedPages=stats.pages,cachedCovers=stats.covers,bookCaches=stats.books)} }}
        perform {files.trimCache()}
    }
    override fun useAutoRoute(host:String) {
        val prefs=live.value.prefs
        if(prefs.jmManual || active.value!=null || host !in engine.routes[JM_ID].orEmpty())return
        settings(prefs.copy(selectedRoutes=prefs.selectedRoutes+(JM_ID to host)))
    }
    override fun settings(value:Preferences) {
        val last=live.value.prefs
        val routesChanged = value.selectedRoutes!=last.selectedRoutes || value.imageServer!=last.imageServer ||
            value.imageChannel!=last.imageChannel || value.autoImage!=last.autoImage
        if (routesChanged) engine.apply(value)
        if(value.adult!=last.adult || routesChanged) {
            stopSearch()
            recent.clear()
            live.update{it.copy(query="",results=emptyList(),searchSourceId=null,canLoadMore=false,searchFailed=0)}
        }
        live.update{it.copy(prefs=value)}
        perform {store.configure(value);if(value.cacheMb!=last.cacheMb)files.trimCache()}
    }
    override fun dismissError(){live.update {it.copy(error=null)}}
    override fun reloadSources(){
        clearDiscovery()
        stopSearch()
        recent.clear()
        live.update{it.copy(sources=availableSources(),query="",results=emptyList(),searchSourceId=null,canLoadMore=false)}
    }
    override fun installUpdates(uri:android.net.Uri){perform{
        val version=withContext(Dispatchers.IO){org.matane.mobile.rules.RuleUpdates.install(app,uri)}
        live.update{it.copy(error="已验证漫画源更新 v$version，重新启动应用后生效")}
    }}
    override fun clearQueries(){perform{store.dao.clearQueries()}}
    override fun stopSearch(){serial++;pending?.cancel();live.update{it.copy(searching=false)}}
    private var cursors=listOf<SearchCursor>()
    override fun search(query:String,source:Source?)=searchScoped(query,source?.let{setOf(it.id)},false)
    override fun searchScoped(query:String,sourceIds:Set<String>?,authorOnly:Boolean){
        stopSearch()
        val term=java.text.Normalizer.normalize(query.trim(),java.text.Normalizer.Form.NFKC)
        val snapshot=live.value
        cursors=snapshot.searchTargets(sourceIds).map(::SearchCursor)
        live.update{it.copy(query=term,searchSourceId=sourceIds?.singleOrNull(),searchScope=sourceIds?.toSet(),authorOnly=authorOnly,results=emptyList(),searchTotal=cursors.size,
            searched=0,searching=false,canLoadMore=false,searchFailed=0)}
        if(term.isNotEmpty()) runPage(true)
    }
    override fun moreSearch(){
        if(!live.value.searching && live.value.canLoadMore) runPage(false)
    }
    private fun runPage(first:Boolean){
        val stamp=++serial
        val term=live.value.query
        val prefs=live.value.prefs
        val targets=cursors.filter { it.available }
        val single=live.value.searchSourceId!=null
        val authorOnly=live.value.authorOnly
        live.update{it.copy(searched=0,searchTotal=targets.size,searching=true,canLoadMore=false,searchFailed=0)}
        pending=perform {
            try {
                if(first && !prefs.incognito) {
                    store.dao.addQuery(QueryRow(term,System.currentTimeMillis()))
                    store.dao.pruneQueries()
                }
                val metered=connectivity.isActiveNetworkMetered
                val slots=Semaphore(if(metered) 4 else 8)
                val rank=withContext(Dispatchers.Default){SearchRank(term)}
                val ranks=mutableMapOf<String,Int>()
                val known=if(first && authorOnly && !prefs.incognito)live.value.shelf.filter{
                    !it.privateShelf && (it.favorite || it.lastRead>0) && rank.authorMatches(it.book)
                }.groupBy{it.book.sourceId} else emptyMap()
                val words=withContext(Dispatchers.Default){org.matane.mobile.ui.searchVariants(term)}
                coroutineScope {
                    targets.map { cursor->launch {
                        var error=false
                        try {
                            if(cursor.waiting.isEmpty() && cursor.more){
                                val choices=cursor.word?.let(::listOf) ?: words
                                for(word in choices){
                                    val batch=slots.withPermit {
                                        withTimeoutOrNull(18000){withContext(Dispatchers.IO){
                                            if(authorOnly)discovery.authorSearch(cursor.source,word,cursor.page)
                                            else engine.searchPage(cursor.source,word,cursor.page)
                                        }}
                                            ?: error("搜索超时")
                                    }
                                    ensureActive()
                                    if(withContext(Dispatchers.Default) { batch.items.any {
                                        if(authorOnly)it.author.isBlank() || rank.authorMatches(it) else rank.score(it)<5
                                    } } || word==choices.last()){
                                        val local=known[cursor.source.id].orEmpty().map{it.book}
                                        withContext(Dispatchers.Default){ cursor.accept(word,SearchBatch(local+batch.items,batch.more),authorOnly) }
                                        break
                                    }
                                }
                            }
                            var checked=0
                            var published=0
                            val limit=if(single) 12 else 3
                            while(cursor.waiting.isNotEmpty() && checked<limit*2 && published<limit){
                                ensureActive()
                                val count=minOf(if(metered) 2 else 3,cursor.waiting.size,limit-published,limit*2-checked)
                                checked+=count
                                coroutineScope {
                                    repeat(count) {
                                        val hit=cursor.waiting.removeFirst()
                                        launch candidate@{
                                            val data=try {
                                                probes.withPermit {
                                                    withTimeoutOrNull(30000) { withContext(Dispatchers.IO){verifyHit(hit,prefs.incognito,if(authorOnly)rank else null)} }
                                                }
                                            } catch(cancel:CancellationException){throw cancel}
                                              catch(_:Exception){null} ?: return@candidate
                                            ensureActive()
                                            if(stamp!=serial || live.value.results.any{it.id==data.book.id})return@candidate
                                            remember(data)
                                            published++
                                            ranks[data.book.id]=rank.score(data.book)
                                            live.update { state-> state.copy(results=(state.results+data.book)
                                                .sortedBy{ranks[it.id] ?: rank.score(it)}) }
                                        }
                                    }
                                }
                            }
                            error=!authorOnly && checked>0 && published==0
                        }catch(cancel:CancellationException){throw cancel}
                        catch(_:Exception){error=true;cursor.more=false}
                        finally {
                            if(stamp==serial)live.update{it.copy(searched=it.searched+1,searchFailed=it.searchFailed+if(error)1 else 0)}
                        }
                    }}.joinAll()
                }
            }finally{
                if(stamp==serial)live.update{it.copy(searching=false,canLoadMore=targets.any{c->c.available})}
            }
        }
    }
    private suspend fun verifyHit(hit:Book,privateMode:Boolean,author:SearchRank?):Details?{
        val data=engine.details(hit)
        if(author!=null && !author.authorMatches(data.book))return null
        val list=data.chapters.filterNot{it.name.contains("🔒")}
        check(list.isNotEmpty())
        for(chapter in listOf(list.first(),list.last(),list[list.size/2]).distinct()){
            try {
                val page=files.pages(data.book,chapter).first()
                val file=files.file(data.book,chapter,0,page,incognito=privateMode)
                checkPixels(file.readBytes())
                return data
            } catch(cancel:CancellationException){throw cancel}
            catch(_:Exception){continue}
        }
        error("未能验证公开章节")
    }
    override fun sections(source:Source)=discovery.sections(source)
    override fun facets(source:Source)=discovery.facets(source)
    override suspend fun feed(source:Source,link:ShelfLink,page:Int,filters:Map<String,String>,refresh:Boolean)=
        withContext(Dispatchers.IO){discovery.load(source,link,page,filters,refresh)}
    override fun clearDiscovery()=discovery.clear()
    override suspend fun browseSection(source:Source,key:String,page:Int)=withContext(Dispatchers.IO){engine.section(source,key,page)}
    private fun remember(details:Details) {
        if(recent.size>60) recent.clear()
        recent[details.book.id]=details
    }
    override suspend fun browse(source:Source,page:Int)=withContext(Dispatchers.IO){engine.popular(source,page)}
    override suspend fun details(book:Book):Details=withContext(Dispatchers.IO){
        val stored=store.details(book.id)
        if (stored!=null && (state.value.shelf.any{it.book.id==book.id && it.favorite} || files.hasCachedChapters(book) || state.value.downloads.any{it.book.id==book.id && it.status==TaskStatus.DONE})) {
            // Reading a saved chapter should not wait for an online catalogue request.
            return@withContext stored
        }
        try {
            val data=recent[book.id] ?: engine.details(book).also(::remember)
            check(data.chapters.isNotEmpty()){"没有可阅读章节"}
            data
        } catch(e:CancellationException){throw e}
        catch(e:Exception){stored ?: throw e}
    }
    override suspend fun cover(book:Book)=files.cover(book,incognito=live.value.prefs.incognito)
    override fun privacy(book:Book,privateShelf:Boolean){perform{
        store.change(book) { it.copy(favorite=true,privateShelf=privateShelf) }
    }}
    override fun favorite(book:Book,enabled:Boolean,category:String){perform{
        val cached=if(enabled)recent[book.id] else null
        store.change(book,cached){it.copy(favorite=enabled,trackingPaused=enabled && it.trackingPaused,newChapters=if(enabled)it.newChapters else 0,privateShelf=enabled && it.privateShelf,category=if(enabled)category else "",updatedAt=System.currentTimeMillis(),latest=cached?.chapters?.readingOrder()?.lastOrNull()?.name ?: it.latest)}
        files.scheduleTrim()
        if(enabled && store.details(book.id)==null) {
            val data=details(book)
            store.change(book,data){it.copy(latest=data.chapters.readingOrder().lastOrNull()?.name.orEmpty())}
        }
    }}
    override fun addCategory(name:String){if(name.isNotBlank()) perform {store.dao.add(CategoryRow(name.trim()))}}
    override fun deleteCategory(name:String){perform{
        val entries=state.value.shelf.filter{it.category==name}
        store.db.withTransaction {
            entries.forEach { entry->store.change(entry.book){it.copy(category="")} }
            store.dao.delete(name)
        }
    }}
    override fun markSeen(book:Book){
        val observed=state.value.shelf.find{it.book.id==book.id}?.updatedAt ?: return
        perform{store.change(book){if(it.updatedAt==observed)it.copy(newChapters=0) else it}}
    }
    override fun track(book:Book,enabled:Boolean){perform{
        store.change(book){it.copy(trackingPaused=!enabled)}
    }}
    override fun refresh()=refreshShelf(false)
    override fun refreshPrivate()=refreshShelf(true)
    private fun refreshShelf(privateShelf:Boolean){
        if(live.value.refreshing)return
        live.update{it.copy(refreshing=true)}
        perform {
            try {
                val snapshot=state.value
                val result=app.tracker.check(privateShelf,snapshot.sources.mapTo(hashSetOf()){it.id},snapshot.prefs)
                recent.clear()
                if(!privateShelf){
                    val message=when {
                        result.failed>0 -> "新增 ${result.added} 话，${result.failed} 部未能检查"
                        result.added>0 -> "检查完成，新增 ${result.added} 话"
                        else -> "检查完成，暂未发现新章节"
                    }
                    live.update { it.copy(error=message) }
                }
            }finally{live.update{it.copy(refreshing=false)}}
        }
    }
    private val preferenceWrites=Mutex()
    private var opening:Job?=null
    override fun read(details:Details,start:Position){
        opening?.cancel()
        opening=perform {
            val book=details.book
            val settings=state.value.prefs
            val entry=state.value.shelf.find{it.book.id==book.id}
            if(!settings.incognito)store.change(book,details){it.copy(newChapters=0)}
            // A rapid reopen must observe all preceding edits, including a reset.
            val own=preferenceWrites.withLock {store.prefs(book.id)}
            currentCoroutineContext().ensureActive()
            val ordered=withContext(Dispatchers.Default) { details.chapters.readingOrder().asReversed() }
            active.value=ReaderSession(book,ordered,start,own ?: settings.reader,settings.volumeKeys,settings.incognito,entry?.bookmarks.orEmpty(),settings.reader,own!=null)
        }
    }
    fun readerActions(s:ReaderSession):ReaderActions=object:ReaderActions {
        override val warmSlots=if (app.getSystemService(android.app.ActivityManager::class.java).isLowRamDevice) 1 else 2
        override suspend fun pages(chapter:Chapter)=files.pages(s.book,chapter)
        override suspend fun pageFile(chapter:Chapter,index:Int,page:Page)=files.file(s.book,chapter,index,page,incognito=s.incognito)
        override fun save(position:Position) {
            if(s.incognito)return
            val time=System.currentTimeMillis()
            val name=s.chapters.firstOrNull{it.url==position.chapterUrl}?.name.orEmpty()
            app.scope.launch(Dispatchers.Main.immediate) {
                store.change(s.book){if(it.lastRead>time) it else it.copy(lastRead=time,position=position,chapterNames=it.chapterNames+(position.chapterUrl to name))}
            }
        }
        override fun preferences(prefs:ReaderPrefs){
            active.update{it?.copy(prefs=prefs, customized=true)}
            perform{preferenceWrites.withLock {store.change(s.book,prefs=prefs)}}
        }
        override fun resetPreferences(){
            active.update{it?.copy(prefs=it.defaults,customized=false)}
            perform{preferenceWrites.withLock {store.dao.resetReader(s.book.id)}}
        }
        override fun addToShelf(){
            if(state.value.shelf.none{it.book.id==s.book.id && it.favorite}){
                perform{store.change(s.book,Details(s.book,s.chapters)){it.copy(favorite=true,trackingPaused=false,
                    latest=s.chapters.readingOrder().lastOrNull()?.name.orEmpty(),updatedAt=System.currentTimeMillis())}}
            }
        }
        override fun close(){ opening?.cancel();active.value=null;files.scheduleTrim() }
    }
    override fun download(details:Details,chapters:List<Chapter>){perform{
        store.change(details.book,details)
        for(chapter in chapters.distinctBy{it.url}) {
            val old=store.dao.job(details.book.id,chapter.url)?.record?.decode<Download>()
            if(old==null || old.status==TaskStatus.FAILED || old.status==TaskStatus.PAUSED)files.enqueue(details.book,chapter)
        }
    }}
    override fun pause(item:Download){perform{files.stop(item,false)}}
    override fun resume(item:Download){perform{files.enqueue(item.book,item.chapter)}}
    override fun remove(item:Download){perform{withContext(Dispatchers.IO){files.stop(item,true)}}}
    override fun removeHistory(book:Book){perform{store.change(book){it.copy(position=null,lastRead=0)}}}
    override fun clearHistory(){perform{
        store.db.withTransaction {state.value.shelf.filter{it.lastRead>0 && !it.privateShelf}.forEach{entry->store.change(entry.book){it.copy(position=null,lastRead=0)}}}
    }}
    override fun clearBookCache(key:String) {
        if (files.stats.value.books.none{it.key==key}) return
        clearStored(key)
    }
    override fun clearCache(keepShelf:Boolean)=clearStored(null,keepShelf)
    private fun clearStored(key:String?,keepShelf:Boolean=false) {
        if(live.value.cacheBusy) return
        live.update{it.copy(cacheBusy=true)}
        perform {
            try {
                if(key==null) files.trimCache(true,keepShelf) else files.clearBookCache(key)
                recent.clear()
                val stats=files.stats.value
                live.update{it.copy(cacheBytes=stats.bytes,cachedPages=stats.pages,cachedCovers=stats.covers,
                    bookCaches=stats.books,error=if(keepShelf)"已保留书架缓存和下载" else if (key==null) "漫画缓存已清理，已下载的章节已保留" else "已清理所选缓存，保留阅读进度和下载")}
            } finally {live.update{it.copy(cacheBusy=false)}}
        }
    }
}
