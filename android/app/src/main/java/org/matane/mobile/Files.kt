package org.matane.mobile

import android.content.Context
import android.graphics.BitmapFactory
import androidx.room.withTransaction
import androidx.work.*
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import org.matane.mobile.engine.repairOldRows

private fun key(s:String)=MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString(""){"%02x".format(it)}
private fun File.replace(bytes:ByteArray) {
    parentFile!!.mkdirs()
    val temp=File.createTempFile("load-",".tmp",parentFile)
    try { temp.writeBytes(bytes); check(temp.renameTo(this)) { "无法保存文件，请检查可用空间" } }
    finally {temp.delete()}
}
internal fun checkPixels(data:ByteArray) {
    val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true }
    BitmapFactory.decodeByteArray(data,0,data.size,bounds)
    check(bounds.outWidth>0 && bounds.outHeight>0) { "图片无法解码" }
    val opts=BitmapFactory.Options().apply {
        inSampleSize=1
        while(maxOf(bounds.outWidth,bounds.outHeight)/inSampleSize>512) inSampleSize*=2
    }
    (BitmapFactory.decodeByteArray(data,0,data.size,opts) ?: error("图片数据损坏")).recycle()
}
class LibraryFiles(private val app:MataneApp,private val engine:CatalogEngine=app.engine) {
    // Read pages live in persistent, app-private storage. Offline downloads have their own root.
    private val cache = File(app.filesDir, "reader-cache")
    private val books = File(cache, "books")
    private val oldCovers = File(cache, "covers")
    private val legacy = File(app.cacheDir, "pages")
    private val saved = File(app.filesDir, "offline")
    val cachePath get() = cache.absolutePath
    data class CacheStats(val bytes:Long=0, val pages:Int=0, val covers:Int=0, val books:List<BookCache> = emptyList())
    val stats = kotlinx.coroutines.flow.MutableStateFlow(CacheStats())
    private val locks = Array(128){Mutex()}
    private val chapterLocks = Array(32){Mutex()}
    // All clients of the app-private directory must serialize trimming and atomic writes.
    // A previous client's deferred trim can still be running when a reader is recreated.
    private companion object {
        val cleanup = Mutex()
        const val lifetime = 48L * 60 * 60 * 1000
    }
    private suspend fun expired(file:File,book:Book):Boolean {
        if(System.currentTimeMillis()-file.lastModified()<lifetime)return false
        return store.dao.get(book.id)?.record?.decode<ShelfEntry>()?.favorite!=true
    }
    // A pending request for a cleared book must not recreate its files. Unrelated requests
    // keep their original revision and can finish even during a per-book cleanup.
    private data class Revision(val owner:String,val number:Long)
    private var serial=0L // Incremented only under cleanup.
    @Volatile private var clearedAll=0L
    private val clearedBooks=ConcurrentHashMap<String,Long>()
    private fun revision(b:Book):Revision {
        val id=key(b.id)
        return Revision(id,clearedBooks[id] ?: clearedAll)
    }
    private fun checkCurrent(version:Revision) {
        check(version.number==(clearedBooks[version.owner] ?: clearedAll)) {"缓存已清理，请重试"}
    }
    // No title, credentials or URLs are added to the disk cache. After a restart the
    // existing shelf and reading records can identify books, including older cache files.
    private data class Label(val title:String,val sourceId:String)
    private val labels=mutableMapOf<String,Label>()
    private val oldCoverOwners=mutableMapOf<String,String>()
    private val unmatched="legacy"
    private val parallel = kotlinx.coroutines.sync.Semaphore(2)
    private val coverSlots = kotlinx.coroutines.sync.Semaphore(4)
    private val repairSlot = kotlinx.coroutines.sync.Semaphore(1)
    private val store get()=app.store
    private fun folder(b:Book,c:Chapter)=File(saved,key(b.id+"|"+c.url))
    private fun unique(b:Book,c:Chapter)="chapter-"+folder(b,c).name
    private fun guard(id:String)=locks[(id.hashCode() and Int.MAX_VALUE)%locks.size]
    private fun bookRoot(b:Book)=File(books,key(b.id))
    private fun chapterRoot(b:Book,c:Chapter)=File(bookRoot(b),key(c.url))
    private fun pagePath(dir:File,b:Book,i:Int) =
        File(dir, if (b.sourceId == JM_ID) "$i.jm2.img" else "$i.img")

