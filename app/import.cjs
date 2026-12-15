const {address}=require('./policy.cjs')
function normalize(raw){
 const u=address(raw.replace(/^http:\/\//i,'https://'))
 return u.origin+(u.pathname==='/'?'':u.pathname)
}
const key=url=>normalize(url).replace('://www.','://')
function parse(text){
 const result=[]
 let heading=null,group=null
 for(const raw of text.replace(/\\([:.])/g,'$1').split(/\r\n?|\n/)){
   const line=raw.replace(/\\\s*$/,'').trim().replace(/^["']|["']$/g,'').trim()
   if(!line){heading=group=null;continue}
   const links=[]
   for(const part of line.split(/[\s,;|"'<>]+/)){
     if(part)try{
       const link=normalize(part)
       if(/^(?:[a-z0-9-]+\.)+[a-z]{2,}$/i.test(address(link).hostname))links.push(link)
     }catch{}
   }
   if(!links.length){
     if(!/[\/\\@<>]/.test(line)){heading=line.replace(/:$/,'').trim().slice(0,64);group=null}
     continue
   }
   for(const url of links){
     if(heading){
       if(!group){group={name:heading,urls:[]};result.push(group)}
       if(!group.urls.includes(url))group.urls.push(url)
     }else result.push({name:'',urls:[url]})
   }
 }
 return result
}
function merge(rows,sites,profile){
 const seen=new Set(sites.flatMap(p=>p.urls.map(key)))
 const changed=new Set()
 for(const {name,urls} of rows){
   const requested=new Set(urls.map(key))
   const original=new Set(urls.map(u=>address(u).origin))
   let p=name&&sites.find(s=>s.name.toLowerCase()===name.toLowerCase()&&s.urls.some(u=>requested.has(key(u))))
   // Fold matching auto-named tiles into the explicit group. Preserve custom names.
   if(name){
     for(let i=sites.length-1;i>=0;i--){
       const s=sites[i]
       if(s===p||s.urls.length!==1||s.name!==address(s.url).host.replace(/^www\./,'')||!original.has(s.url))continue
       if(s.selected!==s.url&&!requested.has(key(s.selected)))continue
       sites.splice(i,1)
       if(p)changed.add(p)
     }
   }
   const known=name?new Set((p?.urls||[]).map(key)):seen
   const fresh=urls.filter(u=>!known.has(key(u))&&known.add(key(u)))
   for(const u of fresh)seen.add(key(u))
   if(!p&&!fresh.length)continue
   if(!p){
     p=profile({url:fresh[0],name,urls:fresh})
     const base=p.name
     for(let n=2;sites.some(s=>s.name===p.name);n++)p.name=base+' '+n
     sites.push(p);changed.add(p)
   }else{
     if(p.name!==name){p.name=name;changed.add(p)}
     if(fresh.length){p.urls.push(...fresh);changed.add(p)}
   }
 }
 return changed.size
}
module.exports={normalize,parse,merge}
