package org.matane.mobile.routes

import java.io.IOException
import java.io.InterruptedIOException
import java.net.InetAddress
import java.net.UnknownHostException
import java.security.cert.CertificateException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import javax.net.ssl.SSLPeerUnverifiedException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.ConnectionPool
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.jsoup.Jsoup
import org.matane.mobile.providers.Jinman
import org.matane.mobile.providers.JmConfig

internal data class RouteCheck(val usable: Boolean, val message: String, val elapsedMs: Long)

internal suspend fun probeRoute(host: String): RouteCheck = withContext(Dispatchers.IO) {
    val start = System.nanoTime()
    val reason = try {
        // Bound the whole operation, including DNS, even if the system resolver is slow to return.
        val result = withTimeoutOrNull(13_000) { RouteProbe.check(host) }
        if (result == null) "连接超时" else null
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (e: Exception) {
        RouteProbe.failure(e)
    }
    RouteCheck(reason == null, reason ?: "列表可用", (System.nanoTime() - start) / 1_000_000)
}

internal object RouteProbe {
    private val mirrors = setOf("manwauc.cc","manwaue.cc","manwa.me")
    private val independent = setOf("www.manwatw.cc","www.manwamh5.com")
    private val hosts = setOf(
        "18comic.vip", "jmcomic-zzz.one", "jmcomic-zzz.org",
        "comic18j-fufi.com", "comic18j-bubu.com", "comic18j-kiki.com",
    )
    private const val MAX_BYTES = 3L * 1024 * 1024
    private class Rejected(val reason: String) : IOException(reason)

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(12, TimeUnit.SECONDS)
            .dns(object : Dns {
                override fun lookup(hostname: String) = Dns.SYSTEM.lookup(hostname)
                    .filter(::publicAddress).ifEmpty { throw Rejected("域名指向本地地址") }
            })
            .addNetworkInterceptor { chain ->
                val response = chain.proceed(chain.request())
                // Check Location before OkHttp attempts another DNS lookup or TLS connection.
                val reason = redirectError(response)
                if (reason != null) {
                    response.close()
                    throw Rejected(reason)
                }
                response
            }.build()
    }

    internal fun publicAddress(ip: InetAddress): Boolean =
        !ip.isAnyLocalAddress && !ip.isLoopbackAddress && !ip.isLinkLocalAddress &&
            !ip.isSiteLocalAddress && !ip.isMulticastAddress &&
            !(ip.address.size == 16 && ip.address[0].toInt() and 254 == 252)

    internal fun redirectError(response: Response): String? {
        if (!response.isRedirect) return null
        val url = response.request.url
        val next = response.header("Location")?.let(url::resolve) ?: return "无效重定向"
        return when {
            !next.isHttps -> "拒绝非 HTTPS 跳转"
            next.host != url.host && !(url.host in mirrors && next.host=="manwa.me") -> "重定向至其他域名"
            next.port != url.port || next.username.isNotEmpty() || next.password.isNotEmpty() -> "拒绝异常跳转"
            else -> null
        }
    }

    suspend fun check(host: String) {
        if(host in JmConfig.hosts) {
            check(Jinman(host).list("latest",1).isNotEmpty())
            return
        }
        val path=when(host) {
            in hosts -> "/albums?o=mv&page=1"
            in mirrors -> "/rank"
            in independent -> "/"
            else -> throw Rejected("未收录的线路")
        }
        val request = Request.Builder().url("https://$host$path")
            .header("Referer", "https://$host/")
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/139.0.0.0 Safari/537.36")
            .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.6")
            .header("Cache-Control", "no-cache")
            .build()
        // Never reuse sockets from a prior VPN node or send the reader's cookies.
        val call = client.newBuilder().connectionPool(ConnectionPool(0, 1, TimeUnit.SECONDS))
            .build().newCall(request)
        suspendCancellableCoroutine<Unit> { continuation ->
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resumeWith(Result.failure(e))
                }

                override fun onResponse(call: Call, response: Response) {
                    val result = runCatching {
                        response.use {
                            if (!continuation.isActive) return
                            listError(it)?.let { reason -> throw Rejected(reason) }
                        }
                        Unit
                    }
                    continuation.resumeWith(result)
                }
            })
        }
    }

    // Mirror the card requirements in tools/sources/jinman.js. No images are requested.
    private const val CARDS = ".thumb-overlay a[href*=\"/album/\"], .well-sm a[href*=\"/album/\"], " +
        ".row .p-t-5 a[href*=\"/album/\"], .thumb-overlay-albums a[href*=\"/album/\"]"
    private val album = Regex("/album/[0-9]+")
    private val challenge = Regex("Just a moment|Access denied|安全[验驗][证證]|年[齡龄][确確][認认]|人[机機][验驗][证證]", RegexOption.IGNORE_CASE)

    internal fun listError(response: Response): String? {
        if (!response.isSuccessful) return when (response.code) {
            401 -> "HTTP 401 · 需要登录"
            403 -> "HTTP 403 · 拒绝访问"
            429 -> "HTTP 429 · 请求频繁"
            else -> "HTTP " + response.code
        }
        val body = response.body ?: return "列表为空"
        val source = body.source()
        if (body.contentLength() > MAX_BYTES || source.request(MAX_BYTES + 1)) return "响应过大"
        val html = source.readUtf8().removePrefix("\uFEFF")
        if (html.isBlank()) return "列表为空"
        val doc = Jsoup.parse(html, response.request.url.toString())
        if (doc.selectFirst("#challenge-form, #cf-challenge-running, .g-recaptcha, .cf-turnstile") != null ||
            challenge.containsMatchIn(doc.title())) return "需要网站验证"
        val host = response.request.url.host
        if (host in mirrors) {
            val canonical=doc.selectFirst("link[rel=canonical]")?.attr("href").orEmpty()
            if (!canonical.startsWith("https://manwa.me/") || !doc.title().contains("漫蛙")) return "未识别到漫蛙站点"
            return if(doc.select("#rankList_2 > a[title][href^=/book/]").isEmpty()) "未识别到排行榜" else null
        }
        if (host in independent) {
            val listed=doc.select("a[href*=/comic/], a[href^=/book/]").any {
                it.attr("href").substringAfterLast('/').isNotBlank() && (it.text().isNotBlank() || it.hasAttr("title") || it.selectFirst("img[alt]")!=null)
            }
            return if(listed) null else "未识别到作品列表"
        }
        val valid = doc.select(CARDS).any { card ->
            if (!album.containsMatchIn(card.attr("href"))) return@any false
            val image = card.selectFirst("img") ?: return@any false
            listOf(card.selectFirst(".title-truncate,.video-title,.title")?.wholeText()?.trim(),
                card.attr("title"), image.attr("title"), image.attr("alt"))
                .firstOrNull { !it.isNullOrEmpty() }?.isNotBlank() == true
        }
        return when {
            valid -> null
            doc.selectFirst("input[type=password]") != null -> "需要登录"
            else -> "未识别到作品列表"
        }
    }

    fun failure(error: Throwable): String = when {
        error is Rejected -> error.reason
        error is UnknownHostException -> "DNS 解析失败"
        error is InterruptedIOException -> "连接超时"
        error is SSLPeerUnverifiedException || generateSequence(error) { it.cause }.any { it is CertificateException } -> "证书校验失败"
        error is SSLException -> "TLS 连接失败"
        error is java.net.ProtocolException && error.message?.contains("follow-up", true) == true -> "重定向过多"
        error is IOException -> "网络连接失败"
        else -> "列表解析失败"
    }
}