    private suspend fun existingPage(dir:File,b:Book,c:Chapter,i:Int,download:Boolean):File {
        val target=pagePath(dir,b,i)
        val old=File(dir,"$i.img")
        if (target==old || target.isFile || !old.isFile) return target
        // Serialize the one-time upgrade with cache cleanup or removal of a download.
        guard(if (download) dir.name else target.path).withLock {
            if (!target.exists() && old.isFile) repairSlot.withPermit {
                val input=old.takeIf { it.isFile }?.let { runCatching { it.readBytes() }.getOrNull() }
                    ?: return@withPermit
                val corrected=repairOldRows(c.url,i,input)
                checkPixels(corrected)
                cleanup.withLock {
                    if (old.isFile && !target.exists()) {
                        if (input===corrected) check(old.renameTo(target))
                        else {
                            target.replace(corrected)
                            old.delete()
                        }
                    }
                }
            }
        }
        return target
    }
    fun hasCachedChapters(b:Book)=bookRoot(b).listFiles().orEmpty().any { File(it,"count").isFile }

    // Persist only the count. Expiring image URLs, credentials and request headers stay in memory.
    private data class ListEntry(val time:Long, val route:String?, val pages:List<Page>)
    private val resolved=android.util.LruCache<String,ListEntry>(24)
    private suspend fun fresh(b:Book,c:Chapter,version:Revision,expired:Page?=null):List<Page>{
        val dir=chapterRoot(b,c)
        val id=dir.path
        return chapterLocks[(id.hashCode() and Int.MAX_VALUE)%chapterLocks.size].withLock chapter@{
            // A request may finish after a manual switch. Do not publish it under the new route.
            repeat(2) {
                val route=engine.requestIdentity(b.sourceId)
                val old=resolved.get(id)
                if(old!=null && old.route==route && android.os.SystemClock.elapsedRealtime()-old.time<300000 &&
                    (expired==null || expired !in old.pages)) return@chapter old.pages
                val pages=engine.pages(b,c)
                check(pages.size in 1..100000){"章节图片数量异常"}
                cleanup.withLock {
                    checkCurrent(version)
                    if(route==engine.requestIdentity(b.sourceId)) {
                        resolved.put(id,ListEntry(android.os.SystemClock.elapsedRealtime(),route,pages))
                        return@chapter pages
                    }
                }
            }
            error("线路已切换，请重试")
        }
    }

    // Readers and download jobs may both keep an old Page (including its Referer) for
    // the lifetime of a chapter. Only disk hits are shared across all of its routes.
    private suspend fun pageReference(b:Book,c:Chapter,index:Int,page:Page,version:Revision):Page {
        if(page.url.startsWith("cached:") || page.url.startsWith("offline:") ||
            engine.activeRoute(b.sourceId)!=null || !engine.routes[b.sourceId].isNullOrEmpty()) {
            return fresh(b,c,version).getOrNull(index) ?: error("章节目录已更新，请重新打开")
        }
        return page
    }

