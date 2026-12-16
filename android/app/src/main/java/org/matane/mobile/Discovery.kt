package org.matane.mobile

import android.content.Context
import android.os.SystemClock
import com.dokar.quickjs.quickJs
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.*
import org.json.*
import org.jsoup.Jsoup
import org.matane.mobile.engine.*
import org.matane.mobile.providers.*
import org.matane.mobile.rules.RuleUpdates
import java.util.concurrent.ConcurrentHashMap

internal data class SourceHome(val links:List<ShelfLink>,val facets:List<Facet>,val enabled:Boolean)

internal fun parseHomes(bytes:ByteArray):Map<String,SourceHome> {
    require(bytes.size<=256*1024)
    val root=JSONObject(bytes.decodeToString())
    require(root.getInt("version")==2)
    val sources=root.getJSONObject("sources")
    val safe=Regex("[a-zA-Z0-9_]{1,40}")
    return sources.keys().asSequence().associateWith { id ->
        val spec=sources.getJSONObject(id)
        val links=spec.getJSONArray("sections").objectsList().map {
            ShelfLink(it.getString("title"),it.getString("key"),it.getString("kind"),it.optInt("limit",12).coerceIn(3,24))
        }
        require(links.size<=40 && links.distinctBy{it.key}.size==links.size &&
            links.all{it.key.isNotBlank() && it.label.length in 1..24 && it.kind in setOf("home","rank","latest","category")})
        val facets=spec.optJSONArray("facets")?.objectsList().orEmpty().map {
            val values=it.getJSONObject("values")
            Facet(it.getString("title"),it.getString("key"),values.keys().asSequence().associateWith { v ->
                require(v.matches(safe))
                values.getString(v)
            })
        }
        require(facets.all{it.key.matches(safe)} && facets.distinctBy{it.key}.size==facets.size)
        SourceHome(links,facets,spec.optBoolean("enabled",true))
    }
}

