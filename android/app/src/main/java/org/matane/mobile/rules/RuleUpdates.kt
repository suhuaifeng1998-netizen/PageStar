package org.matane.mobile.rules

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.AtomicFile
import com.dokar.quickjs.quickJs
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.interfaces.RSAPublicKey
import java.time.Instant
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.matane.mobile.BuildConfig
import org.matane.mobile.engine.hash

/** The complete active overlay is one signed file. No archive extraction or filesystem paths from a package. */
object RuleUpdates {
    private const val maxSize = 6 * 1024 * 1024
    private val lock = Any()
    private val magic = "MTRULES1".toByteArray()
    private val digest = Regex("[0-9a-f]{64}")
    private data class Overlay(val version: Long, val assets: Map<String,ByteArray>)

    private class Base(context: Context) {
        val data = context.assets.open("sources/catalog.json").use { it.readBytes() }
        val sha = data.hash()
        val file = AtomicFile(File(context.noBackupFilesDir,"rules-" + BuildConfig.VERSION_CODE + "-" + sha))
    }

    fun assets(context: Context): Map<String,ByteArray> = synchronized(lock) {
        org.matane.mobile.update.PageUpdates.resources(context) + runCatching { current(context,Base(context))?.assets }.getOrNull().orEmpty()
    }

    fun version(context: Context): Long = synchronized(lock) {
        runCatching { current(context,Base(context))?.version }.getOrNull() ?: 0L
    }

    suspend fun install(context: Context, uri: Uri): Long = withContext(Dispatchers.IO) {
        require(uri.scheme == "content") { "请从系统文件选择器导入规则包" }
        val data = checkNotNull(context.contentResolver.openInputStream(uri)) { "无法打开规则包" }.use { it.limited() }
        importBytes(context,data)
    }

    internal fun importBytes(context: Context, data: ByteArray): Long = synchronized(lock) {
        val base = Base(context)
        val next = verify(context,base,data)
        val old = current(context,base)
        require(next.version > (old?.version ?: 0L)) { "规则包已安装或版本较旧" }
        require(next.assets.keys.containsAll(old?.assets?.keys.orEmpty())) { "更新缺少已安装的规则" }
        for ((file,bytes) in next.assets) {
            if (file.endsWith(".js")) quickJs(Dispatchers.IO) {
                memoryLimit = 48L shl 20
                compile(bytes.decodeToString(throwOnInvalidSequence = true),file)
            }
        }
        val stream = base.file.startWrite()
        try {
            stream.write(data)
            stream.fd.sync()
            base.file.finishWrite(stream)
        } catch (e: Throwable) {
            base.file.failWrite(stream)
            throw e
        }
        check(base.file.openRead().use { it.limited() }.contentEquals(data)) { "未能保存完整规则包" }
        next.version
    }

