package org.matane.mobile.providers

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.matane.mobile.*
import org.matane.mobile.engine.Requests
import java.net.URLEncoder

internal fun term(s:String):String=URLEncoder.encode(s,"UTF-8").replace("+","%20")
internal fun Element.art():String {
    val image=if(hasAttr("data-original")||hasAttr("data-src")) this else selectFirst("img,amp-img")?:this
    return listOf("data-original","data-src","src").firstNotNullOfOrNull { attr ->
        if(image.attr(attr).isBlank())null else image.absUrl(attr).takeIf { it.startsWith("https://") }
    }.orEmpty()
}
internal abstract class Provider(val id:String,name:String,val domain:String,adult:Boolean=false) {
    val source=Source(id,name,adult)
    protected val root="https://$domain"
    private val network=Requests(500,domain)
    open val sections = emptyList<ShelfLink>()
    protected fun absolute(path:String)=root.toHttpUrl().resolve(path)?.also {
        require(it.isHttps && it.host==domain && it.port==443 && it.username.isEmpty() && it.password.isEmpty())
    }?.toString() ?: error("地址无效")
    protected suspend fun get(path:String):String {
        val result=network.http(JSONObject().put("url",absolute(path)).put("headers",JSONObject().put("Referer","$root/").put("User-Agent",mobileUA)))
        check(result.getInt("status")==200){"HTTP "+result.getInt("status")}
        return result.getString("body")
    }
    protected suspend fun doc(path:String):Document {
        val text=get(path)
        return withContext(Dispatchers.Default) {
            Jsoup.parse(text,absolute(path)).also {
                check(it.selectFirst("#challenge-form,.g-recaptcha")==null && !it.title().contains("Just a moment")){"站点需要验证"}
            }
        }
    }
    open suspend fun picture(url:String,headers:Map<String,String> = emptyMap()):ByteArray {
        val u=url.toHttpUrl()
        require(u.isHttps && u.port==443 && u.username.isEmpty() && u.password.isEmpty())
        return network.image(url,mapOf("Referer" to "$root/","User-Agent" to mobileUA),headers)
    }
    abstract suspend fun search(word:String,page:Int):SearchBatch
    abstract suspend fun details(book:Book):Details
    abstract suspend fun pages(chapter:Chapter):List<Page>
    open suspend fun browse(key:String,page:Int):List<Book> = emptyList()
    protected fun pictures(urls:List<String>,chapter:String)=urls.distinct().filter{it.startsWith("https://")}
        .map { Page(it,mapOf("Referer" to absolute(chapter))) }.also{check(it.isNotEmpty()){"本章暂无公开图片"}}
    companion object {
        const val mobileUA="Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/139.0.0.0 Mobile Safari/537.36"
    }
}

