const {spawn}=require('node:child_process')
const fs=require('node:fs'),path=require('node:path')
const {address}=require('./policy.cjs')
const target=process.platform+'-'+process.arch
const ext=process.platform==='win32'?'.exe':''
const root=process.resourcesPath&&fs.existsSync(path.join(process.resourcesPath,'yt-dlp'+ext))?process.resourcesPath:path.resolve(__dirname,'../.stage/engines',target)
function problem(message){
 if(/sign in|login required/i.test(message))return 'The site requires sign-in for this video.'
 if(/private video/i.test(message))return 'This video is private.'
 if(/drm/i.test(message))return 'This title requires a playback license.'
 if(/403/.test(message))return 'The site declined this request. Refresh the video and try again.'
 if(/timed out/i.test(message))return 'The site took too long to respond. Try again.'
 if(/video is unavailable/i.test(message))return 'The site reports this video is unavailable.'
 if(/unsupported url/i.test(message))return 'Open the individual video page and try again.'
 return 'No video link found on this page. Start the video and try again.'
}
const active=new Set()
function run(url,args,signal,progress){
 const u=address(url)
 return new Promise((resolve,reject)=>{
   const cmd=path.join(root,'yt-dlp'+ext)
   const child=spawn(cmd,['--ignore-config','--no-plugin-dirs','--no-playlist','--playlist-end','1',
      '--socket-timeout','12','--retries','2','--extractor-retries','1','--no-warnings',
      '--ffmpeg-location',path.join(root,'ffmpeg'+ext),'--js-runtimes','node:'+process.execPath,...args,'--',u.href],
      {shell:false,windowsHide:true,detached:process.platform!=='win32',env:{...process.env,ELECTRON_RUN_AS_NODE:'1'}})
   let output='',errors='',tail=''
   const stop=()=>{
     if(!child.pid||child.exitCode!==null)return
     if(process.platform==='win32')spawn(path.join(process.env.SystemRoot,'System32','taskkill.exe'),['/PID',String(child.pid),'/T','/F'],{windowsHide:true,stdio:'ignore'}).on('error',()=>child.kill())
     else try{process.kill(-child.pid,'SIGTERM')}catch{child.kill()}
   }
   active.add(stop)
   signal.addEventListener('abort',stop,{once:true})
   if(signal.aborted)stop()
   child.stdout.on('data',b=>{
     if(progress){
       const lines=(tail+b).split(/[\r\n]/)
       tail=lines.pop().slice(-160)
       for(const line of lines){
         const p=line.match(/^ISO (\S+) (\S+)\s+(\d+(?:\.\d+)?)%/)
         if(p)progress(p[1]==='none'?80+Number(p[3])*.19:Number(p[3])*(p[2]==='none'?.8:.99))
       }
     }else if(output.length<2000000)output+=b
   })
   child.stderr.on('data',b=>{errors=(errors+b).slice(-2000)})
   child.once('error',()=>reject(Error('The video engine could not start.')))
   child.once('close',code=>{
      active.delete(stop)
      signal.removeEventListener('abort',stop)
      if(code===0&&!signal.aborted)resolve(output)
      else reject(Error(problem(errors)))
   })
 })
}
async function inspect(url){
 const out=await run(url,['--print','[%(title)j,%(formats.:.{height,vcodec,has_drm})j]'],AbortSignal.timeout(60000))
 const [name,rows]=JSON.parse(out.trim().split('\n')[0])
 const sizes=[...new Set(rows.filter(r=>!r.has_drm&&r.vcodec!=='none').map(r=>r.height).filter(h=>Number.isInteger(h)&&h>0&&h<=16384))].sort((a,b)=>b-a)
 return (sizes.length?sizes:[0]).map(height=>({url,height,name,label:height?height+'p':'Best available'}))
}
async function transfer(job,file,signal){
 const h=job.height?'[height='+job.height+']':''
 const selector='bv'+h+'[vcodec^=avc1]+ba[ext=m4a][audio_channels<=?2]/bv'+h+'[ext=mp4]+ba[ext=m4a]/b'+h+'[ext=mp4]/bv'+h+'+ba/b'+h
 await run(job.url,['-f',selector,'--merge-output-format','mp4','--continue','--no-mtime','--newline','--progress-template','download:ISO %(info.vcodec)s %(info.acodec)s %(progress._percent_str)s','-o',file],signal,p=>{job.done=Math.max(job.total===100?job.done:0,p);job.total=100})
 const n=fs.statSync(file).size
 if(!n)throw Error('Empty file')
 job.done=job.total=job.bytes=n
}
module.exports={inspect,transfer,problem,stopAll:()=>{for(const stop of active)stop()}}
