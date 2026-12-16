package org.matane.mobile.providers

import android.content.Context
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.concurrent.TimeUnit
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import org.jsoup.nodes.Element
import org.matane.mobile.*
import org.matane.mobile.engine.hash

private const val LIMIT=10*1024*1024
private fun readJson(input:InputStream):String {
    val data=ByteArrayOutputStream()
    val chunk=ByteArray(16384)
    while(true){
        val n=input.read(chunk)
        if(n<0)break
        require(data.size()+n<=LIMIT){"文件超过 10 MB"}
        data.write(chunk,0,n)
    }
    return data.toString("UTF-8").removePrefix("\uFEFF")
}
private fun safeHost(link:HttpUrl):String {
    require(link.isHttps && link.port==443 && link.username.isBlank() && link.password.isBlank())
    val h=link.host
    require(h.matches(Regex("[a-z0-9-]+(?:\\.[a-z0-9-]+)*\\.[a-z]{2,24}")) &&
        listOf(".localhost",".local",".internal",".lan",".home",".arpa").none(h::endsWith)){"需要公开 HTTPS 域名"}
    return h
}

internal data class ImportPreview(val ready:List<CssProvider>,val existing:List<String>,val skipped:Int)
internal object RuleImport {
    private val supported=mapOf(
        "www.cdnhjk.net" to JM_ID,"www.cdnutc.cc" to JM_ID,
        "cn.bzmanga.com" to "curated/baozi","cn.baozimhcn.com" to "curated/baozi",
        "m.kuaikanmanhua.com" to "curated/kuaikan","manhua.zaimanhua.com" to "curated/zaiman",
        "m.zymk.cn" to "curated/zymk","www.tuku.cc" to "curated/tuku",
        "www.mangabz.com" to "mangabz-zh-local/bz","www.xmanhua.com" to "mangabz-zh-local/xm",
        "manga.bilibili.com" to "bilibili-zh-local/zh","ac.qq.com" to "tencent-zh-local/zh",
        "m.kanman.com" to "kanman-zh-local/zh","xapi.xinmanhua.net" to "xinmanhua-zh-local/zh",
        "www.mkzhan.com" to "mkzhan-zh-local/zh","comic.mkzcdn.com" to "mkzhan-zh-local/app")
    fun file(context:Context,uri:Uri)=checkNotNull(context.contentResolver.openInputStream(uri)).use(::readJson)
    fun download(link:String):String {
        var url=link.trim().toHttpUrl()
        val host=safeHost(url)
        val client=OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
            .callTimeout(20,TimeUnit.SECONDS).dns(object:Dns{
                override fun lookup(hostname:String)=Dns.SYSTEM.lookup(hostname).filter(org.matane.mobile.routes.RouteProbe::publicAddress)
                    .ifEmpty{throw java.net.UnknownHostException()}
            }).build()
        repeat(3) {
            client.newCall(Request.Builder().url(url).build()).execute().use { r->
                if(r.isSuccessful)return readJson(checkNotNull(r.body).byteStream())
                check(r.isRedirect){"HTTP "+r.code}
                val next=url.resolve(r.header("Location").orEmpty())?:error("无效订阅")
                val domain=safeHost(next)
                require(domain==host || (host=="www.yck2027.vip"&&domain.endsWith(".jsdelivr.net"))){"订阅重定向到其他域名"}
                url=next
            }
        }
        error("跳转次数过多")
    }
    fun parse(text:String,inventory:List<Source>):ImportPreview {
        require(text.length<=LIMIT)
        val parsed=JSONTokener(text).nextValue()
        val list=when(parsed){is JSONObject->listOf(parsed);is JSONArray->parsed.objectsList();else->error("不支持的格式")}
        require(list.size in 1..1500)
        val known=mutableSetOf<String>()
        val ready=linkedMapOf<String,CssProvider>()
        var skipped=0
        for(r in list){
            if(r.optInt("bookSourceType",-1)!=2 && !r.optString("bookSourceGroup").contains("漫画"))continue
            val url=r.optString("bookSourceUrl","").substringBefore('#')
            val native=supported[runCatching{url.toHttpUrl().host}.getOrNull()]
            val existing=inventory.find{it.id==native}
            if(existing!=null){ known+=existing.name;continue }
            runCatching {
                val clean=JSONObject()
                for(key in listOf("bookSourceUrl","bookSourceName","searchUrl","ruleSearch","ruleToc","ruleContent","exploreUrl")){
                    if(r.has(key))clean.put(key,r[key])
                }
                require(!r.has("loginUrl") && r.optString("jsLib").isBlank() && r.optString("header").isBlank())
                val item=CssProvider(clean)
                ready[item.id]=item
            }.onFailure { skipped++ }
        }
        return ImportPreview(ready.values.toList(),known.toList(),skipped)
    }
}

