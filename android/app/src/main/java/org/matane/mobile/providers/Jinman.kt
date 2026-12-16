package org.matane.mobile.providers

import android.os.SystemClock
import android.util.LruCache
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import org.matane.mobile.*
import org.matane.mobile.engine.*
import org.matane.mobile.ui.editionKey

internal fun JSONArray.objectsList() = (0 until length()).mapNotNull { optJSONObject(it) }
private fun JSONObject.words(k:String) = optJSONArray(k)?.let { a->
    (0 until a.length()).mapNotNull{i->a.optString(i).takeIf{it.isNotBlank()}}.joinToString("、")
} ?: optString(k,"")
internal fun jmNumber(q:String)= Regex("(?i)^(?:JM[- ]?)?([1-9]\\d{4,8})$").matchEntire(q.trim())?.groupValues?.get(1)
internal fun albumKey(url:String)=url.substringBefore('?').trimEnd('/').substringAfterLast('/').also{
    require(it.matches(Regex("[1-9]\\d{0,10}")))
}

internal class Jinman(val host:String) {
    init {require(host in JmConfig.hosts)}
    private val session=Requests(420,host)
    private val base="https://$host"
    private val recent=LruCache<String, Pair<Long,JSONObject>>(28)
    private val locks=Array(8){Mutex()}
    private suspend fun request(endpoint:String,vararg args:Pair<String,String>):Any {
        val q="$base/$endpoint".toHttpUrl().newBuilder().addQueryParameter("lang","TW")
        args.forEach{q.addQueryParameter(it.first,it.second)}
        val now=(System.currentTimeMillis()/1000).toString()
        val digest=(now+JmConfig.publicSalt).toByteArray().hash("MD5")
        val headers=JSONObject().put("Tokenparam",now+","+JmConfig.version).put("Token",digest)
            .put("User-Agent",JmConfig.ua).put("Accept","*/*")
        val result=session.http(JSONObject().put("url",q.build().toString()).put("headers",headers))
        check(result.getInt("status")==200){"HTTP "+result.getInt("status")}
        val envelope=JSONObject(result.getString("body"))
        check(envelope.optInt("code")==200){"接口状态 "+envelope.optInt("code")}
        val data=envelope.get("data")
        if(data !is String)return data
        val cipher=Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(digest.toByteArray(),"AES"))
        val body=cipher.doFinal(Base64.getDecoder().decode(data.trim()))
        return JSONTokener(body.decodeToString()).nextValue()
    }
    private suspend fun album(id:String):JSONObject=locks[id.hashCode().and(7)].withLock {
        val old=recent.get(id)
        if(old!=null && SystemClock.elapsedRealtime()-old.first<60000) return@withLock old.second
        val data=request("album","id" to id) as JSONObject
        require(data.optString("id")==id && data.optString("name").isNotBlank())
        recent.put(id,SystemClock.elapsedRealtime() to data)
        data
    }
    private fun card(o:JSONObject):Book? {
        val id=o.optString("id","")
        val title=o.optString("name","").trim()
        if(!id.matches(Regex("[1-9]\\d+"))||title.isEmpty())return null
        val categories=listOf("category","category_sub").mapNotNull { o.optJSONObject(it)?.optString("title") }
            .plus(o.words("tags")).filter(String::isNotBlank).distinct().joinToString(" · ")
        return Book(JM_ID,"/album/$id",title,"https://"+JmConfig.images.first()+"/media/albums/$id.jpg",
            o.words("author"),o.optString("description",""),categories).withLabels()
    }
    suspend fun search(query:String,page:Int):SearchBatch {
        val code=jmNumber(query)
        if(code!=null) return if(page==1) SearchBatch(listOfNotNull(card(album(code))),false) else SearchBatch(emptyList(),false)
        val q=query.trim()
        val clean=q.replace(Regex("\\[[^\\]]+]|【[^】]+】"),"").trim()
        val lookup=if(clean.isNotBlank() && (q.startsWith("[")||q.startsWith("【")))clean else q
        val choices=org.matane.mobile.ui.searchVariants(lookup.replace('訳','译'))
        val keyword=if(lookup!=q)choices.last() else lookup
        val data=request("search","search_query" to keyword,"page" to page.toString()) as JSONObject
        val redirected=data.optLong("redirect_aid")
        if(redirected>0)return SearchBatch(if(page==1)listOfNotNull(card(album(redirected.toString()))) else emptyList(),false)
        val cards=data.optJSONArray("content")?.objectsList().orEmpty().mapNotNull(::card)
        val normalized=editionKey(q)
        val exact=cards.filter { editionKey(it.title)==normalized }
        if(exact.isNotEmpty())return SearchBatch(exact,false)
        if(page==1 && (q.startsWith("[")||q.startsWith("【"))){
            val core=q.replace(Regex("\\[[^\\]]*]|【[^】]*】"),"").trim()
            if(core.isNotEmpty() && core!=q && cards.none{it.title.contains(core,true)}){
                val other=search(core,1)
                val match=other.items.filter { editionKey(it.title)==normalized }
                if(match.isNotEmpty())return SearchBatch(match,false)
                if(other.items.isNotEmpty())return SearchBatch(other.items,false)
            }
        }
        return SearchBatch(cards,cards.isNotEmpty() && page*80<data.optInt("total",if(cards.size>=80)Int.MAX_VALUE else 0))
    }
    suspend fun list(key:String,page:Int):List<Book>{
        val extra=when(key){
            "latest" -> request("latest","page" to page.toString())
            "week","month","top" -> request("categories/filter","page" to page.toString(),"o" to when(key){"week"->"tw";"month"->"tm";else->"mv"})
            else -> request("categories/filter","page" to page.toString(),"c" to key)
        }
        val array=if(extra is JSONArray) extra else (extra as JSONObject).optJSONArray("content")
        return array?.objectsList().orEmpty().mapNotNull(::card).distinctBy(Book::id)
    }
    suspend fun details(book:Book):Details{
        val id=albumKey(book.url)
        val data=album(id)
        val main=card(data) ?: error("作品详情为空")
        val list=data.optJSONArray("series")?.objectsList().orEmpty()
        val chapters=list.sortedByDescending { it.optInt("sort") }.mapIndexedNotNull { i,o->
            val cid=o.optLong("id")
            if(cid<=0)null else Chapter("/photo/$cid", o.optString("name","").trim().ifBlank{"第"+o.optInt("sort",list.size-i)+"话"})
        }.distinctBy(Chapter::url)
        return Details(main.copy(category=main.category?.ifBlank{book.category.orEmpty()}),chapters.ifEmpty{listOf(Chapter("/photo/$id","全一话"))})
    }
    suspend fun pages(chapter:Chapter,channel:Int):List<Page> {
        val cid=albumKey(chapter.url)
        val query=mutableListOf("id" to cid)
        if(channel in 1..4)query.add("app_img_shunt" to channel.toString())
        val data=request("comic_read",*query.toTypedArray()) as JSONObject
        check(data.optLong("id")==cid.toLong())
        val urls=data.getJSONArray("images").objectsList().map { it.getString("image").toHttpUrl() }
        check(urls.isNotEmpty() && urls.size==data.optInt("total_page",urls.size)){"章节页数不完整"}
        require(urls.distinctBy{it.encodedPath}.size==urls.size)
        return urls.map { u->
            require(u.encodedPath.startsWith("/media/photos/$cid/") && u.port in listOf(80,443))
            Page(u.newBuilder().scheme("https").port(443).build().toString(),mapOf("Referer" to "$base/photo/$cid"))
        }
    }
    companion object {
        val sections=listOf(ShelfLink("最新","latest"),ShelfLink("热门","top"),ShelfLink("周榜","week"),
            ShelfLink("月榜","month"),ShelfLink("韩漫","韓漫"),ShelfLink("单本","單本"),ShelfLink("短篇","短篇"))
    }
}

