package org.matane.mobile.engine

import android.os.SystemClock
import java.io.IOException
import java.net.UnknownHostException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.withLock
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import org.json.JSONTokener

internal fun JSONObject.stringMap() = keys().asSequence().associateWith { getString(it) }

private class SessionCookies : CookieJar {
    private val cookies = mutableListOf<Cookie>()
    @Synchronized
    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        cookies.removeAll { it.expiresAt <= System.currentTimeMillis() }
        return cookies.filter { it.matches(url) }
    }
    @Synchronized
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        for (cookie in cookies) {
            this.cookies.removeAll { it.name == cookie.name && it.domain == cookie.domain && it.path == cookie.path }
            if (this.cookies.size >= 128) this.cookies.removeAt(0)
            this.cookies.add(cookie)
        }
    }
}

private val transport = OkHttpClient.Builder()
    .connectTimeout(9, TimeUnit.SECONDS)
    .readTimeout(15, TimeUnit.SECONDS)
    .callTimeout(22, TimeUnit.SECONDS)
    // Permit old HTTP links to upgrade to HTTPS. Never follow an HTTPS downgrade.
    .addNetworkInterceptor { chain ->
        val response = chain.proceed(chain.request())
        val next = response.header("Location")?.let { response.request.url.resolve(it) }
        if (response.isRedirect && response.request.url.isHttps && next?.isHttps == false) {
            response.close()
            throw IOException("来源要求跳转到不安全连接")
        }
        response
    }
    .dns(object : Dns {
        override fun lookup(hostname: String) = Dns.SYSTEM.lookup(hostname)
            .filterNot { it.isAnyLocalAddress || it.isLoopbackAddress || it.isLinkLocalAddress ||
                it.isSiteLocalAddress || it.isMulticastAddress ||
                (it.address.size == 16 && it.address[0].toInt() and 254 == 252) }
            .ifEmpty { throw UnknownHostException("不允许连接本地地址") }
    })
    .build()

/** A cookie jar, a pacing clock and a sandbox storage namespace per source and route. */
internal class Requests(private val interval: Long, private val route: String) {
    private val client = transport.newBuilder().cookieJar(SessionCookies())
        .addNetworkInterceptor { chain ->
            val req = chain.request()
            if (route.isNotBlank() && req.tag() != "image" && !allowedOrigin(req.url)) {
                throw IOException("该线路重定向至其他域名")
            }
            chain.proceed(req)
        }.build()
    private val limiter = Mutex()
    private val cdnSlots = Semaphore(3)
    // Only the two desktop aliases may redirect to the canonical Manwa domain.
    private fun allowedOrigin(url: HttpUrl) = url.isHttps && url.port == 443 &&
        (url.host == route || ((route=="manwaue.cc" || route=="manwauc.cc") && url.host=="manwa.me"))
    private var next = 0L
    val storage = java.util.concurrent.ConcurrentHashMap<String, Any>()

    private suspend fun <T> execute(request: Request, read: (Response, ByteArray) -> T): T {
        if (request.tag() == "image") {
            // Keep the site API paced; a separate CDN should not queue the next
            // chapter request behind a screenful of cover downloads.
            val origin = route.ifBlank { request.header("Referer")?.toHttpUrlOrNull()?.host.orEmpty() }
            if (origin.isNotBlank() && request.url.host != origin) {
                return cdnSlots.withPermit { send(request, read) }
            }
        }
        limiter.withLock {
            delay(next - SystemClock.elapsedRealtime())
            next = SystemClock.elapsedRealtime() + interval
        }
        return send(request,read)
    }

    private suspend fun <T> send(request: Request, read: (Response, ByteArray) -> T): T =
        suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)
                override fun onResponse(call: Call, response: Response) {
                    continuation.resumeWith(runCatching {
                        response.use {
                            val body = checkNotNull(it.body)
                            val cap = if (request.tag() == "image") 24L shl 20 else 6L shl 20
                            val source = body.source()
                            check(body.contentLength() <= cap && !source.request(cap + 1)) { "响应内容过大" }
                            read(it, source.readByteArray())
                        }
                    })
                }
            })
        }
    private fun request(url: String, headers: Map<String, String>): Request.Builder {
        val builder = Request.Builder().url(url)
            // These rules parse desktop HTML unless they explicitly request a mobile site.
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/139.0.0.0 Safari/537.36")
            .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.6")
        for ((name, value) in headers) {
            if (name.lowercase() !in setOf("host", "content-length", "accept-encoding", "connection", "proxy-authorization")) {
                builder.header(name, value)
            }
        }
        return builder
    }

    suspend fun image(url: String, defaults: Map<String, String>, override: Map<String, String>): ByteArray {
        val builder = request(url, defaults + override)
        return execute(builder.tag("image").build()) { response, bytes ->
            check(response.isSuccessful) { "图片 HTTP " + response.code }
            check(bytes.isNotEmpty()) { "图片内容为空" }
            bytes
        }
    }

    suspend fun http(input: JSONObject): JSONObject {
        val headers = input.optJSONObject("headers")?.stringMap().orEmpty()
        val builder = request(input.getString("url"), headers)
        when (input.optString("method", "GET").uppercase()) {
            "GET" -> Unit
            "POST" -> {
                val data = input.opt("body")
                var type = "text/plain"
                val text = when {
                    data is String -> data
                    data is JSONObject && data.has("json") -> {
                        type = "application/json"
                        data.get("json").toString()
                    }
                    data is JSONObject && data.has("form") -> {
                        type = "application/x-www-form-urlencoded"
                        data.getJSONObject("form").stringMap().entries.joinToString("&") {
                            URLEncoder.encode(it.key, "UTF-8") + "=" + URLEncoder.encode(it.value, "UTF-8")
                        }
                    }
                    else -> ""
                }
                val mediaType = headers.entries.find { it.key.equals("Content-Type", true) }?.value ?: type
                builder.post(text.toByteArray().toRequestBody(mediaType.toMediaTypeOrNull()))
            }
            else -> error("不支持的请求方法")
        }
        val req = builder.build()
        val scoped = if (route.isEmpty()) req else {
            check(req.url.host == route && req.url.isHttps)
            req
        }
        return execute(scoped) { response, bytes ->
            check(route.isEmpty() || allowedOrigin(response.request.url)) { "该线路重定向至其他域名" }
            val content = when (input.optString("responseType")) {
                "bytes" -> bytes.base64()
                "json" -> {
                    val text = bytes.decodeToString().removePrefix("\uFEFF")
                    runCatching { JSONTokener(text).nextValue() }.getOrDefault(text)
                }
                else -> bytes.decodeToString().removePrefix("\uFEFF")
            }
            val mapped = JSONObject()
            for ((k,v) in response.headers) mapped.put(k.lowercase(), v)
            JSONObject().put("url", response.request.url.toString()).put("status", response.code)
                .put("headers", mapped).put("body", content)
        }
    }
}