internal enum class Template(val key:String,val title:String,val host:String,val path:String,val cards:String,val chapters:String,val images:String) {
    BAOZI("baozi","包子漫画","cn.bzmanga.com","/search?q={q}",".comics-card a.comics-card__poster", "a.comics-chapters__item[href*=page_direct]",".comic-contain amp-img[data-src],amp-img.comic-contain__item[data-src]"),
    TUKU("tuku","图库漫画","www.tuku.cc","/search?title={q}&page={p}","a.manga-bg[href^=/manga-]","a.chapter-item[href^=/chapter]",".container img[data-original]"),
    ZYMK("zymk","知音漫客","m.zymk.cn","/sort/all.html?key={q}",".comic-sort .item a[title],a.item[title]",".chapterlist a",""),
}
internal class HtmlProvider(private val site:Template):Provider("curated/"+site.key,site.title,site.host) {
    override val sections=when(site){
        Template.BAOZI -> listOf(ShelfLink("首页推荐","/index2"),ShelfLink("最新上架","/list/new"),ShelfLink("分类","/classify"))
        Template.TUKU -> listOf(ShelfLink("首页推荐","/"),ShelfLink("人气榜","/rank/"),ShelfLink("最新更新","/update/"),ShelfLink("已完结","/comics-status2/"),ShelfLink("连载中","/comics-status1/"))
        Template.ZYMK -> listOf(ShelfLink("最新更新","/update/"))
    }+super.sections
    override suspend fun browse(key:String,page:Int):List<Book> {
        if(!key.startsWith('/'))return super.browse(key,page)
        val classify=site==Template.BAOZI && key.substringBefore('?')=="/classify"
        require(classify || sections.any{it.key==key})
        if(page>1 && !classify)return emptyList()
        val doc=doc(if(classify) key+(if('?' in key) "&" else "?")+"page=$page" else key)
        return books(doc,when(site){
            Template.BAOZI -> "a.comics-card__poster"
            Template.TUKU -> "a[href^=/manga-]:has(img)"
            Template.ZYMK -> "a[title]:has(img[data-src])"
        })
    }
    private fun books(d:Document,selector:String=site.cards):List<Book> = d.select(selector).mapNotNull { a->
        val href=a.absUrl("href").takeIf{it.startsWith("$root/")} ?:return@mapNotNull null
        val title=a.selectFirst(".tit")?.text()?.trim().orEmpty().ifBlank{a.attr("title").substringBefore(',').trim()}.ifBlank{a.selectFirst("img")?.attr("alt").orEmpty()}.ifBlank{a.text()}
        val cover=a.art()
        if(title.isBlank() || site==Template.TUKU && cover.isBlank()) null
        else Book(id,href.removePrefix(root),title,cover)
    }.distinctBy(Book::id)
    override suspend fun search(word:String,page:Int)=lookup(word,page,false)
    suspend fun lookup(word:String,page:Int,byAuthor:Boolean):SearchBatch{
        if(page>1 && "{p}" !in site.path)return SearchBatch(emptyList(),false)
        val suffix=if(byAuthor && site==Template.TUKU)"&language=1&f=2" else ""
        val d=doc(site.path.replace("{q}",term(word)).replace("{p}",page.toString())+suffix)
        val items=books(d)
        return SearchBatch(items,items.isNotEmpty() && "{p}" in site.path &&
            d.select("a[href]").any{it.attr("href").contains("page="+(page+1)) || it.text().contains("下一页")})
    }
    override suspend fun details(book:Book):Details {
        val d=doc(book.url)
        val chapters=d.select(site.chapters).mapNotNull { a->
            val url=a.absUrl("href").takeIf{it.startsWith("$root/")} ?:return@mapNotNull null
            val name=a.selectFirst("span,.ellipsis,p")?.text().orEmpty().ifBlank{a.text()}.ifBlank{a.attr("title")}
            if(name.isBlank()) null else Chapter(url.removePrefix(root),name)
        }.distinctBy(Chapter::url)
        return Details(book.copy(description=d.selectFirst("meta[name=description]")?.attr("content").orEmpty()).withDocument(d),chapters)
    }
    override suspend fun pages(chapter:Chapter):List<Page> {
        val d=doc(chapter.url)
        val urls=when(site){
            Template.ZYMK->{
                val raw=d.html()
                val path=Regex("""dr_original:\s*"([^"]+)"""").find(raw)?.groupValues?.get(1)?:error("未找到正文")
                val end=Regex("""end_var:\s*(\d+)""").find(raw)?.groupValues?.get(1)?.toIntOrNull()?:0
                require(end in 1..1500)
                (1..end).map{"https://mhpic.yyhao.com/comic/$path$it.jpg-zymk.high.webp"}
            }
            else->d.select(site.images).map { it.art() }
        }
        return pictures(urls,chapter.url)
    }
}

internal class Kuaikan:Provider("curated/kuaikan","快看漫画","m.kuaikanmanhua.com"){
    override suspend fun search(word:String,page:Int):SearchBatch {
        val data=JSONObject(get("/search/mini/topic/title_and_author?page=$page&size=24&q="+term(word)))
        val row=data.optJSONArray("hits")?:data.optJSONObject("data")?.optJSONArray("topics")
        val books=row?.objectsList().orEmpty().mapNotNull { t->
            val i=t.optLong("topic_id",t.optLong("id"))
            if(i<1 || t.optString("title").isBlank())null else Book(id,"/mobile/$i/list/",t.getString("title"),
                t.optString("vertical_image_url"),t.optString("author_name"),category="条漫").withMetadata(t)
        }
        return SearchBatch(books,books.isNotEmpty() && page*24<data.optInt("total",0))
    }
    override suspend fun details(book:Book):Details {
        val d=doc(book.url)
        val cs=d.select("a.chapter[href^=/mobile/comics/]").map { a->
            Chapter(a.attr("href"),a.attr("title").ifBlank{a.text()})
        }.distinctBy(Chapter::url).asReversed()
        val author=d.select(".authors > div").map{it.text().trim()}.filter{it.isNotBlank()}.distinct().joinToString("、")
            .ifBlank{d.selectFirst(".authors,.author,.authorName,.nickname,.author_name,.topicAuthor")?.text().orEmpty()}
        return Details(book.copy(description=d.selectFirst("meta[name=description]")?.attr("content").orEmpty()).withLabels(author).withDocument(d),cs)
    }
    override suspend fun pages(chapter:Chapter)=pictures(doc(chapter.url).select(".ComicPics img[data-src]").map{it.absUrl("data-src")},chapter.url)
}

internal class Zai:Provider("curated/zaiman","再看漫画","v4api.zaimanhua.com"){
    private suspend fun data(path:String)=JSONObject(get(path+"&channel=pc&app_name=zmh&version=1.0.0&timestamp=0&uid=0")).getJSONObject("data")
    override suspend fun search(word:String,page:Int):SearchBatch{
        val d=data("/app/v1/search/index?keyword="+term(word)+"&source=0&page=$page&size=24")
        val list=d.getJSONArray("list").objectsList().mapNotNull { r->
            val slug=r.optString("comic_py","")
            if(slug.isBlank())null else Book(id,"/api/v1/comic2/comic/detail?comic_py="+term(slug),r.getString("title"),r.optString("cover"),r.optString("authors"),category=if(r.optInt("islong")==1)"条漫" else null).withMetadata(r)
        }
        return SearchBatch(list,list.isNotEmpty() && page*24<d.optInt("total"))
    }
    override suspend fun details(book:Book):Details{
        val d=data(book.url).getJSONObject("comicInfo")
        val cid=d.getLong("id")
        val cs=d.getJSONArray("chapterList").objectsList().flatMap{it.getJSONArray("data").objectsList()}
            .sortedByDescending{it.optInt("chapter_order")}.map{
                Chapter("/api/v1/comic2/chapter/detail?comic_id=$cid&chapter_id="+it.getLong("chapter_id"),it.getString("chapter_title"))
            }.distinctBy(Chapter::url)
        return Details(book.copy(description=d.optString("description","")).withMetadata(d).withLabels(tags=d.valuesFor("tag","type","classify")),cs)
    }
    override suspend fun pages(chapter:Chapter):List<Page>{
        val list=data(chapter.url).getJSONObject("chapterInfo").getJSONArray("page_url")
        return pictures((0 until list.length()).map{list.getString(it)},chapter.url)
    }
}

internal class ExtraCatalog(private val context:Context?=null) {
    private val providers=java.util.concurrent.ConcurrentHashMap(verifiedProviders().associateBy { it.id })
    private val config=context?.let { android.util.AtomicFile(java.io.File(it.noBackupFilesDir,"approved-css.json")) }
    init {
        config?.let { file->runCatching {
            val records=org.json.JSONArray(file.readFully().decodeToString())
            records.objectsList().forEach { entry->
                val custom=CssProvider(entry)
                providers[custom.id]=custom
            }
        } }
    }
    @Synchronized fun install(item:CssProvider?,id:String){
        val file=checkNotNull(config)
        val custom=providers.values.filterIsInstance<CssProvider>().filter { it.id!=id }+listOfNotNull(item)
        require(custom.size<=32)
        val bytes=org.json.JSONArray(custom.map{it.rule}).toString().toByteArray()
        val stream=file.startWrite()
        try {stream.write(bytes);file.finishWrite(stream)}
        catch(e:Exception){file.failWrite(stream);throw e}
        if(item==null) providers.remove(id) else providers[id]=item
    }
    fun sources()=providers.values.map { it.source }.sortedBy{it.name}
    operator fun get(id:String)=providers[id]
    companion object {
        fun candidates()=Template.entries.map { HtmlProvider(it) }+listOf(Kuaikan(),Zai())
        // Candidates are not visible until a complete on-device chapter audit passes.
        fun verifiedProviders():List<Provider> = candidates().filter { it.id in setOf(
            "curated/baozi","curated/tuku","curated/kuaikan","curated/zymk","curated/zaiman"
        ) }
    }
}
