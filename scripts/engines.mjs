import fs from 'node:fs'
import path from 'node:path'
import {createHash} from 'node:crypto'
import {gunzipSync} from 'node:zlib'

const platform=process.platform,arch=process.env.TARGET_ARCH||process.arch
const target=platform+'-'+arch,exe=platform==='win32'?'.exe':''
const dir=path.resolve('.stage/engines',target)
fs.mkdirSync(dir,{recursive:true})
const binaries={
 win32:['yt-dlp.exe','4ecf269cf8d492df9a1e5c8b52658a2b531bb18cb7739045229707fa3d8c76b6'],
 linux:['yt-dlp_linux','57fb976d662123be366065e364f0f4a8924007c2988c7b1ca3b309201333cc7a'],
 darwin:['yt-dlp_macos','1f5896e8d8f6a29c97ce1b9831923284cbe852d086a52b9d7286065e5bbed619']
}
const hashes={
 'darwin-arm64':'8923876afa8db5585022d7860ec7e589af192f441c56793971276d450ed3bbfa',
 'darwin-x64':'929b375c1182d956c51f7ac25e0b2b0411fb01f6f407aa15c9758efeb4242106',
 'linux-x64':'bfe8a8fc511530457b528c48d77b5737527b504a3797a9bc4866aeca69c2dffa',
 'win32-x64':'8883a3dffbd0a16cf4ef95206ea05283f78908dbfb118f73c83f4951dcc06d77'
}
async function install(name,url,hash,gzip=false){
 const cache=path.resolve('.stage',hash)
 let data
 if(fs.existsSync(cache))data=fs.readFileSync(cache)
 else{
  const response=await fetch(url,{signal:AbortSignal.timeout(240000)})
  if(!response.ok)throw Error(name+' fetch failed '+response.status)
  data=Buffer.from(await response.arrayBuffer())
 }
 if(createHash('sha256').update(data).digest('hex')!==hash)throw Error(name+' checksum mismatch')
 fs.writeFileSync(cache,data)
 const file=path.join(dir,name+exe)
 fs.writeFileSync(file,gzip?gunzipSync(data):data,{mode:0o755})
 return file
}
const [asset,sha]=binaries[platform]
export const engines=await Promise.all([
 install('yt-dlp','https://github.com/yt-dlp/yt-dlp/releases/download/2026.12.12/'+asset,sha),
 install('ffmpeg','https://github.com/eugeneware/ffmpeg-static/releases/download/b6.1.1/ffmpeg-'+target+'.gz',hashes[target],true)
])
