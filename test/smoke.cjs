const {_electron}=require('playwright-core')
const fs=require('node:fs'),os=require('node:os'),path=require('node:path'),assert=require('node:assert/strict')
const tmp=fs.mkdtempSync(path.join(os.tmpdir(),'isolandis-'))
;(async()=>{
 const app=await _electron.launch({executablePath:process.env.ISOLANDIS_BIN||undefined,args:['--user-data-dir='+tmp,...(process.env.ISOLANDIS_BIN?[]:['.'])],timeout:30000})
 try{
 const w=await app.firstWindow()
 w.setDefaultTimeout(8000)
 w.on('pageerror',e=>console.error(e.message))
 await w.waitForSelector('#add')
 await w.waitForTimeout(500)
 const shot=async name=>{if(process.env.SCREENSHOTS)await w.screenshot({path:'docs/'+name+'.png'})}
 await shot('empty')
 assert.equal(await w.textContent('#count'),'1')
 for(const site of ['github.com','archive.org']){
   await w.click('#add');await w.fill('#savedUrl',site);await w.click('#save .primary')
 }
 await w.waitForFunction(()=>document.querySelector('#count').textContent==='3')
 await w.waitForTimeout(process.env.SCREENSHOTS?3200:300);await shot('library')
 await w.click('#hamburger');await w.click('nav [data-page=demo]');await shot('before')
 await w.click('#on')
 assert.equal(await w.locator('.fake:visible').count(),0)
 await shot('after')
 await w.click('#hamburger');await w.click('nav [data-page=privacy]');await shot('privacy')
 await w.click('#hamburger');await w.click('nav [data-page=library]')
 await w.click('#add');await w.fill('#savedUrl','https://example.org/movie?test=1');await w.click('#save .primary')
 await w.waitForFunction(()=>document.querySelector('#count').textContent==='4')
 assert.equal(await w.innerText('#cards button:nth-child(4) span'),'example.org')
 await w.click('#hamburger');await w.click('#manage')
 await w.click('#cards button:nth-child(4)')
 await w.fill('#nickname','Media')

 await w.click('#save .primary')
 await w.waitForFunction(()=>document.querySelector('#cards').textContent.includes('Media'))
 await w.click('#cards button:nth-child(4)');await w.click('#remove')
 await w.waitForFunction(()=>document.querySelector('#count').textContent==='3')
 await w.click('#hamburger');await w.click('#manage')
 for(let i=0;i<5;i++)await w.evaluate(()=>window.isle.send('save',{url:'example.org'}))
 await w.waitForFunction(()=>document.querySelector('#count').textContent==='8')
 assert.match(await w.innerText('#cards'),/example.org 5/)
 await app.evaluate(({app})=>{
   // Use a distinct test handler in each new guest partition.
   app.on('session-created',s=>{
     s.protocol.handle('https',req=>new Response('<!doctype html><title>Fixture</title><video></video><div id="movie_player" class="ad-showing"><button class="ytp-skip-ad-button" onclick="this.textContent=123">Skip</button></div><ytd-ad-slot-renderer>ad</ytd-ad-slot-renderer>',{headers:{'content-type':'text/html'}}))
   })
 })

 const probe=async src=>app.evaluate(({BrowserWindow},code)=>BrowserWindow.getAllWindows()[0].contentView.children[0].webContents.executeJavaScript(code),src)
 async function visit(){
   await w.click('#hamburger');await w.fill('#url','https://www.youtube.com/')
   await w.click('#open button')
   await w.waitForSelector('#tools');await w.waitForTimeout(1300)
 }
 await visit()
 assert.equal(await probe('document.title'),'Fixture')
 assert.equal(await probe('document.querySelector("button").textContent'),'123')
 assert.equal(await probe('getComputedStyle(document.querySelector("ytd-ad-slot-renderer")).display'),'none')
 assert.equal(await probe('typeof require+":"+typeof window.isle'),'undefined:undefined')
 assert.equal(await probe('window.open("https://other.example.org/")===null'),true)
 assert.equal(await probe('Notification.requestPermission()'),'denied')
 await probe('localStorage.test="private";document.cookie="key=test";true')
 assert.equal(await probe('localStorage.test'),'private')
 await w.click('#close');await visit()
 assert.equal(await probe('localStorage.getItem("test")'),null)
 assert.equal(await probe('document.cookie'),'')
 await w.click('#close')
 console.log('PASS: navigation, demo, library, mock YouTube, popup, permission, bridge, cookie and storage isolation')
 }finally{await app.close()}
})().catch(e=>{console.error(e);process.exitCode=1})