internal class Discovery(context:Context,private val engine:CatalogEngine) {
    private val assets=context.applicationContext.assets
    private val overlay by lazy { RuleUpdates.assets(context.applicationContext) }
    private fun asset(name:String)=overlay[name] ?: assets.open("sources/$name").use{it.readBytes()}
    private val homes by lazy {
        runCatching {parseHomes(asset("discovery.json"))}.getOrElse {
            parseHomes(assets.open("sources/discovery.json").use{it.readBytes()})
        }
    }
    private val rows by lazy { JSONObject(asset("catalog.json").decodeToString()).getJSONArray("rows").objectsList().associateBy{it.getString("id")} }
    private val tuku by lazy {HtmlProvider(Template.TUKU)}
    private val sessions=ConcurrentHashMap<String,Requests>()
    private val dogPages=ConcurrentHashMap<Int,String>()
    private val slots=Semaphore(4)
    private val locks=Array(128){Mutex()}
    private data class Key(val source:String,val route:String?,val section:String,val filters:Map<String,String>,val page:Int)
    private data class CachedFeed(val expires:Long,val result:SearchBatch)
    private val cache=object:LinkedHashMap<Key,CachedFeed>(80,0.75f,true) {
        override fun removeEldestEntry(eldest:MutableMap.MutableEntry<Key,CachedFeed>?)=size>96
    }
    @Volatile private var epoch=0
    fun clear()=synchronized(cache){epoch++;cache.clear();dogPages.clear()}
    private fun home(source:Source)=homes[if(source.id==JM_ID && engine.activeRoute(source.id) in JmConfig.hosts) "jinman/api" else source.id]
    fun enabled(source:Source)=home(source)?.enabled!=false
    fun sections(source:Source)=home(source)?.links ?: engine.sections(source)
    fun facets(source:Source)=home(source)?.facets.orEmpty()
    suspend fun load(source:Source,link:ShelfLink,page:Int,filters:Map<String,String> = emptyMap(),refresh:Boolean=false):SearchBatch {
        require(page>=1 && link in sections(source))
        require(filters.all { (k,v)->link.kind=="category" && facets(source).any{it.key==k && v in it.values} })
        val key=Key(source.id,engine.activeRoute(source.id),link.key,filters.toSortedMap(),page)
        val generation=epoch
        return locks[key.hashCode().and(Int.MAX_VALUE)%locks.size].withLock {
            val hit=synchronized(cache){ cache[key] }
            if(!refresh && hit!=null && hit.expires>SystemClock.elapsedRealtime()) return@withLock hit.result
            val batch=slots.withPermit {
                check(key.route==engine.activeRoute(source.id))
                val result=fetch(source,link,page,key.filters,key.route)
                check(key.route==engine.activeRoute(source.id))
                result.copy(items=result.items.filter{it.url.isNotBlank() && it.title.isNotBlank() && it.sourceId==source.id}.distinctBy(Book::id))
            }
            val minutes=when(link.kind){"latest"->10;"rank"->60;else->120}
            synchronized(cache){
                if(generation==epoch){
                    if(refresh && page==1) cache.keys.removeAll{it.copy(page=1)==key}
                    if(batch.items.isNotEmpty()) cache[key]=CachedFeed(SystemClock.elapsedRealtime()+minutes*60000L,batch)
                }
            }
            batch
        }
    }
    private suspend fun fetch(source:Source,link:ShelfLink,page:Int,filters:Map<String,String>,route:String?):SearchBatch {
        val id=source.id
        val key=link.key
        if(id.startsWith("copymanga-") && key in setOf("copyLatest","copyCategory")) return copyList(id,key,page,filters)
        if(id==MANWA_ID && key in setOf("newRank","endRank")){
            if(page!=1)return SearchBatch(emptyList(),false)
            val host=requireNotNull(route)
            require(host in engine.routes[id].orEmpty())
            val dom=Jsoup.parse(web(host,"/rank"),"https://$host/")
            val rank=if(key=="newRank") 1 else 3
            return SearchBatch(dom.select("#rankList_$rank > a[title][href^=/book/]").map{
                Book(id,it.attr("href"),it.attr("title"),it.art())
            },false)
        }
        // QuickJS contexts are short-lived. Keep the site's opaque pagination links
        // alongside the cache and never follow a link to a different host.
        if(id=="dogemanga-zh-local/zh"){
            val host="dogemanga.com"
            val path=if(page==1)"/_search" else dogPages[page] ?: error("请重新加载第一页")
            val result=JSONObject(web(host,path,mapOf("X-Requested-With" to "XMLHttpRequest")))
            val cards=result.getJSONArray("manga_cards")
            val dom=Jsoup.parse((0 until cards.length()).joinToString(""){cards.getString(it)},"https://$host/")
            val books=dom.select(".site-card[data-manga-id]").map{card->
                Book(id,"/m/"+term(card.attr("data-manga-id")),card.selectFirst(".site-card__manga-title")?.text().orEmpty(),card.art())
            }
            val next=result.optString("next","").removePrefix("https://$host")
            if(page==1)dogPages.clear()
            val more=next.startsWith("/_search?") && next!=path
            if(more)dogPages[page+1]=next
            return SearchBatch(books,more)
        }
        if(id=="ppcat-a5d292bd82e320/main" && key=="region"){
            val host="www.manhuagui.com"
            val region=filters["region"]?.let{"$it/"}.orEmpty()
            val doc=Jsoup.parse(web(host,"/list/${region}index_p$page.html"),"https://$host/")
            val books=doc.select("a.bcover[title][href^=/comic/]").map{a->
                Book(id,a.absUrl("href"),a.attr("title"),a.art())
            }
            return SearchBatch(books,books.isNotEmpty())
        }
        if(id=="curated/zaiman"){
            if(page!=1)return SearchBatch(emptyList(),false)
            val host="www.zaimanhua.com"
            val path=when(key){"zRank"->"/rank";"zUpdate"->"/update";else->"/"}
            val doc=Jsoup.parse(web(host,path),"https://$host/")
            val books=doc.select("a[href*=/info/]:has(img),a[href*=/details/]:has(img)").mapNotNull{a->
                val slug=a.attr("href").substringAfterLast('/').removeSuffix(".html")
                if(!slug.matches(Regex("[a-zA-Z0-9_~-]+")))return@mapNotNull null
                val title=a.attr("title").ifBlank{a.selectFirst("img")?.attr("alt").orEmpty().removeSuffix("漫画封面").trim()}
                if(title.isBlank() || a.art().isBlank())return@mapNotNull null
                Book(id,"/api/v1/comic2/comic/detail?comic_py="+term(slug),title,a.art())
            }
            return SearchBatch(books,false)
        }
        if((id.startsWith("dm5-")||id.startsWith("jisumanhua-")) && key.startsWith("dm")){
            val host=if(id.startsWith("dm5-"))"www.dm5.com" else "www.1kkk.com"
            if(key=="dmNew" && page!=1)return SearchBatch(emptyList(),false)
            val code=when(key){"dmEnd"->"st2";"dmOngoing"->"st1";else->"pay0"}
            val path=if(key=="dmNew")"/manhua-new/" else "/manhua-list-$code"+(if(page>1)"-p$page" else "")+"/"
            val doc=Jsoup.parse(web(host,path,mapOf("Accept-Language" to "zh-TW")),"https://$host/")
            val books=doc.select(".mh-item").mapNotNull { tile->
                val a=tile.selectFirst(".title > a[href^=/manhua]")?:return@mapNotNull null
                val cover=tile.selectFirst(".mh-cover")?.attr("style").orEmpty().substringAfter("url(","").substringBefore(")").trim().trim(39.toChar(),34.toChar())
                Book(id,a.attr("href"),a.text(),cover.ifBlank{tile.art()})
            }
            return SearchBatch(books,key!="dmNew" && books.isNotEmpty())
        }
        if(id=="curated/kuaikan") {
            if(page!=1)return SearchBatch(emptyList(),false)
            val host="www.kuaikanmanhua.com"
            val doc=Jsoup.parse(web(host,if(key=="kkRank")"/ranking/" else "/"),"https://$host/")
            val anchors=doc.select("a[href^=/web/topic/]").groupBy{it.attr("href")}
            return SearchBatch(anchors.mapNotNull { (path,links)->
                val number=path.substringAfterLast('/').toLongOrNull() ?:return@mapNotNull null
                val title=links.firstNotNullOfOrNull{a->
                    a.parent()?.parent()?.selectFirst(".RankIcon + span, .title > span")?.text()?.takeIf(String::isNotBlank)
                } ?: links.filter{it.selectFirst("img")==null}.map{it.text()}.filter(String::isNotBlank).minByOrNull{it.length}
                    ?: return@mapNotNull null
                val url="/mobile/$number/list/"
                val creator=links.firstNotNullOfOrNull{it.parent()?.parent()?.selectFirst(".author")?.text()}.orEmpty()
                Book(id,url,title,"https://m.kuaikanmanhua.com$url",creator,category="条漫")
            },false)
        }
        if(key=="latest" && id!=JM_ID)return latest(id,page)
        val path=if(key=="/classify" && filters.isNotEmpty()) key+"?"+filters.entries.joinToString("&"){it.key+"="+it.value} else key
        val books=if(key=="popular")engine.popular(source,page) else engine.section(source,path,page)
        return SearchBatch(books,books.isNotEmpty() && !id.startsWith("dongman-") && id!=MANWA_ID && (!id.startsWith("curated/") || key=="/classify"))
    }

