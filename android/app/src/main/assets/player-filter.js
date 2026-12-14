(() => {
// Sandboxed remote preload. Nothing is exported to the web page.
const youtube=/(^|\.)(youtube\.com|youtube-nocookie\.com)$/.test(location.hostname)
function protect(){
  if(document.getElementById('isle-clean-style'))return
  const style=document.createElement('style')
  style.id='isle-clean-style'
  style.textContent='ins.adsbygoogle,[data-ad-slot],iframe[src*="doubleclick.net"],.ad-banner,.sticky-ad,.video-ad-overlay,.jw-ad-overlay{display:none!important}'+
    (youtube?'ytd-ad-slot-renderer,ytd-display-ad-renderer,ytd-promoted-sparkles-web-renderer,ytd-in-feed-ad-layout-renderer,ytd-promoted-video-renderer,#masthead-ad,#player-ads,.ytp-ad-overlay-container{display:none!important}':'')
  document.documentElement.append(style)
  if(!youtube)return
  // Only press visible player skip controls during an identified ad break.
  const check=()=>{
    const player=document.querySelector('#movie_player.ad-showing, .html5-video-player.ad-interrupting')
    const btn=player?.querySelector('button.ytp-skip-ad-button, button.ytp-ad-skip-button, .ytp-ad-skip-button-modern, .ytp-ad-skip-button-slot button')
    if(btn&&!btn.disabled&&btn.getClientRects().length&&getComputedStyle(btn).visibility==='visible')btn.click()
  }
  check()
  let last=0
  document.addEventListener('timeupdate',()=>{
    if(!document.hidden&&performance.now()-last>600){last=performance.now();check()}
  },true)
  document.addEventListener('playing',check,true)
  const player=document.querySelector('#movie_player')
  if(player)new MutationObserver(check).observe(player,{attributeFilter:['class']})
}
window.addEventListener('DOMContentLoaded',protect,{once:true})

if(document.readyState!=='loading')protect();
})();
