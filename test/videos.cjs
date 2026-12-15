const {_electron}=require('playwright-core')
const fs=require('node:fs'),os=require('node:os'),path=require('node:path'),assert=require('node:assert/strict')
const tmp=fs.mkdtempSync(path.join(os.tmpdir(),'iso-media-'))
;(async()=>{
 const app=await _electron.launch({executablePath:process.env.ISOLANDIS_BIN||undefined,args:['--user-data-dir='+tmp,...(process.env.ISOLANDIS_BIN?[]:['.'])]})
 try{
 const w=await app.firstWindow()
 const youtube=!!process.env.TEST_YOUTUBE
 w.setDefaultTimeout(youtube?150000:15000)
 w.on('pageerror',e=>console.error(e.message))
 w.on('console',m=>{if(m.type()==='error')console.error(m.text().slice(0,160))})
 await w.waitForSelector('#offline')
 const metrics=()=>app.evaluate(({app})=>app.getAppMetrics().map(x=>[x.cpu.percentCPUUsage,x.memory.privateBytes]))
 if(process.env.BENCH){
   await w.waitForTimeout(4000);await metrics()
   const samples=[]
   for(let i=0;i<10;i++){
     await w.waitForTimeout(1000)
     const m=await metrics()
     samples.push(m.reduce(([cpu,mem],[c,k])=>[cpu+c,mem+k/1024],[0,0]))
   }
   console.log('Idle mean CPU %, private MiB',samples.reduce(([c,k],[a,b])=>[c+a/10,k+b/10],[0,0]))
 }
 await w.click('#offline')
 await w.getByText('◷ History',{exact:true}).click()
 await w.getByText('Enable history').click()
 await w.waitForSelector('text=Stop recording')
 await w.keyboard.press('Escape')
 await w.click('#hamburger');await w.fill('#url',youtube?process.env.TEST_VIDEO_URL||'https://www.youtube.com/watch?v=aqz-KE-bpKQ':'https://interactive-examples.mdn.mozilla.net/media/cc0-videos/flower.mp4')
 await w.click('#open button')
 await w.waitForTimeout(3500)
 const started=Date.now()
 const visibility=await app.evaluate(({BrowserWindow})=>{
   const [site,dot]=BrowserWindow.getAllWindows()[0].contentView.children
   site.webContents.emit('enter-html-full-screen')
   const hidden=!dot.getVisible()
   site.webContents.emit('leave-html-full-screen')
   return hidden&&dot.getVisible()
 })
 assert(visibility)
 await app.evaluate(({BrowserWindow})=>BrowserWindow.getAllWindows()[0].contentView.children[1].webContents.executeJavaScript("document.querySelector('button').click()"))
 await app.evaluate(({BrowserWindow})=>BrowserWindow.getAllWindows()[0].contentView.children[1].webContents.executeJavaScript("document.querySelector('img[src*=quick_download]').parentElement.click()"))
 await w.waitForSelector('#shelf input')
 console.log('Choices at',Date.now()-started,'ms')
 await w.fill('#shelf input','Flower')
 if(youtube){
   console.log(await w.locator('#shelf > button').allTextContents())
   await w.locator('#shelf > button').filter({hasText:/^144p/}).click()
 }else await w.locator('#shelf > button').first().click()
 await w.waitForSelector('text=No pending transfers.')
 await w.keyboard.press('Escape')
 await w.click('#close')
 await w.click('#offline')
 await w.getByRole('button',{name:'Sites',exact:true}).click()
 await w.click('#shelf button:has-text("View")')
 await w.click('.tilePlay')
 await w.waitForFunction(()=>document.querySelector('#shelf video')?.currentTime>0)
 assert.match(await w.locator('#shelf video').getAttribute('src'),/^file:/)
 console.log('PASS: menu, detection, download, local playback')
 }finally{await app.close();fs.rmSync(tmp,{recursive:true,force:true})}
})().catch(e=>{console.error(e);process.exitCode=1})