    private suspend fun web(host:String,path:String,extra:Map<String,String> = emptyMap()):String {
        val client=sessions.computeIfAbsent(host){Requests(500,host)}
        val headers=JSONObject(mapOf("Referer" to "https://$host/")+extra)
        val result=client.http(JSONObject().put("url","https://$host$path").put("headers",headers))
        check(result.getInt("status")==200)
        return result.getString("body")
    }
    suspend fun authorSearch(source:Source,word:String,page:Int):SearchBatch {
        if(source.id=="curated/tuku")return tuku.lookup(word,page,true)
        if(!source.id.startsWith("copymanga-"))return engine.searchPage(source,word,page)
        val offset=(page-1)*30
        val raw=web("api.copy4000.com","/api/v3/search/comic?limit=30&offset=$offset&platform=1&q=${term(word)}&q_type=author",
            mapOf("platform" to "1","version" to "2026.10.16","Referer" to "https://www.copy4000.com/"))
        val result=JSONObject(raw)
        check(result.getInt("code")==200)
        val data=JSONObject(result.getString("results"))
        val books=data.getJSONArray("list").objectsList().map{
            Book(source.id,it.getString("path_word"),it.getString("name"),it.optString("cover")).withMetadata(it)
        }
        return SearchBatch(books,offset+books.size<data.getInt("total"))
    }

    private suspend fun copyList(id:String,key:String,page:Int,filters:Map<String,String>):SearchBatch {
        val offset=(page-1)*30
        val order=if(key=="copyLatest")"datetime_updated" else filters["ordering"]?:"popular"
        val theme=filters["theme"]?.let{"&theme=$it"}.orEmpty()
        val raw=web("api.copy4000.com","/api/v3/comics?limit=30&offset=$offset&ordering=-$order$theme",
            mapOf("platform" to "1","version" to "2026.10.16","Referer" to "https://www.copy4000.com/"))
        val root=JSONObject(raw)
        check(root.getInt("code")==200)
        val data=JSONObject(root.getString("results"))
        val books=data.getJSONArray("list").objectsList().map{
            Book(id,it.getString("path_word"),it.getString("name"),it.optString("cover"),it.optString("author_alias")).withMetadata(it)
        }
        return SearchBatch(books,offset+books.size<data.getInt("total"))
    }

    // Keep the audited reader engine unchanged. Only call the optional list method
    // from an installed bundle, with the same host, hash check and memory ceiling.
    private suspend fun latest(id:String,page:Int):SearchBatch {
        val row=rows.getValue(id)
        require(row.optString("route").isBlank())
        val session=sessions.computeIfAbsent(id){ Requests(row.getLong("interval"),"") }
        val key=row.getString("key")
        val name=row.getString("bundle")+".js"
        val bytes=asset(name)
        check(bytes.hash()==row.getString("sha"))
        val script="globalThis.__sourceInfos="+JSONObject().put(key,row)+";\n"+asset("host.js").decodeToString()+"\n"+
            bytes.decodeToString()+"\n;__call("+JSONObject.quote(key)+",'getLatest','[$page]')"
        val raw=withTimeoutOrNull(65000) {
            quickJs(Dispatchers.IO) {
                memoryLimit=48L shl 20
                RuleHost(session).install(this)
                awaitString(script,name)
            }
        } ?: error("更新列表请求超时")
        val result=JSONObject(raw)
        return SearchBatch(result.getJSONArray("items").objectsList().map{
            Book(id,it.getString("url"),it.getString("title"),it.optString("thumbnailUrl",""),it.optString("author",""),category=it.optString("category",""))
        },result.optBoolean("hasNextPage",true))
    }
}
