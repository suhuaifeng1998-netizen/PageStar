package org.matane.mobile.engine

import com.dokar.quickjs.QuickJs
import com.dokar.quickjs.binding.asyncFunction
import com.dokar.quickjs.binding.function
import java.math.BigInteger
import java.nio.charset.Charset
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.interfaces.ECPrivateKey
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPrivateKeySpec
import java.security.spec.ECPublicKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser

// 1.0.5 drains pending jobs before evaluate returns, but serializes a returned
// Promise as its state. Resolve into a JS slot and read the settled string.
internal suspend fun QuickJs.awaitString(code: String, file: String = "rule.js"): String {
    evaluate<String>(code + """
        .then(value => { globalThis.__answer = value },
              error => { globalThis.__failure = String(error) });
        'scheduled'
    """.trimIndent(), file)
    return evaluate<String>("""
        if (globalThis.__failure) throw Error(globalThis.__failure);
        if (typeof globalThis.__answer !== 'string') throw Error('来源未返回数据');
        globalThis.__answer
    """.trimIndent(),file)
}

internal fun ByteArray.base64(): String = Base64.getEncoder().encodeToString(this)
private fun String.unbase64() = Base64.getDecoder().decode(replace('-', '+').replace('_','/').filterNot(Char::isWhitespace))
internal fun ByteArray.hash(algorithm: String = "SHA-256") =
    MessageDigest.getInstance(algorithm).digest(this).joinToString("") { (it.toInt() and 255).toString(16).padStart(2,'0') }

private fun component(value: String, charset: Charset): String {
    val bytes = value.toByteArray(charset)
    require(String(bytes, charset) == value) { "关键词不支持此编码" }
    return buildString {
        for (byte in bytes) {
            val code = byte.toInt() and 255
            val c = code.toChar()
            if (c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c in "_.!~*'()-") append(c)
            else append('%').append(code.toString(16).uppercase().padStart(2, '0'))
        }
    }
}

private fun BigInteger.octets(): ByteArray {
    val bytes = toByteArray()
    return ByteArray(32) { bytes.getOrElse(bytes.size - 32 + it) { 0 } }
}
private fun keyPair(): JSONObject {
    val pair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    val point = (pair.public as ECPublicKey).w
    return JSONObject().put("privateKey", (pair.private as ECPrivateKey).s.octets().base64())
        .put("publicKey", (byteArrayOf(4) + point.affineX.octets() + point.affineY.octets()).base64())
}
private fun sharedSecret(secret: ByteArray, peer: ByteArray): String {
    require(secret.size == 32 && peer.size == 65 && peer[0].toInt() == 4)
    val params = java.security.AlgorithmParameters.getInstance("EC").apply { init(ECGenParameterSpec("secp256r1")) }
        .getParameterSpec(java.security.spec.ECParameterSpec::class.java)
    val point = ECPoint(BigInteger(1, peer.copyOfRange(1,33)), BigInteger(1, peer.copyOfRange(33,65)))
    val factory = KeyFactory.getInstance("EC")
    return KeyAgreement.getInstance("ECDH").apply {
        init(factory.generatePrivate(ECPrivateKeySpec(BigInteger(1,secret), params)))
        doPhase(factory.generatePublic(ECPublicKeySpec(point, params)), true)
    }.generateSecret().base64()
}

/** Handles only live for one evaluation. No Android objects or disk APIs are exposed to scripts. */
internal class RuleHost(private val session: Requests, var image: ByteArray? = null) {
    private val elements = mutableListOf<Element>()
    var workCategories:String?=null
        private set
    fun detailDocument()=elements.firstOrNull { it is org.jsoup.nodes.Document } as? org.jsoup.nodes.Document
    private fun save(element: Element): Int {
        check(elements.size < 65000) { "页面节点过多" }
        elements.add(element)
        return elements.lastIndex
    }

    private fun html(op: String, args: JSONArray): Any? {
        if (op == "html.load") {
            val options = args.getJSONObject(1)
            val parser = if (options.optBoolean("xml")) Parser.xmlParser() else Parser.htmlParser()
            val doc = Jsoup.parse(args.getString(0), options.optString("baseUrl"), parser)
            doc.outputSettings().prettyPrint(false)
            return save(doc)
        }
        val el = elements[args.getInt(0)]
        val key = args.optString(1)
        return when (op) {
            "html.select" -> JSONArray(el.select(key).filter { it !== el }.map(::save))
            "html.selectFirst" -> el.select(key).firstOrNull { it !== el }?.let(::save)
            "html.text" -> if (el.tagName() in setOf("script","style")) el.data() else el.wholeText().trim()
            "html.ownText" -> el.textNodes().joinToString("") { it.wholeText }.trim()
            "html.html" -> el.html()
            "html.attr" -> el.attr(key).takeIf { el.hasAttr(key) }
            "html.absUrl" -> el.absUrl(key).takeIf { it.isNotEmpty() }
            else -> error(op)
        }
    }

