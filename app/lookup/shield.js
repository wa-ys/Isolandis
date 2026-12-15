(()=>{
 if(document.getElementById('isle-clean-style'))return
 const host=location.hostname
 const yt=/(^|\.)(youtube\.com|youtube-nocookie\.com)$/.test(host)
 const social=/(^|\.)(instagram|facebook|x|twitter)\.com$/.test(host)
 // Run only this self-contained player filter in the page world.
 function filterPlayer(){
  function clean(obj){
   if(obj&&typeof obj==='object'&&obj.videoDetails){
    delete obj.adPlacements
    delete obj.playerAds
    delete obj.adSlots
   }
   return obj
  }
  let initial=clean(window.ytInitialPlayerResponse)
  if(!Object.getOwnPropertyDescriptor(window,'ytInitialPlayerResponse')){
   Object.defineProperty(window,'ytInitialPlayerResponse',{configurable:true,enumerable:true,get:()=>initial,set:value=>{initial=clean(value)}})
  }
  const fetchPage=window.fetch
  window.fetch=async function(...args){
   const res=await Reflect.apply(fetchPage,this,args)
   if(!res.ok||!res.url.includes('/youtubei/v1/player')||!res.headers.get('content-type')?.includes('json'))return res
   try{
    const data=await res.clone().json()
    if(!data.videoDetails||!(data.adPlacements||data.adSlots||data.playerAds))return res
    const headers=new Headers(res.headers)
    headers.delete('content-length');headers.delete('content-encoding')
    const result=new Response(JSON.stringify(clean(data)),{status:res.status,statusText:res.statusText,headers})
    Object.defineProperty(result,'url',{value:res.url})
    return result
   }catch{return res}
  }
 }
 if(yt)try{
  if(typeof require==='function'&&typeof process!=='undefined'&&process.contextIsolated)require('electron').contextBridge.executeInMainWorld({func:filterPlayer})
  else filterPlayer()
 }catch{}
 function start(){
  if(document.getElementById('isle-clean-style'))return
  const style=document.createElement('style')
  style.id='isle-clean-style'
  style.textContent=`
   #a9-float,[data-shb="1"]:has(>iframe[src*="foxcalqued.cyou"]),ins.adsbygoogle,[data-ad-slot],[data-ad-unit],[data-ad-client],iframe[src*="doubleclick.net"],iframe[src*="googlesyndication.com"],[id^="google_ads_iframe"],.ad-banner,.sticky-ad,.video-ad-overlay,.jw-ad-overlay,.ad-container,.floating-ad,.ad-popup,.popup-ad,.hover-ad,.ad-interstitial,.ad-overlay,.ad-placement,.banner-ad,.advertisement,[data-testid="placementTracking"] [data-testid="promotedIndicator"]{display:none!important}
  `+(yt?`
   #cinematics,#cinematics-container,.ad-showing .ytp-progress-bar-container,.ad-showing .ytp-caption-window-container,.ad-showing .ytp-time-display{display:none!important}
   ytd-ad-slot-renderer,ytm-ad-slot-renderer,ytd-display-ad-renderer,ytd-promoted-sparkles-web-renderer,ytd-in-feed-ad-layout-renderer,ytd-promoted-video-renderer,ytm-promoted-video-renderer,ytd-promoted-sparkles-text-search-renderer,ytd-action-companion-ad-renderer,ytd-companion-slot-renderer,#masthead-ad,#player-ads,.ytp-ad-overlay-container,.ytp-ad-player-overlay-flyout-cta,.ytp-ad-action-interstitial,.ytp-ad-image-overlay,.ad-showing video,.ad-interrupting video{visibility:hidden!important}
   ytd-ad-slot-renderer,ytm-ad-slot-renderer,#masthead-ad,#player-ads{display:none!important}
  `:'')
  document.documentElement.append(style)
  if(!yt&&!social)return
  const muted=new WeakMap(),advanced=new WeakSet()
  function check(){
   if(yt){
    for(const p of document.querySelectorAll('#movie_player,.html5-video-player')){
     const v=p.querySelector('video')
     if(!p.matches('.ad-showing,.ad-interrupting')){
      if(v&&muted.has(v)){v.muted=muted.get(v);muted.delete(v)}
      continue
     }
     const skip=p.querySelector('button.ytp-skip-ad-button,button.ytp-ad-skip-button,.ytp-ad-skip-button-modern,.ytp-ad-skip-button-slot button')
     if(skip&&!skip.disabled&&skip.getClientRects().length&&getComputedStyle(skip).visibility==='visible'){skip.click();continue}
     if(!v)continue
     if(!muted.has(v))muted.set(v,v.muted)
     v.muted=true
     if(Number.isFinite(v.duration)&&v.duration>0&&v.seekable.length&&v.currentTime<v.duration-.1){
      // Let the last frames advance normally so the player receives its end event.
      try{if(!v.seeking&&v.currentTime<v.duration-.28)v.currentTime=Math.max(0,v.duration-.24)}catch{}
     }
    }
    for(const reel of document.querySelectorAll('ytd-reel-video-renderer[is-active],ytm-reel-item-renderer[is-active],yt-reel-item-view-model[is-active]')){
     if(!reel.querySelector('ytd-ad-slot-renderer,ytm-ad-slot-renderer,yt-ad-view-model,.ytp-ad-player-overlay-layout,.ad-showing,[aria-label="Sponsored"]'))continue
     const next=document.querySelector('#navigation-button-down button,button[aria-label="Next video"]')
     if(next&&!next.disabled&&!advanced.has(reel)){advanced.add(reel);next.click();setTimeout(()=>advanced.delete(reel),2000)}
    }
   }else{
    for(const post of document.querySelectorAll('article,[role="article"],[data-testid="cellInnerDiv"]')){
     const ad=post.querySelector('[data-testid="promotedIndicator"],a[href*="/ads/about"],a[href*="/ads/why"],[aria-label="Sponsored"],[aria-label="Promoted"]')||
      [...post.querySelectorAll('span')].some(n=>n.childElementCount===0&&/^(Sponsored|Promoted|Ad|Paid partnership)$/i.test(n.textContent.trim())&&!n.closest('[data-testid="tweetText"],[data-ad-preview="message"]'))
     if(ad){post.style.setProperty('display','none','important');post.dataset.isleHidden='1';post.querySelectorAll('video').forEach(v=>v.pause())}
     else if(post.dataset.isleHidden){post.style.removeProperty('display');delete post.dataset.isleHidden}
    }
   }
  }
  let timer
  function schedule(){if(!timer)timer=setTimeout(()=>{timer=null;check()},yt?100:450)}
  new MutationObserver(records=>{
   if(!yt||records.some(r=>r.type==='childList'||r.attributeName==='is-active'||r.target.matches('#movie_player,.html5-video-player,button')))schedule()
  }).observe(document.documentElement,{subtree:true,childList:true,attributeFilter:yt?['class','is-active','disabled']:['aria-label','href']})
  if(yt)for(const event of ['playing','loadedmetadata','durationchange'])document.addEventListener(event,schedule,true)
  check()
 }
 if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',start,{once:true})
 else start()
})();
