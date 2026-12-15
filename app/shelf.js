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
 if(action?.redirect){
   show('Website moved?','organize')
   el('p','This profile redirected to '+new URL(action.redirect).host+'. Open only if you trust this address.')
   btn('Open once',()=>leave('open',action.redirect))
   btn('Back to profiles',()=>leave('close'))
   return
 }
 if(action?.recovery){
   const p=state.sites.find(item=>item.id===action.recovery)
   if(!p)return send('cover',false)
   show('Connection failed','organize')
   el('p',new URL(action.failed).hostname+' could not be reached.'+(p.urls.length>1?' Retry or choose a new default for '+p.name+'.':' Check your connection and retry.'))
   btn('Retry',()=>leave('reload'))
   for(const site of p.urls)if(site!==action.failed)btn(site.slice(8),()=>leave('alternate',site))
   btn('Back to profiles',()=>leave('close'))
   return
 }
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
   if(await api('add',{...r,title:title.value}))list(false,null,true)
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
function site(j){
 return /^(?:(?:www|m)\.)?youtube(?:\.com)?$/i.test(j.profile)?'YouTube':j.profile
}
function editGroup(data,g,initial){
 const step=show(g?'Edit group':'New group')
 const name=el('input');name.placeholder='Group name';name.maxLength=64;name.value=g?.name||''
 const preview=el('img');preview.className='coverPreview';preview.hidden=true
 let cover
 if(g?.cover)api('cover',g).then(src=>{if(src&&!cover){preview.src='data:image/jpeg;base64,'+src;preview.hidden=false}})
 const upload=el('input');upload.type='file';upload.accept='image/*';upload.hidden=true
 btn('Choose cover image',()=>upload.click())
 const msg=el('p','Select saved videos. The originals stay in their site profiles.')
 const selected=new Set(g?.ids)
 if(initial)selected.add(initial)
 const pane=el('div');pane.className='groupItems'
 for(const j of data.jobs.filter(j=>j.state==='Ready')){
   const row=el('label',null,pane),check=el('input',null,row)
   check.type='checkbox';check.checked=selected.has(j.id)
   check.onchange=()=>check.checked?selected.add(j.id):selected.delete(j.id)
   row.append(j.title+' · '+j.profile)
 }
 const save=btn('Save group',async()=>{
   if(await api('saveGroup',{id:g?.id,name:name.value,ids:[...selected],cover}))list()
   else msg.textContent='Enter a unique group name.'
 });save.className='primary'
 upload.onchange=async()=>{
   const file=upload.files[0];if(!file)return
   save.disabled=true
   try{
     const bitmap=await createImageBitmap(file)
     const c=document.createElement('canvas');c.width=480;c.height=270
     const ratio=Math.max(480/bitmap.width,270/bitmap.height),w=bitmap.width*ratio,h=bitmap.height*ratio
     c.getContext('2d').drawImage(bitmap,(480-w)/2,(270-h)/2,w,h);bitmap.close()
     cover=c.toDataURL('image/jpeg',.85);preview.src=cover;preview.hidden=false
   }catch{msg.textContent='Choose a readable image.'}finally{save.disabled=false}
 }
 if(g)btn('Remove group',async e=>{
   if(e.target.textContent!=='Keep videos and remove group'){e.target.textContent='Keep videos and remove group';return}
   await api('removeGroup',g);list()
 })
 btn('Cancel',()=>list())
 name.focus()
}
async function list(history=false,group=null,queue=false,sitesOnly=false){
 const refresh=()=>list(history,group,queue,sitesOnly)
 const step=show(history?'Watch history':queue?'Transfers':group?.name||group||'Downloads',history?'downloads':queue?'downloads transfers':'downloads'),data=await api('list')
 if(gen!==step)return
 const tabs=el('div');tabs.className='buttons'
 let search
 if(history){
   btn('↓ Downloads',()=>list(),tabs)
   search=el('input',null,box);search.placeholder='Search history';search.type='search'
 }
 else{
   if(group||queue)btn('← Downloads',()=>list(),tabs)
   if(!queue&&!group){
     btn('+ New group',()=>editGroup(data),tabs).className='newGroup'
     btn(sitesOnly?'Library':'Sites',()=>list(false,null,false,!sitesOnly),tabs)
   }
   if(group?.id)btn('Edit group',()=>editGroup(data,group),tabs)
   if(!queue)btn('Transfers',()=>list(false,null,true),tabs)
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
 const controls=el('select',null,tabs);controls.ariaLabel='Sort downloads';controls.className='sortDownloads'
 controls.onchange=()=>{sort=controls.value;refresh()}
 const entries=history?data.history:data.jobs.filter(j=>queue?j.state!=='Ready':!group||(group.id?group.ids.includes(j.id):site(j)===group))
 for(const k of ['date','title','profile']){
   const opt=el('option','Sort by '+k,controls);opt.value=k;opt.selected=k===sort
 }
 entries.sort((a,b)=>sort==='date'?b.date-a.date:a[sort].localeCompare(b[sort]))
 if(!entries.length)el('p',history?'Nothing watched yet.':queue?'No pending transfers.':'Open a site, play a video, then choose Download from the floating dot.')
 const grid=el('div');grid.className=history?'sgrid':'downloadList'
 if(search)search.oninput=()=>{
   const q=search.value.trim().toLowerCase()
   for(const row of grid.children)row.hidden=row.classList.contains('sectionTitle')?!!q:(!q&&row.dataset.grouped==='yes')||!(row.textContent+' '+(row.dataset.titles||'')).toLowerCase().includes(q)
 }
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
         v.onloadedmetadata=()=>{if(Number.isFinite(v.duration)&&v.duration>0)v.currentTime=Math.min(60,v.duration*.1)}
         v.onseeked=()=>{clearTimeout(stop);canvas.getContext('2d').drawImage(v,0,0,320,180);canvas.classList.add('loaded');done()}
         v.onerror=()=>{clearTimeout(stop);done()};v.src=src
       })
       v.removeAttribute('src');v.load()
     }).catch(()=>{})
   }
 },{root:box})
 const active=new Map()
 const root=!history&&!group&&!queue
 const grouped=new Set(data.groups.flatMap(g=>g.ids))
 function heading(name){el('h3',name,grid).className='sectionTitle'}
 if(root&&!sitesOnly){
   if(data.groups.length)heading('My groups')
   for(const g of data.groups){
     const card=el('div',null,grid)
     const canvas=el('canvas',null,card);canvas.width=320;canvas.height=180
     const items=entries.filter(j=>g.ids.includes(j.id))
     if(g.cover)api('cover',{id:g.id}).then(src=>{
       if(!src||gen!==step)return
       const img=new Image();img.onload=()=>{canvas.getContext('2d').drawImage(img,0,0,320,180);canvas.classList.add('loaded')};img.src='data:image/jpeg;base64,'+src
     })
     else if(items.length){canvas.dataset.id=items[0].id;observer.observe(canvas)}
     const words=el('div',null,card);el('h3',g.name,words)
     const bytes=items.reduce((sum,j)=>sum+(j.bytes||(!j.hls&&j.done)||0),0)
     el('p',items.length+(items.length===1?' video':' videos')+(bytes?'  |  '+(bytes/1048576).toFixed(1)+' MB':''),words)
     card.dataset.titles=items.map(j=>j.title).join(' ')
     btn('Edit',()=>editGroup(data,g),card).className='quiet'
     btn('View  ›',()=>list(false,g),card).className='primary'
     card.onclick=e=>{if(!e.target.closest('button'))list(false,g)}
   }
 }
 if(root&&sitesOnly){
   const groups=Map.groupBy(entries,site)
   for(const [name,items] of groups){
     const card=el('div',null,grid)
     const canvas=el('canvas',null,card);canvas.width=320;canvas.height=180
     const first=items.find(j=>j.state==='Ready')
     if(first){canvas.dataset.id=first.id;observer.observe(canvas)}
     const words=el('div',null,card)
     el('h3',name,words)
     const count=items.filter(j=>j.state==='Ready').length
     el('p',count+' video'+(count===1?'':'s')+(items.length>count?' · '+(items.length-count)+' pending':''),words)
     const open=()=>list(false,name)
     btn('View  ›',open,card).className='primary'
     card.onclick=e=>{if(!e.target.closest('button'))open()}
     card.style.cursor='pointer'
     card.dataset.titles=items.map(j=>j.title).join(' ')
     for(const j of items)if(['Downloading','Queued'].includes(j.state))active.set(j.id,null)
   }
 }else {
 if(root&&entries.some(j=>!grouped.has(j.id)))heading('Videos')
 for(const j of entries){
   const card=el('div',null,grid)
   if(history){
     el('small',j.profile+'  ·  '+new Date(j.date).toLocaleDateString(),card)
     el('h3',j.title,card);el('p',j.url,card);btn('Open page ↗',()=>leave('open',j.url),card);continue
   }
   const canvas=el('canvas',null,card);canvas.width=320;canvas.height=180
   if(root&&grouped.has(j.id)){card.dataset.grouped='yes';card.hidden=true}
   if(j.state==='Ready'){
     canvas.dataset.id=j.id;observer.observe(canvas)
     const tile=btn('▶ Play',()=>play(j),card);tile.className='tilePlay'
     tile.ariaLabel='Play '+j.title
     tile.replaceChildren(canvas);card.prepend(tile)
   }
   const words=el('div',null,card)
   el('small',j.profile,words)
   el('h3',j.title.replace(/\.(mp4|webm|m4v)$/i,'')||j.title,words)
   const size=j.bytes||(!j.hls&&j.done)
   const p=el('p',j.state==='Ready'?[j.label,size?(size/1048576).toFixed(1)+' MB':'',new Date(j.date).toLocaleDateString()].filter(Boolean).join('  ·  '):progress(j),words)
   const action=async op=>{await api(op,{id:j.id});refresh()}
   if(j.state==='Ready'){
    const manage=btn('•••',()=>{
     show(j.title,'organize')
     el('p','Organize this video')
     btn('+ New group',()=>editGroup(data,null,j.id))
     for(const g of data.groups){
       const inside=g.ids.includes(j.id)
       btn((inside?'Remove from ':'Add to ')+g.name,async()=>{
         const ids=inside?g.ids.filter(id=>id!==j.id):[...g.ids,j.id]
         if(await api('saveGroup',{id:g.id,name:g.name,ids}))list(false,group?.id?{...group,ids:group.id===g.id?ids:group.ids}:group)
       })
     }
     btn('Rename',()=>{
     show('Rename video')
     const title=el('input');title.value=j.title;title.maxLength=140
     btn('Save title',async()=>{if(await api('rename',{id:j.id,title:title.value}))refresh()}).className='primary'
     btn('Cancel',refresh);title.select()
     })
     btn('Delete from device',e=>{if(e.target.textContent==='Confirm delete')action('delete');else e.target.textContent='Confirm delete'}).className='danger'
     btn('Cancel',refresh)
    },card)
    manage.className='manageVideo';manage.ariaLabel='Manage video';manage.title='Add to group, rename or delete'
    card.onclick=e=>{if(!e.target.closest('button'))play(j)}
    card.className='videoRow'
    continue
   }
   else if(['Queued','Downloading'].includes(j.state)){active.set(j.id,p);btn('Pause',()=>action('pause'),card);continue}
   else btn(j.state==='Failed'?'Retry':'Resume',()=>action('resume'),card)
   btn('Delete',e=>{if(e.target.textContent==='Confirm')action('delete');else e.target.textContent='Confirm'},card)
 }
 }
 if(queue)btn('Continue in background',()=>box.close()).className='findVideo'
 else if(!history)btn('Find something to download',()=>{if(!state.active)page('library');box.close()}).className='findVideo'
 async function update(){
   const fresh=await api('list')
   if(step!==gen)return
   for(const j of fresh.jobs)if(active.has(j.id)){
     if(!['Downloading','Queued'].includes(j.state))return refresh()
     const node=active.get(j.id)
     if(node)node.textContent=progress(j)
   }
   timer=setTimeout(update,1000)
 }
 if(active.size)timer=setTimeout(update,700)
}
document.querySelector('#offline').onclick=()=>list()
document.querySelector('#down').onclick=()=>{drawer.close();list()}
document.querySelector('#quickHistory').onclick=()=>list(true)
document.querySelector('#recent').onclick=()=>{drawer.close();list(true)}
document.querySelector('#transfers').onclick=()=>{drawer.close();list(false,null,true)}
window.isle.progress(pct=>document.querySelector('#offline').textContent='↓  Downloads'+(pct==null?'':' · '+pct+'%'))
window.isle.menu(menu)
})()