    private suspend fun cached(book:Book,dest:File,old:File,version:Revision,visible:Book?,pageCount:()->Int?={null},fetch:suspend ()->ByteArray):File {
        return guard(dest.path).withLock {
            val hit=cleanup.withLock {
                checkCurrent(version)
                if(!dest.isFile || dest.length()==0L || expired(dest,book))null
                else {
                    dest.setLastModified(System.currentTimeMillis())
                    visible!=null && labels.put(version.owner,Label(visible.title,visible.sourceId))==null
                }
            }
            if(hit!=null) {
                if(hit) scheduleTrim()
                return@withLock dest
            }
            val migrated=old.takeIf {it.isFile && it.length()>0 && !expired(it,book)}?.let {
                runCatching { it.readBytes().also(::checkPixels) }.getOrNull()
            }
            val data=migrated ?: fetch().also(::checkPixels)
            currentCoroutineContext().ensureActive()
            cleanup.withLock {
                checkCurrent(version)
                dest.replace(data)
                if(visible!=null) labels[version.owner]=Label(visible.title,visible.sourceId)
                val count=pageCount()
                if(count!=null) {
                    val meta=File(dest.parentFile,"count")
                    if(!meta.exists() || meta.readText()!=count.toString()) meta.replace(count.toString().toByteArray())
                }
                if(migrated!=null) old.delete()
            }
            scheduleTrim()
            dest
        }
    }
    suspend fun cover(b:Book,incognito:Boolean=false):File?=withContext(Dispatchers.IO){
        if(b.cover.isBlank()) return@withContext null
        val version=revision(b)
        val id=key("cover|"+b.id+b.cover)
        val old=File(oldCovers,"$id.img").takeIf{it.isFile} ?: File(legacy,id)
        cached(b,File(books,"${version.owner}/covers/$id.img"),old,version,b.takeUnless{incognito}){
            coverSlots.withPermit { coverThumbnail(engine.cover(b)) }
        }
    }
    private fun count(dir:File):Int?=runCatching {
        File(dir,"count").takeIf{it.isFile}?.readText()?.toIntOrNull()?.takeIf{it in 1..100000}
    }.getOrNull()
    suspend fun pages(b:Book,c:Chapter):List<Page> = withContext(Dispatchers.IO){
        val version=revision(b)
        val dir=folder(b,c)
        val savedCount=count(dir)
        if(savedCount!=null && (0 until savedCount).all {pagePath(dir,b,it).isFile || File(dir,"$it.img").isFile})
            return@withContext List(savedCount){Page("offline:$it")}
        val cachedCount=count(chapterRoot(b,c))
        if(cachedCount!=null) return@withContext List(cachedCount){Page("cached:$it")}
        fresh(b,c,version)
    }
    suspend fun file(b:Book,c:Chapter,index:Int,page:Page,incognito:Boolean=false):File=withContext(Dispatchers.IO){
        require(index>=0)
        val version=revision(b)
        val local=existingPage(folder(b,c),b,c,index,true)
        if(local.isFile && local.length()>0) return@withContext local
        val dir=File(books,"${version.owner}/${key(c.url)}")
        val old=File(legacy,key(b.id+"|"+c.url+"|"+index))
        val target=existingPage(dir,b,c,index,false)
        val listSize=resolved.get(dir.path)?.pages?.size ?: count(dir)
        cached(b,target,old,version,b.takeUnless{incognito},{resolved.get(dir.path)?.pages?.size ?: listSize}) {
            val actual=pageReference(b,c,index,page,version)
            try {engine.image(b,actual)}
            catch (e:Exception){
                if(e is CancellationException || !Regex("HTTP (403|404|410)").containsMatchIn(e.message.orEmpty())) throw e
                val replacement=fresh(b,c,version,actual).getOrNull(index)
                if(replacement==null || actual==replacement) throw e
                engine.image(b,replacement)
            }
        }
    }
    private var trim:Job?=null
    @Synchronized fun scheduleTrim() {
        if(trim?.isActive==true)return
        trim=app.scope.launch {delay(1000);trimCache()}
    }
    suspend fun trimCache(clear:Boolean=false,keepShelf:Boolean=false):Long=updateCache(clear,keepShelf=keepShelf)
    suspend fun clearBookCache(key:String) {
        require(key==unmatched || key.matches(Regex("[0-9a-f]{64}"))) {"缓存标识无效"}
        updateCache(clear=true,only=key)
    }
    private fun indexShelf(shelf:List<ShelfEntry>) {
        shelf.forEach { entry ->
            val b=entry.book
            val id=key(b.id)
            if(entry.favorite || entry.lastRead>0 || entry.position!=null || entry.bookmarks.isNotEmpty())
                labels.putIfAbsent(id,Label(b.title,b.sourceId))
            if(b.cover.isNotBlank()) oldCoverOwners[key("cover|"+b.id+b.cover)]=id
        }
    }
    private fun owner(file:File):String {
        val dir=file.parentFile
        if(dir==oldCovers || dir==legacy) return oldCoverOwners[file.nameWithoutExtension] ?: unmatched
        // books/<book hash>/<chapter hash or covers>/<file>
        return dir?.parentFile?.takeIf{it.parentFile==books}?.name ?: unmatched
    }
    private fun summarize(files:List<File>):CacheStats {
        val grouped=files.groupBy(::owner).map { (id,entries) ->
            val label=labels[id]
            val title=if(id==unmatched) "旧版未关联缓存" else label?.title.orEmpty()
            val covers=entries.count {it.parentFile?.name=="covers" ||
                (it.parentFile==legacy && it.name in oldCoverOwners)}
            val pages=entries.count {it.extension=="img" && it.parentFile?.name!="covers"}
            BookCache(id,title,entries.sumOf{it.length()},pages,covers,label?.sourceId.orEmpty())
        }.sortedWith(compareByDescending<BookCache>{it.bytes}.thenBy{it.key})
        labels.keys.retainAll(grouped.mapTo(mutableSetOf()){it.key})
        return CacheStats(grouped.sumOf{it.bytes},grouped.sumOf{it.pages},grouped.sumOf{it.covers},grouped)
    }
    private suspend fun updateCache(clear:Boolean,only:String?=null,keepShelf:Boolean=false):Long=withContext(Dispatchers.IO){
        val configured=if(clear) 0 else store.preferences.first().cacheMb
        val limit=if(clear) 0L else if(configured<=0) Long.MAX_VALUE else configured*1048576L
        cleanup.withLock {
            val shelf=if(!clear || keepShelf || only!=null)store.entries.first() else emptyList()
            val protected=shelf.asSequence().filter{it.favorite}.map{key(it.book.id)}.toHashSet()
            if(clear && only==null) {
                val keep=protected.associateWith{clearedBooks[it] ?: clearedAll}
                clearedAll=++serial
                clearedBooks.clear()
                clearedBooks.putAll(keep)
                resolved.evictAll()
            } else if(only!=null) {
                clearedBooks[only]=++serial
                resolved.snapshot().keys.filter{File(it).parentFile?.name==only}.forEach{resolved.remove(it)}
            }
            val dirs=listOf(cache,legacy)
            val entries=dirs.asSequence().flatMap{it.walkTopDown()}.filter{it.isFile}.toList()
            indexShelf(shelf)
            val cutoff=System.currentTimeMillis()-lifetime
            val selected=if(only==null) entries else entries.filter {owner(it)==only}
            // Automatic TTL and capacity limits apply only outside the shelf.
            // Explicit manual deletion remains possible, including for individual books.
            val eligible=if(clear && !keepShelf)selected else selected.filterNot{owner(it) in protected}
            var size=if(configured>0)eligible.sumOf{it.length()} else 0L
            val images=eligible.filter{it.name!="count" && it.extension!="tmp"}
            var deleted=false
            for(f in if(size>limit)images.sortedBy{it.lastModified()} else images){
                if(!clear && size<=limit && f.lastModified()>cutoff)continue
                val bytes=f.length()
                if(f.delete()) {size-=bytes;deleted=true}
            }
            eligible.filter {it.extension=="tmp" || (it.name=="count" &&
                (clear || it.parentFile?.list()?.none {name->name.endsWith(".img")}==true))}.forEach {it.delete()}
            if(only!=null) {
                selected.mapNotNull {it.parentFile}.distinct().filter {it.parentFile?.parentFile==books}
                    .forEach {it.delete()}
                if(only!=unmatched) File(books,only).delete()
            } else if(clear || deleted) dirs.forEach{dir->
                dir.walkBottomUp().filter {it.isDirectory && it!=dir}.forEach{it.delete()}
            }
            val remaining=entries.filter{it.isFile}
            stats.value=summarize(remaining)
            check(!clear || remaining.none {(only==null || owner(it)==only) && (!keepShelf || owner(it) !in protected)}){"有文件正在使用，未全部清理，请重试"}
            stats.value.bytes
        }
    }
    private val manager get()=WorkManager.getInstance(app)
    suspend fun enqueue(b:Book,c:Chapter) {
        val token=UUID.randomUUID().toString()
        val status=Download(b,c,TaskStatus.QUEUED)
        // A reachable site can live behind a network where Android's connectivity
        // probe is unavailable. Use the actual request outcome, not VALIDATED.
        val request=OneTimeWorkRequestBuilder<ChapterWorker>().setInputData(workDataOf("key" to token)).build()
        store.dao.putJob(JobRow(b.id,c.url,json.toJson(status),token))
        manager.enqueueUniqueWork(unique(b,c),ExistingWorkPolicy.REPLACE,request)
    }
    suspend fun stop(item:Download,delete:Boolean) {
        val b=item.book
        val c=item.chapter
        manager.cancelUniqueWork(unique(b,c))
        val dir=folder(b,c)
        guard(dir.name).withLock {
            if(delete) {
                store.dao.remove(b.id,c.url)
                check(dir.canonicalFile.parentFile==saved.canonicalFile)
                dir.deleteRecursively()
            } else store.dao.putJob(JobRow(b.id,c.url,json.toJson(item.copy(status=TaskStatus.PAUSED)),""))
        }
    }
    suspend fun run(token:String):Boolean {
        parallel.acquire()
        return try { transfer(token) } finally { parallel.release() }
    }
    private suspend fun transfer(token:String):Boolean {
        val row=store.dao.jobs().first().find{it.generation==token} ?: return true
        var item=row.record.decode<Download>()
        val dir=folder(item.book,item.chapter)
        suspend fun update(next:Download) {
            store.db.withTransaction {
                check(store.dao.job(row.bookId,row.url)?.generation==token){"任务已更改"}
                store.dao.putJob(row.copy(record=json.toJson(next)))
                item=next
            }
        }
        try {
            update(item.copy(status=TaskStatus.RUNNING))
            val pages=pages(item.book,item.chapter)
            check(pages.isNotEmpty()){"章节为空"}
            for((i,page) in pages.withIndex()) {
                currentCoroutineContext().ensureActive()
                val target=existingPage(dir,item.book,item.chapter,i,true)
                if(!target.isFile) {
                    // Downloaded pages live separately. Do not duplicate the entire download in cache.
                    val bytes=downloadBytes(item.book,item.chapter,i,page)
                    guard(dir.name).withLock {
                        currentCoroutineContext().ensureActive()
                        if(store.dao.job(row.bookId,row.url)?.generation!=token) return true
                        target.replace(bytes)
                    }
                }
                update(item.copy(done=i+1,total=pages.size))
            }
            guard(dir.name).withLock {
                if(store.dao.job(row.bookId,row.url)?.generation!=token) return true
                File(dir,"count").replace(pages.size.toString().toByteArray())
                update(item.copy(status=TaskStatus.DONE))
            }
            return true
        } catch(e:CancellationException){ throw e }
        catch(e:Exception) {
            if(store.dao.job(row.bookId,row.url)?.generation==token)
                update(item.copy(status=TaskStatus.FAILED,error=e.message?.take(140) ?: "下载中断"))
            return false
        }
    }
    private suspend fun downloadBytes(b:Book,c:Chapter,i:Int,page:Page):ByteArray {
        val dir=chapterRoot(b,c)
        val dest=existingPage(dir,b,c,i,false)
        return guard(dest.path).withLock {
            val hit=cleanup.withLock {dest.takeIf {it.isFile && it.length()>0 && !expired(it,b)}?.readBytes()}
            if (hit!=null) return@withLock hit
            val reference=pageReference(b,c,i,page,revision(b))
            engine.image(b,reference).also(::checkPixels)
        }
    }
}
class ChapterWorker(context:Context, params:WorkerParameters):CoroutineWorker(context,params) {
    override suspend fun doWork():Result=withContext(Dispatchers.IO) {
        val key=inputData.getString("key") ?: return@withContext Result.failure()
        val app=applicationContext as MataneApp
        val manager=app.getSystemService(android.net.ConnectivityManager::class.java)
        if(manager.activeNetwork==null && runAttemptCount<4) return@withContext Result.retry()
        app.engine.apply(app.store.preferences.first(),onlyIfCold=true)
        if(app.files.run(key)) Result.success() else Result.failure()
    }
}
