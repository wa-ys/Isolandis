const $=s=>document.querySelector(s), all=s=>document.querySelectorAll(s)
const send=window.isle.send
let timer
function toast(text){$('#toast').textContent=text;$('#toast').hidden=false;clearTimeout(timer);timer=setTimeout(()=>$('#toast').hidden=true,5000)}
function page(name){
  all('section').forEach(s=>s.hidden=s.id!==name)
  all('nav button').forEach(b=>b.classList.toggle('on',b.dataset.page===name))
  if(name==='demo') preview(false)
}
all('[data-page]').forEach(el=>el.onclick=()=>page(el.dataset.page))
$('#open').onsubmit=async e=>{
  e.preventDefault()
  const raw=$('#url').value
  if($('#remember').checked)await send('save',raw)
  if(!await send('open',raw))return toast('Enter a valid HTTPS website address.')
  $('#url').value='';$('#remember').checked=false
}
let managing=false,profiles=[],previous,icon
function picture(i){
 const img=document.createElement('img')
 img.src='../assets/avatars/avatar'+i+'.png';img.alt=''
 return img
}
function edit(p){
 previous=p?.url
 $('#save h2').textContent=p?'Edit profile':'Add profile'
 $('#remove').hidden=!p
 $('output').textContent=''
 $('#savedUrl').value=p?.url||$('#url').value
 $('#nickname').value=p?.name||''
 const pick=i=>{icon=i;all('#avatars button').forEach((b,j)=>b.setAttribute('aria-pressed',String(j===i)))}
 $('#avatars').replaceChildren()
 ;['Cinema','Peaks','Museum','Cat','Planet','Robot'].forEach((name,i)=>{
  const b=document.createElement('button');b.type='button';b.title=name;b.setAttribute('aria-label',name)
  b.append(picture(i));b.onclick=()=>pick(i);$('#avatars').append(b)
 })
 pick(p?.icon??3)
 $('dialog').showModal()
}
$('#cancel').onclick=()=>$('dialog').close()
$('#remove').onclick=async()=>{await send('remove',previous);$('dialog').close()}
$('#save').onsubmit=async e=>{
 e.preventDefault()
 if(await send('save',{previous,url:$('#savedUrl').value,name:$('#nickname').value,icon}))$('dialog').close()
 else $('output').textContent='Check that the address is valid and not already in use.'
}
$('#examples').onclick=async()=>{
 for(const [name,url,icon] of [['YouTube','www.youtube.com',0],['Blender','www.blender.org',1],['Internet Archive','archive.org',2]])await send('save',{name,url,icon})
}
$('#manage').onclick=()=>{managing=!managing;render(profiles)}
function render(sites){
 profiles=sites
 if(!sites.length)managing=false
 $('#manage').hidden=!sites.length
 $('#manage').textContent=managing?'Done':'Manage profiles'
 $('#cards').replaceChildren()
 $('#count').textContent=sites.length
 $('#empty').hidden=sites.length>0
 sites.forEach(p=>{
  const b=document.createElement('button'),name=document.createElement('span')
  name.textContent=(managing?'Edit · ':'')+p.name
  b.title=p.url
  b.append(picture(p.icon),name)
  b.onclick=()=>managing?edit(p):send('open',p.url)
  $('#cards').append(b)
 })
 const add=document.createElement('button')
 add.id='add';add.innerHTML='<strong>＋</strong><span>Add profile</span>';add.onclick=()=>edit()
 $('#cards').append(add)
}
function preview(on){
 $('.scene').classList.toggle('clean',on)
 $('#on').classList.toggle('on',on);$('#off').classList.toggle('on',!on)
 $('#results').replaceChildren()
 for(const name of ['Video ad','Pop-up','Banner']){
   const row=document.createElement('p'),label=document.createElement('b')
   label.textContent=on?'Hidden':'Visible';label.className=on?'safe':''
   row.append(name,label);$('#results').append(row)
 }
}
$('#on').onclick=()=>preview(true);$('#off').onclick=()=>preview(false)
for(const action of ['close','back','reload','toggle'])$('#'+action).onclick=()=>send(action)
$('#lists').onclick=async()=>{
 $('#lists').disabled=true;$('#lists').textContent='Downloading…'
 const ok=await send('update');$('#lists').disabled=false
 if(!ok){toast('Download failed. Your previous filters are unchanged.');send('state')}
 else toast('Network filters updated.')
}
$('#reset').onclick=()=>send('clearLists')
window.isle.listen(s=>{
 $('#tools').hidden=!s.active;$('#nav').hidden=s.active;$('main').hidden=s.active
 if(s.active){
  $('#domain').textContent=s.problem||new URL(s.current).origin
  $('#stats').textContent=Object.values(s.counter).reduce((a,b)=>a+b,0)+' blocked'
  $('#stats').title=Object.entries(s.counter).map(([k,v])=>k+' · '+v).join(' / ')
  $('#toggle span').textContent=s.enabled?'Filtering on':'Network off'
  $('#toggle').classList.toggle('safe',s.enabled)
 }else{
  render(s.sites)
  $('#liststate').textContent=s.extended?'EasyList and EasyPrivacy are installed.':'Built-in rules are active. Add EasyList and EasyPrivacy for broader coverage.'
  $('#lists').textContent=s.extended?'Refresh lists':'Download lists'
  $('#reset').hidden=!s.extended
  if(s.problem)toast(s.problem)
 }
})
send('state')