    private fun sync(op: String, args: JSONArray): Any? = when (op) {
        "log", "prefs.get" -> null
        "crypto.hash" -> args.getString(1).toByteArray().hash(when(args.getString(0)) {
            "md5" -> "MD5"
            "sha1" -> "SHA-1"
            "sha256" -> "SHA-256"
            else -> error("未知摘要算法")
        })
        "crypto.p256KeyPair" -> keyPair()
        "crypto.p256SharedSecret" -> sharedSecret(args.getString(0).unbase64(),args.getString(1).unbase64())
        "encoding.uriComponent" -> component(args.getString(0), Charset.forName(args.getString(1)))
        "encoding.decode" -> String(args.getString(0).unbase64(), Charset.forName(args.getString(1)))
        "base64.encode" -> args.getString(0).toByteArray().base64()
        "base64.decode" -> args.getString(0).unbase64().decodeToString()
        "utf8.encode" -> JSONArray(args.getString(0).toByteArray().map { it.toInt() and 255 })
        "utf8.decode" -> args.getJSONArray(0).let { list -> ByteArray(list.length()) { list.getInt(it).toByte() }.decodeToString() }
        else -> html(op, args)
    }

    private suspend fun async(op: String, args: JSONArray): Any? = when (op) {
        "http.request" -> session.http(args.getJSONObject(0)).also { result ->
            // Keep only the genre text from the already parsed work, never the raw response.
            if(args.getJSONObject(0).optString("url").startsWith("https://xapi.xinmanhua.net/worksinfos/"))
                workCategories=result.optJSONObject("body")?.optJSONObject("data")?.optJSONObject("attributes")?.optString("workscate")
        }
        "sleep" -> delay(args.getLong(0).coerceIn(0L, 5000L)).let { null }
        "storage.get" -> session.storage[args.getString(0)]
        "storage.set" -> {
            val value = args.get(1)
            require(value.toString().length <= 65536 && session.storage.size < 256)
            session.storage[args.getString(0)] = value
            null
        }
        "storage.remove" -> session.storage.remove(args.getString(0))
        else -> error(op)
    }

    private inline fun bridge(args: Array<Any?>, call: (String, JSONArray) -> Any?): String = try {
        JSONObject().put("value", call(args[0] as String, JSONArray(args[1] as String)) ?: JSONObject.NULL).toString()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        JSONObject().put("error", JSONObject().put("message", e.message ?: e.javaClass.simpleName)).toString()
    }

    fun install(js: QuickJs) {
        js.function<String>("__hostSync") { bridge(it) { op,args -> sync(op,args) } }
        js.asyncFunction<String>("__hostAsync") { bridge(it) { op,args -> async(op,args) } }
        js.function<Any>("__hostBytes") { params ->
            val args = JSONArray(params[1] as String)
            when (val op = params[0]) {
                "image.take" -> checkNotNull(image)
                "image.put" -> { image = params[2] as ByteArray; true }
                "base64.decodeBytes" -> args.getString(0).unbase64()
                "base64.encodeBytes" -> (params[2] as ByteArray).base64()
                "aes.decrypt" -> {
                    val mode = args.getString(0).uppercase()
                    require(mode in setOf("CBC","CTR","ECB"))
                    val padding = if (mode == "CTR" || !args.getBoolean(1)) "NoPadding" else "PKCS5Padding"
                    val cipher = Cipher.getInstance("AES/" + mode + "/" + padding)
                    val key = SecretKeySpec(params[3] as ByteArray, "AES")
                    if (mode == "ECB") cipher.init(Cipher.DECRYPT_MODE, key)
                    else cipher.init(Cipher.DECRYPT_MODE, key, IvParameterSpec(params[4] as ByteArray))
                    cipher.doFinal(params[2] as ByteArray)
                }
                else -> error("未知二进制操作 " + op)
            }
        }
    }
}
