package org.matane.mobile.engine

import android.content.Context
import com.dokar.quickjs.quickJs
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import org.matane.mobile.Book
import org.matane.mobile.withMetadata
import org.matane.mobile.withLabels
import org.matane.mobile.withDocument
import org.matane.mobile.CatalogEngine
import org.matane.mobile.Chapter
import org.matane.mobile.Details
import org.matane.mobile.Page
import org.matane.mobile.Source
import org.matane.mobile.rules.RuleUpdates

private fun JSONArray.objects() = (0 until length()).mapNotNull { optJSONObject(it) }
private fun Book.json() = JSONObject().put("title",title).put("url",url).put("thumbnailUrl",cover)
private fun JSONObject.book(id: String, prior: Book? = null): Book {
    fun field(key: String, fallback: String? = null) =
        optString(key).trim().takeUnless { it.isBlank() || isNull(key) } ?: fallback.orEmpty()
    return Book(id, prior?.url ?: field("url"), field("title"), field("thumbnailUrl", prior?.cover),
        field("author",prior?.author), field("description",prior?.description),
        prior?.category).withMetadata(this)
}

/** A signed update can replace a script, but cannot add a source or alter its metadata. */
class SourceEngine(context: Context) : CatalogEngine {
    private val assets = context.applicationContext.assets
    private val overlay = RuleUpdates.assets(context.applicationContext)
    private fun asset(file: String) = overlay[file] ?: assets.open("sources/" + file).use { it.readBytes() }
    private val prelude by lazy { asset("host.js").decodeToString() }
    private val slots = Semaphore(4)

    private inner class Entry(val data: JSONObject) {
        val id = data.getString("id")
        val route = data.optString("route")
        val key = data.getString("key")
        val bundle = data.getString("bundle")
        val source = Source(id, data.getString("name"), data.getBoolean("adult"), data.getString("lang"))
        val session = Requests(data.getLong("interval"),route)
        private val script by lazy {
            val bytes = asset(bundle + ".js")
            check(bytes.hash() == data.getString("sha")) { "漫画源文件校验失败" }
            val info = JSONObject().put(key, data)
            "globalThis.__sourceInfos=" + info + ";\n" + prelude + "\n" + bytes.decodeToString() + "\n"
        }

        private suspend fun evaluate(method: String, args: JSONArray, host: RuleHost): String =
            slots.withPermit {
                withTimeoutOrNull(65000) {
                    quickJs(Dispatchers.IO) {
                        memoryLimit = 48L shl 20
                        host.install(this)
                        val expression = "__call(" + JSONObject.quote(key) + "," + JSONObject.quote(method) +
                            "," + JSONObject.quote(args.toString()) + ")"
                        awaitString(script + ";\n" + expression, bundle + ".js")
                    }
                } ?: error("漫画源请求超时")
            }

        suspend fun call(method: String, vararg args: Any) =
            evaluate(method, JSONArray(args.toList()), RuleHost(session))

        suspend fun detail(book:Book):Pair<JSONObject,Book>{
            val host=RuleHost(session)
            val result=JSONObject(evaluate("getMangaDetails",JSONArray().put(book.json()),host))
            return result to result.book(id,book).withDocument(host.detailDocument()).withLabels(tags=listOfNotNull(host.workCategories))
        }

        private val headerLock = Mutex()
        private var imageHeaders: Map<String,String>? = null
        private suspend fun headers(): Map<String,String> = headerLock.withLock {
            imageHeaders ?: JSONObject(call("imageHeaders")).stringMap().also { imageHeaders = it }
        }

        suspend fun fetch(url: String, info: JSONObject?, overrideHeaders: Map<String,String>): ByteArray {
            val imageUrl = if (info != null && info.optString("imageUrl").isBlank()) {
                JSONArray("[" + call("getImageUrl",info) + "]").getString(0)
            } else url
            val bytes = session.image(imageUrl,headers(),overrideHeaders)
            if (info == null) return bytes
            if (bundle == "jinman") return restoreRows(imageUrl, bytes)
            if (bundle !in setOf("bilibili-zh-local","manwa-screenshot-zh-local")) return bytes
            val host = RuleHost(session,bytes)
            evaluate("__transformImage", JSONArray().put(1).put(info.put("imageUrl",imageUrl)),host)
            return checkNotNull(host.image)
        }
    }

