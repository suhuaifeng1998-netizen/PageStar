package org.matane.mobile

import android.content.Context
import androidx.room.withTransaction
import androidx.work.*
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit

internal data class TrackResult(val added:Int=0,val failed:Int=0)

// Source URLs are stable in most catalogs. Some mirrors reissue every URL at
// once. In that case compare chapter labels, retaining repeated season numbers.
internal fun additions(old:List<Chapter>,latest:List<Chapter>):Int {
    if(old.isEmpty() || latest.isEmpty())return 0
    val oldIds=old.mapTo(hashSetOf()){it.url}
    val fresh=latest.distinctBy{it.url}
    val newIds=fresh.mapTo(hashSetOf()){it.url}
    val names=old.filterNot{it.url in newIds}.groupingBy{it.name.trim()}.eachCount().toMutableMap()
    return fresh.count{
        if(it.url in oldIds)false else{
            val name=it.name.trim()
            val count=names[name] ?: 0
            if(count>0)names[name]=count-1
            count==0
        }
    }
}

internal class ShelfTracker(private val app:MataneApp,private val engine:CatalogEngine=app.engine) {
    private val mutex=Mutex()
    suspend fun check(privateShelf:Boolean, enabled:Set<String>, prefs:Preferences):TrackResult=withContext(Dispatchers.IO) {
        mutex.withLock {
            val store=app.store
            val slots=Semaphore(3)
            val books=store.entries.first().filter{it.favorite && it.privateShelf==privateShelf && !it.trackingPaused &&
                it.book.sourceId in enabled && (it.book.sourceId !in engine.routes || prefs.chosenRoute(it.book.sourceId,engine.routes)!=null)}
            val results=books.map { entry->async {
                slots.withPermit {
                    try {
                        val book=entry.book
                        val route=engine.activeRoute(book.sourceId)
                        val detail=withTimeoutOrNull(35000){engine.details(book)} ?: error("更新超时")
                        check(detail.book.id==book.id && detail.chapters.isNotEmpty() && engine.activeRoute(book.sourceId)==route)
                        val label=detail.chapters.readingOrder().last().name
                        store.db.withTransaction {
                            val row=store.dao.get(book.id) ?: return@withTransaction TrackResult()
                            val current=row.record.decode<ShelfEntry>()
                            if(!current.favorite || current.privateShelf!=privateShelf || current.trackingPaused)
                                return@withTransaction TrackResult()
                            val previous=row.details?.decode<Details>()?.chapters.orEmpty()
                            val count=additions(previous,detail.chapters)
                            store.change(book,detail) {
                                it.copy(newChapters=it.newChapters+count,latest=label,
                                    updatedAt=if(count>0)System.currentTimeMillis() else it.updatedAt)
                            }
                            TrackResult(added=count)
                        }
                    }catch(e:CancellationException){throw e}
                    catch(_:Exception){TrackResult(failed=1)}
                }
            } }.awaitAll()
            TrackResult(results.sumOf{it.added},results.sumOf{it.failed})
        }
    }
}

internal fun scheduleMaintenance(app:MataneApp) {
    val manager=WorkManager.getInstance(app)
    manager.enqueueUniquePeriodicWork("pagestar-cache-expiry",ExistingPeriodicWorkPolicy.KEEP,
        PeriodicWorkRequestBuilder<ExpiryWorker>(1,TimeUnit.HOURS).setInitialDelay(1,TimeUnit.HOURS).build())
    manager.enqueueUniquePeriodicWork("pagestar-shelf-tracking",ExistingPeriodicWorkPolicy.UPDATE,
        PeriodicWorkRequestBuilder<TrackingWorker>(1,TimeUnit.DAYS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build())
}
class ExpiryWorker(context:Context,params:WorkerParameters):CoroutineWorker(context,params) {
    override suspend fun doWork():Result {
        (applicationContext as MataneApp).files.trimCache()
        return Result.success()
    }
}
class TrackingWorker(context:Context,params:WorkerParameters):CoroutineWorker(context,params) {
    override suspend fun doWork():Result {
        val app=applicationContext as MataneApp
        val prefs=app.store.preferences.first()
        if(!prefs.trackUpdates || prefs.incognito || app.store.entries.first().none{it.favorite && !it.privateShelf && !it.trackingPaused})
            return Result.success()
        app.engine.apply(prefs,onlyIfCold=true)
        val enabled=app.engine.sources.filter(app.discovery::enabled).mapTo(hashSetOf()){it.id}
        app.tracker.check(false,enabled,prefs)
        return Result.success()
    }
}
