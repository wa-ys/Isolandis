const {test}=require('node:test')
const assert=require('node:assert/strict')
const fs=require('node:fs'),os=require('node:os'),path=require('node:path')
const {library,playlist}=require('../app/media.cjs')
const site='https://media.example.com/movie.m3u8'
test('qualities and finite TS playlists, unsupported streams fail closed',()=>{
 const v=playlist('#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=500000,RESOLUTION=1280x720\nhigh/index.m3u8',site)
 assert.equal(v.variants[0].label,'720p · 500 kbps')
 assert.equal(v.variants[0].url,'https://media.example.com/high/index.m3u8')
 const body='#EXTM3U\n#EXTINF:4,\nclip.ts\n#EXT-X-ENDLIST'
 assert.deepEqual(playlist(body,site).durations,[4])
 for(const text of [body.replace('#EXT-X-ENDLIST',''),body.replace('clip.ts','file:///bad.ts'),body.replace('clip.ts','http://invalid.example.org'),body.replace('clip.ts','#EXT-X-KEY:METHOD=AES-128\nclip.ts')])assert.throws(()=>playlist(text,site))
})
test('pause, validated range, restart persistence, deletion and optional history',async t=>{
 const dir=fs.mkdtempSync(path.join(os.tmpdir(),'video-'))
 t.after(()=>fs.rmSync(dir,{recursive:true,force:true}))
 const vault=library(dir)
 const entry={url:site,profile:'Profile',title:'Clip',date:1}
 vault.remember(entry)
 assert.equal((await vault.control('list')).history.length,0)
 await vault.control('history',true)
 vault.remember(entry)
 assert.equal((await vault.control('list')).history.length,1)
 let resumes=0
 t.mock.method(global,'fetch',async(u,{headers,signal})=>{
   const meta={'content-type':'video/mp4',etag:'"v1"'}
   if(headers.Range){
     resumes++
     assert.equal(headers.Range,'bytes=3-')
     assert.equal(headers['If-Range'],'"v1"')
     return new Response('def',{status:206,headers:{...meta,'content-range':'bytes 3-5/6'}})
   }
   return new Response(new ReadableStream({start(c){c.enqueue(Buffer.from('abc'));signal.addEventListener('abort',()=>c.error(Error('paused')))}}),{headers:meta})
 })
 await vault.control('add',{url:'https://media.example.com/video.mp4',title:'Clip'},entry)
 const wait=async fn=>{
   for(let i=0;i<100;i++){
     const item=(await vault.control('list')).jobs[0]
     if(fn(item))return item
     await new Promise(resolve=>setTimeout(resolve,10))
   }
   throw Error('Timeout')
 }
 const j=await wait(j=>j.done===3)
 await vault.control('pause',j)
 await wait(j=>j.state==='Paused')
 await vault.control('resume',j)
 await wait(j=>j.state==='Ready')
 assert.equal(resumes,1)
 const next=library(dir)
 assert.equal(fs.readFileSync(new URL(await next.control('play',j)),'utf8'),'abcdef')
 assert.equal(await next.control('delete',j),true)
 assert.equal((await next.control('list')).jobs.length,0)
})
