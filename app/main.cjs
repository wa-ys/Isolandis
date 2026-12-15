const {app,BrowserWindow,WebContentsView,session,ipcMain}=require('electron')
const path=require('node:path'),fs=require('node:fs'),{randomUUID}=require('node:crypto')
const {address,makeEngine,decide,sameSite}=require('./policy.cjs')
app.enableSandbox()
// Prefer smaller JS heaps without changing video resolution or decode settings.
app.commandLine.appendSwitch('js-flags','--optimize-for-size')
app.setName('Isolandis')
const file=name=>path.join(app.getPath('userData'),name)
const read=(name,fallback)=>{try{return fs.readFileSync(file(name),'utf8')}catch{return fallback}}
let win,guest,engine,sites=[],counter,first,current,problem='',enabled=true,expanded=false
const iconFor=require('./icons.cjs')
const imports=require('./import.cjs')
let browser=false,currentProfile
function profile(obj){
  const u=address(typeof obj==='string'?obj:obj.url)
  const id=obj.id||randomUUID()
  const urls=Array.isArray(obj.urls)&&obj.urls.length?obj.urls.map(imports.normalize):[u.origin]
  const selected=urls.includes(obj.selected)?obj.selected:urls[0]
  return {url:address(selected).origin,urls,selected,name:String(obj.name||'').trim().slice(0,64)||u.host.replace(/^www\./,''),id}
}
function report(){
  if(!win||win.isDestroyed())return
  win.webContents.send('state',{browser,sites,active:!!guest,current,counter,problem,enabled,expanded,extended:fs.existsSync(file('lists.txt'))})
}
let media,orb,pos,covered=false,menuOpen=false
function place(){
 if(!orb)return
 const [w,h]=win.getContentSize()
 if(menuOpen){orb.setBounds({x:0,y:0,width:w,height:h});return}
 pos??={x:w-72,y:h-78}
 pos.x=Math.round(Math.max(0,Math.min(w-48,pos.x)))
 pos.y=Math.round(Math.max(expanded?0:36,Math.min(h-48,pos.y)))
 orb.setBounds({...pos,width:48,height:48})
}
function cover(value){
 covered=value
 guest?.setVisible(!value)
 orb?.setVisible(!value&&!expanded&&!win.isFullScreen())
 if(value)win.webContents.focus()
 else guest?.webContents.focus()
}
function entry(){
 const u=address(current),base=address(first)
 u.hash=''
 for(const key of [...u.searchParams.keys()])if(!['v','id','episode','ep','season'].includes(key))u.searchParams.delete(key)
 return {url:u.href,profile:currentProfile?.name||sites.find(s=>s.url===base.origin)?.name||base.hostname,title:((guest.webContents.getTitle()||'').replace(/^https?:.*$/,'')||u.pathname.split('/').pop()||u.hostname).slice(0,140),date:Date.now()}
}
function found(url,label='Original',hls=false){
 try{
  const u=address(url)
  if(media.sources.size<48)media.sources.set(url,{url:u.href,label,hls:hls||/\.m3u8$/i.test(u.pathname)})
 }catch{}
}
function fit(){
 orb?.setVisible(!covered&&!expanded&&!win.isFullScreen())
 place()
  if(!guest)return
  const [width,height]=win.getContentSize(),y=expanded?0:36
  guest.setBounds({x:0,y,width,height:Math.max(0,height-y)})
}
let ticker,quitting=false
function tick(){
  const pct=media.progress()
  win?.setProgressBar(pct==null?-1:pct/100)
  orb?.webContents.send('transfer',pct)
  win?.webContents.send('transfer',pct)
  ticker=pct==null?null:setTimeout(tick,500)
}
function back(){
  if(!guest)return
  const wc=guest.webContents,h=wc.navigationHistory
  let index=h.getActiveIndex()
  if(index<=0){closeSite();return}
  const url=h.getEntryAtIndex(index)?.url
  // Player iframes can append history entries without changing the main URL.
  while(index>0&&h.getEntryAtIndex(index-1)?.url===url)index--
  if(index>0){wc.stop();h.goToIndex(index-1)}
  else closeSite()
}
function closeSite(){
  if(!guest)return
  const view=guest,s=view.webContents.session
  if(orb){win.contentView.removeChildView(orb);orb.webContents.close();orb=null}
  covered=false;menuOpen=false;media.sources.clear()
  s.webRequest.onCompleted(null)
  guest=null
  win.contentView.removeChildView(view)
  view.webContents.close({waitForBeforeUnload:false})
  s.webRequest.onBeforeRequest(null)
  s.clearCache().catch(()=>{})
  s.closeAllConnections().catch(()=>{})
  s.clearStorageData().catch(()=>{})
  current='';expanded=false;problem=''
  if(win.isFullScreen())win.setFullScreen(false)
  report()
}
function configureShield(ses){
  if(ses.shieldId)ses.unregisterPreloadScript(ses.shieldId)
  ses.shieldId=enabled?ses.registerPreloadScript({type:'frame',filePath:path.join(__dirname,'lookup','shield.js')}):null
}
function chooseAlternative(selected){
  if(!guest||!currentProfile?.urls.includes(selected))return
  currentProfile.selected=selected
  currentProfile.url=address(selected).origin
  fs.writeFileSync(file('library.json'),JSON.stringify(sites))
  openSite({id:currentProfile.id})
}
function openSite(raw,browse=false){
  currentProfile=typeof raw==='object'?sites.find(p=>p.id===raw.id):null
  const url=address(currentProfile?.selected||raw).href
  engine??=makeEngine(read('lists.txt',''))
  closeSite()
  counter={popup:0,request:0,redirect:0}
  browser=browse;first=current=url;enabled=true;problem=''
  const ses=session.fromPartition('isle-'+randomUUID(),{cache:true})
  configureShield(ses)
  ses.setPermissionCheckHandler((wc,p)=>wc===guest?.webContents&&p==='fullscreen')
  ses.setPermissionRequestHandler((wc,p,cb)=>cb(wc===guest?.webContents&&p==='fullscreen'))
  ses.setDevicePermissionHandler(()=>false)
  ses.setDisplayMediaRequestHandler((_,cb)=>cb({}))
  ses.on('will-download',e=>e.preventDefault())
  const view=new WebContentsView({webPreferences:{
    session:ses,sandbox:true,contextIsolation:true,nodeIntegration:false,webSecurity:true,
    webviewTag:false,navigateOnDragDrop:false
  }})
  guest=view
  const wc=view.webContents
  let learned=false
  wc.on('page-favicon-updated',(_,urls)=>{
    if(learned||view!==guest||!urls.length)return
    const origin=address(url).origin
    if(!sites.some(p=>p.url===origin))return
    const src=urls.find(x=>x.startsWith('https:'))
    if(src){learned=true;void iconFor(app.getPath('userData'),origin,src)}
  })
  ses.webRequest.onCompleted(req=>{
    if(guest!==view||req.statusCode>=400)return
    const type=Object.entries(req.responseHeaders||{}).find(([k])=>k.toLowerCase()==='content-type')?.[1]?.[0]||''
    if(/\.(mp4|m4v|webm|m3u8)(\?|$)/i.test(req.url)||/^video\/(mp4|webm)|mpegurl/i.test(type))found(req.url,'Original',/mpegurl/i.test(type))
  })
  wc.on('did-start-navigation',(_,details)=>{if(guest===view&&details.isMainFrame)media.sources.clear()})
  wc.on('did-navigate-in-page',(_,target,main)=>{if(guest===view&&main){current=target;report()}})
  wc.on('media-started-playing',()=>{if(guest===view)try{media.remember(entry())}catch{}})
  let pending
  const count=k=>{
    if(guest!==view)return
    counter[k]++
    pending??=setTimeout(()=>{pending=null;if(guest===view)report()},180)
  }
  wc.setWindowOpenHandler(()=>{count('popup');return {action:'deny'}})
  wc.on('will-attach-webview',e=>e.preventDefault())
  const approved=currentProfile?.urls||[url]
  const allowed=target=>browser?sameSite(target,target):approved.some(source=>sameSite(source,target))
  let landed=false,offered=false
  wc.on('will-navigate',(e,target)=>{if(!allowed(target)){e.preventDefault();count('redirect')}})
  wc.on('did-navigate',()=>{landed=true})
  ses.webRequest.onBeforeRequest((req,cb)=>{
    let reason=''
    try{
      if(req.resourceType==='mainFrame'){
        if(!allowed(req.url)){
          reason='redirect'
          if(!landed&&!offered&&!covered&&guest===view&&req.method==='GET'&&req.url.startsWith('https:')&&
             !decide(url,{url:req.url,resourceType:'script'},engine)){
            const destination=address(req.url)
            offered=true
            cover(true)
            win.webContents.send('menu',{redirect:destination.href})
          }
        }
      }else reason=decide(browser?current:url,req,engine)
    }catch{reason='request'}
    if(reason==='request'&&!enabled&&req.url.startsWith('https://'))reason=''
    cb({cancel:!!reason})
    if(reason)count(reason)
  })
  wc.on('did-navigate',(_,target)=>{if(guest===view){current=target;problem='';report()}})
  wc.on('did-fail-load',(_,code,desc,failedUrl,main)=>{
    if(guest!==view||!main||code===-3)return
    problem=code===-20?'Redirect blocked · Check the destination before continuing':code===-101?'Connection reset · Retry or choose another site':'Cannot load this page · '+desc
    report()
    if([-101,-102,-105,-118,-7].includes(code)&&!covered&&currentProfile?.urls.length>0){
      cover(true)
      win.webContents.send('menu',{recovery:currentProfile.id,failed:currentProfile.selected})
    }
  })
  wc.on('render-process-gone',()=>{if(guest===view){closeSite();problem='Page closed. Try opening it again.';report()}})
  wc.on('enter-html-full-screen',()=>{if(guest===view){expanded=true;win.setFullScreen(true);fit()}})
  wc.on('leave-html-full-screen',()=>{if(guest===view){expanded=false;win.setFullScreen(false);fit()}})
  wc.on('before-input-event',(e,key)=>{
    if(key.type==='keyDown'&&((key.alt&&key.key==='ArrowLeft')||key.key==='BrowserBack')){e.preventDefault();back();return}
    if(key.type==='keyDown'&&(key.meta||key.control)&&key.key.toLowerCase()==='w'){e.preventDefault();closeSite()}
  })
  win.contentView.addChildView(view)
  orb=new WebContentsView({webPreferences:{preload:path.join(__dirname,'preload.cjs'),sandbox:true,contextIsolation:true,nodeIntegration:false}})
  orb.setBackgroundColor('#00000000')
  win.contentView.addChildView(orb)
  orb.webContents.loadFile(path.join(__dirname,'orb.html'))
  fit();report()
  wc.loadURL(url).catch(()=>{})
  wc.focus()
}
async function update(){
  const sources=['easylist','easyprivacy']
  const parts=await Promise.all(sources.map(async list=>{
    const res=await fetch('https://easylist.to/easylist/'+list+'.txt',{redirect:'error',signal:AbortSignal.timeout(25000)})
    if(!res.ok)throw Error()
    const data=await res.text()
    if(data.length>16000000||!data.startsWith('[Adblock')||data.length<50000)throw Error()
    return data
  }))
  const text=parts.join('\n')
  const next=makeEngine(text)
  fs.writeFileSync(file('lists.txt'),text)
  engine=next
}
ipcMain.handle('control',async(e,action,value)=>{
  if(orb&&e.sender===orb.webContents){
    if(action==='move'){pos.x+=value.x;pos.y+=value.y;place()}
    if(action==='menu'){
      menuOpen=value.open
      place()
      if(menuOpen){
        orb.webContents.send('state',{urls:currentProfile?.urls||[],selected:currentProfile?.selected})
        orb.webContents.focus()
      }else if(value.action?.site&&currentProfile?.urls.includes(value.action.site)){
        chooseAlternative(value.action.site)
      }
      else if(value.action){cover(true);win.webContents.send('menu',value.action)}
      else guest?.webContents.focus()
    }
    return
  }
  if(!win||e.sender!==win.webContents||e.senderFrame!==win.webContents.mainFrame)return
  try{
    if(action==='cover')return cover(value)
    if(action==='media'){
      if(value.op==='play'&&guest)closeSite()
      if(value.op==='choices'&&guest){
        const target=new URL(current)
        if(/(^|\.)youtube\.com$/i.test(target.hostname)){
          const script=fs.readFileSync(path.join(__dirname,'lookup','qualities.js'),'utf8')
          const sizes=await guest.webContents.executeJavaScript(script).catch(()=>[])
          if(target.href!==current)return {error:'Page changed. Try again.'}
          if(Array.isArray(sizes)){
            const rows=sizes.slice(1,21).filter(h=>Number.isInteger(h)&&h>0&&h<=16384)
            if(rows.length)return rows.map(height=>({url:current,host:target.hostname,height,label:height+'p',name:String(sizes[0]||entry().title).slice(0,140)}))
          }
        }else for(const frame of guest.webContents.mainFrame.framesInSubtree){
          try{
            const list=await frame.executeJavaScript(`Array.from(document.querySelectorAll('video,video source')).slice(0,15).map(v=>[v.currentSrc||v.src,v.videoHeight?v.videoHeight+'p':v.getAttribute('label')||'Original'])`)
            for(const [url,label] of list)if(url&&/^https:/.test(url))found(url,String(label).slice(0,40))
          }catch{}
        }
      }
      const result=await media.control(value.op,value.data,guest?{...entry(),page:current}:null)
      if(!ticker&&media.progress()!=null)tick()
      return result
    }
    switch(action){
      case 'open':openSite(value);break
      case 'alternate':chooseAlternative(value);break
      case 'save':{
        const p=profile(value),old=sites.find(s=>s.id===value.previous)
        if(typeof value==='string'&&sites.some(s=>s.url===p.url))break
        if(old){
          const selected=imports.normalize(value.url)
          const urls=[...new Set(old.urls.map(u=>u===old.selected?selected:u))]
          sites[sites.indexOf(old)]={...p,id:old.id,urls,selected}
        }
        else {
          const base=p.name
          let n=2
          while(sites.some(s=>s.name===p.name))p.name=base+' '+n++
          sites.push(p)
        }
        fs.writeFileSync(file('library.json'),JSON.stringify(sites));break
      }
      case 'icon':return sites.some(s=>s.url===value)?await iconFor(app.getPath('userData'),value):''
      case 'remove':sites=sites.filter(s=>s.id!==value);fs.writeFileSync(file('library.json'),JSON.stringify(sites));break
      case 'close':closeSite();break
      case 'reload':guest?.webContents.reload();break
      case 'back':back();break
      case 'toggle':if(guest){enabled=!enabled;configureShield(guest.webContents.session);guest.webContents.reload()}break
      case 'browse':openSite(value,true);break
      case 'go':if(browser&&guest)guest.webContents.loadURL(address(value).href).catch(()=>{});break
      case 'bulk':{
        if(typeof value!=='string'||value.length>1048576)return false
        const updated=imports.merge(imports.parse(value),sites,profile)
        if(updated){fs.writeFileSync(file('library.json'),JSON.stringify(sites));report()}
        return updated
      }
      case 'update':await update();break
      case 'clearLists':fs.rmSync(file('lists.txt'),{force:true});engine=makeEngine();break
      case 'state':break
      default:return
    }
    report();return true
  }catch{return false}
})
function create(){
  win=new BrowserWindow({width:1280,height:840,minWidth:900,minHeight:660,autoHideMenuBar:true,
    icon:path.join(__dirname,'../assets/icon.png'),backgroundColor:'#09141c',
    webPreferences:{preload:path.join(__dirname,'preload.cjs'),sandbox:true,contextIsolation:true,nodeIntegration:false}})
  win.removeMenu()
  win.webContents.setWindowOpenHandler(()=>({action:'deny'}))
  win.webContents.on('will-navigate',e=>e.preventDefault())
  win.on('resize',fit)
  win.on('enter-full-screen',fit)
  win.on('leave-full-screen',fit)
  win.on('close',e=>{
    if(!quitting&&media.progress()!=null){e.preventDefault();win.minimize();return}
    closeSite()
  })
  win.on('closed',()=>{win=null})
  win.loadFile(path.join(__dirname,'index.html'))
}
app.whenReady().then(()=>{
  if(!fs.existsSync(file('library.json')))fs.writeFileSync(file('library.json'),JSON.stringify([profile({name:'YouTube',url:'https://www.youtube.com'})]))
  try{sites=JSON.parse(read('library.json','[]')).map(profile)}catch{sites=[]}
  media=require("./media.cjs").library(app.getPath("userData"))
  create()
  app.on('activate',()=>{if(!win)create()})
})
app.on('before-quit',()=>{quitting=true;clearTimeout(ticker);require('./extractor.cjs').stopAll()})
app.on('window-all-closed',()=>{if(process.platform!=='darwin')app.quit()})
