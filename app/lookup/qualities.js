(()=>{
 const url=new URL(location.href)
 const id=url.searchParams.get('v')||url.pathname.match(/^\/(?:shorts|embed)\/([\w-]+)/)?.[1]
 if(!id)return []
 const p=document.querySelector('#movie_player, .html5-video-player')
 let title=""
 const sizes=new Set()
 const levels={tiny:144,small:240,medium:360,large:480,hd720:720,hd1080:1080,hd1440:1440,hd2160:2160,hd2880:2880,highres:4320}
 try{
   if(p.getVideoData().video_id===id){
     title=p.getVideoData().title
     for(const key of p.getAvailableQualityLevels())if(Object.hasOwn(levels,key))sizes.add(levels[key])
   }
 }catch{}
 for(const response of [window.ytInitialPlayerResponse,(()=>{try{return p.getPlayerResponse()}catch{}})()]){
   if(response?.videoDetails?.videoId!==id)continue
   title=title||response.videoDetails.title
   for(const f of response.streamingData?.adaptiveFormats||[]){
     if(f.drmFamilies||f.drmTrackType)continue
     if(Number.isInteger(f.height)&&f.height>0&&f.height<=16384)sizes.add(f.height)
   }
 }
 return [String(title||'').slice(0,140),...[...sizes].sort((a,b)=>b-a).slice(0,20)]
})()
