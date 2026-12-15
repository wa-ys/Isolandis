package io.github.wa_ys.isolandis

import android.content.Context
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import org.json.JSONArray
import java.io.File
import java.net.URI

object Extractor {
    private var ready=false
    @Synchronized private fun init(ctx:Context){
        if(ready)return
        val dir=File(ctx.noBackupFilesDir,"youtubedl-android/yt-dlp")
        dir.mkdirs()
        val tmp=File(dir,"engine.tmp")
        ctx.assets.open("yt-dlp").use {input->tmp.outputStream().use {input.copyTo(it)}}
        check(tmp.renameTo(File(dir,"yt-dlp")))
        YoutubeDL.init(ctx)
        FFmpeg.init(ctx)
        ready=true
    }
    private fun request(ctx:Context,url:String,cached:Boolean=false):YoutubeDLRequest{
        val u=URI(url)
        require(u.scheme=="https"&&u.userInfo==null&&u.host?.contains('.')==true)
        init(ctx)
        return YoutubeDLRequest(if(cached)emptyList() else listOf(url)).addOption("--ignore-config").addOption("--no-plugin-dirs")
            .addOption("--no-playlist").addOption("--playlist-end",1).addOption("--socket-timeout",12)
            .addOption("--retries",2).addOption("--extractor-retries",1).addOption("--no-warnings")
    }
    fun problem(e:Throwable):String{
        val msg=e.message.orEmpty().lowercase()
        return when{
            "sign in" in msg||"login" in msg->"The site requires sign-in for this video."
            "private video" in msg->"This video is private."
            "drm" in msg->"This title requires a playback license."
            "unavailable" in msg->"The site reports this video is unavailable."
            "timed out" in msg->"The site took too long to respond. Try again."
            "403" in msg->"The site declined this request. Refresh the video and try again."
            "unsupported url" in msg->"Open the individual video page and try again."
            else->"No video link found on this page. Start the video and try again."
        }
    }
    private data class Lookup(val url:String,val expires:Long,val json:String)
    @Volatile private var last:Lookup?=null
    private fun cached(url:String)=last?.takeIf {it.url==url&&it.expires>android.os.SystemClock.elapsedRealtime()}?.json
    fun inspect(ctx:Context,url:String,id:String):List<Source>{
        val raw=cached(url)?:YoutubeDL.execute(request(ctx,url).addOption("--dump-single-json"),id).out.trim()
        val metadata=org.json.JSONObject(raw)
        val data=metadata.getJSONArray("formats")
        val name=metadata.optString("title").take(140)
        if(cached(url)==null&&raw.length<4000000){
            val entry=Lookup(url,android.os.SystemClock.elapsedRealtime()+180000,raw)
            last=entry
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                if(last?.expires==entry.expires)last=null
            },180000)
        }
        val heights=sortedSetOf<Int>(reverseOrder())
        for(i in 0 until data.length()){
            val f=data.getJSONObject(i)
            if(f.optString("vcodec")=="none"||f.optBoolean("has_drm"))continue
            val h=f.optInt("height")
            if(h in 1..16384)heights.add(h)
        }
        return heights.map {Source(url,"${it}p",false,it,name)}.ifEmpty {listOf(Source(url,"Best available",false,0,name))}
    }
    fun cancel(id:String){runCatching {YoutubeDL.destroyProcessById(id)}}
    fun download(ctx:Context,url:String,height:Int,id:String,out:File,progress:(Float)->Unit){
        val h=if(height>0)"[height=$height]" else ""
        val format="bv$h[vcodec^=avc1]+ba[ext=m4a][audio_channels<=?2]/bv$h[ext=mp4]+ba[ext=m4a]/b$h[ext=mp4]/bv$h+ba/b$h"
        val info=cached(url)
        val temp=File(ctx.cacheDir,"$id.info.json")
        val req=request(ctx,url,info!=null).addOption("-f",format).addOption("--continue")
            .addOption("--progress-template","download:ISO %(info.vcodec)s %(info.acodec)s %(progress._percent_str)s")
            .addOption("--merge-output-format","mp4").addOption("--newline")
            .addOption("--no-simulate").addOption("--no-mtime").addOption("-o",out.absolutePath)
        try{
            if(info!=null){
                temp.writeText(info)
                req.addOption("--load-info-json",temp.absolutePath)
            }
            val pattern=Regex("ISO (\\S+) (\\S+)\\s+([0-9.]+)%")
            YoutubeDL.execute(req,id,false){_,_,line->
                val parts=pattern.find(line)?.groupValues
                if(parts!=null){
                    val p=parts[3].toFloatOrNull()?:0f
                    progress(when{
                        parts[1]=="none"->80f+p*.19f
                        parts[2]=="none"->p*.8f
                        else->p*.99f
                    })
                }
            }
        }catch(e:Exception){if(last?.url==url)last=null;throw e}
        finally{temp.delete()}
        check(out.length()>0)
    }
}
