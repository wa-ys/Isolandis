;(()=>{
const box=document.querySelector('#shelf'),api=(op,data)=>send('media',{op,data})
let state,sort='date',timer,hls,gen=0
window.isle.listen(s=>state=s)
function el(tag,text,parent=box){
 const n=document.createElement(tag)
 if(text!=null)n.textContent=text
 parent.append(n);return n
}
function btn(title,fn,parent=box){
 const b=el('button',title,parent);b.onclick=fn;return b
}
function reset(){
 clearTimeout(timer);gen++
 hls?.destroy();hls=null
 const v=box.querySelector('video')
 if(v){v.pause();v.removeAttribute('src');v.load()}
 box.replaceChildren()
}
function show(title,kind=''){
 reset();box.className=kind
 if(!box.open){send('cover',true);box.showModal()}
 const head=el('div');head.className='line'
 el('h2',title,head)
 btn('✕',()=>box.close(),head).ariaLabel='Close'
 box.scrollTop=0
 return gen
}
box.onclose=()=>{reset();send('cover',false)}
function leave(action,url){box.close();send(action,url)}
function menu(){
 show('Quick controls','quick')
 const grid=el('div');grid.className='sgrid'
 for(const [icon,title,fn] of [
  ['⌂','Home',()=>leave('close')],['↶','Back',()=>leave('back')],['⟳','Reload',()=>leave('reload')],
  ['◫','Switch profile',profiles],['↓','Download',choices],['▷','My videos',()=>list()],['◷','History',()=>list(true)]
 ]){const b=btn(title,fn,grid);const i=document.createElement('strong');i.textContent=icon;b.prepend(i)}
}
function profiles(){
 show('Switch profile','quick')
 for(const p of state.sites)btn(p.name,()=>leave('open',p.url))
 btn('Manage on Home',()=>leave('close'))
}
async function choices(){
 const step=show('Download video')
 const info=el('p','Checking available formats…')
 const rows=await api('choices')
 if(gen!==step)return
 info.textContent=rows?.length?'Select a source you have permission to save.':'No supported video detected. Start playback and try again. Live, protected and split streams may be unavailable.'
 if(!rows?.length)return
 const title=el('input');title.placeholder='Video title (optional)';title.maxLength=140
 for(const r of rows)btn(r.label+' · '+(r.hls?'HLS':'Video')+' · '+r.host,async()=>{
   if(await api('add',{...r,title:title.value}))list()
 })
}
async function play(j){
 const step=show(j.title,'watch'),src=await api('play',j)
 if(step!==gen)return
 const v=el('video');v.controls=true;v.autoplay=true
 const fail=()=>{if(step===gen)el('p','This format could not be played on your device.')}
 v.onerror=fail
 btn('← My videos',()=>list())
 if(typeof src==='string'){v.src=src;return}
 if(!Array.isArray(src))return fail()
 if(!window.Hls)await new Promise((ok,no)=>{
   const s=el('script',null,document.head);s.src='../node_modules/hls.js/dist/hls.light.min.js';s.onload=ok;s.onerror=no
 })
 if(step!==gen)return
 const manifest=['#EXTM3U','#EXT-X-VERSION:3','#EXT-X-TARGETDURATION:'+Math.ceil(Math.max(...src)),...src.flatMap((d,i)=>['#EXTINF:'+d+',',i+'.ts']),'#EXT-X-ENDLIST'].join('\n')
 class Local extends Hls.DefaultConfig.loader{
   async load(ctx,cfg,cb){
     // Let the media element attach before reporting a cached manifest.
     await Promise.resolve()
     this.context=ctx
     const n=Number(ctx.url.split('/').pop().split('.')[0])
     const data=ctx.type==='manifest'?manifest:(await api('chunk',{id:j.id,n}))?.buffer
     if(gen!==step)return
     if(!data)return fail()
     this.stats.loading.start=this.stats.loading.first=this.stats.loading.end=performance.now()
     this.stats.loaded=this.stats.total=data.byteLength||data.length
     cb.onSuccess({url:ctx.url,data},this.stats,ctx,null)
   }
 }
 hls=new Hls({loader:Local,enableWorker:false,maxBufferLength:15})
 hls.on(Hls.Events.ERROR,(_,e)=>{if(e.fatal)fail()})

 hls.loadSource('https://offline.invalid/index.m3u8');hls.attachMedia(v)
}
function progress(j){
 return j.state+' · '+j.label+(j.state==='Ready'?'':j.total?' · '+Math.floor(100*j.done/j.total)+'%':' · '+Math.round(j.done/1048576)+' MB')
}
async function list(history=false){
 const step=show(history?'Watch history':'My videos'),data=await api('list')
 if(gen!==step)return
 const tabs=el('div');tabs.className='buttons'
 btn(history?'↓ My videos':'◷ History',()=>list(!history),tabs)
 if(history){
   btn(data.enabled?'Stop recording':'Enable history',async()=>{await api('history',!data.enabled);list(true)},tabs)
   btn('Clear history',async e=>{
     if(e.target.textContent!=='Confirm clear'){e.target.textContent='Confirm clear';return}
     await api('clear');list(true)
   },tabs)
   el('p',data.enabled?'Recording locally · Last 150 videos.':'History is off. Enable it to remember titles, sites, dates and page links on this device.')
 }else el('p','Saved on this device · Keep Isolandis open during transfers. Resume may restart if the server requires it.')
 const controls=el('div');controls.className='buttons'
 const entries=history?data.history:data.jobs
 for(const k of ['date','title','profile'])btn(k[0].toUpperCase()+k.slice(1),()=>{sort=k;list(history)},controls).className=k===sort?'primary':''
 entries.sort((a,b)=>sort==='date'?b.date-a.date:a[sort].localeCompare(b[sort]))
 if(!entries.length)el('p',history?'Nothing watched yet.':'Open a site, play a video, then choose Download from the floating dot.')
 const grid=el('div');grid.className='sgrid'
 const active=new Map()
 for(const j of entries){
   const card=el('div',null,grid)
   el('small',j.profile+'  ·  '+new Date(j.date).toLocaleDateString(),card)
   el('h3',j.title,card)
   if(history){el('p',j.url,card);btn('Open page ↗',()=>leave('open',j.url),card);continue}
   const p=el('p',progress(j),card)
   const action=async op=>{await api(op,{id:j.id});list()}
   if(j.state==='Ready')btn('▶ Play',()=>play(j),card).className='primary'
   else if(j.state==='Downloading'){active.set(j.id,p);btn('Pause',()=>action('pause'),card);continue}
   else btn(j.state==='Failed'?'Retry':'Resume',()=>action('resume'),card)
   btn('Delete',e=>{if(e.target.textContent==='Confirm')action('delete');else e.target.textContent='Confirm'},card)
 }
 async function update(){
   const fresh=await api('list')
   if(step!==gen)return
   for(const j of fresh.jobs)if(active.has(j.id)){
     if(j.state!=='Downloading')return list()
     active.get(j.id).textContent=progress(j)
   }
   timer=setTimeout(update,1000)
 }
 if(active.size)timer=setTimeout(update,700)
}
document.querySelector('#offline').onclick=()=>list()
window.isle.menu(menu)
})()
