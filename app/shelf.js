;(()=>{
const box=document.querySelector('#shelf'),api=(op,data)=>send('media',{op,data})
let observer,state,sort='date',timer,hls,gen=0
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
 observer?.disconnect();clearTimeout(timer);gen++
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
function menu(action){
 if(action==='profiles')return profiles()
 if(action==='videos')return list()
 if(action==='history')return list(true)
 if(action==='download')return choices()
 send('cover',false);send(action)
}
function profiles(){
 show('Switch profile','quick')
 for(const p of state.sites)btn(p.name,()=>leave('open',{id:p.id}))
 btn('Manage on Home',()=>leave('close'))
}
async function choices(){
 const step=show('Download video')
 const info=el('p','Checking available formats…')
 const rows=await api('choices')
 if(gen!==step)return
 info.textContent=rows?.length?'Select a source you have permission to save.':(rows?.error||'Start a video on this page and try again.')
 if(!rows?.length){btn("Try again",choices);return}
 const title=el('input');title.value=rows[0].name||'';title.placeholder='Video title (optional)';title.maxLength=140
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
 if(j.state==='Downloading'&&j.height!=null&&!j.total)return 'Preparing…'
 return j.state+' · '+j.label+(j.state==='Ready'?'':j.total?' · '+Math.floor(100*j.done/j.total)+'%':' · '+Math.round(j.done/1048576)+' MB')
}
async function list(history=false){
 const step=show(history?'Watch history':'Downloads',history?'':'downloads'),data=await api('list')
 if(gen!==step)return
 const tabs=el('div');tabs.className='buttons'
 let search
 if(history)btn('↓ Downloads',()=>list(),tabs)
 else{
   search=el('input',null,tabs);search.placeholder='Search downloads';search.type='search'
   const footer=el('div');footer.className='downNav'
   btn('⌂  Home',()=>{page('library');leave('close')},footer)
   btn('◷ History',()=>list(true),footer)
   btn('↓ Downloads',()=>list(),footer)
 }
 if(history){
   btn(data.enabled?'Stop recording':'Enable history',async()=>{await api('history',!data.enabled);list(true)},tabs)
   btn('Clear history',async e=>{
     if(e.target.textContent!=='Confirm clear'){e.target.textContent='Confirm clear';return}
     await api('clear');list(true)
   },tabs)
   el('p',data.enabled?'Recording locally · Last 150 videos.':'History is off. Enable it to remember titles, sites, dates and page links on this device.')
 }
 const controls=el('div');controls.className='buttons'
 const entries=history?data.history:data.jobs
 for(const k of ['date','title','profile'])btn(k[0].toUpperCase()+k.slice(1),()=>{sort=k;list(history)},controls).className=k===sort?'primary':''
 entries.sort((a,b)=>sort==='date'?b.date-a.date:a[sort].localeCompare(b[sort]))
 if(!entries.length)el('p',history?'Nothing watched yet.':'Open a site, play a video, then choose Download from the floating dot.')
 const grid=el('div');grid.className=history?'sgrid':'downloadList'
 if(search)search.oninput=()=>{for(const row of grid.children)row.hidden=!row.textContent.toLowerCase().includes(search.value.trim().toLowerCase())}
 let chain=Promise.resolve()
 observer=new IntersectionObserver(events=>{
   for(const entry of events)if(entry.isIntersecting){
     const canvas=entry.target
     observer.unobserve(canvas)
     chain=chain.then(async()=>{
       if(step!==gen)return
       const src=await api('thumbnail',{id:canvas.dataset.id})
       if(!src||step!==gen)return
       const v=document.createElement('video');v.muted=true;v.preload='auto'
       await new Promise(done=>{
         const stop=setTimeout(done,4000)
         v.onloadeddata=()=>{clearTimeout(stop);canvas.getContext('2d').drawImage(v,0,0,320,180);done()}
         v.onerror=()=>{clearTimeout(stop);done()};v.src=src+'#t=1'
       })
       v.removeAttribute('src');v.load()
     }).catch(()=>{})
   }
 },{root:box})
 const active=new Map()
 for(const j of entries){
   const card=el('div',null,grid)
   if(history){
     el('small',j.profile+'  ·  '+new Date(j.date).toLocaleDateString(),card)
     el('h3',j.title,card);el('p',j.url,card);btn('Open page ↗',()=>leave('open',j.url),card);continue
   }
   const canvas=el('canvas',null,card);canvas.width=320;canvas.height=180
   if(j.state==='Ready'){canvas.dataset.id=j.id;observer.observe(canvas);canvas.onclick=()=>play(j)}
   const words=el('div',null,card)
   el('small',j.profile,words)
   el('h3',j.title.replace(/\.(mp4|webm|m4v)$/i,'')||j.title,words)
   const size=j.bytes||(!j.hls&&j.done)
   const p=el('p',j.state==='Ready'?[j.label,size?(size/1048576).toFixed(1)+' MB':'',new Date(j.date).toLocaleDateString()].filter(Boolean).join('  ·  '):progress(j),words)
   const action=async op=>{await api(op,{id:j.id});list()}
   if(j.state==='Ready')btn('▶ Play',()=>play(j),card).className='primary'
   else if(j.state==='Downloading'){active.set(j.id,p);btn('Pause',()=>action('pause'),card);continue}
   else btn(j.state==='Failed'?'Retry':'Resume',()=>action('resume'),card)
   btn('Delete',e=>{if(e.target.textContent==='Confirm')action('delete');else e.target.textContent='Confirm'},card)
 }
 if(!history)btn('Find something to download',()=>{if(!state.active)page('library');box.close()}).className='findVideo'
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
document.querySelector('#down').onclick=()=>{drawer.close();list()}
document.querySelector('#recent').onclick=()=>{drawer.close();list(true)}
window.isle.menu(menu)
})()