internal class CssProvider(val rule:JSONObject):Provider(
    "import/"+rule.getString("bookSourceUrl").substringBefore('#').trimEnd('/').toByteArray().hash().take(24),
    rule.getString("bookSourceName").trim().take(48),safeHost(rule.getString("bookSourceUrl").toHttpUrl()),true) {
    private val query=rule.getString("searchUrl")
    private val search=rule.getJSONObject("ruleSearch")
    private val toc=rule.getJSONObject("ruleToc")
    private val content=rule.getJSONObject("ruleContent").getString("content")
    private val explore=rule.optString("exploreUrl","")
    override val sections = if(explore.isBlank()) emptyList() else listOf(ShelfLink("站内推荐","explore"))
    private fun selector(value:String):String {
        val css=value.removePrefix("@css:").replace(Regex("""(^|@)class\."""),"$1.")
            .replace(Regex("""(^|@)id\."""),"$1#").replace(Regex("""(^|@)tag\."""),"$1").replace('@',' ')
        require(css.length<=180 && css.matches(Regex("""[a-zA-Z0-9#._ >,\-\[\]="'^*]+""")))
        return css
    }
    private fun field(e:Element,key:String):String{
        val target=if('@' in key)e.selectFirst(selector(key.substringBeforeLast('@'))) ?:return "" else e
        return when(val attr=key.substringAfterLast('@')){
            "text"->target.text()
            "ownText"->target.ownText()
            "href","src","data-src","data-original"->target.absUrl(attr)
            "title","alt"->target.attr(attr)
            else->error("不支持的字段")
        }
    }
    init {
        val raw=rule.toString()
        require(raw.length<=16384 && source.name.isNotEmpty())
        require(!Regex("""(?:@js:|<js|javascript:|java\.|eval\(|webview|\\u00|##|<script|imageDecode)""",RegexOption.IGNORE_CASE).containsMatchIn(raw))
        require("{{key}}" in query && !query.contains(",{"))
        absolute(query.replace("{{key}}","a").replace("{{page}}","1"))
        if(explore.isNotBlank())absolute(explore.replace("{{page}}","1"))
        selector(search.getString("bookList"));selector(toc.getString("chapterList"))
        require('@' in content && content.substringAfterLast('@') in setOf("src","data-src","data-original"))
        selector(content.substringBeforeLast('@'))
    }
    private fun local(link:String):String {
        val u=link.toHttpUrl()
        require(safeHost(u)==domain)
        return u.toString()
    }
    private suspend fun fetch(path:String):List<Book> = doc(path).select(selector(search.getString("bookList"))).mapNotNull{ card->
        runCatching {
            val title=field(card,search.getString("name"))
            require(title.isNotBlank())
            Book(id,local(field(card,search.getString("bookUrl"))),title,local(field(card,search.getString("coverUrl"))),
                if(search.has("author"))field(card,search.getString("author")) else "")
        }.getOrNull()
    }.distinctBy(Book::id)
    override suspend fun search(word:String,page:Int):SearchBatch {
        val rows=fetch(query.replace("{{key}}",term(word)).replace("{{page}}",page.toString()))
        return SearchBatch(rows,rows.isNotEmpty() && "{{page}}" in query)
    }
    override suspend fun browse(key:String,page:Int)=if(explore.isBlank())super.browse(key,page) else fetch(explore.replace("{{page}}",page.toString()))
    override suspend fun details(book:Book)=doc(book.url).let { page-> Details(book.withDocument(page),page.select(selector(toc.getString("chapterList"))).map{row->
        Chapter(local(field(row,toc.getString("chapterUrl"))),field(row,toc.getString("chapterName")))
    }.filter{it.name.isNotBlank()}.distinctBy(Chapter::url)) }
    override suspend fun pages(chapter:Chapter)=pictures(doc(chapter.url).select(selector(content.substringBeforeLast('@'))).mapNotNull{
        runCatching{local(it.absUrl(content.substringAfterLast('@')))}.getOrNull()
    },chapter.url)
    override suspend fun picture(url:String,headers:Map<String,String>)=super.picture(local(url),headers)
}