internal object ImageServers {
    private val pool=Requests(0,"")
    private val known=ConcurrentHashMap<String,Long>()
    fun resetSpeeds()=known.clear()
    private val userAgent=mapOf("User-Agent" to JmConfig.ua)
    suspend fun speed(host:String):Long {
        require(host in JmConfig.images)
        val t=SystemClock.elapsedRealtime()
        val data=pool.image("https://$host/media/albums/1233386.jpg",userAgent,emptyMap())
        checkPixels(data)
        return (SystemClock.elapsedRealtime()-t).coerceAtLeast(1).also{known[host]=it}
    }
    fun preferred(selected:String,auto:Boolean):String? =
        if(auto) known.minByOrNull{it.value}?.key else selected.takeIf{it in JmConfig.images}
    fun target(original:String,chosen:String?):String{
        if(chosen==null)return original
        require(chosen in JmConfig.images)
        val u=original.toHttpUrl()
        require(u.isHttps && u.port==443 && u.username.isEmpty() && u.password.isEmpty())
        val publicVersion=u.query==null || (u.queryParameterNames==setOf("t") &&
            u.queryParameterValues("t").all{it!=null && it.matches(Regex("[0-9]{1,16}"))})
        return if(publicVersion && (u.encodedPath.startsWith("/media/photos/") || u.encodedPath.startsWith("/media/albums/")))
            u.newBuilder().host(chosen).build().toString() else original
    }
    suspend fun read(original:String,chosen:String?,headers:Map<String,String>,auto:Boolean=false):ByteArray {
        val u=target(original,chosen)
        val clean=headers.filterKeys { it.equals("Referer",true) }
        if(!auto || chosen==null || u.toHttpUrl().host!=chosen) {
            // Retry transient transport failures once, on exactly the same URL.
            // HTTP authentication, access denial and rate limits are never retried.
            val first=try { withTimeoutOrNull(9000){pool.image(u,userAgent,clean)} }
                catch(e:java.io.IOException){null}
            if(first!=null)return first
            delay(350)
            return pool.image(u,userAgent,clean)
        }
        val backup=known.filterKeys{it!=chosen}.minByOrNull{it.value}?.key
        if(backup==null)return pool.image(u,userAgent,clean)
        val first=try { withTimeoutOrNull(4500){pool.image(u,userAgent,clean)} }
            catch(e:CancellationException){throw e}
            catch(e:java.io.IOException){null}
            catch(e:IllegalStateException){if(e.message?.contains("HTTP 5")==true)null else throw e}
        if(first!=null)return first
        known.remove(chosen)
        return pool.image(target(original,backup),userAgent,clean)
    }
}
