const fs=require('node:fs/promises'),path=require('node:path'),{createHash}=require('node:crypto')
const {address}=require('./policy.cjs')
const attempted=new Set()
const pending=new Map()
module.exports=function get(root,origin,override){
 if(pending.has(origin))return pending.get(origin)
 const task=icon(root,origin,override).finally(()=>pending.delete(origin))
 pending.set(origin,task)
 return task
}
async function icon(root,origin,override){
 const youtube=['https://www.youtube.com','https://youtube.com'].includes(origin)
 const file=path.join(root,'site-icon-'+createHash('sha256').update(origin).digest('hex'))
 if(!override||youtube){
   try{return await fs.readFile(file,'utf8')}catch{}
   if(attempted.has(origin))return ''
   attempted.add(origin)
 }
 try{
   const get=u=>fetch(address(u),{redirect:'error',signal:AbortSignal.timeout(6000),credentials:'omit'})
   let r=youtube?await get(origin+'/s/desktop/a7eea984/img/favicon_144x144.png').catch(()=>null):null
   if(!r?.ok)r=await get(override||origin+'/favicon.ico')
   if(!r.ok)return ''
   const chunks=[]
   let size=0
   for await(const b of r.body){
     if((size+=b.length)>524288)return ''
     chunks.push(b)
   }
   const bytes=Buffer.concat(chunks)
   const mime={'00000100':'x-icon','89504e47':'png','47494638':'gif','52494646':'webp'}[bytes.subarray(0,4).toString('hex')]||(bytes[0]===255&&bytes[1]===216?'jpeg':null)
   if(!mime)return ''
   const data='data:image/'+mime+';base64,'+bytes.toString('base64')
   await fs.writeFile(file,data)
   return data
 }catch{return ''}
}
