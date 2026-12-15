package org.matane.mobile.update

import android.content.*
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.AtomicFile
import androidx.core.content.FileProvider
import kotlinx.coroutines.*
import okhttp3.*
import org.json.JSONObject
import java.io.*
import java.security.*
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream
import org.matane.mobile.BuildConfig
import org.matane.mobile.engine.hash

internal object PageUpdates {
    const val baseRevision=2026121501L
    const val repo="suhuaifeng1998-netizen/PageStar"
    private const val key="MIIBojANBgkqhkiG9w0BAQEFAAOCAY8AMIIBigKCAYEA1TycWsUcojs3HHkl9Hg8MZVQiyvW+I5LE/Yl6rFbGB3In7OPrEjfHwswp59Qh70afi4jLE+Nvwte1qtVzSslzluS2ngIoRySAgBxg+kpBTDTf/cRYcPV0lde/b6u7qaL5fb1kmr05o8KU3oJB9/S41cYe3ZZB/4/+ay0d0AwjLwVSwBBjJSqWcjwwAIPP+qniK+NM0jZxZgAUldDQh5AsX0c9GEuvqle13RFZrw4vnkaAt1iftvym44goVZgxwfdudrLy5EQplzuyHZQrXUF7at/LgBTnDQ1stJKdf8GetzWfegaZ0onBRdMAKh2cSNxVPtej4YIHKuJ46p+3wvS8PP6fIkIhdLRelCG7AW/Jc8ppYek2CVhqR0BRQFwNloj5zJT8X7riJrd5kgI5Y63M9Wq3+HmUQMxooARqN0g/129v/PLN3v28jREYjXrfUQ4M4vp58kG0VJVg0emjETaLzk8i9rvbtdeIV42OFwMJgk4fuv6Ndtq+i+l43bOp3aNAgMBAAE="
    private val client=OkHttpClient.Builder().connectTimeout(10,TimeUnit.SECONDS)
        .readTimeout(30,TimeUnit.SECONDS).followSslRedirects(false).build()
    private val paths=listOf("https://raw.githubusercontent.com/$repo/main/update/",
        "https://api.github.com/repos/$repo/contents/update/")
    fun prefs(c:Context)=c.getSharedPreferences("pagestar-updates",Context.MODE_PRIVATE)
    private fun get(url:String,offset:Long=0):Response {
        val request=Request.Builder().url(url).header("Accept","application/vnd.github.raw+json")
        if(offset>0) request.header("Range","bytes=$offset-")
        return client.newCall(request.build()).execute()
    }
    private fun small(url:String,limit:Int)=get(url).use {
        check(it.code==200){"HTTP ${it.code}"}
        val src=checkNotNull(it.body).source()
        require(!src.request(limit+1L))
        src.readByteArray()
    }
    fun verify(raw:ByteArray,sig:ByteArray):JSONObject {
        val publicKey=KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(key)))
        require(Signature.getInstance("SHA256withRSA").run{
            initVerify(publicKey);update(raw);verify(Base64.getMimeDecoder().decode(sig))
        }){"更新清单签名错误"}
        return JSONObject(raw.decodeToString()).also { require(it.getInt("schema")==1) }
    }
    data class Feed(val json:JSONObject,val raw:ByteArray,val sig:ByteArray)
    suspend fun feed(c:Context):Feed=withContext(Dispatchers.IO){
        for(path in paths) try {
            val raw=small(path+"manifest.json",128*1024)
            val sig=small(path+"manifest.sig",2048)
            val json=verify(raw,sig)
            val p=prefs(c)
            val serial=json.getLong("serial")
            synchronized(this@PageUpdates){
                require(serial>=p.getLong("serial",0))
                p.edit().putLong("serial",serial).putLong("last",System.currentTimeMillis()).apply()
            }
            return@withContext Feed(json,raw,sig)
        } catch(e:CancellationException){throw e} catch(_:Exception){}
        error("无法获取有效更新清单，请稍后重试")
    }
    fun app(feed:Feed,c:Context):JSONObject {
        val stable=feed.json.getJSONObject("android")
        val beta=feed.json.optJSONObject("androidBeta")
        return if(prefs(c).getBoolean("beta",false) && beta!=null &&
            beta.getInt("versionCode")>stable.getInt("versionCode")) beta else stable
    }
    private val lock=kotlinx.coroutines.sync.Mutex()
    private suspend fun download(c:Context,item:JSONObject,name:String,progress:(Int)->Unit):File=withContext(Dispatchers.IO) {
        val size=item.getLong("size")
        val hash=item.getString("sha256")
        val tag=item.getString("release")
        require(size in 1..(if(name.endsWith(".apk")) 180000000L else 12000000L) &&
            hash.matches(Regex("[a-f0-9]{64}")) && tag.matches(Regex("[a-zA-Z0-9.-]+")) && name==item.getString("file"))
        val dir=File(c.cacheDir,"updates").apply{mkdirs()}
        val part=File(dir,hash+".part")
        val dest=File(dir,name)
        fun valid(f:File)=f.length()==size && f.readBytes().hash()==hash
        if(valid(dest)) return@withContext dest
        repeat(3) { turn->
            ensureActive()
            try {
                if(part.length()>=size)part.delete()
                val offset=part.length()
                get("https://github.com/$repo/releases/download/$tag/$name",offset).use { response->
                    val append=response.code==206 && offset>0 &&
                        response.header("Content-Range").orEmpty().startsWith("bytes $offset-")
                    if(!append && response.code!=200){part.delete();error("下载失败 HTTP ${response.code}")}
                    var n=if(append) offset else 0L
                    FileOutputStream(part,append).use { out->
                        val buf=ByteArray(65536)
                        val input=checkNotNull(response.body).byteStream()
                        var last=-1
                        while(true){
                            ensureActive()
                            val len=input.read(buf)
                            if(len<0)break
                            n+=len;require(n<=size)
                            out.write(buf,0,len)
                            val percent=(n*100/size).toInt()
                            if(percent!=last){progress(percent);last=percent}
                        }
                    }
                }
                check(valid(part)){"更新包校验失败"}
                check(part.renameTo(dest))
                return@withContext dest
            } catch(e:CancellationException){throw e} catch(e:Exception){if(turn==2)throw e;delay(800L*(turn+1))}
        }
        error("无法下载")
    }
    private fun store(c:Context)=AtomicFile(File(c.noBackupFilesDir,"public-resources-"+BuildConfig.VERSION_CODE))
    private fun unpack(c:Context,meta:JSONObject,bytes:ByteArray):Map<String,ByteArray>{
        require(meta.getInt("versionCode")==BuildConfig.VERSION_CODE && bytes.hash()==meta.getString("sha256"))
        val baseline=JSONObject(c.assets.open("sources/catalog.json").bufferedReader().use{it.readText()})
        val out=mutableMapOf<String,ByteArray>()
        ZipInputStream(bytes.inputStream()).use { zip->
            var total=0
            while(true){
                val entry=zip.nextEntry?:break
                require(entry.name.matches(Regex("[a-zA-Z0-9_.-]+")) && entry.name !in out && out.size<150)
                val buf=ByteArrayOutputStream()
                val chunk=ByteArray(8192)
                while(true){
                    val n=zip.read(chunk)
                    if(n<0)break
                    total+=n;require(total<=24*1024*1024)
                    buf.write(chunk,0,n)
                }
                out[entry.name]=buf.toByteArray()
            }
        }
        val next=JSONObject(out.getValue("catalog.json").decodeToString())
        require(next.getString("engineSha")==baseline.getString("engineSha"))
        val rows=next.getJSONArray("rows")
        val old=baseline.getJSONArray("rows")
        require(rows.length()==old.length())
        for(i in 0 until rows.length()){
            val row=rows.getJSONObject(i)
            for(k in listOf("id","route","key","adult","bundle","interval"))
                require(row.optString(k)==old.getJSONObject(i).optString(k))
            require(out.getValue(row.getString("bundle")+".js").hash()==row.getString("sha"))
        }
        require(out.getValue("host.js").contentEquals(c.assets.open("sources/host.js").use{it.readBytes()}))
        out["discovery.json"]?.let { org.matane.mobile.parseHomes(it) }
        return out
    }
    @Synchronized fun resources(c:Context):Map<String,ByteArray> = runCatching {
        DataInputStream(store(c).openRead()).use { input->
            fun block(max:Int)=ByteArray(input.readInt().also{require(it in 1..max)}).also{input.readFully(it)}
            val meta=verify(block(131072),block(2048)).getJSONObject("resources").getJSONObject("android")
            require(meta.getLong("revision")>=revision(c))
            unpack(c,meta,block(12000000))
        }
    }.getOrDefault(emptyMap())
    fun revision(c:Context)=maxOf(baseRevision,prefs(c).getLong("resource-"+BuildConfig.VERSION_CODE,0))
    suspend fun refresh(c:Context,feed:Feed):String=withContext(Dispatchers.IO){
        val m=feed.json.getJSONObject("resources").getJSONObject("android")
        val n=m.getLong("revision")
        if(m.getInt("versionCode")<BuildConfig.VERSION_CODE)return@withContext "已使用当前版本内置资源"
        if(m.getInt("versionCode")>BuildConfig.VERSION_CODE)return@withContext "请先升级应用"
        if(n<=revision(c))return@withContext "资源已是最新"
        if(!lock.tryLock())return@withContext "正在更新"
        try{
            val bytes=download(c,m,"android-resources.zip"){}.readBytes()
            val files=unpack(c,m,bytes)
            for((file,script) in files) if(file.endsWith(".js")) com.dokar.quickjs.quickJs(Dispatchers.IO){
                memoryLimit=48L shl 20;compile(script.decodeToString(throwOnInvalidSequence=true),file)
            }
            synchronized(this@PageUpdates){
                require(n>revision(c))
                val file=store(c)
                val stream=file.startWrite()
                try{
                    val data=DataOutputStream(stream)
                    for(b in listOf(feed.raw,feed.sig,bytes)){data.writeInt(b.size);data.write(b)}
                    data.flush();file.finishWrite(stream)
                }catch(t:Throwable){file.failWrite(stream);throw t}
                prefs(c).edit().putLong("resource-"+BuildConfig.VERSION_CODE,n).apply()
            }
            "资源已更新，重启后生效"
        }finally{lock.unlock()}
    }
    @Suppress("DEPRECATION")
    suspend fun apk(c:Context,item:JSONObject,progress:(Int)->Unit):File=withContext(Dispatchers.IO){
        check(lock.tryLock()){"正在更新，请稍后重试"}
        try{
            val f=download(c,item,"PageStar.apk",progress)
            val pm=c.packageManager
            val flags=android.content.pm.PackageManager.GET_SIGNATURES
            val pkg=checkNotNull(pm.getPackageArchiveInfo(f.path,flags))
            require(pkg.packageName==c.packageName && pkg.versionCode==item.getInt("versionCode") &&
                pkg.versionCode>BuildConfig.VERSION_CODE && pkg.signatures?.singleOrNull()!=null &&
                pkg.signatures?.singleOrNull()==pm.getPackageInfo(c.packageName,flags).signatures?.singleOrNull()){"安装包版本或签名不匹配"}
            f
        }finally{lock.unlock()}
    }
    fun install(c:Context,f:File){
        if(!c.packageManager.canRequestPackageInstalls()){
            c.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+c.packageName)))
            return
        }
        val uri=FileProvider.getUriForFile(c,c.packageName+".updates",f)
        c.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }
}
