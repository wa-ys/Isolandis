const {app,BrowserWindow,WebContentsView,session,ipcMain}=require('electron')
const path=require('node:path'),fs=require('node:fs'),{randomUUID}=require('node:crypto')
const {address,makeEngine,decide,sameSite}=require('./policy.cjs')
app.enableSandbox()
app.setName('Isolandis')
const file=name=>path.join(app.getPath('userData'),name)
const read=(name,fallback)=>{try{return fs.readFileSync(file(name),'utf8')}catch{return fallback}}
let win,guest,engine,sites=[],counter,first,current,problem='',enabled=true,expanded=false
function profile(obj){
  const u=address(typeof obj==='string'?obj:obj.url)
  const icon=Number.isInteger(obj.icon)&&obj.icon>=0&&obj.icon<6?obj.icon:3
  return {url:u.origin,name:String(obj.name||'').trim().slice(0,36)||u.host,icon}
}
function report(){
  if(!win||win.isDestroyed())return
  win.webContents.send('state',{sites,active:!!guest,current,counter,problem,enabled,expanded,extended:fs.existsSync(file('lists.txt'))})
}
let media,orb,pos,covered=false
function place(){
 if(!orb)return
 const [w,h]=win.getContentSize()
 pos??={x:w-72,y:h-78}
 pos.x=Math.round(Math.max(0,Math.min(w-48,pos.x)))
 pos.y=Math.round(Math.max(expanded?0:74,Math.min(h-48,pos.y)))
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
 return {url:u.href,profile:sites.find(s=>s.url===base.origin)?.name||base.hostname,title:((guest.webContents.getTitle()||'').replace(/^https?:.*$/,'')||u.pathname.split('/').pop()||u.hostname).slice(0,140),date:Date.now()}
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
  const [width,height]=win.getContentSize(),y=expanded?0:74
  guest.setBounds({x:0,y,width,height:Math.max(0,height-y)})
}
function closeSite(){
  if(!guest)return
  const view=guest,s=view.webContents.session
  if(orb){win.contentView.removeChildView(orb);orb.webContents.close();orb=null}
  covered=false;media.sources.clear()
  s.webRequest.onCompleted(null)
  guest=null
  win.contentView.removeChildView(view)
  view.webContents.close({waitForBeforeUnload:false})
  s.webRequest.onBeforeRequest(null)
  s.closeAllConnections().catch(()=>{})
  s.clearStorageData().catch(()=>{})
  current='';expanded=false;problem=''
  if(win.isFullScreen())win.setFullScreen(false)
  report()
}
function openSite(raw){
  const url=address(raw).href
  engine??=makeEngine(read('lists.txt',''))
  closeSite()
  counter={popup:0,request:0,redirect:0}
  first=current=url;enabled=true;problem=''
  const ses=session.fromPartition('isle-'+randomUUID(),{cache:false})
  ses.setPermissionCheckHandler(()=>false)
  ses.setPermissionRequestHandler((_,__,cb)=>cb(false))
  ses.setDevicePermissionHandler(()=>false)
  ses.setDisplayMediaRequestHandler((_,cb)=>cb({}))
  ses.on('will-download',e=>e.preventDefault())
  const view=new WebContentsView({webPreferences:{
    session:ses,sandbox:true,contextIsolation:true,nodeIntegration:false,webSecurity:true,
    webviewTag:false,navigateOnDragDrop:false,preload:path.join(__dirname,'guest.cjs')
  }})
  guest=view
  const wc=view.webContents
  ses.webRequest.onCompleted(req=>{
    if(guest!==view||req.statusCode>=400)return
    const type=Object.entries(req.responseHeaders||{}).find(([k])=>k.toLowerCase()==='content-type')?.[1]?.[0]||''
    if(/\.(mp4|m4v|webm|m3u8)(\?|$)/i.test(req.url)||/^video\/(mp4|webm)|mpegurl/i.test(type))found(req.url,'Original',/mpegurl/i.test(type))
  })
  wc.on('did-start-navigation',(_,details)=>{if(guest===view&&details.isMainFrame)media.sources.clear()})
  wc.on('did-navigate-in-page',(_,target,main)=>{if(guest===view&&main)current=target})
  wc.on('media-started-playing',()=>{if(guest===view)try{media.remember(entry())}catch{}})
  let pending
  const count=k=>{
    if(guest!==view)return
    counter[k]++
    pending??=setTimeout(()=>{pending=null;if(guest===view)report()},180)
  }
  wc.setWindowOpenHandler(()=>{count('popup');return {action:'deny'}})
  wc.on('will-attach-webview',e=>e.preventDefault())
  wc.on('will-navigate',(e,target)=>{if(!sameSite(url,target)){e.preventDefault();count('redirect')}})
  ses.webRequest.onBeforeRequest((req,cb)=>{
    let reason=''
    try{reason=decide(url,req,engine)}catch{reason='request'}
    if(reason==='request'&&!enabled&&req.url.startsWith('https://'))reason=''
    cb({cancel:!!reason})
    if(reason)count(reason)
  })
  wc.on('did-navigate',(_,target)=>{if(guest===view){current=target;problem='';report()}})
  wc.on('did-fail-load',(_,code,desc,failedUrl,main)=>{if(guest===view&&main&&code!==-3){problem='Cannot load this page · '+desc;report()}})
  wc.on('render-process-gone',()=>{if(guest===view){closeSite();problem='Page closed. Try opening it again.';report()}})
  wc.on('enter-html-full-screen',()=>{if(guest===view){expanded=true;fit()}})
  wc.on('leave-html-full-screen',()=>{if(guest===view){expanded=false;fit()}})
  wc.on('before-input-event',(e,key)=>{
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
    if(action==='menu'){cover(true);win.webContents.send('menu')}
    return
  }
  if(!win||e.sender!==win.webContents||e.senderFrame!==win.webContents.mainFrame)return
  try{
    if(action==='cover')return cover(value)
    if(action==='media'){
      if(value.op==='play'&&guest)closeSite()
      if(value.op==='choices'&&guest){
        for(const frame of guest.webContents.mainFrame.framesInSubtree){
          try{
            const list=await frame.executeJavaScript(`Array.from(document.querySelectorAll('video,video source')).slice(0,15).map(v=>[v.currentSrc||v.src,v.videoHeight?v.videoHeight+'p':v.getAttribute('label')||'Original'])`)
            for(const [url,label] of list)if(url&&/^https:/.test(url))found(url,String(label).slice(0,40))
          }catch{}
        }
      }
      return await media.control(value.op,value.data,guest?entry():null)
    }
    switch(action){
      case 'open':openSite(value);break
      case 'save':{
        const p=profile(value),old=sites.find(s=>s.url===(value.previous||p.url))
        if(typeof value==='string'&&old)break
        if(value.previous && value.previous!==p.url && sites.some(s=>s.url===p.url))return false
        if(old)sites[sites.indexOf(old)]=p
        else sites.push(p)
        fs.writeFileSync(file('library.json'),JSON.stringify(sites));break
      }
      case 'remove':sites=sites.filter(s=>s.url!==value);fs.writeFileSync(file('library.json'),JSON.stringify(sites));break
      case 'close':closeSite();break
      case 'reload':guest?.webContents.reload();break
      case 'back':guest?.webContents.navigationHistory.goBack();break
      case 'toggle':enabled=!enabled;guest?.webContents.reload();break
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
  win.on('close',closeSite)
  win.on('closed',()=>{win=null})
  win.loadFile(path.join(__dirname,'index.html'))
}
app.whenReady().then(()=>{
  try{sites=JSON.parse(read('library.json','[]')).map(profile)}catch{sites=[]}
  media=require("./media.cjs").library(app.getPath("userData"))
  create()
  app.on('activate',()=>{if(!win)create()})
})
app.on('window-all-closed',()=>{if(process.platform!=='darwin')app.quit()})
