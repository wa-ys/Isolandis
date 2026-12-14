package io.github.wa_ys.isolandis

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.widget.ImageView
import java.io.File
import java.net.URI
import java.util.UUID
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection

object SiteIcons {
    private val pool=Executors.newFixedThreadPool(2)
    private val cache=android.util.LruCache<String,Bitmap>(48)
    private val failed=java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private fun youtube(key:String)=key=="https://www.youtube.com"||key=="https://youtube.com"
    private fun file(ctx:Context,key:String)=File(ctx.cacheDir,"site-v2-"+UUID.nameUUIDFromBytes(key.toByteArray())+".png")
    fun remember(ctx:Context,key:String,image:Bitmap){
        if(image.isRecycled||image.width<1)return
        if(youtube(key)&&image.width<96&&cache.get(key)!=null)return
        val scaled=Bitmap.createScaledBitmap(image,96,96,true)
        cache.put(key,scaled)
        val app=ctx.applicationContext
        pool.execute {runCatching {file(app,key).outputStream().use {scaled.compress(Bitmap.CompressFormat.PNG,100,it)}}}
    }
    fun load(view:ImageView,key:String){
        val app=view.context.applicationContext
        pool.execute {
            val image=cache.get(key)?:runCatching {
                val disk=file(app,key)
                BitmapFactory.decodeFile(disk.path)?:run {
                    if(!failed.add(key))return@execute
                    fun open(path:String)=(URI(key+path).toURL().openConnection() as HttpsURLConnection).apply {
                        instanceFollowRedirects=false
                        connectTimeout=4500
                        readTimeout=4500
                    }
                    val conn=if(youtube(key)) {
                        val high=open("/s/desktop/a7eea984/img/favicon_144x144.png")
                        if(runCatching {high.responseCode==200}.getOrDefault(false))high else {
                            high.disconnect();open("/favicon.ico")
                        }
                    }else open("/favicon.ico")
                    try{
                        require(conn.responseCode==200)
                        val data=java.io.ByteArrayOutputStream()
                        conn.inputStream.use {input->
                            val bytes=ByteArray(8192)
                            while(true){
                                val n=input.read(bytes)
                                if(n<0)break
                                require(data.size()+n<=524288)
                                data.write(bytes,0,n)
                            }
                        }
                        val bytes=data.toByteArray()
                        val opts=BitmapFactory.Options().apply {inJustDecodeBounds=true}
                        BitmapFactory.decodeByteArray(bytes,0,bytes.size,opts)
                        require(opts.outWidth in 1..1024&&opts.outHeight in 1..1024)
                        val icon=BitmapFactory.decodeByteArray(bytes,0,bytes.size)?:error("No icon")
                        remember(app,key,icon)
                        cache.get(key)
                    }finally{conn.disconnect()}
                }
            }.getOrNull()?:return@execute
            cache.put(key,image)
            view.post {view.setImageBitmap(image)}
        }
    }
}
