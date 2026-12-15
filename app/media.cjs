const fs=require('node:fs'),path=require('node:path'),{randomUUID}=require('node:crypto')
const {pathToFileURL}=require('node:url')
const {address}=require('./policy.cjs')
const extractor=require('./extractor.cjs')
const mediaUrl=u=>address(u).href
function playlist(text,url){
 const lines=text.trim().split(/\r?\n/).map(x=>x.trim()).filter(Boolean)
 if(lines[0]!=='#EXTM3U'||lines.some(l=>/^#EXT-X-(KEY|SESSION-KEY|MAP|BYTERANGE|GAP|MEDIA:.*TYPE=AUDIO|DISCONTINUITY)/.test(l)))throw Error('Unsupported or protected stream')
 const resolve=s=>mediaUrl(new URL(s,url).href)
 const variants=[]
 lines.forEach((l,i)=>{
   if(l.startsWith('#EXT-X-STREAM-INF:'))variants.push({url:resolve(lines[i+1]),hls:true,label:(l.match(/RESOLUTION=\d+x(\d+)/)?.[1]||'')+'p · '+Math.round(Number(l.match(/BANDWIDTH=(\d+)/)?.[1]||0)/1000)+' kbps'})
 })
 if(variants.length)return {variants}
 if(!lines.includes('#EXT-X-ENDLIST'))throw Error('Live stream')
 const parts=lines.filter(l=>!l.startsWith('#')).map(resolve)
 const durations=lines.filter(l=>l.startsWith('#EXTINF:')).map(l=>parseFloat(l.slice(8)))
 if(!parts.length||parts.length!==durations.length||durations.some(d=>!(d>0&&d<3600)))throw Error('Bad playlist')
 return {parts,durations}
}
async function request(url,signal,headers={}){
 const r=await fetch(mediaUrl(url),{signal:AbortSignal.any([signal,AbortSignal.timeout(7200000)]),headers:{'accept-encoding':'identity',...headers},redirect:'error'})
 if(!r.ok||r.headers.get('content-encoding')&&!/^identity$/i.test(r.headers.get('content-encoding')))throw Error('Unavailable')
 return r
}
async function manifest(url,signal){
 const r=await request(url,signal)
 let text=''
 for await(const buf of r.body){text+=Buffer.from(buf).toString();if(text.length>2000000)throw Error()}
 return playlist(text,url)
}
function library(root){
 const db=path.join(root,'videos.json'),dir=path.join(root,'offline')
 fs.mkdirSync(dir,{recursive:true})
 let data={history:[],jobs:[],enabled:false}
 if(fs.existsSync(db))data=JSON.parse(fs.readFileSync(db))
 data.groups??=[]
 const save=()=>{fs.writeFileSync(db+'.tmp',JSON.stringify(data));fs.renameSync(db+'.tmp',db)}
 const running=new Map(),sources=new Map()
 const file=j=>path.join(dir,j.id+'.'+j.ext)
 const fragment=(j,n)=>path.join(dir,j.id+'-'+n+'.ts')
 for(const j of data.jobs)if(['Downloading','Queued'].includes(j.state))j.state='Paused'
 async function start(j){
   if(running.has(j.id)||j.state==='Ready')return false
   if(running.size>=2){j.state='Queued';save();return true}
   const ctrl=new AbortController(),signal=ctrl.signal
   running.set(j.id,ctrl);j.state='Downloading'
   try{
    save()
    if(Number.isInteger(j.height)){
      await extractor.transfer(j,file(j),signal)
    }else if(j.hls){
      const {parts,durations}=await manifest(j.url,signal)
      if(!parts||parts.length>15000)throw Error()
      if(j.durations&&JSON.stringify(durations)!==JSON.stringify(j.durations))throw Error()
      j.durations=durations;j.total=parts.length
      for(;j.done<parts.length;){
        const r=await request(parts[j.done],signal)
        const out=fragment(j,j.done)
        const fd=fs.openSync(out,'w')
        let n=0
        try{for await(const b of r.body){
          if(!n&&b[0]!==71)throw Error()
          n+=b.length;if(n>33554432)throw Error()
          fs.writeFileSync(fd,b)
        }}finally{fs.closeSync(fd)}
        if(!n||n%188)throw Error()
        j.done++;j.bytes=(j.bytes||0)+n;save()
      }
    }else{
      const out=file(j),pos=j.validator&&fs.existsSync(out)?fs.statSync(out).size:0
      const r=await request(j.url,signal,pos?{Range:'bytes='+pos+'-','If-Range':j.validator}:{})
      const type=r.headers.get('content-type')||''
      if(!/^(video\/(mp4|webm|x-m4v)|application\/octet-stream)/i.test(type))throw Error()
      const range=r.headers.get('content-range')?.match(/^bytes (\d+)-(\d+)\/(\d+)$/)
      if(r.status!==200&&(r.status!==206||!range||+range[1]!==pos))throw Error()
      j.done=r.status===206?pos:0
      j.total=r.status===206?+range[3]:Number(r.headers.get('content-length'))
      j.validator=r.headers.get('etag')?.match(/^".*"$/)?.[0]||r.headers.get('last-modified')
      const fd=fs.openSync(out,j.done?'a':'w')
      try{save();for await(const buf of r.body){fs.writeFileSync(fd,buf);j.done+=buf.length}}finally{fs.closeSync(fd)}
      if(!j.done||j.total&&j.done!==j.total)throw Error()
    }
    j.state='Ready';delete j.url;delete j.validator
   }catch{j.state=signal.aborted?'Paused':'Failed'}
   finally{running.delete(j.id);save()
     const next=data.jobs.findLast(row=>row.state==='Queued')
     if(next)void start(next)}
 }
 return {
  sources,
  progress(){
    if(!running.size)return null
    const sum=data.jobs.reduce((n,j)=>n+(running.has(j.id)&&j.total?Math.min(1,j.done/j.total):0),0)
    return Math.min(99,Math.floor(100*sum/running.size))
  },
  remember(entry){
    if(!data.enabled||!entry.url)return
    data.history=[entry,...data.history.filter(x=>x.url!==entry.url)].slice(0,150);save()
  },
  async control(op,v,entry){
    const j=data.jobs.find(x=>x.id===v?.id)
    switch(op){
     case 'rename':{
       const title=String(v.title||'').trim().slice(0,140)
       if(!title||j?.state!=='Ready')return false
       j.title=title;save();return true
     }
     case 'cover':{
       const group=data.groups.find(g=>g.id===v.id)
       return group?.cover?fs.promises.readFile(path.join(dir,group.id+'.jpg'),'base64').catch(()=>null):null
     }
     case 'saveGroup':{
       const name=String(v.name||'').trim().slice(0,64)
       const group=v.id?data.groups.find(g=>g.id===v.id):{id:randomUUID()}
       if(!group||!name||data.groups.some(g=>g!==group&&g.name.toLowerCase()===name.toLowerCase()))return false
       const ids=new Set(v.ids)
       if(v.cover){
         if(!/^data:image\/jpeg;base64,[A-Za-z0-9+/=]+$/.test(v.cover)||v.cover.length>600000)return false
         fs.writeFileSync(path.join(dir,group.id+'.jpg'),Buffer.from(v.cover.split(',')[1],'base64'))
         group.cover=true
       }
       group.name=name
       group.ids=data.jobs.filter(x=>x.state==='Ready'&&ids.has(x.id)).map(x=>x.id)
       if(!v.id)data.groups.push(group)
       save();return true
     }
     case 'removeGroup':{
       const group=data.groups.find(g=>g.id===v.id)
       if(!group)return false
       fs.rmSync(path.join(dir,group.id+'.jpg'),{force:true})
       data.groups=data.groups.filter(g=>g!==group);save();return true
     }
     case 'list':return {...data,jobs:data.jobs.map(({url,validator,durations,...row})=>row)}
     case 'history':data.enabled=!!v;save();return
     case 'clear':data.history=[];save();return
     case 'choices':{
       const page=entry?.page||entry?.url
       const yt=page&&/(^|\.)youtube\.com$/i.test(address(page).hostname)
       const result=[]
       for(const s of yt?[]:[...sources.values()].reverse().slice(0,12)){
        if(!s.hls)result.push(s)
        else try{
          const p=await manifest(s.url,AbortSignal.timeout(5000))
          result.push(...(p.variants||[s]))
        }catch{}
       }
       if(page&&(!result.length||result.some(s=>s.hls))){
         try{result.unshift(...await extractor.inspect(page))}
         catch(e){if(!result.length)return {error:e.message}}
       }
       return result.map(s=>({...s,host:address(s.url).hostname}))
     }
     case 'add':{
       const url=mediaUrl(v.url)
       const item={id:randomUUID(),profile:entry.profile,title:v.title.trim().slice(0,140)||entry.title,date:Date.now(),url,hls:!!v.hls,ext:/\.webm$/i.test(address(url).pathname)?'webm':'mp4',label:v.label,state:'Paused',done:0}
       if(Number.isInteger(v.height)&&v.height>=0&&v.height<=16384)item.height=v.height
       data.jobs.unshift(item);save();void start(item);return true
     }
     case 'resume':if(j)void start(j);return
     case 'pause':if(j?.state==='Queued'){j.state='Paused';save();return}running.get(v.id)?.abort();return
     case 'delete':
       if(!j||running.has(j.id))return false
       for(const f of fs.readdirSync(dir))if(f.startsWith(j.id))fs.unlinkSync(path.join(dir,f))
       for(const g of data.groups)g.ids=g.ids.filter(id=>id!==j.id)
       data.jobs=data.jobs.filter(x=>x!==j);save();return true
     case 'thumbnail':return j?.state==='Ready'&&!j.hls?pathToFileURL(file(j)).href:null
     case 'play':
       if(j?.state!=='Ready')return
       return j.hls?j.durations:pathToFileURL(file(j)).href
     case 'chunk':
       if(j?.state==='Ready'&&j.hls&&Number.isInteger(v.n)&&v.n>=0&&v.n<j.total)return fs.promises.readFile(fragment(j,v.n))
    }
  }
 }
}
module.exports={library,playlist}