    private val groups = JSONObject(asset("catalog.json").decodeToString()).getJSONArray("rows")
        .objects().map { Entry(it) }.groupBy { it.id }
    override val sources = groups.values.map { it.first().source }
    override val routes = groups.mapValues { (_,entries) -> entries.map { it.route }.filter(String::isNotBlank) }
        .filterValues { it.isNotEmpty() }
    private val fixed = ConcurrentHashMap<String,String>()
    private val lastGood = ConcurrentHashMap<String,String>()

    override fun selectRoute(sourceId: String, route: String?) {
        if (route == null || route !in routes[sourceId].orEmpty()) fixed.remove(sourceId)
        else fixed[sourceId] = route
    }

    private suspend fun <T> useSource(id: String, operation: suspend Entry.() -> T): T = withContext(Dispatchers.IO) {
        val entries = groups[id] ?: error("此漫画源当前不可用")
        val selected = fixed[id]
        val ordered = if (selected != null) entries.filter { it.route == selected }
            else entries.sortedByDescending { it.route == lastGood[id] }
        var last: Exception? = null
        for (entry in ordered) {
            try {
                val result = entry.operation()
                if (entry.route.isNotBlank()) lastGood[id] = entry.route
                return@withContext result
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                last = e
                // A login or challenge response must be handled by the user on the site.
                if (Regex("401|403|429|登录|驗證|验证|captcha|权限",RegexOption.IGNORE_CASE).containsMatchIn(e.message.orEmpty())) throw e
            }
        }
        throw last ?: error("没有可用线路")
    }

    private suspend fun list(source: Source, method: String, vararg args: Any) = useSource(source.id) {
        JSONObject(call(method,*args)).getJSONArray("items").objects().map { it.book(id) }
            .filter { it.title.isNotBlank() && it.url.isNotBlank() }.distinctBy { it.url }
    }

    override suspend fun searchPage(source: Source, query: String, page: Int) = useSource(source.id) {
        val result=JSONObject(call("search",query,page))
        val entries=result.getJSONArray("items").objects().map { it.book(id) }
            .filter { it.title.isNotBlank() && it.url.isNotBlank() }.distinctBy { it.url }
        org.matane.mobile.SearchBatch(entries,entries.isNotEmpty() && result.optBoolean("hasNextPage",true))
    }
    override suspend fun search(source: Source, query: String, page: Int) = searchPage(source,query,page).items
    override suspend fun popular(source: Source, page: Int) = list(source,"getPopular",page)
    override suspend fun details(book: Book) = useSource(book.sourceId) {
        val (result,full) = detail(book)
        check(full.title.isNotBlank()) { "作品详情为空" }
        val chapters = JSONArray(call("getChapters",result)).objects()
            .map { Chapter(it.getString("url"),it.getString("name")) }
            .filter { it.url.isNotBlank() && it.name.isNotBlank() }.distinctBy { it.url }
        Details(full,chapters)
    }

    override suspend fun pages(book: Book, chapter: Chapter) = useSource(book.sourceId) {
        require(!chapter.name.startsWith("🔒")) { "章节需要登录或购买" }
        val input = JSONObject().put("url",chapter.url).put("name",chapter.name)
        JSONArray(call("getPages",input)).objects().map {
            Page(it.optString("imageUrl").ifBlank { it.optString("url") },
                it.optJSONObject("headers")?.stringMap().orEmpty(), it.toString())
        }.filter { it.url.isNotBlank() }
    }

    override suspend fun cover(book: Book) = useSource(book.sourceId) {
        require(book.cover.isNotBlank()) { "来源没有提供封面" }
        val thumb=book.cover.replace(Regex("@450w[.]webp$"),"@320w.webp")
        if (thumb!=book.cover && bundle=="bilibili-zh-local") {
            try { return@useSource fetch(thumb,null,emptyMap()).also { org.matane.mobile.checkPixels(it) } }
            catch (cancel:CancellationException) { throw cancel }
            catch (_:Exception) { /* Fall back to the original cover below. */ }
        }
        fetch(book.cover,null,emptyMap())
    }
    override suspend fun image(book: Book, page: Page) = useSource(book.sourceId) {
        val info = if (page.extra.isBlank()) JSONObject().put("imageUrl",page.url) else JSONObject(page.extra)
        fetch(page.url,info,page.headers)
    }
}
