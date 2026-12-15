package io.github.wa_ys.isolandis

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URI
import java.util.UUID
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection

data class Source(val url:String,val label:String="Original",val stream:Boolean=url.substringBefore('?').endsWith(".m3u8",true),val height:Int?=null,val name:String?=null)
class Vault(private val ctx:Context){
    private val prefs=ctx.getSharedPreferences("video_vault",0)
    private val dir=File(ctx.filesDir,"videos").apply {mkdirs()}
    private val pool=Executors.newFixedThreadPool(2)
    private val lookups=Executors.newSingleThreadExecutor()
    private val live=java.util.concurrent.ConcurrentHashMap<String,Task>()
    private class Task {
        @Volatile var paused=false
        @Volatile var done=0L
        @Volatile var total=0L
    }
    var tracking:Boolean
        get()=prefs.getBoolean("tracking",false)
        set(v){prefs.edit().putBoolean("tracking",v).apply()}
    fun rows(history:Boolean)=prefs.all.filterKeys {it.startsWith(if(history)"h-" else "v-")}.values.map {JSONObject(it as String)}
    private fun save(j:JSONObject){prefs.edit().putString(j.getString("id"),j.toString()).apply()}
    fun rename(j:JSONObject,title:String){
        if(title.isBlank()||status(j)!="Ready")return
        save(j.put("title",title.trim().take(140)))
    }
    fun remember(url:String,title:String,profile:String){
        if(!tracking)return
        val u=URI(url)
        val safe=url.substringBefore('#').substringBefore('?')+(u.rawQuery?.split("&")?.filter {it.substringBefore("=") in listOf("id","v","episode","ep","season")}?.takeIf {it.isNotEmpty()}?.joinToString("&","?")?:"")
        val id="h-"+UUID.nameUUIDFromBytes(safe.toByteArray())
        save(JSONObject().put("id",id).put("url",safe).put("title",title.take(140)).put("profile",profile).put("date",System.currentTimeMillis()))
        rows(true).sortedByDescending {it.getLong("date")}.drop(150).forEach {remove(it)}
    }
    fun remove(j:JSONObject){
        val id=j.getString("id")
        if(live.containsKey(id))return
        prefs.edit().remove(id).apply()
        if(id.startsWith("v-"))dir.listFiles()?.filter {it.name.startsWith(id)}?.forEach {it.delete()}
    }
    fun file(j:JSONObject)=File(dir,j.getString("id")+j.getString("ext"))
    private fun connect(url:String,offset:Long=0,validator:String=""):HttpsURLConnection {
        val u=URI(url)
        require(u.scheme=="https"&&u.host?.contains(".")==true&&u.userInfo==null)
        return (u.toURL().openConnection() as HttpsURLConnection).apply {
            instanceFollowRedirects=false
            connectTimeout=10000;readTimeout=20000
            setRequestProperty("Accept-Encoding","identity")
            if(offset>0){
                setRequestProperty("Range","bytes=$offset-")
                setRequestProperty("If-Range",validator)
            }
        }
    }
    private fun playlist(url:String):List<String>{
        val c=connect(url)
        try{
            require(c.responseCode==200)
            val buf=StringBuilder()
            c.inputStream.bufferedReader().use {reader->
                val chunk=CharArray(8192)
                while(true){
                    val n=reader.read(chunk)
                    if(n<0)break
                    buf.append(chunk,0,n)
                    require(buf.length<=2000000)
                }
            }
            val lines=buf.lines().map {it.trim()}.filter {it.isNotEmpty()}
            require(lines.first()=="#EXTM3U"&&lines.none {Regex("^#EXT-X-(KEY|SESSION-KEY|MAP|BYTERANGE|GAP|MEDIA:.*TYPE=AUDIO|DISCONTINUITY)").containsMatchIn(it)})
            return lines
        }finally{c.disconnect()}
    }
    fun choices(list:List<Source>,page:String,lookup:String,cancelled:()->Boolean,callback:(List<Source>,String?)->Unit){
        lookups.execute {
            if(cancelled())return@execute
            val result=mutableListOf<Source>()
            list.take(12).forEach {s->
                if(cancelled())return@execute
                if(!s.stream)result.add(s)
                else runCatching {
                    val lines=playlist(s.url)
                    if("#EXT-X-ENDLIST" in lines)result.add(s)
                    lines.forEachIndexed {i,l->
                        if(l.startsWith("#EXT-X-STREAM-INF:")){
                            val height=Regex("RESOLUTION=\\d+x(\\d+)").find(l)?.groupValues?.get(1)
                            val rate=Regex("BANDWIDTH=(\\d+)").find(l)?.groupValues?.get(1)?.toLong()?.div(1000)
                            val u=URI(s.url).resolve(lines[i+1])
                            if(u.scheme=="https"&&u.host!=null)result.add(Source(u.toString(),listOfNotNull(height?.plus("p"),rate?.toString()?.plus(" kbps")).joinToString(" · ").ifBlank {"Original"},true))
                        }
                    }
                }
            }
            if(cancelled())return@execute
            var error:String?=null
            if(page.isNotBlank()&&(result.isEmpty()||list.any {it.stream})){
                try{result.addAll(0,Extractor.inspect(ctx,page,lookup))}
                catch(e:Exception){error=Extractor.problem(e);android.util.Log.w("MediaCheck","Lookup failed: "+e.javaClass.simpleName)}
            }
            callback(result.distinctBy {it.url to it.height},error)
        }
    }
    fun add(s:Source,title:String,profile:String){
        val j=JSONObject().put("id","v-"+UUID.randomUUID()).put("url",s.url).put("title",title.take(140))
            .put("profile",profile).put("date",System.currentTimeMillis()).put("label",s.label)
            .put("ext",if(s.stream)".ts" else if(s.url.substringBefore("?").endsWith(".webm",true))".webm" else ".mp4")
        s.height?.let {j.put("height",it)}
        save(j);start(j)
    }
    fun busy()=live.isNotEmpty()
    fun percent():Int{
        val tasks=live.values.toList()
        if(tasks.isEmpty()||tasks.all{it.total<=0})return -1
        return tasks.map {if(it.total<=0)0 else (100*it.done/it.total.coerceAtLeast(1)).toInt().coerceIn(0,99)}.average().toInt()
    }
    fun pauseAll(){rows(false).filter {active(it)}.forEach{pause(it)}}
    fun active(j:JSONObject)=live.containsKey(j.getString("id"))
    fun status(j:JSONObject):String{
        val t=live[j.getString("id")]?:return j.optString("state","Paused")
        return if(t.paused)"Pausing…" else if(j.has("height")&&t.total==0L)"Preparing…" else if(t.total>0)"Downloading · "+(100*t.done/t.total)+"%" else "Downloading · "+(t.done/1048576)+" MB"
    }
    fun pause(j:JSONObject){
        val id=j.getString("id")
        live[id]?.paused=true
        if(j.has("height"))kotlin.concurrent.thread {Extractor.cancel(id)}
    }
    fun start(row:JSONObject){
        val j=JSONObject(row.toString())
        val id=j.getString("id")
        val task=Task()
        if(live.putIfAbsent(id,task)!=null)return
        val intent=android.content.Intent(ctx,TransferService::class.java)
        try{
            if(android.os.Build.VERSION.SDK_INT>=26)ctx.startForegroundService(intent) else ctx.startService(intent)
        }catch(e:IllegalStateException){
            live.remove(id);save(j.put("state","Paused"));return
        }
        pool.execute {
            try{
                val url=j.getString("url")
                val out=file(j)
                check(!task.paused)
                if(j.has("height")){
                    Extractor.download(ctx,url,j.getInt("height"),id,out){percent->
                        if(percent>=0){task.total=100;task.done=maxOf(task.done,percent.toLong().coerceAtMost(99))}
                        if(task.paused)Extractor.cancel(id)
                    }
                }else java.io.RandomAccessFile(out,"rw").use {dest->
                    val buf=ByteArray(65536)
                    fun transfer(c:HttpsURLConnection,ts:Boolean){
                        var bytes=0L
                        c.inputStream.use {input->
                            while(true){
                                check(!task.paused)
                                val n=input.read(buf)
                                if(n<0)break
                                if(ts&&bytes==0L)require(buf[0].toInt()==71)
                                dest.write(buf,0,n);bytes+=n
                                if(!ts)task.done+=n
                            }
                        }
                        val size=c.getHeaderField("Content-Length")?.toLongOrNull()
                        require(bytes>0&&(size==null||bytes==size)&&(!ts||bytes%188==0L))
                    }
                    if(j.getString("ext")==".ts"){
                        val lines=playlist(url)
                        require("#EXT-X-ENDLIST" in lines)
                        val parts=lines.filterNot {it.startsWith("#")}
                        require(parts.isNotEmpty()&&parts.size==lines.count {it.startsWith("#EXTINF:")})
                        task.total=parts.size.toLong()
                        task.done=j.optLong("part",0)
                        val mark=j.optLong("mark",0)
                        require(dest.length()>=mark)
                        dest.setLength(mark);dest.seek(mark)
                        for(i in task.done.toInt() until parts.size){
                            check(!task.paused)
                            val c=connect(URI(url).resolve(parts[i]).toString())
                            try{require(c.responseCode==200);transfer(c,true)}finally{c.disconnect()}
                            task.done++
                            save(j.put("part",i+1).put("mark",dest.filePointer))
                        }
                    }else{
                        val tag=j.optString("validator","")
                        val offset=if(tag.isEmpty())0L else dest.length()
                        val c=connect(url,offset,tag)
                        try{
                            val partial=c.responseCode==206
                            require(partial||c.responseCode==200)
                            require(c.contentType.orEmpty().matches(Regex("(?i)(video/(mp4|webm|x-m4v)|application/octet-stream)(;.*)?")))
                            val range=c.getHeaderField("Content-Range").orEmpty()
                            if(partial)require(range.startsWith("bytes $offset-"))
                            task.done=if(partial)offset else 0L
                            task.total=if(partial)range.substringAfterLast('/').toLong() else c.getHeaderField("Content-Length")?.toLongOrNull()?:0L
                            dest.setLength(task.done);dest.seek(task.done)
                            save(j.put("validator",c.getHeaderField("ETag")?.takeIf {it.startsWith("\"")}?:c.getHeaderField("Last-Modified").orEmpty()))
                            transfer(c,false)
                            require(task.total==0L||task.total==task.done)
                        }finally{c.disconnect()}
                    }
                }
                j.remove("url");j.remove("validator");j.put("state","Ready")
            }catch(e:Exception){j.put("state",if(task.paused)"Paused" else "Failed")}
            finally{save(j);live.remove(id)}
        }
    }
    companion object {
        @Volatile private var instance:Vault?=null
        @Synchronized fun get(ctx:Context)=instance?:Vault(ctx.applicationContext).also{instance=it}
    }
}
