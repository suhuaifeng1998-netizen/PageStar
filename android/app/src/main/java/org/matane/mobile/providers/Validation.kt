package org.matane.mobile.providers

import kotlinx.coroutines.*
import org.matane.mobile.*
import org.matane.mobile.engine.hash
import org.matane.mobile.routes.RouteCheck
import org.matane.mobile.routes.RouteProbe

internal suspend fun testPages(key:String,search:suspend ()->List<Book>,details:suspend (Book)->Details,
    pages:suspend(Book,Chapter)->List<Page>,cover:suspend(Book)->ByteArray,image:suspend(Book,Page)->ByteArray,
    strict:Boolean=true,whole:Boolean=false):RouteCheck=withContext(Dispatchers.IO){
    val begin=System.nanoTime()
    var stage="搜索"
    var reason="超时"
    var result=""
    val good=withTimeoutOrNull(if(whole) 155000 else 85000) {
        try {
            val books=search()
            if(books.isEmpty()){ reason="无匹配";return@withTimeoutOrNull false }
            for (b in books.take(3)) {
                try {
                    stage="详情"
                    val d=details(b)
                    stage="目录"
                    val chapters=d.chapters.filterNot{it.name.startsWith("🔒")}.readingOrder()
                    check(chapters.isNotEmpty())
                    stage="封面"
                    val thumb=cover(b)
                    checkPixels(thumb)
                    val ids=hashSetOf(thumb.hash())
                    var decoded=0
                    var count=0
                    val samples=if(strict)listOf(chapters.first(),chapters.last()).distinct() else listOf(chapters.first())
                    for(chapter in samples){
                        stage="页表"
                        val refs=pages(d.book,chapter)
                        check(refs.isNotEmpty())
                        if(count==0)count=refs.size
                        for(p in refs.take(if(whole && decoded==0) refs.size else if(decoded==0)2 else 1)){
                            stage="正文"
                            val bytes=image(d.book,p)
                            checkPixels(bytes)
                            check(ids.add(bytes.hash())){"重复图片"}
                            decoded++
                        }
                    }
                    if(strict)check(decoded>=2)
                    if(whole)check(count>=2 && decoded>=count)
                    result="搜索 ${books.size} · 目录 ${chapters.size} · 首章 $count 页 · 解码 $decoded 张"
                    return@withTimeoutOrNull true
                }catch(e:CancellationException){throw e}
                catch(e:Exception){
                    reason=shortReason(e)
                    if(Regex("401|403|429|登录|验证").containsMatchIn(reason))break
                }
            }
            false
        }catch(e:CancellationException){throw e}
        catch(e:Exception){reason=shortReason(e);false}
    }
    RouteCheck(good==true, if(good==true)result else stage+" · "+(if(good==null)"超时" else reason),(System.nanoTime()-begin)/1_000_000)
}
internal fun shortReason(e:Exception):String {
    val msg=e.message.orEmpty()
    val http=Regex("HTTP [0-9]{3}").find(msg)?.value
    return http ?: when {
        msg.contains("重复图片")->"重复图片"
        msg.contains("验证")->"需要验证"
        msg.contains("登录")->"需要登录"
        msg.contains("timeout",true) ->"超时"
        else -> RouteProbe.failure(e)
    }
}
internal suspend fun Provider.verify(keyword:String="龙")=testPages(id,{
    require(keyword.isNotBlank()){"请输入关键词"}
    val rank=SearchRank(keyword)
    search(keyword,1).items.filter { rank.score(it)<5 }.sortedBy { rank.score(it) }
},::details,
    {_,c->pages(c)},{picture(it.cover)},{_,p->picture(p.url,p.headers)},whole=true)

internal suspend fun CatalogEngine.verify(source:Source,term:String,strict:Boolean=false)=testPages(source.id,
    {search(source,term,1)},::details,::pages,::cover,::image,strict)