    private fun InputStream.limited(): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(16384)
        while (true) {
            val count = read(buffer)
            if (count < 0) break
            require(output.size() + count <= maxSize) { "规则包超过大小限制" }
            output.write(buffer,0,count)
        }
        return output.toByteArray()
    }

    private fun current(context: Context, base: Base): Overlay? {
        val bytes = try {
            base.file.openRead().use { it.limited() }
        } catch (_: java.io.FileNotFoundException) {
            return null
        }
        return verify(context,base,bytes)
    }

    @Suppress("DEPRECATION")
    private fun key(context: Context): RSAPublicKey {
        val pm = context.packageManager
        val signatures = if (Build.VERSION.SDK_INT >= 28) {
            pm.getPackageInfo(context.packageName,PackageManager.GET_SIGNING_CERTIFICATES).signingInfo?.apkContentsSigners
        } else pm.getPackageInfo(context.packageName,PackageManager.GET_SIGNATURES).signatures
        val signer = requireNotNull(signatures?.singleOrNull()) { "无法确认应用签名" }
        val certificate = CertificateFactory.getInstance("X.509").generateCertificate(signer.toByteArray().inputStream())
        return requireNotNull(certificate.publicKey as? RSAPublicKey) { "应用签名不是 RSA" }
            .also { require(it.modulus.bitLength() >= 2048) }
    }

    private fun verify(context: Context, base: Base, data: ByteArray): Overlay {
        require(data.size in 269..maxSize && data.copyOfRange(0,8).contentEquals(magic)) { "规则包格式不正确" }
        val pub = key(context)
        val size = ByteBuffer.wrap(data,8,4).int
        val end = data.size - (pub.modulus.bitLength()+7)/8
        require(size > 0 && size == end-12) { "规则包长度不正确" }
        val valid = Signature.getInstance("SHA256withRSA").run {
            initVerify(pub)
            update(data,0,end)
            verify(data,end,data.size-end)
        }
        require(valid) { "规则包签名无效" }
        val payload = JSONObject(data.decodeToString(12,end,throwOnInvalidSequence = true))
        val catalog = JSONObject(base.data.decodeToString())
        require(payload.getString("package") == context.packageName &&
            payload.getLong("appVersion") == BuildConfig.VERSION_CODE.toLong() &&
            payload.getString("catalogSha") == base.sha &&
            payload.getString("engineSha") == catalog.getString("engineSha")) { "规则包与当前应用或来源目录不匹配" }
        val version = payload.getLong("revision")
        require(version in 1L..9007199254740991L)
        require(payload.getString("platform") == "Android" && payload.getInt("api") >= 26)
        val rows = catalog.getJSONArray("rows").objects()
        val bundles = payload.getJSONArray("bundles").objects()
        require(bundles.isNotEmpty() && bundles.size <= rows.size)
        val files = mutableMapOf<String,ByteArray>()
        for (bundle in bundles) {
            val name = bundle.getString("bundle")
            val file = name + ".js"
            val matched = rows.filter { it.getString("bundle") == name }
            require(matched.isNotEmpty() && !files.containsKey(file)) { "规则包包含未知或重复来源" }
            val bytes = Base64.getDecoder().decode(bundle.getString("script"))
            require(bytes.size in 1..1048576)
            val sha = bytes.hash()
            val results = bundle.getJSONArray("evidence").objects()
            require(results.size == matched.size) { "缺少逐来源验证记录" }
            for (row in matched) {
                val record = results.singleOrNull { it.getString("id") == row.getString("id") &&
                    it.optString("route") == row.optString("route") }
                require(record != null && record.getString("sha") == sha) { "验证记录与来源或脚本不符" }
                validateEvidence(record)
                row.put("sha",sha)
            }
            files[file] = bytes
        }
        files["catalog.json"] = catalog.toString().toByteArray()
        return Overlay(version,files)
    }

    private fun JSONArray.objects() = List(length()) { getJSONObject(it) }

    private fun validateEvidence(r: JSONObject) {
        val hashes = mutableSetOf<String>()
        fun decoded(image: JSONObject) {
            val sha = image.getString("sha")
            require(image.getInt("width") >= 64 && image.getInt("height") >= 64 &&
                image.getInt("bytes") > 0 && image.getInt("colors") > 1 &&
                digest.matches(sha) && hashes.add(sha)) { "缺少有效的图片解码记录" }
        }
        require(r.getBoolean("passed") && !r.getBoolean("restricted") && r.getString("stage") == "read")
        require(!Instant.parse(r.getString("finishedAt")).isBefore(Instant.parse(r.getString("startedAt"))))
        for (field in listOf("query","title","detailTitle","chapter")) require(digest.matches(r.getString(field+"Sha")))
        val unlocked = r.getInt("publicChapters")
        require(r.getInt("searchCount") > 0 && unlocked in 1..r.getInt("chapterCount") && r.getInt("pageCount") > 0)
        decoded(r.getJSONObject("cover"))
        val images = r.getJSONArray("images").objects()
        require(images.size == minOf(2,r.getInt("pageCount")))
        images.forEach(::decoded)
        if (unlocked > 1) {
            val other = r.getJSONObject("other")
            require(other.getInt("pageCount") > 0 && digest.matches(other.getString("chapterSha")))
            decoded(other.getJSONArray("images").objects().single())
        }
    }
}
