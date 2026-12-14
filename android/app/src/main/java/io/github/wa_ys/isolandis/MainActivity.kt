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
    var urls: MutableList<String>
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
    private val playerFilter by lazy { assets.open("player-filter.js").bufferedReader().use { it.readText() } }
    private val videoAdPath = Regex("""(?:^|/)(?:vast|vmap|preroll|midroll|postroll|adtag|video-ads?|ima3|googima)(?:[._-](?:min|v?[0-9]+))?(?:[.](?:xml|json|js|php|mp4|m3u8))?(?:/|$)""",RegexOption.IGNORE_CASE)
    private val blockedHosts = setOf(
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

    private val avatars=intArrayOf(R.drawable.avatar0,R.drawable.avatar1,R.drawable.avatar2,
        R.drawable.avatar3,R.drawable.avatar4,R.drawable.avatar5)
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
        row(caption("Choose an avatar"),17)
        var choice=prefs.getInt("avatar:"+previous,3)
        val picker=LinearLayout(this)
        val titles=listOf("Cinema","Peaks","Museum","Cat","Planet","Robot")
        fun paint(){
            for(i in 0 until picker.childCount) picker.getChildAt(i).apply {
                isSelected=i==choice
                background=if(isFocused || isSelected)panel("143135","11282E",13).apply {
                    setStroke(dp(2),if(isFocused)Color.WHITE else shade("75EFCE"))
                } else null
            }
        }
        for(i in avatars.indices){
            picker.addView(ImageView(this).apply {
                setImageResource(avatars[i])
                contentDescription=titles[i]
                setPadding(dp(5),dp(5),dp(5),dp(5))
                isFocusable=true
                setOnClickListener {choice=i;paint()}
                setOnFocusChangeListener {_,_->paint()}
            },LinearLayout.LayoutParams(0,dp(((resources.configuration.screenWidthDp-72)/6).coerceIn(44,60)),1f))
        }
        paint()
        row(picker,8)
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
        val name=input("Profile name","Optional",previous?.let {nickname(it)}.orEmpty(),false)
        val site=input("Website address","https://example.com",previous.orEmpty(),true)
        row(caption("Only the main address is saved.").apply {setTextColor(shade("92AAB9"))},8)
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
                    prefs.edit().putStringSet("library",saved-previous).remove("title:"+previous).remove("avatar:"+previous).apply()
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
            if(origin!=previous && origin in saved){site.error="Already saved";return@setOnClickListener}
            val edit=prefs.edit()
            if(previous!=null){
                saved.remove(previous)
                edit.remove("title:"+previous).remove("avatar:"+previous)
            }
            val title=name.text.toString().trim().take(36).ifBlank {URI(origin).rawAuthority}
            edit.putStringSet("library",saved+origin).putString("title:"+origin,title)
                .putInt("avatar:"+origin,choice).apply()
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
    private fun dot(parent:FrameLayout):TextView{
        val b=label("",14).apply {
            contentDescription="Quick controls"
            background=android.graphics.drawable.LayerDrawable(arrayOf("B5243945","C081959E","F4FFFFFF").map {
                panel(it,it,24)
            }.toTypedArray()).apply {
                setLayerInset(1,dp(6),dp(6),dp(6),dp(6))
                setLayerInset(2,dp(11),dp(11),dp(11),dp(11))
            }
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
    private fun quick(){
        val sheet=Sheet("Quick controls")
        val items=listOf<Pair<String,()->Unit>>(
            "⌂\nHome" to {stopPlayer();showHome()},
            "↶\nBack" to {onBackPressed()},
            "⟳\nReload" to {if(player!=null){player?.seekTo(0);player?.prepare();player?.play()}else webView.reload()},
            "◫\nSwitch profile" to {switchSite()},
            "↓\nDownload" to {chooseVideo()},
            "▷\nMy videos" to {library()},
            "◷\nHistory" to {library(true)}
        )
        for(group in items.chunked(3)){
            val row=LinearLayout(this)
            for((s,fn) in group)row.addView(action(s){sheet.dialog.dismiss();fn()}.apply {
                text=android.text.SpannableString(s).apply {setSpan(android.text.style.RelativeSizeSpan(2f),0,1,33)}
            },LinearLayout.LayoutParams(0,-1,1f).apply {setMargins(dp(3),0,dp(3),0)})
            sheet.add(row,dp(90))
        }
    }
    private fun launchPage(u:String){
        stopPlayer();showHome()
        openProfile(SiteProfile(nickname(u),mutableListOf(u)),0)
    }
    private fun switchSite(){
        val s=Sheet("Switch profile")
        prefs.getStringSet("library",emptySet()).orEmpty().sorted().forEach {url->s.option(nickname(url)){launchPage(url)}}
        s.option("Manage on Home"){stopPlayer();showHome()}
    }
    private fun chooseVideo(){
        val s=Sheet("Download video")
        val info=s.note("Looking for available formats…")
        val title=pageName()
        val profile=siteName()
        val videoHeight=player?.videoSize?.height?:0
        fun load(){
            val list=nativeLink?.let {listOf(Source(it,if(videoHeight>0)"${videoHeight}p" else "Original"))}?:sources.values.toList().asReversed()
            vault.choices(list){rows->runOnUiThread{
                if(!s.dialog.isShowing||isDestroyed)return@runOnUiThread
                info.text=if(rows.isEmpty())"No supported video found. Start playback and try again. Live, protected and split streams may be unavailable." else "Choose a source you have permission to save."
                if(rows.isEmpty())return@runOnUiThread
                val field=EditText(this).apply {
                    setSingleLine();setText(title);setTextColor(Color.WHITE);textSize=16f
                    background=panel("091922","0B1720",14);setPadding(dp(12),0,dp(12),0)
                }
                s.add(field,dp(54))
                rows.take(32).forEach {r->
                    s.option(r.label+"  ·  "+(if(r.stream)"HLS" else "Video")+"\n"+android.net.Uri.parse(r.url).host){
                        vault.add(r,field.text.toString().trim().ifEmpty {title},profile);library()
                    }
                }
            }}
        }
        if(nativeLink!=null)load() else webView.evaluateJavascript("""Array.from(document.querySelectorAll('video,video source')).slice(0,20).map(v=>[v.currentSrc||v.src,v.videoHeight?v.videoHeight+'p':v.getAttribute('label')||'Original'])"""){json->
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
    private fun library(history:Boolean=false){
        val s=Sheet(if(history)"Watch history" else "My videos")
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

    private fun showHome() {
        sources.clear();lastHistory=""
        closePage()
        root.removeAllViews()
        val scroll=ScrollView(this).apply {isFillViewport=true;setBackgroundColor(shade("09131C"))}
        val col=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            val side=if(television) dp(54) else dp(21)
            setPadding(side,dp(22),side,dp(30))
        }
        val head=LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL }
        head.addView(ImageView(this).apply {setImageResource(R.drawable.brand)},dp(38),dp(38))
        head.addView(label("  Isolandis",22))
        head.addView(View(this),LinearLayout.LayoutParams(0,1,1f))
        head.addView(action("↓  Videos"){library()},dp(102),dp(46))
        col.addView(head)
        val art=ImageView(this).apply {
            setImageResource(R.drawable.coast)
            scaleType=ImageView.ScaleType.CENTER_CROP
            background=panel("142533","142533",19)
            clipToOutline=true
        }
        col.addView(art,LinearLayout.LayoutParams(-1,dp(if(television) 86 else 108)).apply {setMargins(0,dp(15),0,dp(14))})
        col.addView(label("Your space to watch.",26).apply { gravity=Gravity.START })
        col.addView(label("Enter an HTTPS address to start a new visit.",14,"B1C4D0").apply {gravity=Gravity.START;setPadding(0,dp(4),0,dp(12))})
        val field=EditText(this).apply {
            setSingleLine()
            hint="Website address"
            setHintTextColor(shade("9CAFB9"))
            setTextColor(Color.WHITE)
            textSize=16f
            inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
            imeOptions=android.view.inputmethod.EditorInfo.IME_ACTION_GO
            background=panel("12232F","0F202C",13)
            setPadding(dp(15),0,dp(15),0)
            remoteFocus()
        }
        col.addView(field,-1,dp(54))
        val remember=CheckBox(this).apply { text="Save site address";setTextColor(shade("C7D9E3"));remoteFocus() }
        col.addView(remember,-1,dp(48))
        val go=label("Open site  ↗",17,"092E2D").apply{
            background=panel("85F7DD","57D7C7",14)
            isFocusable=true
            setOnFocusChangeListener { _,focused ->
                background=panel("85F7DD","57D7C7",14).apply { if(focused)setStroke(dp(4),Color.WHITE) }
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
                openProfile(SiteProfile(uri.host,mutableListOf(link)),0)
            }
        }
        col.addView(go,-1,dp(52))
        field.setOnEditorActionListener { _,action,_ ->
            if(action==android.view.inputmethod.EditorInfo.IME_ACTION_GO){go.performClick();true}else false
        }
        val saved=prefs.getStringSet("library",emptySet()).orEmpty().sortedBy{nickname(it).lowercase()}
        if(saved.isEmpty())managing=false
        val titleRow=LinearLayout(this).apply {gravity=Gravity.CENTER_VERTICAL}
        titleRow.addView(label("Site profiles",19).apply {gravity=Gravity.START},LinearLayout.LayoutParams(0,-2,1f))
        if(saved.isNotEmpty()) titleRow.addView(label(if(managing)"Done" else "Manage",14,"77EED7").apply {
            remoteFocus()
            setOnClickListener {managing=!managing;showHome()}
        },dp(82),dp(45))
        col.addView(titleRow,-1,dp(56))
        val columns=if(television)6 else (resources.configuration.screenWidthDp/114).coerceIn(3,6)
        val size=if(television)dp(82) else dp(70)
        (saved+"").chunked(columns).forEach { group->
            val row=LinearLayout(this)
            repeat(columns){i->
                val url=group.getOrNull(i)
                val tile=LinearLayout(this).apply{
                    orientation=LinearLayout.VERTICAL
                    gravity=Gravity.CENTER
                    if(url!=null){
                        remoteFocus()
                        if(url.isEmpty()){
                            addView(label("+",32,"77EED7").apply{background=panel("183744","102735",16)},size,size)
                            setOnClickListener {editSite()}
                        }else{
                            addView(ImageView(this@MainActivity).apply{
                                setImageResource(avatars[prefs.getInt("avatar:"+url,3)])
                            },size,size)
                            setOnClickListener {if(managing)editSite(url) else openProfile(SiteProfile(nickname(url),mutableListOf(url)),0)}
                            setOnLongClickListener {editSite(url);true}
                        }
                        val text=if(url.isEmpty())"Add profile" else (if(managing)"Edit · " else "")+nickname(url)
                        addView(label(text,if(television)15 else 12).apply{
                            setPadding(dp(1),dp(6),dp(1),0)
                            maxLines=1
                            ellipsize=android.text.TextUtils.TruncateAt.END
                        })
                    }
                }
                row.addView(tile,LinearLayout.LayoutParams(0,size+dp(42),1f))
            }
            col.addView(row)
        }
        if(saved.isEmpty()){
            col.addView(label("Add YouTube, Blender & Internet Archive",13,"77EED7").apply{
                remoteFocus()
                setOnClickListener {
                    val edit=prefs.edit()
                    val examples=listOf("www.youtube.com" to "YouTube","www.blender.org" to "Blender","archive.org" to "Internet Archive")
                    examples.forEachIndexed { i,(address,title)->
                        edit.putString("title:https://"+address,title).putInt("avatar:https://"+address,i)
                    }
                    edit.putStringSet("library",examples.map{"https://"+it.first}.toSet()).apply()
                    showHome()
                }
            },-1,dp(48))
        }
        scroll.addView(col)
        root.addView(scroll)
        if(television)field.requestFocusFromTouch()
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

    private fun openProfile(profile: SiteProfile, index: Int) {
        if (activeProfile != null) return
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
        if(androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.DOCUMENT_START_SCRIPT)){
            androidx.webkit.WebViewCompat.addDocumentStartJavaScript(webView,playerFilter,setOf("*"))
        }
        webView.settings.domStorageEnabled = visit!=null
        webView.settings.mediaPlaybackRequiresUserGesture = false
        webView.settings.javaScriptCanOpenWindowsAutomatically = false
        webView.settings.setSupportMultipleWindows(true)
        webView.setDownloadListener { _,_,_,_,_-> Unit }
        webView.settings.loadsImagesAutomatically = true
        webView.settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        webView.setBackgroundColor(Color.BLACK)
        webView.webViewClient = object : WebViewClient() {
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
                if (!request.isForMainFrame && videoAdPath.containsMatchIn(u.path.orEmpty())) {
                    if (u.path.orEmpty().endsWith(".js",true)) {
                        return WebResourceResponse("application/javascript","UTF-8",204,"No Content",emptyMap(),null)
                    }
                    return WebResourceResponse("application/xml","UTF-8",
                        "<VAST version=\"3.0\"></VAST>".byteInputStream())
                }
                if (isAdHost(host) || blockedMarkers.any { full.contains(it) }) {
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
                return true
            }

            override fun onPageStarted(view:WebView,url:String,icon:android.graphics.Bitmap?){
                if(view===webView){sources.clear();lastHistory=""}
            }
            override fun onPageCommitVisible(view:WebView,url:String) {
                if(view===webView && activeProfile!=null) view.evaluateJavascript(playerFilter+"\n"+bannerFilter,null)
            }
            override fun onPageFinished(view:WebView,url:String) {
                if(view===webView && activeProfile!=null) view.evaluateJavascript(bannerFilter,null)
            }
            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                if (request?.isForMainFrame == true) {
                    Toast.makeText(this@MainActivity, "Page failed to load. Tap the dot for options.", Toast.LENGTH_LONG).show()
                }
            }
        }
        webView.webChromeClient = object : WebChromeClient() {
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
        page.addView(webView, FrameLayout.LayoutParams(-1,-1))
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
        if (::webView.isInitialized && activeProfile != null && webView.canGoBack()) webView.goBack()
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
        val host = try { URI(raw).host?.lowercase() ?: return false } catch (_: Exception) { return false }
        val approved = p.urls.mapNotNull {
            try { URI(it).host?.lowercase() } catch (_: Exception) { null }
        }
        fun domain(h:String)=runCatching {
            com.google.common.net.InternetDomainName.from(h).topPrivateDomain().toString()
        }.getOrDefault(h)
        return approved.any { domain(it)==domain(host) }
    }

    private fun isAdHost(host: String): Boolean {
        if (blockedHosts.any { host == it || host.endsWith(".$it") }) return true
        return listOf("adserver", "adsystem", "adservice", "popunder", "tracking")
            .any { host.contains(it) }
    }

    override fun onDestroy() {
        stopPlayer()

        closePage()
        super.onDestroy()
    }
}






