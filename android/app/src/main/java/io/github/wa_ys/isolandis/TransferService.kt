package io.github.wa_ys.isolandis

import android.app.*
import android.content.Intent
import android.os.*

class TransferService:Service(){
    private val ui=Handler(Looper.getMainLooper())
    private val vault by lazy { Vault.get(this) }
    private val channel="downloads"
    override fun onBind(i:Intent?)=null
    override fun onCreate(){
        super.onCreate()
        if(Build.VERSION.SDK_INT>=26)getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(channel,"Downloads",NotificationManager.IMPORTANCE_LOW))
    }
    private fun notice():Notification{
        val pct=vault.percent()
        val open=Intent(this,MainActivity::class.java).setAction("downloads").addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val builder=if(Build.VERSION.SDK_INT>=26)Notification.Builder(this,channel) else Notification.Builder(this)
        return builder.setSmallIcon(R.drawable.quick_download).setContentTitle("Isolandis downloads")
            .setContentText(if(pct<0)"Preparing…" else "$pct% · Tap to view")
            .setContentIntent(PendingIntent.getActivity(this,0,open,PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .setOnlyAlertOnce(true).setOngoing(true).setProgress(100,pct.coerceAtLeast(0),pct<0).build()
    }
    private val update=object:Runnable{
        override fun run(){
            if(!vault.busy()){stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();return}
            getSystemService(NotificationManager::class.java).notify(72,notice())
            ui.postDelayed(this,1000)
        }
    }
    override fun onStartCommand(i:Intent?,flags:Int,startId:Int):Int{
        startForeground(72,notice())
        ui.removeCallbacks(update)
        ui.postDelayed(update,500)
        return START_NOT_STICKY
    }
    override fun onTimeout(startId:Int,fgsType:Int){
        vault.pauseAll()
        stopSelf()
    }
    override fun onDestroy(){ui.removeCallbacks(update);super.onDestroy()}
}
