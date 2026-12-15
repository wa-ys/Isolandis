const {_electron}=require('playwright-core')
const fs=require('node:fs'),os=require('node:os'),path=require('node:path'),assert=require('node:assert/strict')
const tmp=fs.mkdtempSync(path.join(os.tmpdir(),'iso-alternates-'))
const links='Films & TV\nhttps://first.example.org/\nhttps://backup.example.net/home\nhttps://third.example.com/all-movies\n\nMore\nhttps://other.example.com'
async function launch(switchSites){
 const app=await _electron.launch({executablePath:process.env.ISOLANDIS_BIN||undefined,args:['--user-data-dir='+tmp,...(process.env.ISOLANDIS_BIN?[]:['.'])]})
 try{
  const w=await app.firstWindow()
  w.setDefaultTimeout(10000)
  await w.waitForSelector('#add')
  await app.evaluate(({app})=>app.on('session-created',s=>{
   s.protocol.handle('https',()=>new Response('<!doctype html><title>Test</title>',{headers:{'content-type':'text/html'}}))
  }).listenerCount('session-created'))
  if(switchSites){
    await w.click('#hamburger');await w.click('#bulk')
    await w.fill('#links',links);await w.click('#importSites')
    await w.waitForFunction(()=>document.querySelector('#count').textContent==='3')
  }
  const open=async()=>{await w.locator('#cards button').filter({hasText:'Films & TV'}).click();await w.waitForSelector('#tools');await w.waitForTimeout(800)}
  await open()
  const url=()=>app.evaluate(({BrowserWindow})=>BrowserWindow.getAllWindows()[0].contentView.children[0].webContents.getURL())
  const orb=code=>app.evaluate(({BrowserWindow},code)=>BrowserWindow.getAllWindows()[0].contentView.children[1].webContents.executeJavaScript(code),code)
  if(switchSites){
    assert.equal(await url(),'https://first.example.org/')
    await orb('document.querySelector("button.glass").click()')
    await w.waitForTimeout(300)
    assert.equal(await orb('document.querySelector(".alternates").hidden'),false)
    await orb('document.querySelector(".alternates").click()')
    assert.equal(await orb('document.querySelectorAll(".sitePicker button").length'),3)
    await orb('document.querySelectorAll(".sitePicker button")[1].click()').catch(()=>{})
    await w.waitForTimeout(1000)
    assert.equal(await url(),'https://backup.example.net/home')
    await app.evaluate(({BrowserWindow})=>BrowserWindow.getAllWindows()[0].contentView.children[0].webContents.executeJavaScript("history.pushState({},'', '/episode');history.pushState({},'', '/episode')"))
    assert.equal(await url(),'https://backup.example.net/episode')
    await w.click('#back')
    await w.waitForTimeout(500)
    assert.equal(await url(),'https://backup.example.net/home')
    await app.evaluate(({BrowserWindow})=>{
      const wc=BrowserWindow.getAllWindows()[0].contentView.children[0].webContents
      wc.emit('did-fail-load',{},-101,'ERR_CONNECTION_RESET',wc.getURL(),true)
    })
    await w.getByText('Connection failed',{exact:true}).waitFor()
    await w.getByText('third.example.com/all-movies',{exact:true}).click()
    await w.waitForTimeout(700)
    assert.equal(await url(),'https://third.example.com/all-movies')
    await w.click('#close')
    assert.equal(await w.evaluate(value=>window.isle.send('bulk',value),links),0)
    await open()
  }
  assert.equal(await url(),'https://third.example.com/all-movies')
 }finally{await app.close()}
}
;(async()=>{
 try{await launch(true);await launch(false);console.log('PASS: grouped import, switch, duplicate import, reopen and restart')}
 finally{fs.rmSync(tmp,{recursive:true,force:true})}
})().catch(e=>{console.error(e);process.exitCode=1})
