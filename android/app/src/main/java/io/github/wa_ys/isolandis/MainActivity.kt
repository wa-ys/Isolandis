package io.github.wa_ys.isolandis

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.KeyEvent
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.*
import android.widget.*
import java.net.URI

data class SiteProfile(
    var name: String,
    var urls: MutableList<String>,
    val key:String?=null
)

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("hub_profiles", MODE_PRIVATE) }
    private lateinit var root: FrameLayout
    private lateinit var webView: WebView
    private lateinit var homeButton: TextView
    private var activeProfile: SiteProfile? = null
    private var urlIndex = 0
    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null

    private val bannerFilter by lazy { assets.open("banner.js").bufferedReader().use { it.readText() } }
    private val playerFilter by lazy { assets.open("shield.js").bufferedReader().use { it.readText() } }
    private val videoAdPath = Regex("""(?:^|/)(?:vast|vmap|preroll|midroll|postroll|adtag|video-ads?|ima3|googima)(?:[._-](?:min|v?[0-9]+))?(?:[.](?:xml|json|js|php|mp4|m3u8))?(?:/|$)""",RegexOption.IGNORE_CASE)
    private val blockedHosts = setOf(
        "zamiaboort.com","snarescarate.com","foxcalqued.cyou","dtscout.com","dtscdn.com","mrktmtrcs.net",
        "gidotariesleprous.cfd", "kn4ypy1wovr75kl.cfd", "vinnyvower.cfd",
        "rtmark.net",
        "imasdk.googleapis.com", "adserver.jwplayer.com", "ads.pubmatic.com", "adsrvr.org",
        "adroll.com", "adsterra.com", "popunder.com", "popads.net", "adform.net",
        "marrergraves.com", "renamereptiliantrance.com", "popunder.net", "adsterra.net",
        "highperformanceformat.com", "effectivegatecpm.com", "adnxs.com", "doubleclick.net", "googlesyndication.com", "googleadservices.com",
        "adservice.google.com", "adnxs.com", "taboola.com", "outbrain.com",
        "popads.net", "popcash.net", "propellerads.com", "exoclick.com",
        "trafficjunky.net", "adsterra.com", "criteo.com", "scorecardresearch.com"
    )
    private val blockedMarkers = listOf(
        "youtube.com/pagead/", "youtube.com/api/stats/ads", "imasdk.googleapis.com", "youtube.com/get_midroll_info", "doubleclick", "googlesyndication", "googleadservices", "/ads/",
        "popunder", "popads", "popcash", "adsterra", "exoclick", "taboola"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if(!prefs.contains("library")){
            val yt="https://www.youtube.com"
            prefs.edit().putStringSet("library",setOf(yt)).putString("title:"+yt,"YouTube").apply()
        }
        window.statusBarColor = Color.rgb(15, 15, 15)
        window.navigationBarColor = Color.BLACK
        root = FrameLayout(this).apply {
            setBackgroundColor(Color.rgb(16,16,16))
            setOnApplyWindowInsetsListener { v, insets ->
                v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
                insets
            }
        }
        setContentView(root)
        runCatching {
            if(androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.MULTI_PROFILE)){
                val store=androidx.webkit.ProfileStore.getInstance()
                store.allProfileNames.filter { it.startsWith("visit-") }.forEach { store.deleteProfile(it) }
            }
        }
        showHome()
        if(intent.action=="downloads")queueWindow()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private var resumed = false
    private var webPlaying = false
    private fun syncDisplay() {
        val p = player
        val watching = if(p!=null) p.playWhenReady &&
            (p.playbackState==androidx.media3.common.Player.STATE_READY ||
             p.playbackState==androidx.media3.common.Player.STATE_BUFFERING)
        else activeProfile!=null && (customView!=null || webPlaying)
        if(resumed && watching) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
    private val expiry=Runnable { webPlaying=false;syncDisplay() }
    private val query="""Array.from(document.querySelectorAll('video')).some(v =>
        !v.paused && !v.ended && !v.error && v.readyState>=1)"""
    private var legacy=false
    private fun pulse(v:WebView){
        if(!resumed || activeProfile==null || v!==webView || player!=null) return
        record()
        root.removeCallbacks(expiry)
        root.postDelayed(expiry,5500)
        if(!webPlaying){webPlaying=true;syncDisplay()}
    }
    private val poll=object:Runnable {
        override fun run(){
            if(!legacy || !resumed || activeProfile==null || player!=null) return
            val v=webView
            v.evaluateJavascript(query){if(it=="true") pulse(v)}
            root.postDelayed(this,1500)
        }
    }
    private fun resetDisplay(){
        root.removeCallbacks(poll)
        root.removeCallbacks(expiry)
        webPlaying=false
        syncDisplay()
    }
    private fun monitor(view:WebView){
        legacy=true
        if(androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.DOCUMENT_START_SCRIPT)
            && androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.WEB_MESSAGE_LISTENER)){
            // Embedded players can renew a short playback signal, with no access to app data.
            val origins=setOf("*")
            androidx.webkit.WebViewCompat.addWebMessageListener(view,"islePlayback",origins){ v,msg,_,_,_ ->
                if(msg.type==androidx.webkit.WebMessageCompat.TYPE_STRING && msg.data=="playing") pulse(v)
            }
            androidx.webkit.WebViewCompat.addDocumentStartJavaScript(view, """
                (() => {
                  const check = () => {
                    if ($query) window.islePlayback.postMessage('playing');
                  };
                  document.addEventListener('playing',check,true);
                  let last=0;
                  document.addEventListener('timeupdate',e=>{
                    if(e.target instanceof HTMLVideoElement && performance.now()-last>1800){
                      last=performance.now();check();
                    }
                  },true);
                  document.addEventListener('waiting',check,true);
                })();
            """.trimIndent(),origins)
            legacy=false
        } else root.post(poll)
    }

    private var visit:String?=null
    private fun closePage() {
        if (activeProfile == null) return
        pointer=null
        activeProfile = null
        resetDisplay()
        if (customView != null) exitFullscreen()
        (webView.parent as? ViewGroup)?.removeView(webView)
        val id=visit
        visit=null
        if(id==null){
            webView.clearCache(true)
            WebStorage.getInstance().deleteAllData()
        }
        webView.destroy()
        if(id!=null) runCatching { androidx.webkit.ProfileStore.getInstance().deleteProfile(id) }
    }

    override fun onPause() {
        resumed=false
        resetDisplay()
        if (activeProfile != null) webView.onPause()
        player?.pause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        resumed=true
        syncDisplay()
        if(legacy) root.post(poll)
        if (activeProfile != null && player==null) webView.onResume()
    }

    private fun shade(hex: String) = Color.parseColor("#" + hex)
    private fun panel(a:String,b:String,r:Int) = android.graphics.drawable.GradientDrawable(
        android.graphics.drawable.GradientDrawable.Orientation.TL_BR,intArrayOf(shade(a),shade(b))).apply {
        cornerRadius=dp(r).toFloat()
        if(r>0) setStroke(dp(1),0x20ffffff)
    }
    private fun label(value:String,size:Int,ink:String="FFFFFF") = TextView(this).apply {
        text=value
        textSize=size.toFloat()
        setTextColor(shade(ink))
        typeface=android.graphics.Typeface.create("sans-serif-medium",0)
        gravity=Gravity.CENTER
    }
    private val television by lazy {
        (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_TYPE_MASK) ==
            android.content.res.Configuration.UI_MODE_TYPE_TELEVISION ||
            packageManager.hasSystemFeature("android.software.leanback")
    }
    private fun View.remoteFocus(){
        isFocusable=true
        val normal=background
        setOnFocusChangeListener { view, focused ->
            view.background=if(focused) panel("644DBB","362B73",17).apply {
                setStroke(dp(3),shade("75F1FF"))
            } else normal
        }
    }
    private var pointer:View?=null
    private fun installPointer(){
        if(!television) return
        val dot=View(this).apply {
            background=panel("B200D3FF","886B55FF",12).apply {setStroke(dp(2),Color.WHITE)}
            elevation=dp(14).toFloat()
            visibility=View.INVISIBLE
        }
        pointer=dot
        root.addView(dot,FrameLayout.LayoutParams(dp(20),dp(20)))
        dot.post {
            if(dot===pointer){
                dot.x=(root.width-dot.width)/2f
                dot.y=(root.height-dot.height)/2f
                dot.visibility=View.VISIBLE
            }
        }
        if(!prefs.getBoolean("remoteIntro",false)){
            Toast.makeText(this,"Arrows move • OK selects • Hold OK for options",Toast.LENGTH_LONG).show()
            prefs.edit().putBoolean("remoteIntro",true).apply()
        }
    }
    private var held=false
    private fun selectAt(x:Float,y:Float){
        if(x>=homeButton.x && x<=homeButton.x+homeButton.width && y>=homeButton.y && y<=homeButton.y+homeButton.height){
            quick()
            return
        }
        val now=android.os.SystemClock.uptimeMillis()
        for(action in 0..1){
            val touch=android.view.MotionEvent.obtain(now,now+action,action,x,y,0)
            touch.source=android.view.InputDevice.SOURCE_TOUCHSCREEN
            webView.dispatchTouchEvent(touch)
            touch.recycle()
        }
    }
    override fun dispatchKeyEvent(e:KeyEvent):Boolean {
        val down=e.action==KeyEvent.ACTION_DOWN
        if(down&&e.keyCode==KeyEvent.KEYCODE_MENU&&(activeProfile!=null||nativeLink!=null)){quick();return true}
        val engine=player
        if(engine!=null){
            if(e.keyCode in listOf(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,KeyEvent.KEYCODE_MEDIA_PLAY,
                    KeyEvent.KEYCODE_MEDIA_PAUSE,KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,KeyEvent.KEYCODE_MEDIA_REWIND)){
                if(down) when(e.keyCode){
                    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> engine.seekForward()
                    KeyEvent.KEYCODE_MEDIA_REWIND -> engine.seekBack()
                    KeyEvent.KEYCODE_MEDIA_PAUSE -> engine.pause()
                    KeyEvent.KEYCODE_MEDIA_PLAY -> engine.play()
                    else -> if(engine.playWhenReady) engine.pause() else engine.play()
                }
                return true
            }
            return super.dispatchKeyEvent(e)
        }
        val dot=pointer
        if(dot==null || activeProfile==null || customView!=null || webView.onCheckIsTextEditor())
            return super.dispatchKeyEvent(e)
        val r=dot.width/2f
        if(r==0f) return super.dispatchKeyEvent(e)
        val x=dot.x+r
        val y=dot.y+r
        val step=dp(if(e.repeatCount>5) 30 else 10)
        var dx=0
        var dy=0
        when(e.keyCode){
            KeyEvent.KEYCODE_DPAD_LEFT -> dx=-step
            KeyEvent.KEYCODE_DPAD_RIGHT -> dx=step
            KeyEvent.KEYCODE_DPAD_UP -> dy=-step
            KeyEvent.KEYCODE_DPAD_DOWN -> dy=step
            KeyEvent.KEYCODE_MENU -> { if(down && e.repeatCount==0) homeButton.performClick();return true }
            KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.KEYCODE_ENTER -> {
                if(down){
                    if(e.repeatCount==0) held=false
                    if(!held && (e.isLongPress || e.eventTime-e.downTime>=500)){
                        held=true
                        homeButton.performClick()
                    }
                } else if(!held && !e.isCanceled) {
                    if(e.eventTime-e.downTime>=500) homeButton.performClick() else selectAt(x,y)
                }
                return true
            }
            else -> return super.dispatchKeyEvent(e)
        }
        if(down){
            if(y+dy<r || y+dy>webView.height-r) webView.scrollBy(0,dy*3)
            dot.x=(x+dx).coerceIn(r,webView.width-r)-r
            dot.y=(y+dy).coerceIn(r,webView.height-r)-r
        }
        return true
    }

    private fun originOf(key:String)=key.substringBefore("#")
    private fun addresses(key:String):List<String>{
        val raw=prefs.getString("urls:"+key,null)?:return listOf(originOf(key))
        return runCatching {
            val a=org.json.JSONArray(raw)
            (0 until a.length()).map {a.getString(it)}.filter {validUrl(it)}.distinct().ifEmpty {listOf(originOf(key))}
        }.getOrDefault(listOf(originOf(key)))
    }
    private fun openSaved(key:String){
        openProfile(SiteProfile(nickname(key),addresses(key).toMutableList(),key),0)
    }
    private var managing=false
    private fun nickname(url:String)=prefs.getString("title:"+url,null) ?: URI(url).rawAuthority
    private fun editSite(previous:String?=null){
        val dialog=android.app.Dialog(this).apply {
            requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
            setCanceledOnTouchOutside(true)
        }
        val form=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setPadding(dp(20),dp(18),dp(20),dp(22))
        }
        fun row(view:View,top:Int,height:Int=-2){
            form.addView(view,LinearLayout.LayoutParams(-1,height).apply {topMargin=dp(top)})
        }
        fun caption(value:String)=label(value,13,"BFD1DB").apply {gravity=Gravity.START}
        val heading=LinearLayout(this).apply {gravity=Gravity.CENTER_VERTICAL}
        heading.addView(label(if(previous==null)"Add profile" else "Edit profile",24).apply {
            gravity=Gravity.START
        },LinearLayout.LayoutParams(0,-2,1f))
        heading.addView(label("×",23,"D5E3EB").apply {
            contentDescription="Cancel"
            background=panel("243746","1A2B39",24)
            remoteFocus()
            setOnClickListener {dialog.dismiss()}
        },dp(44),dp(44))
        row(heading,0)
        fun input(title:String,placeholder:String,value:String,uri:Boolean)=EditText(this).apply {
            val fieldId=View.generateViewId(); id=fieldId; row(caption(title).apply {labelFor=fieldId},18)
            setSingleLine()
            hint=placeholder
            setText(value)
            textSize=16f
            setTextColor(Color.WHITE)
            setHintTextColor(shade("829CAA"))
            if(uri) inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
            imeOptions=if(uri)android.view.inputmethod.EditorInfo.IME_ACTION_DONE else android.view.inputmethod.EditorInfo.IME_ACTION_NEXT
            fun outline(active:Boolean)=panel("0A1721","091620",14).apply {
                setStroke(dp(if(active)2 else 1),shade(if(active)"73E7D0" else "304758"))
            }
            background=outline(false)
            setOnFocusChangeListener {v,focused->v.background=outline(focused)}
            setPadding(dp(15),0,dp(15),0)
            row(this,7,dp(53))
        }
        val site=input("Website URL","https://example.com",previous?.let {addresses(it).first()}.orEmpty(),true)
        val name=previous?.let {input("Profile name","Optional",nickname(it),false)}
        row(caption("The main site address and its icon are saved.").apply {setTextColor(shade("92AAB9"))},8)
        val actions=LinearLayout(this)
        if(previous!=null){
            val remove=label("Remove",15,"FFABB1").apply {
                background=panel("34242F","2A202A",15)
                remoteFocus()
                setOnClickListener {
                    if(text!="Confirm"){
                        text="Confirm"
                        postDelayed({text="Remove"},4000)
                        return@setOnClickListener
                    }
                    val saved=prefs.getStringSet("library",emptySet()).orEmpty()
                    prefs.edit().putStringSet("library",saved-previous).remove("title:"+previous).remove("avatar:"+previous).remove("urls:"+previous).apply()
                    dialog.dismiss()
                    showHome()
                }
            }
            actions.addView(remove,LinearLayout.LayoutParams(0,-1,1f).apply {marginEnd=dp(12)})
        }
        val save=label(if(previous==null)"Add profile" else "Save changes",16,"062D29").apply {
            background=panel("87F7DD","51D9C1",15)
            isFocusable=true
            setOnFocusChangeListener {v,focused-> v.background=panel("87F7DD","51D9C1",15).apply {
                if(focused)setStroke(dp(3),Color.WHITE)
            }}
        }
        actions.addView(save,LinearLayout.LayoutParams(0,-1,1.7f))
        row(actions,24,dp(52))
        dialog.setContentView(ScrollView(this).apply {
            background=panel("152B39","0E1C29",26)
            clipToOutline=true
            addView(form)
        })
        dialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            setDimAmount(0.74f)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            setLayout(dp((resources.configuration.screenWidthDp-32).coerceAtMost(460)),-2)
        }
        dialog.show()
        site.setOnEditorActionListener {_,action,_->
            action==android.view.inputmethod.EditorInfo.IME_ACTION_DONE && save.performClick()
        }
        save.setOnClickListener {
            val raw=site.text.toString().trim()
            val url=if(raw.contains("://"))raw else "https://"+raw
            if(!validUrl(url)){site.error="Enter a valid HTTPS website";return@setOnClickListener}
            val origin="https://"+URI(url).rawAuthority.lowercase()
            val saved=prefs.getStringSet("library",emptySet()).orEmpty().toMutableSet()

            val edit=prefs.edit()
            if(previous!=null){
                saved.remove(previous)
                edit.remove("title:"+previous).remove("avatar:"+previous)
            }
            val key=if(origin in saved)origin+"#"+java.util.UUID.randomUUID() else origin
            val base=name?.text?.toString()?.trim()?.take(36).orEmpty().ifBlank {URI(origin).rawAuthority.removePrefix("www.")}
            var title=base
            var n=2
            val titles=saved.map {nickname(it)}.toSet()
            while(title in titles){title=base+" "+n;n++}
            val links=(listOf(ProfileImport.normalize(url)?:origin)+previous?.let {addresses(it).drop(1)}.orEmpty()).distinct()
            if(previous!=null)edit.remove("urls:"+previous)
            edit.putStringSet("library",saved+key).putString("title:"+key,title).putString("urls:"+key,org.json.JSONArray(links).toString()).apply()
            dialog.dismiss()
            showHome()
        }
    }

    private val vault by lazy {Vault.get(this)}
    private val sources=linkedMapOf<String,Source>()
    private var nativeLink:String?=null
    private var lastHistory=""
    private var sortKey="date"
    private fun pageUrl()=nativeLink?:if(activeProfile!=null)webView.url.orEmpty() else ""
    private fun pageName():String {
        val url=pageUrl()
        val title=if(nativeLink==null&&activeProfile!=null)webView.title else null
        return title?.takeUnless {it.isBlank()||it.startsWith("https://")}?:android.net.Uri.parse(url).lastPathSegment?.takeIf {it.isNotBlank()}?:siteName()
    }
    private fun siteName():String{
        activeProfile?.name?.takeIf {it.isNotBlank()&&!it.contains("://")}?.let {return it}
        val link=activeProfile?.urls?.firstOrNull()?:pageUrl()
        return runCatching {nickname("https://"+URI(link).rawAuthority)}.getOrNull()?:"Video"
    }
    private fun record(){
        val url=pageUrl()
        if(vault.tracking&&url!=lastHistory&&validUrl(url)){
            lastHistory=url
            runCatching {vault.remember(url,pageName(),siteName())}
        }
    }
    private var progressDot:TextView?=null
    private val pulseRing=object:Runnable{
        override fun run(){
            val dot=progressDot?:return
            if(!dot.isAttachedToWindow)return
            if(!vault.busy()){
                dot.foreground=null
                dot.contentDescription="Quick controls"
                return
            }
            val pct=vault.percent()
            dot.contentDescription=if(pct<0)"Preparing download" else "Quick controls, $pct% downloaded"
            dot.foreground=object:android.graphics.drawable.Drawable(){
                val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply{
                    style=android.graphics.Paint.Style.STROKE
                    strokeWidth=dp(3).toFloat()
                    strokeCap=android.graphics.Paint.Cap.ROUND
                    color=shade("FF2438")
                }
                override fun draw(canvas:android.graphics.Canvas){
                    val pad=paint.strokeWidth/2
                    canvas.drawArc(pad,pad,bounds.width()-pad,bounds.height()-pad,-90f,if(pct<0)8f else maxOf(4f,pct*3.6f),false,paint)
                }
                override fun getOpacity()=android.graphics.PixelFormat.TRANSLUCENT
                override fun setAlpha(a:Int){paint.alpha=a}
                override fun setColorFilter(c:android.graphics.ColorFilter?){paint.colorFilter=c}
            }
            root.postDelayed(this,400)
        }
    }
    private fun trackTransfers(){
        root.removeCallbacks(pulseRing)
        root.post(pulseRing)
    }
    private fun queueWindow(){
        val s=Sheet("Transfers")
        val items=vault.rows(false).filter {vault.active(it)||it.optString("state")!="Ready"}.sortedByDescending {it.getLong("date")}
        if(items.isEmpty())s.note("No transfers in progress.")
        for(item in items){
            s.note(item.getString("title"))
            val button=action(""){
                s.dialog.dismiss()
                if(vault.active(item))vault.pause(item) else if(vault.file(item).exists()&&vault.rows(false).any{it.getString("id")==item.getString("id")&&it.optString("state")=="Ready"}){downloads();return@action}
                else vault.start(item)
                trackTransfers()
                root.postDelayed({if(!isDestroyed)queueWindow()},450)
            }
            s.add(button,dp(50))
            val refresh=object:Runnable{
                override fun run(){
                    if(!s.dialog.isShowing)return
                    if(vault.active(item)){
                        button.text=vault.status(item)+"   ·   Pause"
                        button.postDelayed(this,500)
                    }else{
                        val current=vault.rows(false).find{it.getString("id")==item.getString("id")}?:return
                        button.text=if(current.optString("state")=="Ready")"100%   ·   View downloads" else vault.status(current)+"   ·   Resume"
                    }
                }
            }
            button.post(refresh)
        }
        s.option("View downloads by profile"){downloads()}
        s.option("Continue in background"){}
    }
    private fun askNotifications(){
        if(android.os.Build.VERSION.SDK_INT>=33&&!prefs.getBoolean("askedNotifications",false)&&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
            prefs.edit().putBoolean("askedNotifications",true).apply()
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),72)
        }
    }
    override fun onNewIntent(intent:android.content.Intent){
        super.onNewIntent(intent)
        if(intent.action=="downloads")queueWindow()
    }
    private fun dot(parent:FrameLayout):TextView{
        val b=label("",14).apply {
            tag="floating"
            contentDescription="Quick controls"
            background=glassDot()
            elevation=dp(5).toFloat()
            remoteFocus()
            setOnClickListener {quick()}
        }
        parent.addView(b,FrameLayout.LayoutParams(dp(46),dp(46)))
        fun place(x:Float,y:Float){
            b.x=x.coerceIn(parent.paddingLeft.toFloat(),(parent.width-parent.paddingRight-b.width).coerceAtLeast(parent.paddingLeft).toFloat())
            b.y=y.coerceIn(parent.paddingTop.toFloat(),(parent.height-parent.paddingBottom-b.height).coerceAtLeast(parent.paddingTop).toFloat())
        }
        parent.addOnLayoutChangeListener {_,_,_,_,_,_,_,_,_->
            place(prefs.getFloat("dotX",.96f)*(parent.width-b.width),prefs.getFloat("dotY",.95f)*(parent.height-b.height))
        }
        var px=0f;var py=0f;var drag=false
        b.setOnTouchListener {_,e->
            when(e.actionMasked){
                0->{px=e.rawX-b.x;py=e.rawY-b.y;drag=false}
                2->{
                    if(kotlin.math.abs(e.rawX-px-b.x)+kotlin.math.abs(e.rawY-py-b.y)>dp(5))drag=true
                    if(drag)place(e.rawX-px,e.rawY-py)
                }
                1->if(!drag)b.performClick() else prefs.edit().putFloat("dotX",b.x/(parent.width-b.width).coerceAtLeast(1))
                    .putFloat("dotY",b.y/(parent.height-b.height).coerceAtLeast(1)).apply()
            }
            true
        }
        progressDot=b
        b.post {trackTransfers()}
        return b
    }
    private inner class Sheet(title:String){
        val dialog=android.app.Dialog(this@MainActivity)
        val body=LinearLayout(this@MainActivity).apply {
            orientation=LinearLayout.VERTICAL
            setPadding(dp(16),dp(18),dp(16),dp(18))
        }
        init {
            dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
            val header=LinearLayout(this@MainActivity).apply {gravity=Gravity.CENTER_VERTICAL}
            header.addView(label(title,22).apply {gravity=Gravity.START},LinearLayout.LayoutParams(0,-2,1f))
            header.addView(action("×"){dialog.dismiss()}.apply {contentDescription="Close";textSize=23f},dp(46),dp(46))
            body.addView(header)
            dialog.setContentView(ScrollView(this@MainActivity).apply {
                background=panel("152C39","0D1B28",24)
                clipToOutline=true
                addView(body)
            })
            dialog.window?.apply {
                setBackgroundDrawableResource(android.R.color.transparent)
                setDimAmount(.72f)
                setLayout(dp((resources.configuration.screenWidthDp-24).coerceAtMost(500)),-2)
            }
            dialog.show()
        }
        fun add(v:View,h:Int=-2){body.addView(v,LinearLayout.LayoutParams(-1,h).apply {topMargin=dp(10)})}
        fun note(s:String)=label(s,13,"ADCAD4").apply {gravity=Gravity.START;add(this)}
        fun option(s:String,fn:()->Unit){add(action(s){dialog.dismiss();fn()},dp(56))}
    }
    private fun action(s:String,fn:()->Unit)=label(s,14,"89F4DA").apply {
        background=panel("203F4C","162D3B",15)
        remoteFocus()
        setOnClickListener {fn()}
    }
    private fun glassDot():android.graphics.drawable.Drawable {
        val rings=arrayOf(
            panel("BBEFFFFF","582B4055",24).apply {setStroke(dp(1),shade("9CFFFFFF"))},
            panel("58121B2F","95C3D7E9",24).apply {setStroke(dp(1),shade("86FFFFFF"))},
            panel("FAFFFFFF","B3E1F5FF",24).apply {setStroke(dp(1),Color.WHITE)}
        )
        return android.graphics.drawable.LayerDrawable(rings).apply {
            setLayerInset(1,dp(5),dp(5),dp(5),dp(5))
            setLayerInset(2,dp(10),dp(10),dp(10),dp(10))
        }
    }
    private fun quick(){
        val d=android.app.Dialog(this)
        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        val side=dp(minOf(resources.configuration.screenWidthDp-38,resources.configuration.screenHeightDp-54,370).coerceAtLeast(218))
        val pane=FrameLayout(this).apply {
            background=android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                intArrayOf(shade("DD53606B"),shade("E0262A32"),shade("DA1C222D"),shade("DE3A4853"))
            ).apply {
                cornerRadius=side*.115f
                setStroke(dp(1),shade("79E7F8FF"))
            }
            clipToOutline=true
        }
        fun control(title:String,icon:Int,x:Float,y:Float,fn:()->Unit){
            val cell=LinearLayout(this).apply{
                orientation=LinearLayout.VERTICAL
                gravity=Gravity.CENTER
                isFocusable=true
                contentDescription=title.replace("\n"," ")
                val picture=ImageView(this@MainActivity).apply {
                    if(icon==0)background=glassDot() else setImageResource(icon)
                }
                val sz=minOf(dp(41),(side*.121f).toInt())
                addView(picture,sz,sz)
                addView(label(title,if(side<dp(290))11 else 13).apply {
                    setPadding(0,dp(5),0,0)
                    setShadowLayer(4f,0f,1f,Color.BLACK)
                })
                setOnFocusChangeListener {v,on->v.background=if(on)panel("557DEBDD","215095AA",18) else null}
                setOnClickListener {d.dismiss();fn()}
            }
            pane.addView(cell,FrameLayout.LayoutParams((side*.32f).toInt(),(side*.32f).toInt()).apply {
                leftMargin=((x-.16f)*side).toInt()
                topMargin=((y-.16f)*side).toInt()
            })
        }
        control("Switch\nProfile",R.drawable.quick_switcher,.5f,.18f){switchSite()}
        control("Reload",R.drawable.quick_reload,.19f,.376f){if(player!=null){player?.seekTo(0);player?.prepare();player?.play()}else webView.reload()}
        control("Video\nLibrary",R.drawable.quick_library,.81f,.39f){library()}
        control("History",R.drawable.quick_history,.5f,.51f){library(true)}
        control("Downloads",R.drawable.quick_download,.19f,.703f){chooseVideo()}
        control("Back",R.drawable.quick_back,.81f,.703f){onBackPressed()}
        control("Home",0,.5f,.835f){stopPlayer();showHome()}
        val profile=activeProfile
        val key=profile?.key
        if(profile!=null&&key!=null&&profile.urls.size>1){
            val alt=label("Alternative Sites",12).apply {
                paintFlags=paintFlags or android.graphics.Paint.UNDERLINE_TEXT_FLAG
                remoteFocus()
                setOnClickListener {
                    d.dismiss()
                    val sheet=librarySheet("Alternative Sites")
                    sheet.note("Your selection becomes the default for "+profile.name)
                    profile.urls.forEachIndexed {index,link->
                        sheet.option((if(index==urlIndex)"✓  " else "")+link.removePrefix("https://")){
                            if(index!=urlIndex){
                                val next=listOf(link)+profile.urls.filter {it!=link}
                                prefs.edit().putString("urls:"+key,org.json.JSONArray(next).toString()).apply()
                                stopPlayer();showHome();openSaved(key)
                            }
                        }
                    }
                }
            }
            pane.addView(alt,FrameLayout.LayoutParams((side*.36f).toInt(),dp(42),Gravity.TOP or Gravity.END).apply {rightMargin=dp(8)})
        }
        d.setContentView(pane)
        val floating=if(player!=null)overlay?.findViewWithTag<View>("floating") else if(::homeButton.isInitialized)homeButton else null
        floating?.alpha=0f
        d.setOnDismissListener {floating?.alpha=1f}
        d.setCanceledOnTouchOutside(true)
        d.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            setDimAmount(.40f)
            setLayout(side,side)
        }
        d.show()
    }
    private fun launchPage(u:String){
        stopPlayer();showHome()
        openProfile(SiteProfile(nickname(u),mutableListOf(u)),0)
    }
    private fun switchSite(){
        val s=Sheet("Switch profile")
        prefs.getStringSet("library",emptySet()).orEmpty().sorted().forEach {url->s.option(nickname(url)){stopPlayer();showHome();openSaved(url)}}
        s.option("Manage on Home"){stopPlayer();showHome()}
    }
    private fun chooseVideo(){
        val s=Sheet("Download video")
        val info=s.note("Checking video quality…")
        val lookup=java.util.UUID.randomUUID().toString()
        val ended=java.util.concurrent.atomic.AtomicBoolean()
        val began=android.os.SystemClock.elapsedRealtime()
        val tick=object:Runnable{
            override fun run(){
                if(ended.get()||!s.dialog.isShowing)return
                val seconds=(android.os.SystemClock.elapsedRealtime()-began)/1000
                if(seconds>=75){
                    ended.set(true)
                    kotlin.concurrent.thread {Extractor.cancel(lookup)}
                    info.text="The site took too long to respond."
                    s.option("Try again"){chooseVideo()}
                    return
                }
                info.text=if(seconds<5)"Checking video quality…  ${seconds}s" else "Checking available resolutions · ${seconds}s\nThis can take up to a minute."
                info.postDelayed(this,1000)
            }
        }
        info.post(tick)
        s.dialog.setOnDismissListener {
            if(!ended.getAndSet(true))kotlin.concurrent.thread {Extractor.cancel(lookup)}
            info.removeCallbacks(tick)
        }
        val title=pageName()
        val page=pageUrl()
        val profile=siteName()
        val videoHeight=player?.videoSize?.height?:0
        fun load(fast:List<Source> = emptyList()){
            val list=nativeLink?.let {listOf(Source(it,if(videoHeight>0)"${videoHeight}p" else "Original"))}?:sources.values.toList().asReversed()
            val yt=runCatching {URI(page).host.endsWith("youtube.com")}.getOrDefault(false)
            vault.choices(if(yt)fast else list,page,lookup,{ended.get()}){rows,error->runOnUiThread{
                if(!s.dialog.isShowing||isDestroyed||ended.getAndSet(true))return@runOnUiThread
                info.text=if(rows.isEmpty())error?:"Start a video on this page and try again." else "Choose a source you have permission to save."
                if(rows.isEmpty()){s.option("Try again"){chooseVideo()};return@runOnUiThread}
                val field=EditText(this).apply {
                    setSingleLine();setText(rows.firstOrNull()?.name?:title);setTextColor(Color.WHITE);textSize=16f
                    background=panel("091922","0B1720",14);setPadding(dp(12),0,dp(12),0)
                }
                s.add(field,dp(54))
                rows.take(32).forEach {r->
                    s.option(r.label+"  ·  "+(if(r.stream)"HLS" else "Video")+"\n"+android.net.Uri.parse(r.url).host){
                        vault.add(r,field.text.toString().trim().ifEmpty {title},profile);trackTransfers();queueWindow();askNotifications()
                    }
                }
            }}
        }
        val host=runCatching {URI(page).host}.getOrNull().orEmpty()
        if(host=="youtube.com"||host.endsWith(".youtube.com")){
            val script=assets.open("qualities.js").bufferedReader().use {it.readText()}
            webView.evaluateJavascript(script){json->
                if(ended.get())return@evaluateJavascript
                var videoTitle=title
                val sizes=runCatching {
                    val arr=org.json.JSONArray(json)
                    videoTitle=arr.optString(0).take(140).ifBlank {title}
                    (1 until minOf(21,arr.length())).map {arr.optInt(it)}.filter {it in 1..16384}.distinct()
                }.getOrDefault(emptyList())
                load(sizes.map {Source(page,"${it}p",false,it,videoTitle)})
            }
        }else if(nativeLink!=null)load() else webView.evaluateJavascript("""Array.from(document.querySelectorAll('video,video source')).slice(0,20).map(v=>[v.currentSrc||v.src,v.videoHeight?v.videoHeight+'p':v.getAttribute('label')||'Original'])"""){json->
            runCatching {
                val arr=org.json.JSONArray(json)
                for(i in 0 until arr.length()){
                    val pair=arr.getJSONArray(i)
                    val url=pair.getString(0)
                    if(validUrl(url))sources[url]=Source(url,pair.getString(1).take(40))
                }
            }
            load()
        }
    }
    private val thumbs=java.util.concurrent.Executors.newSingleThreadExecutor()
    private fun preview(file:java.io.File,view:ImageView){
        val path=java.io.File(cacheDir,file.name+".preview.jpg")
        thumbs.execute {
            if(isDestroyed)return@execute
            val image=runCatching {
                android.graphics.BitmapFactory.decodeFile(path.path) ?: run {
                    val reader=android.media.MediaMetadataRetriever()
                    try{
                        reader.setDataSource(file.path)
                        val frame=if(android.os.Build.VERSION.SDK_INT>=27)
                            reader.getScaledFrameAtTime(((reader.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?:10000L)*100L).coerceAtMost(60000000L),android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC,320,180)
                        else reader.frameAtTime
                        frame?.let {
                            val small=android.graphics.Bitmap.createScaledBitmap(it,320,180,true)
                            path.outputStream().use {out->small.compress(android.graphics.Bitmap.CompressFormat.JPEG,85,out)}
                            small
                        }
                    }finally{reader.release()}
                }
            }.getOrNull()
            if(image!=null)view.post {if(view.isAttachedToWindow)view.setImageBitmap(image)}
        }
    }
    private var coverCallback:((android.graphics.Bitmap?)->Unit)?=null
    private fun groups()=prefs.all.filterKeys {it.startsWith("collection:")}.mapValues {org.json.JSONObject(it.value as String)}
    private fun coverFile(id:String)=java.io.File(filesDir,id.removePrefix("collection:")+".jpg")
    private fun librarySheet(title:String):Sheet{
        val s=Sheet(title)
        s.body.background=panel("191919","111111",20)
        s.body.setOnHierarchyChangeListener(object:android.view.ViewGroup.OnHierarchyChangeListener{
            override fun onChildViewRemoved(parent:View?,child:View?){}
            override fun onChildViewAdded(parent:View?,child:View?){
                if(child is TextView&&child !is EditText&&child.isClickable){
                    val primary=child.text.toString().startsWith("Save ")
                    child.setTextColor(if(primary)Color.BLACK else if(child.text.toString().startsWith("Delete"))shade("FF6873") else Color.WHITE)
                    child.background=if(primary)panel("FFFFFF","EDEDED",7) else panel("292929","242424",7)
                }
            }
        })
        return s
    }
    private fun groupEditor(key:String?,initial:String?=null,done:()->Unit){
        val saved=groups()
        val id=key?:"collection:"+java.util.UUID.randomUUID()
        val current=saved[id]
        val sheet=librarySheet(if(current==null)"New group" else "Edit group")
        val name=EditText(this).apply {
            setSingleLine();hint="Group name";setTextColor(Color.WHITE);setHintTextColor(Color.LTGRAY)
            setText(current?.optString("name").orEmpty())
        }
        sheet.add(name,dp(52))
        var photo:android.graphics.Bitmap?=null
        val preview=ImageView(this).apply {
            scaleType=ImageView.ScaleType.CENTER_CROP
            val art=android.graphics.BitmapFactory.decodeFile(coverFile(id).path)
            if(art!=null)setImageBitmap(art) else visibility=View.GONE
        }
        sheet.add(preview,dp(130))
        val pick=action("Choose cover from gallery"){
            val intent=android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
                type="image/*";addCategory(android.content.Intent.CATEGORY_OPENABLE)
            }
            runCatching {startActivityForResult(intent,717)}.onFailure {name.error="No image picker available"}
        }
        sheet.add(pick,dp(46))
        coverCallback={bitmap->
            if(bitmap==null)name.error="Cannot read this image"
            else{photo=bitmap;preview.setImageBitmap(bitmap);preview.visibility=View.VISIBLE}
        }
        sheet.dialog.setOnDismissListener {coverCallback=null}
        val selected=current?.optString("items").orEmpty().split(",").filter {it.isNotEmpty()}.toMutableSet()
        if(initial!=null)selected.add(initial)
        sheet.note("Select videos. Originals stay in their site profiles.")
        val choices=LinearLayout(this).apply {orientation=LinearLayout.VERTICAL}
        for(j in vault.rows(false).filter {vault.status(it)=="Ready"}.sortedBy {it.getString("title")}){
            val video=j.getString("id")
            choices.addView(CheckBox(this).apply {
                text=j.getString("title")+" · "+j.getString("profile");setTextColor(Color.WHITE)
                isChecked=video in selected
                setOnCheckedChangeListener {_,on->if(on)selected.add(video) else selected.remove(video)}
            })
        }
        sheet.add(ScrollView(this).apply {addView(choices)},dp(145))
        sheet.add(action("Save group"){
            val title=name.text.toString().trim().take(64)
            if(title.isEmpty()||saved.any {it.key!=id&&it.value.optString("name").equals(title,true)})name.error="Enter a unique group name"
            else{
                val ok=runCatching {photo?.let {bmp->val pending=java.io.File(filesDir,"$id.tmp")
                    pending.outputStream().use {out->check(bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG,85,out));out.fd.sync()}
                    check(pending.renameTo(coverFile(id)))}}.isSuccess
                if(!ok)name.error="Could not save cover"
                else{
                    prefs.edit().putString(id,org.json.JSONObject().put("name",title).put("items",selected.joinToString(",")).toString()).apply()
                    sheet.dialog.dismiss();done()
                }
            }
        },dp(50))
        if(current!=null)sheet.add(action("Remove group"){
            val confirm=Sheet("Remove group?")
            confirm.option("Keep videos and remove group"){
                prefs.edit().remove(id).apply();coverFile(id).delete();sheet.dialog.dismiss();done()
            }
        },dp(46))
    }
    private fun downloads(){
        val d=android.app.Dialog(this,android.R.style.Theme_Material_NoActionBar)
        val page=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setOnApplyWindowInsetsListener {v,i->
                v.setPadding(i.systemWindowInsetLeft,i.systemWindowInsetTop,i.systemWindowInsetRight,i.systemWindowInsetBottom)
                i
            }
        }
        fun textView(s:String,size:Int,tint:String="FFFFFF")=label(s,size,tint).apply {
            gravity=Gravity.START or Gravity.CENTER_VERTICAL
            setSingleLine()
            ellipsize=android.text.TextUtils.TruncateAt.END
        }
        fun icon(res:Int,name:String,tint:String="FFFFFF",fn:()->Unit)=ImageView(this).apply {
            contentDescription=name;setImageResource(res);setColorFilter(shade(tint))
            setPadding(dp(12),dp(12),dp(12),dp(12))
            remoteFocus();setOnClickListener {fn()}
        }
        fun weight()=LinearLayout.LayoutParams(0,-1,1f)
        fun header()=LinearLayout(this).apply {gravity=Gravity.CENTER_VERTICAL;setPadding(dp(14),0,dp(5),0)}
        val top=header()
        var groupKey:String?=null
        var collection:String?=null
        fun groupOf(j:org.json.JSONObject):String{
            val p=j.getString("profile")
            return if(p.lowercase() in setOf("youtube","youtube.com","www.youtube.com","m.youtube.com"))"YouTube" else p
        }
        val title=textView("Downloads",26).apply {typeface=android.graphics.Typeface.DEFAULT_BOLD}
        top.addView(title,weight())
        val search=EditText(this).apply {
            setSingleLine();hint="Search downloads";setHintTextColor(shade("959595"));setTextColor(Color.WHITE)
            visibility=View.GONE
        }
        top.addView(search,weight())
        top.addView(icon(R.drawable.quick_search,"Search"){
            if(search.visibility==View.GONE){
                title.visibility=View.GONE;search.visibility=View.VISIBLE;search.requestFocus()
                (getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).showSoftInput(search,1)
            }else{search.setText("");search.visibility=View.GONE;title.visibility=View.VISIBLE}
        },dp(48),dp(48))
        top.addView(icon(R.drawable.quick_close,"Close"){d.dismiss()},dp(48),dp(48))
        page.addView(top,-1,dp(62))
        val tools=header()
        val sort=textView("",14,"D6D6D6").apply {remoteFocus()}
        tools.addView(sort,weight())
        var bySite=false
        val edit=label("+ New group",14).apply {remoteFocus()}
        val mode=label("Sites",14,"DDDDDD").apply {remoteFocus()}
        tools.addView(mode,dp(64),-1)
        tools.addView(label("Transfers",14,"DDDDDD").apply {remoteFocus();setOnClickListener{d.dismiss();queueWindow()}},dp(80),-1)
        tools.addView(edit,dp(100),-1)
        page.addView(tools,-1,dp(46))
        val content=LinearLayout(this).apply {orientation=LinearLayout.VERTICAL;setPadding(dp(13),0,dp(10),dp(18))}
        val scroll=ScrollView(this).apply {addView(content)}
        page.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        val footer=LinearLayout(this).apply {setBackgroundColor(shade("141414"))}
        fun tab(name:String,res:Int,on:Boolean=false,fn:()->Unit){
            val tint=if(on)"FFFFFF" else "A8A8A8"
            val b=LinearLayout(this).apply {
                orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER
                addView(ImageView(this@MainActivity).apply {setImageResource(res);setColorFilter(shade(tint))},dp(23),dp(23))
                addView(label(name,11,tint).apply {setPadding(0,dp(4),0,0)})
                remoteFocus();setOnClickListener {fn()}
            }
            footer.addView(b,weight())
        }
        tab("Home",R.drawable.quick_home){d.dismiss();stopPlayer();showHome()}
        tab("History",R.drawable.quick_history){d.dismiss();library(true)}
        tab("Downloads",R.drawable.quick_download,true){scroll.smoothScrollTo(0,0)}
        page.addView(footer,-1,dp(67))
        d.setContentView(page)
        d.window?.apply {statusBarColor=Color.BLACK;navigationBarColor=Color.BLACK}
        d.show()
        val active=mutableListOf<Pair<org.json.JSONObject,TextView>>()
        lateinit var tick:Runnable
        fun render(){
            active.clear()
            val custom=groups()
            val chosen=custom[collection]
            val membership=chosen?.optString("items")?.split(",")?.toSet()
            title.text=groupKey?.let{"‹  $it"}?:"Downloads"
            mode.text=if(bySite)"Library" else "Sites"
            mode.visibility=if(groupKey==null)View.VISIBLE else View.GONE
            edit.text=if(chosen!=null)"Edit group" else "+ New group"
            sort.text=sortKey.replaceFirstChar {it.uppercase()}+"  ▾"
            content.removeAllViews()
            val q=search.text.toString().trim()
            val allVideos=vault.rows(false)
            val list=allVideos.filter {(membership?.contains(it.getString("id"))?:(groupKey==null||groupOf(it)==groupKey))&&(it.getString("title").contains(q,true)||groupOf(it).contains(q,true))}
                .sortedWith(if(sortKey=="date")compareByDescending {it.getLong("date")} else compareBy {it.getString(sortKey).lowercase()})
            val grouped=custom.values.flatMap {it.optString("items").split(",")}.toSet()
            val width=minOf(dp(190),(resources.displayMetrics.widthPixels*.318f).toInt())
            fun section(name:String){
                val h=textView(name,17).apply {typeface=android.graphics.Typeface.DEFAULT_BOLD}
                content.addView(h,-1,dp(42))
            }
            if(groupKey==null&&!bySite&&custom.isNotEmpty()){
                section("My groups")
                for((id,g) in custom.entries.sortedBy {it.value.optString("name")}){
                    val name=g.getString("name")
                    val ids=g.optString("items").split(",").toSet()
                    val items=allVideos.filter {it.getString("id") in ids}
                    if(!name.contains(q,true)&&items.none {it.getString("title").contains(q,true)})continue
                    val row=LinearLayout(this).apply {gravity=Gravity.CENTER_VERTICAL;remoteFocus()}
                    val art=ImageView(this).apply {
                        scaleType=ImageView.ScaleType.CENTER_CROP
                        background=panel("20242A","14171B",6);clipToOutline=true
                        val art=android.graphics.BitmapFactory.decodeFile(coverFile(id).path)
                        if(art!=null)setImageBitmap(art)
                        else {setImageResource(R.drawable.brand);items.firstOrNull {vault.file(it).length()>0}?.let {preview(vault.file(it),this)}}
                    }
                    row.addView(art,width,width*9/16)
                    val words=LinearLayout(this).apply {orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER_VERTICAL;setPadding(dp(12),0,0,0)}
                    words.addView(textView(name,17));words.addView(textView(items.size.toString()+(if(items.size==1)" video" else " videos")+"  |  "+android.text.format.Formatter.formatShortFileSize(this,items.sumOf {vault.file(it).length()}),13,"AFAFAF"))
                    row.addView(words,weight())
                    row.addView(label("›",26).apply {contentDescription="Open group"},dp(42),-1)
                    row.setOnLongClickListener {groupEditor(id){render()};true}
                    row.setOnClickListener {collection=id;groupKey=name;search.setText("");scroll.scrollTo(0,0)}
                    content.addView(row,-1,maxOf(dp(76),width*9/16+dp(12)))
                }
            }
            if(groupKey==null&&bySite){
                for((name,items) in list.groupBy {groupOf(it)}){
                    val row=LinearLayout(this).apply {gravity=Gravity.CENTER_VERTICAL;remoteFocus()}
                    val poster=ImageView(this).apply {
                        setImageResource(R.drawable.quick_library)
                        background=panel("20242A","14171B",6)
                        clipToOutline=true
                        scaleType=ImageView.ScaleType.CENTER_CROP
                    }
                    row.addView(poster,dp(100),dp(60))
                    items.firstOrNull {vault.status(it)=="Ready"}?.let {preview(vault.file(it),poster)}
                    val words=LinearLayout(this).apply {
                        orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER_VERTICAL
                        setPadding(dp(14),0,0,0)
                    }
                    words.addView(textView(name,17))
                    val current=items.firstOrNull {vault.active(it)}
                    val sub=textView(if(current!=null)vault.status(current) else "${items.size} video"+if(items.size==1)"" else "s",13,"AFAFAF")
                    words.addView(sub)
                    if(current!=null)active.add(current to sub)
                    row.addView(words,weight())
                    row.addView(label("›",27,"B2B2B2"),dp(32),-1)
                    row.setOnClickListener {groupKey=name;search.setText("");scroll.scrollTo(0,0)}
                    content.addView(row,-1,dp(84))
                }
            }else {
              val shown=if(groupKey==null&&q.isEmpty())list.filterNot {it.getString("id") in grouped} else list
              if(groupKey==null&&shown.isNotEmpty())section(if(q.isNotEmpty())"Results" else "Videos")
              for(j in shown){
                val row=LinearLayout(this).apply {gravity=Gravity.CENTER_VERTICAL;remoteFocus()}
                val f=vault.file(j)
                val missing=vault.status(j)=="Ready"&&f.length()==0L
                val ready=vault.status(j)=="Ready"&&!missing
                val busy=vault.active(j)
                val poster=ImageView(this).apply {
                    background=panel("21262B","101319",5);clipToOutline=true
                    scaleType=ImageView.ScaleType.CENTER_CROP
                    setImageResource(R.drawable.quick_library)
                }
                val tile=FrameLayout(this)
                row.addView(tile,width,width*9/16)
                tile.addView(poster,-1,-1)
                if(ready){
                    poster.setImageResource(R.drawable.brand)
                    preview(f,poster)
                    val play=label("▶",14).apply {
                        background=android.graphics.drawable.GradientDrawable().apply {shape=android.graphics.drawable.GradientDrawable.OVAL;setColor(0x88000000.toInt())}
                        setPadding(dp(2),0,0,0)
                    }
                    tile.addView(play,FrameLayout.LayoutParams(dp(32),dp(32),Gravity.CENTER))
                }
                val words=LinearLayout(this).apply {
                    orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER_VERTICAL
                    setPadding(dp(10),0,0,0)
                }
                words.addView(textView(j.getString("title").replace(Regex("(?i)[.](mp4|webm|m4v)$"),""),15).apply {typeface=android.graphics.Typeface.DEFAULT_BOLD;setSingleLine(false);maxLines=2})
                val meta=textView(if(missing)"File unavailable" else if(ready)j.getString("label")+"  |  "+android.text.format.Formatter.formatShortFileSize(this,f.length()) else vault.status(j),13,"ABABAB")
                words.addView(meta)
                if(groupKey==null)words.addView(textView(groupOf(j),11,"999999"))
                if(busy)active.add(j to meta)
                row.addView(words,weight())
                fun options(){
                            val confirm=librarySheet("Manage video")
                            if(ready){
                                val vid=j.getString("id")
                                confirm.option("+  New group"){groupEditor(null,vid){render()}}
                                for((key,g) in custom){
                                    val ids=g.optString("items").split(",").filter {it.isNotEmpty()}.toMutableSet()
                                    val inside=vid in ids
                                    confirm.option((if(inside)"Remove from " else "Add to ")+g.getString("name")){
                                        if(inside)ids.remove(vid) else ids.add(vid)
                                        prefs.edit().putString(key,g.put("items",ids.joinToString(",")).toString()).apply()
                                        render()
                                    }
                                }
                            }
                            if(ready){
                                val input=EditText(this@MainActivity).apply {setText(j.getString("title"));setTextColor(Color.WHITE);setSingleLine()}
                                confirm.add(input,dp(54))
                                confirm.option("Save title"){vault.rename(j,input.text.toString());render()}
                            }
                            if(!ready)confirm.note(j.getString("title"))
                            confirm.option("Delete from device"){Sheet("Delete video?").option("Delete permanently"){vault.remove(j);java.io.File(cacheDir,f.name+".preview.jpg").delete();render()}}
                }
                fun activate(){
                    when{
                        missing->options()
                        busy->vault.pause(j)
                        ready->{d.dismiss();stopPlayer();showHome();play(android.net.Uri.fromFile(f).toString())}
                        else->{vault.start(j);trackTransfers();render();page.removeCallbacks(tick);page.postDelayed(tick,800)}
                    }
                }
                if(missing)row.addView(label("⋮",22).apply {remoteFocus();setOnClickListener {options()}},dp(44),dp(46))
                else if(ready)row.addView(icon(R.drawable.quick_ready,"Manage video","FFFFFF"){options()},dp(44),dp(46))
                else row.addView(icon(if(busy)R.drawable.quick_pause else R.drawable.quick_download,if(busy)"Pause" else "Resume","FFFFFF"){activate()},dp(44),dp(46))
                row.setOnClickListener {activate()}
                if(!busy)row.setOnLongClickListener {options();true}
                content.addView(row,-1,maxOf(dp(80),width*9/16+dp(12)))
              }
            }
            if(list.isEmpty()&&(custom.isEmpty()||groupKey!=null||bySite))content.addView(label(if(q.isEmpty())"Your downloaded videos will appear here." else "No matching videos",15,"BEBEBE"),-1,dp(140))
            val more=label("Find something to download",14).apply {
                background=panel("303030","292929",4)
                setPadding(dp(15),0,dp(15),0)
                remoteFocus();setOnClickListener {d.dismiss();if(activeProfile==null&&player==null)showHome()}
            }
            content.addView(more,LinearLayout.LayoutParams(-2,dp(46)).apply {gravity=Gravity.CENTER_HORIZONTAL;topMargin=dp(35)})
        }
        tick=object:Runnable{
            override fun run(){
                if(!d.isShowing)return
                for((j,meta) in active){
                    if(!vault.active(j)){render();break}
                    meta.text=vault.status(j)
                }
                if(active.isNotEmpty())page.postDelayed(this,1000)
            }
        }
        fun update(){
            render();page.removeCallbacks(tick)
            if(active.isNotEmpty())page.postDelayed(tick,800)
        }
        fun up(){
            collection=null;groupKey=null;search.setText("");scroll.scrollTo(0,0)
        }
        title.setOnClickListener {if(groupKey!=null)up()}
        d.setOnKeyListener {_,code,event->
            if(code==KeyEvent.KEYCODE_BACK&&groupKey!=null){
                if(event.action==KeyEvent.ACTION_UP)up()
                true
            }else false
        }
        sort.setOnClickListener {
            val sheet=Sheet("Sort downloads")
            for(k in listOf("date","profile","title"))sheet.option(k.replaceFirstChar {it.uppercase()}){sortKey=k;update()}
        }
        mode.setOnClickListener {bySite=!bySite;scroll.scrollTo(0,0);update()}
        edit.setOnClickListener {groupEditor(collection){bySite=false;up()}}
        search.addTextChangedListener(object:android.text.TextWatcher{
            override fun beforeTextChanged(t:CharSequence?,start:Int,count:Int,after:Int){}
            override fun onTextChanged(t:CharSequence?,start:Int,before:Int,count:Int){}
            override fun afterTextChanged(t:android.text.Editable?){update()}
        })
        update()
    }
    private fun library(history:Boolean=false){
        if(!history){downloads();return}
        val s=Sheet(if(history)"Watch history" else "My videos")
        s.dialog.window?.setLayout(-1,-1)
        s.body.setBackgroundColor(Color.BLACK)
        val rows=vault.rows(history).sortedWith(if(sortKey=="date")compareByDescending {it.getLong("date")} else compareBy {it.getString(sortKey).lowercase()})
        fun refresh(){s.dialog.dismiss();library(history)}
        fun bar(vararg entries:Pair<String,()->Unit>){
            val row=LinearLayout(this)
            entries.forEach {(name,fn)->row.addView(action(name,fn),LinearLayout.LayoutParams(0,-1,1f).apply {setMargins(dp(2),0,dp(2),0)})}
            s.add(row,dp(48))
        }
        if(history){
            bar("My videos" to {s.dialog.dismiss();library()},"History "+(if(vault.tracking)"on" else "off") to {vault.tracking=!vault.tracking;lastHistory="";refresh()})
            s.note("Tap History to toggle local recording of titles, sites, dates and page links. Up to 150 recent videos.")
            if(rows.isNotEmpty())s.option("Clear history"){
                val confirm=Sheet("Clear history?")
                confirm.option("Delete all history"){rows.forEach {vault.remove(it)};library(true)}
            }
        }else{
            s.option("Watch history"){library(true)}
            s.note("Saved on this device. Keep the app open during transfers. Some servers restart resumed files.")
        }
        bar(*listOf("date","title","profile").map {k->(if(sortKey==k)"✓ " else "")+k.replaceFirstChar {it.uppercase()} to {sortKey=k;refresh()}}.toTypedArray())
        if(rows.isEmpty())s.note(if(history)"No recent videos." else "Play a video and choose Download from the floating dot.")
        val active=mutableListOf<Pair<org.json.JSONObject,TextView>>()
        val format=java.text.DateFormat.getDateInstance()
        rows.forEach {j->
            val item=LinearLayout(this).apply {
                orientation=LinearLayout.VERTICAL
                background=panel("203B49","122634",18)
                setPadding(dp(14),dp(14),dp(14),dp(10))
            }
            fun line(t:String,size:Int,color:String)=label(t,size,color).apply {gravity=Gravity.START;maxLines=2;setPadding(0,0,0,dp(5));item.addView(this)}
            line(j.getString("profile")+"   ·   "+format.format(java.util.Date(j.getLong("date"))),12,"86E6D3")
            line(j.getString("title"),17,"FFFFFF")
            val status=vault.status(j)
            val busy=vault.active(j)
            val sub=line(if(history)j.getString("url") else j.getString("label")+"  ·  "+status,13,"B6CAD7")
            if(busy)active.add(j to sub)
            val actions=LinearLayout(this)
            val caption=when{history->"Open page";busy->"Pause";status=="Ready"->"▶  Play";status=="Failed"->"Retry";else->"Resume"}
            actions.addView(action(caption){
                when{
                    history->{s.dialog.dismiss();launchPage(j.getString("url"))}
                    busy->vault.pause(j)
                    status=="Ready"->{s.dialog.dismiss();stopPlayer();showHome();play(android.net.Uri.fromFile(vault.file(j)).toString())}
                    else->{vault.start(j);refresh()}
                }
            },LinearLayout.LayoutParams(0,-1,1f))
            if(!busy)actions.addView(label("Delete",14,"FFAEB4").apply {
                remoteFocus()
                setOnClickListener {if(text=="Confirm"){vault.remove(j);refresh()}else text="Confirm"}
            },dp(90),-1)
            item.addView(actions,-1,dp(46))
            s.add(item)
        }
        if(active.isNotEmpty())s.body.postDelayed(object:Runnable{
            override fun run(){
                if(!s.dialog.isShowing)return
                for((j,line) in active){
                    if(!vault.active(j)){refresh();return}
                    line.text=j.getString("label")+"  ·  "+vault.status(j)
                }
                s.body.postDelayed(this,1000)
            }
        },700)
    }

    private var importField:EditText?=null
    private fun bulk(){
        val sheet=Sheet("Add profiles in bulk")
        sheet.note("Put the profile name above its links. Leave a blank line between profiles. Unlabelled links create separate profiles.")
        val input=EditText(this).apply {
            hint="google.com, youtube.com";setTextColor(Color.WHITE);setHintTextColor(Color.LTGRAY)
            gravity=Gravity.TOP;setSingleLine(false);textSize=15f
        }
        importField=input
        sheet.dialog.setOnDismissListener { importField=null }
        sheet.add(input,dp(140))
        sheet.add(action("Choose .txt file"){
            val intent=android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
                type="text/plain";addCategory(android.content.Intent.CATEGORY_OPENABLE)
            }
            runCatching {startActivityForResult(intent,716)}.onFailure {input.error="No file picker available"}
        },dp(48))
        sheet.add(action("Add profiles"){
            val saved=prefs.getStringSet("library",emptySet()).orEmpty().toMutableSet()
            val links=saved.associateWith {addresses(it)}.toMutableMap()
            val names=saved.associateWith {nickname(it)}.toMutableMap()
            fun canonical(u:String)=u.replace("://www.","://")
            val seen=links.values.flatten().map {canonical(it)}.toMutableSet()
            val changed=mutableSetOf<String>()
            for(row in ProfileImport.parse(input.text.toString())){
                val requested=row.urls.map {canonical(it)}.toSet()
                val origins=row.urls.map {"https://"+URI(it).rawAuthority}.toSet()
                val match=if(row.name.isEmpty())null else saved.firstOrNull {k->
                    names[k].equals(row.name,true)&&links[k].orEmpty().any {canonical(it) in requested}
                }
                if(row.name.isNotEmpty()){
                    val old=saved.filter {k->
                        val single=links[k]?.singleOrNull()
                        val origin=originOf(k)
                        val host=URI(origin).rawAuthority
                        k!=match&&single!=null&&origin in origins&&(single==origin||canonical(single) in requested)&&
                            (names[k]==host||names[k]==host.removePrefix("www."))
                    }
                    for(k in old){saved.remove(k);links.remove(k);names.remove(k);changed.remove(k)}
                    if(old.isNotEmpty()&&match!=null)changed.add(match)
                }
                val known=if(row.name.isEmpty())seen else links[match].orEmpty().map {canonical(it)}.toMutableSet()
                val fresh=row.urls.filter {known.add(canonical(it))}
                seen.addAll(fresh.map {canonical(it)})
                if(match==null&&fresh.isEmpty())continue
                val origin="https://"+URI(row.urls.first()).rawAuthority
                val k=match?:if(origin in saved)origin+"#"+java.util.UUID.randomUUID() else origin
                if(match!=null&&fresh.isEmpty()&&names[k]==row.name)continue
                saved.add(k)
                links[k]=links[k].orEmpty()+fresh
                val base=row.name.ifEmpty {URI(origin).rawAuthority.removePrefix("www.")}
                var title=base
                var suffix=2
                while(names.any {it.key!=k&&it.value==title})title=base+" "+suffix++
                names[k]=title
                changed.add(k)
            }
            if(changed.isEmpty())input.error="No new valid sites"
            else{
                val write=prefs.edit().putStringSet("library",saved)
                for(k in prefs.getStringSet("library",emptySet()).orEmpty()-saved)write.remove("title:"+k).remove("urls:"+k)
                for(k in changed)write.putString("title:"+k,names[k]).putString("urls:"+k,org.json.JSONArray(links.getValue(k)).toString())
                write.apply()
                sheet.dialog.dismiss();showHome()
                Toast.makeText(this,"Added or updated "+changed.size+" profiles",Toast.LENGTH_SHORT).show()
            }
        },dp(50))
    }
    @Deprecated("Document picker")
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:android.content.Intent?){
        super.onActivityResult(requestCode,resultCode,data)
        if(requestCode==717&&resultCode==RESULT_OK){
            val uri=data?.data?:return
            val callback=coverCallback?:return
            if(uri.scheme!="content")return
            thumbs.execute {
                val small=runCatching {
                    val opts=android.graphics.BitmapFactory.Options().apply {inJustDecodeBounds=true}
                    contentResolver.openInputStream(uri)?.use {android.graphics.BitmapFactory.decodeStream(it,null,opts)}
                    require(opts.outWidth>0&&opts.outHeight>0)
                    while(maxOf(opts.outWidth,opts.outHeight)/opts.inSampleSize.coerceAtLeast(1)>1280)opts.inSampleSize=opts.inSampleSize.coerceAtLeast(1)*2
                    opts.inJustDecodeBounds=false
                    val bmp=contentResolver.openInputStream(uri)?.use {android.graphics.BitmapFactory.decodeStream(it,null,opts)}?:error("Invalid image")
                    android.media.ThumbnailUtils.extractThumbnail(bmp,480,270)
                }.getOrNull()
                runOnUiThread {if(callback===coverCallback)callback(small)}
            }
            return
        }
        if(requestCode!=716||resultCode!=RESULT_OK)return
        val uri=data?.data?:return
        val field=importField?:return
        if(uri.scheme!="content")return
        kotlin.concurrent.thread {
            val text=runCatching {
                contentResolver.openInputStream(uri)!!.bufferedReader().use {reader->
                    val out=StringBuilder()
                    val buf=CharArray(4096)
                    while(true){
                        val n=reader.read(buf)
                        if(n<0)break
                        require(out.length+n<=1048576)
                        out.append(buf,0,n)
                    }
                    out.toString().removePrefix("\uFEFF")
                }
            }.getOrNull()
            runOnUiThread {if(field===importField)if(text==null)field.error="Choose a smaller text file" else field.setText(text)}
        }
    }
    private fun sidebar(){
        val d=android.app.Dialog(this)
        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        val col=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setBackgroundColor(shade("181818"))
            setPadding(dp(18),dp(22),dp(18),dp(24))
        }
        val head=LinearLayout(this).apply {gravity=Gravity.CENTER_VERTICAL}
        head.addView(label("Menu",23).apply {gravity=Gravity.START},LinearLayout.LayoutParams(0,-2,1f))
        head.addView(label("×",26).apply {remoteFocus();contentDescription="Close";setOnClickListener {d.dismiss()}},dp(48),dp(48))
        col.addView(head)
        fun entry(name:String,fn:()->Unit){
            col.addView(label(name,16).apply {
                gravity=Gravity.CENTER_VERTICAL
                remoteFocus();setOnClickListener {d.dismiss();fn()}
            },-1,dp(54))
        }
        entry("Add profile"){editSite()}
        entry("Add profiles in bulk"){bulk()}
        if(prefs.getStringSet("library",emptySet()).orEmpty().isNotEmpty())
            entry(if(managing)"Done" else "Manage profiles"){managing=!managing;showHome()}
        entry("Downloads"){downloads()}
        entry("Transfers"){queueWindow()}
        entry("Watch history"){library(true)}
        col.addView(label("Browser mode",16,"BBBBBB").apply {gravity=Gravity.CENTER_VERTICAL},-1,dp(48))
        val field=EditText(this).apply {
            setSingleLine()
            hint="Website address"
            setHintTextColor(shade("9CAFB9"))
            setTextColor(Color.WHITE)
            textSize=16f
            inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
            imeOptions=android.view.inputmethod.EditorInfo.IME_ACTION_GO
            background=panel("282828","242424",7)
            setPadding(dp(15),0,dp(15),0)
            remoteFocus()
        }
        col.addView(field,-1,dp(54))
        val remember=CheckBox(this).apply { text="Save site address";setTextColor(shade("C7D9E3"));remoteFocus() }
        col.addView(remember,-1,dp(48))
        val go=label("Open site  ↗",17,"111111").apply{
            background=panel("FFFFFF","EAEAEA",7)
            isFocusable=true
            setOnFocusChangeListener { _,focused ->
                background=panel("FFFFFF","EAEAEA",7).apply { if(focused)setStroke(dp(4),Color.WHITE) }
            }
            setOnClickListener {
                val raw=field.text.toString().trim()
                val link=if(raw.contains("://")) raw else "https://"+raw
                if(!validUrl(link)){field.error="Enter a valid HTTPS address";return@setOnClickListener}
                val uri=URI(link)
                if(remember.isChecked){
                    val origin="https://"+uri.rawAuthority
                    prefs.edit().putStringSet("library",prefs.getStringSet("library",emptySet()).orEmpty()+origin).apply()
                }
                (getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).hideSoftInputFromWindow(field.windowToken,0)
                d.dismiss();openProfile(SiteProfile(uri.host,mutableListOf(link)),0,true)
            }
        }
        col.addView(go,-1,dp(52))
        field.setOnEditorActionListener { _,action,_ ->
            if(action==android.view.inputmethod.EditorInfo.IME_ACTION_GO){go.performClick();true}else false
        }
        d.setContentView(ScrollView(this).apply {setBackgroundColor(shade("181818"));addView(col)})
        d.setCanceledOnTouchOutside(true)
        d.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            setGravity(Gravity.START)
            setLayout(minOf(dp(350),resources.displayMetrics.widthPixels*9/10),-1)
            setDimAmount(.6f)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        d.show()
    }

    private fun showHome() {
        root.removeCallbacks(pulseRing);progressDot=null
        sources.clear();lastHistory=""
        closePage()
        root.removeAllViews()
        val saved=prefs.getStringSet("library",emptySet()).orEmpty().sortedBy{nickname(it).lowercase()}
        if(saved.isEmpty())managing=false
        val screen=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
        }
        val head=LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL;setPadding(dp(4),0,dp(9),0) }
        head.addView(label("☰",25).apply {contentDescription="Menu";remoteFocus();setOnClickListener {sidebar()}},dp(50),dp(50))
        head.addView(label("ISOLANDIS",22,"F22434").apply {
            typeface=android.graphics.Typeface.create("sans-serif-condensed",android.graphics.Typeface.BOLD)
            letterSpacing=.035f;gravity=Gravity.CENTER_VERTICAL
        },LinearLayout.LayoutParams(0,-1,1f))
        head.addView(label("History",13).apply {remoteFocus();setOnClickListener {library(true)}},dp(62),dp(50))
        head.addView(label(if(managing)"Done" else "↓  Downloads",14).apply {
            remoteFocus()
            setOnClickListener {if(managing){managing=false;showHome()}else downloads()}
        },dp(109),dp(50))
        screen.addView(head,-1,dp(62))
        val scroll=ScrollView(this).apply {isFillViewport=true}
        val col=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            gravity=if(television)Gravity.CENTER else Gravity.TOP or Gravity.CENTER_HORIZONTAL
            val side=if(television)dp(56) else dp(14)
            setPadding(side,dp(20),side,dp(22))
        }
        col.addView(label(if(managing)"Manage profiles" else "Who’s watching?",if(television)34 else 27).apply {
            setPadding(0,0,0,dp(26))
        })
        val phone=!television && resources.configuration.screenWidthDp<600
        val columns=if(phone)4 else minOf(saved.size+1,(resources.configuration.screenWidthDp/155).coerceIn(2,6))
        val cellWidth=(resources.displayMetrics.widthPixels-col.paddingLeft*2)/columns
        val size=if(phone)minOf(dp(82),cellWidth*4/5) else dp(if(television)106 else 110)
        (saved+"").chunked(columns).forEach { group->
            val row=LinearLayout(this).apply {gravity=if(phone)Gravity.START else Gravity.CENTER_HORIZONTAL}
            repeat(group.size){i->
                val url=group.getOrNull(i)
                val tile=LinearLayout(this).apply{
                    orientation=LinearLayout.VERTICAL
                    gravity=Gravity.CENTER
                    if(url!=null){
                        remoteFocus()
                        if(url.isEmpty()){
                            addView(label("+",if(phone)30 else 46,"E4E4E4").apply{background=panel("232323","161616",10)},size,size)
                            setOnClickListener {editSite()}
                        }else{
                            val tileIcon=FrameLayout(this@MainActivity).apply {
                                background=panel("FFFFFF","E7E7E7",10)
                                clipToOutline=true
                            }
                            val letter=label(nickname(url).take(1).uppercase(),27,"183744")
                            tileIcon.addView(letter,-1,-1)
                            val img=object:ImageView(this@MainActivity){
                                override fun setImageBitmap(bm:android.graphics.Bitmap?){
                                    super.setImageBitmap(bm)
                                    if(bm!=null)letter.visibility=View.GONE
                                }
                            }
                            tileIcon.addView(img,FrameLayout.LayoutParams(size*2/3,size*2/3,Gravity.CENTER))
                            SiteIcons.load(img,"https://"+URI(addresses(url).first()).rawAuthority)
                            addView(tileIcon,size,size)
                            setOnClickListener {if(managing)editSite(url) else openSaved(url)}
                            setOnLongClickListener {editSite(url);true}
                        }
                        val text=if(url.isEmpty())"Add profile" else (if(managing)"Edit · " else "")+nickname(url)
                        addView(label(text,if(phone)10 else if(television)16 else 14).apply{
                            setPadding(dp(1),dp(6),dp(1),0)
                            maxLines=1
                            ellipsize=android.text.TextUtils.TruncateAt.END
                        })
                    }
                }
                row.addView(tile,LinearLayout.LayoutParams(if(phone)cellWidth else minOf(size+dp(40),cellWidth),size+dp(if(phone)30 else 60)))
            }
            col.addView(row)
        }
        scroll.addView(col)
        screen.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        root.addView(screen)
        if(television)(col.getChildAt(1) as? LinearLayout)?.getChildAt(0)?.requestFocus()
    }

    private var player:androidx.media3.exoplayer.ExoPlayer?=null
    private var overlay:FrameLayout?=null
    private fun direct(url:String)=runCatching {
        URI(url).path.substringAfterLast('.').lowercase() in listOf("mp4","m3u8","mpd","webm","mkv","m4v")
    }.getOrDefault(false)
    private fun stopPlayer(){
        val current=player ?: return
        nativeLink=null
        player=null
        syncDisplay()
        current.release()
        root.removeView(overlay)
        pointer?.visibility=View.VISIBLE
        overlay=null
        if(activeProfile!=null && resumed) { homeButton.visibility=View.VISIBLE;webView.onResume(); if(legacy) root.post(poll) }
    }
    @androidx.media3.common.util.UnstableApi
    private fun play(url:String){
        stopPlayer()
        resetDisplay()
        if(activeProfile!=null){homeButton.visibility=View.GONE;webView.onPause()}
        val surface=FrameLayout(this).apply {setBackgroundColor(Color.BLACK)}
        nativeLink=url.takeIf {validUrl(it)}
        overlay=surface
        pointer?.visibility=View.INVISIBLE
        root.addView(surface)
        val buffer=androidx.media3.exoplayer.DefaultLoadControl.Builder()
            .setBufferDurationsMs(10000,25000,1500,3500)
            .setTargetBufferBytes(24*1024*1024).build()
        val engine=androidx.media3.exoplayer.ExoPlayer.Builder(this)
            .setLoadControl(buffer)
            .setSeekBackIncrementMs(10000).setSeekForwardIncrementMs(10000).build()
        player=engine
        val controls=androidx.media3.ui.PlayerView(this).apply {
            player=engine
            setShowPreviousButton(false)
            setShowNextButton(false)
            setShowSubtitleButton(true)
            setShowBuffering(androidx.media3.ui.PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
            controllerShowTimeoutMs=3500
        }
        surface.addView(controls)
        val playDot=if(nativeLink!=null)dot(surface) else null
        controls.requestFocus()
        val close=label("×",27).apply {
            contentDescription="Close player"
            background=panel("BB33334A","BB19192B",24)
            remoteFocus()
            setOnClickListener {stopPlayer()}
        }
        surface.addView(close,FrameLayout.LayoutParams(dp(48),dp(48),Gravity.TOP or Gravity.END).apply {setMargins(dp(10),dp(10),dp(10),dp(10))})
        controls.setControllerVisibilityListener(androidx.media3.ui.PlayerView.ControllerVisibilityListener { close.visibility=it;playDot?.visibility=it })
        engine.addListener(object:androidx.media3.common.Player.Listener {
            override fun onEvents(player:androidx.media3.common.Player, events:androidx.media3.common.Player.Events){
                if(player.isPlaying&&nativeLink!=null)record()
                syncDisplay()
            }
            override fun onPlayerError(error:androidx.media3.common.PlaybackException){
                if(player!==engine || isFinishing) return
                AlertDialog.Builder(this@MainActivity).setTitle("Unable to play video")
                    .setMessage("Check your connection and use a direct media link. Some sites require their own player.")
                    .setPositiveButton("Retry"){_,_->engine.prepare();engine.play()}
                    .setNegativeButton("Close"){_,_->stopPlayer()}.show()
            }
        })
        engine.setMediaItem(androidx.media3.common.MediaItem.fromUri(url))
        engine.prepare()
        engine.play()
    }

    private var browsing=false
    private fun openProfile(profile: SiteProfile, index: Int, browser:Boolean=false) {
        if (activeProfile != null) return
        browsing=browser
        if (profile.urls.isEmpty() || profile.urls.any { !validUrl(it) }) {
            Toast.makeText(this, "Enter a valid HTTPS address", Toast.LENGTH_LONG).show()
            return
        }
        sources.clear();lastHistory=""
        if(direct(profile.urls[index])) {play(profile.urls[index]);return}
        webView = try { WebView(this) } catch (e: RuntimeException) {
            android.util.Log.e("Isolandis", "WebView initialization failed", e)
            Toast.makeText(this, "Enable or update Android System WebView", Toast.LENGTH_LONG).show()
            return
        }
        if(androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.MULTI_PROFILE)){
            val id="visit-"+java.util.UUID.randomUUID()
            androidx.webkit.WebViewCompat.setProfile(webView,id)
            visit=id
        } else {
            CookieManager.getInstance().setAcceptCookie(false)
            webView.settings.cacheMode=WebSettings.LOAD_NO_CACHE
        }
        activeProfile = profile
        urlIndex = index.coerceIn(0, (profile.urls.size - 1).coerceAtLeast(0))
        root.removeAllViews()
        val page = FrameLayout(this)
        webView.settings.allowFileAccess = false
        webView.settings.allowContentAccess = false
        webView.settings.javaScriptEnabled = true
        monitor(webView)
        val filtering=java.util.concurrent.atomic.AtomicBoolean(true)
        val address=EditText(this)
        val supportsScript=androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.DOCUMENT_START_SCRIPT)
        fun register()=if(supportsScript)androidx.webkit.WebViewCompat.addDocumentStartJavaScript(webView,playerFilter,setOf("*")) else null
        var script=register()
        webView.settings.domStorageEnabled = visit!=null
        webView.settings.mediaPlaybackRequiresUserGesture = false
        webView.settings.javaScriptCanOpenWindowsAutomatically = false
        webView.settings.setSupportMultipleWindows(true)
        webView.setDownloadListener { _,_,_,_,_-> Unit }
        webView.settings.loadsImagesAutomatically = true
        webView.settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        webView.setBackgroundColor(Color.BLACK)
        webView.webViewClient = object : WebViewClient() {
            private var landed=false
            private var offered=false
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                if (view === webView && activeProfile != null) {
                    showHome()
                    Toast.makeText(this@MainActivity, "Page closed. Reopen the profile to retry.", Toast.LENGTH_LONG).show()
                }
                return true
            }

            override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean =
                !isAllowedMainFrame(url)

            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                val u = request?.url ?: return null
                val host = u.host?.lowercase() ?: return null
                val full = u.toString().lowercase()
                if (filtering.get() && !request.isForMainFrame && videoAdPath.containsMatchIn(u.path.orEmpty())) {
                    if (u.path.orEmpty().endsWith(".js",true)) {
                        return WebResourceResponse("application/javascript","UTF-8",204,"No Content",emptyMap(),null)
                    }
                    return WebResourceResponse("application/xml","UTF-8",
                        "<VAST version=\"3.0\"></VAST>".byteInputStream())
                }
                if (filtering.get() && (isAdHost(host) || blockedMarkers.any { full.contains(it) })) {
                    return WebResourceResponse("text/plain", "UTF-8", 204, "No Content", emptyMap(), null)
                }
                if(u.path.orEmpty().substringAfterLast('.').lowercase() in listOf("mp4","m4v","webm","m3u8")&&u.scheme=="https"){
                    val link=u.toString()
                    runOnUiThread {if(view===webView&&activeProfile!=null&&sources.size<48)sources[link]=Source(link)}
                }
                return super.shouldInterceptRequest(view, request)
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                if (request == null || !request.isForMainFrame) return false
                val target = request.url.toString()
                if (isAllowedMainFrame(target)) { if(direct(target)){play(target);return true};return false }
                if(view===webView && !landed && !offered && request.isRedirect && request.method=="GET" && validUrl(target)){
                    val host=URI(target).host.lowercase()
                    if(!isAdHost(host)){
                        offered=true
                        val sheet=librarySheet("Website moved?")
                        sheet.note("This profile redirected to "+URI(target).rawAuthority+". Open only if you trust this address.")
                        sheet.option("Open once"){stopPlayer();showHome();openProfile(SiteProfile(host,mutableListOf(target)),0)}
                        sheet.option("Back to profiles"){showHome()}
                    }
                }
                return true
            }

            override fun onPageStarted(view:WebView,url:String,icon:android.graphics.Bitmap?){
                if(view===webView){sources.clear();lastHistory="";if(browser)address.setText(url)}
            }
            override fun onPageCommitVisible(view:WebView,url:String) {
                if(view===webView && isAllowedMainFrame(url))landed=true
                if(filtering.get() && view===webView && activeProfile!=null) view.evaluateJavascript(playerFilter+"\n"+bannerFilter,null)
            }
            override fun onPageFinished(view:WebView,url:String) {
                if(filtering.get() && view===webView && activeProfile!=null) view.evaluateJavascript(bannerFilter,null)
            }
            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                if(view!==webView||request?.isForMainFrame!=true||activeProfile!==profile)return
                val key=profile.key
                if(key!=null&&error?.errorCode in setOf(ERROR_CONNECT,ERROR_HOST_LOOKUP,ERROR_TIMEOUT,ERROR_IO,ERROR_UNKNOWN)){
                    val sheet=librarySheet("Connection failed")
                    sheet.note("Could not reach "+request.url.host+". Retry or choose a new default for "+profile.name+".")
                    sheet.option("Retry"){webView.reload()}
                    profile.urls.filterIndexed {i,_->i!=urlIndex}.forEach {link->
                        sheet.option(link.removePrefix("https://")){
                            val next=listOf(link)+profile.urls.filter {it!=link}
                            prefs.edit().putString("urls:"+key,org.json.JSONArray(next).toString()).apply()
                            stopPlayer();showHome();openSaved(key)
                        }
                    }
                    sheet.option("Back to profiles"){showHome()}
                }else Toast.makeText(this@MainActivity, "Page failed to load. Tap the dot for options.", Toast.LENGTH_LONG).show()
            }
        }
        webView.webChromeClient = object : WebChromeClient() {
            override fun onReceivedIcon(view:WebView,icon:android.graphics.Bitmap){
                val u=view.url?:return
                if(view!==webView||!validUrl(u))return
                val origin="https://"+URI(u).rawAuthority.lowercase()
                if(prefs.getStringSet("library",emptySet()).orEmpty().any {originOf(it)==origin})
                    SiteIcons.remember(this@MainActivity,origin,icon)
            }
            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (view == null || customView != null || activeProfile == null) { callback?.onCustomViewHidden(); return }
                pointer?.visibility=View.INVISIBLE
                customView = view
                syncDisplay()
                customViewCallback = callback
                root.addView(view, FrameLayout.LayoutParams(-1, -1))
                homeButton.visibility=View.GONE
                webView.visibility = View.GONE
                window.setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN, WindowManager.LayoutParams.FLAG_FULLSCREEN)
            }
            override fun onHideCustomView() { exitFullscreen() }
            override fun onCreateWindow(view: WebView?, isDialog: Boolean, isUserGesture: Boolean, resultMsg: android.os.Message?): Boolean {
                // Pop-up tabs/windows are intentionally disabled.
                return false
            }
        }
        page.addView(webView, FrameLayout.LayoutParams(-1,-1).apply {if(browser)topMargin=dp(44)})
        if(browser){
            val bar=LinearLayout(this).apply {gravity=Gravity.CENTER_VERTICAL;setBackgroundColor(shade("141414"))}
            address.apply {
                setSingleLine();setTextColor(Color.WHITE);textSize=13f;setSelectAllOnFocus(true)
                imeOptions=android.view.inputmethod.EditorInfo.IME_ACTION_GO
                setOnEditorActionListener {_,_,_->
                    val raw=text.toString().trim()
                    val link=if(raw.contains("://"))raw else "https://"+raw
                    if(validUrl(link)){webView.loadUrl(link);webView.requestFocus()}else error="Use HTTPS"
                    true
                }
            }
            bar.addView(address,LinearLayout.LayoutParams(0,-1,1f))
            bar.addView(label("Ad block on",13,"7BF2D4").apply {
                remoteFocus()
                setOnClickListener {
                    val on=!filtering.get()
                    filtering.set(on)
                    script?.remove();script=if(on)register() else null
                    text=if(on)"Ad block on" else "Ad block off"
                    setTextColor(if(on)shade("7BF2D4") else Color.LTGRAY)
                    webView.reload()
                }
            },dp(98),-1)
            page.addView(bar,-1,dp(44))
        }
        root.addView(page)
        homeButton=dot(root)
        installPointer()
        webView.loadUrl(profile.urls[urlIndex])
    }

    private fun exitFullscreen() {
        customView?.let { root.removeView(it) }
        pointer?.visibility=View.VISIBLE
        customView = null
        syncDisplay()
        val callback = customViewCallback
        customViewCallback = null
        callback?.onCustomViewHidden()
        if (::homeButton.isInitialized) homeButton.visibility = View.VISIBLE
        if (activeProfile != null) webView.visibility = View.VISIBLE
        window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
    }

    override fun onConfigurationChanged(newConfig:android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        if(activeProfile==null && player==null) showHome()
    }

    override fun onBackPressed() {
        if(player!=null){stopPlayer();return}
        if (customView != null) { exitFullscreen(); return }
        if (::webView.isInitialized && activeProfile != null && webView.canGoBack()) {
            val stack=webView.copyBackForwardList()
            val current=stack.currentIndex
            var target=current-1
            while(target>0&&stack.getItemAtIndex(target)?.url==stack.currentItem?.url)target--
            if(current>0){webView.stopLoading();webView.goBackOrForward(target-current)}
            else webView.goBack()
        }
        else if (activeProfile != null) showHome()
        else super.onBackPressed()
    }

    private fun validUrl(raw: String) = runCatching {
        val uri = URI(raw)
        uri.scheme.equals("https", true) && !uri.host.isNullOrBlank() && uri.userInfo == null && uri.host.contains(".")
    }.getOrDefault(false)

    private fun isAllowedMainFrame(raw: String): Boolean {
        if (!validUrl(raw)) return false
        val p = activeProfile ?: return false
        if(browsing)return true
        val host = try { URI(raw).host?.lowercase() ?: return false } catch (_: Exception) { return false }
        val approved = p.urls.mapNotNull {
            try { URI(it).host?.lowercase() } catch (_: Exception) { null }
        }
        fun domain(h:String)=runCatching {
            com.google.common.net.InternetDomainName.from(h).topPrivateDomain().toString()
        }.getOrDefault(h)
        fun siteName(domain:String):String {
            val label=domain.substringBefore('.')
            if(label.startsWith("xn--") || label.all { it.isDigit() })return ""
            return label.replaceFirst(Regex("^w{2,3}[0-9]+-?"),"").replace("-","")
        }
        val destination=domain(host)
        val target=siteName(destination)
        return approved.any {
            val source=domain(it)
            val name=siteName(source)
            source==destination || (name.isNotEmpty() && (target==name || (name.length>=4 && target.contains(name))))
        }
    }

    private fun isAdHost(host: String): Boolean {
        if (blockedHosts.any { host == it || host.endsWith(".$it") }) return true
        return listOf("adserver", "adsystem", "adservice", "popunder", "tracking")
            .any { host.contains(it) }
    }

    override fun onDestroy() {
        stopPlayer()

        closePage()
        root.removeCallbacks(pulseRing)
        thumbs.shutdownNow()
        super.onDestroy()
    }
}






